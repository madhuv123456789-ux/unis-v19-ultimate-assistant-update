package com.unis.assistant;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.Build;
import android.os.IBinder;
import android.provider.Settings;
import android.util.Log;

import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * UNIS central foreground service.
 *
 * Responsibilities:
 * - Keep the UNIS assistant service alive when required.
 * - Start OverlayService when overlay permission is available.
 * - Stop OverlayService and microphone ownership when UNIS is stopped.
 *
 * IMPORTANT:
 * This service does NOT directly use SpeechRecognizer.
 * MicrophoneManager is the single owner of the microphone.
 */
public final class UnisForegroundService extends Service {

    public static final String ACTION_START =
            "com.unis.action.START_FOREGROUND_ASSISTANT";

    public static final String ACTION_STOP =
            "com.unis.action.STOP_FOREGROUND_ASSISTANT";

    public static final String ACTION_ASSISTANT_NAME_CHANGED =
            "com.unis.action.ASSISTANT_NAME_CHANGED";

    private static final String TAG =
            "UNIS-ForegroundService";

    private static final String CHANNEL_ID =
            "unis_assistant_foreground";

    private static final int NOTIFICATION_ID = 2001;

    private static final String PREFS =
            "unis_prefs";

    private static final String PREF_OVERLAY_RUNNING =
            "overlay_running";

    private static final long HEALTH_CHECK_INTERVAL_MINUTES = 5L;
    private static final int HEALTH_CHECK_TIMEOUT_MS = 5000;
    private static final long OVERLAY_RECOVERY_INTERVAL_SECONDS = 60L;

    private final ScheduledExecutorService backendMonitorExecutor =
            Executors.newSingleThreadScheduledExecutor(runnable -> {
                Thread thread = new Thread(runnable, "UNIS-BackendHealth");
                thread.setDaemon(true);
                return thread;
            });
    private final AtomicBoolean backendProbeInFlight = new AtomicBoolean();
    private ConnectivityManager connectivityManager;
    private ConnectivityManager.NetworkCallback networkCallback;
    private ScheduledFuture<?> periodicHealthCheck;
    private ScheduledFuture<?> overlayRecoveryCheck;
    private BroadcastReceiver assistantNameChangedReceiver;

    @Override
    public void onCreate() {
        super.onCreate();

        Log.i(TAG, "UNIS/FG: onCreate");

        /*
         * Initialize the central microphone manager.
         *
         * MicrophoneManager is a Kotlin object, therefore Java accesses
         * its singleton instance through MicrophoneManager.INSTANCE.
         */
        try {
            MicrophoneManager.INSTANCE.initialize(
                    getApplicationContext()
            );
        } catch (Exception e) {
            Log.e(
                    TAG,
                    "UNIS/FG: MicrophoneManager initialization failed",
                    e
            );
        }

        createChannel();

        /*
         * IMPORTANT:
         *
         * Do NOT use the MICROPHONE foreground-service type here.
         *
         * UnisForegroundService keeps the assistant service alive.
         * MicrophoneManager/OverlayService handle microphone recognition.
         */
        try {
            startForeground(
                    NOTIFICATION_ID,
                    createNotification()
            );

            Log.i(
                    TAG,
                    "UNIS/FG: foreground service started"
            );
            registerAssistantNameChangedReceiver();
            startBackendReachabilityMonitor();
            startOverlayServiceRecoveryMonitor();

        } catch (Exception e) {
            Log.e(
                    TAG,
                    "UNIS/FG: startForeground failed",
                    e
            );

            stopSelf();
        }
    }

    private void registerAssistantNameChangedReceiver() {
        if (assistantNameChangedReceiver != null) return;

        BroadcastReceiver receiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                createChannel();
                NotificationManager manager = getSystemService(NotificationManager.class);
                if (manager == null) {
                    Log.w(TAG, "UNIS/FG: notification manager unavailable during assistant-name refresh");
                    return;
                }
                try {
                    manager.notify(NOTIFICATION_ID, createNotification());
                } catch (SecurityException error) {
                    Log.e(TAG, "UNIS/FG: could not refresh notification after assistant-name change", error);
                }
            }
        };

        try {
            ContextCompat.registerReceiver(
                    this,
                    receiver,
                    new IntentFilter(ACTION_ASSISTANT_NAME_CHANGED),
                    ContextCompat.RECEIVER_NOT_EXPORTED
            );
            assistantNameChangedReceiver = receiver;
        } catch (SecurityException | IllegalArgumentException error) {
            Log.e(TAG, "UNIS/FG: failed to register assistant-name notification receiver", error);
        }
    }

    private void unregisterAssistantNameChangedReceiver() {
        BroadcastReceiver receiver = assistantNameChangedReceiver;
        assistantNameChangedReceiver = null;
        if (receiver == null) return;

        try {
            unregisterReceiver(receiver);
        } catch (IllegalArgumentException error) {
            Log.w(TAG, "UNIS/FG: assistant-name receiver was already unregistered", error);
        }
    }

    private void startOverlayServiceRecoveryMonitor() {
        overlayRecoveryCheck = backendMonitorExecutor.scheduleWithFixedDelay(
                this::recoverOverlayServiceIfNeeded,
                OVERLAY_RECOVERY_INTERVAL_SECONDS,
                OVERLAY_RECOVERY_INTERVAL_SECONDS,
                TimeUnit.SECONDS
        );
    }

    private void recoverOverlayServiceIfNeeded() {
        android.content.SharedPreferences prefs =
                getSharedPreferences(PREFS, MODE_PRIVATE);
        boolean overlayPermission = Build.VERSION.SDK_INT < Build.VERSION_CODES.M
                || Settings.canDrawOverlays(this);
        boolean overlayRunning = prefs.getBoolean(PREF_OVERLAY_RUNNING, false);
        boolean wakeModeEnabled = prefs.getBoolean("wake.engine.enabled", false);
        boolean explicitOverlaySession = prefs.getBoolean("overlay.explicit_session_active", false);
        boolean powerButtonSession = prefs.getBoolean("overlay.power_button_session_active", false);
        boolean incomingCallLifecycle = prefs.getBoolean("call_incoming", false)
                || prefs.getBoolean("overlay_call_lifecycle_active", false);

        if (!shouldRecoverOverlayService(
                overlayPermission,
                overlayRunning,
                wakeModeEnabled,
                explicitOverlaySession,
                powerButtonSession,
                incomingCallLifecycle
        )) {
            return;
        }

        Log.w(TAG, "UNIS/FG: restoring OverlayService for an active general assistant session");
        startOverlayServiceIfAllowed(null);
    }

    static boolean shouldRecoverOverlayService(
            boolean overlayPermission,
            boolean overlayRunning,
            boolean wakeModeEnabled,
            boolean explicitOverlaySession,
            boolean powerButtonSession,
            boolean incomingCallLifecycle
    ) {
        return overlayPermission
                && !overlayRunning
                && !incomingCallLifecycle
                && (wakeModeEnabled || explicitOverlaySession || powerButtonSession);
    }

    @Override
    public int onStartCommand(
            Intent intent,
            int flags,
            int startId
    ) {

        String action;

        if (intent == null) {
            action = ACTION_START;
        } else {
            action = intent.getAction();
        }

        Log.i(
                TAG,
                "UNIS/FG: onStartCommand action=" + action
        );

        /*
         * Explicit stop request.
         */
        if (ACTION_STOP.equals(action)) {

            stopAssistantServices();

            stopSelf();

            return START_NOT_STICKY;
        }

        /*
         * Start request or Android recreation.
         */
                if (ACTION_START.equals(action)
                                || intent == null) {

                        startOverlayServiceIfAllowed(intent);
        }

        /*
         * Keep the foreground service alive.
         *
         * START_STICKY does NOT mean the microphone is continuously on.
         */
        return START_STICKY;
    }

    /**
     * Starts OverlayService.
     *
     * We deliberately do NOT reference an ACTION_START constant from
     * OverlayService because the current OverlayService may not define one.
     *
     * An explicit service Intent without an action is compatible with the
     * existing OverlayService.onStartCommand() implementation.
     */
        private void startOverlayServiceIfAllowed(Intent sourceIntent) {

        boolean overlayPermission = Build.VERSION.SDK_INT < Build.VERSION_CODES.M
                || Settings.canDrawOverlays(this);
        Log.i(TAG, "UNIS/CALL: OVERLAY_PERMISSION=" + overlayPermission);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {

            if (!Settings.canDrawOverlays(this)) {

                Log.w(
                        TAG,
                                                "UNIS/FG: overlay permission not granted; using in-app call UI fallback"
                );
                                launchCallUiFallback(sourceIntent);
                return;
            }
        }

        try {

            Intent overlayIntent =
                    new Intent(
                            getApplicationContext(),
                            OverlayService.class
                    );

            if (sourceIntent != null &&
                    sourceIntent.hasExtra(android.telephony.TelephonyManager.EXTRA_STATE)) {
                overlayIntent.setAction(OverlayService.ACTION_INCOMING_CALL_EVENT);
                overlayIntent.putExtra(
                        android.telephony.TelephonyManager.EXTRA_STATE,
                        sourceIntent.getStringExtra(android.telephony.TelephonyManager.EXTRA_STATE)
                );
                overlayIntent.putExtra(
                        android.telephony.TelephonyManager.EXTRA_INCOMING_NUMBER,
                        sourceIntent.getStringExtra(android.telephony.TelephonyManager.EXTRA_INCOMING_NUMBER)
                );
            }
            if (sourceIntent != null) {
                if (sourceIntent.getBooleanExtra("reset_stale_call_lifecycle", false)) {
                    overlayIntent.putExtra("reset_stale_call_lifecycle", true);
                }
                if (sourceIntent.hasExtra("show_overlay")) {
                    overlayIntent.putExtra("show_overlay",
                            sourceIntent.getBooleanExtra("show_overlay", false));
                }
                if (sourceIntent.hasExtra("start_command")) {
                    overlayIntent.putExtra("start_command",
                            sourceIntent.getBooleanExtra("start_command", false));
                }
            }

            /*
             * OverlayService owns a foreground notification and its call UI;
             * start it through the foreground-service path on Android O+.
             */
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(overlayIntent);
            } else {
                startService(overlayIntent);
            }

            getSharedPreferences(
                    PREFS,
                    MODE_PRIVATE
            )
                    .edit()
                    .putBoolean(
                            PREF_OVERLAY_RUNNING,
                            true
                    )
                    .apply();

            Log.i(
                    TAG,
                    "UNIS/FG: OverlayService start requested"
            );

        } catch (SecurityException e) {

            Log.e(
                    TAG,
                    "UNIS/FG: security error starting OverlayService",
                    e
            );

                        launchCallUiFallback(sourceIntent);

        } catch (Exception e) {

            Log.e(
                    TAG,
                    "UNIS/FG: failed to start OverlayService",
                    e
            );

                        launchCallUiFallback(sourceIntent);
        }
    }

        public static boolean shouldLaunchMainActivityFallback(boolean hasIncomingCallState, boolean overlayPermission) {
                return shouldLaunchMainActivityFallback(hasIncomingCallState, overlayPermission, true);
        }

        public static boolean shouldLaunchMainActivityFallback(
                        boolean hasIncomingCallState,
                        boolean overlayPermission,
                        boolean hasSourceIntent) {
                return hasIncomingCallState && hasSourceIntent && !overlayPermission;
        }

        private void launchCallUiFallback(Intent sourceIntent) {
                boolean hasIncomingCallState = sourceIntent != null && sourceIntent.hasExtra(
                                android.telephony.TelephonyManager.EXTRA_STATE);
                boolean overlayPermission = Build.VERSION.SDK_INT < Build.VERSION_CODES.M
                                || Settings.canDrawOverlays(this);

                if (shouldLaunchMainActivityFallback(hasIncomingCallState, overlayPermission,
                                sourceIntent != null)) {
                        try {
                                Intent fallback = new Intent(this, MainActivity.class)
                                                .setAction("com.unis.ACTION_INCOMING_CALL_EVENT")
                                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                                                                | Intent.FLAG_ACTIVITY_SINGLE_TOP
                                                                | Intent.FLAG_ACTIVITY_CLEAR_TOP
                                                                | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
                                if (sourceIntent != null) {
                                        fallback.putExtra(android.telephony.TelephonyManager.EXTRA_STATE,
                                                        sourceIntent.getStringExtra(android.telephony.TelephonyManager.EXTRA_STATE));
                                        fallback.putExtra(android.telephony.TelephonyManager.EXTRA_INCOMING_NUMBER,
                                                        sourceIntent.getStringExtra(android.telephony.TelephonyManager.EXTRA_INCOMING_NUMBER));
                                }
                                startActivity(fallback);
                                Log.i(TAG, "UNIS/CALL: OverlayService failed; lock-screen UI fallback launched");
                        } catch (Exception fallbackError) {
                                Log.e(TAG, "UNIS/CALL: lock-screen UI fallback failed", fallbackError);
                        }
                        return;
                }

                Log.i(TAG, "UNIS/CALL: no in-app fallback required");
        }

    /**
     * Stops all UNIS-owned resources.
     *
     * MicrophoneManager is stopped BEFORE OverlayService.
     * This prevents a SpeechRecognizer from surviving after the assistant
     * service has been stopped.
     */
    private void stopAssistantServices() {

        /*
         * MicrophoneManager is a Kotlin object.
         *
         * Correct Java access:
         * MicrophoneManager.INSTANCE.stopListening(...)
         */
        try {

            MicrophoneManager.INSTANCE.stopListening(
                    "foreground_service_stopped"
            );

            Log.i(
                    TAG,
                    "UNIS/FG: microphone stop requested"
            );

        } catch (Exception e) {

            Log.w(
                    TAG,
                    "UNIS/FG: microphone cleanup failed",
                    e
            );
        }

        /*
         * Stop the overlay service.
         */
        try {

            Intent overlayIntent =
                    new Intent(
                            getApplicationContext(),
                            OverlayService.class
                    );

            stopService(overlayIntent);

            getSharedPreferences(
                    PREFS,
                    MODE_PRIVATE
            )
                    .edit()
                    .putBoolean(
                            PREF_OVERLAY_RUNNING,
                            false
                    )
                    .apply();

            Log.i(
                    TAG,
                    "UNIS/FG: OverlayService stop requested"
            );

        } catch (Exception e) {

            Log.w(
                    TAG,
                    "UNIS/FG: OverlayService cleanup failed",
                    e
            );
        }
    }

    /**
     * Builds the persistent UNIS notification.
     */
    private Notification createNotification() {
        String assistantName = getAssistantDisplayName();

        Intent launchIntent =
                new Intent(
                        getApplicationContext(),
                        MainActivity.class
                );

        launchIntent.addFlags(
                Intent.FLAG_ACTIVITY_SINGLE_TOP
                        | Intent.FLAG_ACTIVITY_CLEAR_TOP
        );

        PendingIntent pendingIntent =
                PendingIntent.getActivity(
                        this,
                        0,
                        launchIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT
                                | PendingIntent.FLAG_IMMUTABLE
                );

        return new NotificationCompat.Builder(
                this,
                CHANNEL_ID
        )
                .setSmallIcon(
                        android.R.drawable.ic_btn_speak_now
                )
                .setContentTitle(
                        assistantName
                )
                .setContentText(
                        "Assistant active; monitoring secure server reachability"
                )
                .setContentIntent(
                        pendingIntent
                )
                .setOngoing(true)
                .setSilent(true)
                .setCategory(
                        NotificationCompat.CATEGORY_SERVICE
                )
                .setPriority(
                        NotificationCompat.PRIORITY_LOW
                )
                .setAutoCancel(false)
                .build();
    }

    /**
     * Creates the notification channel on Android 8+.
     */
    private void createChannel() {

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return;
        }

        NotificationChannel channel =
                new NotificationChannel(
                        CHANNEL_ID,
                        getAssistantDisplayName(),
                        NotificationManager.IMPORTANCE_LOW
                );

        channel.setSound(
                null,
                null
        );

        channel.enableVibration(false);

        channel.setDescription(
                "Personal assistant and backend connection status monitoring"
        );

        NotificationManager manager =
                getSystemService(
                        NotificationManager.class
                );

        if (manager != null) {
            manager.createNotificationChannel(channel);
        }
    }

    private String getAssistantDisplayName() {
        String name = getSharedPreferences("unis_prefs", MODE_PRIVATE)
                .getString("assistant_display_name", "UNIS");
        return name == null || name.trim().isEmpty() ? "UNIS" : name.trim();
    }

    private void startBackendReachabilityMonitor() {
        connectivityManager = getSystemService(ConnectivityManager.class);
        if (connectivityManager == null) {
            Log.w(TAG, "UNIS/NETWORK: connectivity manager is unavailable");
            return;
        }

        networkCallback = new ConnectivityManager.NetworkCallback() {
            @Override
            public void onAvailable(Network network) {
                scheduleBackendHealthCheck("network_available");
            }

            @Override
            public void onCapabilitiesChanged(Network network, NetworkCapabilities capabilities) {
                if (capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) {
                    scheduleBackendHealthCheck("internet_validated");
                }
            }

            @Override
            public void onLost(Network network) {
                Log.i(TAG, "UNIS/NETWORK: network lost; waiting for a validated connection");
            }
        };

        try {
            connectivityManager.registerDefaultNetworkCallback(networkCallback);
            Log.i(TAG, "UNIS/NETWORK: reachability monitor registered");
        } catch (SecurityException | IllegalArgumentException error) {
            Log.e(TAG, "UNIS/NETWORK: failed to register network callback", error);
            networkCallback = null;
        }

        periodicHealthCheck = backendMonitorExecutor.scheduleWithFixedDelay(
                () -> scheduleBackendHealthCheck("periodic"),
                0L,
                HEALTH_CHECK_INTERVAL_MINUTES,
                TimeUnit.MINUTES
        );
        Log.i(TAG, "UNIS/NETWORK: periodic HTTPS health check scheduled every " +
                HEALTH_CHECK_INTERVAL_MINUTES + " minutes");
    }

    private void scheduleBackendHealthCheck(String reason) {
        if (!SmartSwitchConnectivity.hasValidatedInternet(this)) {
            Log.i(TAG, "UNIS/NETWORK: health check skipped; internet is not validated");
            return;
        }

        try {
            backendMonitorExecutor.execute(() -> checkBackendReachability(reason));
        } catch (java.util.concurrent.RejectedExecutionException error) {
            Log.w(TAG, "UNIS/NETWORK: health check skipped; service is stopping");
        }
    }

    private void checkBackendReachability(String reason) {
        if (!backendProbeInFlight.compareAndSet(false, true)) return;
        HttpURLConnection connection = null;
        try {
            String backendUrl = BackendConfigurationStore.getBackendUrl(this);
            if (!SecureServerConfig.isValidBackendUrl(backendUrl)) {
                Log.w(TAG, "UNIS/NETWORK: health check skipped; secure backend URL is unavailable");
                return;
            }

            URL healthUrl = new URL(backendUrl + "/health");
            connection = (HttpURLConnection) healthUrl.openConnection();
            connection.setRequestMethod("GET");
            connection.setConnectTimeout(HEALTH_CHECK_TIMEOUT_MS);
            connection.setReadTimeout(HEALTH_CHECK_TIMEOUT_MS);
            connection.setUseCaches(false);
            connection.setRequestProperty("Accept", "application/json");

            int status = connection.getResponseCode();
            if (status >= HttpURLConnection.HTTP_OK && status < HttpURLConnection.HTTP_MULT_CHOICE) {
                Log.i(TAG, "UNIS/NETWORK: backend reachable; trigger=" + reason + " status=" + status);
            } else {
                Log.w(TAG, "UNIS/NETWORK: backend health check failed; trigger=" + reason + " status=" + status);
            }
        } catch (Exception error) {
            Log.w(TAG, "UNIS/NETWORK: backend health check failed; trigger=" + reason, error);
        } finally {
            if (connection != null) connection.disconnect();
            backendProbeInFlight.set(false);
        }
    }

    @Override
    public void onDestroy() {

        Log.i(
                TAG,
                "UNIS/FG: onDestroy"
        );
        unregisterAssistantNameChangedReceiver();
        if (periodicHealthCheck != null) {
            periodicHealthCheck.cancel(true);
            periodicHealthCheck = null;
        }
        if (overlayRecoveryCheck != null) {
            overlayRecoveryCheck.cancel(true);
            overlayRecoveryCheck = null;
        }
        if (connectivityManager != null && networkCallback != null) {
            try {
                connectivityManager.unregisterNetworkCallback(networkCallback);
            } catch (IllegalArgumentException error) {
                Log.w(TAG, "UNIS/NETWORK: network callback was already unregistered", error);
            }
        }
        networkCallback = null;
        connectivityManager = null;
        backendMonitorExecutor.shutdownNow();
        /*
         * Final microphone safety cleanup.
         *
         * Correct Java access to Kotlin object:
         * MicrophoneManager.INSTANCE
         */
        try {

            MicrophoneManager.INSTANCE.stopListening(
                    "foreground_service_destroyed"
            );

            Log.i(
                    TAG,
                    "UNIS/FG: final microphone cleanup requested"
            );

        } catch (Exception e) {

            Log.w(
                    TAG,
                    "UNIS/FG: final microphone cleanup failed",
                    e
            );
        }

        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
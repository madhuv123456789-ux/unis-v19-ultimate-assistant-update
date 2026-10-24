package com.unis.assistant;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.provider.ContactsContract;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.util.Log;

import androidx.core.app.NotificationCompat;

import java.util.HashSet;
import java.util.Set;

public final class WhatsAppCallNotificationListener extends NotificationListenerService {
    private static final String TAG = "UNIS-WhatsAppCalls";
    private static final String PREFS = "unis_prefs";
    private static final String PREF_ENABLED = "whatsapp_call_detection_enabled";
    private static final String CHANNEL_ID = "unis_whatsapp_incoming_calls";
    static final int CALL_NOTIFICATION_ID = 2204;

    enum CallActionResult {
        NO_ACTIVE_CALL,
        ACTION_UNAVAILABLE,
        DISPATCHED,
        FAILED
    }

    private static volatile String activeCallNotificationKey;
    private static volatile PendingIntent activeAnswerAction;
    private static volatile PendingIntent activeDeclineAction;

    private final Set<String> activeIncomingCalls = new HashSet<>();
    private String activeCallKey;

    @Override
    public void onListenerConnected() {
        super.onListenerConnected();
        StatusBarNotification[] activeNotifications = getActiveNotifications();
        if (activeNotifications == null) {
            return;
        }
        for (StatusBarNotification notification : activeNotifications) {
            handleNotification(notification);
        }
    }

    @Override
    public void onNotificationPosted(StatusBarNotification notification) {
        handleNotification(notification);
    }

    @Override
    public void onNotificationRemoved(StatusBarNotification notification) {
        if (notification != null) {
            clearTrackedCall(notification.getKey());
        }
    }

    @Override
    public void onListenerDisconnected() {
        clearActiveCallActions();
        activeIncomingCalls.clear();
        activeCallKey = null;
        clearCallNotification(this);
        super.onListenerDisconnected();
    }

    static void clearCallNotification(Context context) {
        clearActiveCallActions();
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager != null) {
            manager.cancel(CALL_NOTIFICATION_ID);
        }
    }

    static boolean isIncomingCallActive() {
        return activeCallNotificationKey != null;
    }

    static CallActionResult performActiveCallAction(boolean answer) {
        if (!isIncomingCallActive()) {
            return CallActionResult.NO_ACTIVE_CALL;
        }
        PendingIntent action = answer ? activeAnswerAction : activeDeclineAction;
        if (action == null) {
            return CallActionResult.ACTION_UNAVAILABLE;
        }
        try {
            action.send();
            return CallActionResult.DISPATCHED;
        } catch (PendingIntent.CanceledException | SecurityException error) {
            Log.e(TAG, "WhatsApp call action could not be dispatched", error);
            return CallActionResult.FAILED;
        }
    }

    private void handleNotification(StatusBarNotification statusBarNotification) {
        if (statusBarNotification == null || !isWhatsAppPackage(statusBarNotification.getPackageName())) {
            return;
        }

        String key = statusBarNotification.getKey();
        boolean detectionEnabled = getSharedPreferences(PREFS, MODE_PRIVATE)
                .getBoolean(PREF_ENABLED, false);
        Notification notification = statusBarNotification.getNotification();
        if (!detectionEnabled || notification == null) {
            clearTrackedCall(key);
            return;
        }
        String title = notification.extras == null ? "" : value(notification.extras.getCharSequence(Notification.EXTRA_TITLE));
        String content = notificationContent(notification);
        boolean ongoing = (notification.flags & Notification.FLAG_ONGOING_EVENT) != 0;
        String[] actionTitles = notification.actions == null
                ? null
                : java.util.Arrays.stream(notification.actions)
                        .map(action -> value(action.title))
                        .toArray(String[]::new);
        boolean hasIncomingActions =
                WhatsAppCallNotificationParser.hasIncomingCallActions(actionTitles);
        String callContent = title + " " + content;
        if (!WhatsAppCallNotificationParser.isIncomingCall(
                ongoing, callContent, hasIncomingActions)) {
            clearTrackedCall(key);
            return;
        }

        boolean firstObservation = !activeIncomingCalls.contains(key);
        if (activeCallKey != null && !activeCallKey.equals(key)) {
            clearTrackedCall(activeCallKey);
        }
        PendingIntent answerAction = notificationAction(notification, actionTitles, true);
        PendingIntent declineAction = notificationAction(notification, actionTitles, false);
        activeCallKey = key;
        activeIncomingCalls.add(key);
        activeCallNotificationKey = key;
        activeAnswerAction = answerAction;
        activeDeclineAction = declineAction;

        String caller = WhatsAppCallNotificationParser.callerLabel(title, callContent);
        caller = resolveSavedContact(caller, callContent);
        showCallerNotification(caller, answerAction, declineAction);
        if (firstObservation) {
            announceCallerIfEnabled(caller);
        }
    }

    private void clearTrackedCall(String key) {
        if (!activeIncomingCalls.remove(key) || !key.equals(activeCallKey)) {
            return;
        }
        activeCallKey = null;
        if (key.equals(activeCallNotificationKey)) {
            clearActiveCallActions();
        }
        clearCallNotification(this);
    }

    private static void clearActiveCallActions() {
        activeCallNotificationKey = null;
        activeAnswerAction = null;
        activeDeclineAction = null;
    }

    private static boolean isWhatsAppPackage(String packageName) {
        return "com.whatsapp".equals(packageName) || "com.whatsapp.w4b".equals(packageName);
    }

    private static String notificationContent(Notification notification) {
        if (notification.extras == null) {
            return "";
        }
        StringBuilder content = new StringBuilder();
        append(content, notification.extras.getCharSequence(Notification.EXTRA_TEXT));
        append(content, notification.extras.getCharSequence(Notification.EXTRA_BIG_TEXT));
        append(content, notification.extras.getCharSequence(Notification.EXTRA_SUB_TEXT));
        CharSequence[] lines = notification.extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES);
        if (lines != null) {
            for (CharSequence line : lines) {
                append(content, line);
            }
        }
        return content.toString();
    }

    private static String value(CharSequence text) {
        return text == null ? "" : text.toString().trim();
    }

    private static void append(StringBuilder content, CharSequence value) {
        if (value != null && value.length() > 0) {
            if (content.length() > 0) {
                content.append(' ');
            }
            content.append(value);
        }
    }

    private String resolveSavedContact(String caller, String notificationContent) {
        String number = WhatsAppCallNotificationParser.extractPhoneNumber(notificationContent);
        if (number.isEmpty() || Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
                && checkSelfPermission(android.Manifest.permission.READ_CONTACTS)
                != PackageManager.PERMISSION_GRANTED) {
            return caller;
        }
        Uri lookupUri = Uri.withAppendedPath(
                ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number));
        try (Cursor cursor = getContentResolver().query(
                lookupUri,
                new String[]{ContactsContract.PhoneLookup.DISPLAY_NAME},
                null,
                null,
                null)) {
            if (cursor != null && cursor.moveToFirst()) {
                String savedName = cursor.getString(0);
                if (savedName != null && !savedName.trim().isEmpty()) {
                    return savedName.trim();
                }
            }
        } catch (SecurityException e) {
            Log.w(TAG, "Contacts access was revoked while resolving a WhatsApp caller");
        } catch (RuntimeException e) {
            Log.w(TAG, "Could not resolve the WhatsApp caller from contacts", e);
        }
        return caller;
    }

    private void showCallerNotification(
            String caller,
            PendingIntent answerAction,
            PendingIntent declineAction
    ) {
        NotificationManager manager = getSystemService(NotificationManager.class);
        if (manager == null) {
            Log.w(TAG, "Notification manager unavailable for WhatsApp caller display");
            return;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(new NotificationChannel(
                    CHANNEL_ID, "WhatsApp incoming calls", NotificationManager.IMPORTANCE_HIGH));
        }
        Intent openApp = new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pendingIntent = PendingIntent.getActivity(
                this,
                CALL_NOTIFICATION_ID,
                openApp,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        NotificationCompat.Builder builder = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.app_logo)
                .setContentTitle(caller)
                .setContentText("Incoming WhatsApp call")
                .setCategory(NotificationCompat.CATEGORY_CALL)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setContentIntent(pendingIntent)
                .setAutoCancel(false)
                .setOngoing(true)
                .setOnlyAlertOnce(true);
        if (answerAction != null) {
            builder.addAction(android.R.drawable.sym_action_call, "Answer", answerAction);
        }
        if (declineAction != null) {
            builder.addAction(android.R.drawable.ic_menu_close_clear_cancel, "Decline", declineAction);
        }
        Notification callNotification = builder.build();
        manager.notify(CALL_NOTIFICATION_ID, callNotification);
    }

    private static PendingIntent notificationAction(
            Notification notification,
            String[] actionTitles,
            boolean answer
    ) {
        int index = WhatsAppCallNotificationParser.findCallActionIndex(actionTitles, answer);
        if (index < 0 || notification.actions == null || index >= notification.actions.length) {
            return null;
        }
        return notification.actions[index].actionIntent;
    }

    private void announceCallerIfEnabled(String caller) {
        if (!getSharedPreferences(PREFS, MODE_PRIVATE)
                .getBoolean("caller_announcements_enabled", false)) {
            return;
        }
        try {
            startService(new Intent(this, OverlayService.class)
                    .setAction(OverlayService.ACTION_ANNOUNCE_WHATSAPP_INCOMING_CALL)
                    .putExtra(OverlayService.EXTRA_WHATSAPP_CALLER_NAME, caller));
        } catch (IllegalStateException e) {
            Log.w(TAG, "Could not start the assistant announcement service");
        } catch (SecurityException e) {
            Log.w(TAG, "Assistant announcement service start was not allowed");
        }
    }
}

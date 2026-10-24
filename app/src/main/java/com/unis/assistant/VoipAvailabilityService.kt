package com.unis.assistant

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import androidx.core.content.ContextCompat
import java.util.concurrent.atomic.AtomicBoolean

class VoipAvailabilityService : Service(), VoipCallCoordinator.Listener {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val enabled = AtomicBoolean(false)
    private var signaling: VoipSignalingClient? = null
    private var coordinator: VoipCallCoordinator? = null
    private var deviceId = ""
    private var reconnectAttempt = 0
    private var currentStatus = "UNIS VoIP is starting."
    private var microphoneForeground = false
    private var callActive = false
    private var aiHandoffEntry: AICallHistoryEntry? = null
    private var aiHandoffAvailable = false
    private var aiCallJoined = false
    private var destroyed = false

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        startAsForeground()
        coordinator = VoipCallCoordinator(this, { signaling }, this)
        UnisVoipConnectionEventsHolder.listener = coordinator
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                setAvailabilityEnabled(false)
                currentStatus = "UNIS calling is disabled."
                publishStatus(currentStatus)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_RECONNECT -> {
                setAvailabilityEnabled(true)
                if (callActive) {
                    currentStatus = "Finish the current UNIS call before changing its signaling server."
                    publishStatus(currentStatus)
                    updateForegroundNotification()
                    return START_STICKY
                }
                signaling?.close()
                signaling = null
                coordinator?.onSignalingDisconnected("UNIS signaling server changed.")
                currentStatus = "Reconnecting to the selected UNIS server…"
                publishStatus(currentStatus)
                connectSignaling()
            }
            ACTION_PLACE_CALL -> coordinator?.placeCall(intent.getStringExtra(EXTRA_PEER_ID).orEmpty())
            ACTION_END -> coordinator?.endCurrentCall()
            ACTION_ANSWER_INCOMING -> coordinator?.answerPendingIncomingCall()
            ACTION_DECLINE_INCOMING -> coordinator?.declinePendingIncomingCall()
            ACTION_JOIN_AI_HANDLED_CALL -> coordinator?.joinAiHandledCall()
            else -> {
                setAvailabilityEnabled(true)
                currentStatus = "Connecting to UNIS…"
                publishStatus(currentStatus)
                connectSignaling()
            }
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        destroyed = true
        setAvailabilityEnabled(false)
        microphoneForeground = false
        callActive = false
        aiHandoffEntry = null
        aiHandoffAvailable = false
        aiCallJoined = false
        mainHandler.removeCallbacksAndMessages(null)
        UnisVoipConnectionEventsHolder.listener = null
        coordinator?.close()
        coordinator = null
        signaling?.close()
        signaling = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        notificationManager().cancel(INCOMING_CALL_NOTIFICATION_ID)
        super.onDestroy()
    }

    override fun onIncomingCall(connection: UnisVoipConnection) {
        if (destroyed) return
        currentStatus = "Incoming UNIS call from ${connection.peerId.take(8)}…"
        publishStatus(currentStatus)
        updateForegroundNotification()
        showIncomingCallNotification(connection.peerId)
    }

    override fun onCallState(message: String) {
        if (destroyed) return
        if (message.startsWith("You joined the call")) {
            aiCallJoined = true
            aiHandoffAvailable = false
        } else if (message.startsWith("Connecting your audio")) {
            aiHandoffAvailable = false
        }
        currentStatus = message
        publishStatus(message)
        updateForegroundNotification()
        if (!message.startsWith("Incoming UNIS call")) {
            notificationManager().cancel(INCOMING_CALL_NOTIFICATION_ID)
        }
    }

    override fun onCallMediaState(active: Boolean, usesMicrophone: Boolean): Boolean {
        if (destroyed) return false
        callActive = active
        if (!active) {
            aiHandoffEntry = null
            aiHandoffAvailable = false
            aiCallJoined = false
        }
        if (active) {
            notificationManager().cancel(INCOMING_CALL_NOTIFICATION_ID)
        }
        val microphoneReady = setMicrophoneForeground(active && usesMicrophone)
        updateForegroundNotification()
        return microphoneReady
    }

    override fun onAiInterviewCompleted(entry: AICallHistoryEntry) {
        if (destroyed || !callActive) return
        aiHandoffEntry = entry
        aiHandoffAvailable = true
        currentStatus = "Caller screened — ready for you to join."
        publishStatus(currentStatus)
        updateForegroundNotification()
    }

    override fun onFailure(message: String, error: Throwable?) {
        mainHandler.post {
            if (destroyed) return@post
            if (error != null) Log.e(TAG, message, error) else Log.w(TAG, message)
            currentStatus = message
            publishStatus(message)
            updateForegroundNotification()
        }
    }

    private fun connectSignaling() {
        if (!enabled.get() || signaling != null) return
        if (ContextCompat.checkSelfPermission(this, android.Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            currentStatus = "Allow microphone access in UNIS VoIP settings."
            setAvailabilityEnabled(false)
            publishStatus(currentStatus)
            stopSelf()
            return
        }
        try {
            val client = VoipSignalingClient(this, object : VoipSignalingClient.Listener {
                override fun onRegistered(deviceId: String, iceServers: List<VoipIceServer>) {
                    mainHandler.post {
                        if (destroyed || !enabled.get()) return@post
                        reconnectAttempt = 0
                        this@VoipAvailabilityService.deviceId = deviceId
                        coordinator?.setIceServers(iceServers)
                        currentStatus = "Available for UNIS calls"
                        publishStatus(currentStatus)
                        updateForegroundNotification()
                    }
                }

                override fun onMessage(message: org.json.JSONObject) {
                    coordinator?.onSignalingMessage(message)
                }

                override fun onDisconnected(message: String) {
                    mainHandler.post {
                        if (destroyed || !enabled.get()) return@post
                        signaling?.close()
                        signaling = null
                        coordinator?.onSignalingDisconnected(message)
                        currentStatus = message
                        publishStatus(message)
                        updateForegroundNotification()
                        if (message.contains("authentication failed", ignoreCase = true) ||
                            message.contains("could not be authenticated", ignoreCase = true) ||
                            message.contains("authentication are required", ignoreCase = true)
                        ) {
                            setAvailabilityEnabled(false)
                            stopSelf()
                        } else {
                            scheduleReconnect()
                        }
                    }
                }
            })
            signaling = client
            client.connect()
        } catch (error: RuntimeException) {
            signaling?.close()
            signaling = null
            Log.e(TAG, "Could not initialize UNIS VoIP signaling", error)
            currentStatus = "Could not initialize UNIS VoIP: ${error.message.orEmpty()}"
            publishStatus(currentStatus)
            updateForegroundNotification()
            scheduleReconnect()
        }
    }

    private fun scheduleReconnect() {
        if (!enabled.get()) return
        mainHandler.removeCallbacks(reconnectRunnable)
        val delaySeconds = (1L shl reconnectAttempt.coerceAtMost(6)).coerceAtMost(60L)
        reconnectAttempt = (reconnectAttempt + 1).coerceAtMost(6)
        mainHandler.postDelayed(reconnectRunnable, delaySeconds * 1_000)
    }

    private val reconnectRunnable = Runnable {
        if (enabled.get()) connectSignaling()
    }

    private fun setAvailabilityEnabled(value: Boolean) {
        enabled.set(value)
        getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ENABLED, value)
            .apply()
    }

    private fun setMicrophoneForeground(active: Boolean): Boolean {
        if (destroyed) return !active
        if (microphoneForeground == active) return true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                when {
                    Build.VERSION.SDK_INT >= 34 -> {
                        val types = ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE or
                            if (active) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0
                        startForeground(FOREGROUND_NOTIFICATION_ID, buildStatusNotification(), types)
                    }
                    active -> startForeground(
                        FOREGROUND_NOTIFICATION_ID,
                        buildStatusNotification(),
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                    )
                    else -> startForeground(FOREGROUND_NOTIFICATION_ID, buildStatusNotification())
                }
            } catch (error: SecurityException) {
                Log.e(TAG, "Could not update UNIS call microphone foreground-service type", error)
                currentStatus = "Android denied microphone access for the UNIS call."
                publishStatus(currentStatus)
                updateForegroundNotification()
                return false
            }
        }
        microphoneForeground = active
        return true
    }

    private fun startAsForeground() {
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(
                    FOREGROUND_NOTIFICATION_ID,
                    buildStatusNotification(),
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(FOREGROUND_NOTIFICATION_ID, buildStatusNotification())
            }
        } catch (error: SecurityException) {
            Log.e(TAG, "Could not start UNIS VoIP foreground service", error)
            stopSelf()
        }
    }

    private fun updateForegroundNotification() {
        notificationManager().notify(FOREGROUND_NOTIFICATION_ID, buildStatusNotification())
    }

    private fun showIncomingCallNotification(peerId: String) {
        val caller = Person.Builder()
            .setName("UNIS caller ${peerId.take(8)}")
            .setImportant(true)
            .build()
        val answerIntent = servicePendingIntent(ACTION_ANSWER_INCOMING, requestCode = 3)
        val declineIntent = servicePendingIntent(ACTION_DECLINE_INCOMING, requestCode = 4)
        val notification = NotificationCompat.Builder(this, INCOMING_CALL_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.sym_call_incoming)
            .setContentTitle("Incoming UNIS call")
            .setContentText("UNIS caller ${peerId.take(8)}")
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setOngoing(true)
            .setAutoCancel(false)
            .setStyle(
                NotificationCompat.CallStyle.forIncomingCall(
                    caller,
                    declineIntent,
                    answerIntent
                )
            )
            .build()
        notificationManager().notify(INCOMING_CALL_NOTIFICATION_ID, notification)
    }

    private fun buildStatusNotification(): Notification {
        val result = aiHandoffEntry
        val caller = result?.callerName?.ifBlank { result.peerId }
            ?: "UNIS caller"
        val purpose = result?.purpose?.name
        val builder = NotificationCompat.Builder(this, STATUS_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.sym_call_incoming)
            .setContentTitle(
                when {
                    result != null && aiCallJoined -> "You joined the UNIS call"
                    result != null -> "Caller screened — tap Join to talk"
                    else -> "UNIS Internet calling"
                }
            )
            .setContentText(
                if (result != null) {
                    "$caller • Purpose: $purpose"
                } else if (deviceId.isNotBlank() && currentStatus == "Available for UNIS calls") {
                    "Available • Address ${deviceId.take(8)}…"
                } else currentStatus
            )
            .setOngoing(true)
            .setCategory(if (result != null) NotificationCompat.CATEGORY_CALL else NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(
                0,
                if (callActive) "Disable availability" else "Disable",
                servicePendingIntent(ACTION_STOP, requestCode = 1)
            )
            .apply {
                if (callActive) {
                    addAction(0, "End call", servicePendingIntent(ACTION_END, requestCode = 2))
                }
                if (callActive && aiHandoffAvailable && !aiCallJoined) {
                    addAction(
                        0,
                        "Join call",
                        servicePendingIntent(ACTION_JOIN_AI_HANDLED_CALL, requestCode = 5)
                    )
                }
            }
        if (callActive && result != null) {
            val person = Person.Builder()
                .setName(caller)
                .setImportant(true)
                .build()
            builder.setStyle(
                NotificationCompat.CallStyle.forOngoingCall(
                    person,
                    servicePendingIntent(ACTION_END, requestCode = 2)
                )
            )
        }
        return builder.build()
    }

    private fun servicePendingIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(this, VoipAvailabilityService::class.java).setAction(action)
        return PendingIntent.getForegroundService(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun notificationManager(): NotificationManager =
        getSystemService(NotificationManager::class.java)
            ?: throw IllegalStateException("Android notification service is unavailable.")

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            notificationManager().createNotificationChannel(
                NotificationChannel(STATUS_CHANNEL_ID, "UNIS call availability", NotificationManager.IMPORTANCE_LOW)
            )
            notificationManager().createNotificationChannel(
                NotificationChannel(
                    INCOMING_CALL_CHANNEL_ID,
                    "Incoming UNIS calls",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Incoming UNIS-to-UNIS call alerts"
                    lockscreenVisibility = Notification.VISIBILITY_PRIVATE
                }
            )
        }
    }

    private fun publishStatus(status: String) {
        getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_STATUS, status)
            .apply()
        sendBroadcast(
            Intent(ACTION_STATUS)
                .setPackage(packageName)
                .putExtra(EXTRA_STATUS, status)
                .putExtra(EXTRA_DEVICE_ID, deviceId)
                .putExtra(EXTRA_ENABLED, enabled.get())
        )
    }

    companion object {
        private const val TAG = "UNIS-VoIP-Service"
        private const val STATUS_CHANNEL_ID = "unis_voip_status_v1"
        private const val INCOMING_CALL_CHANNEL_ID = "unis_voip_incoming_v1"
        private const val FOREGROUND_NOTIFICATION_ID = 7401
        private const val INCOMING_CALL_NOTIFICATION_ID = 7402
        private const val PREFERENCES = "unis_voip_settings"
        private const val KEY_ENABLED = "availability_enabled"
        private const val KEY_AUTO_ANSWER = "auto_answer_incoming_calls"
        private const val KEY_STATUS = "availability_status"
        const val ACTION_STATUS = "com.unis.assistant.voip.STATUS"
        const val ACTION_ENABLE = "com.unis.assistant.voip.ENABLE"
        const val ACTION_STOP = "com.unis.assistant.voip.STOP"
        const val ACTION_RECONNECT = "com.unis.assistant.voip.RECONNECT"
        const val ACTION_PLACE_CALL = "com.unis.assistant.voip.PLACE_CALL"
        const val ACTION_END = "com.unis.assistant.voip.END"
        const val ACTION_ANSWER_INCOMING = "com.unis.assistant.voip.ANSWER_INCOMING"
        const val ACTION_DECLINE_INCOMING = "com.unis.assistant.voip.DECLINE_INCOMING"
        const val ACTION_JOIN_AI_HANDLED_CALL = "com.unis.assistant.voip.JOIN_AI_HANDLED_CALL"
        const val EXTRA_STATUS = "status"
        const val EXTRA_DEVICE_ID = "device_id"
        const val EXTRA_ENABLED = "enabled"
        const val EXTRA_PEER_ID = "peer_id"

        @JvmStatic
        fun isEnabled(context: Context): Boolean =
            context.applicationContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
                .getBoolean(KEY_ENABLED, false)

        @JvmStatic
        fun isAutoAnswerEnabled(context: Context): Boolean =
            context.applicationContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
                .getBoolean(KEY_AUTO_ANSWER, true)

        @JvmStatic
        fun setAutoAnswerEnabled(context: Context, value: Boolean) {
            context.applicationContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_AUTO_ANSWER, value)
                .apply()
        }

        fun getStatus(context: Context): String =
            context.applicationContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
                .getString(KEY_STATUS, null)
                ?: if (isEnabled(context)) "Connecting to UNIS…" else "UNIS calling is disabled."

        @JvmStatic
        fun startAvailability(context: Context) {
            context.applicationContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_ENABLED, true)
                .apply()
            startService(context, ACTION_ENABLE)
        }

        @JvmStatic
        fun stopAvailability(context: Context) {
            context.applicationContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_ENABLED, false)
                .apply()
            startService(context, ACTION_STOP)
        }

        @JvmStatic
        fun reconnectAvailability(context: Context) {
            if (isEnabled(context)) startService(context, ACTION_RECONNECT)
        }

        fun placeCall(context: Context, peerId: String) {
            startService(context, ACTION_PLACE_CALL) { putExtra(EXTRA_PEER_ID, peerId) }
        }

        private fun startService(
            context: Context,
            action: String,
            configure: Intent.() -> Unit = {}
        ) {
            val intent = Intent(context, VoipAvailabilityService::class.java)
                .setAction(action)
                .apply(configure)
            ContextCompat.startForegroundService(context, intent)
        }
    }
}

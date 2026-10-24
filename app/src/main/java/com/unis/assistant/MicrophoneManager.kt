package com.unis.assistant

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import androidx.core.content.ContextCompat
import java.util.concurrent.CopyOnWriteArraySet

internal fun shouldResetAudioModeAfterBluetoothDisconnect(
    currentAudioMode: Int,
    bluetoothCommunicationRouteActive: Boolean
): Boolean {
    return currentAudioMode == AudioManager.MODE_IN_COMMUNICATION &&
        !bluetoothCommunicationRouteActive
}

internal fun shouldUseCommunicationAudioMode(
    currentAudioMode: Int,
    bluetoothCommunicationRouteActive: Boolean
): Boolean {
    return currentAudioMode != AudioManager.MODE_IN_CALL && bluetoothCommunicationRouteActive
}

internal fun shouldUseNormalAudioModeForCallAnnouncement(currentAudioMode: Int): Boolean {
    return currentAudioMode != AudioManager.MODE_IN_CALL
}

internal fun shouldUseNormalAudioModeForAssistantSpeech(currentAudioMode: Int): Boolean {
    return currentAudioMode != AudioManager.MODE_IN_CALL
}

/**
 * Central microphone owner for UNIS.
 *
 * Only one SpeechRecognizer may be active at a time.
 *
 * Modes:
 *  IDLE              - microphone is not owned by UNIS
 *  WAKE_LISTENING    - waiting for the wake word
 *  COMMAND_LISTENING - listening for a normal user command
 *  CALL_LISTENING    - listening for an incoming-call decision
 *
 * IMPORTANT:
 *  - All SpeechRecognizer operations are performed on the main thread.
 *  - A generation number prevents callbacks from an old recognizer
 *    affecting a newer recognizer.
 *  - Starting a new mode synchronously invalidates the previous mode
 *    before creating the new recognizer.
 */
object MicrophoneManager {

    private const val TAG = "UNIS-MicrophoneManager"

    enum class MicMode {
        IDLE,
        WAKE_LISTENING,
        COMMAND_LISTENING,
        CALL_LISTENING
    }

    private fun isBluetoothCommunicationDevice(device: AudioDeviceInfo): Boolean {
        if (device.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO) return true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
            device.type == AudioDeviceInfo.TYPE_HEARING_AID
        ) {
            return true
        }
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            isBluetoothLeCommunicationDevice(device)
    }

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.S)
    private fun isBluetoothLeCommunicationDevice(device: AudioDeviceInfo): Boolean {
        return device.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
            device.type == AudioDeviceInfo.TYPE_BLE_SPEAKER
    }

    private fun isActiveBluetoothCommunicationRoute(manager: AudioManager): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            manager.communicationDevice?.let(::isBluetoothCommunicationDevice) == true
        } else {
            manager.isBluetoothScoOn &&
                manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any {
                    it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
                }
        }
    }

    private fun reconcileBluetoothAudioMode(reason: String) {
        val manager = audioManager ?: return
        try {
            if (manager.mode == AudioManager.MODE_IN_CALL) return
            if (callAnnouncementNormalMode) {
                manager.mode = AudioManager.MODE_NORMAL
                Log.i(TAG, "UNIS/AUDIO: keeping MODE_NORMAL during caller announcement ($reason)")
                return
            }
            val bluetoothRouteActive = isActiveBluetoothCommunicationRoute(manager)
            if (shouldUseCommunicationAudioMode(manager.mode, bluetoothRouteActive)) {
                manager.mode = AudioManager.MODE_IN_COMMUNICATION
                Log.i(TAG, "UNIS/AUDIO: MODE_IN_COMMUNICATION set; Bluetooth route active ($reason)")
                return
            }
            if (!shouldResetAudioModeAfterBluetoothDisconnect(
                    manager.mode,
                    bluetoothRouteActive
                )
            ) {
                return
            }

            if (manager.mode == AudioManager.MODE_IN_COMMUNICATION) {
                if (!ensureNormalAudioMode(reason)) {
                    Log.e(TAG, "UNIS/AUDIO: could not restore MODE_NORMAL ($reason)")
                    return
                }
                Log.i(TAG, "UNIS/AUDIO: MODE_NORMAL restored ($reason)")
            }
        } catch (e: Exception) {
            Log.e(TAG, "UNIS/AUDIO: Bluetooth route mode reconciliation failed ($reason)", e)
        }
    }

    fun synchronizeAudioModeWithBluetoothRoute(reason: String) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            reconcileBluetoothAudioMode(reason)
        } else {
            mainHandler.post { reconcileBluetoothAudioMode(reason) }
        }
    }

    fun beginCallAnnouncementNormalAudioMode(): Boolean {
        callAnnouncementNormalMode = true
        val manager = audioManager ?: run {
            Log.e(TAG, "UNIS/AUDIO: cannot select MODE_NORMAL for caller announcement - AudioManager unavailable")
            return false
        }
        return try {
            val currentMode = manager.mode
            if (!shouldUseNormalAudioModeForCallAnnouncement(currentMode)) {
                Log.w(TAG, "UNIS/AUDIO: preserving MODE_IN_CALL during caller announcement")
                false
            } else {
                manager.mode = AudioManager.MODE_NORMAL
                val normalModeSelected = manager.mode == AudioManager.MODE_NORMAL
                if (normalModeSelected) {
                    Log.i(TAG, "UNIS/AUDIO: MODE_NORMAL selected for caller announcement")
                } else {
                    Log.w(TAG, "UNIS/AUDIO: MODE_NORMAL did not take effect for caller announcement (mode=${manager.mode})")
                }
                normalModeSelected
            }
        } catch (e: Exception) {
            Log.e(TAG, "UNIS/AUDIO: could not select MODE_NORMAL for caller announcement", e)
            false
        }
    }

    fun endCallAnnouncementNormalAudioMode() {
        callAnnouncementNormalMode = false
    }

    enum class HealthState {
        IDLE, INITIALIZING, READY, LISTENING, PROCESSING, RECOVERING, ERROR, STOPPED
    }

    interface HealthListener {
        fun onMicrophoneHealthChanged(state: HealthState, mode: MicMode, generation: Long)
    }

    private val lock = Any()
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var currentMode: MicMode = MicMode.IDLE

    @Volatile
    private var currentGeneration: Long = 0L

    private var context: Context? = null
    private var currentRecognizer: SpeechRecognizer? = null
    private var currentListener: RecognitionListener? = null

    private var audioManager: AudioManager? = null
    private var audioDeviceCallbackRegistered = false
    private var communicationDeviceListenerRegistered = false
    private val audioDeviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
            if (addedDevices.none(::isBluetoothCommunicationDevice)) return
            mainHandler.postDelayed(
                { reconcileBluetoothAudioMode("Bluetooth communication device connected") },
                BLUETOOTH_ROUTE_SETTLE_DELAY_MS
            )
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
            if (removedDevices.none(::isBluetoothCommunicationDevice)) return
            mainHandler.postDelayed(
                { reconcileBluetoothAudioMode("Bluetooth communication device disconnected") },
                BLUETOOTH_ROUTE_SETTLE_DELAY_MS
            )
        }
    }

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.S)
    private fun registerCommunicationDeviceListener(manager: AudioManager, ctx: Context) {
        manager.addOnCommunicationDeviceChangedListener(
            ContextCompat.getMainExecutor(ctx),
            AudioManager.OnCommunicationDeviceChangedListener {
                mainHandler.postDelayed(
                    { reconcileBluetoothAudioMode("active communication route changed") },
                    BLUETOOTH_ROUTE_SETTLE_DELAY_MS
                )
            }
        )
        communicationDeviceListenerRegistered = true
    }

    private var audioFocusRequest: AudioFocusRequest? = null
    private var audioFocusListener: AudioManager.OnAudioFocusChangeListener? = null
    @Volatile private var callAnnouncementNormalMode = false
    private var audioFocusHeld = false
    private var listeningTone: ToneGenerator? = null
    private var rmsLoggedGeneration: Long = -1L

    @Volatile
    private var healthState: HealthState = HealthState.IDLE
    private val healthListeners = CopyOnWriteArraySet<HealthListener>()
    private var lastCallbackAt = 0L
    private var healthWatchdogGeneration: Long = -1L
    private val healthWatchdog = Runnable {
        synchronized(lock) {
            if (healthWatchdogGeneration != currentGeneration || currentMode == MicMode.IDLE) {
                return@Runnable
            }
        }
        runHealthWatchdog()
    }
    private const val HEALTH_CHECK_INTERVAL_MS = 15_000L
    private const val BLUETOOTH_ROUTE_SETTLE_DELAY_MS = 250L
    private const val HEALTH_TIMEOUT_MS = 90_000L
    private const val MAX_RECOVERY_DELAY_MS = 10_000L
    private var recoveryAttempts = 0
    private var recoveryScheduled = false
    private var totalStarts = 0L
    private var totalErrors = 0L
    private var lastStartAt = 0L
    private var lastHealthyCallbackAt = 0L

    /**
     * Initialize once from Application/Service/Activity.
     */
    fun initialize(ctx: Context) {
        val appContext = ctx.applicationContext

        synchronized(lock) {
            if (context == null) {
                context = appContext
            }
            if (audioManager == null) {
                audioManager =
                    appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            }
            if (!audioDeviceCallbackRegistered &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.M &&
                audioManager != null
            ) {
                try {
                    audioManager?.registerAudioDeviceCallback(audioDeviceCallback, mainHandler)
                    audioDeviceCallbackRegistered = true
                } catch (e: RuntimeException) {
                    Log.e(TAG, "UNIS/AUDIO: failed to register Bluetooth route disconnect callback", e)
                }
            }
            val manager = audioManager
            if (!communicationDeviceListenerRegistered &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                manager != null
            ) {
                try {
                    registerCommunicationDeviceListener(manager, appContext)
                } catch (e: RuntimeException) {
                    Log.e(TAG, "UNIS/AUDIO: failed to register communication route listener", e)
                }
            }
            mainHandler.post {
                reconcileBluetoothAudioMode("application audio initialization")
            }
            if (healthState == HealthState.STOPPED) healthState = HealthState.IDLE
        }

        Log.i(TAG, "UNIS/MIC: initialized")
    }

    fun getMode(): MicMode {
        return currentMode
    }

    fun getHealthState(): HealthState = healthState

    fun addHealthListener(listener: HealthListener) {
        healthListeners.add(listener)
    }

    fun removeHealthListener(listener: HealthListener) {
        healthListeners.remove(listener)
    }

    fun diagnostics(): String = synchronized(lock) {
        "state=$healthState mode=$currentMode generation=$currentGeneration " +
            "starts=$totalStarts errors=$totalErrors lastStartAt=$lastStartAt " +
            "lastHealthyCallbackAt=$lastHealthyCallbackAt"
    }

    fun isListening(): Boolean {
        return currentMode != MicMode.IDLE
    }

    fun isCallListening(): Boolean {
        return currentMode == MicMode.CALL_LISTENING
    }

    /**
     * Keep normal assistant audio in MODE_NORMAL unless Bluetooth is the
     * active communication route. MODE_IN_CALL remains owned by telephony.
     */
    fun ensureNormalAudioMode(reason: String): Boolean {
        val manager = audioManager ?: run {
            Log.e(TAG, "UNIS/AUDIO: cannot set MODE_NORMAL for $reason - AudioManager unavailable")
            return false
        }

        return try {
            val currentMode = manager.mode
            if (currentMode == AudioManager.MODE_IN_CALL) {
                Log.w(TAG, "UNIS/AUDIO: preserving MODE_IN_CALL during $reason")
                return false
            }
            if (isActiveBluetoothCommunicationRoute(manager)) {
                if (currentMode != AudioManager.MODE_IN_COMMUNICATION) {
                    manager.mode = AudioManager.MODE_IN_COMMUNICATION
                }
                val routed = manager.mode == AudioManager.MODE_IN_COMMUNICATION
                if (routed) {
                    Log.i(TAG, "UNIS/AUDIO: preserving MODE_IN_COMMUNICATION for active Bluetooth route during $reason")
                }
                return routed
            }
            if (currentMode == AudioManager.MODE_NORMAL) return true
            if (currentMode != AudioManager.MODE_IN_COMMUNICATION) {
                Log.w(TAG, "UNIS/AUDIO: preserving audio mode=$currentMode during $reason")
                return false
            }

            manager.mode = AudioManager.MODE_NORMAL
            val normalized = manager.mode == AudioManager.MODE_NORMAL
            if (normalized) {
                Log.i(TAG, "UNIS/AUDIO: MODE_NORMAL set for $reason (previousMode=$currentMode)")
            } else {
                Log.w(TAG, "UNIS/AUDIO: MODE_NORMAL did not take effect for $reason (mode=${manager.mode})")
            }
            normalized
        } catch (e: Exception) {
            Log.e(TAG, "UNIS/AUDIO: failed to set MODE_NORMAL for $reason", e)
            false
        }
    }

    fun ensureNormalAudioModeForSpeech(reason: String): Boolean {
        val manager = audioManager ?: run {
            Log.e(TAG, "UNIS/AUDIO: cannot set MODE_NORMAL for speech ($reason) - AudioManager unavailable")
            return false
        }

        return try {
            val currentMode = manager.mode
            if (!shouldUseNormalAudioModeForAssistantSpeech(currentMode)) {
                Log.w(TAG, "UNIS/AUDIO: preserving MODE_IN_CALL during assistant speech ($reason)")
                return false
            }
            if (currentMode != AudioManager.MODE_NORMAL) {
                manager.mode = AudioManager.MODE_NORMAL
            }
            val normal = manager.mode == AudioManager.MODE_NORMAL
            if (normal) {
                Log.i(TAG, "UNIS/AUDIO: MODE_NORMAL set for assistant speech ($reason)")
            } else {
                Log.w(TAG, "UNIS/AUDIO: MODE_NORMAL did not take effect for assistant speech ($reason), mode=${manager.mode}")
            }
            normal
        } catch (e: Exception) {
            Log.e(TAG, "UNIS/AUDIO: failed to set MODE_NORMAL for assistant speech ($reason)", e)
            false
        }
    }

    /**
     * Start wake-word recognition.
     *
     * Wake listening is only allowed when the microphone is completely idle.
     */
    fun startWakeListening(listener: RecognitionListener): Long {
        return startListeningInternal(
            mode = MicMode.WAKE_LISTENING,
            listener = listener,
            requestFocus = false,
            allowTakeover = false,
            logReason = "wake",
            recognitionIntent = null
        )
    }

    /**
     * Start normal command recognition.
     *
     * This can take over WAKE_LISTENING because wake recognition must
     * stop before command recognition starts.
     *
     * It will not take over an active CALL_LISTENING session.
     */
    @JvmOverloads
    fun startCommandListening(
        listener: RecognitionListener,
        playReadyTone: Boolean = true,
        liveConversation: Boolean = false,
        playLiveReadyCue: Boolean = false
    ): Long {
        return startCommandListeningInternal(
            listener, null, playReadyTone, liveConversation, playLiveReadyCue
        )
    }

    @JvmOverloads
    fun startCommandListeningWithIntent(
        listener: RecognitionListener,
        recognitionIntent: Intent?,
        playReadyTone: Boolean = true,
        liveConversation: Boolean = false,
        playLiveReadyCue: Boolean = false
    ): Long {
        return startCommandListeningInternal(
            listener, recognitionIntent, playReadyTone, liveConversation, playLiveReadyCue
        )
    }

    private fun startCommandListeningInternal(
        listener: RecognitionListener,
        recognitionIntent: Intent?,
        playReadyTone: Boolean,
        liveConversation: Boolean,
        playLiveReadyCue: Boolean
    ): Long {
        synchronized(lock) {
            if (currentMode == MicMode.CALL_LISTENING) {
                Log.w(TAG, "UNIS/MIC: command start rejected - CALL_LISTENING active")
                return -1L
            }
        }

        return startListeningInternal(
            mode = MicMode.COMMAND_LISTENING,
            listener = listener,
            // SpeechRecognizer's platform/provider session owns audio focus.
            // A second exclusive UNIS request conflicts with Samsung's
            // transcription engine and immediately causes AUDIOFOCUS_LOSS.
            requestFocus = false,
            allowTakeover = true,
            logReason = "command",
            recognitionIntent = recognitionIntent,
            playReadyTone = playReadyTone,
            liveConversation = liveConversation,
            playLiveReadyCue = playLiveReadyCue
        )
    }

    /**
     * Start the dedicated incoming-call listener.
     *
     * This is intentionally separate from normal command listening so the
     * incoming-call flow has a real CALL_LISTENING microphone state.
     *
     * No exclusive audio focus is requested here. During a ringing call,
     * taking exclusive focus can interfere with ringtone/telephony audio.
     */
    fun startCallListening(listener: RecognitionListener): Long {
        return startListeningInternal(
            mode = MicMode.CALL_LISTENING,
            listener = listener,
            requestFocus = false,
            allowTakeover = true,
            logReason = "call",
            recognitionIntent = null
        )
    }

    /**
     * Stop any UNIS microphone mode.
     *
     * When called from the main thread this completes immediately.
     * From another thread cleanup is posted to the main thread.
     */
    fun stopListening(reason: String = "unspecified") {
        val cleanup = Runnable {
            stopListeningOnMainThread(reason)
        }

        if (Looper.myLooper() == Looper.getMainLooper()) {
            cleanup.run()
        } else {
            mainHandler.post(cleanup)
        }
    }

    fun stopCallListening(reason: String = "call_finished") {
        val cleanup = Runnable {
            if (currentMode == MicMode.CALL_LISTENING) {
                stopListeningOnMainThread(reason)
            } else {
                Log.d(
                    TAG,
                    "UNIS/MIC: stopCallListening ignored, mode=$currentMode"
                )
            }
        }

        if (Looper.myLooper() == Looper.getMainLooper()) {
            cleanup.run()
        } else {
            mainHandler.post(cleanup)
        }
    }

    fun restartListeningForLanguageChange() {
        val restart = Runnable {
            val active = synchronized(lock) {
                val listener = currentListener
                if (currentMode == MicMode.IDLE || listener == null) null
                else currentMode to listener
            } ?: return@Runnable

            Log.i(TAG, "UNIS/MIC: restarting ${active.first} with updated recognition language")
            startListeningInternal(
                mode = active.first,
                listener = active.second,
                requestFocus = false,
                allowTakeover = true,
                logReason = "language_change",
                recognitionIntent = null
            )
        }

        if (Looper.myLooper() == Looper.getMainLooper()) {
            restart.run()
        } else {
            mainHandler.post(restart)
        }
    }

    /**
     * Internal start path.
     *
     * All state changes happen before SpeechRecognizer creation. This avoids
     * the old race where stopListening() was still pending while another
     * recognizer was being started.
     */
    private fun startListeningInternal(
        mode: MicMode,
        listener: RecognitionListener,
        requestFocus: Boolean,
        allowTakeover: Boolean,
        logReason: String,
        recognitionIntent: Intent?,
        playReadyTone: Boolean = true,
        liveConversation: Boolean = false,
        playLiveReadyCue: Boolean = false
    ): Long {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            /*
             * A synchronous generation is required by callers. Posting the
             * start here would return failure before the recognizer starts,
             * allowing the caller to clean up while a hidden start remains
             * queued.
             */
            Log.w(
                TAG,
                "UNIS/MIC: $logReason start rejected off main thread; " +
                    "caller should invoke from main thread"
            )
            return -1L
        }

        val appContext: Context
        val generation: Long

        synchronized(lock) {
            appContext = context ?: run {
                Log.e(TAG, "UNIS/MIC: $logReason start failed - not initialized")
                return -1L
            }

            if (!hasRecordAudioPermission(appContext)) {
                Log.e(TAG, "UNIS/MIC: $logReason start failed - RECORD_AUDIO denied")
                return -1L
            }

            if (currentMode != MicMode.IDLE) {
                val staleTimeout = android.os.SystemClock.uptimeMillis() - lastCallbackAt > HEALTH_TIMEOUT_MS
                val staleRecognizer = currentRecognizer == null

                if (!allowTakeover && !staleTimeout && !staleRecognizer) {
                    Log.w(
                        TAG,
                        "UNIS/MIC: $logReason start rejected - " +
                            "mode=$currentMode"
                    )
                    return -1L
                }

                Log.w(
                    TAG,
                    "UNIS/MIC: forcing stale microphone reset before $logReason start; " +
                        "mode=$currentMode staleTimeout=$staleTimeout staleRecognizer=$staleRecognizer"
                )

                // Invalidate the generation before stop/cancel. Some Android
                // recognition services deliver callbacks synchronously here.
                currentGeneration++
                invalidateCurrentRecognizerLocked()
                releaseAudioFocusLocked()

                currentMode = MicMode.IDLE
                currentListener = null
                healthWatchdogGeneration = -1L
                mainHandler.removeCallbacks(healthWatchdog)
            }

            generation = ++currentGeneration
            currentMode = mode
            currentListener = listener
            lastCallbackAt = android.os.SystemClock.uptimeMillis()
            totalStarts++
            lastStartAt = lastCallbackAt
            setHealthStateLocked(HealthState.INITIALIZING, mode, generation)
        }

        if (mode != MicMode.CALL_LISTENING) {
            ensureNormalAudioMode("${mode.name.lowercase()} microphone start")
        }

        if (requestFocus && !requestAudioFocus(generation)) {
            synchronized(lock) {
                if (currentGeneration == generation) {
                    invalidateCurrentRecognizerLocked()
                    currentMode = MicMode.IDLE
                    currentListener = null
                }
            }

            Log.e(TAG, "UNIS/MIC: $logReason start failed - audio focus denied")
            return -1L
        }

        try {
            val recognizer = createConfiguredRecognizer(appContext)

            synchronized(lock) {
                if (currentGeneration != generation ||
                    currentMode != mode ||
                    currentListener !== listener
                ) {
                    try {
                        recognizer.cancel()
                    } catch (_: Exception) {
                    }

                    try {
                        recognizer.destroy()
                    } catch (_: Exception) {
                    }

                    Log.w(
                        TAG,
                        "UNIS/MIC: $logReason recognizer became stale before start"
                    )
                    return -1L
                }

                currentRecognizer = recognizer
            }

            recognizer.setRecognitionListener(
                createGenerationListener(
                    generation = generation,
                    mode = mode,
                    listener = listener,
                    playReadyTone = playReadyTone,
                    playLiveReadyCue = playLiveReadyCue
                )
            )
            recognizer.startListening(
                recognitionIntent ?: createRecognitionIntent(mode, liveConversation)
            )
            scheduleHealthWatchdog(generation)

            Log.i(
                TAG,
                "UNIS/MIC: ${mode.name} STARTED generation=$generation"
            )

            return generation

        } catch (e: Exception) {
            Log.e(
                TAG,
                "UNIS/MIC: $logReason recognizer start failed",
                e
            )

            synchronized(lock) {
                if (currentGeneration == generation) {
                    currentRecognizer = null
                    currentListener = null
                    currentMode = MicMode.IDLE
                    releaseAudioFocusLocked()
                }
            }

            return -1L
        }
    }

    @android.annotation.TargetApi(Build.VERSION_CODES.S)
    private fun createConfiguredRecognizer(appContext: Context): SpeechRecognizer {
        val onDeviceAvailable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            SpeechRecognizer.isOnDeviceRecognitionAvailable(appContext)
        val internetAvailable = SmartSwitchConnectivity.hasValidatedInternet(appContext)
        if (SmartSwitchPolicy.shouldUseOnDeviceRecognition(onDeviceAvailable, internetAvailable)) {
            Log.i(TAG, "UNIS/MIC: creating shared on-device speech recognizer")
            return SpeechRecognizer.createOnDeviceSpeechRecognizer(appContext)
        }

        Log.i(TAG, "UNIS/MIC: Smart Switch internetAvailable=$internetAvailable; using the shared system speech provider")
        return SpeechRecognizer.createSpeechRecognizer(appContext)
    }

    /**
     * Must run on the main thread.
     */
    private fun stopListeningOnMainThread(reason: String) {
        val oldMode: MicMode

        synchronized(lock) {
            oldMode = currentMode

            /*
             * Increment first. Any callback already queued from the old
             * recognizer now belongs to an obsolete generation.
             */
            currentGeneration++

            invalidateCurrentRecognizerLocked()
            releaseAudioFocusLocked()

            currentListener = null
            currentMode = MicMode.IDLE
            healthWatchdogGeneration = -1L
            mainHandler.removeCallbacks(healthWatchdog)
            recoveryScheduled = false
            setHealthStateLocked(HealthState.IDLE, MicMode.IDLE, currentGeneration)
        }

        Log.i(
            TAG,
            "UNIS/MIC: STOPPED mode=${oldMode.name} reason=$reason"
        )
        if (oldMode != MicMode.CALL_LISTENING) {
            ensureNormalAudioMode("${oldMode.name.lowercase()} microphone stop")
        }
    }

    /**
     * Must run on the main thread while lock is held.
     */
    private fun invalidateCurrentRecognizerLocked() {
        val recognizer = currentRecognizer
        currentRecognizer = null

        if (recognizer == null) {
            return
        }

        try {
            recognizer.setRecognitionListener(null)
        } catch (_: Exception) {
        }

        try {
            recognizer.stopListening()
        } catch (_: Exception) {
        }

        try {
            recognizer.cancel()
        } catch (_: Exception) {
        }

        try {
            recognizer.destroy()
        } catch (_: Exception) {
        }
    }

    private fun createGenerationListener(
        generation: Long,
        mode: MicMode,
        listener: RecognitionListener,
        playReadyTone: Boolean,
        playLiveReadyCue: Boolean
    ): RecognitionListener {
        fun isCurrent(): Boolean {
            synchronized(lock) {
                return currentGeneration == generation &&
                    currentMode == mode &&
                    currentListener === listener
            }
        }

        return object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                markCallback(generation, HealthState.LISTENING)
                if (playReadyTone) playListeningReadyTone(generation)
                else if (playLiveReadyCue) playListeningReadyTone(generation, ToneGenerator.TONE_PROP_ACK)
                if (isCurrent()) listener.onReadyForSpeech(params)
            }

            override fun onBeginningOfSpeech() {
                markCallback(generation, HealthState.LISTENING)
                if (isCurrent()) listener.onBeginningOfSpeech()
            }

            override fun onRmsChanged(rmsdB: Float) {
                markCallback(generation, HealthState.LISTENING)
                synchronized(lock) {
                    if (rmsLoggedGeneration != generation) {
                        rmsLoggedGeneration = generation
                        Log.i(TAG, "UNIS/MIC: RMS callback received generation=$generation rms=$rmsdB")
                    }
                }
                if (isCurrent()) listener.onRmsChanged(rmsdB)
            }

            override fun onBufferReceived(buffer: ByteArray?) {
                if (isCurrent()) listener.onBufferReceived(buffer)
            }

            override fun onEndOfSpeech() {
                markCallback(generation, HealthState.PROCESSING)
                if (isCurrent()) listener.onEndOfSpeech()
            }

            override fun onError(error: Int) {
                markCallback(generation, HealthState.ERROR)
                if (isCurrent()) listener.onError(error)
            }

            override fun onResults(results: Bundle?) {
                markCallback(generation, HealthState.PROCESSING)
                if (isCurrent()) listener.onResults(results)
            }

            override fun onPartialResults(partialResults: Bundle?) {
                markCallback(generation, HealthState.LISTENING)
                if (isCurrent()) listener.onPartialResults(partialResults)
            }

            override fun onLanguageDetection(results: Bundle) {
                if (isCurrent()) listener.onLanguageDetection(results)
            }

            override fun onEvent(eventType: Int, params: Bundle?) {
                if (isCurrent()) listener.onEvent(eventType, params)
            }
        }
    }

    private fun setHealthStateLocked(state: HealthState, mode: MicMode, generation: Long) {
        healthState = state
        Log.i(TAG, "UNIS/VOICE state=$state mode=$mode generation=$generation")
        healthListeners.forEach {
            try { it.onMicrophoneHealthChanged(state, mode, generation) } catch (_: Exception) { }
        }
    }

    private fun markCallback(generation: Long, state: HealthState) {
        synchronized(lock) {
            if (generation != currentGeneration || currentMode == MicMode.IDLE) return
            lastCallbackAt = android.os.SystemClock.uptimeMillis()
            lastHealthyCallbackAt = lastCallbackAt
            if (state == HealthState.ERROR) totalErrors++
            setHealthStateLocked(state, currentMode, generation)
        }
    }

    private fun scheduleHealthWatchdog(generation: Long) {
        synchronized(lock) {
            healthWatchdogGeneration = generation
        }
        mainHandler.removeCallbacks(healthWatchdog)
        mainHandler.postDelayed(healthWatchdog, HEALTH_CHECK_INTERVAL_MS)
    }

    private fun playListeningReadyTone(
        generation: Long,
        toneType: Int = ToneGenerator.TONE_PROP_BEEP
    ) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { playListeningReadyTone(generation, toneType) }
            return
        }
        synchronized(lock) {
            if (generation != currentGeneration || currentMode == MicMode.IDLE) return
            try {
                listeningTone?.release()
                listeningTone = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 70).also {
                    it.startTone(toneType, 120)
                }
                mainHandler.postDelayed({
                    synchronized(lock) {
                        listeningTone?.release()
                        listeningTone = null
                    }
                }, 180L)
                Log.i(TAG, "UNIS/MIC: listening-ready tone played generation=$generation")
            } catch (e: Exception) {
                Log.w(TAG, "UNIS/MIC: listening-ready tone unavailable", e)
            }
        }
    }

    private fun runHealthWatchdog() {
        val callback: RecognitionListener?
        val generation: Long
        synchronized(lock) {
            if (currentMode == MicMode.IDLE) return
            generation = currentGeneration
            val silentFor = android.os.SystemClock.uptimeMillis() - lastCallbackAt
            if (silentFor < HEALTH_TIMEOUT_MS) {
                scheduleHealthWatchdog(generation)
                return
            }
            Log.w(TAG, "UNIS/VOICE watchdog detected stale recognizer silentForMs=$silentFor generation=$generation")
            totalErrors++
            setHealthStateLocked(HealthState.ERROR, currentMode, generation)
            lastCallbackAt = android.os.SystemClock.uptimeMillis()
            callback = currentListener
        }

        // Route the failure through the existing mode owners. They already
        // perform mode-specific cleanup and bounded restart decisions.
        try { callback?.onError(SpeechRecognizer.ERROR_CLIENT) } catch (e: Exception) {
            Log.w(TAG, "UNIS/VOICE watchdog error callback failed", e)
        }
        scheduleHealthWatchdog(generation)
    }

    private fun createRecognitionIntent(mode: MicMode, liveConversation: Boolean = false): Intent {
        val preferences = context?.getSharedPreferences("unis_prefs", Context.MODE_PRIVATE)
        val onDeviceAvailable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            context?.let { SpeechRecognizer.isOnDeviceRecognitionAvailable(it) } == true
        val strictOffline = SmartSwitchPolicy.shouldUseOnDeviceRecognition(
            onDeviceAvailable,
            context?.let { SmartSwitchConnectivity.hasValidatedInternet(it) } == true
        )
        val requestedLanguageTag = preferences?.getString(
            RecognitionLanguagePolicy.RECOGNITION_LANGUAGE_PREFERENCE,
            RecognitionLanguagePolicy.DEFAULT_RECOGNITION_LANGUAGE_TAG
        )
            ?.takeIf { it.isNotBlank() }
            ?: RecognitionLanguagePolicy.DEFAULT_RECOGNITION_LANGUAGE_TAG
        // Wake-word listening only needs to recognize the wake phrase. Skip
        // per-utterance language detection there to avoid its extra work.
        val languageDetectionSupported = Build.VERSION.SDK_INT >= 34 &&
            mode != MicMode.WAKE_LISTENING &&
            requestedLanguageTag.equals("auto", ignoreCase = true)
        val languageTag = RecognitionLanguagePolicy.resolveLanguageTag(requestedLanguageTag)
        val automaticLanguage = RecognitionLanguagePolicy.shouldUseAutomaticDetection(
            requestedLanguageTag,
            languageDetectionSupported
        )
        Log.i(
            TAG,
            "UNIS/MIC: recognition language selected=$requestedLanguageTag resolved=$languageTag " +
                "automatic=$automaticLanguage constrained=" +
                "${RecognitionLanguagePolicy.shouldConstrainRecognitionLanguage(requestedLanguageTag)} " +
                "offline=$strictOffline"
        )

        return Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
            )

            if (automaticLanguage && Build.VERSION.SDK_INT >= 34) {
                putExtra("android.speech.extra.ENABLE_LANGUAGE_DETECTION", true)
                putExtra("android.speech.extra.ENABLE_LANGUAGE_SWITCH", true)
                putStringArrayListExtra(
                    "android.speech.extra.LANGUAGE_DETECTION_ALLOWED_LANGUAGES",
                    arrayListOf("en-US", "hi-IN", "ta-IN", "te-IN")
                )
            } else if (RecognitionLanguagePolicy.shouldConstrainRecognitionLanguage(requestedLanguageTag)) {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, languageTag)
            }

            putExtra(
                RecognizerIntent.EXTRA_PARTIAL_RESULTS,
                true
            )

            putExtra(
                RecognizerIntent.EXTRA_PREFER_OFFLINE,
                strictOffline
            )

            putExtra(
                RecognizerIntent.EXTRA_MAX_RESULTS,
                5
            )

            if (mode != MicMode.WAKE_LISTENING &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
            ) {
                putExtra(
                    RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS,
                    if (liveConversation) 900L else 1100L
                )

                putExtra(
                    RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS,
                    if (liveConversation) 450L else 550L
                )

                putExtra(
                    RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS,
                    150L
                )
            } else if (mode != MicMode.WAKE_LISTENING) {
                @Suppress("DEPRECATION")
                putExtra(
                    "android.speech.extra.SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS",
                    if (liveConversation) 900L else 1100L
                )

                @Suppress("DEPRECATION")
                putExtra(
                    "android.speech.extra.SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS",
                    if (liveConversation) 450L else 550L
                )

                @Suppress("DEPRECATION")
                putExtra(
                    "android.speech.extra.SPEECH_INPUT_MINIMUM_LENGTH_MILLIS",
                    150L
                )
            }
        }
    }

    private fun hasRecordAudioPermission(ctx: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            ctx,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    /**
     * Request temporary exclusive focus for normal command listening.
     *
     * CALL_LISTENING deliberately does not use this method.
     */
    private fun requestAudioFocus(generation: Long): Boolean {
        val manager = audioManager ?: return false

        synchronized(lock) {
            if (audioFocusHeld) {
                return true
            }

            val listener = AudioManager.OnAudioFocusChangeListener { change ->
                Log.d(TAG, "UNIS/MIC: audio focus change=$change")

                if (change == AudioManager.AUDIOFOCUS_LOSS ||
                    change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT
                ) {
                    val activeListener = synchronized(lock) {
                        if (currentGeneration == generation &&
                            currentMode == MicMode.COMMAND_LISTENING
                        ) currentListener else null
                    }
                    if (activeListener == null) return@OnAudioFocusChangeListener

                    // Route focus loss through the owning mode. The overlay
                    // retries transient microphone failures with its existing
                    // bounded policy instead of leaving the UI stuck LISTENING.
                    stopListening("audio_focus_lost")
                    mainHandler.post {
                        try { activeListener.onError(SpeechRecognizer.ERROR_AUDIO) } catch (_: Exception) { }
                    }
                }
            }

            audioFocusListener = listener

            return try {
                val result: Int

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    val request = AudioFocusRequest.Builder(
                        AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE
                    )
                        .setAudioAttributes(
                            android.media.AudioAttributes.Builder()
                                .setUsage(
                                    android.media.AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY
                                )
                                .setContentType(
                                    android.media.AudioAttributes.CONTENT_TYPE_SPEECH
                                )
                                .build()
                        )
                        .setAcceptsDelayedFocusGain(false)
                        .setOnAudioFocusChangeListener(listener)
                        .build()

                    audioFocusRequest = request
                    result = manager.requestAudioFocus(request)

                } else {
                    @Suppress("DEPRECATION")
                    result = manager.requestAudioFocus(
                        listener,
                        AudioManager.STREAM_VOICE_CALL,
                        AudioManager.AUDIOFOCUS_GAIN_TRANSIENT
                    )
                }

                if (result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
                    audioFocusHeld = true
                    Log.d(TAG, "UNIS/MIC: audio focus GRANTED")
                    true
                } else {
                    audioFocusListener = null
                    audioFocusRequest = null
                    audioFocusHeld = false

                    Log.w(
                        TAG,
                        "UNIS/MIC: audio focus DENIED result=$result"
                    )
                    false
                }

            } catch (e: Exception) {
                audioFocusListener = null
                audioFocusRequest = null
                audioFocusHeld = false

                Log.e(TAG, "UNIS/MIC: audio focus request failed", e)
                false
            }
        }
    }

    private fun releaseAudioFocusLocked() {
        if (!audioFocusHeld) {
            return
        }

        val manager = audioManager
        val request = audioFocusRequest
        val listener = audioFocusListener

        try {
            if (manager != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    if (request != null) {
                        manager.abandonAudioFocusRequest(request)
                    }
                } else if (listener != null) {
                    @Suppress("DEPRECATION")
                    manager.abandonAudioFocus(listener)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "UNIS/MIC: audio focus release failed", e)
        } finally {
            audioFocusRequest = null
            audioFocusListener = null
            audioFocusHeld = false
        }

        Log.d(TAG, "UNIS/MIC: audio focus RELEASED")
    }
}

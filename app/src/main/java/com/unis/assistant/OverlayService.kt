
package com.unis.assistant

import android.Manifest
import android.animation.Animator
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.Dialog
import android.telecom.TelecomManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.Outline
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.YuvImage
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.AudioDeviceInfo
import android.view.KeyEvent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.provider.ContactsContract
import android.database.Cursor
import android.graphics.BitmapFactory
import android.graphics.drawable.GradientDrawable
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.telephony.TelephonyManager
import android.telephony.PhoneNumberUtils
import android.text.Layout
import android.text.StaticLayout
import android.util.Log
import android.util.LruCache
import android.util.Size
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowManager
import android.view.ViewOutlineProvider
import android.view.inputmethod.InputMethodManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.view.LayoutInflater
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.annotation.OptIn
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.Calendar
import java.util.Locale
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.Executors
import com.unis.assistant.AssistantState
import com.unis.assistant.StateChangeListener
import com.unis.assistant.AssistantStateManager
import com.unis.assistant.AssistantManager
import com.unis.assistant.MainActivity
import kotlin.math.abs
import kotlin.math.roundToInt
import com.unis.assistant.MicrophoneManager
import com.unis.assistant.tts.TtsVoiceManager
import com.unis.assistant.tts.TtsVoiceModel

class OverlayService : Service(), LifecycleOwner {

    private val TAG = "UNIS-OverlayService"

    private lateinit var windowManager: WindowManager
    private var overlayView: View? = null
    private lateinit var params: WindowManager.LayoutParams

    private val overlayPrefs by lazy {
        getSharedPreferences("unis_overlay", Context.MODE_PRIVATE)
    }

    private var overlayWebView: WebView? = null
    private var overlayIntroView: View? = null
    private var generalOverlayAvatarWebView: WebView? = null
    private var generalOverlayAvatarStyle = "character"
    private var generalOverlayAvatarColor = "#7566ed"
    private var generalOverlayAvatarExpression = "neutral"
    private var overlayResponseCard: LinearLayout? = null
    private var overlayResponseText: TextView? = null
    private var responseTextFloatAnimator: AnimatorSet? = null
    private var overlayResponseImages: LinearLayout? = null
    private var overlayResponseImageViewport: HorizontalScrollView? = null
    private var overlayImageSearchStatus: TextView? = null
    private var overlayRelatedImagesPanel: LinearLayout? = null
    private var overlayRelatedImagesDialog: Dialog? = null
    private var overlayResponseScroll: ScrollView? = null
    private var liveScenePreview: PreviewView? = null
    private var liveConversationPreview: PreviewView? = null
    private var liveScenePreviewContainer: LinearLayout? = null
    private var liveSceneStatus: TextView? = null
    private var overlayResponseHideRunnable: Runnable? = null
    private var overlayResponseSpeechActive = false
    private var overlayCloseDeferredForSpeech = false
    private var overlayHideDeferredForSpeech = false
    private var overlayImagePreviewDialog: Dialog? = null
    private var overlayResponseImageQuery: String? = null
    private var overlayResponseGeneration = 0
    private var overlayImageSearchGeneration: Int? = null
    private var closeAfterOverlayImageSearch = false
    private var overlayImageSearchTimeoutRunnable: Runnable? = null
    private var responseWindowEnabled = false
    private var responseWindowPendingUntilAvatarReady = false
    private var lastOverlayResponseText: String? = null
    private var lastOverlayResponseQuery: String? = null
    private var responseWindowToggle: TextView? = null
    private val overlayMediaExecutor = Executors.newFixedThreadPool(4)
    private val overlayImageCache = object : LruCache<String, android.graphics.Bitmap>(8 * 1024) {
        override fun sizeOf(key: String, value: android.graphics.Bitmap): Int =
            (value.byteCount / 1024).coerceAtLeast(1)
    }
    private var powerButtonIntroPending = false
    private var powerButtonIntroVisible = false
    private var powerButtonGatewayReady = false
    private var powerButtonTransitionAnimator: AnimatorSet? = null
    private var powerButtonPromptMode = false
    private var powerButtonOverlayFromKeyguard = false
    private var pendingCommandAfterIntro = false
    private var normalOverlayNoInputPending = false
    private var powerButtonDropMode = false
    private var powerButtonListeningEnabled = false
    private var waterDropCompletionOutroEnabled = false
    private var continueWaterDropListeningAfterCommand = false
    private var normalOverlayWidth = 0
    private var normalOverlayHeight = 0
    private var musicOverlayActive = false
    private var musicOverlayDismissed = false
    private var assistantManager: AssistantManager? = null
    private var pendingOverlayVoiceReply = false
    private var pendingOverlayVoiceReplyContinueListening = false
    private var pendingOverlayVoiceReplyLanguageTag: String? = null
    private var pendingOverlaySpeechLanguageTag: String? = null
    private var lastOverlayCommandLanguageTag: String? = null
    @Volatile private var liveSceneCameraStartupPending = false
    @Volatile private var liveSceneCameraActive = false
    @Volatile private var liveSceneCameraFromLiveConversation = false
    @Volatile private var liveSceneScanUiVisible = false
    @Volatile private var appConversationModeActive = false
    @Volatile private var appLiveConversationModeActive = false
    @Volatile private var liveConversationSentHome = false
    private var liveSceneHasSpokenFirstResult = false
    @Volatile private var lastLiveSceneDescription: String? = null
    private val liveSceneScanRequested = java.util.concurrent.atomic.AtomicBoolean(false)
    @Volatile private var liveSceneFrameWidth = 0
    @Volatile private var liveSceneFrameHeight = 0
    @Volatile private var lastLiveSceneAnalysisAt = 0L
    private val liveSceneAnalysisBusy = java.util.concurrent.atomic.AtomicBoolean(false)
    private val liveSceneExecutor = Executors.newSingleThreadExecutor()
    private var liveSceneCameraProvider: ProcessCameraProvider? = null
    private var liveScenePreviewUseCase: Preview? = null
    private var liveSceneAnalysisUseCase: ImageAnalysis? = null
    private val lifecycleRegistry by lazy { LifecycleRegistry(this) }
    private var textToSpeech: TextToSpeech? = null
    private var ttsVoiceManager: TtsVoiceManager? = null
    private var textToSpeechReady = false
    @Volatile private var overlaySpeechPlaybackActive = false
    @Volatile private var overlaySpeechQuietUntilElapsed = 0L
    @Volatile private var overlayListenerStartDeferredForSpeech = false
    private val overlaySpeechCooldownListener = object : Runnable {
        override fun run() {
            if (serviceDestroyed) {
                overlayListenerStartDeferredForSpeech = false
                return
            }
            if (overlaySpeechPlaybackActive) {
                mainHandler.postDelayed(this, OVERLAY_SPEECH_RECOGNITION_COOLDOWN_POLL_MS)
                return
            }
            val remainingQuietMs =
                overlaySpeechQuietUntilElapsed - android.os.SystemClock.elapsedRealtime()
            if (remainingQuietMs > 0L) {
                mainHandler.postDelayed(this, remainingQuietMs)
                return
            }
            if (overlayListenerStartDeferredForSpeech) {
                overlayListenerStartDeferredForSpeech = false
                startListeningFromOverlay()
            }
        }
    }
    private var overlayTtsAudioUtteranceId: String? = null
    private var overlayTtsAudioSampleRate = 0
    private var overlayTtsAudioChannelCount = 0
    private var overlayTtsAudioBytesPerSample = 0
    private var overlayTtsAudioByteCount = 0L
    private var pendingCallAnnouncement: String? = null
    private var pendingOverlaySpeech: String? = null
    private var pendingOverlaySpeechCallAudio = false
    private var pendingOverlaySpeechContinuation: (() -> Unit)? = null
    private var pendingOverlaySpeechCloseSession = true
    private var stopAfterOverlaySpeech = false

    private var accessibilityReceiver: BroadcastReceiver? = null
    private var recognizedTextReceiver: BroadcastReceiver? = null
    private var overlayResponseReceiver: BroadcastReceiver? = null
    private var overlayAvatarSpeechReceiver: BroadcastReceiver? = null
    private var commandCompleteReceiver: BroadcastReceiver? = null
    private var overlayWsReceiver: BroadcastReceiver? = null
    private var overlayNavReceiver: BroadcastReceiver? = null
    private var screenReceiver: BroadcastReceiver? = null
    private var receiversRegistered = false

    private var navTitle = "UNIS"
    private var navSubtitle = "Ready"
    private var navState = "READY"
    private var persistentOverlayRequested = false
    private var explicitOverlayRequestActive = false
    private var powerButtonOverlaySessionActive = false
    private var overlayExplicitlyDismissed = false
    private var incomingCallLifecycleActive = false
    private var explicitOverlayForegroundRetryAttempts = 0
    private var explicitOverlayForegroundRetryScheduled = false
    private val explicitOverlayForegroundRetry = object : Runnable {
        override fun run() {
            explicitOverlayForegroundRetryScheduled = false
            if (
                serviceDestroyed ||
                !explicitOverlayRequestActive ||
                overlayExplicitlyDismissed ||
                incomingCallActive ||
                incomingCallLifecycleActive
            ) {
                explicitOverlayForegroundRetryAttempts = 0
                return
            }

            if (MainActivity.isActiveInForeground()) {
                if (explicitOverlayForegroundRetryAttempts >= MAX_EXPLICIT_OVERLAY_FOREGROUND_RETRIES) {
                    explicitOverlayForegroundRetryAttempts = 0
                    Log.w(TAG, "UNIS/OVERLAY: explicit activation remained blocked while MainActivity stayed foreground")
                    return
                }

                explicitOverlayForegroundRetryAttempts += 1
                explicitOverlayForegroundRetryScheduled = true
                mainHandler.postDelayed(this, EXPLICIT_OVERLAY_FOREGROUND_RETRY_DELAY_MS)
                return
            }

            explicitOverlayForegroundRetryAttempts = 0
            if (sessionActive && powerButtonDropMode && powerButtonListeningEnabled) {
                powerButtonIntroPending = true
                pendingCommandAfterIntro = true
            }
            showOverlayPanel()
        }
    }

    /*
     * MICROPHONE STATE
     *
     * There are only two possible active microphone modes:
     *
     * 1. wakeListening = true
     *    Background wake-word listening.
     *
     * 2. commandListening = true
     *    User command listening after overlay activation.
     *
     * They must NEVER be true at the same time.
     */
    private val mainHandler = Handler(Looper.getMainLooper())
    private val callerLookupExecutor = Executors.newSingleThreadExecutor { task ->
        Thread(task, "UNIS-caller-lookup").apply { isDaemon = true }
    }

    private var listening = false
    private var wakeListening = false
    private var commandListening = false
    private var commandRecognizerReady = false
    private var latestCommandPartialText = ""
    private var latestCommandPartialLanguageTag: String? = null
    private var commandRetryCount = 0
    private var callListenerConsecutiveFailures = 0
    private var callListenerCircuitOpen = false
    private var callListenerRestartRunnable: Runnable? = null
    private var useOnDeviceForNextRecognition = false
    private var wakeHandoffInProgress = false
    private var lastAudioLevelAt = 0L
    private var commandAudioFocusRequest: AudioFocusRequest? = null
    private var commandAudioFocusHeld = false
    private var commandAudioFocusListener: AudioManager.OnAudioFocusChangeListener? = null
    private var announcementAudioFocusRequest: AudioFocusRequest? = null
    private var announcementAudioFocusHeld = false
    private var announcementAudioFocusListener: AudioManager.OnAudioFocusChangeListener? = null
    private var announcementPreviousMusicVolume: Int? = null
    private var wakeCpuLock: PowerManager.WakeLock? = null
    private var wakeRestartDelayMs = 500L
    // Keep wake-lock duration tightly bounded to avoid background battery drain
    // while the overlay remains actively listening for wake words.
    private val wakeCpuLockTimeoutMs = 2 * 60 * 1000L
    private val wakeCpuLockRenewalIntervalMs = 90 * 1000L
    private val wakeCpuLockRenewal = object : Runnable {
        override fun run() {
            if (serviceDestroyed || !wakeListening || !wakeEngineEnabled()) {
                releaseWakeCpuLock()
                return
            }
            acquireWakeCpuLockIfEnabled()
        }
    }

    private var serviceDestroyed = false
    @Volatile private var foregroundServiceStarted = false
    private var sessionActive = false
    private var promptInputFocused = false
    private var overlayImeVisible = false
    private var incomingCallActive = false
    private var incomingCallCallbackActive = false
    private var incomingCallOverlayDismissed = false
    private var callConfirmationActive = false
    private var callAnnouncementHandoffComplete = false
    private var callerAnnouncementInFlight = false
    private var callAnnouncementGeneration = 0L
    private var callAnnouncementWatchdog: Runnable? = null
    private var callerAnnouncementLookupFallback: Runnable? = null
    private val callAnnouncementTimeoutMs = 8000L
    private val callerAnnouncementLookupTimeoutMs = 1500L
    private var assistantMessageStateResetRunnable: Runnable? = null

    private var overlayUiReady = false
    private var pendingUiReadyAction: (() -> Unit)? = null
    private var overlayUiReadyTimeout: Runnable? = null
    private var avatarIntroAnimator: AnimatorSet? = null
    private var taskCompletionOutroAnimator: AnimatorSet? = null
    private var taskCompletionOutroRunning = false
    private var taskCompletionOutroGeneration = 0L
    private var avatarPulseAnimator: AnimatorSet? = null
    private var avatarGazeAnimator: AnimatorSet? = null
    private var avatarBlinkRunnable: Runnable? = null
    private var avatarMouthAnimator: ValueAnimator? = null
    private var avatarAudioIntensity = 0f
    private var nativeAvatarExpression = ""

    private var sessionGeneration = 0L

    private val overlayStateListener = object : StateChangeListener {
        override fun onAssistantStateChanged(oldState: AssistantState, newState: AssistantState) {
            val (subtitleText, stateText) = assistantStateDisplay(newState)
            mainHandler.post {
                if (!serviceDestroyed) {
                    if (incomingCallCallbackActive) {
                        syncOverlayStateToCurrentAssistantState()
                    } else {
                        refreshOverlayWidget(navTitle, subtitleText, stateText)
                    }
                    if (newState == AssistantState.IDLE ||
                        newState == AssistantState.OVERLAY_SHOWN ||
                        newState == AssistantState.ERROR ||
                        newState == AssistantState.STOPPED ||
                        newState == AssistantState.CALL_ENDED
                    ) {
                        hideOverlayResponseIfConversationComplete(newState)
                    }
                }
            }
        }
    }

    private fun assistantStateDisplay(state: AssistantState): Pair<String, String> {
        val stateText = when (state) {
            AssistantState.IDLE -> "READY"
            AssistantState.WAKE_DETECTED -> "WAKE_DETECTED"
            AssistantState.OVERLAY_SHOWN -> "READY"
            AssistantState.LISTENING -> "LISTENING"
            AssistantState.PROCESSING -> "PROCESSING"
            AssistantState.EXECUTING -> "EXECUTING"
            AssistantState.SPEAKING -> "SPEAKING"
            AssistantState.ERROR -> "ERROR"
            AssistantState.STOPPED -> "STOPPED"
            AssistantState.INCOMING_CALL -> "CALL"
            AssistantState.ANNOUNCING_CALLER -> "CALL"
            AssistantState.CALL_LISTENING -> "CALL"
            AssistantState.CALL_PROCESSING -> "CALL"
            AssistantState.CALL_ACTIVE -> "CALL"
            AssistantState.CALL_ENDED -> "READY"
        }

        val subtitleText = when (state) {
            AssistantState.IDLE -> "Ready"
            AssistantState.WAKE_DETECTED -> "Wake detected"
            AssistantState.OVERLAY_SHOWN -> "Assistant ready"
            AssistantState.LISTENING -> "Listening"
            AssistantState.PROCESSING -> "Thinking"
            AssistantState.EXECUTING -> "Working"
            AssistantState.SPEAKING -> "Speaking"
            AssistantState.ERROR -> "Error"
            AssistantState.STOPPED -> "Stopped"
            AssistantState.INCOMING_CALL -> "Incoming call"
            AssistantState.ANNOUNCING_CALLER -> "Announcing caller"
            AssistantState.CALL_LISTENING -> "Listening"
            AssistantState.CALL_PROCESSING -> "Processing"
            AssistantState.CALL_ACTIVE -> "Call active"
            AssistantState.CALL_ENDED -> "Ready"
        }

        return subtitleText to stateText
    }

    private fun syncOverlayStateToCurrentAssistantState() {
        if (incomingCallCallbackActive) {
            val prefs = getSharedPreferences("unis_prefs", Context.MODE_PRIVATE)
            val callerName = prefs.getString("incoming_caller_name", "").orEmpty().trim()
            val number = prefs.getString("incoming_number", "").orEmpty().trim()
            val callerLabel = callerName.takeUnless(::isUnknownCallerLabel)
                ?.takeIf(String::isNotBlank)
                ?: number.takeIf(String::isNotBlank)
                ?: "Caller ID unavailable"
            refreshOverlayWidget("CALL BACK", callerLabel, "CALLBACK")
            return
        }
        val currentState = AssistantStateManager.getState()
        val (subtitleText, stateText) = assistantStateDisplay(currentState)
        refreshOverlayWidget(navTitle, subtitleText, stateText)
    }

    private fun showMusicOverlay() {
        if (!ensureOverlayPermission()) return
        val generalOverlayEnabled = OverlayVisibilityPolicy.shouldEnableGeneralOverlay(
            powerButtonOverlaySessionActive && !overlayExplicitlyDismissed,
            liveConversationSentHome && appLiveConversationModeActive
        )
        if (!generalOverlayEnabled ||
            isMainActivityForeground() ||
            isIncomingCallOverlayLifecycleActive()
        ) {
            return
        }
        musicOverlayActive = true
        mainHandler.post {
            try {
                if (serviceDestroyed || isIncomingCallOverlayLifecycleActive() || isMainActivityForeground()) {
                    musicOverlayActive = false
                    if (!serviceDestroyed && isIncomingCallOverlayLifecycleActive()) {
                        Log.i(TAG, "UNIS/CALL: music overlay suppressed during incoming-call lifecycle")
                    }
                    return@post
                }
                if (overlayView == null || overlayView?.parent == null) createOverlay()
                if (overlayView == null || overlayView?.parent == null) {
                    musicOverlayActive = false
                    return@post
                }
                overlayView?.visibility = View.VISIBLE
                overlayWebView?.visibility = View.VISIBLE
                updateResponseWindowToggleVisibility(visible = true)
                params.flags = params.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                windowManager.updateViewLayout(overlayView, params)
                refreshOverlayWidget("UNIS", "Music mode", "MUSIC")
            } catch (e: Exception) {
                musicOverlayActive = false
                Log.w(TAG, "showMusicOverlay failed", e)
            }
        }
    }

    private fun hideMusicOverlay() {
        musicOverlayActive = false
        hideOverlayPanel()
    }

    private fun isIncomingCallOverlayLifecycleActive(): Boolean {
        if (incomingCallActive || incomingCallLifecycleActive || incomingCallCallbackActive) {
            return true
        }
        val prefs = getSharedPreferences("unis_prefs", Context.MODE_PRIVATE)
        return prefs.getBoolean("overlay_call_lifecycle_active", false) ||
            prefs.getBoolean("overlay_call_callback_active", false)
    }

    private fun handleMainActivityVisibility(isForeground: Boolean) {
        if (isForeground) {
            liveConversationSentHome = false
            mainHandler.removeCallbacks(backgroundOverlayVisibilityRunnable)
            mainHandler.removeCallbacks(idleOverlayAutoHideRunnable)
            val prefs = getSharedPreferences("unis_prefs", Context.MODE_PRIVATE)
            if (incomingCallActive || incomingCallCallbackActive) {
                val showCallPanel = OverlayVisibilityPolicy.shouldShowIncomingCallOverlay(
                    prefs
                        .getBoolean("incoming_call_overlay_enabled", false),
                    incomingCallActive
                )
                if (showCallPanel) {
                    showOverlayPanel()
                    Log.i(TAG, "UNIS/CALL: showing enabled incoming-call panel over MainActivity")
                } else {
                    hideOverlayPanel(removeWindow = false)
                    Log.i(TAG, "UNIS/CALL: incoming-call panel disabled while MainActivity is foreground")
                }
                return
            }
            if (OverlayVisibilityPolicy.shouldPreservePowerButtonOverlayDuringActivityTransition(
                    isForeground,
                    explicitOverlayRequestActive,
                    powerButtonIntroPending,
                    overlayExplicitlyDismissed
                )
            ) {
                showOverlayPanel()
                Log.i(TAG, "UNIS/OVERLAY: preserving explicit power-button intro during MainActivity transition")
                return
            }
            val keepConversationSession = OverlayVisibilityPolicy.shouldKeepConversationOverlayVisible(
                liveSceneCameraStartupPending || liveSceneCameraActive,
                appConversationModeActive
            )
            if (keepConversationSession) {
                sessionActive = true
                explicitOverlayRequestActive = true
                overlayExplicitlyDismissed = false
                hideOverlayPanel(removeWindow = false)
                Log.i(TAG, "UNIS/OVERLAY: hidden inside MainActivity while conversation remains active")
                return
            }
            if (explicitOverlayRequestActive && !overlayExplicitlyDismissed) {
                scheduleExplicitOverlayForegroundRetry()
                hideOverlayPanel(
                    removeWindow = false,
                    preservePowerButtonIntro = powerButtonIntroPending
                )
                Log.i(TAG, "UNIS/OVERLAY: kept hidden while UNIS is foreground; pending assistant activation will retry")
                return
            }
            sessionActive = false
            powerButtonPromptMode = false
            explicitOverlayRequestActive = false
            persistExplicitOverlaySession(false)
            pendingUiReadyAction = null
            mainHandler.removeCallbacks(wakeRestartRunnable)
            hideOverlayPanel(removeWindow = false)
            AssistantStateManager.updateState(AssistantState.IDLE)
            Log.i(TAG, "UNIS/OVERLAY: hidden while MainActivity is foreground")
            return
        }

        mainHandler.removeCallbacks(backgroundOverlayVisibilityRunnable)
        mainHandler.postDelayed(
            backgroundOverlayVisibilityRunnable,
            backgroundOverlayShowDelayMs
        )
        Log.d(TAG, "UNIS/OVERLAY: waiting for MainActivity background state to settle")
    }

    private val backgroundOverlayVisibilityRunnable = Runnable {
        if (!MainActivity.isActiveInForeground()) {
            applyMainActivityBackgroundVisibility()
        }
    }

    private fun applyMainActivityBackgroundVisibility() {
        val prefs = getSharedPreferences("unis_prefs", Context.MODE_PRIVATE)
        val callLifecycleActive = incomingCallLifecycleActive ||
            prefs.getBoolean("overlay_call_lifecycle_active", false)
        if (incomingCallActive) return
        if (incomingCallCallbackActive) {
            showOverlayPanel()
            return
        }
        val shouldShow = OverlayVisibilityPolicy.shouldShowOverlayInBackground(
            callLifecycleActive,
            MainActivity.isActiveInForeground(),
            powerButtonOverlaySessionActive,
            liveConversationSentHome && appLiveConversationModeActive,
            overlayExplicitlyDismissed
        )
        if (shouldShow) {
            if (overlayView?.visibility != View.VISIBLE) {
                showOverlayPanel()
            }
        } else {
            hideOverlayPanel(removeWindow = false)
        }
        if (persistentOverlayRequested && wakeEngineEnabled()) {
            startWakeListening()
        }
    }

    private val closeSessionRunnable = Runnable {
        closeAssistantSession(fromIdleTimeout = true)
    }

    private val idleOverlayAutoHideRunnable = Runnable {
        val callLifecycleActive = incomingCallLifecycleActive ||
            getSharedPreferences("unis_prefs", Context.MODE_PRIVATE)
                .getBoolean("overlay_call_lifecycle_active", false)
        if (!OverlayVisibilityPolicy.shouldHideIdleOverlayAfterTimeout(
                sessionActive,
                incomingCallActive,
                callLifecycleActive,
                AssistantStateManager.getState(),
                MainActivity.isActiveInForeground()
            )
        ) {
            Log.i(TAG, "UNIS/OVERLAY: idle auto-hide skipped because the assistant or call is active")
            return@Runnable
        }

        val keepWakeListening = persistentOverlayRequested && wakeEngineEnabled()
        hideOverlayPanel(
            keepWakeListening = keepWakeListening,
            onlyIfIdle = true
        )
    }

    private fun scheduleIdleOverlayAutoHideIfNeeded() {
        mainHandler.removeCallbacks(idleOverlayAutoHideRunnable)
        val callLifecycleActive = incomingCallLifecycleActive ||
            getSharedPreferences("unis_prefs", Context.MODE_PRIVATE)
                .getBoolean("overlay_call_lifecycle_active", false)
        if (!OverlayVisibilityPolicy.shouldHideIdleOverlayAfterTimeout(
                sessionActive,
                incomingCallActive,
                callLifecycleActive,
                AssistantStateManager.getState(),
                MainActivity.isActiveInForeground()
            )
        ) {
            return
        }
        mainHandler.postDelayed(idleOverlayAutoHideRunnable, idleOverlayAutoHideDelayMs)
    }

    private val musicOverlayMonitor = object : Runnable {
        override fun run() {
            if (serviceDestroyed) return
            val audio = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            val playing = audio?.isMusicActive == true
            if (!playing) {
                musicOverlayDismissed = false
                if (musicOverlayActive) hideMusicOverlay()
            } else if (!musicOverlayActive && OverlayVisibilityPolicy.shouldAutoShowMusicOverlay(
                    playing,
                    explicitOverlayRequestActive,
                    musicOverlayDismissed,
                    isIncomingCallOverlayLifecycleActive(),
                    sessionActive,
                    powerButtonIntroPending,
                    powerButtonIntroVisible,
                    isMainActivityForeground()
                )
            ) {
                showMusicOverlay()
            }
            mainHandler.postDelayed(this, 500L)
        }
    }

    private val wakeRestartRunnable = Runnable {
        if (
            !serviceDestroyed &&
            persistentOverlayRequested &&
            wakeEngineEnabled() &&
            !sessionActive &&
            !incomingCallActive &&
            !commandListening &&
            AssistantStateManager.getState() == AssistantState.IDLE
        ) {
            Log.i(TAG, "UNIS/MIC: restarting wake listener after recognizer recovery")
            startWakeListening()
        } else {
            Log.i(TAG, "UNIS/MIC: wake restart skipped by current state")
        }
    }

    private val longPressHandler = Handler(Looper.getMainLooper())

    private val commandIdleCloseDelayMs = 2500L
    private val backgroundOverlayShowDelayMs = 350L
    private val idleOverlayAutoHideDelayMs = 1800L
    private val normalOverlayNoInputStandbyDelayMs = 1800L
    private val waterDropNoInputStandbyDelayMs = 10_000L
    private val normalOverlayNoInputRunnable = Runnable {
        if (!serviceDestroyed && OverlayConversationPolicy.shouldCloseOverlayAfterNoInput(
                sessionActive = sessionActive,
                commandListening = commandListening,
                recognizerReady = commandRecognizerReady,
                incomingCallActive = incomingCallActive
            )
        ) {
            closeNormalOverlayForNoInput()
        }
    }
    private val waterDropNoInputRunnable = Runnable {
        if (
            !serviceDestroyed &&
            sessionActive &&
            powerButtonDropMode &&
            powerButtonListeningEnabled &&
            commandListening &&
            commandRecognizerReady &&
            !incomingCallActive
        ) {
            retryWaterDropListeningAfterNoInput("standby_timeout")
        }
    }
    private val commandTimeoutRunnable = Runnable {
        if (commandListening && commandRecognizerReady) {
            Log.w(TAG, "UNIS/MIC: command listening timeout (inCall=$incomingCallActive)")

            if (incomingCallActive && !serviceDestroyed) {
                // An incoming call must NEVER fall into the normal idle/waiting
                // flow merely because SpeechRecognizer timed out. Keep the call
                // overlay alive and restart the real call listener.
                AssistantStateManager.updateState(AssistantState.CALL_LISTENING)
                stopListeningFromOverlay()
                callListenerConsecutiveFailures = 0
                scheduleIncomingCallListenerRestart("silence_timeout", failedAttempt = false)
            } else {
                val partialCommand = latestCommandPartialText.trim()
                val partialLanguageTag = latestCommandPartialLanguageTag
                latestCommandPartialText = ""
                latestCommandPartialLanguageTag = null
                if (partialCommand.isNotEmpty()) {
                    Log.w(TAG, "UNIS/MIC: final recognition timed out; dispatching captured partial command")
                    if (!incomingCallActive &&
                        OverlayConversationPolicy.isAssistantStopCommand(partialCommand)
                    ) {
                        stopAssistantFromVoiceCommand(partialCommand)
                        return@Runnable
                    }
                    AssistantStateManager.updateState(AssistantState.PROCESSING)
                    stopListeningFromOverlay()
                    sendCommandToMainActivity(partialCommand, partialLanguageTag)
                    return@Runnable
                }
                if (powerButtonDropMode && powerButtonListeningEnabled) {
                    retryWaterDropListeningAfterNoInput("command_timeout")
                    return@Runnable
                }
                AssistantStateManager.updateState(AssistantState.ERROR)
                stopListeningFromOverlay()
                scheduleFollowUpOrClose()
            }
        }
    }

    private fun ensureOverlayForeground() {
        ensureOverlayForeground(
            cameraActive = liveSceneCameraActive,
            microphoneActive = appLiveConversationModeActive ||
                MicrophoneManager.getMode() != MicrophoneManager.MicMode.IDLE
        )
    }

    private fun ensureOverlayForeground(
        cameraActive: Boolean,
        microphoneActive: Boolean
    ): Boolean {
        try {
            createNotificationChannel()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                var foregroundTypes = ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                if (microphoneActive) {
                    foregroundTypes = foregroundTypes or
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                }
                if (cameraActive) {
                    foregroundTypes = foregroundTypes or ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
                }
                startForeground(FOREGROUND_ID, buildNotification(), foregroundTypes)
            } else {
                startForeground(FOREGROUND_ID, buildNotification())
            }
            foregroundServiceStarted = true
            return true
        } catch (e: Exception) {
            foregroundServiceStarted = false
            PlatformDiagnostics.recordError(
                "overlay_foreground_start_failed",
                e,
                "sdk=${Build.VERSION.SDK_INT}"
            )
            Log.e(TAG, "Unable to promote overlay service to foreground", e)
            return false
        }
    }

    override val lifecycle: Lifecycle
        get() = lifecycleRegistry

    private fun requestLiveSceneCameraStartup() {
        if (!responseWindowEnabled) {
            Toast.makeText(this, "Turn the response window on to use live camera preview.", Toast.LENGTH_LONG).show()
            return
        }
        if (liveSceneCameraActive) {
            stopLiveSceneCamera(showStatus = true)
            return
        }
        if (liveSceneCameraStartupPending) return
        liveSceneCameraStartupPending = true
        liveScenePreviewContainer?.visibility = View.VISIBLE
        liveSceneStatus?.text = localizedLiveCameraStatus(cameraOn = false)
        showOverlayConversationCard(localizedCameraStarting(cameraResponseLanguageTag()))
        val request = Intent(this, MainActivity::class.java)
            .setAction(ACTION_REQUEST_LIVE_SCENE_CAMERA)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        try {
            startActivity(request)
        } catch (error: RuntimeException) {
            liveSceneCameraStartupPending = false
            liveSceneStatus?.text = localizedCameraStartupFailed(cameraResponseLanguageTag())
            Log.e(TAG, "Unable to bring UNIS to foreground for camera startup", error)
            showOverlayConversationCard(localizedCameraStartupFailed(cameraResponseLanguageTag()))
        }
    }

    private fun showLiveScenePreviewCard(message: String) {
        if (overlayView?.parent == null) createOverlay()
        val root = overlayView ?: return
        if (root.parent == null) {
            Log.w(TAG, "UNIS/OVERLAY_CAMERA: preview window unavailable")
            return
        }
        liveScenePreviewContainer?.visibility = View.VISIBLE
        liveSceneStatus?.text = localizedLiveCameraStatus(cameraOn = liveSceneCameraActive)
        overlayWebView?.visibility = View.GONE
        overlayIntroView?.visibility = View.GONE
        responseWindowToggle?.visibility = View.GONE
        root.visibility = View.VISIBLE
        params.flags = params.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        restoreOverlayWindowBounds(root, "live scene preview")
        showOverlayConversationCard(message)
    }

    private fun notifyLiveConversationCameraStartFailed() {
        val belongsToLiveConversation = liveSceneCameraFromLiveConversation
        liveSceneCameraFromLiveConversation = false
        if (belongsToLiveConversation) {
            MainActivity.hideLiveScenePreview()
            MainActivity.onLiveSceneCameraStartFailed()
        }
    }

    private fun startLiveSceneCamera() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            liveSceneCameraActive = false
            if (!liveSceneCameraFromLiveConversation) {
                showOverlayConversationCard(localizedCameraPermissionDenied(cameraResponseLanguageTag()))
            }
            Log.w(TAG, "Live camera start rejected because CAMERA permission is not granted")
            notifyLiveConversationCameraStartFailed()
            return
        }

        if (liveSceneCameraFromLiveConversation) {
            val previewView = liveConversationPreview ?: PreviewView(this).apply {
                implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                scaleType = PreviewView.ScaleType.FILL_CENTER
                contentDescription =
                    "Live camera preview; frames are shared with the live assistant for visual questions"
            }.also { liveConversationPreview = it }
            MainActivity.showLiveScenePreview(previewView)
        } else if (overlayView?.parent == null) {
            createOverlay()
        }
        val previewUnavailable = if (liveSceneCameraFromLiveConversation) {
            liveConversationPreview == null
        } else {
            liveScenePreview == null || liveScenePreviewContainer == null
        }
        if (previewUnavailable) {
            val belongsToLiveConversation = liveSceneCameraFromLiveConversation
            liveSceneCameraActive = false
            Log.e(TAG, "Live camera preview view is unavailable; CameraX cannot attach its surface")
            notifyLiveConversationCameraStartFailed()
            if (!belongsToLiveConversation) {
                showOverlayConversationCard(localizedCameraStartupFailed(cameraResponseLanguageTag()))
            }
            return
        }

        liveSceneCameraActive = true
        liveSceneHasSpokenFirstResult = false
        lastLiveSceneDescription = null
        liveSceneFrameWidth = 0
        liveSceneFrameHeight = 0
        lastLiveSceneAnalysisAt = 0L
        liveSceneAnalysisBusy.set(false)
        if (liveSceneCameraFromLiveConversation) {
            MainActivity.showLiveScenePreview(liveConversationPreview!!)
        } else {
            liveScenePreviewContainer?.visibility = View.VISIBLE
            liveSceneStatus?.text = localizedLiveCameraStatus(cameraOn = true)
            showOverlayConversationCard(localizedCameraStarting(cameraResponseLanguageTag()))
        }
        try {
            if (lifecycleRegistry.currentState == Lifecycle.State.CREATED ||
                lifecycleRegistry.currentState == Lifecycle.State.INITIALIZED
            ) {
                lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
            }
            val providerFuture = ProcessCameraProvider.getInstance(this)
            providerFuture.addListener({
                if (!liveSceneCameraActive || serviceDestroyed) return@addListener
                try {
                    val provider = providerFuture.get()
                    val previewView = if (liveSceneCameraFromLiveConversation) {
                        liveConversationPreview
                    } else {
                        liveScenePreview
                    }
                    val preview = Preview.Builder()
                        .setTargetResolution(Size(640, 480))
                        .build()
                        .also { it.setSurfaceProvider(previewView?.surfaceProvider) }
                    val analysis = ImageAnalysis.Builder()
                        .setTargetResolution(Size(640, 480))
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                    analysis.setAnalyzer(liveSceneExecutor, ::analyzeLiveSceneFrame)
                    liveSceneCameraProvider = provider
                    liveScenePreviewUseCase = preview
                    liveSceneAnalysisUseCase = analysis
                    provider.bindToLifecycle(
                        this,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        preview,
                        analysis
                    )
                    liveSceneStatus?.text = localizedLiveCameraStatus(cameraOn = true)
                    if (liveSceneCameraFromLiveConversation) {
                        MainActivity.onLiveSceneCameraStarted()
                    }
                    Log.i(TAG, "UNIS/OVERLAY_CAMERA: live preview started; frame analysis is on-device")
                } catch (error: Exception) {
                    val belongsToLiveConversation = liveSceneCameraFromLiveConversation
                    Log.e(TAG, "Unable to bind the live scene camera", error)
                    notifyLiveConversationCameraStartFailed()
                    stopLiveSceneCamera()
                    liveSceneStatus?.text = localizedCameraStartupFailed(cameraResponseLanguageTag())
                    if (!belongsToLiveConversation) {
                        showOverlayConversationCard(localizedCameraStartupFailed(cameraResponseLanguageTag()))
                    }
                }
            }, ContextCompat.getMainExecutor(this))
        } catch (error: RuntimeException) {
            val belongsToLiveConversation = liveSceneCameraFromLiveConversation
            Log.e(TAG, "Unable to initialize CameraX for live scene analysis", error)
            notifyLiveConversationCameraStartFailed()
            stopLiveSceneCamera()
            if (!belongsToLiveConversation) {
                showOverlayConversationCard(localizedCameraStartupFailed(cameraResponseLanguageTag()))
            }
        }
    }

    @OptIn(markerClass = [ExperimentalGetImage::class])
    private fun analyzeLiveSceneFrame(imageProxy: ImageProxy) {
        val now = android.os.SystemClock.elapsedRealtime()
        val scanRequested = liveSceneScanRequested.get()
        if (!liveSceneCameraActive ||
            (!scanRequested && now - lastLiveSceneAnalysisAt < LIVE_SCENE_ANALYSIS_INTERVAL_MS) ||
            !liveSceneAnalysisBusy.compareAndSet(false, true)
        ) {
            imageProxy.close()
            return
        }
        val requestedScan = liveSceneScanRequested.getAndSet(false)
        lastLiveSceneAnalysisAt = now
        val rotationDegrees = imageProxy.imageInfo.rotationDegrees
        liveSceneFrameWidth = if (rotationDegrees == 90 || rotationDegrees == 270) {
            imageProxy.height
        } else {
            imageProxy.width
        }
        liveSceneFrameHeight = if (rotationDegrees == 90 || rotationDegrees == 270) {
            imageProxy.width
        } else {
            imageProxy.height
        }
        val mediaImage = imageProxy.image
        if (mediaImage == null) {
            imageProxy.close()
            liveSceneAnalysisBusy.set(false)
            return
        }
        val requestedFrameJpeg = if (requestedScan) {
            try {
                imageProxyToJpeg(imageProxy, rotationDegrees)
            } catch (error: Exception) {
                Log.w(TAG, "Could not capture the requested live vision frame", error)
                null
            }
        } else {
            null
        }
        if (liveSceneCameraFromLiveConversation) {
            try {
                val cameraFrame =
                    imageProxyToJpeg(imageProxy, rotationDegrees, maxDimension = 480, quality = 60)
                MainActivity.sendLiveCameraFrame(cameraFrame)
            } catch (error: Exception) {
                Log.w(TAG, "Could not forward a live camera frame to the assistant", error)
            }
            if (requestedScan) {
                if (requestedFrameJpeg != null) {
                    MainActivity.analyzeLiveCameraFrame(requestedFrameJpeg, cameraResponseLanguageTag())
                } else {
                    MainActivity.onLiveCameraFrameCaptureFailed()
                }
            }
            imageProxy.close()
            liveSceneAnalysisBusy.set(false)
            return
        }
        val languageTag = cameraResponseLanguageTag()
        val inputImage = try {
            com.google.mlkit.vision.common.InputImage.fromMediaImage(
                mediaImage,
                rotationDegrees
            )
        } catch (error: IllegalArgumentException) {
            imageProxy.close()
            liveSceneAnalysisBusy.set(false)
            Log.w(TAG, "Could not create local vision input for camera frame", error)
            return
        }
        try {
            val description = try {
                LocalImageAnalysisEngine.analyze(
                    inputImage,
                    imageProxy.width,
                    imageProxy.height,
                    null,
                    languageTag
                )
            } catch (error: Exception) {
                Log.e(TAG, "On-device live scene analysis failed", error)
                null
            }
            if (requestedScan && requestedFrameJpeg != null) {
                MainActivity.analyzeLiveCameraFrame(requestedFrameJpeg, languageTag)
            } else {
                val responseDescription = if (requestedScan) {
                    if (description.isNullOrBlank()) {
                        "I could not capture a camera frame for object identification. Please try scanning again."
                    } else {
                        "I could not capture a frame for a detailed object explanation. " +
                            "On-device visual detections only:\n$description"
                    }
                } else {
                    description
                }
                if (!responseDescription.isNullOrBlank() &&
                    (requestedScan || responseDescription != lastLiveSceneDescription)
                ) {
                    lastLiveSceneDescription = responseDescription
                    val response = if (requestedScan) {
                        responseDescription
                    } else {
                        localizedScenePrefix(languageTag) + responseDescription
                    }
                    mainHandler.post {
                        if (!serviceDestroyed && liveSceneCameraActive) {
                            liveSceneStatus?.text = localizedLiveCameraStatus(cameraOn = true)
                            showOverlayConversationCard(response)
                            MainActivity.onLiveSceneDescription(
                                responseDescription,
                                liveSceneFrameWidth,
                                liveSceneFrameHeight
                            )
                            if (requestedScan || !liveSceneHasSpokenFirstResult) {
                                liveSceneHasSpokenFirstResult = true
                                speakOverlayResponse(
                                    response,
                                    closeSessionAfterSpeech = false,
                                    languageTag = languageTag
                                )
                            }
                        }
                    }
                }
            }
        } finally {
            imageProxy.close()
            liveSceneAnalysisBusy.set(false)
        }
    }

    private fun imageProxyToJpeg(
        imageProxy: ImageProxy,
        rotationDegrees: Int,
        maxDimension: Int = 640,
        quality: Int = 82
    ): ByteArray {
        val width = imageProxy.width
        val height = imageProxy.height
        val planes = imageProxy.planes
        require(width > 0 && height > 0 && planes.size >= 3) {
            "Camera frame does not contain a valid YUV image"
        }

        val chromaWidth = (width + 1) / 2
        val chromaHeight = (height + 1) / 2
        val nv21 = ByteArray(width * height + chromaWidth * chromaHeight * 2)
        copyPlane(planes[0], width, height, nv21, 0, 1)
        var outputOffset = width * height
        val vBuffer = planes[2].buffer.duplicate()
        val uBuffer = planes[1].buffer.duplicate()
        val vBase = vBuffer.position()
        val uBase = uBuffer.position()
        val vRowStride = planes[2].rowStride
        val uRowStride = planes[1].rowStride
        val vPixelStride = planes[2].pixelStride
        val uPixelStride = planes[1].pixelStride
        for (row in 0 until chromaHeight) {
            for (column in 0 until chromaWidth) {
                nv21[outputOffset++] = vBuffer.get(vBase + row * vRowStride + column * vPixelStride)
                nv21[outputOffset++] = uBuffer.get(uBase + row * uRowStride + column * uPixelStride)
            }
        }

        val encoded = ByteArrayOutputStream()
        check(
            YuvImage(nv21, ImageFormat.NV21, width, height, null)
                .compressToJpeg(Rect(0, 0, width, height), quality, encoded)
        ) {
            "Could not encode the live camera frame"
        }
        if (rotationDegrees % 360 == 0 &&
            maxOf(width, height) <= maxDimension
        ) return encoded.toByteArray()

        val sourceBytes = encoded.toByteArray()
        val source = BitmapFactory.decodeByteArray(sourceBytes, 0, sourceBytes.size)
            ?: throw IllegalStateException("Could not decode the live camera frame")
        val rotated = if (rotationDegrees % 360 == 0) {
            source
        } else {
            val matrix = Matrix().apply { postRotate(rotationDegrees.toFloat()) }
            Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
        }
        if (rotated !== source) source.recycle()
        val longestSide = maxOf(rotated.width, rotated.height)
        val resized = if (longestSide > maxDimension) {
            val scale = maxDimension.toFloat() / longestSide
            Bitmap.createScaledBitmap(
                rotated,
                maxOf(1, (rotated.width * scale).toInt()),
                maxOf(1, (rotated.height * scale).toInt()),
                true
            )
        } else {
            rotated
        }
        return try {
            ByteArrayOutputStream().use { output ->
                check(resized.compress(Bitmap.CompressFormat.JPEG, quality, output)) {
                    "Could not encode the rotated live camera frame"
                }
                output.toByteArray()
            }
        } finally {
            if (resized !== rotated) resized.recycle()
            rotated.recycle()
        }
    }

    private fun copyPlane(
        plane: ImageProxy.PlaneProxy,
        width: Int,
        height: Int,
        output: ByteArray,
        outputOffset: Int,
        outputPixelStride: Int
    ) {
        val buffer = plane.buffer.duplicate()
        val base = buffer.position()
        for (row in 0 until height) {
            for (column in 0 until width) {
                output[outputOffset + row * width * outputPixelStride + column * outputPixelStride] =
                    buffer.get(base + row * plane.rowStride + column * plane.pixelStride)
            }
        }
    }

    private fun stopLiveSceneCamera(showStatus: Boolean = false) {
        val hideLiveScanUi = liveSceneScanUiVisible
        val hideInAppPreview = liveSceneCameraFromLiveConversation
        liveSceneScanUiVisible = false
        MainActivity.onLiveSceneCameraStopped()
        if (hideInAppPreview) MainActivity.hideLiveScenePreview()
        liveSceneCameraActive = false
        liveSceneScanRequested.set(false)
        liveSceneFrameWidth = 0
        liveSceneFrameHeight = 0
        liveSceneCameraFromLiveConversation = false
        liveSceneAnalysisUseCase?.clearAnalyzer()
        val preview = liveScenePreviewUseCase
        val analysis = liveSceneAnalysisUseCase
        try {
            if (preview != null && analysis != null) {
                liveSceneCameraProvider?.unbind(preview, analysis)
            } else {
                liveSceneCameraProvider?.unbindAll()
            }
        } catch (error: IllegalStateException) {
            Log.w(TAG, "CameraX resources were already released", error)
        }
        liveScenePreviewUseCase = null
        liveSceneAnalysisUseCase = null
        liveSceneCameraProvider = null
        liveSceneAnalysisBusy.set(false)
        liveSceneHasSpokenFirstResult = false
        lifecycleRegistry.currentState.takeIf { it.isAtLeast(Lifecycle.State.STARTED) }?.let {
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        }
        liveScenePreviewContainer?.visibility = View.GONE
        if (hideLiveScanUi) {
            overlayResponseGeneration++
            overlayResponseHideRunnable?.let(mainHandler::removeCallbacks)
            overlayResponseHideRunnable = null
            stopResponseTextFloatAnimation()
            overlayResponseCard?.animate()?.cancel()
            overlayResponseCard?.visibility = View.GONE
            overlayResponseCard?.alpha = 0f
            resizeOverlayForResponseCard(false)
            overlayView?.visibility = View.GONE
        }
        try {
            ensureOverlayForeground(
                cameraActive = false,
                microphoneActive = MicrophoneManager.getMode() != MicrophoneManager.MicMode.IDLE
            )
        } catch (error: RuntimeException) {
            Log.e(TAG, "Unable to update overlay foreground type after camera stop", error)
        }
        if (!serviceDestroyed) {
            if (showStatus && responseWindowEnabled && overlayView?.visibility == View.VISIBLE) {
                showOverlayConversationCard(localizedCameraStopped(cameraResponseLanguageTag()))
            } else if (overlayResponseCard?.visibility == View.VISIBLE) {
                resizeOverlayForResponseCard(true)
            }
        }
        Log.i(TAG, "UNIS/OVERLAY_CAMERA: live camera stopped")
    }

    private fun cameraResponseLanguageTag(): String {
        val selected = getSharedPreferences("unis_prefs", Context.MODE_PRIVATE)
            .getString("language", "auto")
            .orEmpty()
        if (!selected.equals("auto", ignoreCase = true)) return selected
        return lastOverlayCommandLanguageTag ?: Locale.getDefault().toLanguageTag()
    }

    private fun localizedLiveCameraStatus(cameraOn: Boolean): String {
        val language = cameraResponseLanguageTag().lowercase(Locale.ROOT).substringBefore('-')
        return when (language) {
            "te" -> if (cameraOn) "ప్రత్యక్ష కెమెరా · పరికరంలోనే విశ్లేషణ" else "ప్రత్యక్ష కెమెరాను ప్రారంభించండి"
            "hi" -> if (cameraOn) "लाइव कैमरा · डिवाइस पर विश्लेषण" else "लाइव कैमरा शुरू करें"
            "ta" -> if (cameraOn) "நேரடி கேமரா · சாதனத்திலேயே பகுப்பாய்வு" else "நேரடி கேமராவைத் தொடங்கவும்"
            else -> if (cameraOn) "Live camera · analyzed on this device" else "Start the live camera"
        }
    }

    private fun localizedCameraStarting(languageTag: String): String = when (
        languageTag.lowercase(Locale.ROOT).substringBefore('-')
    ) {
        "te" -> "మీ చుట్టూ ఉన్న దృశ్యాన్ని విశ్లేషించడానికి కెమెరాను ప్రారంభిస్తున్నాను."
        "hi" -> "आसपास का दृश्य देखने के लिए कैमरा शुरू कर रहा हूँ।"
        "ta" -> "சுற்றியுள்ள காட்சியைப் பகுப்பாய்வு செய்ய கேமராவைத் தொடங்குகிறேன்."
        else -> "Starting the camera to analyze your surroundings."
    }

    private fun localizedCameraStartupFailed(languageTag: String): String = when (
        languageTag.lowercase(Locale.ROOT).substringBefore('-')
    ) {
        "te" -> "ప్రత్యక్ష కెమెరాను ప్రారంభించలేకపోయాను. కెమెరా అనుమతి మరియు పరికర లభ్యతను తనిఖీ చేయండి."
        "hi" -> "लाइव कैमरा शुरू नहीं हो सका। कैमरा अनुमति और डिवाइस उपलब्धता जाँचें।"
        "ta" -> "நேரடி கேமராவைத் தொடங்க முடியவில்லை. கேமரா அனுமதி மற்றும் சாதனக் கிடைப்பைச் சரிபார்க்கவும்."
        else -> "I could not start the live camera. Check camera permission and device availability."
    }

    private fun localizedCameraPermissionDenied(languageTag: String): String = when (
        languageTag.lowercase(Locale.ROOT).substringBefore('-')
    ) {
        "te" -> "ప్రత్యక్ష దృశ్య విశ్లేషణకు కెమెరా అనుమతి అవసరం."
        "hi" -> "लाइव दृश्य विश्लेषण के लिए कैमरा अनुमति आवश्यक है।"
        "ta" -> "நேரடி காட்சி பகுப்பாய்விற்கு கேமரா அனுமதி தேவை."
        else -> "Camera permission is required for live scene analysis."
    }

    private fun localizedCameraStopped(languageTag: String): String = when (
        languageTag.lowercase(Locale.ROOT).substringBefore('-')
    ) {
        "te" -> "ప్రత్యక్ష కెమెరా ఆపివేయబడింది. వీడియో ఫ్రేములు పరికరంలోనే ఉండిపోయాయి."
        "hi" -> "लाइव कैमरा बंद है। वीडियो फ़्रेम डिवाइस पर ही रहे।"
        "ta" -> "நேரடி கேமரா நிறுத்தப்பட்டது. வீடியோப் படங்கள் சாதனத்திலேயே இருந்தன."
        else -> "Live camera stopped. Video frames stayed on this device."
    }

    private fun localizedScenePrefix(languageTag: String): String = when (
        languageTag.lowercase(Locale.ROOT).substringBefore('-')
    ) {
        "te" -> "మీ చుట్టూ కనిపిస్తున్న దృశ్యం:\n"
        "hi" -> "आपके आसपास का दृश्य:\n"
        "ta" -> "உங்களைச் சுற்றி காணப்படும் காட்சி:\n"
        else -> "Here is what I can see around you:\n"
    }

    private fun positionOverlayActionButtons() {
        val viewButton = responseWindowToggle
        val viewLayout = viewButton?.layoutParams as? FrameLayout.LayoutParams
        if (viewLayout != null) {
            viewLayout.width = dp(54)
            viewLayout.height = dp(32)
            viewLayout.gravity = Gravity.TOP or Gravity.END
            viewLayout.leftMargin = 0
            viewLayout.rightMargin = dp(62)
            viewLayout.topMargin = dp(24)
            viewButton.layoutParams = viewLayout
        }
    }

    override fun onCreate() {
        super.onCreate()
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        navTitle = getSharedPreferences("unis_prefs", Context.MODE_PRIVATE)
            .getString("assistant_display_name", "UNIS")
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: "UNIS"

        // VoiceInteractionService can enter this service while the app is
        // backgrounded. Promote immediately so Android O+ does not kill it
        // before the overlay and microphone lifecycle is initialized.
        ensureOverlayForeground()

        val appForeground = isMainActivityForeground()
        getSharedPreferences("unis_prefs", Context.MODE_PRIVATE)
            .edit()
            .putBoolean("overlay_priority", !appForeground)
            .putBoolean("app_voice_priority", appForeground)
            .putBoolean("overlay_running", true)
            .apply()

        val startupPrefs = getSharedPreferences("unis_prefs", Context.MODE_PRIVATE)
        overlayExplicitlyDismissed =
            startupPrefs.getBoolean(KEY_TASK_COMPLETION_OVERLAY_DISMISSED, false)
        val persistedIncomingState = startupPrefs.getString("incoming_state", "")
        val persistedCallInProgress = startupPrefs.getBoolean("call_incoming", false) &&
            (persistedIncomingState == TelephonyManager.EXTRA_STATE_RINGING ||
                persistedIncomingState == TelephonyManager.EXTRA_STATE_OFFHOOK)
        val staleCallOverlayState = !persistedCallInProgress &&
            (startupPrefs.getBoolean("overlay_call_callback_active", false) ||
                startupPrefs.getBoolean("overlay_call_lifecycle_active", false))
        incomingCallCallbackActive = false
        incomingCallLifecycleActive = persistedCallInProgress &&
            startupPrefs.getBoolean("overlay_call_lifecycle_active", false)
        val staleExplicitOverlaySession =
            startupPrefs.getBoolean(KEY_EXPLICIT_OVERLAY_SESSION, false) ||
                startupPrefs.getBoolean(KEY_POWER_BUTTON_OVERLAY_SESSION, false)
        powerButtonOverlaySessionActive = false
        if (persistedCallInProgress || staleExplicitOverlaySession) {
            startupPrefs.edit()
                .putBoolean(KEY_EXPLICIT_OVERLAY_SESSION, false)
                .putBoolean(KEY_POWER_BUTTON_OVERLAY_SESSION, false)
                .apply()
        }
        if (staleExplicitOverlaySession) {
            Log.i(TAG, "UNIS/OVERLAY: cleared stale manual activation after service recreation")
        }
        if (staleCallOverlayState) {
            startupPrefs.edit()
                .putBoolean("overlay_call_callback_active", false)
                .putBoolean("overlay_call_lifecycle_active", false)
                .remove("general_overlay_before_incoming_call")
                .apply()
            Log.i(TAG, "UNIS/CALL: cleared ended-call overlay state on service startup")
        }
        // Restore only a previously explicit wake-mode choice after Android
        // recreates the service. Normal app startup keeps the microphone idle.
        persistentOverlayRequested = startupPrefs.getBoolean("wake.engine.enabled", false)
        if (!startupPrefs.contains("overlay.always_on_configured_v1")) {
            startupPrefs.edit()
                .putBoolean("overlay.always_on", false)
                .putBoolean("overlay.always_on_configured_v1", true)
                .apply()
        }
        if (!startupPrefs.contains("overlay.always_on_configured_v2")) {
            startupPrefs.edit()
                .putBoolean("overlay.always_on", false)
                .putBoolean("overlay.always_on_configured_v2", true)
                .apply()
        }
            if (!startupPrefs.contains("wake.engine.configured_v5")) {
                startupPrefs.edit()
                .putBoolean("wake.engine.enabled", false)
                .putBoolean("overlay.always_on", false)
                .putBoolean("wake.engine.configured_v5", true)
                .apply()
            }

        val overlayAllowed = ensureOverlayPermission()
        if (!overlayAllowed) {
            Log.w(TAG, "Overlay permission missing; running background wake listener without visual overlay")
        }

        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.M &&
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.RECORD_AUDIO
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            Log.w(TAG, "Microphone permission missing")
        }

        windowManager =
            getSystemService(Context.WINDOW_SERVICE) as WindowManager

        // Service-only startup must initialize the shared microphone owner too.
        MicrophoneManager.initialize(this)

        createNotificationChannel()

        textToSpeech = TextToSpeech(this, { status ->
            Log.i(TAG, "UNIS/CALL_AUDIO: TTS_INIT status=$status")
            if (status == TextToSpeech.SUCCESS) {
                textToSpeechReady = true
                ttsVoiceManager = TtsVoiceManager(this, textToSpeech)
                Log.i(TAG, "UNIS/CALL_AUDIO: TTS_READY")
                textToSpeech?.language = Locale.getDefault()
                pendingCallAnnouncement?.let { announcement ->
                    pendingCallAnnouncement = null
                    speakCallAnnouncement(announcement)
                }
                pendingOverlaySpeech?.let { response ->
                    val callAudio = pendingOverlaySpeechCallAudio
                    val continuation = pendingOverlaySpeechContinuation
                    val closeSessionAfterSpeech = pendingOverlaySpeechCloseSession
                    val languageTag = pendingOverlaySpeechLanguageTag
                    pendingOverlaySpeech = null
                    pendingOverlaySpeechCallAudio = false
                    pendingOverlaySpeechContinuation = null
                    pendingOverlaySpeechCloseSession = true
                    pendingOverlaySpeechLanguageTag = null
                    speakOverlayResponse(
                        response,
                        callAudio = callAudio,
                        closeSessionAfterSpeech = closeSessionAfterSpeech,
                        afterSpeech = continuation,
                        languageTag = languageTag
                    )
                }
            } else {
                textToSpeechReady = false
                pendingCallAnnouncement = null
                releaseAnnouncementAudioFocus()
                val continuation = pendingOverlaySpeechContinuation
                if (pendingOverlaySpeech != null) {
                    updateOverlayResponseSpeechState(false)
                }
                pendingOverlaySpeech = null
                pendingOverlaySpeechCallAudio = false
                pendingOverlaySpeechContinuation = null
                if (continuation != null) {
                    mainHandler.post(continuation)
                } else {
                    mainHandler.postDelayed({
                        if (!serviceDestroyed && incomingCallActive && !commandListening) {
                            startListeningFromOverlay()
                        }
                    }, 300L)
                }
            }
        })

        AssistantStateManager.addListener(overlayStateListener)

        if (overlayAllowed) {
            createOverlay()
            mainHandler.removeCallbacks(musicOverlayMonitor)
            mainHandler.post(musicOverlayMonitor)
            syncOverlayStateToCurrentAssistantState()
            // Recover a ringing call if the service was recreated after the
            // receiver or foreground host delivered the original event.
            val callPrefs = getSharedPreferences("unis_prefs", Context.MODE_PRIVATE)
            if (callPrefs.getBoolean("call_incoming", false) &&
                callPrefs.getString("incoming_state", null) == TelephonyManager.EXTRA_STATE_RINGING
            ) {
                mainHandler.post {
                    if (!serviceDestroyed && !incomingCallActive) {
                        Log.i(TAG, "UNIS/CALL: recovering persisted RINGING event")
                        val recoveryIntent = Intent(this, OverlayService::class.java)
                            .setAction(ACTION_INCOMING_CALL_EVENT)
                            .putExtra(
                                TelephonyManager.EXTRA_STATE,
                                TelephonyManager.EXTRA_STATE_RINGING
                            )
                            .putExtra(
                                TelephonyManager.EXTRA_INCOMING_NUMBER,
                                callPrefs.getString("incoming_number", "").orEmpty()
                            )
                        onStartCommand(recoveryIntent, 0, 0)
                    }
                }
            }
        }
    }

    private fun acquireWakeCpuLockIfEnabled() {
        if (!getSharedPreferences("unis_prefs", Context.MODE_PRIVATE)
                .getBoolean("wake.engine.enabled", false)) {
            releaseWakeCpuLock()
            return
        }
        if (!wakeListening || serviceDestroyed) return
        try {
            val powerManager = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
            val lock = wakeCpuLock ?: powerManager.newWakeLock(
                    PowerManager.PARTIAL_WAKE_LOCK,
                    "$packageName:UNISWakeListener"
                ).apply {
                    setReferenceCounted(false)
                    wakeCpuLock = this
                }
            val wasHeld = lock.isHeld
            lock.acquire(wakeCpuLockTimeoutMs)
            mainHandler.removeCallbacks(wakeCpuLockRenewal)
            mainHandler.postDelayed(wakeCpuLockRenewal, wakeCpuLockRenewalIntervalMs)
            if (!wasHeld) {
                Log.i(TAG, "UNIS/POWER: wake CPU lock acquired with scheduled renewal")
            }
        } catch (e: Exception) {
            mainHandler.removeCallbacks(wakeCpuLockRenewal)
            Log.w(TAG, "Unable to acquire wake CPU lock", e)
        }
    }

    private fun releaseWakeCpuLock() {
        mainHandler.removeCallbacks(wakeCpuLockRenewal)
        try {
            wakeCpuLock?.let { if (it.isHeld) it.release() }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to release wake CPU lock", e)
        } finally {
            wakeCpuLock = null
        }
    }

    // ---------------------------------------------------------------------
    // PERMISSIONS
    // ---------------------------------------------------------------------

    private fun isMainActivityForeground(): Boolean {
        return try {
            MainActivity::class.java
                .getMethod("isActiveInForeground")
                .invoke(null) as? Boolean ?: false
        } catch (e: Exception) {
            Log.w(TAG, "UNIS/OVERLAY: foreground state unavailable", e)
            false
        }
    }

    private fun returnToLiveConversation() {
        try {
            startActivity(
                Intent(this, MainActivity::class.java)
                    .addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_SINGLE_TOP or
                            Intent.FLAG_ACTIVITY_CLEAR_TOP
                    )
            )
        } catch (error: RuntimeException) {
            Log.e(TAG, "UNIS/LIVE: could not return to the active Live conversation", error)
        }
    }

    private fun routeCommandToMainActivity(command: String): Boolean {
        return try {
            MainActivity::class.java
                .getMethod("routeOverlayCommand", String::class.java, String::class.java)
                .invoke(null, command, null) as? Boolean ?: false
        } catch (e: Exception) {
            Log.w(TAG, "UNIS/OVERLAY: direct command route unavailable", e)
            false
        }
    }

    private fun routeCommandToMainActivity(command: String, detectedLanguageTag: String?): Boolean {
        return try {
            MainActivity::class.java
                .getMethod("routeOverlayCommand", String::class.java, String::class.java)
                .invoke(null, command, detectedLanguageTag) as? Boolean ?: false
        } catch (e: Exception) {
            Log.w(TAG, "UNIS/OVERLAY: direct command route unavailable", e)
            false
        }
    }

    private fun ensureOverlayPermission(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            return true
        }

        if (Settings.canDrawOverlays(this)) {
            return true
        }

        Log.w(
            TAG,
            "SYSTEM_ALERT_WINDOW permission missing"
        )

        return false
    }

    private fun hasAudioPermission(): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.M ||
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
    }

    private fun ensureAudioPermissionThen(action: () -> Unit) {

        if (hasAudioPermission()) {
            action()
            return
        }

        try {
            val cls =
                Class.forName("com.unis.assistant.MainActivity")

            val field =
                cls.getDeclaredField("activeActivity")

            field.isAccessible = true

            val ref =
                field.get(null) as java.lang.ref.WeakReference<*>

            val activity =
                ref.get() as? android.app.Activity

            if (activity != null) {

                activity.runOnUiThread {

                    try {

                        activity.requestPermissions(
                            arrayOf(Manifest.permission.RECORD_AUDIO),
                            1001
                        )

                        Toast.makeText(
                            this,
                            "Please allow microphone permission",
                            Toast.LENGTH_SHORT
                        ).show()

                    } catch (e: Exception) {

                        Log.w(
                            TAG,
                            "Microphone permission request failed",
                            e
                        )

                        Toast.makeText(this, "Microphone permission is not enabled. Please enable it to use voice assistance.", Toast.LENGTH_LONG).show()
                    }
                }

                return
            }

        } catch (e: Exception) {
            Log.d(
                TAG,
                "MainActivity.activeActivity unavailable: ${e.message}"
            )
        }

        try {

            val intent =
                Intent(
                    this,
                    Class.forName(
                        "com.unis.assistant.MainActivity"
                    )
                )

            intent.addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            )

            intent.putExtra(
                "request_audio_permission",
                true
            )

            startActivity(intent)

        } catch (e: Exception) {

            Log.w(
                TAG,
                "Unable to request microphone permission",
                e
            )

            Toast.makeText(this, "Microphone permission is not enabled. Please enable it to use voice assistance.", Toast.LENGTH_LONG).show()
        }
    }

    private fun openAppSettings() {

        try {

            val intent =
                Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS
                )

            intent.data =
                Uri.parse("package:$packageName")

            intent.addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK
            )

            startActivity(intent)

        } catch (e: Exception) {

            Log.w(
                TAG,
                "openAppSettings failed",
                e
            )
        }
    }

    // ---------------------------------------------------------------------
    // OVERLAY CREATION
    // ---------------------------------------------------------------------

    private fun createOverlay() {

        if (serviceDestroyed) {
            return
        }

        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.M &&
            !Settings.canDrawOverlays(this)
        ) {
            Toast.makeText(
                this,
                "Overlay permission required",
                Toast.LENGTH_SHORT
            ).show()

            stopSelf()
            return
        }

        if (overlayView != null && overlayView?.parent != null) {
            return
        }

        val displayMetrics = resources.displayMetrics
        val availableWidthDp = displayMetrics.widthPixels / displayMetrics.density
        val responsiveOverlayWidthDp = minOf(332f, maxOf(240f, availableWidthDp - 16f))
        val overlayWidth = dp(responsiveOverlayWidthDp.roundToInt())
        // Keep the touch window close to the visible pill so controls beneath it remain clickable.
        val overlayHeight = dp(124)
        normalOverlayWidth = overlayWidth
        normalOverlayHeight = overlayHeight

        val container = FrameLayout(this)

        container.clipChildren = false
        container.clipToPadding = false

        container.setBackgroundColor(
            android.graphics.Color.TRANSPARENT
        )
        container.setOnTouchListener { _, event ->
            if (event.action != MotionEvent.ACTION_OUTSIDE) {
                return@setOnTouchListener false
            }
            if (togglePowerButtonPresentation()) {
                Log.i(TAG, "UNIS/OVERLAY: outside touch switched the active power-button presentation")
                return@setOnTouchListener true
            }
            val prefs = getSharedPreferences("unis_prefs", Context.MODE_PRIVATE)
            val shouldDismiss = OverlayVisibilityPolicy.shouldDismissOverlayOnOutsideTouch(
                prefs.getBoolean("hide_overlay_on_outside_touch", true),
                sessionActive,
                incomingCallActive || incomingCallCallbackActive,
                isIncomingCallOverlayLifecycleActive(),
                AssistantStateManager.getState()
            )
            if (shouldDismiss) {
                overlayExplicitlyDismissed = true
                explicitOverlayRequestActive = false
                persistExplicitOverlaySession(false)
                hideOverlayPanel(
                    keepWakeListening = persistentOverlayRequested && wakeEngineEnabled()
                )
                Log.i(TAG, "UNIS/OVERLAY: hidden after outside touch")
            }
            true
        }

        val web = WebView(this)

        overlayWebView = web

        web.setBackgroundColor(
            android.graphics.Color.TRANSPARENT
        )

        web.setLayerType(
            View.LAYER_TYPE_HARDWARE,
            null
        )

        web.clipToOutline = true

        web.outlineProvider =
            object : ViewOutlineProvider() {

                override fun getOutline(
                    view: View,
                    outline: Outline
                ) {

                    outline.setRoundRect(
                        0,
                        0,
                        view.width,
                        view.height,
                        dp(41).toFloat()
                    )
                }
            }

        val ws = web.settings

        ws.javaScriptEnabled = true
        ws.domStorageEnabled = true
        ws.allowFileAccess = false
        ws.allowContentAccess = false

        ws.mixedContentMode =
            android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW

        web.webViewClient =
            object : WebViewClient() {

                override fun onPageFinished(
                    view: WebView?,
                    url: String?
                ) {

                    super.onPageFinished(view, url)

                    mainHandler.post {
                        onOverlayUiReady()
                    }
                }

                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?
                ): Boolean {

                    val uri =
                        request?.url ?: return true

                    return true
                }
                    }
        /*
         * Correct JavaScript bridge.
         *
         * The original pasted code had uiReady() outside
         * the addJavascriptInterface object. That was invalid.
         */
        web.addJavascriptInterface(
            object {

                @android.webkit.JavascriptInterface
                fun postMessage(msg: String) {

                    try {

                        val intent =
                            Intent(
                                "com.unis.ACTION_OVERLAY_WS"
                            )

                        intent.setPackage(packageName)

                        intent.putExtra(
                            "msg",
                            msg
                        )

                        sendBroadcast(intent)

                    } catch (e: Exception) {

                        Log.w(
                            TAG,
                            "JS postMessage failed",
                            e
                        )
                    }
                }

                @android.webkit.JavascriptInterface
                fun requestAccessibilityContext() {

                    try {

                        val intent =
                            Intent(
                                "com.unis.ACTION_REQUEST_ACCESSIBILITY"
                            )

                        intent.setPackage(packageName)

                        sendBroadcast(intent)

                    } catch (e: Exception) {

                        Log.w(
                            TAG,
                            "Accessibility request failed",
                            e
                        )
                    }
                }

                @android.webkit.JavascriptInterface
                fun uiReady() {

                    mainHandler.post {
                        onOverlayUiReady()
                    }
                }
                                    @android.webkit.JavascriptInterface
                                    fun requestInputFocus() {
                                        promptInputFocused = true
                                        mainHandler.post {
                                            try {
                                                updatePromptOnlyPresentation()
                                                if (commandListening || wakeListening || listening) {
                                                    stopMicrophone("overlay_text_input")
                                                }
                                                params.flags = params.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
                                                windowManager.updateViewLayout(overlayView, params)
                                                overlayWebView?.requestFocus(View.FOCUS_DOWN)
                                                val inputMethod = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                                                inputMethod?.showSoftInput(overlayWebView, InputMethodManager.SHOW_IMPLICIT)
                                            } catch (e: Exception) {
                                                Log.w(TAG, "Overlay input focus failed", e)
                                            }
                                        }
                                    }
                                    @android.webkit.JavascriptInterface
                                    fun releaseInputFocus() {
                                        mainHandler.post {
                                            promptInputFocused = false
                                            updatePromptOnlyPresentation()
                                            val inputMethod = getSystemService(Context.INPUT_METHOD_SERVICE)
                                                as? InputMethodManager
                                            inputMethod?.hideSoftInputFromWindow(
                                                overlayWebView?.windowToken,
                                                0
                                            )
                                            mainHandler.postDelayed({
                                                if (!promptInputFocused) {
                                                    restoreOverlayPositionAfterPromptInput(
                                                        makeNonFocusable = true
                                                    )
                                                }
                                            }, 220L)
                                        }
                                    }

            },
            "UNISOverlayBridge"
        )

        val overlayAvatarStyle = getSharedPreferences("unis_prefs", Context.MODE_PRIVATE)
            .getString("avatar_style", "character")
            ?.takeIf { it == "none" || it == "orb" || it == "boy" || it == "girl" }
            ?: "character"
        generalOverlayAvatarStyle = overlayAvatarStyle
        generalOverlayAvatarColor = getSharedPreferences("unis_prefs", Context.MODE_PRIVATE)
            .getString("avatar_orb_color", "#7566ed")
            ?.takeIf { it.matches(Regex("#[0-9a-fA-F]{6}")) }
            ?.lowercase()
            ?: "#7566ed"

        val page = """
            <!doctype html>
            <html>
            <head>
            <meta name="viewport"
              content="width=device-width,
              initial-scale=1.0,
              maximum-scale=1.0,
              user-scalable=no">

            <style>

            body {
                margin: 0;
                width: 100%;
                height: 100%;
                font-family: sans-serif;
                background: transparent;
                overflow: hidden;
            }

            .nav-shell {
                position: relative;
                box-sizing: border-box;
                width: calc(100% - 12px);
                height: 68px;
                margin: 6px auto 0;
                display: flex;
                align-items: center;
                gap: 7px;
                padding: 0 9px;
                border-radius: 999px;
                background: linear-gradient(135deg, rgba(10,20,34,.78), rgba(18,31,53,.66) 52%, rgba(36,28,67,.72));
                color: #f7fbff;
                border: 1px solid rgba(214,242,255,.24);
                box-shadow:
                    0 12px 28px rgba(0,0,0,.30),
                    inset 0 1px 0 rgba(255,255,255,.18),
                    inset 0 -1px 0 rgba(255,255,255,.05);
                backdrop-filter: blur(24px) saturate(150%);
                -webkit-backdrop-filter: blur(24px) saturate(150%);
                animation: none;
                overflow: hidden;
                isolation: isolate;
                transform: translateZ(0);
                will-change: transform, opacity;
            }

            .nav-shell.idle,
            .nav-shell.idle::before,
            .nav-shell.idle::after {
                animation: none;
            }

            .nav-shell.idle {
                box-shadow:
                    0 12px 28px rgba(0,0,0,.30),
                    inset 0 1px 0 rgba(255,255,255,.18),
                    inset 0 -1px 0 rgba(255,255,255,.05);
            }

            .nav-shell::before,
            .nav-shell::after {
                display: none;
            }

            .nav-shell::before {
                background: linear-gradient(120deg, rgba(88,231,255,.20), rgba(88,231,255,.52), rgba(90,188,255,0), rgba(168,132,255,.18));
                transform: translate3d(0,0,0) rotate(12deg);
                animation: liquidFlow 9s ease-in-out infinite alternate;
            }

            .nav-shell::after {
                inset: auto -12% -18% auto;
                background: linear-gradient(105deg, rgba(168,132,255,.16), rgba(168,132,255,.52), rgba(168,132,255,0), rgba(88,231,255,.18));
                transform: translate3d(0,0,0) rotate(-16deg);
                animation: liquidFlowReverse 11s ease-in-out infinite alternate;
            }

            .water-wave-field {
                position: absolute;
                z-index: 0;
                inset: 0;
                overflow: hidden;
                border-radius: inherit;
                pointer-events: none;
                --voice-brightness: 1;
                background:
                    radial-gradient(ellipse at 42% 125%, rgba(38,150,255,.22), transparent 66%),
                    radial-gradient(ellipse at 82% 112%, rgba(86,220,255,.12), transparent 54%);
            }

            .water-wave-field::before,
            .water-wave-field::after {
                content: "";
                position: absolute;
                z-index: 0;
                width: 120%;
                height: 170%;
                left: -10%;
                top: -35%;
                border-radius: 50%;
                filter: blur(12px);
                opacity: .42;
                pointer-events: none;
                will-change: transform, opacity;
            }

            .water-wave-field::before {
                background:
                    radial-gradient(ellipse at 24% 72%, rgba(37,140,255,.32), transparent 48%),
                    radial-gradient(ellipse at 72% 36%, rgba(88,231,255,.28), transparent 46%);
                animation: overlayCloudDrift 9s ease-in-out infinite alternate;
            }

            .water-wave-field::after {
                background:
                    radial-gradient(ellipse at 36% 38%, rgba(117,164,255,.22), transparent 48%),
                    radial-gradient(ellipse at 84% 70%, rgba(47,177,255,.22), transparent 46%);
                opacity: .3;
                animation: overlayCloudDrift 12s ease-in-out -4s infinite alternate-reverse;
            }

            .water-wave-svg {
                position: absolute;
                z-index: 1;
                inset: 0;
                width: 100%;
                height: 100%;
                overflow: visible;
                filter: brightness(var(--voice-brightness, 1));
                transition: filter 100ms linear;
            }

            .water-stream {
                transform-box: fill-box;
                transform-origin: center;
                will-change: transform;
            }

            .water-stream-far { animation: overlayWaterFlowFar 14s linear infinite; }
            .water-stream-near { animation: overlayWaterFlowNear 9s linear infinite; }
            .water-stream-glint { animation: overlayWaterFlowGlint 11s linear infinite; opacity: .84; }

            .water-deep-top,
            .water-deep-bottom,
            .water-near-top,
            .water-near-bottom,
            .water-glint-start,
            .water-glint-end {
                transition: stop-color .45s ease;
            }

            .nav-shell.listening .water-deep-top { stop-color: #259cff; }
            .nav-shell.listening .water-deep-bottom { stop-color: #174b9a; }
            .nav-shell.listening .water-near-top { stop-color: #56dcff; }
            .nav-shell.listening .water-near-bottom { stop-color: #247fd5; }
            .nav-shell.listening .water-glint-start { stop-color: #e1fbff; }
            .nav-shell.listening .water-glint-end { stop-color: #a2dcff; }

            .nav-shell.speaking .water-deep-top { stop-color: #38a8ff; }
            .nav-shell.speaking .water-deep-bottom { stop-color: #174b9a; }
            .nav-shell.speaking .water-near-top { stop-color: #7dd3fc; }
            .nav-shell.speaking .water-near-bottom { stop-color: #247fd5; }
            .nav-shell.speaking .water-glint-start { stop-color: #e0f7ff; }
            .nav-shell.speaking .water-glint-end { stop-color: #a2dcff; }

            .nav-shell.processing .water-deep-top { stop-color: #dba92d; }
            .nav-shell.processing .water-deep-bottom { stop-color: #80531e; }
            .nav-shell.processing .water-near-top { stop-color: #ffe16a; }
            .nav-shell.processing .water-near-bottom { stop-color: #c48325; }
            .nav-shell.processing .water-glint-start { stop-color: #fff7ce; }
            .nav-shell.processing .water-glint-end { stop-color: #f8d98c; }

            .nav-shell.listening .water-stream-far { animation-duration: 5.2s; }
            .nav-shell.listening .water-stream-near { animation-duration: 3.8s; }
            .nav-shell.listening .water-stream-glint { animation-duration: 4.6s; }

            .nav-shell.speaking .water-wave-svg {
                filter: brightness(1.3) saturate(1.24);
            }

            .nav-shell.speaking .water-stream-far { animation-duration: 2.8s; }
            .nav-shell.speaking .water-stream-near { animation-duration: 2s; }
            .nav-shell.speaking .water-stream-glint { animation-duration: 2.4s; opacity: .94; }
            .nav-shell.speaking .water-wave-field::before,
            .nav-shell.speaking .water-wave-field::after { opacity: .66; animation-duration: 3.2s; }

            .nav-shell.processing .water-stream-far { animation-duration: 8s; }
            .nav-shell.processing .water-stream-near { animation-duration: 6.2s; }
            .nav-shell.listening .water-wave-field::before,
            .nav-shell.listening .water-wave-field::after { opacity: .58; animation-duration: 4.8s; }
            .nav-shell.processing .water-wave-field::before,
            .nav-shell.processing .water-wave-field::after { opacity: .5; animation-duration: 7s; }

            .nav-shell.call-mode .water-wave-field {
                display: none !important;
                visibility: hidden !important;
                opacity: 0 !important;
            }
            }

            @keyframes overlayWaterFlowFar {
                0% { transform: translate3d(0, 0, 0); }
                50% { transform: translate3d(-25%, -1px, 0); }
                100% { transform: translate3d(-50%, 0, 0); }
            }

            @keyframes overlayWaterFlowNear {
                0% { transform: translate3d(0, 1px, 0); }
                50% { transform: translate3d(-25%, -2px, 0); }
                100% { transform: translate3d(-50%, 1px, 0); }
            }

            @keyframes overlayWaterFlowGlint {
                0% { transform: translate3d(0, 0, 0); }
                50% { transform: translate3d(-25%, -1px, 0); }
                100% { transform: translate3d(-50%, 0, 0); }
            }

            @keyframes overlayCloudDrift {
                0% { transform: translate3d(-2%, 2px, 0) scale(.96) rotate(-2deg); }
                50% { transform: translate3d(2%, -2px, 0) scale(1.04) rotate(1deg); }
                100% { transform: translate3d(-1%, 1px, 0) scale(1) rotate(2deg); }
            }

            @media (prefers-reduced-motion: reduce) {
                .water-wave-field::before,
                .water-wave-field::after,
                .water-stream { animation: none !important; }
            }

            @media (prefers-reduced-motion: reduce) {
                .water-stream {
                    animation: none !important;
                    will-change: auto;
                }
            }

            .nav-copy,
            .unis-button,
            .prompt-bar {
                position: relative;
                z-index: 2;
            }

            .nav-copy {
                display: none;
                min-width: 0;
                flex: 0 0 48px;
                order: 3;
            }

            .nav-title { display: none; }
            .nav-subtitle { display: none; }
            .nav-shell.call-mode {
                width: min(360px, 94vw);
                height: 116px;
                padding: 0;
                display: block;
                border-radius: 28px;
                border-color: rgba(248,113,113,.9);
                background: linear-gradient(180deg, rgba(22,17,28,.94), rgba(12,20,33,.96));
                box-shadow:
                    0 18px 42px rgba(0,0,0,.4),
                    0 0 0 1px rgba(255,255,255,.04),
                    0 0 24px rgba(251,113,133,.18),
                    0 0 38px rgba(88,231,255,.08);
                animation: callAura 2.8s ease-in-out infinite;
            }
            .nav-shell.call-mode .nav-copy {
                position: absolute;
                inset: 0;
                display: block;
                width: 100%;
                min-height: 0;
                padding: 0;
                text-align: left;
            }
            .nav-shell.call-mode .nav-title,
            .nav-shell.call-mode .nav-subtitle {
                display: block;
            }
            .nav-shell.call-mode .nav-state {
                display: none;
            }
            .nav-shell.call-mode .nav-title {
                position: absolute;
                left: 14px;
                top: 13px;
                margin: 0;
                font-size: 17px;
                font-weight: 800;
                color: #fff;
                letter-spacing: .08em;
                text-transform: uppercase;
            }
            .nav-shell.call-mode .nav-subtitle {
                position: absolute;
                left: 148px;
                right: 14px;
                top: 17px;
                margin: 0;
                color: #fecaca;
                font-size: 13px;
                font-weight: 700;
                white-space: nowrap;
                overflow: hidden;
                text-overflow: ellipsis;
                max-width: none;
            }
            .nav-shell.call-mode .unis-button {
                position: absolute;
                top: 9px;
                left: 82px;
                transform: none;
                margin: 0;
                width: 54px;
                height: 54px;
                border-radius: 50%;
                background: transparent;
                border: 0;
                box-shadow: none;
                animation: none;
            }
            .nav-shell.call-mode .unis-button .unis-icon {
                width: 44px;
                height: 44px;
            }
            .nav-shell.call-mode .unis-button .overlay-orb-avatar { width: 44px; height: 44px; }
            .nav-shell.call-mode .unis-button .overlay-human-avatar { width: 44px; height: 44px; }
            .nav-shell.call-mode .prompt-bar {
                display: none !important;
            }

            body.prompt-only-mode .nav-shell:not(.call-mode) {
                height: 58px;
                margin-top: 6px;
                padding: 0 8px;
                border-radius: 18px;
            }
            body.prompt-only-mode .nav-shell:not(.call-mode)::before,
            body.prompt-only-mode .nav-shell:not(.call-mode)::after,
            body.prompt-only-mode .nav-shell:not(.call-mode) .water-wave-field,
            body.prompt-only-mode .nav-shell:not(.call-mode) .nav-copy,
            body.prompt-only-mode .nav-shell:not(.call-mode) .unis-button {
                display: none !important;
            }
            body.prompt-only-mode .nav-shell:not(.call-mode) .prompt-bar {
                width: 100%;
                height: 44px;
                flex: 1 1 auto;
            }
            body.prompt-only-mode .nav-shell:not(.call-mode) .prompt-input {
                font-size: 16px;
            }

            .nav-shell.call-mode .call-actions {
                position: absolute;
                left: 10px;
                right: 10px;
                bottom: 8px;
                display: flex;
                align-items: center;
                justify-content: center;
                gap: 8px;
                width: auto;
                height: 42px;
                z-index: 2;
            }

            .nav-shell.call-mode .call-action {
                display: inline-flex;
                align-items: center;
                justify-content: center;
                width: 70px;
                min-width: 0;
                max-width: none;
                height: 38px;
                min-height: 38px;
                flex: 1 1 0;
                border-radius: 12px;
                padding: 0 8px;
                letter-spacing: .06em;
                white-space: nowrap;
            }

            .nav-shell.call-mode .call-wave {
                width: 112px;
                flex: 0 0 112px;
                height: 38px;
            }

            .nav-shell.call-mode .call-wave i {
                animation-duration: 1.05s;
                filter: drop-shadow(0 0 5px rgba(251,113,133,.38));
            }

            .nav-shell.callback-mode .call-wave {
                display: none;
            }

            .nav-shell.callback-mode .call-action {
                max-width: 150px;
            }

            .call-wave {
                display: flex;
                align-items: center;
                justify-content: center;
                gap: 4px;
                height: 34px;
                width: 52px;
                flex: 0 0 52px;
                pointer-events: none;
            }

            .call-wave i {
                display: block;
                width: 4px;
                height: 8px;
                border-radius: 999px;
                background: linear-gradient(180deg, #fecdd3, #fb7185 55%, #f43f5e);
                box-shadow: 0 0 10px rgba(251,113,133,.72);
                transform-origin: center;
                animation: callWave .72s ease-in-out infinite;
            }

            .call-wave i:nth-child(2) { height: 14px; animation-delay: .08s; }
            .call-wave i:nth-child(3) { height: 22px; animation-delay: .16s; }
            .call-wave i:nth-child(4) { height: 16px; animation-delay: .24s; }
            .call-wave i:nth-child(5) { height: 26px; animation-delay: .32s; }
            .call-wave i:nth-child(6) { height: 16px; animation-delay: .40s; }
            .call-wave i:nth-child(7) { height: 22px; animation-delay: .48s; }
            .call-wave i:nth-child(8) { height: 14px; animation-delay: .56s; }
            .call-wave i:nth-child(9) { height: 8px; animation-delay: .64s; }
            .nav-state {
                font-size: 8px;
                letter-spacing: .08em;
                text-transform: uppercase;
                color: #b8a4ff;
                font-weight: 800;
                margin-bottom: 0;
                white-space: nowrap;
            }

            .status-dot {
                display: inline-block;
                width: 7px;
                height: 7px;
                margin-right: 5px;
                border-radius: 50%;
                vertical-align: 1px;
                background: #35d07f;
                box-shadow: 0 0 9px rgba(53,208,127,.9);
                transform-origin: center;
                animation: dotPulse 1.8s ease-in-out infinite;
            }

            .status-dot.listening { background: #58e7ff; box-shadow: 0 0 12px rgba(88,231,255,.95); }
            .status-dot.processing { background: #ffbd4a; box-shadow: 0 0 12px rgba(255,189,74,.9); }
            .status-dot.speaking { background: #ff6b9d; box-shadow: 0 0 12px rgba(255,107,157,.9); }
            .status-dot.error { background: #ff5b5b; box-shadow: 0 0 12px rgba(255,91,91,.9); }

            .nav-title {
                font-size: 18px;
                font-weight: 800;
                line-height: 1.15;
            }

            .nav-subtitle {
                font-size: 12px;
                color: #aab4c7;
                margin-top: 3px;
                white-space: nowrap;
                overflow: hidden;
                text-overflow: ellipsis;
            }

            .voice-bars {
                display: flex;
                align-items: center;
                gap: 3px;
                height: 28px;
            }

            .voice-bars i {
                display: block;
                width: 4px;
                height: 9px;
                border-radius: 5px;
                background: #ffffff;
                animation: voiceBars .72s ease-in-out infinite;
            }

            .voice-bars i:nth-child(2) {
                animation-delay: .12s;
                height: 17px;
            }

            .voice-bars i:nth-child(3) {
                animation-delay: .23s;
                height: 25px;
            }

            .voice-bars i:nth-child(4) {
                animation-delay: .34s;
                height: 14px;
            }

            .voice-bars i:nth-child(5) {
                animation-delay: .45s;
                height: 8px;
            }

            .prompt-bar {
                position: relative;
                isolation: isolate;
                min-width: 0;
                flex: 1;
                height: 38px;
                display: flex;
                align-items: center;
                gap: 7px;
                padding: 4px 6px 4px 10px;
                border: 1px solid rgba(215,244,255,.28);
                border-radius: 24px;
                background: linear-gradient(135deg, rgba(235,250,255,.16), rgba(107,177,235,.08) 52%, rgba(163,135,255,.14));
                box-shadow: inset 0 1px 0 rgba(255,255,255,.34), inset 0 -1px 0 rgba(255,255,255,.06), 0 0 0 1px rgba(88,231,255,.08), 0 8px 20px rgba(0,0,0,.18);
                backdrop-filter: blur(18px) saturate(145%);
                -webkit-backdrop-filter: blur(18px) saturate(145%);
                transition: box-shadow .2s ease, border-color .2s ease, transform .2s ease;
                overflow: hidden;
                order: 1;
            }

            .prompt-orbit-light {
                position: absolute;
                z-index: 0;
                inset: 0;
                box-sizing: border-box;
                padding: 1.5px;
                border-radius: inherit;
                background: conic-gradient(from 0deg, transparent 0deg, #258cff 34deg, #34d399 88deg, #facc15 142deg, #fb923c 194deg, transparent 238deg, transparent 360deg);
                pointer-events: none;
                opacity: 0;
                filter: drop-shadow(0 0 4px rgba(88,231,255,.82));
                -webkit-mask: linear-gradient(#fff 0 0) content-box, linear-gradient(#fff 0 0);
                -webkit-mask-composite: xor;
                mask: linear-gradient(#fff 0 0) content-box, linear-gradient(#fff 0 0);
                mask-composite: exclude;
            }

            .prompt-bar > :not(.prompt-orbit-light) {
                position: relative;
                z-index: 1;
            }

            .nav-shell.listening .prompt-orbit-light,
            .nav-shell.processing .prompt-orbit-light,
            .nav-shell.speaking .prompt-orbit-light,
            .nav-shell.call-mode .prompt-orbit-light {
                opacity: 1;
                animation: promptOrbit 2.4s linear infinite;
            }

            .nav-shell.processing .prompt-orbit-light { animation-duration: 3.2s; }
            .nav-shell.speaking .prompt-orbit-light { animation-duration: 1.8s; }

            @keyframes promptOrbit {
                to { transform: rotate(360deg); }
            }

            .prompt-input {
                min-width: 0;
                flex: 1;
                border: 0;
                outline: 0;
                color: #f7fbff;
                background: transparent;
                font-size: 12px;
            }

            .prompt-input::placeholder { color: #8fa2b8; }

            .prompt-button {
                width: 28px;
                height: 28px;
                flex: 0 0 28px;
                border: 0;
                border-radius: 50%;
                color: #eafcff;
                background: linear-gradient(135deg, rgba(88,231,255,.5), rgba(52,110,255,.75));
                font-size: 16px;
                box-shadow: 0 0 18px rgba(88,231,255,.4);
                transition: transform .14s ease, box-shadow .2s ease;
            }

            .scan-button {
                width: 30px;
                height: 30px;
                flex: 0 0 30px;
                border: 1px solid rgba(88,231,255,.35);
                border-radius: 9px;
                color: #eafcff;
                background: rgba(88,231,255,.16);
                font-size: 15px;
                padding: 0;
                line-height: 1;
            }

            .add-button {
                width: 30px;
                height: 30px;
                flex: 0 0 30px;
                border: 1px solid rgba(168,132,255,.38);
                border-radius: 9px;
                color: #eafcff;
                background: rgba(168,132,255,.16);
                font-size: 18px;
                padding: 0;
                line-height: 1;
            }

            .add-menu {
                display: none;
                position: absolute;
                left: 8px;
                bottom: -74px;
                z-index: 5;
                min-width: 156px;
                padding: 6px;
                border: 1px solid rgba(168,132,255,.55);
                border-radius: 12px;
                background: rgba(12,18,30,.98);
                box-shadow: 0 10px 24px rgba(0,0,0,.55), 0 0 18px rgba(121,77,255,.28);
            }

            .add-menu.open { display: grid; gap: 4px; }
            .add-menu button {
                border: 0;
                border-radius: 8px;
                padding: 8px 10px;
                color: #eafcff;
                background: rgba(88,231,255,.12);
                font-size: 11px;
                text-align: left;
            }
            .add-menu button:active { background: rgba(88,231,255,.28); }

            .prompt-button:active {
                transform: scale(.96);
            }
            .call-actions {
                display: none;
                position: static;
                width: 100%;
                height: 100%;
                justify-content: center;
                align-items: center;
                gap: 8px;
                margin-top: 0;
            }

            .call-action {
                border: 0;
                border-radius: 11px;
                padding: 6px 12px;
                color: white;
                font-weight: 700;
                font-size: 12px;
                min-height: 38px;
                flex: 1 1 0;
                max-width: 112px;
                box-shadow: 0 5px 14px rgba(0,0,0,.28), inset 0 1px 0 rgba(255,255,255,.24);
                transition: transform .16s ease, filter .16s ease, box-shadow .16s ease;
            }

            .call-answer { background: linear-gradient(135deg, #16a34a, #047857); animation: callButtonPulse 1.8s ease-in-out infinite; }
            .call-reject { background: linear-gradient(135deg, #e11d48, #9f1239); }
            .call-action:active { transform: scale(.96); filter: brightness(1.12); }

            .prompt-bar:focus-within {
                border-color: rgba(88,231,255,.72);
                box-shadow: 0 0 16px rgba(88,231,255,.24), inset 0 1px 0 rgba(255,255,255,.06);
                transform: translateY(-1px);
            }

            .unis-button {
                position: relative;
                width: 38px;
                height: 38px;
                flex: 0 0 38px;
                display: grid;
                place-items: center;
                padding: 0;
                border: 0;
                border-radius: 0;
                background: transparent;
                order: 0;
                box-shadow: none;
                transition: transform .18s ease, box-shadow .2s ease;
                animation: none;
            }

            .nav-shell:not(.call-mode) .unis-button {
                border-color: transparent;
                background: transparent;
                box-shadow: none;
                animation: none;
            }

            .unis-button:hover {
                transform: translateY(-1px);
            }

            .unis-icon {
                position: relative;
                z-index: 2;
                width: 30px;
                height: 30px;
                overflow: visible;
                transform-origin: center;
                filter: none;
                order: 1;
                transition: transform 100ms ease-out;
            }
            .overlay-orb-avatar { display: none; width: 34px; height: 34px; overflow: visible; filter: drop-shadow(0 2px 5px rgba(86,127,255,.48)); }
            .nav-shell { perspective: 700px; transform-style: preserve-3d; }
            .nav-shell.avatar-style-orb .overlay-orb-avatar { transform-style: preserve-3d; animation: overlayAvatarOrb3D 5.4s ease-in-out infinite; }
            .nav-shell.avatar-style-boy .overlay-human-boy,
            .nav-shell.avatar-style-girl .overlay-human-girl { transform-style: preserve-3d; backface-visibility: hidden; will-change: transform; animation: overlayAvatarFace3D 7.2s cubic-bezier(.45,0,.55,1) infinite; }
            .nav-shell.avatar-style-girl .overlay-human-girl { animation-delay: -2s; }
            .nav-shell.avatar-style-orb .unis-icon { display: none; }
            .nav-shell.avatar-style-orb .overlay-orb-avatar { display: block; }
            .nav-shell.avatar-style-none .unis-icon,
            .nav-shell.avatar-style-none .overlay-orb-avatar { display: none !important; }
            .nav-shell.expression-curious .overlay-orb-eye { filter: brightness(1.18); }
            .nav-shell.expression-warm .overlay-orb-mouth-closed { transform: scale(1.15); }
            .nav-shell.expression-concerned .overlay-orb-mouth-closed { transform: translateY(2px) scale(.8,.75); }
            .nav-shell.expression-excited .overlay-orb-eye { transform: scale(1.12); }
            .nav-shell.expression-excited .overlay-orb-mouth-closed { transform: scale(1.18); }
            .nav-shell.expression-concerned .overlay-orb-core { filter: saturate(.86); }
            .overlay-orb-core { transform-box: fill-box; transform-origin: center; animation: overlayOrbHover 3s ease-in-out infinite; }
            .overlay-orb-energy { animation: overlayOrbEnergyBreathe 4s ease-in-out infinite alternate; }
            .overlay-orb-eye { transform-box: fill-box; transform-origin: center; animation: overlayOrbBlink 4.4s infinite; }
            .overlay-orb-spark { animation: overlayOrbSpark 1.8s ease-in-out infinite; }
            .overlay-orb-spark:nth-of-type(2) { animation-delay: -.9s; }
            .overlay-orb-mouth-open { opacity: 0; transform-box: fill-box; transform-origin: center; }
            .overlay-orb-mouth-open { scale: var(--avatar-mouth-width,1) var(--avatar-mouth-height,.55); transition: scale .1s ease-out; }
            .nav-shell.listening .overlay-orb-core,.nav-shell.call-mode .overlay-orb-core { animation: overlayOrbListen .9s ease-in-out infinite alternate; }
            .nav-shell.processing.avatar-style-orb .overlay-orb-core { animation: none; }
            .nav-shell.processing .overlay-orb-energy { animation-duration: 2.8s; }
            .nav-shell.speaking .overlay-orb-core { animation: overlayOrbSpeak .56s ease-in-out infinite alternate; }
            .nav-shell.speaking .overlay-orb-mouth-closed { opacity: 0; }
            .nav-shell.speaking .overlay-orb-mouth-open { opacity: 1; }
            .nav-shell.listening .overlay-orb-avatar,.nav-shell.call-mode .overlay-orb-avatar { animation: overlayAvatarOrbListen 1.2s ease-in-out infinite; }
            .nav-shell.processing.avatar-style-orb .overlay-orb-avatar { animation: none; }
            .nav-shell.processing:not(.avatar-style-orb) .overlay-orb-avatar { animation: overlayAvatarOrbThink 2s ease-in-out infinite; }
            .nav-shell.speaking .overlay-orb-avatar { animation: overlayAvatarOrbSpeak .72s ease-in-out infinite alternate; }
            @keyframes overlayOrbHover { 0%,100% { transform:translateY(0) scale(1); } 50% { transform:translateY(-2px) scale(1.025); } }
            @keyframes overlayOrbEnergyBreathe { from { opacity:.3; } to { opacity:.75; } }
            @keyframes overlayOrbBlink { 0%,44%,47%,100% { transform:scaleY(1); } 45.5% { transform:scaleY(.1); } }
            @keyframes overlayOrbSpark { 0%,100% { opacity:.35; transform:scale(.65); } 50% { opacity:1; transform:scale(1.35); } }
            @keyframes overlayOrbListen { to { transform:scale(1.07); } }
            @keyframes overlayOrbThink { 0%,100% { transform:scale(1) rotate(0); } 50% { transform:scale(1.045) rotate(3deg); } }
            @keyframes overlayOrbSpeak { to { transform:scale(1.08); } }
            @media (prefers-reduced-motion: reduce) { .overlay-orb-avatar, .overlay-orb-avatar * { animation:none !important; } }
            .overlay-human-avatar { display: none; width: 34px; height: 34px; overflow: visible; filter: drop-shadow(0 2px 4px rgba(0,0,0,.3)); }
            .nav-shell.avatar-style-boy .unis-icon,
            .nav-shell.avatar-style-girl .unis-icon { display: none; }
            .nav-shell.avatar-style-boy .overlay-human-boy,
            .nav-shell.avatar-style-girl .overlay-human-girl { display: block; }
            .overlay-human-face { transform-box: fill-box; transform-origin: 50% 58%; will-change: transform; animation: overlayHumanIdle 5.2s cubic-bezier(.45,0,.55,1) infinite; }
            .overlay-human-eyes { transform-box: fill-box; transform-origin: 50% 50%; animation: overlayHumanGaze 7s ease-in-out infinite; }
            .overlay-human-brows { transform-box: fill-box; transform-origin: 50% 100%; animation: overlayHumanBrowIdle 4.2s ease-in-out infinite; }
            .overlay-human-eye { transform-box: fill-box; transform-origin: center; animation: overlayHumanBlink 5.2s infinite; }
            .overlay-human-iris { transform-box: fill-box; transform-origin: center; animation: overlayHumanIrisDrift 8s ease-in-out infinite; }
            .overlay-human-mouth-open { opacity: 0; transform-box: fill-box; transform-origin: 50% 15%; transform: scaleY(.35); filter: drop-shadow(0 1px 1px rgba(72,20,37,.2)); }
            .overlay-human-mouth-open { scale: var(--avatar-mouth-width,1) 1; }
            .overlay-human-expression-eyes,.overlay-human-expression-brows { transform-box: fill-box; transform-origin: center; transition: transform .28s ease,filter .28s ease; }
            .overlay-human-mouth-closed { transform-box: fill-box; transform-origin: center; transition: transform .28s ease,filter .28s ease; }
            .nav-shell.expression-curious .overlay-human-expression-eyes { transform: translate(1px,-1px); }
            .nav-shell.expression-curious .overlay-human-expression-brows { transform: translateY(-1.8px); }
            .nav-shell.expression-curious .overlay-human-mouth-closed { transform: scale(.9,.85); }
            .nav-shell.expression-warm .overlay-human-expression-eyes { transform: scaleY(.94); }
            .nav-shell.expression-warm .overlay-human-expression-brows { transform: translateY(-.6px); }
            .nav-shell.expression-warm .overlay-human-mouth-closed { transform: scale(1.14,1.15); filter: brightness(1.12); }
            .nav-shell.expression-concerned .overlay-human-expression-eyes { transform: translateY(.8px) scaleY(.96); }
            .nav-shell.expression-concerned .overlay-human-expression-brows { transform: translateY(1px) scaleX(.98); }
            .nav-shell.expression-concerned .overlay-human-mouth-closed { transform: translateY(1px) scaleY(.76); }
            .nav-shell.expression-excited .overlay-human-expression-eyes { transform: scale(1.08); }
            .nav-shell.expression-excited .overlay-human-expression-brows { transform: translateY(-1.5px); }
            .nav-shell.expression-excited .overlay-human-mouth-closed { transform: scale(1.12,1.12); }
            .nav-shell.listening .overlay-human-face,
            .nav-shell.call-mode .overlay-human-face { animation: overlayHumanListen 2.4s cubic-bezier(.45,0,.55,1) infinite; }
            .nav-shell.listening .overlay-human-brows,
            .nav-shell.call-mode .overlay-human-brows { animation: overlayHumanBrowListen 2.2s ease-in-out infinite; }
            .nav-shell.listening .overlay-human-iris,
            .nav-shell.call-mode .overlay-human-iris { animation: overlayHumanIrisAttend 2.8s ease-in-out infinite; }
            .nav-shell.processing .overlay-human-face { animation: overlayHumanThink 3s cubic-bezier(.45,0,.55,1) infinite; }
            .nav-shell.processing .overlay-human-eye { animation: overlayHumanThinkBlink 2.8s infinite; }
            .nav-shell.processing .overlay-human-eyes { animation: overlayHumanThinkGaze 3s ease-in-out infinite; }
            .nav-shell.processing .overlay-human-iris { animation: overlayHumanIrisThink 3s ease-in-out infinite; }
            .nav-shell.speaking .overlay-human-face { animation: overlayHumanSpeak 2.1s cubic-bezier(.45,0,.55,1) infinite; }
            .nav-shell.speaking .overlay-human-brows { animation: overlayHumanBrowSpeak 2s ease-in-out infinite; }
            .nav-shell.speaking .overlay-human-mouth-closed { opacity: 0; }
            .nav-shell.speaking .overlay-human-mouth-open { opacity: 1; animation: overlayHumanTalk .38s ease-in-out infinite; }
            .overlay-human-mouth-open { scale: var(--avatar-mouth-width,1) 1; }
            .nav-shell.listening .overlay-human-boy,.nav-shell.listening .overlay-human-girl,
            .nav-shell.call-mode .overlay-human-boy,.nav-shell.call-mode .overlay-human-girl { animation: overlayAvatarFaceListen 2.4s cubic-bezier(.45,0,.55,1) infinite; }
            .nav-shell.processing .overlay-human-boy,.nav-shell.processing .overlay-human-girl { animation: overlayAvatarFaceThink 3s cubic-bezier(.45,0,.55,1) infinite; }
            .nav-shell.speaking .overlay-human-boy,.nav-shell.speaking .overlay-human-girl { animation: overlayAvatarFaceSpeak 2.1s cubic-bezier(.45,0,.55,1) infinite; }
            @keyframes overlayAvatarOrb3D { 0%,100% { transform: perspective(500px) rotateX(-5deg) rotateY(-8deg) translateY(0); } 50% { transform: perspective(500px) rotateX(7deg) rotateY(9deg) translateY(-2px) scale(1.04); } }
            @keyframes overlayAvatarOrbListen { 0%,100% { transform: perspective(500px) rotateX(0) rotateY(-8deg) scale(1); } 50% { transform: perspective(500px) rotateX(8deg) rotateY(8deg) scale(1.08); } }
            @keyframes overlayAvatarOrbThink { 0%,100% { transform: perspective(500px) rotateX(-4deg) rotateY(-6deg); } 50% { transform: perspective(500px) rotateX(7deg) rotateY(8deg) scale(1.04); } }
            @keyframes overlayAvatarOrbSpeak { from { transform: perspective(500px) rotateX(-3deg) rotateY(-6deg) scale(1); } to { transform: perspective(500px) rotateX(6deg) rotateY(7deg) scale(1.08); } }
            @keyframes overlayAvatarFace3D { 0%,100% { transform: perspective(600px) translate3d(0,0,0) rotateX(-1deg) rotateY(-4deg) scale(1); } 32% { transform: perspective(600px) translate3d(0,-1px,8px) rotateX(2deg) rotateY(4deg) scale(1.012); } 68% { transform: perspective(600px) translate3d(0,0,3px) rotateX(-1deg) rotateY(2deg) scale(1.004); } }
            @keyframes overlayAvatarFaceListen { 0%,100% { transform: perspective(600px) translate3d(0,0,0) rotateX(-1deg) rotateY(-4deg) scale(1); } 50% { transform: perspective(600px) translate3d(0,-1px,8px) rotateX(4deg) rotateY(4deg) scale(1.015); } }
            @keyframes overlayAvatarFaceThink { 0%,100% { transform: perspective(600px) translate3d(0,0,0) rotateX(-1deg) rotateY(-4deg) scale(1); } 50% { transform: perspective(600px) translate3d(0,0,6px) rotateX(-3deg) rotateY(5deg) scale(1.008); } }
            @keyframes overlayAvatarFaceSpeak { 0%,100% { transform: perspective(600px) translate3d(0,0,0) rotateX(-1deg) rotateY(-4deg) scale(1); } 50% { transform: perspective(600px) translate3d(0,-1px,7px) rotateX(3deg) rotateY(3deg) scale(1.012); } }
            @keyframes overlayHumanIdle { 0%,100% { transform:translateY(0) rotate(0); } 32% { transform:translateY(-.8px) rotate(.18deg); } 68% { transform:translateY(-.3px) rotate(-.12deg); } }
            @keyframes overlayHumanListen { 0%,100% { transform:translateY(0) rotate(-.2deg); } 50% { transform:translateY(-1px) rotate(.25deg); } }
            @keyframes overlayHumanThink { 0%,100% { transform:translateY(0) rotate(0); } 38% { transform:translateY(-.5px) rotate(-.45deg); } 72% { transform:translateY(0) rotate(.25deg); } }
            @keyframes overlayHumanSpeak { 0%,100% { transform:translateY(0) rotate(-.12deg); } 50% { transform:translateY(-.8px) rotate(.2deg); } }
            @keyframes overlayHumanGaze { 0%,72%,100% { transform:translateX(0); } 80%,90% { transform:translateX(1.5px); } }
            @keyframes overlayHumanThinkGaze { 0%,100% { transform:translate(0,0); } 35%,65% { transform:translate(1px,-1px); } }
            @keyframes overlayHumanIrisDrift { 0%,24%,100% { transform:translate(0,0); } 30%,38% { transform:translate(.8px,-.1px); } 72%,80% { transform:translate(-.5px,.2px); } }
            @keyframes overlayHumanIrisAttend { 0%,100% { transform:translate(0,0); } 38%,62% { transform:translate(.35px,-.2px); } }
            @keyframes overlayHumanIrisThink { 0%,100% { transform:translate(0,0); } 35%,68% { transform:translate(1px,-1.3px); } }
            @keyframes overlayHumanBrowIdle { 0%,100% { transform:translateY(0); } 50% { transform:translateY(-.5px); } }
            @keyframes overlayHumanBrowListen { 0%,100% { transform:translateY(0); } 45% { transform:translateY(-1.2px); } }
            @keyframes overlayHumanBrowSpeak { 0%,100% { transform:translateY(0); } 35%,65% { transform:translateY(-.7px); } }
            @keyframes overlayHumanBlink { 0%,44%,47%,100% { transform:scaleY(1); } 45.5% { transform:scaleY(.08); } }
            @keyframes overlayHumanThinkBlink { 0%,38%,42%,100% { transform:scaleY(1); } 40% { transform:scaleY(.12); } }
            @keyframes overlayHumanTalk { 0%,100% { transform:scaleY(.38) scaleX(.92); } 18% { transform:scaleY(.82) scaleX(1.03); } 38% { transform:scaleY(1.18) scaleX(.94); } 61% { transform:scaleY(.62) scaleX(1.04); } 82% { transform:scaleY(1) scaleX(.98); } }
            @media (prefers-reduced-motion: reduce) { .overlay-human-avatar, .overlay-human-avatar * { animation:none !important; } }
            .avatar-water-waves {
                display: none;
                pointer-events: none;
            }
            .nav-shell.listening .avatar-water-waves,
            .nav-shell.processing .avatar-water-waves,
            .nav-shell.speaking .avatar-water-waves,
            .nav-shell.call-mode .avatar-water-waves {
                display: block;
            }
            .nav-shell.listening .avatar-water-ribbon,
            .nav-shell.processing .avatar-water-ribbon,
            .nav-shell.speaking .avatar-water-ribbon,
            .nav-shell.call-mode .avatar-water-ribbon {
                animation: callAvatarWaterFlow 3.8s ease-in-out infinite alternate;
                transform-box: fill-box;
                transform-origin: center;
            }
            .nav-shell.listening .avatar-water-ribbon.ribbon-blue,
            .nav-shell.processing .avatar-water-ribbon.ribbon-blue,
            .nav-shell.speaking .avatar-water-ribbon.ribbon-blue,
            .nav-shell.call-mode .avatar-water-ribbon.ribbon-blue {
                animation-duration: 2.9s;
                animation-direction: alternate-reverse;
            }
            .nav-shell.listening .avatar-water-core,
            .nav-shell.processing .avatar-water-core,
            .nav-shell.speaking .avatar-water-core,
            .nav-shell.call-mode .avatar-water-core {
                animation: callAvatarWaterPulse 2.6s ease-in-out infinite;
            }
            @keyframes callAvatarWaterFlow {
                0% { transform: translateX(-4px) translateY(1px) scaleY(.82); }
                50% { transform: translateX(2px) translateY(-1px) scaleY(1.12); }
                100% { transform: translateX(4px) translateY(1px) scaleY(.9); }
            }
            @keyframes callAvatarWaterPulse {
                0%,100% { opacity: .72; }
                50% { opacity: 1; }
            }
            @media (prefers-reduced-motion: reduce) {
                .nav-shell.listening .avatar-water-ribbon,
                .nav-shell.processing .avatar-water-ribbon,
                .nav-shell.speaking .avatar-water-ribbon,
                .nav-shell.call-mode .avatar-water-ribbon,
                .nav-shell.listening .avatar-water-core,
                .nav-shell.processing .avatar-water-core,
                .nav-shell.speaking .avatar-water-core,
                .nav-shell.call-mode .avatar-water-core { animation: none !important; }
            }

            .prompt-bar:focus-within { border-color: rgba(88,231,255,.72); box-shadow: 0 0 16px rgba(88,231,255,.22); }

            .unis-eye { transform-box: fill-box; transform-origin: center; }
            .unis-pupil { transform-box: fill-box; transform-origin: center; transition: transform 70ms ease-out; }
            @keyframes callWave { 0%,100% { transform: scaleY(.45); opacity: .56; } 50% { transform: scaleY(1); opacity: 1; } }
            @keyframes callButtonPulse { 0%,100% { box-shadow: 0 4px 12px rgba(0,0,0,.28), 0 0 0 rgba(34,197,94,0); } 50% { box-shadow: 0 4px 16px rgba(0,0,0,.34), 0 0 18px rgba(34,197,94,.42); } }
            @keyframes callAura { 0%,100% { box-shadow: 0 18px 42px rgba(0,0,0,.4), 0 0 0 1px rgba(255,255,255,.04), 0 0 22px rgba(251,113,133,.16), 0 0 34px rgba(88,231,255,.07); } 50% { box-shadow: 0 18px 42px rgba(0,0,0,.4), 0 0 0 1px rgba(255,255,255,.06), 0 0 30px rgba(251,113,133,.24), 0 0 44px rgba(88,231,255,.12); } }
            @media (prefers-reduced-motion: reduce) { .nav-shell.call-mode, .nav-shell.call-mode .call-wave i, .nav-shell.call-mode .unis-button { animation: none !important; } }
            @media (prefers-reduced-motion: reduce) { .unis-button { animation: none !important; } }
            @media (prefers-reduced-motion: reduce) { .nav-shell:not(.call-mode)::before, .nav-shell:not(.call-mode)::after { animation: none !important; } }

            @keyframes dotPulse {
                0%,100% { transform: scale(1); opacity: .8; }
                50% { transform: scale(1.35); opacity: 1; }
            }

            @keyframes liquidFlow {
                0% { transform: translate3d(-18px, 4px, 0) rotate(8deg) scale(.92); }
                50% { transform: translate3d(12px, -10px, 0) rotate(14deg) scale(1.08); }
                100% { transform: translate3d(22px, 10px, 0) rotate(18deg) scale(1.12); }
            }

            @keyframes liquidFlowReverse {
                0% { transform: translate3d(18px, -10px, 0) rotate(-12deg) scale(.94); }
                50% { transform: translate3d(-8px, 8px, 0) rotate(-18deg) scale(1.06); }
                100% { transform: translate3d(-20px, -8px, 0) rotate(-22deg) scale(1.12); }
            }

            @keyframes ambientDrift {
                0% { transform: translate3d(-8px, 0, 0) scale(.9); }
                100% { transform: translate3d(12px, 12px, 0) scale(1.14); }
            }

            @keyframes voiceBars {
                0%,100% {
                    transform: scaleY(.45);
                    opacity: .7;
                }

                50% {
                    transform: scaleY(1);
                    opacity: 1;
                }
            }

            @keyframes pillGlow {
                0%,100% {
                    box-shadow:
                        0 0 0 2px rgba(90,188,255,.18),
                        0 10px 32px rgba(0,0,0,.52),
                        0 0 24px rgba(121,77,255,.38),
                        inset 0 1px 0 rgba(255,255,255,.08);
                }

                50% {
                    box-shadow:
                        0 0 0 3px rgba(90,188,255,.35),
                        0 10px 32px rgba(0,0,0,.52),
                        0 0 34px rgba(121,77,255,.62),
                        inset 0 1px 0 rgba(255,255,255,.12);
                }
            }

            @media (prefers-color-scheme: light) {
                .nav-shell {
                    background: linear-gradient(135deg, rgba(255,255,255,.78), rgba(232,247,255,.68) 52%, rgba(244,237,255,.74));
                    color: #17334d;
                    border-color: rgba(70,139,177,.34);
                    box-shadow: 0 0 0 1px rgba(88,174,255,.12), 0 16px 38px rgba(54,91,125,.22), 0 0 28px rgba(88,174,255,.18), inset 0 1px 0 rgba(255,255,255,.92), inset 0 -1px 0 rgba(70,139,177,.08);
                }
                .nav-shell.idle {
                    box-shadow: 0 0 0 1px rgba(88,174,255,.12), 0 16px 38px rgba(54,91,125,.18), 0 0 24px rgba(88,174,255,.14), inset 0 1px 0 rgba(255,255,255,.92), inset 0 -1px 0 rgba(70,139,177,.07);
                }
                .nav-state { color: #5367ae; }
                .nav-subtitle { color: #52708a; }
                .prompt-bar { background: linear-gradient(135deg, rgba(255,255,255,.72), rgba(225,245,255,.58) 52%, rgba(240,232,255,.66)); border-color: rgba(70,139,177,.3); box-shadow: inset 0 1px 0 rgba(255,255,255,.94), inset 0 -1px 0 rgba(70,139,177,.08), 0 0 0 1px rgba(88,174,255,.06), 0 8px 20px rgba(54,91,125,.14); }
                .prompt-input { color: #17334d; }
                .prompt-input::placeholder { color: #6c879b; }
                .unis-button { background: radial-gradient(circle at 35% 25%, rgba(255,255,255,.92), rgba(126,218,244,.25) 42%, rgba(161,143,230,.22)); border-color: rgba(70,139,177,.38); box-shadow: inset 0 1px 0 rgba(255,255,255,.98), 0 0 18px rgba(88,174,255,.22), 0 5px 14px rgba(54,91,125,.16); }
                .nav-shell.call-mode { background: linear-gradient(145deg, rgba(255,255,255,.9), rgba(255,239,244,.84) 58%, rgba(235,244,255,.88)); border-color: rgba(221,91,117,.54); box-shadow: 0 18px 42px rgba(54,72,102,.2), 0 0 0 1px rgba(255,255,255,.72), 0 0 26px rgba(251,113,133,.16); }
                .nav-shell.call-mode .nav-title { color: #542539; }
                .nav-shell.call-mode .nav-subtitle { color: #9a4f64; }
                .nav-shell.call-mode .call-wave i { background: linear-gradient(180deg, #fb7185, #e11d48); }
                .nav-shell.call-mode .call-action { box-shadow: 0 5px 14px rgba(54,72,102,.18), inset 0 1px 0 rgba(255,255,255,.5); }
            }

            </style>
            </head>

            <body>

            <div id="navShell" class="nav-shell avatar-style-$overlayAvatarStyle">
                <div class="water-wave-field" aria-hidden="true">
                    <svg class="water-wave-svg" viewBox="0 0 360 68" preserveAspectRatio="none" focusable="false">
                        <defs>
                            <linearGradient id="overlayDeepWater" x1="0" y1="0" x2="0" y2="1">
                                            <stop class="water-deep-top" offset="0" stop-color="#258cff" stop-opacity=".42"></stop>
                                            <stop class="water-deep-bottom" offset="1" stop-color="#123b78" stop-opacity=".12"></stop>
                            </linearGradient>
                            <linearGradient id="overlayNearWater" x1="0" y1="0" x2="0" y2="1">
                                            <stop class="water-near-top" offset="0" stop-color="#58c8ff" stop-opacity=".36"></stop>
                                            <stop class="water-near-bottom" offset="1" stop-color="#1764bd" stop-opacity=".14"></stop>
                            </linearGradient>
                            <linearGradient id="overlayWaterGlint" x1="0" y1="0" x2="1" y2="0">
                                            <stop class="water-glint-start" offset="0" stop-color="#d7efff" stop-opacity="0"></stop>
                                <stop offset=".45" stop-color="#e8f9ff" stop-opacity=".82"></stop>
                                            <stop class="water-glint-end" offset="1" stop-color="#8edcff" stop-opacity="0"></stop>
                            </linearGradient>
                        </defs>
                        <g class="water-stream water-stream-far" fill="url(#overlayDeepWater)">
                            <path d="M0 42 C30 33 60 33 90 42 S150 51 180 42 S240 33 270 42 S330 51 360 42 L360 68 L0 68 Z"></path>
                            <path d="M360 42 C390 33 420 33 450 42 S510 51 540 42 S600 33 630 42 S690 51 720 42 L720 68 L360 68 Z"></path>
                        </g>
                        <g class="water-stream water-stream-near" fill="url(#overlayNearWater)">
                            <path d="M0 51 C30 44 60 44 90 51 S150 58 180 51 S240 44 270 51 S330 58 360 51 L360 68 L0 68 Z"></path>
                            <path d="M360 51 C390 44 420 44 450 51 S510 58 540 51 S600 44 630 51 S690 58 720 51 L720 68 L360 68 Z"></path>
                        </g>
                        <g class="water-stream water-stream-glint" fill="none" stroke="url(#overlayWaterGlint)" stroke-width="1.1">
                            <path d="M0 42 C30 33 60 33 90 42 S150 51 180 42 S240 33 270 42 S330 51 360 42"></path>
                            <path d="M360 42 C390 33 420 33 450 42 S510 51 540 42 S600 33 630 42 S690 51 720 42"></path>
                            <path d="M0 51 C30 44 60 44 90 51 S150 58 180 51 S240 44 270 51 S330 58 360 51"></path>
                            <path d="M360 51 C390 44 420 44 450 51 S510 58 540 51 S600 44 630 51 S690 58 720 51"></path>
                        </g>
                    </svg>
                </div>
                <div class="nav-copy">
                    <div id="title"
                         class="nav-title">
                        UNIS
                    </div>

                    <div id="subtitle"
                         class="nav-subtitle">
                        Ready
                    </div>

                </div>

                <div id="unisButton" class="unis-button" aria-label="UNIS assistant">
                    <svg class="unis-icon" viewBox="0 0 100 100" aria-hidden="true">
                        <defs>
                            <radialGradient id="overlayHeadGradient" cx="32%" cy="23%" r="82%">
                                <stop offset="0%" stop-color="#dcecff"></stop>
                                <stop offset="18%" stop-color="#559bff"></stop>
                                <stop offset="52%" stop-color="#174b9b"></stop>
                                <stop offset="82%" stop-color="#07172f"></stop>
                                <stop offset="100%" stop-color="#02050b"></stop>
                            </radialGradient>
                            <clipPath id="overlayDropWaterClip">
                                <path d="M50 7 C50 7 87 49 87 65 A37 37 0 1 1 13 65 C13 49 50 7 50 7 Z"></path>
                            </clipPath>
                        </defs>
                        <path d="M50 7 C50 7 87 49 87 65 A37 37 0 1 1 13 65 C13 49 50 7 50 7 Z" fill="url(#overlayHeadGradient)"></path>
                        <g class="avatar-water-waves" clip-path="url(#overlayDropWaterClip)">
                            <path class="avatar-water-ribbon ribbon-dark" d="M8 68 C20 59 29 59 41 68 S62 77 73 67 S91 58 102 66 L102 100 L8 100 Z" fill="#02050b" fill-opacity=".78"></path>
                            <path class="avatar-water-ribbon ribbon-blue" d="M-4 73 C10 65 22 65 36 73 S59 81 72 72 S91 64 104 71 L104 100 L-4 100 Z" fill="#1254b3" fill-opacity=".82"></path>
                            <path class="avatar-water-ribbon ribbon-dark" d="M4 77 C18 70 28 70 41 77 S64 84 77 76 S94 70 104 76" fill="none" stroke="#347fe8" stroke-opacity=".92" stroke-width="2"></path>
                            <path class="avatar-water-ribbon ribbon-blue" d="M-3 75 C10 69 22 69 35 75 S59 82 72 74 S92 67 103 73" fill="none" stroke="#8fc5ff" stroke-opacity=".98" stroke-width="2"></path>
                            <path class="avatar-water-core" d="M9 73 C27 71 37 75 50 73 S75 70 91 73" fill="none" stroke="#dcecff" stroke-opacity=".94" stroke-width="1.3"></path>
                        </g>
                        <path d="M42 19 C42 19 25 50 29 65 C24 54 27 30 42 19 Z" fill="#ffffff" opacity=".48"></path>
                        <path d="M35 28 C31 35 28 42 27 48" fill="none" stroke="#ffffff" stroke-opacity=".62" stroke-width="2.2" stroke-linecap="round"></path>
                        <g class="unis-eye"><ellipse cx="36" cy="58" rx="8" ry="6.5" fill="#fff"></ellipse><circle class="unis-pupil" cx="36" cy="58" r="3.8" fill="#07111f"></circle></g>
                        <g class="unis-eye"><ellipse cx="64" cy="58" rx="8" ry="6.5" fill="#fff"></ellipse><circle class="unis-pupil" cx="64" cy="58" r="3.8" fill="#07111f"></circle></g>
                        <path id="overlayMouth" d="M37 72Q50 82 63 72Q50 88 37 72Z" fill="#07111f"></path>
                    </svg>
                    <svg class="overlay-orb-avatar" viewBox="0 0 100 100" aria-label="Animated energy orb assistant avatar" role="img">
                        <defs>
                            <radialGradient id="overlayOrbGradient" cx="32%" cy="22%" r="78%"><stop stop-color="#f2eaff"/><stop offset=".16" stop-color="#b9a9ff"/><stop offset=".48" stop-color="#7566ed"/><stop offset=".78" stop-color="#3d55c6"/><stop offset="1" stop-color="#172858"/></radialGradient>
                            <radialGradient id="overlayOrbGlow"><stop stop-color="#8295ff" stop-opacity=".52"/><stop offset="1" stop-color="#29cdff" stop-opacity="0"/></radialGradient>
                            <clipPath id="overlayOrbClip"><circle cx="50" cy="50" r="38"/></clipPath>
                        </defs>
                        <circle cx="50" cy="50" r="48" fill="url(#overlayOrbGlow)" class="overlay-orb-aura"/>
                        <g class="overlay-orb-core">
                            <circle cx="50" cy="50" r="37" fill="url(#overlayOrbGradient)"/>
                            <g clip-path="url(#overlayOrbClip)">
                                <path class="overlay-orb-energy" d="M17 54 C28 28 51 21 72 31 C83 36 86 44 88 51" fill="none" stroke="#a7f4ff" stroke-opacity=".68" stroke-width="5" stroke-dasharray="20 48 7 62"/>
                                <path d="M23 28 Q39 13 57 21" fill="none" stroke="#fff" stroke-opacity=".55" stroke-width="5" stroke-linecap="round"/>
                                <path d="M18 59 Q49 48 81 61" fill="none" stroke="#65e8ff" stroke-opacity=".22" stroke-width="3"/>
                                <circle class="overlay-orb-spark" cx="28" cy="66" r="2" fill="#fff" opacity=".95"/>
                                <circle class="overlay-orb-spark" cx="72" cy="34" r="1.8" fill="#fff" opacity=".9"/>
                            </g>
                            <g class="overlay-orb-eye"><ellipse cx="38" cy="46" rx="4.5" ry="6.5" fill="#fff"/><circle cx="39" cy="46" r="2.5" fill="#142433"/></g>
                            <g class="overlay-orb-eye"><ellipse cx="62" cy="46" rx="4.5" ry="6.5" fill="#fff"/><circle cx="63" cy="46" r="2.5" fill="#142433"/></g>
                            <path class="overlay-orb-mouth-closed" d="M42 63 Q50 70 58 63" fill="none" stroke="#fff" stroke-width="2.6" stroke-linecap="round"/>
                            <ellipse class="overlay-orb-mouth-open" cx="50" cy="64" rx="5" ry="3.5" fill="#fff"/>
                        </g>
                    </svg>
                    <svg class="overlay-human-avatar overlay-human-boy" viewBox="20 5 140 170" aria-label="Boy assistant avatar" role="img">
                        <defs>
                            <linearGradient id="obSkin" x1=".16" y1=".08" x2=".88" y2=".96"><stop stop-color="#fff0df"/><stop offset=".2" stop-color="#ffd8bd"/><stop offset=".52" stop-color="#efb99a"/><stop offset=".78" stop-color="#d79577"/><stop offset="1" stop-color="#a95f54"/></linearGradient>
                            <radialGradient id="obSkinLight" cx="42%" cy="28%" r="72%"><stop stop-color="#fff8ef" stop-opacity=".74"/><stop offset=".42" stop-color="#ffdfc9" stop-opacity=".22"/><stop offset="1" stop-color="#7b3440" stop-opacity=".3"/></radialGradient>
                            <radialGradient id="obBlush"><stop stop-color="#ed8b82" stop-opacity=".32"/><stop offset="1" stop-color="#ed8b82" stop-opacity="0"/></radialGradient>
                            <linearGradient id="obHair" x1=".12" y1=".06" x2=".9" y2="1"><stop stop-color="#6682a2"/><stop offset=".2" stop-color="#304c6e"/><stop offset=".55" stop-color="#15263e"/><stop offset=".82" stop-color="#0c1729"/><stop offset="1" stop-color="#060b17"/></linearGradient>
                            <linearGradient id="obHairGlint" x1="0" y1="0" x2="1" y2="1"><stop stop-color="#b6dcff" stop-opacity=".65"/><stop offset="1" stop-color="#4b7098" stop-opacity="0"/></linearGradient>
                        </defs>
                        <g class="overlay-human-face">
                        <path d="M39 76c0-36 21-57 51-57s51 21 51 57v37c0 33-22 54-51 54s-51-21-51-54z" fill="url(#obSkin)"/>
                        <path d="M43 117c8 22 25 38 47 42 23-4 40-20 47-42-2 29-21 50-47 50s-45-21-47-50z" fill="#743d42" opacity=".12"/>
                        <path d="M45 72c7-28 26-46 47-49 25-4 45 9 53 31-13-11-28-15-44-13-23 2-39 17-56 31z" fill="url(#obSkinLight)"/>
                        <ellipse cx="61" cy="124" rx="17" ry="9" fill="url(#obBlush)"/><ellipse cx="119" cy="124" rx="17" ry="9" fill="url(#obBlush)"/>
                        <path d="M45 111q7 3 11 10M135 111q-7 3-11 10" fill="none" stroke="#fff1df" stroke-width="1.4" stroke-linecap="round" opacity=".58"/>
                        <path d="M40 85c-10-39 9-69 36-76 31-8 63 6 69 39 2 11 0 24-4 34-5-10-8-20-9-31-14 11-33 15-54 13-10 0-20-3-27-8-2 12-6 22-11 29z" fill="url(#obHair)"/>
                        <path d="M51 67c10-27 31-42 51-42-18 8-31 23-37 40M72 52c16-17 35-24 55-19-18 1-34 11-45 25M105 54q14-10 26-9" fill="none" stroke="url(#obHairGlint)" stroke-width="3" stroke-linecap="round" opacity=".8"/>
                        <path d="M50 91q17-8 31 0M99 90q16-8 31 1" fill="none" stroke="#8b5147" stroke-width="2" stroke-linecap="round" opacity=".23"/>
                        <g class="overlay-human-expression-brows"><g class="overlay-human-brows">
                        <path d="M53 94q13-10 27-1M100 93q14-9 27 1" fill="none" stroke="#57382f" stroke-width="5" stroke-linecap="round"/>
                        </g></g>
                        <path d="M59 98q9-5 18-1M103 97q9-4 18 1" fill="none" stroke="#fff4e9" stroke-width="1.4" stroke-linecap="round" opacity=".58"/>
                        <g class="overlay-human-expression-eyes"><g class="overlay-human-eyes">
                        <g class="overlay-human-eye"><ellipse cx="68" cy="105" rx="8" ry="5.5" fill="#fff"/><g class="overlay-human-iris"><circle cx="70" cy="105" r="4" fill="#3c6980"/><circle cx="71" cy="105" r="2" fill="#142433"/></g></g>
                        <g class="overlay-human-eye"><ellipse cx="112" cy="105" rx="8" ry="5.5" fill="#fff"/><g class="overlay-human-iris"><circle cx="114" cy="105" r="4" fill="#3c6980"/><circle cx="115" cy="105" r="2" fill="#142433"/></g></g>
                        </g></g>
                        <path d="M59 104q9-8 18-1M103 103q9-7 18 1" fill="none" stroke="#263446" stroke-width="1.5" stroke-linecap="round" opacity=".62"/>
                        <path d="M90 104q-2 15-8 21 7 4 14 0" fill="none" stroke="#b7775f" stroke-width="2.5"/>
                        <path d="M91 108q-1 10-5 15" fill="none" stroke="#fff0dc" stroke-width="1.2" stroke-linecap="round" opacity=".72"/>
                        <ellipse cx="90" cy="127" rx="5" ry="2.2" fill="#9c594f" opacity=".16"/>
                        <path class="overlay-human-mouth-closed" d="M78 137q12 8 24 0" fill="none" stroke="#873f42" stroke-width="3" stroke-linecap="round"/>
                        <g class="overlay-human-mouth-open"><path d="M78 136q12-6 24 0-1 13-12 14-11-1-12-14z" fill="#71333b"/><path d="M81 136q9-4 18 0l-2 4H83z" fill="#fff0df"/><path d="M84 146q6-4 12 0-6 5-12 0z" fill="#d66e79"/></g>
                        <path d="M82 135q8-3 16 0" fill="none" stroke="#ffe1d1" stroke-width="1" stroke-linecap="round" opacity=".8"/>
                        </g>
                    </svg>
                    <svg class="overlay-human-avatar overlay-human-girl" viewBox="20 5 140 170" aria-label="Girl assistant avatar" role="img">
                        <defs>
                            <linearGradient id="ogSkin" x1=".14" y1=".06" x2=".9" y2=".98"><stop stop-color="#fff2e5"/><stop offset=".22" stop-color="#ffe1cc"/><stop offset=".52" stop-color="#f0bea3"/><stop offset=".8" stop-color="#d9967b"/><stop offset="1" stop-color="#a75f5e"/></linearGradient>
                            <radialGradient id="ogSkinLight" cx="42%" cy="27%" r="74%"><stop stop-color="#fffaf1" stop-opacity=".78"/><stop offset=".4" stop-color="#ffe2d1" stop-opacity=".22"/><stop offset="1" stop-color="#7b354b" stop-opacity=".3"/></radialGradient>
                            <radialGradient id="ogBlush"><stop stop-color="#eb8290" stop-opacity=".34"/><stop offset="1" stop-color="#eb8290" stop-opacity="0"/></radialGradient>
                            <linearGradient id="ogHair" x1=".12" y1=".04" x2=".92" y2="1"><stop stop-color="#b979a0"/><stop offset=".18" stop-color="#713c62"/><stop offset=".5" stop-color="#482b50"/><stop offset=".82" stop-color="#2c1b39"/><stop offset="1" stop-color="#170f24"/></linearGradient>
                            <linearGradient id="ogHairGlint" x1="0" y1="0" x2="1" y2="1"><stop stop-color="#ffd0e9" stop-opacity=".64"/><stop offset="1" stop-color="#a9568c" stop-opacity="0"/></linearGradient>
                        </defs>
                        <g class="overlay-human-face">
                        <path d="M40 77c0-35 20-57 50-57s50 22 50 57v36c0 33-22 54-50 54s-50-21-50-54z" fill="url(#ogSkin)"/>
                        <path d="M44 117c8 22 25 38 46 42 22-4 39-20 46-42-2 29-21 50-46 50s-44-21-46-50z" fill="#743c50" opacity=".12"/>
                        <path d="M47 70c7-28 26-47 48-49 24-2 43 10 51 31-14-12-29-15-45-12-22 3-39 17-54 30z" fill="url(#ogSkinLight)"/>
                        <ellipse cx="61" cy="124" rx="17" ry="9" fill="url(#ogBlush)"/><ellipse cx="119" cy="124" rx="17" ry="9" fill="url(#ogBlush)"/>
                        <path d="M46 112q7 3 11 10M134 112q-7 3-11 10" fill="none" stroke="#fff2e7" stroke-width="1.4" stroke-linecap="round" opacity=".62"/>
                        <path d="M37 78c1-43 21-67 54-67 31 0 51 22 53 60-12-4-23-12-31-25-10 14-27 24-50 28-9 2-18 3-26 4z" fill="url(#ogHair)"/>
                        <path d="M43 68c-12 18-9 45-4 65 3 10 1 20-5 31 18-8 24-25 20-45l-3-43zM137 68c12 18 9 45 4 65-3 10-1 20 5 31-18-8-24-25-20-45l3-43z" fill="url(#ogHair)"/>
                        <path d="M43 106c2 22 2 39-5 53M137 106c-2 22-2 39 5 53" fill="none" stroke="#bd83a5" stroke-width="2.5" stroke-linecap="round" opacity=".62"/>
                        <path d="M45 85c4 20 5 43 1 63M135 84c-4 21-5 44-1 64" fill="none" stroke="url(#ogHairGlint)" stroke-width="3" stroke-linecap="round" opacity=".8"/>
                        <path d="M51 58c15-23 35-37 56-39-16 8-28 20-35 36M79 47c17-14 35-19 53-13" fill="none" stroke="url(#ogHairGlint)" stroke-width="3" stroke-linecap="round" opacity=".8"/>
                        <g class="overlay-human-expression-brows"><g class="overlay-human-brows">
                        <path d="M50 93q13-11 28-1M101 92q15-10 29 2" fill="none" stroke="#593b4a" stroke-width="4" stroke-linecap="round"/>
                        </g></g>
                        <path d="M57 99q10-7 21 0M102 98q10-7 21 1" fill="none" stroke="#fff4eb" stroke-width="1.4" stroke-linecap="round" opacity=".62"/>
                        <g class="overlay-human-expression-eyes"><g class="overlay-human-eyes">
                        <g class="overlay-human-eye"><path d="M58 105q10-9 20 0-10 8-20 0z" fill="#fff"/><g class="overlay-human-iris"><circle cx="69" cy="105" r="4.2" fill="#80624f"/><circle cx="70" cy="105" r="2.1" fill="#241d2b"/></g></g>
                        <g class="overlay-human-eye"><path d="M102 105q10-9 20 0-10 8-20 0z" fill="#fff"/><g class="overlay-human-iris"><circle cx="113" cy="105" r="4.2" fill="#80624f"/><circle cx="114" cy="105" r="2.1" fill="#241d2b"/></g></g>
                        </g></g>
                        <path d="M57 104q10-8 21-1M102 103q10-7 21 1" fill="none" stroke="#39273a" stroke-width="1.7" stroke-linecap="round" opacity=".66"/>
                        <path d="M90 104q-2 15-8 21 7 4 14 0" fill="none" stroke="#bd806c" stroke-width="2.3"/>
                        <path d="M91 108q-1 10-5 15" fill="none" stroke="#fff2e4" stroke-width="1.2" stroke-linecap="round" opacity=".76"/>
                        <ellipse cx="90" cy="127" rx="5" ry="2.2" fill="#9c594f" opacity=".14"/>
                        <path class="overlay-human-mouth-closed" d="M77 137q6-4 13 0 7-4 13 0-13 11-26 0z" fill="#b54d68"/>
                        <g class="overlay-human-mouth-open"><path d="M77 136q13-7 26 0-1 13-13 14-12-1-13-14z" fill="#71334b"/><path d="M80 136q10-5 20 0l-2 4H82z" fill="#fff0df"/><path d="M84 146q6-4 12 0-6 5-12 0z" fill="#d66e79"/></g>
                        <path d="M81 135q9-4 18 0" fill="none" stroke="#ffe8dc" stroke-width="1" stroke-linecap="round" opacity=".82"/>
                        </g>
                    </svg>
                </div>

                <div class="prompt-bar">
                    <input id="promptInput" class="prompt-input" type="text" placeholder="Ask UNIS..." autocomplete="off">
                    <button id="promptButton" class="prompt-button" aria-label="Start listening or send text" type="button">&#10148;</button>
                </div>
                <div id="callActions" class="call-actions">
                    <button id="answerButton" class="call-action call-answer" type="button">ANSWER</button>
                    <div id="callWave" class="call-wave" aria-hidden="true"><i></i><i></i><i></i><i></i><i></i><i></i><i></i><i></i><i></i></div>
                    <button id="rejectButton" class="call-action call-reject" type="button">REJECT</button>
                </div>

            </div>

            <script>

            window.setFloatingAssistantName = function(name) {
                var cleanName = String(name || 'UNIS').trim() || 'UNIS';
                var prompt = document.getElementById('promptInput');
                if (prompt) prompt.placeholder = 'Ask ' + cleanName + '...';
            };
            window.setPromptOnlyMode = function(enabled) {
                document.body.classList.toggle('prompt-only-mode', !!enabled);
            };

            window.setFloatingAvatarStyle = function(style) {
                var navShell = document.getElementById('navShell');
                if (!navShell) return;
                var selected = ['none', 'orb', 'boy', 'girl'].indexOf(style) >= 0 ? style : 'character';
                navShell.classList.remove('avatar-style-none', 'avatar-style-character', 'avatar-style-orb', 'avatar-style-boy', 'avatar-style-girl');
                navShell.classList.add('avatar-style-' + selected);
            };
            window.setFloatingAvatarExpression = function(expression) {
                var navShell = document.getElementById('navShell');
                if (!navShell) return;
                var expressions = ['neutral', 'curious', 'warm', 'concerned', 'excited'];
                var selected = expressions.indexOf(expression) >= 0 ? expression : 'neutral';
                navShell.classList.remove('expression-neutral', 'expression-curious', 'expression-warm', 'expression-concerned', 'expression-excited');
                navShell.classList.add('expression-' + selected);
            };
            var floatingSpeechText = '';
            window.setNativeVoiceState = function(state) {
                var navShell = document.getElementById('navShell');
                if (!navShell) return;
                var nextState = String(state || 'IDLE').toUpperCase();
                navShell.classList.toggle('speaking', nextState === 'SPEAKING');
                navShell.classList.toggle('processing', nextState === 'PROCESSING' || nextState === 'THINKING');
                navShell.classList.toggle('listening', nextState === 'LISTENING' || nextState === 'LIVE_LISTENING' || nextState === 'WAKE_DETECTED');
                navShell.classList.toggle('idle', !['SPEAKING', 'PROCESSING', 'THINKING', 'LISTENING', 'LIVE_LISTENING', 'WAKE_DETECTED'].includes(nextState));
            };
            window.onTtsSpeechText = function(text) {
                floatingSpeechText = String(text || '');
                document.documentElement.style.setProperty('--avatar-mouth-width', '1');
                document.documentElement.style.setProperty('--avatar-mouth-height', '.55');
            };
            window.onTtsWordBoundary = function(start, end) {
                var word = floatingSpeechText.slice(Math.max(0, Number(start) || 0), Math.max(1, Number(end) || 1)).toLowerCase();
                var width = /[ouоу]/u.test(word) ? .82 : /[iey]/u.test(word) ? 1.12 : 1;
                var height = /[aæɑɒ]/u.test(word) ? 1 : /[ouɔʊ]/u.test(word) ? .68 : /[ieyɪ]/u.test(word) ? .42 : .56;
                document.documentElement.style.setProperty('--avatar-mouth-width', String(width));
                document.documentElement.style.setProperty('--avatar-mouth-height', String(height));
            };
            window.onTtsSpeechComplete = function() {
                floatingSpeechText = '';
                document.documentElement.style.removeProperty('--avatar-mouth-width');
                document.documentElement.style.removeProperty('--avatar-mouth-height');
                window.setNativeVoiceState('IDLE');
            };
            window.setFloatingAvatarColor = function(color) {
                if (!/^#[0-9a-f]{6}$/i.test(color || '')) return;
                var rgb = color.slice(1).match(/[a-f0-9]{2}/gi).map(function(value) { return parseInt(value, 16); });
                var mix = function(target, amount) {
                    return '#' + rgb.map(function(channel) {
                        return Math.round(channel + (target - channel) * amount).toString(16).padStart(2, '0');
                    }).join('');
                };
                var stops = document.querySelectorAll('#overlayOrbGradient stop');
                if (stops.length >= 5) {
                    stops[0].setAttribute('stop-color', mix(255, .82));
                    stops[1].setAttribute('stop-color', mix(255, .28));
                    stops[2].setAttribute('stop-color', color);
                    stops[3].setAttribute('stop-color', mix(0, .34));
                    stops[4].setAttribute('stop-color', mix(0, .78));
                }
                var glow = document.querySelectorAll('#overlayOrbGlow stop');
                if (glow.length >= 2) {
                    glow[0].setAttribute('stop-color', color);
                    glow[1].setAttribute('stop-color', mix(255, .2));
                }
                var energy = document.querySelector('.overlay-orb-energy');
                if (energy) energy.setAttribute('stroke', mix(255, .48));
                var orb = document.querySelector('.overlay-orb-avatar');
                if (orb) orb.style.setProperty('--orb-color-light', mix(255, .5));
            };

            function refreshFloatingNav(
                title,
                subtitle,
                state,
                language
            ) {

                try {

                    document.getElementById(
                        'title'
                    ).innerText =
                        title || 'UNIS';

                    document.getElementById(
                        'subtitle'
                    ).innerText =
                        subtitle || 'Ready';

                    var nextState = (state || 'READY').toUpperCase();
                    var isCallPanelState = nextState === 'CALL' || nextState === 'CALLBACK';
                    var navShell = document.getElementById('navShell');
                    if (navShell) {
                        navShell.classList.toggle('call-mode', isCallPanelState);
                        navShell.classList.toggle('callback-mode', nextState === 'CALLBACK');
                        navShell.classList.toggle('listening', nextState === 'LISTENING' || nextState === 'WAKE_DETECTED');
                        navShell.classList.toggle('speaking', nextState === 'SPEAKING');
                        navShell.classList.toggle('processing', nextState === 'PROCESSING');
                        navShell.classList.toggle(
                            'idle',
                            nextState === 'READY' || nextState === 'OVERLAY_SHOWN'
                        );
                    }
                    var subtitleElement = document.getElementById('subtitle');
                    if (subtitleElement) {
                        subtitleElement.style.whiteSpace = isCallPanelState ? 'normal' : 'nowrap';
                        subtitleElement.style.overflow = isCallPanelState ? 'visible' : 'hidden';
                        subtitleElement.style.textOverflow = isCallPanelState ? 'clip' : 'ellipsis';
                    }
                    var callLanguage = String(language || 'en').toLowerCase().slice(0, 2);
                    var callLabels = {
                        hi: ['जवाब दें', 'अस्वीकार'],
                        te: ['ఎత్తండి', 'తిరస్కరించు'],
                        ta: ['ஏற்கவும்', 'நிராகரி']
                    }[callLanguage] || ['ANSWER', 'REJECT'];
                    if (nextState === 'CALLBACK') {
                        callLabels = {
                            hi: ['वापस कॉल', 'बंद करें'],
                            te: ['తిరిగి కాల్', 'మూసివేయి'],
                            ta: ['மீண்டும் அழை', 'மூடு']
                        }[callLanguage] || ['CALL BACK', 'DISMISS'];
                    }
                    var answerButton = document.getElementById('answerButton');
                    var rejectButton = document.getElementById('rejectButton');
                    if (answerButton) answerButton.textContent = callLabels[0];
                    if (rejectButton) rejectButton.textContent = callLabels[1];
                    var callActions = document.getElementById('callActions');
                    if (callActions) callActions.style.display = isCallPanelState ? 'flex' : 'none';

                } catch (e) {}
            }

            window.setNativeAudioLevel = function() {};

            (function(){
                var input = document.getElementById('promptInput');
                var button = document.getElementById('promptButton');
                function send(){
                    var value = input && input.value ? input.value.trim() : '';
                    if (value) {
                        UNISOverlayBridge.postMessage('CMD_SEND_TEXT:' + value);
                        input.value = '';
                    } else {
                        UNISOverlayBridge.postMessage('CMD_START_LISTEN');
                    }
                }
                if (button) button.onclick = send;
                if (input) {
                    input.addEventListener('focus', function(){
                        try { UNISOverlayBridge.requestInputFocus(); } catch(e) {}
                    });
                    input.addEventListener('blur', function(){
                        try { UNISOverlayBridge.releaseInputFocus(); } catch(e) {}
                    });
                    input.addEventListener('keydown', function(e){ if(e.key === 'Enter') send(); });
                }
            })();

            (function(){
                var icon = document.querySelector('.unis-icon');
                var button = document.getElementById('unisButton');
                var pupils = document.querySelectorAll('.unis-pupil');
                var eyes = document.querySelectorAll('.unis-eye');
                var mouth = document.getElementById('overlayMouth');
                if (!icon || !button) return;
                var targetX = 0, targetY = 0, currentX = 0, currentY = 0;
                var speaking = false, level = 0;
                var animationFrame = 0;
                var longPressTimer = 0;
                var longPressTriggered = false;
                var pressX = 0, pressY = 0;
                button.onclick = function(){
                    if (longPressTriggered) {
                        longPressTriggered = false;
                        return;
                    }
                    try {
                        UNISOverlayBridge.postMessage('CMD_PROMPT_AVATAR_TAP');
                    } catch(e) {
                        console.warn('Overlay listening start failed');
                    }
                };
                button.addEventListener('pointerdown', function(e){
                    clearTimeout(longPressTimer);
                    longPressTriggered = false;
                    pressX = e.clientX;
                    pressY = e.clientY;
                    longPressTimer = setTimeout(function(){
                        longPressTimer = 0;
                        longPressTriggered = true;
                        try {
                            UNISOverlayBridge.postMessage('CMD_OPEN_APP_INTERFACE');
                        } catch(error) {
                            console.warn('UNIS app launch failed');
                        }
                    }, 600);
                });
                function cancelLongPress(){
                    clearTimeout(longPressTimer);
                    longPressTimer = 0;
                }
                button.addEventListener('pointerup', cancelLongPress);
                button.addEventListener('pointercancel', cancelLongPress);
                button.addEventListener('pointermove', function(e){
                    if (Math.abs(e.clientX - pressX) > 12 || Math.abs(e.clientY - pressY) > 12) {
                        cancelLongPress();
                    }
                });
                button.addEventListener('contextmenu', function(e){ e.preventDefault(); });
                function track(x, y) {
                    var rect = button.getBoundingClientRect();
                    targetX = Math.max(-1, Math.min(1, (x - rect.left - rect.width / 2) / 120));
                    targetY = Math.max(-1, Math.min(1, (y - rect.top - rect.height / 2) / 120));
                    scheduleAnimation();
                }
                function resetGaze(){
                    targetX = 0;
                    targetY = 0;
                    scheduleAnimation();
                }
                document.addEventListener('mousemove', function(e){ track(e.clientX, e.clientY); });
                document.addEventListener('mouseleave', resetGaze);
                document.addEventListener('touchmove', function(e){ if (e.touches.length) track(e.touches[0].clientX, e.touches[0].clientY); }, {passive:true});
                document.addEventListener('touchend', resetGaze, {passive:true});
                function animate(){
                    animationFrame = 0;
                    currentX += (targetX - currentX) * .12;
                    currentY += (targetY - currentY) * .12;
                    icon.style.transform = 'translate3d(' + (currentX * 2) + 'px,' + (currentY * 1.5) + 'px,0) rotateX(' + (-currentY * 7) + 'deg) rotateY(' + (currentX * 9) + 'deg)';
                    for (var i = 0; i < pupils.length; i++) pupils[i].style.transform = 'translate(' + (currentX * 2.2) + 'px,' + (currentY * 1.8) + 'px)';
                    var opening = Math.min(7, Math.max(speaking ? level : 0, speaking ? .12 : 0) * 8);
                    if (mouth) mouth.setAttribute('d', 'M37 ' + (72 - opening * .15) + ' Q50 ' + (82 + opening) + ' 63 ' + (72 - opening * .15) + ' Q50 ' + (72 + opening) + ' 37 ' + (72 - opening * .15) + ' Z');
                    if (Math.abs(targetX - currentX) > .01 || Math.abs(targetY - currentY) > .01) {
                        scheduleAnimation();
                    }
                }
                function scheduleAnimation(){
                    if (!animationFrame) animationFrame = requestAnimationFrame(animate);
                }
                function blink(){
                    for (var i = 0; i < eyes.length; i++) eyes[i].style.transform = 'scaleY(.08)';
                    setTimeout(function(){ for (var j = 0; j < eyes.length; j++) eyes[j].style.transform = 'scaleY(1)'; }, 110);
                }
                function scheduleBlink(){ setTimeout(function(){ blink(); scheduleBlink(); }, 2800 + Math.random() * 3600); }
                scheduleBlink();
                var oldRefresh = window.refreshFloatingNav;
                window.refreshFloatingNav = function(title, subtitle, state){
                    oldRefresh(title, subtitle, state);
                    var next = String(state || 'READY').toUpperCase();
                    speaking = next === 'SPEAKING';
                    level = speaking ? .65 : 0;
                    scheduleAnimation();
                };
            })();

            (function(){
                var answer = document.getElementById('answerButton');
                var reject = document.getElementById('rejectButton');
                if (answer) answer.onclick = function(){
                    var shell = document.getElementById('navShell');
                    UNISOverlayBridge.postMessage(
                        shell && shell.classList.contains('callback-mode')
                            ? 'CMD_CALL_BACK'
                            : 'CMD_SEND_TEXT:answer'
                    );
                };
                if (reject) reject.onclick = function(){
                    var shell = document.getElementById('navShell');
                    UNISOverlayBridge.postMessage(
                        shell && shell.classList.contains('callback-mode')
                            ? 'CMD_DISMISS_CALL_CALLBACK'
                            : 'CMD_SEND_TEXT:reject'
                    );
                };
            })();

            window.onAssistantMessage = function(msg) {
                try {
                    if (!msg) return;
                    var text = String(msg).trim();
                    if (!text) return;
                    document.getElementById('subtitle').innerText = text.length > 36 ? text.slice(0, 36) + '…' : text;
                } catch (e) {}
            };

            window.onAccessibilityContext = function(payload) {
                try {
                    if (!payload) return;
                    var text = String(payload).trim();
                    if (text) {
                        document.getElementById('subtitle').innerText = text.length > 36 ? text.slice(0, 36) + '…' : text;
                    }
                } catch (e) {}
            };

            window.addEventListener(
                'load',
                function() {

                    try {
                        UNISOverlayBridge.uiReady();
                    } catch (e) {}

                }
            );

            function sendMsg(m) {
                try {
                    if (m) {
                        UNISOverlayBridge.postMessage(m);
                    }
                } catch (e) {
                    console.warn('Overlay message dispatch failed');
                }
            }

            </script>

            </body>
            </html>
        """.trimIndent()

        web.loadDataWithBaseURL(
            "https://app.unis.local/",
            page,
            "text/html",
            "UTF-8",
            null
        )

        web.visibility = View.GONE

        val handle = TextView(this)

        handle.tag = "unis_overlay_handle"
        // Keep the drag surface for repositioning without showing a second close button.
        handle.text = ""
        handle.setBackgroundColor(
            android.graphics.Color.TRANSPARENT
        )
        handle.setTextColor(
            0xFFFFFFFF.toInt()
        )
        handle.textSize = 1f
        handle.gravity = Gravity.CENTER
        handle.elevation = 4f
        handle.alpha = 0f
        handle.contentDescription = null
        handle.importantForAccessibility =
            View.IMPORTANT_FOR_ACCESSIBILITY_NO

        handle.isClickable = true
        handle.isFocusable = true

        handle.setOnTouchListener(DragTouchListener())

        val webLp =
            FrameLayout.LayoutParams(
                overlayWidth,
                overlayHeight
            )

        container.addView(
            web,
            webLp
        )

        val introAvatar = LayoutInflater.from(this)
            .inflate(R.layout.overlay_water_drop_intro, container, false)
        overlayIntroView = introAvatar
        val introTouchListener = DragTouchListener()
        introAvatar.setOnTouchListener(introTouchListener)
        val avatarWebView = WebView(this).apply {
            setBackgroundColor(android.graphics.Color.TRANSPARENT)
            isVerticalScrollBarEnabled = false
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            isFocusable = false
            isFocusableInTouchMode = false
            isClickable = false
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = false
            settings.allowFileAccess = true
            settings.allowContentAccess = false
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    mainHandler.post {
                        applyGeneralOverlayAvatarStyle(generalOverlayAvatarStyle)
                        applyGeneralOverlayAvatarColor(generalOverlayAvatarColor)
                    }
                }
            }
            setOnTouchListener(introTouchListener)
            loadUrl("file:///android_asset/unis_general_overlay_avatar.html")
        }
        generalOverlayAvatarWebView = avatarWebView
        (introAvatar as FrameLayout).addView(
            avatarWebView,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        container.addView(
            introAvatar,
            FrameLayout.LayoutParams(dp(180), dp(164), Gravity.CENTER)
        )
        applyGeneralOverlayAvatarStyle(overlayAvatarStyle)

        val responseCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0x58182638.toInt(), 0x580B1422.toInt())
            ).apply {
                cornerRadius = dp(20).toFloat()
                setStroke(dp(1), 0xB04FDFFF.toInt())
            }
            elevation = dp(12).toFloat()
            visibility = View.GONE
            alpha = 0f
            clipChildren = true
        }
        val responseScroll = ScrollView(this).apply {
            isFillViewport = false
            overScrollMode = View.OVER_SCROLL_NEVER
            isVerticalScrollBarEnabled = false
        }
        val responseContent = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        val responseText = TextView(this).apply {
            setTextColor(0xFFF7FAFF.toInt())
            textSize = 15f
            setLineSpacing(dp(2).toFloat(), 1.08f)
            gravity = Gravity.START
            includeFontPadding = true
            setShadowLayer(dp(4).toFloat(), 0f, dp(1).toFloat(), 0xC04FDFFF.toInt())
        }
        val livePreview = PreviewView(this).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
            contentDescription = "Live camera preview; frames are analyzed on this device"
        }
        val livePreviewFrame = FrameLayout(this).apply {
            addView(
                livePreview,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
        }
        val liveStatus = TextView(this).apply {
            text = localizedLiveCameraStatus(cameraOn = false)
            textSize = 11f
            setTextColor(0xFFEAFBFF.toInt())
            setPadding(dp(8), dp(4), dp(8), dp(4))
            background = GradientDrawable().apply {
                setColor(0xC0182638.toInt())
                cornerRadius = dp(8).toFloat()
            }
        }
        livePreviewFrame.addView(
            liveStatus,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.START
            ).apply {
                leftMargin = dp(8)
                bottomMargin = dp(8)
            }
        )
        val liveCameraContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            addView(
                livePreviewFrame,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    dp(168)
                )
            )
        }
        liveScenePreview = livePreview
        liveScenePreviewContainer = liveCameraContainer
        liveSceneStatus = liveStatus
        val responseImages = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            visibility = View.GONE
            gravity = Gravity.CENTER_VERTICAL
        }
        val responseImagesScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            visibility = View.GONE
            contentDescription = "Related images"
            setPadding(dp(6), dp(4), dp(6), dp(4))
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0xA0182638.toInt(), 0x880B1422.toInt())
            ).apply {
                cornerRadius = dp(14).toFloat()
                setStroke(dp(1), 0xB04FDFFF.toInt())
            }
            clipToOutline = true
            addView(
                responseImages,
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    dp(112)
                )
            )
        }
        val relatedImagesTitle = TextView(this).apply {
            text = "Related images"
            textSize = 12f
            setTextColor(0xFF9EEBFF.toInt())
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
        }
        val imageSearchStatus = TextView(this).apply {
            text = "Searching for images…"
            textSize = 13f
            setTextColor(0xFFEAF2FA.toInt())
            gravity = Gravity.CENTER
            visibility = View.GONE
        }
        val relatedImagesPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(10))
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0xF0182638.toInt(), 0xEE0B1422.toInt())
            ).apply {
                cornerRadius = dp(18).toFloat()
                setStroke(dp(1), 0xD04FDFFF.toInt())
            }
            elevation = dp(14).toFloat()
            addView(
                relatedImagesTitle,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    dp(22)
                )
            )
            addView(
                imageSearchStatus,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    dp(122)
                )
            )
            addView(
                responseImagesScroll,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    dp(122)
                )
            )
        }
        responseContent.addView(
            liveCameraContainer,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(8)
            }
        )
        responseContent.addView(
            responseText,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )
        responseScroll.addView(
            responseContent,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )
        responseCard.addView(
            responseScroll,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        container.addView(
            responseCard,
            FrameLayout.LayoutParams(
                overlayWidth - dp(20),
                dp(64),
                Gravity.TOP or Gravity.CENTER_HORIZONTAL
            ).apply {
                topMargin = dp(64)
            }
        )
        responseCard.visibility = View.GONE
        overlayResponseCard = responseCard
        overlayResponseText = responseText
        overlayResponseImages = responseImages
        overlayResponseImageViewport = responseImagesScroll
        overlayImageSearchStatus = imageSearchStatus
        overlayRelatedImagesPanel = relatedImagesPanel
        overlayResponseScroll = responseScroll
        responseWindowEnabled = overlayPrefs.getBoolean("response_window_enabled_v2", false)

        val handleLp =
            FrameLayout.LayoutParams(
                dp(42),
                dp(42)
            )

        handleLp.gravity =
            Gravity.TOP or Gravity.START

        handleLp.leftMargin =
            overlayWidth - dp(58)

        handleLp.topMargin =
            dp(20)

        container.addView(
            handle,
            handleLp
        )

        val responseWindowButton = TextView(this).apply {
            gravity = Gravity.CENTER
            textSize = 11f
            setTextColor(0xFFEAFBFF.toInt())
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            elevation = dp(8).toFloat()
            visibility = View.GONE
            isClickable = true
            isFocusable = true
            setOnClickListener {
                setResponseWindowEnabled(!responseWindowEnabled)
            }
        }
        responseWindowToggle = responseWindowButton
        updateResponseWindowToggle()
        val responseWindowButtonLayout = FrameLayout.LayoutParams(dp(54), dp(32)).apply {
            gravity = Gravity.TOP or Gravity.END
            rightMargin = dp(62)
            topMargin = dp(24)
        }
        container.addView(responseWindowButton, responseWindowButtonLayout)
        responseWindowButton.bringToFront()

        responseWindowButton.bringToFront()

        overlayView = container

        params =
            WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,

                if (
                    Build.VERSION.SDK_INT >=
                    Build.VERSION_CODES.O
                ) {
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                } else {
                    WindowManager.LayoutParams.TYPE_PHONE
                },

                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    (if (getSharedPreferences("unis_prefs", Context.MODE_PRIVATE)
                            .getBoolean("hide_overlay_on_outside_touch", true)
                    ) {
                        WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
                    } else {
                        0
                    }),

                PixelFormat.TRANSLUCENT
            )

        params.gravity =
            Gravity.BOTTOM or
                Gravity.CENTER_HORIZONTAL

        positionOverlayAtBottom()

        params.flags =
            params.flags or
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED

        overlayImeVisible = false
        val visibleFrame = Rect()
        container.viewTreeObserver.addOnGlobalLayoutListener {
            if (overlayView !== container || !container.isAttachedToWindow) return@addOnGlobalLayoutListener
            container.getWindowVisibleDisplayFrame(visibleFrame)
            val imeVisible = resources.displayMetrics.heightPixels - visibleFrame.bottom > dp(140)
            if (overlayImeVisible && !imeVisible) {
                restoreOverlayPositionAfterPromptInput(makeNonFocusable = false)
            }
            overlayImeVisible = imeVisible
        }

        try {

            if (overlayView?.parent == null) {
                windowManager.addView(
                    overlayView,
                    params
                )
            }

            overlayView?.visibility =
                View.GONE

            web.visibility = View.GONE

            Log.i(
                TAG,
                "UNIS/OVERLAY: OVERLAY_ATTACHED"
            )

        } catch (e: Exception) {

            Log.w(
                TAG,
                "addView failed",
                e
            )

            stopSelf()
            return
        }

        registerScreenPositionReceiver()
        registerReceivers()
        initializeAssistantManager()

        // Creating the overlay must not start microphone capture.
    }

    // ---------------------------------------------------------------------
    // RECEIVERS
    // ---------------------------------------------------------------------

    private fun registerReceivers() {

        // createOverlay() can be called again after its window is removed.
        // Keep the original process-lifetime receivers instead of registering
        // duplicates on every overlay recreation.
        if (receiversRegistered) {
            return
        }

        try {

            overlayResponseReceiver =
                object : BroadcastReceiver() {
                    override fun onReceive(ctx: Context?, intent: Intent?) {
                        val response = intent?.getStringExtra(EXTRA_OVERLAY_RESPONSE_TEXT)
                            ?.trim()
                            .orEmpty()
                        if (
                            response.isEmpty() ||
                            serviceDestroyed ||
                            incomingCallActive
                        ) {
                            return
                        }
                        if (intent?.getBooleanExtra(EXTRA_OVERLAY_RESPONSE_PROGRESS, false) == true) {
                            if (!OverlayVisibilityPolicy.shouldShowResponseWindow(
                                    OverlayVisibilityPolicy.shouldEnableResponseWindowForSession(
                                        responseWindowEnabled,
                                        liveSceneScanUiVisible,
                                        powerButtonDropMode || powerButtonPromptMode
                                    ),
                                    appLiveConversationModeActive
                                ) ||
                                overlayView?.visibility != View.VISIBLE
                            ) return
                            updateOverlayConversationProgress(response)
                            return
                        }
                        lastOverlayResponseText = response
                        if (!OverlayVisibilityPolicy.shouldShowResponseWindow(
                                OverlayVisibilityPolicy.shouldEnableResponseWindowForSession(
                                    responseWindowEnabled,
                                    liveSceneScanUiVisible,
                                    powerButtonDropMode || powerButtonPromptMode
                                ),
                                appLiveConversationModeActive
                            ) ||
                            overlayView?.visibility != View.VISIBLE
                        ) return

                        val imageSearchQuery = if (
                            overlayImageSearchGeneration == null &&
                            !closeAfterOverlayImageSearch
                        ) {
                            overlayResponseImageQuery.also {
                                overlayResponseImageQuery = null
                            }
                        } else {
                            null
                        }
                        showOverlayConversationCard(response, imageSearchQuery)
                        Log.i(TAG, "UNIS/OVERLAY: synchronized response window with assistant speech")
                    }
                }

            ContextCompat.registerReceiver(
                this,
                overlayResponseReceiver,
                IntentFilter(ACTION_OVERLAY_RESPONSE_UPDATED),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )

        } catch (e: Exception) {
            Log.w(TAG, "Overlay response receiver registration failed", e)
        }

        try {
            overlayAvatarSpeechReceiver = object : BroadcastReceiver() {
                override fun onReceive(ctx: Context?, intent: Intent?) {
                    val script = intent
                        ?.getStringExtra(EXTRA_OVERLAY_AVATAR_SPEECH_SCRIPT)
                        ?.takeIf { it.isNotBlank() }
                    val state = intent
                        ?.getStringExtra(EXTRA_OVERLAY_AVATAR_SPEECH_STATE)
                        ?.takeIf { it == "SPEAKING" || it == "IDLE" }

                    state?.let { updateOverlayResponseSpeechState(it == "SPEAKING") }
                    if (serviceDestroyed || overlayView?.visibility != View.VISIBLE) return
                    state?.let(::updateNativeAvatarExpression)
                    script?.let(::notifyOverlayAvatarSpeech)
                }
            }
            ContextCompat.registerReceiver(
                this,
                overlayAvatarSpeechReceiver,
                IntentFilter(ACTION_OVERLAY_AVATAR_SPEECH),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
        } catch (e: Exception) {
            Log.w(TAG, "Overlay avatar speech receiver registration failed", e)
        }

        try {

            accessibilityReceiver =
                object : BroadcastReceiver() {

                    override fun onReceive(
                        ctx: Context?,
                        intent: Intent?
                    ) {

                        val payload =
                            intent?.getStringExtra(
                                "context"
                            ) ?: return

                        mainHandler.post {

                            try {

                                overlayWebView?.evaluateJavascript(
                                    "window.onAccessibilityContext && " +
                                        "window.onAccessibilityContext(" +
                                        JSONObject.quote(
                                            payload
                                        ) +
                                        ")",
                                    null
                                )

                            } catch (e: Exception) {

                                Log.w(
                                    TAG,
                                    "Accessibility context failed",
                                    e
                                )
                            }

                        }
                    }
                }

            ContextCompat.registerReceiver(
                this,
                accessibilityReceiver,
                IntentFilter(
                    "com.unis.ACTION_ACCESSIBILITY_CONTEXT"
                ),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )

        } catch (e: Exception) {

            Log.w(
                TAG,
                "Accessibility receiver failed",
                e
            )
        }

        try {

            overlayNavReceiver =
                object : BroadcastReceiver() {

                    override fun onReceive(
                        ctx: Context?,
                        intent: Intent?
                    ) {

                        if (intent == null) {
                            return
                        }

                        val title =
                            intent.getStringExtra(
                                "title"
                            ) ?: navTitle

                        val subtitle =
                            intent.getStringExtra(
                                "subtitle"
                            ) ?: navSubtitle

                        val state =
                            intent.getStringExtra(
                                "state"
                            ) ?: navState

                        refreshOverlayWidget(
                            title,
                            subtitle,
                            state
                        )
                    }
                }

            ContextCompat.registerReceiver(
                this,
                overlayNavReceiver,
                IntentFilter(
                    "com.unis.ACTION_REFRESH_NAV_WIDGET"
                ),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )

        } catch (e: Exception) {

            Log.w(
                TAG,
                "Nav receiver failed",
                e
            )
        }

        try {

            recognizedTextReceiver =
                object : BroadcastReceiver() {

                    override fun onReceive(
                        ctx: Context?,
                        intent: Intent?
                    ) {

                        if (intent == null) {
                            return
                        }

                        val text =
                            intent.getStringExtra(
                                "text"
                            ) ?: return

                        try {

                            if (
                                intent.getBooleanExtra(
                                    "routed_to_main",
                                    false
                                )
                            ) {
                                return
                            }

                            if (
                                intent.getBooleanExtra(
                                    "power_button",
                                    false
                                )
                            ) {

                                activateSession()

                                startListeningFromOverlay()
                            }

                            sendCommandToMainActivity(
                                text
                            )

                        } catch (e: Exception) {

                            Log.w(
                                TAG,
                                "Recognized text processing failed",
                                e
                            )
                        }
                    }
                }

            ContextCompat.registerReceiver(
                this,
                recognizedTextReceiver,
                IntentFilter(
                    "com.unis.ACTION_RECOGNIZED_TEXT"
                ),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )

        } catch (e: Exception) {

            Log.w(
                TAG,
                "recognizedTextReceiver failed",
                e
            )
        }

        try {

            commandCompleteReceiver =
                object : BroadcastReceiver() {

                    override fun onReceive(
                        ctx: Context?,
                        intent: Intent?
                    ) {

                        if (
                            intent?.getBooleanExtra(
                                "command_complete",
                                false
                            ) == true
                        ) {
                            mainHandler.removeCallbacks(closeSessionRunnable)
                            if (continueWaterDropListeningAfterCommand &&
                                powerButtonDropMode &&
                                !incomingCallActive
                            ) {
                                continueWaterDropListeningAfterCommand = false
                                powerButtonListeningEnabled = true
                                AssistantStateManager.updateState(AssistantState.LISTENING)
                                Log.i(TAG, "UNIS/OVERLAY: conversational response complete; listening for the next command")
                                startListeningFromOverlay()
                            } else {
                                continueWaterDropListeningAfterCommand = false
                                Log.i(TAG, "Command complete")
                                closeAssistantSession()
                            }
                        }
                    }
                }

            ContextCompat.registerReceiver(
                this,
                commandCompleteReceiver,
                IntentFilter(
                    "com.unis.ACTION_COMMAND_COMPLETE"
                ),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )

        } catch (e: Exception) {

            Log.w(
                TAG,
                "commandCompleteReceiver failed",
                e
            )
        }

        try {

            overlayWsReceiver =
                object : BroadcastReceiver() {

                    override fun onReceive(
                        ctx: Context?,
                        intent: Intent?
                    ) {

                        val msg =
                            intent?.getStringExtra(
                                "msg"
                            ) ?: return

                        try {

                            when {

                                msg == "APP_FOREGROUND" -> {
                                    handleMainActivityVisibility(true)
                                    return
                                }

                                msg == "APP_BACKGROUND" -> {
                                    handleMainActivityVisibility(false)
                                    return
                                }

                                msg == "show" -> {
                                    explicitOverlayRequestActive = true
                                    clearTaskCompletionOverlayDismissal()
                                    showOverlayPanel()
                                }

                                msg == "hide" ->
                                    hideOverlayPanel(removeWindow = true)

                                msg.startsWith("state:") -> {
                                    val state = msg.substringAfter("state:").trim()
                                    if (state.isNotBlank()) {
                                        refreshOverlayWidget(
                                            navTitle,
                                            navSubtitle,
                                            state
                                        )
                                    }
                                }

                                msg == "WAKE_ON" -> {
                                    if (wakeEngineEnabled()) {
                                        persistentOverlayRequested = true
                                        overlayExplicitlyDismissed = false
                                        clearTaskCompletionOverlayDismissal()
                                        startWakeListening()
                                    } else {
                                        Log.i(TAG, "UNIS/MIC: ignored wake request because wake mode is disabled")
                                    }
                                }

                                msg == "MIC_OFF" -> {
                                    persistentOverlayRequested = false
                                    stopMicrophone("user_disabled_wake")
                                    releaseWakeCpuLock()
                                }

                                msg == "CMD_OPEN_PROMPT" -> {
                                    activateSession()
                                    showOverlayPanel()
                                    AssistantStateManager.updateState(AssistantState.OVERLAY_SHOWN)
                                }

                                msg.startsWith("CMD_SET_AVATAR_STYLE:") -> {
                                    setOverlayAvatarStyle(msg.substringAfter(':'))
                                }

                                msg.startsWith("CMD_SET_ASSISTANT_NAME:") -> {
                                    val newName = msg.substringAfter(':').trim()
                                    if (newName.isNotEmpty() && newName.codePointCount(0, newName.length) <= 30) {
                                        navTitle = newName
                                        refreshOverlayWidget(newName, navSubtitle, navState)
                                    }
                                }

                                msg.startsWith("CMD_SET_AVATAR_COLOR:") -> {
                                    setOverlayAvatarColor(msg.substringAfter(':'))
                                }

                                msg.startsWith("CMD_SET_AVATAR_EXPRESSION:") -> {
                                    setOverlayAvatarExpression(msg.substringAfter(':'))
                                }

                                msg.startsWith(
                                    "REQ_ACC"
                                ) -> {

                                    val req =
                                        Intent(
                                            "com.unis.ACTION_REQUEST_ACCESSIBILITY"
                                        )

                                    req.setPackage(
                                        packageName
                                    )

                                    sendBroadcast(req)
                                }

                                msg.startsWith(
                                    "CMD_START_LISTEN"
                                ) ->
                                    startListeningFromOverlay()

                                msg == "CMD_PROMPT_AVATAR_TAP" -> {
                                    if (powerButtonPromptMode && !powerButtonIntroVisible) {
                                        returnToPowerButtonIntro()
                                    } else {
                                        powerButtonListeningEnabled = true
                                        startListeningFromOverlay()
                                    }
                                }

                                msg == "CMD_OPEN_APP_INTERFACE" -> openAppInterface()

                                msg == "CMD_SCAN_IMAGE" -> {
                                    try {
                                        val scanIntent = Intent(this@OverlayService, MainActivity::class.java)
                                            .addFlags(
                                                Intent.FLAG_ACTIVITY_NEW_TASK or
                                                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                                                    Intent.FLAG_ACTIVITY_CLEAR_TOP
                                            )
                                            .putExtra("overlay_scan_image", true)
                                        startActivity(scanIntent)
                                        refreshOverlayWidget("UNIS", "Scan surroundings and ask UNIS", "PROCESSING")
                                    } catch (e: Exception) {
                                        Log.w(TAG, "Overlay camera scan launch failed", e)
                                        speakOverlayResponse("I could not open the camera scan.")
                                    }
                                }

                                msg == "CMD_CLOSE_OVERLAY" -> {
                                    if (togglePowerButtonPresentation()) {
                                        Log.i(TAG, "UNIS/OVERLAY: close tap switched the active power-button presentation")
                                        return
                                    }
                                    Log.i(TAG, "UNIS/OVERLAY: physical close requested")
                                    overlayExplicitlyDismissed = true
                                    explicitOverlayRequestActive = false
                                    persistentOverlayRequested = false
                                    sessionActive = false
                                    persistExplicitOverlaySession(false)
                                    powerButtonPromptMode = false
                                    stopMicrophone("explicit_overlay_close")
                                    hideOverlayPanel(removeWindow = false)
                                }

                                msg == "CMD_CANCEL_CALL_OVERLAY" -> {
                                    hideIncomingCallOverlay()
                                }

                                msg == "CMD_DISABLE_CALL_ASSISTANT" -> {
                                    if (incomingCallActive || incomingCallLifecycleActive) {
                                        stopMicrophone("incoming_call_assistant_disabled")
                                        hideIncomingCallOverlay()
                                    }
                                }

                                msg == "CMD_CALL_BACK" -> {
                                    callBackIncomingCaller()
                                }

                                msg == "CMD_DISMISS_CALL_CALLBACK" -> {
                                    dismissIncomingCallCallbackPanel()
                                }

                                msg == "CMD_ADD_MEDIA" -> {
                                    try {
                                        startActivity(
                                            Intent(this@OverlayService, MainActivity::class.java)
                                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                                                .putExtra("overlay_pick_media", true)
                                        )
                                    } catch (e: Exception) {
                                        Log.w(TAG, "Overlay media picker launch failed", e)
                                        speakOverlayResponse("I could not open the media picker.")
                                    }
                                }

                                msg.startsWith(
                                    "CMD_TOGGLE_PANEL"
                                ) -> {

                                    if (
                                        overlayWebView?.visibility ==
                                        View.VISIBLE
                                    ) {
                                        hideOverlayPanel(removeWindow = true)
                                    } else {
                                        showOverlayPanel()
                                    }
                                }

                                msg.startsWith(
                                    "MSG:"
                                ) -> {

                                    val payload =
                                        msg.substringAfter(
                                            "MSG:"
                                        )

                                    overlayResponseImageQuery =
                                        payload.takeIf(ImageSearchPolicy::shouldSearch)
                                    sendCommandToMainActivity(
                                        payload
                                    )
                                }

                                msg.startsWith(
                                    "CMD_SEND_TEXT:"
                                ) -> {

                                    val payload =
                                        msg.substringAfter(
                                            "CMD_SEND_TEXT:"
                                        )

                                    if (incomingCallActive && handleIncomingCallDecision(payload)) {
                                        Log.i(TAG, "UNIS-CallVoice: button/text call decision handled without opening a general session")
                                    } else {
                                        overlayResponseImageQuery =
                                            payload.takeIf(ImageSearchPolicy::shouldSearch)
                                        activateSession()
                                        showOverlayPanel()

                                        sendCommandToMainActivity(
                                            payload
                                        )
                                    }
                                }

                                else -> {

                                    /*
                                     * AssistantManager.sendMessageToBackend()
                                     * must be accessible.
                                     *
                                     * If your current AssistantManager.kt still
                                     * declares it private, change it there to:
                                     *
                                     * fun sendMessageToBackend(message: String) { ... }
                                     */
                                    assistantManager
                                        ?.sendMessageToBackend(msg)
                                }
                            }

                        } catch (e: Exception) {

                            Log.w(
                                TAG,
                                "Overlay WS handling failed",
                                e
                            )
                        }
                    }
                }

            ContextCompat.registerReceiver(
                this,
                overlayWsReceiver,
                IntentFilter(
                    "com.unis.ACTION_OVERLAY_WS"
                ),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )

        } catch (e: Exception) {

            Log.w(
                TAG,
                "overlayWsReceiver failed",
                e
            )
        }

        receiversRegistered = true
    }

    // ---------------------------------------------------------------------
    // ASSISTANT MANAGER
    // ---------------------------------------------------------------------

    private fun initializeAssistantManager() {
        if (assistantManager != null) {
            return
        }

        try {

            assistantManager =
                AssistantManager(this) { msg ->

                    mainHandler.post {

                        try {
                            if (serviceDestroyed) return@post

                            val imageSearchQuery = overlayResponseImageQuery
                            overlayResponseImageQuery = null
                            showOverlayConversationCard(msg, imageSearchQuery)

                            if (pendingOverlayVoiceReply) {
                                pendingOverlayVoiceReply = false
                                val continueListening = pendingOverlayVoiceReplyContinueListening
                                pendingOverlayVoiceReplyContinueListening = false
                                val responseLanguageTag = pendingOverlayVoiceReplyLanguageTag
                                pendingOverlayVoiceReplyLanguageTag = null
                                assistantMessageStateResetRunnable?.let(mainHandler::removeCallbacks)
                                assistantMessageStateResetRunnable = null
                                overlayWebView?.evaluateJavascript(
                                    "window.onAssistantMessage && " +
                                        "window.onAssistantMessage(" +
                                        JSONObject.quote(msg) +
                                        ")",
                                    null
                                )
                                if (continueListening) {
                                    continueWaterDropListeningAfterCommand = false
                                    speakOverlayResponse(
                                        msg,
                                        closeSessionAfterSpeech = false,
                                        languageTag = responseLanguageTag,
                                        afterSpeech = {
                                            if (!serviceDestroyed && sessionActive && !incomingCallActive) {
                                                powerButtonListeningEnabled = true
                                                AssistantStateManager.updateState(AssistantState.LISTENING)
                                                startListeningFromOverlay()
                                            }
                                        }
                                    )
                                } else {
                                    speakOverlayResponse(msg, languageTag = responseLanguageTag)
                                }
                                return@post
                            }

                            overlayWebView?.evaluateJavascript(
                                "window.onAssistantMessage && " +
                                    "window.onAssistantMessage(" +
                                    JSONObject.quote(msg) +
                                    ")",
                                null
                            )

                            AssistantStateManager.updateState(
                                AssistantState.SPEAKING
                            )

                            assistantMessageStateResetRunnable?.let(mainHandler::removeCallbacks)
                            val resetSpeakingState = Runnable {
                                assistantMessageStateResetRunnable = null
                                if (!serviceDestroyed &&
                                    AssistantStateManager.getState() == AssistantState.SPEAKING
                                ) {
                                    AssistantStateManager.updateState(AssistantState.IDLE)
                                }
                            }
                            assistantMessageStateResetRunnable = resetSpeakingState
                            mainHandler.postDelayed(resetSpeakingState, 1800L)

                        } catch (e: Exception) {

                            Log.w(
                                TAG,
                                "Assistant message delivery failed",
                                e
                            )
                        }
                    }
                }

        } catch (e: Exception) {

            Log.w(
                TAG,
                "AssistantManager initialization failed",
                e
            )
        }
    }

    // ---------------------------------------------------------------------
    // MICROPHONE CONTROL
    // ---------------------------------------------------------------------

    /**
     * HARD microphone shutdown.
     *
     * This is the central fix.
     *
     * Every place that hides the overlay or ends a session calls this method.
     */
    private fun stopMicrophone(reason: String) {

        val stop = Runnable {

            mainHandler.removeCallbacks(wakeRestartRunnable)

            Log.i(
                TAG,
                "UNIS/MIC: STOP reason=$reason"
            )

            wakeListening = false
            commandListening = false
            listening = false
            wakeHandoffInProgress = false
            resetAvatarAudioLevel()

            // Delegate to centralized MicrophoneManager
            MicrophoneManager.stopListening(reason)
            ensureOverlayForeground(
                cameraActive = liveSceneCameraActive,
                microphoneActive = false
            )

            releaseCommandAudioFocus()
            mainHandler.removeCallbacks(commandTimeoutRunnable)

            Log.i(
                TAG,
                "UNIS/MIC: MICROPHONE_OFF"
            )
        }

        if (Looper.myLooper() == Looper.getMainLooper()) {
            stop.run()
        } else {
            mainHandler.post(stop)
        }
    }

    private fun wakeEngineEnabled(): Boolean {
        return getSharedPreferences("unis_prefs", Context.MODE_PRIVATE)
            .getBoolean("wake.engine.enabled", false)
    }

    private fun alwaysOnOverlayEnabled(): Boolean {
        return getSharedPreferences("unis_prefs", Context.MODE_PRIVATE)
            .getBoolean("overlay.always_on", false)
    }

    private fun requestCommandAudioFocus(): Boolean {
        val audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
        val listener = AudioManager.OnAudioFocusChangeListener { }
        commandAudioFocusListener = listener
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
                .setAudioAttributes(
                    android.media.AudioAttributes.Builder()
                        .setUsage(android.media.AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setOnAudioFocusChangeListener(listener)
                .build()
            commandAudioFocusRequest = request
            commandAudioFocusHeld = audioManager.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        } else {
            @Suppress("DEPRECATION")
            val result = audioManager.requestAudioFocus(
                listener,
                AudioManager.STREAM_VOICE_CALL,
                AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE
            )
            commandAudioFocusHeld = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        }
        return commandAudioFocusHeld
    }

    private fun releaseCommandAudioFocus() {
        if (!commandAudioFocusHeld) return
        val audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        if (audioManager == null) {
            commandAudioFocusRequest = null
            commandAudioFocusHeld = false
            commandAudioFocusListener = null
            return
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                commandAudioFocusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
            } else {
                @Suppress("DEPRECATION")
                commandAudioFocusListener?.let { audioManager.abandonAudioFocus(it) }
            }
        } catch (_: Exception) {
        } finally {
            commandAudioFocusRequest = null
            commandAudioFocusHeld = false
            commandAudioFocusListener = null
        }
    }

    /**
     * Wake-word microphone.
     *
     * This is allowed ONLY while the assistant is dormant.
     */
    private fun startWakeListening() {

        if (serviceDestroyed) {
            return
        }

        if (!OverlayConversationPolicy.shouldStartOverlayRecognition(appLiveConversationModeActive)) {
            Log.i(TAG, "UNIS/MIC: wake listening blocked; Live session owns the microphone")
            return
        }

        if (powerButtonIntroPending || powerButtonIntroVisible || pendingCommandAfterIntro) {
            Log.i(TAG, "UNIS/MIC: wake listening blocked until the water-drop intro is tapped")
            return
        }

        if (!persistentOverlayRequested) {
            Log.i(TAG, "UNIS/MIC: wake listening blocked until wake mode is explicitly enabled")
            return
        }

        if (!wakeEngineEnabled()) {
            return
        }

        if (
            overlayView?.visibility != View.GONE &&
            sessionActive
        ) {
            return
        }

        if (wakeListening) {
            return
        }

        if (commandListening) {
            return
        }

        if (
            getSharedPreferences(
                "unis_prefs",
                Context.MODE_PRIVATE
            ).getBoolean(
                "app_voice_priority",
                false
            )
        ) {
            return
        }

        if (!hasAudioPermission()) {

            Log.w(
                TAG,
                "UNIS/MIC: Wake listening waiting for permission"
            )

            return
        }

        mainHandler.post {

            if (
                serviceDestroyed ||
                !OverlayConversationPolicy.shouldStartOverlayRecognition(appLiveConversationModeActive) ||
                wakeListening ||
                commandListening ||
                powerButtonIntroPending ||
                powerButtonIntroVisible ||
                pendingCommandAfterIntro ||
                !persistentOverlayRequested ||
                !wakeEngineEnabled() ||
                (overlayView?.visibility != View.GONE && sessionActive) ||
                getSharedPreferences(
                    "unis_prefs",
                    Context.MODE_PRIVATE
                ).getBoolean(
                    "app_voice_priority",
                    false
                ) ||
                !hasAudioPermission()
            ) {
                return@post
            }

            if (!ensureOverlayForeground(
                    cameraActive = liveSceneCameraActive,
                    microphoneActive = true
                )
            ) {
                Log.e(TAG, "UNIS/MIC: wake listening blocked because microphone foreground service could not start")
                refreshOverlayWidget("UNIS", "Voice service unavailable", "ERROR")
                return@post
            }

            try {

                wakeListening = true
                wakeHandoffInProgress = false

                // Delegate to centralized MicrophoneManager
                val generation = MicrophoneManager.startWakeListening(
                    createWakeRecognitionListener()
                )

                if (generation < 0) {
                    Log.w(TAG, "MicrophoneManager rejected wake listening")
                    wakeListening = false
                    stopMicrophone("microphone_manager_rejected")
                    return@post
                }

                acquireWakeCpuLockIfEnabled()
                wakeRestartDelayMs = 500L
                if (!sessionActive && !incomingCallActive) {
                    refreshOverlayWidget(
                        "UNIS",
                        "Listening for wake word",
                        "LISTENING"
                    )
                }
                Log.i(
                    TAG,
                    "UNIS/MIC: WAKE_LISTENING_ON (gen=$generation)"
                )

            } catch (e: Exception) {
                PlatformDiagnostics.recordError("wake_listener_start_failed", e)
                Log.w(
                    TAG,
                    "Wake listening failed",
                    e
                )

                stopMicrophone(
                    "wake_start_failed"
                )

                if (!serviceDestroyed) {

                    mainHandler.postDelayed(
                        {
                            startWakeListening()
                        },
                        1000L
                    )
                }
            }
        }
    }

    private fun createWakeRecognitionListener():
        RecognitionListener {

        return object : RecognitionListener {

            override fun onReadyForSpeech(
                params: android.os.Bundle
            ) {
            }

            override fun onBeginningOfSpeech() {
            }

            override fun onRmsChanged(
                rmsdB: Float
            ) {
                publishAudioLevel(rmsdB)
            }

            override fun onBufferReceived(
                buffer: ByteArray
            ) {
            }

            override fun onPartialResults(
                partialResults: android.os.Bundle
            ) {
                val raw = partialResults
                    .getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    .orEmpty()
                if (!wakeHandoffInProgress && extractWakeCommand(raw) != null) {
                    processWakeText(raw)
                }
            }

            override fun onEvent(
                eventType: Int,
                params: android.os.Bundle
            ) {
            }

            override fun onEndOfSpeech() {
            }

            override fun onResults(
                results: android.os.Bundle
            ) {
                val raw =
                    results
                        .getStringArrayList(
                            SpeechRecognizer.RESULTS_RECOGNITION
                        )
                        ?.firstOrNull()
                        .orEmpty()

                if (extractWakeCommand(raw) == null) {
                    stopWakeRecognizer()
                    restartWakeListening(250L)
                } else {
                    processWakeText(raw)
                }
            }

            override fun onError(
                error: Int
            ) {

                Log.w(
                    TAG,
                    "Wake recognizer error=$error"
                )

                stopWakeRecognizer()
                restartWakeListening(500L)
            }
        }
    }

    private fun restartWakeListening(delayMs: Long) {
        if (serviceDestroyed || !wakeEngineEnabled()) return
        mainHandler.removeCallbacks(wakeRestartRunnable)
        val retryDelay = maxOf(delayMs, wakeRestartDelayMs)
        wakeRestartDelayMs = minOf(wakeRestartDelayMs * 2, 10_000L)
        mainHandler.postDelayed(wakeRestartRunnable, retryDelay)
    }

    private fun processWakeText(raw: String) {
        if (serviceDestroyed || wakeHandoffInProgress) return
        val command = extractWakeCommand(raw) ?: return
        if (OverlayConversationPolicy.isAssistantStopCommand(command)) {
            stopAssistantFromVoiceCommand(command)
            return
        }
        val wakeGreetingRequested = command == "__unis_wake_greeting__"
        wakeHandoffInProgress = true
        powerButtonIntroPending = true
        Log.i(TAG, "UNIS/VOICE: WAKE_RESULT=$raw")
        AssistantStateManager.updateState(AssistantState.WAKE_DETECTED)
        sendBroadcast(Intent("com.unis.ACTION_HOTWORD_DETECTED").setPackage(packageName).putExtra("text", raw))
        stopWakeRecognizer()
        activateSession()
        Log.i(TAG, "UNIS/WAKE: Wake detected")
        val currentSession = sessionGeneration
        if (!ensureOverlayPermission()) {
            powerButtonIntroPending = false
            if (command.isNotBlank()) {
                sendCommandToMainActivity(command)
                scheduleFollowUpOrClose()
            } else {
                AssistantStateManager.updateState(AssistantState.OVERLAY_SHOWN)
                Log.w(TAG, "UNIS/OVERLAY: wake detected but overlay permission is unavailable; command listening requires the overlay")
            }
            return
        }
        showOverlayAndWhenReady(currentSession) {
            if (wakeGreetingRequested) {
                AssistantStateManager.updateState(AssistantState.SPEAKING)
                speakOverlayResponse(
                    wakeGreetingResponse(raw),
                    afterSpeech = {
                        if (!serviceDestroyed && !incomingCallActive) {
                            AssistantStateManager.updateState(AssistantState.LISTENING)
                            startListeningFromOverlay()
                        }
                    },
                    closeSessionAfterSpeech = false
                )
            } else if (command.isNotBlank()) {
                AssistantStateManager.updateState(AssistantState.LISTENING)
                AssistantStateManager.updateState(AssistantState.PROCESSING)
                sendCommandToMainActivity(command)
                scheduleFollowUpOrClose()
            } else {
                AssistantStateManager.updateState(AssistantState.LISTENING)
                refreshOverlayWidget("UNIS", "Listening for your command", "LISTENING")
                Log.i(TAG, "UNIS/WAKE: wake phrase accepted; starting command listening")
                startListeningFromOverlay()
            }
        }
    }

    private fun wakeGreetingResponse(wakeText: String = ""): String {
        val prefs = getSharedPreferences("unis_prefs", Context.MODE_PRIVATE)
        val language = AssistantResponseLanguagePolicy.resolve(
            wakeText,
            prefs.getString("language", "en-US"),
            null
        )
        return AssistantGreetingPolicy.greeting(
            prefs.getString("owner_name", ""),
            language,
            Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        )
    }

    private fun stopWakeRecognizer() {

        wakeListening = false
        wakeHandoffInProgress = false
        releaseWakeCpuLock()

        // MicrophoneManager owns the only SpeechRecognizer instance. If its
        // wake session remains WAKE_LISTENING, command startup is rejected.
        MicrophoneManager.stopListening("wake_recognizer_stopped")

        Log.i(
            TAG,
            "UNIS/MIC: WAKE_RECOGNIZER_OFF (central microphone released)"
        )
    }

    private fun releaseOverlayRecognitionForLiveSession() {
        mainHandler.removeCallbacks(wakeRestartRunnable)
        mainHandler.removeCallbacks(commandTimeoutRunnable)
        wakeListening = false
        commandListening = false
        commandRecognizerReady = false
        listening = false
        wakeHandoffInProgress = false
        stopWakeRecognizer()
        releaseCommandAudioFocus()
        Log.i(TAG, "UNIS/MIC: overlay recognizer released; LiveAudioSession owns capture")
    }

    private fun stopAssistantFromVoiceCommand(command: String) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { stopAssistantFromVoiceCommand(command) }
            return
        }
        if (incomingCallActive || incomingCallLifecycleActive) return

        Log.i(TAG, "UNIS/VOICE: assistant stop command recognized")
        setPowerButtonOverlaySessionActive(false)
        val prefs = getSharedPreferences("unis_prefs", Context.MODE_PRIVATE)
        prefs.edit()
            .putBoolean("wake.engine.enabled", false)
            .putBoolean(KEY_EXPLICIT_OVERLAY_SESSION, false)
            .putBoolean(KEY_TASK_COMPLETION_OVERLAY_DISMISSED, true)
            .apply()

        mainHandler.removeCallbacks(wakeRestartRunnable)
        mainHandler.removeCallbacks(commandTimeoutRunnable)
        mainHandler.removeCallbacks(normalOverlayNoInputRunnable)
        mainHandler.removeCallbacks(waterDropNoInputRunnable)
        mainHandler.removeCallbacks(closeSessionRunnable)
        normalOverlayNoInputPending = false
        persistentOverlayRequested = false
        wakeListening = false
        wakeHandoffInProgress = false
        sessionActive = false
        explicitOverlayRequestActive = false
        overlayExplicitlyDismissed = true
        powerButtonIntroPending = false
        powerButtonIntroVisible = false
        powerButtonPromptMode = false
        powerButtonListeningEnabled = false
        powerButtonDropMode = false
        pendingCommandAfterIntro = false
        commandListening = false
        commandRecognizerReady = false
        listening = false
        liveSceneCameraStartupPending = false
        appConversationModeActive = false
        appLiveConversationModeActive = false
        sessionGeneration += 1L
        dismissOverlayAfterTaskCompletion()
        stopWakeRecognizer()
        stopMicrophone("voice_stop_command")
        stopLiveSceneCamera()
        try {
            textToSpeech?.stop()
        } catch (error: RuntimeException) {
            Log.w(TAG, "Could not stop speech after voice stop command", error)
        }
        stopNativeAvatarListeningAnimation()
        stopAvatarBlinking()
        AssistantStateManager.updateState(AssistantState.IDLE)
        hideOverlayPanel(removeWindow = false, force = true)
    }

    // ---------------------------------------------------------------------
    // COMMAND LISTENING
    // ---------------------------------------------------------------------

    private fun cancelIncomingCallListenerRestart() {
        callListenerRestartRunnable?.let(mainHandler::removeCallbacks)
        callListenerRestartRunnable = null
    }

    private fun scheduleIncomingCallListenerRestart(reason: String, failedAttempt: Boolean) {
        if (serviceDestroyed || callListenerCircuitOpen || !incomingCallActive || !incomingCallLifecycleActive ||
            !sessionActive || incomingCallOverlayDismissed
        ) {
            return
        }

        if (failedAttempt) {
            callListenerConsecutiveFailures++
            if (!IncomingCallRetryPolicy.shouldRetryAfterFailure(callListenerConsecutiveFailures)) {
                callListenerCircuitOpen = true
                cancelIncomingCallListenerRestart()
                AssistantStateManager.updateState(AssistantState.CALL_LISTENING)
                refreshOverlayWidget("UNIS", "Voice control unavailable; use call buttons", "ERROR")
                Log.e(TAG, "UNIS/CALL: listener retry circuit opened after $callListenerConsecutiveFailures failures; manual call controls remain available")
                return
            }
        }

        cancelIncomingCallListenerRestart()
        val delayMs = if (failedAttempt) {
            IncomingCallRetryPolicy.failureDelayMillis(callListenerConsecutiveFailures)
        } else {
            IncomingCallRetryPolicy.NORMAL_RELISTEN_DELAY_MS
        }
        val retry = Runnable {
            callListenerRestartRunnable = null
            if (!serviceDestroyed && incomingCallActive && incomingCallLifecycleActive &&
                sessionActive && !incomingCallOverlayDismissed && !commandListening
            ) {
                Log.i(TAG, "UNIS/CALL: listener restart reason=$reason failureCount=$callListenerConsecutiveFailures delayMs=$delayMs")
                startListeningFromOverlay()
            }
        }
        callListenerRestartRunnable = retry
        mainHandler.postDelayed(retry, delayMs)
        Log.i(TAG, "UNIS/CALL: listener restart scheduled reason=$reason failureCount=$callListenerConsecutiveFailures delayMs=$delayMs")
    }

    private fun startListeningFromOverlay() {

        if (serviceDestroyed) {
            return
        }
        if (!OverlayConversationPolicy.shouldStartOverlayRecognition(appLiveConversationModeActive)) {
            Log.i(TAG, "UNIS/MIC: command listening blocked; Live session owns the microphone")
            return
        }
        val remainingSpeechQuietMs =
            overlaySpeechQuietUntilElapsed - android.os.SystemClock.elapsedRealtime()
        if (overlaySpeechPlaybackActive || remainingSpeechQuietMs > 0L) {
            overlayListenerStartDeferredForSpeech = true
            mainHandler.removeCallbacks(overlaySpeechCooldownListener)
            mainHandler.postDelayed(
                overlaySpeechCooldownListener,
                if (overlaySpeechPlaybackActive) {
                    OVERLAY_SPEECH_RECOGNITION_COOLDOWN_POLL_MS
                } else {
                    remainingSpeechQuietMs
                }
            )
            Log.i(TAG, "UNIS/MIC: listener start deferred until assistant speech audio has cleared")
            return
        }
        if (OverlayVisibilityPolicy.shouldBlockDisabledWaterDropListener(
                powerButtonDropMode,
                powerButtonListeningEnabled,
                incomingCallActive
            )
        ) {
            Log.i(TAG, "UNIS/MIC: water-drop microphone is disabled")
            return
        }

        val callPrefs = getSharedPreferences("unis_prefs", Context.MODE_PRIVATE)
        val persistedIncomingState = callPrefs.getString("incoming_state", "")
        val persistedIncomingCall = callPrefs.getBoolean("call_incoming", false) &&
            (persistedIncomingState == TelephonyManager.EXTRA_STATE_RINGING ||
                persistedIncomingState == TelephonyManager.EXTRA_STATE_OFFHOOK)
        val callLifecycleInProgress = incomingCallLifecycleActive || persistedIncomingCall ||
            callPrefs.getBoolean("overlay_call_lifecycle_active", false)
        if (!OverlayVisibilityPolicy.shouldAllowCommandListener(incomingCallActive, callLifecycleInProgress)) {
            Log.i(TAG, "UNIS/MIC: generic command listener blocked until incoming call lifecycle reaches IDLE")
            return
        }

        if (incomingCallActive && callListenerCircuitOpen) {
            Log.w(TAG, "UNIS/CALL: automatic listener start blocked by open retry circuit")
            return
        }

        if (!sessionActive) {
            activateSession()
        }
        if (!incomingCallActive) {
            showOverlayPanel()
        }

        mainHandler.removeCallbacks(
            closeSessionRunnable
        )

        val currentState =
            AssistantStateManager.getState()
        val expectedMicMode = if (incomingCallActive) {
            MicrophoneManager.MicMode.CALL_LISTENING
        } else {
            MicrophoneManager.MicMode.COMMAND_LISTENING
        }
        val micMode = MicrophoneManager.getMode()
        if (commandListening && micMode != expectedMicMode) {
            Log.w(
                TAG,
                "UNIS/MIC: clearing stale command-listening flag; owner mode=$micMode expected=$expectedMicMode"
            )
            commandListening = false
            commandRecognizerReady = false
            listening = false
            mainHandler.removeCallbacks(commandTimeoutRunnable)
            mainHandler.removeCallbacks(waterDropNoInputRunnable)
        }

        if (!incomingCallActive && currentState in setOf(
                AssistantState.INCOMING_CALL,
                AssistantState.ANNOUNCING_CALLER,
                AssistantState.CALL_LISTENING,
                AssistantState.CALL_PROCESSING,
                AssistantState.CALL_ACTIVE,
                AssistantState.CALL_ENDED
            )) {
            AssistantStateManager.updateState(AssistantState.IDLE)
        }

        if (
            currentState in listOf(
                AssistantState.LISTENING,
                AssistantState.PROCESSING,
                AssistantState.EXECUTING,
                AssistantState.SPEAKING
            )
        ) {
            if (micMode == MicrophoneManager.MicMode.IDLE) {
                Log.w(TAG, "UNIS/STATE: clearing stale $currentState state; microphone owner is idle")
                AssistantStateManager.updateState(AssistantState.IDLE)
            } else if (micMode != MicrophoneManager.MicMode.WAKE_LISTENING) {
                Log.i(TAG, "Already in voice state=$currentState mode=$micMode")
                return
            }
        }

        ensureAudioPermissionThen {

            mainHandler.post {

                if (
                    commandListening ||
                    serviceDestroyed
                ) {
                    return@post
                }

                /*
                 * Make absolutely sure BOTH the OverlayService wake state and
                 * the centralized MicrophoneManager wake session are stopped.
                 * MicrophoneManager.stopListening() is asynchronous, so do not
                 * immediately call startCommandListening(). Give the central
                 * owner one main-loop turn to destroy its recognizer first.
                 */
                stopWakeRecognizer()

                val callSession = incomingCallActive
                val startGeneration = sessionGeneration
                latestCommandPartialText = ""
                latestCommandPartialLanguageTag = null

                mainHandler.post({

                    if (
                        serviceDestroyed ||
                        commandListening ||
                        (callSession != incomingCallActive) ||
                        (callSession && startGeneration != sessionGeneration)
                    ) {
                        Log.i(TAG, "UNIS-CallVoice: delayed listener start cancelled")
                        return@post
                    }

                    if (!ensureOverlayForeground(
                            cameraActive = liveSceneCameraActive,
                            microphoneActive = true
                        )
                    ) {
                        Log.e(TAG, "UNIS/MIC: command listening blocked because microphone foreground service could not start")
                        refreshOverlayWidget("UNIS", "Voice service unavailable", "ERROR")
                        Toast.makeText(
                            this@OverlayService,
                            "UNIS could not start voice assistance. Please try again.",
                            Toast.LENGTH_LONG
                        ).show()
                        return@post
                    }

                    commandListening = true
                    commandRecognizerReady = false
                    listening = true
                    if (powerButtonIntroVisible) startNativeAvatarListeningAnimation()

                    try {
                        params.flags =
                            params.flags and
                                WindowManager.LayoutParams
                                    .FLAG_NOT_FOCUSABLE
                                    .inv()

                        windowManager.updateViewLayout(
                            overlayView,
                            params
                        )
                    } catch (e: Exception) {
                        Log.w(
                            TAG,
                            "Unable to update overlay focus",
                            e
                        )
                    }

                    try {
                        Log.i(
                            TAG,
                            "UNIS-CallVoice: Starting speech recognizer (inCall=$incomingCallActive)"
                        )

                        val generation = if (incomingCallActive) {
                            MicrophoneManager.startCallListening(
                                createCommandRecognitionListener()
                            )
                        } else {
                            MicrophoneManager.startCommandListening(
                                createCommandRecognitionListener(),
                                playReadyTone = false
                            )
                        }

                        if (generation < 0) {
                            Log.w(
                                TAG,
                                "UNIS-CallVoice: MicrophoneManager rejected command listening"
                            )

                            commandListening = false
                            listening = false
                            releaseCommandAudioFocus()

                            val strictLocalSpeech = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                                SpeechRecognizer.isOnDeviceRecognitionAvailable(this@OverlayService)
                            if (strictLocalSpeech) {
                                val message = "On-device speech recognition could not start. Install a supported offline speech service or turn off offline mode."
                                if (incomingCallActive) {
                                    AssistantStateManager.updateState(AssistantState.CALL_LISTENING)
                                    refreshOverlayWidget("UNIS", "On-device speech unavailable", "ERROR")
                                    speakOverlayResponse("Offline call recognition is unavailable. Please answer or reject using the phone screen.")
                                } else {
                                    AssistantStateManager.updateState(AssistantState.OVERLAY_SHOWN)
                                    refreshOverlayWidget("UNIS", "On-device speech unavailable", "ERROR")
                                    speakOverlayResponse(message)
                                }
                                stopMicrophone("strict_on_device_recognition_unavailable")
                                return@post
                            }

                            if (incomingCallActive) {
                                stopListeningFromOverlay()
                                AssistantStateManager.updateState(AssistantState.CALL_LISTENING)
                                refreshOverlayWidget("UNIS", "Listening for answer or reject", "CALL")
                                scheduleIncomingCallListenerRestart("microphone_start_rejected", failedAttempt = true)
                            } else {
                                AssistantStateManager.updateState(AssistantState.OVERLAY_SHOWN)
                                refreshOverlayWidget("UNIS", "Assistant ready", "READY")
                                stopMicrophone("microphone_manager_rejected")
                                scheduleFollowUpOrClose(
                                    if (normalOverlayNoInputPending) {
                                        normalOverlayNoInputStandbyDelayMs
                                    } else {
                                        commandIdleCloseDelayMs
                                    }
                                )
                            }

                            return@post
                        }

                        Log.i(
                            TAG,
                            "UNIS/MIC: ${if (incomingCallActive) "CALL_LISTENING" else "COMMAND_LISTENING"} started (gen=$generation)"
                        )

                        if (incomingCallActive) {
                            commandRetryCount = 0
                            AssistantStateManager.updateState(AssistantState.CALL_LISTENING)
                            refreshOverlayWidget(
                                "UNIS",
                                "Listening for answer or reject",
                                "CALL"
                            )
                            Log.i(
                                TAG,
                                "UNIS-CallVoice: CALL_LISTENING requested; waiting for user voice command"
                            )
                        } else {
                            AssistantStateManager.updateState(AssistantState.LISTENING)
                            Log.i(TAG, "UNIS/MIC: COMMAND_LISTENING_ON (gen=$generation)")
                        }

                    } catch (e: Exception) {
                        PlatformDiagnostics.recordError(
                            "command_listener_start_failed",
                            e,
                            "incomingCall=$incomingCallActive"
                        )

                        Log.w(
                            TAG,
                            "Command recognizer start failed",
                            e
                        )

                        commandListening = false
                        listening = false
                        releaseCommandAudioFocus()

                        if (incomingCallActive) {
                            stopListeningFromOverlay()
                            AssistantStateManager.updateState(AssistantState.CALL_LISTENING)
                            scheduleIncomingCallListenerRestart("listener_start_exception", failedAttempt = true)
                        } else {
                            stopListeningFromOverlay()
                            scheduleFollowUpOrClose()
                        }
                    }

                })
            }
        }
    }

    private fun createCommandRecognitionListener():
        RecognitionListener {

        var detectedRecognitionLanguageTag: String? = null
        val switchPreferences = getSharedPreferences("unis_prefs", Context.MODE_PRIVATE)
        val onDeviceSpeechAvailable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            SpeechRecognizer.isOnDeviceRecognitionAvailable(this)
        val forceOnDeviceForThisAttempt = useOnDeviceForNextRecognition
        useOnDeviceForNextRecognition = false
        val recognitionStartedOnDevice = onDeviceSpeechAvailable &&
            (forceOnDeviceForThisAttempt || !SmartSwitchConnectivity.hasValidatedInternet(this))

        return object : RecognitionListener {

            override fun onReadyForSpeech(
                params: android.os.Bundle
            ) {

                commandRecognizerReady = true
                mainHandler.removeCallbacks(commandTimeoutRunnable)
                mainHandler.postDelayed(commandTimeoutRunnable, 12_000L)
                if (normalOverlayNoInputPending && !incomingCallActive) {
                    mainHandler.removeCallbacks(normalOverlayNoInputRunnable)
                    mainHandler.postDelayed(normalOverlayNoInputRunnable, normalOverlayNoInputStandbyDelayMs)
                }
                if (powerButtonDropMode && powerButtonListeningEnabled && !incomingCallActive) {
                    mainHandler.removeCallbacks(waterDropNoInputRunnable)
                    mainHandler.postDelayed(waterDropNoInputRunnable, waterDropNoInputStandbyDelayMs)
                }

                if (incomingCallActive) {
                    AssistantStateManager.updateState(AssistantState.CALL_LISTENING)
                    Log.i(TAG, "UNIS-CallVoice: SpeechRecognizer ready, CALL_LISTENING active, waiting for user voice command")
                } else {
                    AssistantStateManager.updateState(AssistantState.LISTENING)
                    Log.i(TAG, "UNIS/MIC: READY")
                }
            }

            override fun onBeginningOfSpeech() {

                normalOverlayNoInputPending = false
                if (powerButtonDropMode && powerButtonListeningEnabled) {
                    commandRetryCount = 0
                }
                mainHandler.removeCallbacks(normalOverlayNoInputRunnable)
                mainHandler.removeCallbacks(waterDropNoInputRunnable)
                mainHandler.removeCallbacks(commandTimeoutRunnable)
                mainHandler.postDelayed(commandTimeoutRunnable, 45_000L)

                Log.i(
                    TAG,
                    "UNIS/MIC: SPEECH_BEGIN"
                )
            }

            override fun onRmsChanged(
                rmsdB: Float
            ) {
                publishAudioLevel(rmsdB)
            }

            override fun onBufferReceived(
                buffer: ByteArray
            ) {
            }

            override fun onPartialResults(
                partialResults: android.os.Bundle
            ) {
                val text = partialResults
                    .getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                    .orEmpty()

                if (text.isEmpty()) {
                    return
                }

                latestCommandPartialText = text
                normalOverlayNoInputPending = false
                mainHandler.removeCallbacks(normalOverlayNoInputRunnable)
                mainHandler.removeCallbacks(waterDropNoInputRunnable)

                Log.d(TAG, "UNIS/MIC: partial command received; waiting for final result before dispatch")
            }

            override fun onEvent(
                eventType: Int,
                params: android.os.Bundle
            ) {
            }

            override fun onLanguageDetection(results: android.os.Bundle) {
                if (Build.VERSION.SDK_INT < 34 ||
                    !switchPreferences.getString(
                        RecognitionLanguagePolicy.RECOGNITION_LANGUAGE_PREFERENCE,
                        RecognitionLanguagePolicy.DEFAULT_RECOGNITION_LANGUAGE_TAG
                    ).equals(RecognitionLanguagePolicy.DEFAULT_RECOGNITION_LANGUAGE_TAG, ignoreCase = true)
                ) return
                detectedRecognitionLanguageTag = RecognitionLanguagePolicy.detectedLanguageTag(
                    results.getString(SpeechRecognizer.DETECTED_LANGUAGE),
                    results.getInt(
                        SpeechRecognizer.LANGUAGE_DETECTION_CONFIDENCE_LEVEL,
                        SpeechRecognizer.LANGUAGE_DETECTION_CONFIDENCE_LEVEL_UNKNOWN
                    )
                )
                latestCommandPartialLanguageTag = detectedRecognitionLanguageTag
            }

            override fun onEndOfSpeech() {

                mainHandler.removeCallbacks(commandTimeoutRunnable)
                mainHandler.postDelayed(commandTimeoutRunnable, 4_000L)

                if (incomingCallActive) {
                    AssistantStateManager.updateState(AssistantState.CALL_PROCESSING)
                    Log.i(TAG, "UNIS-CallVoice: Speech ended, processing command")
                } else {
                    AssistantStateManager.updateState(AssistantState.PROCESSING)
                    Log.i(TAG, "UNIS/MIC: SPEECH_END")
                }
            }

            override fun onError(
                error: Int
            ) {

                mainHandler.removeCallbacks(waterDropNoInputRunnable)
                mainHandler.removeCallbacks(commandTimeoutRunnable)
                if (normalOverlayNoInputPending &&
                    (error == SpeechRecognizer.ERROR_NO_MATCH ||
                        error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
                ) {
                    latestCommandPartialText = ""
                    latestCommandPartialLanguageTag = null
                    closeNormalOverlayForNoInput()
                    return
                }

                if (!incomingCallActive &&
                    (error == SpeechRecognizer.ERROR_NO_MATCH ||
                        error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
                ) {
                    val partialCommand = latestCommandPartialText.trim()
                    val partialLanguageTag = latestCommandPartialLanguageTag
                    latestCommandPartialText = ""
                    latestCommandPartialLanguageTag = null
                    if (partialCommand.isNotEmpty()) {
                        Log.w(TAG, "UNIS/MIC: recognition ended without a final result; dispatching captured partial command")
                        AssistantStateManager.updateState(AssistantState.PROCESSING)
                        stopListeningFromOverlay()
                        sendCommandToMainActivity(partialCommand, partialLanguageTag)
                        return
                    }
                }

                if (!recognitionStartedOnDevice && onDeviceSpeechAvailable && (
                        error == SpeechRecognizer.ERROR_NETWORK ||
                            error == SpeechRecognizer.ERROR_SERVER
                    )) {
                    val connectivity = getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
                    val activeNetwork = connectivity?.activeNetwork
                    val capabilities = if (activeNetwork == null) null else connectivity.getNetworkCapabilities(activeNetwork)
                    val signalLost = capabilities == null ||
                        !capabilities.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                    val wasOnline = switchPreferences.getBoolean("smart_switch_online", false)
                    switchPreferences.edit()
                        .putBoolean("smart_switch_online", false)
                        .putString("smart_switch_message", if (signalLost)
                            "Internet signal lost; local features remain active"
                        else "Online speech service unavailable; local features remain active")
                        .apply {
                            if (wasOnline && signalLost) {
                                putLong("smart_switch_last_signal_loss", System.currentTimeMillis())
                            }
                        }
                        .apply()
                    stopListeningFromOverlay()
                    commandRetryCount = 0
                    useOnDeviceForNextRecognition = true
                    if (incomingCallActive) {
                        scheduleIncomingCallListenerRestart("online_recognition_unavailable", failedAttempt = false)
                    } else {
                        mainHandler.postDelayed({
                            if (!serviceDestroyed && sessionActive && !commandListening) {
                                startListeningFromOverlay()
                            }
                        }, 350L)
                    }
                    return
                }

                val strictLocalSpeech = recognitionStartedOnDevice
                if (strictLocalSpeech && (
                        error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ||
                            error == SpeechRecognizer.ERROR_SERVER ||
                            error == SpeechRecognizer.ERROR_NETWORK ||
                            error == SpeechRecognizer.ERROR_CLIENT
                        )
                ) {
                    normalOverlayNoInputPending = false
                    mainHandler.removeCallbacks(normalOverlayNoInputRunnable)
                    stopListeningFromOverlay()
                    commandRetryCount = 0
                    val message = "The on-device speech model is unavailable for this language. Install an offline model or turn off offline mode."
                    if (incomingCallActive) {
                        AssistantStateManager.updateState(AssistantState.CALL_LISTENING)
                        refreshOverlayWidget("UNIS", "Offline speech model unavailable", "ERROR")
                        speakOverlayResponse("Offline call recognition is unavailable. Please answer or reject using the phone screen.")
                    } else {
                        AssistantStateManager.updateState(AssistantState.OVERLAY_SHOWN)
                        refreshOverlayWidget("UNIS", "Offline speech model unavailable", "ERROR")
                        speakOverlayResponse(message)
                    }
                    return
                }

                if (incomingCallActive) {
                    Log.w(TAG, "UNIS-CallVoice: Speech recognizer error=$error during call listening")
                } else {
                    Log.w(TAG, "Command recognizer error=$error")
                }

                if (error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED) {
                    normalOverlayNoInputPending = false
                    mainHandler.removeCallbacks(normalOverlayNoInputRunnable)
                    val selectedLanguage = getSharedPreferences("unis_prefs", Context.MODE_PRIVATE)
                        .getString("language", "auto")
                        .orEmpty()
                    stopListeningFromOverlay()
                    commandRetryCount = 0
                    AssistantStateManager.updateState(AssistantState.ERROR)
                    val message = if (selectedLanguage.equals("auto", ignoreCase = true)) {
                        "Automatic speech recognition is unavailable. Choose a language in Voice Settings or check the installed Android speech services."
                    } else {
                        "Speech recognition could not use $selectedLanguage. Choose Automatic or install that language in Android speech settings."
                    }
                    refreshOverlayWidget("UNIS", "Selected speech language unavailable", "ERROR")
                    speakOverlayResponse(message)
                    Log.w(TAG, "UNIS/MIC: language $selectedLanguage unavailable; refusing silent fallback to device language")
                    return
                }

                if (incomingCallActive) {
                    val expectedSilence = error == SpeechRecognizer.ERROR_NO_MATCH ||
                        error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
                    commandRetryCount = 0
                    if (expectedSilence) {
                        callListenerConsecutiveFailures = 0
                    }
                    stopListeningFromOverlay()
                    scheduleIncomingCallListenerRestart(
                        "recognizer_error_$error",
                        failedAttempt = !expectedSilence
                    )
                    return
                }

                if (powerButtonDropMode && powerButtonListeningEnabled && (
                        error == SpeechRecognizer.ERROR_NO_MATCH ||
                            error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
                    )
                ) {
                    retryWaterDropListeningAfterNoInput("recognizer_silence_$error")
                    return
                }

                if (error == SpeechRecognizer.ERROR_NO_MATCH ||
                    error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT ||
                    error == SpeechRecognizer.ERROR_AUDIO ||
                    error == SpeechRecognizer.ERROR_CLIENT ||
                    error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY
                ) {
                    if (commandRetryCount < 3 && !serviceDestroyed) {
                        commandRetryCount++
                        if (incomingCallActive) {
                            Log.i(TAG, "UNIS-CallVoice: Retrying call listening (attempt $commandRetryCount/3)")
                        }
                        stopListeningFromOverlay()
                        mainHandler.postDelayed({
                            if (!serviceDestroyed && sessionActive && !commandListening) {
                                startListeningFromOverlay()
                            }
                        }, 250L)
                        return
                    }
                }

                AssistantStateManager.updateState(AssistantState.OVERLAY_SHOWN)
                Log.i(TAG, "UNIS/MIC: COMMAND_RETRY_LIMIT_REACHED overlay remains available")
                if (normalOverlayNoInputPending) {
                    closeNormalOverlayForNoInput()
                    return
                }
                stopListeningFromOverlay()
                scheduleFollowUpOrClose()
            }

            override fun onResults(
                results: android.os.Bundle
            ) {

                mainHandler.removeCallbacks(normalOverlayNoInputRunnable)
                mainHandler.removeCallbacks(waterDropNoInputRunnable)
                mainHandler.removeCallbacks(commandTimeoutRunnable)
                var commandDispatched = false

                try {

                    val matches =
                        results.getStringArrayList(
                            SpeechRecognizer.RESULTS_RECOGNITION
                        )

                    val selectedText = OverlayConversationPolicy.selectRecognizedCommand(
                        matches,
                        results.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES),
                        latestCommandPartialText
                    )
                    val text = if (incomingCallActive) {
                        IncomingCallCommandMatcher.firstDecisionCandidate(matches) ?: selectedText
                    } else {
                        selectedText
                    }
                    val detectedLanguageTag = detectedRecognitionLanguageTag
                        ?: latestCommandPartialLanguageTag
                    latestCommandPartialText = ""
                    latestCommandPartialLanguageTag = null

                    if (text.isNotEmpty()) {
                        normalOverlayNoInputPending = false

                        if (incomingCallActive) {
                            callListenerConsecutiveFailures = 0
                            commandRetryCount = 0
                            Log.i(TAG, "UNIS-CallVoice: Recognition result = $text")
                        } else {
                            Log.i(TAG, "UNIS/VOICE: COMMAND=$text")
                        }

                        if (!incomingCallActive &&
                            OverlayConversationPolicy.isAssistantStopCommand(text)
                        ) {
                            commandDispatched = true
                            stopAssistantFromVoiceCommand(text)
                            return
                        }

                        AssistantStateManager
                            .updateState(
                                if (incomingCallActive) AssistantState.CALL_PROCESSING else AssistantState.PROCESSING
                            )

                        commandDispatched = true
                        sendCommandToMainActivity(
                            text,
                            detectedLanguageTag
                        )
                    }

                } catch (e: Exception) {

                    Log.w(
                        TAG,
                        "Command results failed",
                        e
                    )

                } finally {

                    stopListeningFromOverlay()

                    if (!commandDispatched) {
                        if (normalOverlayNoInputPending) {
                            closeNormalOverlayForNoInput()
                        } else if (powerButtonDropMode && powerButtonListeningEnabled && !incomingCallActive) {
                            retryWaterDropListeningAfterNoInput("empty_recognition_result")
                        } else {
                            scheduleFollowUpOrClose()
                        }
                    }
                }
            }
        }
    }

    private fun retryWaterDropListeningAfterNoInput(reason: String) {
        mainHandler.removeCallbacks(waterDropNoInputRunnable)
        if (
            serviceDestroyed ||
            !sessionActive ||
            !powerButtonDropMode ||
            !powerButtonListeningEnabled ||
            !commandListening ||
            incomingCallActive
        ) return

        if (commandRetryCount >= 3) {
            closeWaterDropAfterNoInput()
            return
        }

        commandRetryCount++
        commandListening = false
        commandRecognizerReady = false
        listening = false
        mainHandler.removeCallbacks(commandTimeoutRunnable)
        stopListeningFromOverlay()
        Log.i(
            TAG,
            "UNIS/MIC: no command detected in water-drop mode; keeping overlay visible and retrying ($commandRetryCount/3, reason=$reason)"
        )
        mainHandler.postDelayed({
            if (
                !serviceDestroyed &&
                sessionActive &&
                powerButtonDropMode &&
                powerButtonListeningEnabled &&
                !incomingCallActive &&
                !commandListening
            ) {
                startListeningFromOverlay()
            }
        }, 350L)
    }

    private fun closeWaterDropAfterNoInput() {
        mainHandler.removeCallbacks(waterDropNoInputRunnable)
        if (incomingCallActive || !powerButtonDropMode) return
        powerButtonListeningEnabled = false
        powerButtonPromptMode = true
        pendingCommandAfterIntro = true
        commandRetryCount = 0
        commandListening = false
        commandRecognizerReady = false
        listening = false
        mainHandler.removeCallbacks(commandTimeoutRunnable)
        AssistantStateManager.updateState(AssistantState.OVERLAY_SHOWN)
        stopListeningFromOverlay()
        Log.i(TAG, "UNIS/OVERLAY: no input in water-drop mode; closing the overlay session")
        closeAssistantSession(fromIdleTimeout = true)
    }

    private fun closeNormalOverlayForNoInput() {
        if (!normalOverlayNoInputPending || incomingCallActive || !sessionActive) return
        normalOverlayNoInputPending = false
        mainHandler.removeCallbacks(normalOverlayNoInputRunnable)
        mainHandler.removeCallbacks(commandTimeoutRunnable)
        commandListening = false
        commandRecognizerReady = false
        listening = false
        stopListeningFromOverlay()
        Log.i(TAG, "UNIS/OVERLAY: no speech after returning to normal overlay; closing the idle session")
        closeAssistantSession(fromIdleTimeout = true)
    }

    private fun stopListeningFromOverlay() {

        mainHandler.post {

            /*
             * This is deliberately a HARD microphone release.
             */
            stopMicrophone(
                "command_finished"
            )

            try {

                params.flags =
                    params.flags or
                        WindowManager.LayoutParams
                            .FLAG_NOT_FOCUSABLE

                if (
                    overlayView?.parent != null
                ) {

                    windowManager.updateViewLayout(
                        overlayView,
                        params
                    )
                }

            } catch (e: Exception) {

                Log.w(
                    TAG,
                    "Restore overlay focus failed",
                    e
                )
            }

            val currentState =
                AssistantStateManager.getState()

            if (
                currentState ==
                    AssistantState.LISTENING ||
                currentState ==
                    AssistantState.WAKE_DETECTED
            ) {

                AssistantStateManager.updateState(
                    AssistantState.IDLE
                )
            }
        }
    }

    // ---------------------------------------------------------------------
    // SESSION
    // ---------------------------------------------------------------------

    private fun activateSession() {

        cancelWaterDropTaskCompletionOutro(resetIntroIfIdle = false)
        mainHandler.removeCallbacks(waterDropNoInputRunnable)
        clearTaskCompletionOverlayDismissal()
        sessionActive = true
        explicitOverlayRequestActive = true
        overlayExplicitlyDismissed = false
        persistentOverlayRequested = true
        persistExplicitOverlaySession(true)
        sessionGeneration += 1L

        stopAfterOverlaySpeech = false
        commandRetryCount = 0

        mainHandler.removeCallbacks(
            closeSessionRunnable
        )

        AssistantStateManager.updateState(
            AssistantState.WAKE_DETECTED
        )

        showOverlayPanel()

        Log.i(
            TAG,
            "UNIS/SESSION: ACTIVATED"
        )
    }

    private fun persistExplicitOverlaySession(active: Boolean) {
        if (!active) {
            powerButtonOverlaySessionActive = false
        }
        getSharedPreferences("unis_prefs", Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_EXPLICIT_OVERLAY_SESSION, active)
            .putBoolean(KEY_POWER_BUTTON_OVERLAY_SESSION, powerButtonOverlaySessionActive)
            .apply()
    }

    private fun setPowerButtonOverlaySessionActive(active: Boolean) {
        powerButtonOverlaySessionActive = active
        getSharedPreferences("unis_prefs", Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_POWER_BUTTON_OVERLAY_SESSION, active)
            .apply()
    }

    private fun clearTaskCompletionOverlayDismissal() {
        overlayExplicitlyDismissed = false
        getSharedPreferences("unis_prefs", Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_TASK_COMPLETION_OVERLAY_DISMISSED, false)
            .apply()
    }

    private fun dismissOverlayAfterTaskCompletion() {
        setPowerButtonOverlaySessionActive(false)
        overlayExplicitlyDismissed = true
        getSharedPreferences("unis_prefs", Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_TASK_COMPLETION_OVERLAY_DISMISSED, true)
            .apply()
    }

    private fun showOverlayAndWhenReady(
        session: Long,
        forceOverlayOwner: Boolean = false,
        afterVisible: () -> Unit
    ) {

        if (getSharedPreferences("unis_prefs", Context.MODE_PRIVATE)
                .getBoolean("app_voice_priority", false) && !forceOverlayOwner
        ) {
            // MainActivity owns recognition only when the user explicitly
            // selected app-priority mode. Normal overlay-priority mode must
            // continue through the WebView-ready listening handoff.
            sessionActive = false
            persistExplicitOverlaySession(false)

            return
        }

        pendingUiReadyAction = {

            if (
                !serviceDestroyed &&
                sessionActive &&
                session == sessionGeneration &&
                overlayView?.visibility ==
                    View.VISIBLE
            ) {

                afterVisible()
            }
        }

        showOverlayPanel()

        overlayUiReadyTimeout?.let(mainHandler::removeCallbacks)
        overlayUiReadyTimeout = null

        if (overlayUiReady) {
            mainHandler.post {
                onOverlayUiReady()
            }
        } else {
            val timeout = Runnable {
                if (!serviceDestroyed &&
                    sessionActive &&
                    session == sessionGeneration &&
                    pendingUiReadyAction != null &&
                    !powerButtonIntroVisible &&
                    overlayView?.visibility == View.VISIBLE
                ) {
                    pendingUiReadyAction = null
                    AssistantStateManager.updateState(AssistantState.OVERLAY_SHOWN)
                    refreshOverlayWidget("UNIS", "Assistant view is not ready", "READY")
                    Log.e(TAG, "UNIS/OVERLAY: UI readiness timed out; command microphone was not started")
                }
                overlayUiReadyTimeout = null
            }
            overlayUiReadyTimeout = timeout
            mainHandler.postDelayed(timeout, 10_000L)
        }
    }

    private fun onOverlayUiReady() {

        if (
            overlayView?.parent == null
        ) {
            return
        }

        overlayUiReady = true
        overlayUiReadyTimeout?.let(mainHandler::removeCallbacks)
        overlayUiReadyTimeout = null

        if (overlayView?.visibility == View.VISIBLE) {
            syncOverlayStateToCurrentAssistantState()
        }

        if (
            overlayView?.visibility !=
            View.VISIBLE
        ) {
            return
        }

        if (powerButtonIntroVisible) {
            return
        }

        val action =
            pendingUiReadyAction

        pendingUiReadyAction = null

        action?.invoke()
    }

    private fun beginOverlaySpeechPlayback() {
        overlaySpeechPlaybackActive = true
        mainHandler.removeCallbacks(overlaySpeechCooldownListener)
    }

    private fun finishOverlaySpeechPlayback() {
        overlaySpeechPlaybackActive = false
        overlaySpeechQuietUntilElapsed =
            android.os.SystemClock.elapsedRealtime() + OVERLAY_SPEECH_RECOGNITION_COOLDOWN_MS
        if (overlayListenerStartDeferredForSpeech) {
            mainHandler.removeCallbacks(overlaySpeechCooldownListener)
            mainHandler.postDelayed(
                overlaySpeechCooldownListener,
                OVERLAY_SPEECH_RECOGNITION_COOLDOWN_MS
            )
        }
    }

    private fun scheduleFollowUpOrClose(delayMs: Long = commandIdleCloseDelayMs) {

        mainHandler.removeCallbacks(
            closeSessionRunnable
        )

        if (shouldDeferOverlayCloseForCall()) {
            Log.i(TAG, "UNIS/SESSION: close timer suppressed until incoming-call lifecycle finishes")
            return
        }

        mainHandler.postDelayed(
            closeSessionRunnable,
            delayMs
        )
    }

    private fun shouldDeferOverlayCloseForCall(): Boolean {
        val prefs = getSharedPreferences("unis_prefs", Context.MODE_PRIVATE)
        return OverlayVisibilityPolicy.shouldDeferOverlayCloseForCall(
            incomingCallActive,
            incomingCallLifecycleActive,
            prefs.getBoolean("overlay_call_lifecycle_active", false),
            AssistantStateManager.getState()
        )
    }

    private fun finalizeIncomingCallLifecycle(reason: String) {
        incomingCallLifecycleActive = false
        incomingCallActive = false
        incomingCallCallbackActive = false
        incomingCallOverlayDismissed = false
        cancelIncomingCallListenerRestart()
        callListenerConsecutiveFailures = 0
        callListenerCircuitOpen = false
        useOnDeviceForNextRecognition = false
        callConfirmationActive = false
        callAnnouncementHandoffComplete = true
        pendingCallAnnouncement = null
        pendingUiReadyAction = null
        sessionActive = false
        persistExplicitOverlaySession(false)
        mainHandler.removeCallbacks(commandTimeoutRunnable)
        mainHandler.removeCallbacks(closeSessionRunnable)
        releaseAnnouncementAudioFocus()
        callerAnnouncementLookupFallback?.let(mainHandler::removeCallbacks)
        callerAnnouncementLookupFallback = null
        callerAnnouncementInFlight = false
        try {
            textToSpeech?.stop()
        } catch (e: Exception) {
            Log.w(TAG, "UNIS/CALL: could not stop call announcement while finalizing $reason", e)
        }
        stopMicrophone(reason)
        promptInputFocused = false

        val prefs = getSharedPreferences("unis_prefs", Context.MODE_PRIVATE)
        prefs.edit()
            .putBoolean("call_incoming", false)
            .putBoolean("overlay_call_lifecycle_active", false)
            .putBoolean("overlay_call_callback_active", false)
            .putBoolean(KEY_CALL_OVERLAY_DISMISSED, true)
            .putBoolean(KEY_EXPLICIT_OVERLAY_SESSION, false)
            .remove("general_overlay_before_incoming_call")
            .remove("caller_announcement_session")
            .apply()

        explicitOverlayRequestActive = false
        overlayExplicitlyDismissed = true
        prefs.edit()
            .putBoolean(KEY_TASK_COMPLETION_OVERLAY_DISMISSED, true)
            .apply()
        AssistantStateManager.updateState(AssistantState.IDLE)
        hideOverlayPanel(removeWindow = false, force = true)
        Log.i(TAG, "UNIS/CALL: call ended; keeping overlay hidden")
    }

    private fun dismissIncomingCallCallbackPanel() {
        if (!incomingCallCallbackActive) return
        setPowerButtonOverlaySessionActive(false)
        incomingCallCallbackActive = false
        incomingCallLifecycleActive = false
        incomingCallActive = false
        sessionActive = false
        persistentOverlayRequested = false
        explicitOverlayRequestActive = false
        overlayExplicitlyDismissed = true
        getSharedPreferences("unis_prefs", Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_CALL_OVERLAY_DISMISSED, true)
            .putBoolean("call_incoming", false)
            .putBoolean("overlay_call_lifecycle_active", false)
            .putBoolean("overlay_call_callback_active", false)
            .putBoolean(KEY_EXPLICIT_OVERLAY_SESSION, false)
            .remove("general_overlay_before_incoming_call")
            .remove("caller_announcement_session")
            .apply()
        AssistantStateManager.updateState(AssistantState.IDLE)
        hideOverlayPanel(removeWindow = false)
        Log.i(TAG, "UNIS/CALL: callback panel dismissed without restoring the general overlay")
    }

    private fun callBackIncomingCaller() {
        val prefs = getSharedPreferences("unis_prefs", Context.MODE_PRIVATE)
        val number = prefs.getString("incoming_number", "").orEmpty().trim()
        val callerName = prefs.getString("incoming_caller_name", "").orEmpty().trim()
        val callerLabel = callerName.takeUnless(::isUnknownCallerLabel)
            ?.takeIf(String::isNotBlank)
            ?: number
        if (number.isBlank()) {
            refreshOverlayWidget("CALL BACK", "Caller ID unavailable", "CALLBACK")
            Log.w(TAG, "UNIS/CALL: callback unavailable because caller ID is missing")
            return
        }
        if (placeOverlayCall(number, callerLabel.ifBlank { "caller" }, speakResponse = false)) {
            dismissIncomingCallCallbackPanel()
        } else {
            refreshOverlayWidget("CALL BACK", "Callback unavailable", "CALLBACK")
        }
    }

    private fun hideIncomingCallOverlay() {
        mainHandler.post {
            if (incomingCallCallbackActive) {
                dismissIncomingCallCallbackPanel()
                return@post
            }
            val hadIncomingCallState = incomingCallActive || incomingCallLifecycleActive
            if (!hadIncomingCallState) {
                closeAssistantSession()
                return@post
            }

            Log.i(TAG, "UNIS/CALL: hiding call panel while preserving lifecycle until phone state becomes IDLE")
            incomingCallOverlayDismissed = true
            incomingCallActive = false
            callerAnnouncementInFlight = false
            callerAnnouncementLookupFallback?.let(mainHandler::removeCallbacks)
            callerAnnouncementLookupFallback = null
            cancelIncomingCallListenerRestart()
            sessionActive = false
            callAnnouncementGeneration++
            callAnnouncementWatchdog?.let(mainHandler::removeCallbacks)
            callAnnouncementWatchdog = null
            callAnnouncementHandoffComplete = true
            pendingCallAnnouncement = null
            pendingUiReadyAction = null
            mainHandler.removeCallbacks(commandTimeoutRunnable)
            releaseAnnouncementAudioFocus()
            try {
                textToSpeech?.stop()
            } catch (e: Exception) {
                Log.w(TAG, "UNIS/CALL: could not stop announcement after panel dismissal", e)
            }
            hideOverlayPanel(removeWindow = false)
            Log.i(TAG, "UNIS/CALL: call panel dismissed; general overlay remains blocked until IDLE")
        }
    }

    private fun closeAssistantSession(
        fromIdleTimeout: Boolean = false,
        force: Boolean = false
    ) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post {
                closeAssistantSession(fromIdleTimeout, force)
            }
            return
        }

        if (OverlayVisibilityPolicy.shouldDeferOverlayCloseForActiveSpeech(
                overlayResponseSpeechActive,
                force
            )
        ) {
            overlayCloseDeferredForSpeech = true
            mainHandler.removeCallbacks(closeSessionRunnable)
            mainHandler.postDelayed(closeSessionRunnable, 1_000L)
            Log.i(TAG, "UNIS/SESSION: response close deferred until avatar speech completes")
            return
        }

        overlayCloseDeferredForSpeech = false

        if (OverlayVisibilityPolicy.shouldKeepConversationSessionOpenAfterTaskCompletion(
                liveSceneCameraActive,
                liveSceneCameraStartupPending,
                appLiveConversationModeActive,
                powerButtonDropMode,
                force
            )
        ) {
            mainHandler.removeCallbacks(closeSessionRunnable)
            sessionActive = true
            explicitOverlayRequestActive = true
            overlayExplicitlyDismissed = false
            if (MainActivity.isActiveInForeground()) {
                hideOverlayPanel(removeWindow = false)
                Log.i(TAG, "UNIS/SESSION: keeping Live mode active while overlay stays hidden in MainActivity")
            } else {
                showOverlayPanel()
                Log.i(TAG, "UNIS/SESSION: keeping active Live-mode overlay visible")
            }
            return
        }

        normalOverlayNoInputPending = false
        mainHandler.removeCallbacks(normalOverlayNoInputRunnable)
        mainHandler.removeCallbacks(waterDropNoInputRunnable)

        if (shouldDeferOverlayCloseForCall()) {
            mainHandler.removeCallbacks(closeSessionRunnable)
            Log.i(TAG, "UNIS/CALL: keeping overlay lifecycle under call-state control")
            return
        }

        if (taskCompletionOutroRunning) {
            Log.i(TAG, "UNIS/OVERLAY: ignoring duplicate completion while water-drop outro is running")
            return
        }

        if (fromIdleTimeout && OverlayVisibilityPolicy.shouldDeferIdleSessionClose(
                commandListening,
                AssistantStateManager.getState()
            )
        ) {
            Log.i(TAG, "UNIS/SESSION: idle close deferred while command or speech is active")
            scheduleFollowUpOrClose()
            return
        }

        val pendingImageSearch = overlayImageSearchGeneration
        if (
            !force &&
            !fromIdleTimeout &&
            pendingImageSearch == overlayResponseGeneration &&
            overlayResponseCard?.visibility == View.VISIBLE
        ) {
            closeAfterOverlayImageSearch = true
            overlayImageSearchTimeoutRunnable?.let(mainHandler::removeCallbacks)
            val timeout = Runnable {
                if (overlayImageSearchGeneration == pendingImageSearch && !serviceDestroyed) {
                    Log.w(TAG, "Overlay image search timed out before task completion")
                    overlayImageSearchGeneration = null
                    overlayImageSearchTimeoutRunnable = null
                    closeAfterOverlayImageSearch = false
                    closeAssistantSession()
                }
            }
            overlayImageSearchTimeoutRunnable = timeout
            mainHandler.postDelayed(timeout, OVERLAY_IMAGE_SEARCH_CLOSE_TIMEOUT_MS)
            Log.i(TAG, "UNIS/OVERLAY: waiting for matching images before closing the response window")
            return
        }

        dismissOverlayResponseAfterTaskCompletion()
        promptInputFocused = false

        if (powerButtonDropMode || waterDropCompletionOutroEnabled) {
            mainHandler.removeCallbacks(closeSessionRunnable)
            if (fromIdleTimeout) {
                sessionActive = false
                powerButtonPromptMode = false
                powerButtonListeningEnabled = false
                powerButtonDropMode = false
                powerButtonIntroPending = false
                powerButtonIntroVisible = false
                updatePromptOnlyPresentation()
                dismissOverlayAfterTaskCompletion()
                waterDropCompletionOutroEnabled = false
                pendingCommandAfterIntro = false
                commandListening = false
                listening = false
                explicitOverlayRequestActive = false
                persistExplicitOverlaySession(false)
                stopMicrophone("water_drop_idle_timeout")
                stopNativeAvatarListeningAnimation()
                stopAvatarBlinking()
                AssistantStateManager.updateState(AssistantState.IDLE)
                playWaterDropTaskCompletionOutro()
                Log.i(TAG, "UNIS/OVERLAY: water-drop idle timeout using task-completion outro")
                return
            }
            sessionActive = false
            powerButtonPromptMode = false
            powerButtonListeningEnabled = false
            powerButtonDropMode = false
            powerButtonIntroPending = false
            powerButtonIntroVisible = false
            updatePromptOnlyPresentation()
            pendingCommandAfterIntro = false
            commandListening = false
            listening = false
            explicitOverlayRequestActive = false
            persistExplicitOverlaySession(false)
            dismissOverlayAfterTaskCompletion()
            stopMicrophone("water_drop_task_complete")
            stopNativeAvatarListeningAnimation()
            stopAvatarBlinking()
            AssistantStateManager.updateState(AssistantState.IDLE)
            playWaterDropTaskCompletionOutro()
            return
        }

        if (!fromIdleTimeout) {
            mainHandler.removeCallbacks(closeSessionRunnable)
        }

        if (!sessionActive) {
            if (!incomingCallActive) {
                if (!powerButtonIntroVisible) {
                    val preserveWakeMode =
                        wakeListening && persistentOverlayRequested && wakeEngineEnabled()
                    if (!preserveWakeMode) {
                        stopMicrophone("stale_session_closed")
                    }
                    dismissOverlayAfterTaskCompletion()
                    hideOverlayPanel(
                        removeWindow = false,
                        keepWakeListening = preserveWakeMode
                    )
                }
                AssistantStateManager.updateState(AssistantState.IDLE)
                rearmWakeModeAfterSessionClose()
                Log.i(TAG, "UNIS/SESSION: stale completion reset; wake mode rearmed when enabled")
            }
            return
        }

        if (commandListening) {

            stopMicrophone("command_complete")
        }

        sessionActive = false
        explicitOverlayRequestActive = false
        dismissOverlayAfterTaskCompletion()
        persistExplicitOverlaySession(false)

        sessionGeneration += 1L

        pendingUiReadyAction = null

        /*
         * HARD microphone OFF before hiding overlay.
         */
        stopMicrophone(
            "session_closed"
        )

        hideOverlayPanel(removeWindow = false)
        AssistantStateManager.updateState(
            AssistantState.IDLE
        )
        rearmWakeModeAfterSessionClose()

        Log.i(
            TAG,
            "UNIS/OVERLAY: OVERLAY_CLOSED"
        )

        Log.i(
            TAG,
            "UNIS/MIC: MICROPHONE_RELEASED"
        )

        Log.i(
            TAG,
            "UNIS/SESSION: DORMANT"
        )

        // Keep wake mode ready for a new cycle only when the user left it enabled.
    }

    private fun dismissOverlayResponseAfterTaskCompletion() {
        overlayResponseGeneration++
        overlayResponseHideRunnable?.let(mainHandler::removeCallbacks)
        overlayResponseHideRunnable = null
        stopResponseTextFloatAnimation()
        overlayImageSearchTimeoutRunnable?.let(mainHandler::removeCallbacks)
        overlayImageSearchTimeoutRunnable = null
        overlayImageSearchGeneration = null
        closeAfterOverlayImageSearch = false
        overlayResponseImageQuery = null
        dismissOverlayRelatedImagesWindow()
        overlayImagePreviewDialog?.dismiss()
        overlayImagePreviewDialog = null
        overlayResponseCard?.animate()?.cancel()
        overlayResponseCard?.apply {
            visibility = View.GONE
            alpha = 0f
            scaleX = 1f
            scaleY = 1f
            translationY = 0f
        }
        overlayResponseText?.text = ""
        overlayResponseImages?.removeAllViews()
        overlayResponseImages?.visibility = View.GONE
        overlayResponseImageViewport?.visibility = View.GONE
        updateResponseWindowToggleVisibility(visible = false)
        resizeOverlayForResponseCard(expanded = false)
    }

    private fun playWaterDropTaskCompletionOutro() {
        cancelWaterDropTaskCompletionOutro()
        val intro = overlayIntroView
        val root = overlayView
        val wave = intro?.findViewById<View>(R.id.waterDropWave)
        if (intro == null || root == null || wave == null) {
            powerButtonIntroVisible = false
            waterDropCompletionOutroEnabled = false
            hideOverlayPanel(removeWindow = false)
            rearmWakeModeAfterSessionClose()
            Log.i(TAG, "UNIS/OVERLAY: water-drop overlay hidden after task completion")
            return
        }

        waterDropCompletionOutroEnabled = true
        params.width = dp(180)
        params.height = dp(164)
        params.gravity = Gravity.TOP or Gravity.LEFT
        val positions = waterDropIntroPositions()
        params.x = positions.leftCorner
        params.y = positions.bottomCenterY
        params.flags = params.flags or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        overlayWebView?.visibility = View.GONE
        root.visibility = View.VISIBLE
        intro.visibility = View.VISIBLE
        intro.alpha = 1f
        wave.visibility = if (generalOverlayAvatarStyle == "none") View.GONE else View.VISIBLE
        wave.alpha = 1f

        val animatedAvatar: View? = when (generalOverlayAvatarStyle) {
            "none" -> null
            "character" -> intro.findViewById(R.id.waterDropCharacter)
            else -> generalOverlayAvatarWebView
        }
        val avatarParts = listOfNotNull(animatedAvatar)
        avatarParts.forEach { part ->
            part.visibility = View.VISIBLE
            part.alpha = 1f
            part.translationY = dp(12).toFloat()
            part.scaleX = 1f
            part.scaleY = 1f
        }
        animatedAvatar?.bringToFront()
        try {
            if (root.parent != null) windowManager.updateViewLayout(root, params)
        } catch (e: Exception) {
            Log.w(TAG, "Unable to restore water-drop intro for completion outro", e)
            powerButtonIntroVisible = false
            waterDropCompletionOutroEnabled = false
            hideOverlayPanel(removeWindow = false)
            rearmWakeModeAfterSessionClose()
            return
        }

        taskCompletionOutroRunning = true
        val outroGeneration = taskCompletionOutroGeneration
        val avatarRetractsIntoWave = AnimatorSet().apply {
            playTogether(
                avatarParts.flatMap { part ->
                    listOf<Animator>(
                        ObjectAnimator.ofFloat(part, View.ALPHA, 1f, .82f, 0f),
                        ObjectAnimator.ofFloat(
                            part,
                            View.TRANSLATION_Y,
                            dp(12).toFloat(),
                            dp(54).toFloat()
                        ),
                        ObjectAnimator.ofFloat(part, View.SCALE_X, 1f, .9f, .72f),
                        ObjectAnimator.ofFloat(part, View.SCALE_Y, 1f, .9f, .72f)
                    )
                } + listOf<Animator>(
                    ObjectAnimator.ofFloat(wave, View.SCALE_Y, 1f, .88f, 1.16f, .96f, 1f),
                    ObjectAnimator.ofFloat(wave, View.SCALE_X, 1f, 1.035f, .985f, 1f)
                )
            )
            duration = 420L
            interpolator = android.view.animation.AccelerateDecelerateInterpolator()
        }
        val waveHide = AnimatorSet().apply {
            playTogether(
                ObjectAnimator.ofFloat(wave, View.ALPHA, 1f, 0f),
                ObjectAnimator.ofFloat(wave, View.SCALE_X, 1f, .94f),
                ObjectAnimator.ofFloat(wave, View.SCALE_Y, 1f, .68f)
            )
            duration = 220L
            interpolator = android.view.animation.DecelerateInterpolator()
        }
        Log.i(
            TAG,
            "UNIS/OVERLAY: completion wave path x=${positions.leftCorner} to x=${positions.rightExit}, " +
                "screenWidth=${resources.displayMetrics.widthPixels}, windowWidth=${params.width}"
        )
        params.flags = params.flags or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        try {
            if (root.parent != null) windowManager.updateViewLayout(root, params)
        } catch (e: Exception) {
            Log.w(TAG, "Could not enable automatic water-drop exit", e)
            params.flags = params.flags and WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS.inv()
            powerButtonIntroVisible = false
            waterDropCompletionOutroEnabled = false
            hideOverlayPanel(removeWindow = false)
            rearmWakeModeAfterSessionClose()
            return
        }
        taskCompletionOutroAnimator = AnimatorSet().apply {
            val waveTravelsLeftToRight = waterDropOverlayTravel(
                root,
                positions.leftCorner,
                positions.rightExit,
                760L
            )
            playSequentially(avatarRetractsIntoWave, waveTravelsLeftToRight, waveHide)
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (taskCompletionOutroAnimator !== animation ||
                        taskCompletionOutroGeneration != outroGeneration
                    ) return
                    taskCompletionOutroAnimator = null
                    taskCompletionOutroRunning = false
                    if (sessionActive || incomingCallActive) return
                    avatarParts.forEach { part ->
                        part.visibility = View.INVISIBLE
                        part.alpha = 1f
                        part.translationY = 0f
                        part.pivotX = part.width / 2f
                        part.pivotY = part.height / 2f
                        part.scaleX = 1f
                        part.scaleY = 1f
                    }
                    intro.alpha = 1f
                    powerButtonIntroVisible = false
                    waterDropCompletionOutroEnabled = false
                    wave.visibility = View.GONE
                    wave.alpha = 1f
                    wave.scaleX = 1f
                    wave.scaleY = 1f
                    restoreOverlayWindowBounds(root, "automatic water-drop exit")
                    hideOverlayPanel(removeWindow = false)
                    rearmWakeModeAfterSessionClose()
                    restoreStandbyOverlayAfterTaskCompletion()
                    Log.i(TAG, "UNIS/OVERLAY: completion wave traveled from left to right and faded")
                }
            })
            start()
        }
    }

    private data class WaterDropIntroPositions(
        val leftCorner: Int,
        val rightSide: Int,
        val center: Int,
        val leftExit: Int,
        val rightExit: Int,
        val bottomCenterY: Int
    )

    private fun waterDropIntroPositions(): WaterDropIntroPositions {
        val screenWidth = resources.displayMetrics.widthPixels
        val overlayWidth = params.width.takeIf { it > 0 } ?: dp(180)
        val overlayHeight = params.height.takeIf { it > 0 } ?: dp(164)
        val screenHeight = resources.displayMetrics.heightPixels
        val margin = dp(8)
        val leftCorner = margin
        val rightSide = (screenWidth - overlayWidth - margin).coerceAtLeast(leftCorner)
        val leftExit = -overlayWidth - margin
        val rightExit = screenWidth + margin
        val center = ((screenWidth - overlayWidth) / 2)
            .coerceAtLeast(leftCorner)
        val navigationBarInset = (bottomOffsetPx() - dp(28)).coerceAtLeast(0)
        val bottomCenterY = (
            screenHeight - overlayHeight - navigationBarInset - dp(42)
        ).coerceAtLeast(0)
        return WaterDropIntroPositions(
            leftCorner = leftCorner,
            rightSide = rightSide,
            center = center,
            leftExit = leftExit,
            rightExit = rightExit,
            bottomCenterY = bottomCenterY
        )
    }

    private fun restoreOverlayWindowBounds(
        root: View,
        reason: String,
        restoreScreenLayout: Boolean = true
    ) {
        if (!::params.isInitialized ||
            params.flags and (
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                ) == 0
        ) return
        params.flags = params.flags and WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS.inv()
        if (restoreScreenLayout && !incomingCallActive) {
            params.flags = params.flags and WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN.inv()
        }
        if (!::windowManager.isInitialized) return
        try {
            if (root.parent != null) windowManager.updateViewLayout(root, params)
        } catch (e: Exception) {
            Log.w(TAG, "Could not restore overlay bounds after $reason", e)
        }
    }

    private fun waterDropOverlayTravel(
        root: View,
        fromX: Int,
        toX: Int,
        durationMs: Long
    ): ValueAnimator = ValueAnimator.ofInt(fromX, toX).apply {
        duration = durationMs
        interpolator = android.view.animation.LinearInterpolator()
        addUpdateListener { animator ->
            if (overlayView !== root || root.parent == null) {
                cancel()
                return@addUpdateListener
            }
            params.x = animator.animatedValue as Int
            try {
                windowManager.updateViewLayout(root, params)
                if (animator.animatedFraction == 0f || animator.animatedFraction == 1f) {
                    Log.i(TAG, "UNIS/OVERLAY: water-drop travel x=${params.x}")
                }
            } catch (e: Exception) {
                Log.w(TAG, "Water-drop overlay travel could not update its window position", e)
                cancel()
            }
        }
    }

    private fun cancelWaterDropTaskCompletionOutro(resetIntroIfIdle: Boolean = true) {
        val animator = taskCompletionOutroAnimator
        val outroActive = animator != null || taskCompletionOutroRunning || waterDropCompletionOutroEnabled
        if (!outroActive && !resetIntroIfIdle) return
        taskCompletionOutroAnimator = null
        taskCompletionOutroRunning = false
        taskCompletionOutroGeneration += 1L
        animator?.cancel()
        if (::params.isInitialized) {
            params.flags = params.flags and WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS.inv()
            if (::windowManager.isInitialized) {
                overlayView?.let { root ->
                    try {
                        if (root.parent != null) windowManager.updateViewLayout(root, params)
                    } catch (e: Exception) {
                        Log.w(TAG, "Could not restore overlay bounds after cancelling water-drop exit", e)
                    }
                }
            }
        }
        overlayIntroView?.let {
            it.alpha = 1f
            resetAvatarIntroAnimation(it)
        }
    }

    private fun rearmWakeModeAfterSessionClose() {
        val shouldResumeWake = OverlayVisibilityPolicy.shouldResumeWakeAfterSession(
            wakeEngineEnabled(),
            incomingCallActive,
            incomingCallLifecycleActive
        )
        persistentOverlayRequested = shouldResumeWake
        if (!shouldResumeWake) return

        mainHandler.removeCallbacks(wakeRestartRunnable)
        mainHandler.postDelayed({
            if (!serviceDestroyed &&
                persistentOverlayRequested &&
                wakeEngineEnabled() &&
                !sessionActive &&
                !incomingCallActive &&
                !incomingCallLifecycleActive &&
                !commandListening
            ) {
                startWakeListening()
            }
        }, 350L)
    }

    private fun restoreStandbyOverlayAfterTaskCompletion() {
        mainHandler.postDelayed({
            if (serviceDestroyed ||
                sessionActive ||
                incomingCallActive ||
                incomingCallLifecycleActive ||
                !wakeEngineEnabled()
            ) return@postDelayed

            setPowerButtonOverlaySessionActive(false)
            explicitOverlayRequestActive = false
            overlayExplicitlyDismissed = true
            hideOverlayPanel(removeWindow = false)
            Log.i(TAG, "UNIS/OVERLAY: standby panel kept hidden after task completion")
        }, 300L)
    }

    private fun clearStaleIncomingCallState(reason: String = "stale_incoming_call_reset") {
        val prefs = getSharedPreferences("unis_prefs", Context.MODE_PRIVATE)
        if (incomingCallCallbackActive ||
            prefs.getBoolean("overlay_call_callback_active", false)
        ) {
            Log.i(TAG, "UNIS/CALL: preserving callback panel state during $reason")
            return
        }
        val persistedCallState = prefs.getBoolean("call_incoming", false)
        val persistedCallLifecycleActive = prefs.getBoolean("overlay_call_lifecycle_active", false)
        if (!persistedCallState && !persistedCallLifecycleActive && !incomingCallActive && !incomingCallLifecycleActive) {
            return
        }

        if (!incomingCallActive && !incomingCallLifecycleActive) {
            Log.i(TAG, "UNIS/CALL: clearing persisted stale call state before general overlay: $reason")
        } else {
            Log.i(TAG, "UNIS/CALL: clearing active stale incoming-call state: $reason")
        }

        incomingCallLifecycleActive = false
        incomingCallActive = false
        incomingCallCallbackActive = false
        incomingCallOverlayDismissed = false
        cancelIncomingCallListenerRestart()
        callListenerConsecutiveFailures = 0
        callListenerCircuitOpen = false
        useOnDeviceForNextRecognition = false
        callConfirmationActive = false
        callAnnouncementHandoffComplete = true
        pendingCallAnnouncement = null
        pendingUiReadyAction = null
        sessionActive = false
        mainHandler.removeCallbacks(commandTimeoutRunnable)
        mainHandler.removeCallbacks(closeSessionRunnable)
        releaseAnnouncementAudioFocus()
        try {
            textToSpeech?.stop()
        } catch (e: Exception) {
            Log.w(TAG, "UNIS/CALL: could not stop call announcement during stale reset", e)
        }
        stopMicrophone(reason)
        promptInputFocused = false
        prefs.edit()
            .putBoolean("call_incoming", false)
            .putBoolean("overlay_call_lifecycle_active", false)
            .putBoolean("overlay_call_callback_active", false)
            .remove("general_overlay_before_incoming_call")
            .remove("caller_announcement_session")
            .apply()
    }

    // ---------------------------------------------------------------------
    // SHOW / HIDE OVERLAY
    // ---------------------------------------------------------------------

    private fun showOverlayPanel() {

        mainHandler.post {

            try {

                if (serviceDestroyed) {
                    return@post
                }
                if (!ensureOverlayPermission()) {
                    overlayView?.visibility = View.GONE
                    return@post
                }

                val prefs = getSharedPreferences("unis_prefs", Context.MODE_PRIVATE)
                val persistedIncomingState = prefs.getString("incoming_state", "")
                val persistedIncomingCall = prefs.getBoolean("call_incoming", false) &&
                    (persistedIncomingState == TelephonyManager.EXTRA_STATE_RINGING ||
                        persistedIncomingState == TelephonyManager.EXTRA_STATE_OFFHOOK)

                if (!incomingCallActive && !incomingCallCallbackActive && !persistedIncomingCall) {
                    clearStaleIncomingCallState("before_show_overlay")
                }
                val callLifecycleStillActive = prefs.getBoolean("overlay_call_lifecycle_active", false)
                val callPanelActive = incomingCallActive || incomingCallCallbackActive
                val mainActivityForeground = MainActivity.isActiveInForeground()
                if (!OverlayVisibilityPolicy.shouldShowAssistantOverlayDuringLiveConversation(
                        appLiveConversationModeActive,
                        callPanelActive,
                        mainActivityForeground
                    )
                ) {
                    hideOverlayPanel(force = true)
                    Log.i(TAG, "UNIS/OVERLAY: general assistant overlay suppressed during Live conversation")
                    return@post
                }
                val callLifecycleActive = incomingCallLifecycleActive ||
                    persistedIncomingCall ||
                    callLifecycleStillActive

                // Incoming-call overlays are separate from explicitly activated assistant overlays.
                val explicitSessionOverlay = powerButtonOverlaySessionActive &&
                    !overlayExplicitlyDismissed &&
                    !callPanelActive
                val explicitOverlayRequest = powerButtonOverlaySessionActive &&
                    !overlayExplicitlyDismissed &&
                    !(mainActivityForeground &&
                        appConversationModeActive)
                val overlayEnabled = OverlayVisibilityPolicy.shouldEnableGeneralOverlay(
                    powerButtonOverlaySessionActive && !overlayExplicitlyDismissed,
                    liveConversationSentHome && appLiveConversationModeActive
                )
                val powerButtonActivation = powerButtonIntroPending &&
                    powerButtonOverlaySessionActive &&
                    !overlayExplicitlyDismissed

                val shouldShowOverlay = when {
                    callPanelActive -> OverlayVisibilityPolicy.shouldShowIncomingCallOverlay(
                        prefs.getBoolean("incoming_call_overlay_enabled", false),
                        incomingCallActive
                    )
                    powerButtonActivation -> OverlayVisibilityPolicy.shouldShowPowerButtonOverlay(
                        incomingCallActive,
                        callLifecycleActive,
                        overlayEnabled
                    )
                    else -> OverlayVisibilityPolicy.shouldShowGeneralOverlay(
                        mainActivityForeground,
                        incomingCallActive,
                        callLifecycleActive,
                        overlayEnabled,
                        ensureOverlayPermission()
                    )
                }
                if (!shouldShowOverlay) {
                    if (OverlayVisibilityPolicy.shouldRetryExplicitOverlayAfterForeground(
                            mainActivityForeground,
                            explicitOverlayRequest,
                            callPanelActive,
                            callLifecycleActive
                        )
                    ) {
                        scheduleExplicitOverlayForegroundRetry()
                    }
                    if (callPanelActive) {
                        if (incomingCallCallbackActive) {
                            dismissIncomingCallCallbackPanel()
                        } else {
                            hideOverlayPanel(removeWindow = false)
                        }
                        Log.i(TAG, "UNIS/CALL: call panel hidden because its setting is disabled")
                    } else {
                        hideOverlayPanel(
                            removeWindow = false,
                            preservePowerButtonIntro = powerButtonIntroPending
                        )
                        Log.i(TAG, "UNIS/OVERLAY: overlay hidden by app foreground or disabled state")
                    }
                    return@post
                }

                val generalOverlayAllowed = OverlayVisibilityPolicy.shouldAllowGeneralOverlay(
                    callPanelActive,
                    incomingCallLifecycleActive || persistedIncomingCall || callLifecycleStillActive
                )

                if (!callPanelActive && !generalOverlayAllowed) {
                    Log.i(TAG, "UNIS/OVERLAY: general overlay suppressed while incoming-call lifecycle is active")
                    return@post
                }

                if (callPanelActive) {
                    Log.i(TAG, "UNIS/CALL: showing incoming-call or callback panel")
                }

                if (!incomingCallActive && OverlayVisibilityPolicy.shouldSuppressForAppVoicePriority(
                        prefs.getBoolean("app_voice_priority", false),
                        explicitSessionOverlay,
                        explicitOverlayRequest
                    )
                ) {
                    Log.i(TAG, "UNIS/OVERLAY: idle overlay suppressed by app voice priority")
                    return@post
                }

                if (overlayView == null || overlayView?.parent == null) {
                    createOverlay()
                }

                if (
                    overlayView == null ||
                    overlayView?.parent == null
                ) {
                    Log.w(TAG, "UNIS/CALL: overlay still unavailable after recreate; incoming-call overlay not shown")
                    return@post
                }

                val powerButtonEntranceInProgress = powerButtonIntroVisible ||
                    avatarIntroAnimator?.isRunning == true ||
                    powerButtonTransitionAnimator?.isRunning == true
                val showPowerButtonIntro = (
                    powerButtonIntroPending || powerButtonEntranceInProgress
                    ) && !callPanelActive
                val startPowerButtonIntro = showPowerButtonIntro && !powerButtonIntroVisible
                if (callPanelActive) cancelPowerButtonIntro(preservePending = true)
                if (startPowerButtonIntro) powerButtonGatewayReady = false
                val wasVisible = overlayView?.visibility == View.VISIBLE

                if (startPowerButtonIntro) {
                    overlayIntroView?.findViewById<View>(R.id.avatarMouth)?.visibility =
                        View.INVISIBLE
                }

                /*
                 * SHOW OVERLAY
                 */
                overlayView?.visibility =
                    View.VISIBLE

                overlayWebView?.visibility = if (showPowerButtonIntro) View.GONE else View.VISIBLE
                overlayIntroView?.visibility = if (showPowerButtonIntro) View.VISIBLE else View.GONE
                updateResponseWindowToggleVisibility(
                    visible = !callPanelActive && !showPowerButtonIntro
                )
                positionOverlayForCurrentMode()

                params.flags =
                    params.flags and
                        WindowManager.LayoutParams
                            .FLAG_NOT_FOCUSABLE
                            .inv()

                if (incomingCallActive) {
                    // Keep call controls visible over the lock screen while CALL mode replaces general overlay content.
                    params.flags = params.flags or
                        WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                        WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                        WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
                        WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                    Log.i(TAG, "UNIS/CALL: exclusive call overlay shown over lock screen")
                }
                if (powerButtonActivation && powerButtonOverlayFromKeyguard) {
                    params.flags = params.flags or
                        WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                        WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                    powerButtonOverlayFromKeyguard = true
                    Log.i(TAG, "UNIS/OVERLAY: power-button overlay enabled over keyguard")
                }

                windowManager.updateViewLayout(
                    overlayView,
                    params
                )
                if (OverlayVisibilityPolicy.shouldCompleteExplicitOverlayRequest(
                        mainActivityForeground,
                        explicitOverlayRequest
                    )
                ) {
                    explicitOverlayRequestActive = false
                    explicitOverlayForegroundRetryAttempts = 0
                    mainHandler.removeCallbacks(explicitOverlayForegroundRetry)
                    explicitOverlayForegroundRetryScheduled = false
                } else if (explicitOverlayRequest) {
                    Log.i(TAG, "UNIS/OVERLAY: keeping explicit activation pending until MainActivity leaves foreground")
                }
                if (incomingCallActive) {
                    overlayView?.bringToFront()
                }

                if (AssistantStateManager.getState() == AssistantState.WAKE_DETECTED) {
                    AssistantStateManager.updateState(AssistantState.OVERLAY_SHOWN)
                }

                val currentState = AssistantStateManager.getState()
                val (subtitleForState, stateForUi) = assistantStateDisplay(currentState)
                refreshOverlayWidget(navTitle, subtitleForState, stateForUi)
                if (showPowerButtonIntro) {
                    if (startPowerButtonIntro) startPowerButtonIntro()
                } else if (!wasVisible) {
                    animateOverlayEntrance()
                }

                /*
                 * IMPORTANT:
                 *
                 * Showing overlay automatically enables
                 * microphone command mode ONLY if a session
                 * requires listening.
                 *
                 * If it was previously in wake mode,
                 * wake mode is stopped here.
                 */
                // The always-on idle panel is only a visual standby surface. Keep
                // wake listening alive until an explicit session or call takes
                // ownership of the microphone.
                val requiresCommandMicrophone =
                    sessionActive ||
                        incomingCallActive ||
                        AssistantStateManager.getState() != AssistantState.IDLE
                if (wakeListening && requiresCommandMicrophone) {
                    stopWakeRecognizer()
                }

                Log.i(
                    TAG,
                    "UNIS/OVERLAY: SHOWN"
                )
                scheduleIdleOverlayAutoHideIfNeeded()

            } catch (e: Exception) {

                Log.w(
                    TAG,
                    "showOverlayPanel failed",
                    e
                )
            }
        }
    }

    private fun showIdleOverlayPanel() {
        mainHandler.post {
            try {
                if (serviceDestroyed) return@post
                if (!incomingCallActive) {
                    Log.i(TAG, "UNIS/CALL: idle overlay suppressed outside incoming-call mode")
                    overlayView?.visibility = View.GONE
                    overlayWebView?.visibility = View.GONE
                    return@post
                }
                if (overlayView == null || overlayView?.parent == null) {
                    createOverlay()
                }
                if (overlayView == null || overlayView?.parent == null) {
                    Log.w(TAG, "UNIS/OVERLAY: overlay unavailable after recreate; idle overlay not shown")
                    return@post
                }
                val wasVisible = overlayView?.visibility == View.VISIBLE
                overlayView?.visibility = View.VISIBLE
                overlayWebView?.visibility = View.VISIBLE
                updateResponseWindowToggleVisibility(visible = false)
                params.flags = params.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                windowManager.updateViewLayout(overlayView, params)
                if (!wasVisible) animateOverlayEntrance()
            } catch (e: Exception) {
                Log.w(TAG, "showIdleOverlayPanel failed", e)
            }
        }
    }

    private fun startPowerButtonIntro() {
        val intro = overlayIntroView
        val root = overlayView
        if (intro == null) {
            powerButtonIntroVisible = false
            overlayWebView?.visibility = View.GONE
            root?.visibility = View.GONE
            Log.w(TAG, "UNIS/OVERLAY: animated water-drop intro unavailable; keeping general overlay gated")
            return
        }
        if (root == null) return
        if (powerButtonIntroVisible && powerButtonGatewayReady) {
            root.visibility = View.VISIBLE
            intro.visibility = View.VISIBLE
            showGeneralOverlayAvatar(intro)
            return
        }
        if (powerButtonIntroVisible && avatarIntroAnimator?.isRunning == true) {
            root.visibility = View.VISIBLE
            return
        }

        powerButtonIntroVisible = true
        updatePromptOnlyPresentation()
        powerButtonGatewayReady = false
        responseWindowPendingUntilAvatarReady = false
        overlayResponseHideRunnable?.let(mainHandler::removeCallbacks)
        overlayResponseHideRunnable = null
        stopResponseTextFloatAnimation()
        overlayResponseGeneration++
        overlayResponseCard?.animate()?.cancel()
        overlayResponseCard?.apply {
            visibility = View.GONE
            alpha = 0f
        }
        updateResponseWindowToggleVisibility(visible = false)
        waterDropCompletionOutroEnabled = false
        nativeAvatarExpression = ""
        root.animate().cancel()
        root.alpha = 1f
        root.scaleX = 1f
        root.scaleY = 1f
        root.rotationX = 0f
        root.translationY = 0f
        intro.animate().cancel()
        overlayWebView?.visibility = View.GONE
        params.width = dp(180)
        params.height = dp(164)
        val positions = waterDropIntroPositions()
        params.gravity = Gravity.TOP or Gravity.LEFT
        params.x = positions.leftCorner
        params.y = positions.bottomCenterY
        intro.visibility = View.GONE
        root.visibility = View.VISIBLE
        params.flags = params.flags or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        try {
            windowManager.updateViewLayout(root, params)
        } catch (e: Exception) {
            Log.w(TAG, "Could not place water-drop wave at the left corner", e)
            restoreOverlayWindowBounds(root, "failed water-drop entrance")
            root.visibility = View.GONE
            powerButtonIntroVisible = false
            waterDropCompletionOutroEnabled = false
            return
        }
        avatarIntroAnimator?.cancel()
        resetAvatarIntroAnimation(intro)
        intro.alpha = 1f
        intro.scaleX = 1f
        intro.scaleY = 1f
        intro.translationY = 0f
        val character = intro.findViewById<View>(R.id.waterDropCharacter)
        val wave = intro.findViewById<View>(R.id.waterDropWave)
        val mouth = intro.findViewById<View>(R.id.avatarMouth)
        val animatedAvatar: View? = when (generalOverlayAvatarStyle) {
            "none" -> null
            "character" -> character
            else -> generalOverlayAvatarWebView
        }
        animatedAvatar?.bringToFront()
        val avatarParts = listOfNotNull(animatedAvatar)
        avatarParts.forEach { part ->
            part.visibility = View.INVISIBLE
            part.alpha = 0f
            part.translationY = dp(54).toFloat()
            part.scaleX = .72f
            part.scaleY = .5f
        }
        mouth?.visibility = View.VISIBLE
        wave?.apply {
            visibility = if (generalOverlayAvatarStyle == "none") View.GONE else View.VISIBLE
            alpha = 1f
            scaleX = .82f
            scaleY = .42f
        }
        intro.visibility = View.VISIBLE
        val waveOpening = mutableListOf<Animator>()
        wave?.let {
            waveOpening += ObjectAnimator.ofFloat(it, View.ALPHA, .55f, 1f).apply {
                duration = 460L
                interpolator = android.view.animation.DecelerateInterpolator()
            }
            waveOpening += ObjectAnimator.ofFloat(it, View.SCALE_X, .82f, 1.04f, 1f).apply {
                duration = 620L
                interpolator = android.view.animation.DecelerateInterpolator(1.2f)
            }
            waveOpening += ObjectAnimator.ofFloat(it, View.SCALE_Y, .42f, 1.08f, 1f).apply {
                duration = 620L
                interpolator = android.view.animation.DecelerateInterpolator(1.2f)
            }
        }
        val waveEntrance = AnimatorSet().apply {
            playTogether(waveOpening)
        }
        val waveTravelsToCenter = waterDropOverlayTravel(
            root,
            positions.leftCorner,
            positions.center,
            760L
        )
        val waveEntersAtCenter = AnimatorSet().apply {
            playTogether(waveEntrance, waveTravelsToCenter)
        }
        val avatarEmergenceAnimations = avatarParts.flatMap { part ->
            listOf<Animator>(
                ObjectAnimator.ofFloat(part, View.ALPHA, 0f, .82f, 1f),
                ObjectAnimator.ofFloat(
                    part,
                    View.TRANSLATION_Y,
                    dp(54).toFloat(),
                    dp(22).toFloat(),
                    dp(4).toFloat(),
                    0f
                ),
                ObjectAnimator.ofFloat(part, View.SCALE_X, .72f, .94f, 1.02f, 1f),
                ObjectAnimator.ofFloat(part, View.SCALE_Y, .72f, .94f, 1.02f, 1f)
            )
        }.toMutableList()
        wave?.let {
            avatarEmergenceAnimations += ObjectAnimator.ofFloat(
                it,
                View.SCALE_Y,
                1f,
                1.12f,
                .96f,
                1f
            )
        }
        val avatarAppearsInsideWave = AnimatorSet().apply {
            playTogether(avatarEmergenceAnimations)
            duration = 640L
            interpolator = android.view.animation.AccelerateDecelerateInterpolator()
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationStart(animation: Animator) {
                    if (powerButtonIntroVisible) {
                        avatarParts.forEach { part ->
                            part.visibility = View.VISIBLE
                            part.alpha = 0f
                            part.elevation = dp(4).toFloat()
                            part.bringToFront()
                        }
                    }
                }
            })
        }
        val avatarRevealDelay = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1350L
        }
        avatarIntroAnimator = AnimatorSet().apply {
            playSequentially(
                waveEntersAtCenter,
                avatarRevealDelay,
                avatarAppearsInsideWave
            )
            var cancelled = false
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationCancel(animation: Animator) {
                    cancelled = true
                    if (avatarIntroAnimator === animation) {
                        restoreOverlayWindowBounds(root, "cancelled water-drop entrance")
                    }
                }

                override fun onAnimationEnd(animation: Animator) {
                    if (cancelled || avatarIntroAnimator !== animation) return
                    avatarIntroAnimator = null
                    restoreOverlayWindowBounds(
                        root,
                        "water-drop entrance",
                        restoreScreenLayout = false
                    )
                    expandPowerButtonGatewayWindow(root)
                    if (responseWindowPendingUntilAvatarReady && powerButtonGatewayReady) {
                        responseWindowPendingUntilAvatarReady = false
                        lastOverlayResponseText?.takeIf { it.isNotBlank() }?.let { response ->
                            showOverlayConversationCard(response, lastOverlayResponseQuery)
                        }
                    }
                    if (responseWindowEnabled && overlayResponseCard?.visibility == View.VISIBLE) {
                        resizeOverlayForResponseCard(expanded = true)
                    }
                    mouth?.apply {
                        translationY = 0f
                        alpha = 1f
                        scaleX = 1f
                        scaleY = 1f
                        visibility = View.VISIBLE
                    }
                    startAvatarBlinking()
                    if (powerButtonDropMode &&
                        powerButtonListeningEnabled &&
                        pendingCommandAfterIntro
                    ) {
                        pendingCommandAfterIntro = false
                        AssistantStateManager.updateState(AssistantState.SPEAKING)
                        speakOverlayResponse(
                            wakeGreetingResponse(),
                            closeSessionAfterSpeech = false,
                            afterSpeech = {
                                if (!serviceDestroyed &&
                                    powerButtonIntroVisible &&
                                    powerButtonDropMode &&
                                    powerButtonListeningEnabled
                                ) {
                                    AssistantStateManager.updateState(AssistantState.LISTENING)
                                    startListeningFromOverlay()
                                }
                            }
                        )
                        return
                    }
                    if (powerButtonIntroVisible && (commandListening || listening)) {
                        mainHandler.post {
                            if (avatarIntroAnimator === animation &&
                                powerButtonIntroVisible &&
                                (commandListening || listening)
                            ) {
                                startNativeAvatarListeningAnimation()
                            }
                        }
                    }
                }
            })
            start()
        }
        Log.i(TAG, "UNIS/OVERLAY: native XML water-drop gateway intro shown without replaying an active entrance")
        if (powerButtonDropMode && powerButtonListeningEnabled) {
            Log.i(TAG, "UNIS/OVERLAY: showing water-drop avatar inside wave during the entrance")
        }
    }

    private fun startNativeAvatarListeningAnimation() {
        if (!powerButtonIntroVisible) return
        if (avatarIntroAnimator?.isRunning == true) return
        val intro = overlayIntroView ?: return
        val avatar = intro.findViewById<ImageView>(R.id.waterDropAvatar) ?: return
        avatarPulseAnimator?.cancel()
        val pulseX = ObjectAnimator.ofFloat(avatar, View.SCALE_X, 1f, 1.035f).apply {
            duration = 1900L
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
        }
        val pulseY = ObjectAnimator.ofFloat(avatar, View.SCALE_Y, 1f, 1.035f).apply {
            duration = 1900L
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
        }
        avatarPulseAnimator = AnimatorSet().apply {
            playTogether(pulseX, pulseY)
            start()
        }

        val leftEye = intro.findViewById<View>(R.id.avatarEyeLeft)
        val rightEye = intro.findViewById<View>(R.id.avatarEyeRight)
        avatarGazeAnimator?.cancel()
        if (leftEye != null && rightEye != null) {
            val leftGaze = ObjectAnimator.ofFloat(leftEye, View.TRANSLATION_X, 0f, 1f, 0f, -1f, 0f).apply {
                duration = 5200L
                repeatCount = ValueAnimator.INFINITE
            }
            val rightGaze = ObjectAnimator.ofFloat(rightEye, View.TRANSLATION_X, 0f, 1f, 0f, -1f, 0f).apply {
                duration = 5200L
                repeatCount = ValueAnimator.INFINITE
            }
            avatarGazeAnimator = AnimatorSet().apply {
                playTogether(leftGaze, rightGaze)
                start()
            }
        }
    }

    private fun startAvatarBlinking() {
        stopAvatarBlinking()
        val blink = object : Runnable {
            override fun run() {
                if (serviceDestroyed || !powerButtonIntroVisible) return
                listOf(R.id.avatarEyeLeft, R.id.avatarEyeRight).forEach { id ->
                    overlayIntroView?.findViewById<View>(id)?.let { eye ->
                        eye.animate().cancel()
                        eye.scaleY = 1f
                        eye.animate()
                            .scaleY(.08f)
                            .setDuration(85L)
                            .withEndAction {
                                eye.animate().scaleY(1f).setDuration(125L).start()
                            }
                            .start()
                    }
                }
                mainHandler.postDelayed(this, 3000L + (android.os.SystemClock.uptimeMillis() % 1500L))
            }
        }
        avatarBlinkRunnable = blink
        mainHandler.postDelayed(blink, 2400L)
    }

    private fun stopAvatarBlinking() {
        avatarBlinkRunnable?.let(mainHandler::removeCallbacks)
        avatarBlinkRunnable = null
        listOf(R.id.avatarEyeLeft, R.id.avatarEyeRight).forEach { id ->
            overlayIntroView?.findViewById<View>(id)?.apply {
                animate().cancel()
                scaleY = 1f
            }
        }
    }

    private fun expandPowerButtonGatewayWindow(root: View) {
        if (!powerButtonIntroVisible || serviceDestroyed || incomingCallActive) return
        powerButtonGatewayReady = true
        params.width = normalOverlayWidth
        params.height = dp(164)
        params.gravity = Gravity.TOP or Gravity.LEFT
        params.x = ((resources.displayMetrics.widthPixels - normalOverlayWidth) / 2).coerceAtLeast(0)
        val positions = waterDropIntroPositions()
        params.y = positions.bottomCenterY
        overlayIntroView?.layoutParams = FrameLayout.LayoutParams(
            dp(180),
            dp(164),
            Gravity.CENTER
        )
        try {
            if (root.parent != null) windowManager.updateViewLayout(root, params)
        } catch (error: RuntimeException) {
            powerButtonGatewayReady = false
            Log.w(TAG, "Could not expand the water-drop assistant window", error)
            return
        }
        overlayIntroView?.let(::showGeneralOverlayAvatar)
        updateResponseWindowToggleVisibility(visible = false)
        positionOverlayActionButtons()
        Log.i(TAG, "UNIS/OVERLAY: water-drop intro ready; prompt controls remain hidden")
    }

    private fun stopNativeAvatarListeningAnimation() {
        avatarIntroAnimator?.cancel()
        avatarIntroAnimator = null
        avatarPulseAnimator?.cancel()
        avatarPulseAnimator = null
        avatarGazeAnimator?.cancel()
        avatarGazeAnimator = null
        avatarMouthAnimator?.cancel()
        avatarMouthAnimator = null
        nativeAvatarExpression = ""
        overlayIntroView?.findViewById<ImageView>(R.id.waterDropAvatar)?.apply {
            scaleX = 1f
            scaleY = 1f
        }
        listOf(R.id.avatarEyeLeft, R.id.avatarEyeRight).forEach { id ->
            overlayIntroView?.findViewById<View>(id)?.apply {
                translationX = 0f
            }
        }
        overlayIntroView?.findViewById<ImageView>(R.id.avatarMouth)?.apply {
            animate().cancel()
            visibility = View.VISIBLE
            scaleX = 1f
            scaleY = 1f
            alpha = 1f
            setImageResource(R.drawable.water_drop_mouth)
        }
        overlayIntroView?.let(::resetAvatarIntroAnimation)
    }

    private fun resetAvatarIntroAnimation(intro: View) {
        intro.findViewById<View>(R.id.waterDropCharacter)?.apply {
            visibility = View.VISIBLE
            alpha = 1f
            scaleX = 1f
            scaleY = 1f
            translationY = 0f
            pivotX = width / 2f
            pivotY = height / 2f
        }
        intro.findViewById<View>(R.id.waterDropAvatar)?.apply {
            visibility = View.VISIBLE
            rotation = 0f
            scaleX = 1f
            scaleY = 1f
            alpha = 1f
            translationY = 0f
        }
        intro.findViewById<View>(R.id.waterDropAura)?.apply {
            visibility = View.VISIBLE
            alpha = 1f
            scaleX = 1f
            scaleY = 1f
            translationY = 0f
        }
        intro.findViewById<View>(R.id.waterDropWave)?.apply {
            alpha = 1f
            scaleX = 1f
            scaleY = 1f
        }
        listOf(
            R.id.avatarBrowLeft,
            R.id.avatarBrowRight,
            R.id.avatarEyeLeft,
            R.id.avatarEyeRight
        ).forEach { id ->
            intro.findViewById<View>(id)?.apply {
                visibility = View.VISIBLE
                alpha = 1f
                scaleX = 1f
                scaleY = 1f
                translationY = 0f
            }
        }
        intro.findViewById<ImageView>(R.id.avatarMouth)?.apply {
            visibility = View.VISIBLE
            alpha = 1f
            scaleX = 1f
            scaleY = 1f
            translationY = 0f
            setImageResource(R.drawable.water_drop_mouth)
        }
        applyGeneralOverlayAvatarStyle(generalOverlayAvatarStyle)
    }

    private fun returnToPowerButtonIntro() {
        if (serviceDestroyed || incomingCallActive || powerButtonIntroVisible) return
        val root = overlayView ?: return
        val intro = overlayIntroView ?: return

        powerButtonTransitionAnimator?.cancel()
        powerButtonTransitionAnimator = null
        normalOverlayNoInputPending = false
        mainHandler.removeCallbacks(normalOverlayNoInputRunnable)
        mainHandler.removeCallbacks(waterDropNoInputRunnable)
        stopMicrophone("prompt_avatar_return_to_intro")
        commandListening = false
        listening = false
        pendingCommandAfterIntro = true
        powerButtonDropMode = false
        powerButtonListeningEnabled = false
        powerButtonPromptMode = true
        powerButtonIntroPending = true
        powerButtonIntroVisible = false
        waterDropCompletionOutroEnabled = false

        if (!responseWindowEnabled && overlayResponseCard?.visibility == View.VISIBLE) {
            overlayResponseGeneration++
            overlayResponseHideRunnable?.let(mainHandler::removeCallbacks)
            overlayResponseHideRunnable = null
            stopResponseTextFloatAnimation()
            overlayResponseCard?.animate()?.cancel()
            overlayResponseCard?.visibility = View.GONE
            overlayResponseCard?.alpha = 0f
            resizeOverlayForResponseCard(false)
        }

        if (liveSceneCameraActive || liveSceneCameraStartupPending) {
            liveSceneCameraStartupPending = false
            stopLiveSceneCamera()
        }

        root.visibility = View.VISIBLE
        overlayWebView?.visibility = View.GONE
        intro.visibility = View.VISIBLE
        updateResponseWindowToggleVisibility(visible = false)
        positionOverlayActionButtons()
        startPowerButtonIntro()
        Log.i(TAG, "UNIS/OVERLAY: prompt avatar tapped; returning to animated water-drop overlay")
    }

    private fun togglePowerButtonPresentation(): Boolean {
        if (
            serviceDestroyed ||
            incomingCallActive ||
            !(powerButtonPromptMode || powerButtonDropMode || powerButtonIntroPending)
        ) {
            return false
        }
        if (powerButtonIntroVisible) {
            revealPowerButtonOverlay()
        } else {
            returnToPowerButtonIntro()
        }
        return true
    }

    private fun revealPowerButtonOverlay() {
        if (serviceDestroyed || incomingCallActive || !powerButtonIntroVisible) return
        if (powerButtonTransitionAnimator?.isRunning == true) return
        if (!powerButtonGatewayReady || avatarIntroAnimator?.isRunning == true) {
            Log.i(TAG, "UNIS/OVERLAY: keeping prompt hidden until the water-drop entrance completes")
            return
        }
        val root = overlayView ?: return
        val intro = overlayIntroView ?: return
        val web = overlayWebView ?: return
        cancelWaterDropTaskCompletionOutro(resetIntroIfIdle = false)
        stopNativeAvatarListeningAnimation()
        powerButtonDropMode = false
        powerButtonListeningEnabled = false
        waterDropCompletionOutroEnabled = false

        val wave = intro.findViewById<View>(R.id.waterDropWave)
        if (wave == null) {
            Log.w(TAG, "UNIS/OVERLAY: water-drop wave unavailable; cannot animate to the standby prompt")
            return
        }
        params.width = dp(180)
        params.height = dp(164)
        params.gravity = Gravity.TOP or Gravity.LEFT
        val positions = waterDropIntroPositions()
        params.x = positions.center
        params.y = positions.bottomCenterY
        params.flags = params.flags or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        intro.layoutParams = FrameLayout.LayoutParams(dp(180), dp(164), Gravity.CENTER)
        root.visibility = View.VISIBLE
        intro.visibility = View.VISIBLE
        web.visibility = View.GONE
        wave.visibility = if (generalOverlayAvatarStyle == "none") View.GONE else View.VISIBLE
        wave.alpha = 1f
        wave.scaleX = 1f
        wave.scaleY = 1f
        val animatedAvatar: View? = when (generalOverlayAvatarStyle) {
            "none" -> null
            "character" -> intro.findViewById(R.id.waterDropCharacter)
            else -> generalOverlayAvatarWebView
        }
        animatedAvatar?.apply {
            visibility = View.VISIBLE
            alpha = 1f
            translationY = dp(12).toFloat()
            scaleX = 1f
            scaleY = 1f
            bringToFront()
        }
        try {
            windowManager.updateViewLayout(root, params)
        } catch (e: Exception) {
            Log.w(TAG, "Could not prepare the water-drop prompt transition", e)
            params.flags = params.flags and (
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                ).inv()
            params.width = normalOverlayWidth
            params.height = normalOverlayHeight
            positionOverlayAtBottom()
            try {
                if (root.parent != null) windowManager.updateViewLayout(root, params)
            } catch (restoreError: Exception) {
                Log.w(TAG, "Could not restore overlay bounds after prompt transition setup failed", restoreError)
            }
            return
        }

        val avatarRetractsIntoWave = AnimatorSet().apply {
            playTogether(
                listOfNotNull(animatedAvatar).flatMap { part ->
                    listOf<Animator>(
                        ObjectAnimator.ofFloat(part, View.ALPHA, 1f, .82f, 0f),
                        ObjectAnimator.ofFloat(part, View.TRANSLATION_Y, dp(12).toFloat(), dp(54).toFloat()),
                        ObjectAnimator.ofFloat(part, View.SCALE_X, 1f, .9f, .72f),
                        ObjectAnimator.ofFloat(part, View.SCALE_Y, 1f, .9f, .72f)
                    )
                } + listOf<Animator>(
                    ObjectAnimator.ofFloat(wave, View.SCALE_Y, 1f, .88f, 1.16f, .96f, 1f),
                    ObjectAnimator.ofFloat(wave, View.SCALE_X, 1f, 1.035f, .985f, 1f)
                )
            )
            duration = 420L
            interpolator = android.view.animation.AccelerateDecelerateInterpolator()
        }
        val waveLeavesScreen = AnimatorSet().apply {
            playTogether(
                ObjectAnimator.ofFloat(wave, View.ALPHA, 1f, 0f),
                ObjectAnimator.ofFloat(wave, View.SCALE_X, 1f, .94f),
                ObjectAnimator.ofFloat(wave, View.SCALE_Y, 1f, .68f)
            )
            duration = 220L
            interpolator = android.view.animation.DecelerateInterpolator()
        }
        powerButtonTransitionAnimator = AnimatorSet().apply {
            playSequentially(
                avatarRetractsIntoWave,
                waterDropOverlayTravel(root, positions.center, positions.leftExit, 760L),
                waveLeavesScreen
            )
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (powerButtonTransitionAnimator !== animation) return
                    powerButtonTransitionAnimator = null
                    finishPowerButtonOverlayReveal(root, intro, web)
                }
            })
            start()
        }
        Log.i(TAG, "UNIS/OVERLAY: water-drop avatar tapped; wave is animating to the standby prompt")
    }

    private fun finishPowerButtonOverlayReveal(root: View, intro: View, web: WebView) {
        if (serviceDestroyed || incomingCallActive) return
        params.flags = params.flags and (
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
            ).inv()
        params.width = normalOverlayWidth
        params.height = normalOverlayHeight
        positionOverlayAtBottom()
        web.alpha = 0f
        web.translationY = dp(12).toFloat()
        web.visibility = View.VISIBLE
        intro.visibility = View.GONE
        intro.alpha = 1f
        intro.scaleX = 1f
        intro.scaleY = 1f
        intro.translationY = 0f
        powerButtonIntroVisible = false
        powerButtonIntroPending = false
        powerButtonGatewayReady = false
        pendingCommandAfterIntro = true
        try {
            if (root.parent != null) windowManager.updateViewLayout(root, params)
        } catch (e: Exception) {
            Log.w(TAG, "Power-button standby prompt reveal failed", e)
            return
        }
        waterDropCompletionOutroEnabled = true
        updatePromptOnlyPresentation()
        positionOverlayActionButtons()
        updateResponseWindowToggleVisibility(visible = !powerButtonPromptMode)
        refreshOverlayWidget(navTitle, navSubtitle, navState)
        web.animate()
            .alpha(1f)
            .translationY(0f)
            .setInterpolator(android.view.animation.DecelerateInterpolator(1.4f))
            .setDuration(360L)
            .withEndAction {
                if (root.parent == null || root.visibility != View.VISIBLE || !web.isShown) {
                    Log.e(TAG, "UNIS/OVERLAY: standby prompt did not become visible; command microphone remains disabled")
                    return@withEndAction
                }
                if (overlayUiReady) {
                    onOverlayUiReady()
                }
                if (pendingCommandAfterIntro) {
                    pendingCommandAfterIntro = false
                    normalOverlayNoInputPending = true
                    Log.i(TAG, "UNIS/OVERLAY: standby prompt ready; starting command microphone")
                    startListeningFromOverlay()
                }
            }
            .start()
        Log.i(TAG, "UNIS/OVERLAY: animated water-drop transition completed; standby prompt is ready")
    }

    private fun cancelPowerButtonIntro(preservePending: Boolean = false) {
        powerButtonIntroVisible = false
        powerButtonGatewayReady = false
        if (!preservePending) powerButtonIntroPending = false
        positionOverlayActionButtons()
        stopNativeAvatarListeningAnimation()
        overlayView?.let { restoreOverlayWindowBounds(it, "cancelled power-button intro") }
        overlayIntroView?.animate()?.cancel()
        stopAvatarBlinking()
        overlayIntroView?.visibility = View.GONE
        overlayIntroView?.alpha = 1f
        overlayIntroView?.scaleX = 1f
        overlayIntroView?.scaleY = 1f
        overlayIntroView?.translationY = 0f
        if (overlayView?.parent != null) {
            params.width = WindowManager.LayoutParams.WRAP_CONTENT
            params.height = WindowManager.LayoutParams.WRAP_CONTENT
            positionOverlayAtBottom()
            try {
                windowManager.updateViewLayout(overlayView, params)
            } catch (e: Exception) {
                Log.w(TAG, "Power-button intro cleanup failed", e)
            }
        }
    }

    /**
     * Hiding the panel stops its microphone by default; idle cleanup may retain wake mode.
     */
    private fun hideOverlayPanel(
        removeWindow: Boolean = false,
        preservePowerButtonIntro: Boolean = false,
        keepWakeListening: Boolean = false,
        onlyIfIdle: Boolean = false,
        force: Boolean = false
    ) {

        mainHandler.post {

            try {
                if (onlyIfIdle) {
                    val callLifecycleActive = incomingCallLifecycleActive ||
                        getSharedPreferences("unis_prefs", Context.MODE_PRIVATE)
                            .getBoolean("overlay_call_lifecycle_active", false)
                    if (!OverlayVisibilityPolicy.shouldHideIdleOverlayAfterTimeout(
                            sessionActive,
                            incomingCallActive,
                            callLifecycleActive,
                            AssistantStateManager.getState(),
                            MainActivity.isActiveInForeground()
                        )
                    ) {
                        Log.i(TAG, "UNIS/OVERLAY: idle auto-hide canceled because assistant or call became active")
                        return@post
                    }
                }

                mainHandler.removeCallbacks(idleOverlayAutoHideRunnable)
                if (overlayResponseSpeechActive && !force) {
                    overlayHideDeferredForSpeech = true
                    Log.i(TAG, "UNIS/OVERLAY: panel hide deferred until response speech completes")
                    return@post
                }
                overlayHideDeferredForSpeech = false
                if (taskCompletionOutroRunning) {
                    if (!MainActivity.isActiveInForeground() && !force) {
                        Log.i(TAG, "UNIS/OVERLAY: hide deferred until water-drop completion animation finishes")
                        return@post
                    }
                    cancelWaterDropTaskCompletionOutro(resetIntroIfIdle = false)
                    Log.i(TAG, "UNIS/OVERLAY: foreground hide canceled the water-drop completion animation")
                }
                normalOverlayNoInputPending = false
                mainHandler.removeCallbacks(normalOverlayNoInputRunnable)
                val keepLiveConversationCamera =
                    liveSceneCameraActive &&
                        liveSceneCameraFromLiveConversation &&
                        appConversationModeActive
                if (liveSceneCameraActive && !keepLiveConversationCamera) {
                    stopLiveSceneCamera()
                }
                liveSceneCameraStartupPending = false

                val preserveWakeMode = keepWakeListening &&
                    persistentOverlayRequested &&
                    wakeEngineEnabled() &&
                    !sessionActive &&
                    !incomingCallActive &&
                    !incomingCallLifecycleActive
                val preserveAppConversationMicrophone =
                    OverlayVisibilityPolicy.shouldPreserveAppConversationMicrophone(
                        appConversationModeActive,
                        MainActivity.isActiveInForeground()
                    )
                if ((!preserveWakeMode || !wakeListening) &&
                    !preserveAppConversationMicrophone
                ) {
                    stopMicrophone("overlay_hidden")
                } else if (preserveAppConversationMicrophone) {
                    Log.i(TAG, "UNIS/MIC: preserving MainActivity conversation microphone while hiding overlay")
                }
                pendingCommandAfterIntro = false

                cancelPowerButtonIntro(
                    preservePending = preservePowerButtonIntro || powerButtonIntroPending
                )

                if (!OverlayVisibilityPolicy.shouldPreserveResponseWindowForBackgroundLiveConversation(
                        appLiveConversationModeActive
                    )
                ) {
                    dismissOverlayResponseAfterTaskCompletion()
                }
                overlayWebView?.visibility =
                    View.GONE

                overlayView?.visibility =
                    View.GONE
                updateResponseWindowToggleVisibility(visible = false)
                if (preserveWakeMode && !wakeListening) {
                    startWakeListening()
                }
                if (onlyIfIdle) {
                    Log.i(TAG, "UNIS/OVERLAY: idle floating overlay auto-hidden after ${idleOverlayAutoHideDelayMs}ms")
                }

                if (powerButtonOverlayFromKeyguard &&
                    !sessionActive &&
                    !powerButtonIntroPending &&
                    !waterDropCompletionOutroEnabled
                ) {
                    params.flags = params.flags and
                        (WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                            WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON).inv()
                    powerButtonOverlayFromKeyguard = false
                }

                if (removeWindow) {
                    overlayView?.let { view ->
                        if (view.parent != null) {
                            windowManager.removeView(view)
                        }
                    }
                    overlayWebView?.let { webView ->
                        try {
                            webView.loadUrl("about:blank")
                            webView.stopLoading()
                            webView.destroy()
                        } catch (e: Exception) {
                            Log.w(TAG, "Overlay WebView cleanup failed", e)
                        }
                    }
                    destroyGeneralOverlayAvatarWebView()
                    overlayView = null
                    overlayWebView = null
                    overlayIntroView = null
                    overlayUiReady = false
                    Log.i(TAG, "UNIS/OVERLAY: WINDOW_DETACHED")
                    return@post
                }

                params.flags =
                    params.flags or
                        WindowManager.LayoutParams
                            .FLAG_NOT_FOCUSABLE

                if (
                    overlayView?.parent != null
                ) {

                    windowManager.updateViewLayout(
                        overlayView,
                        params
                    )
                }

                animateOverlayHide()

                Log.i(
                    TAG,
                    "UNIS/OVERLAY: HIDDEN"
                )

                Log.i(
                    TAG,
                    if (preserveWakeMode) {
                        if (wakeListening) {
                            "UNIS/MIC: WAKE_LISTENING_PRESERVED_WHILE_OVERLAY_HIDDEN"
                        } else {
                            "UNIS/MIC: WAKE_LISTENING_RESTART_REQUESTED_WHILE_OVERLAY_HIDDEN"
                        }
                    } else {
                        "UNIS/MIC: OFF_BECAUSE_OVERLAY_HIDDEN"
                    }
                )

            } catch (e: Exception) {

                Log.w(
                    TAG,
                    "hideOverlayPanel failed",
                    e
                )
            }
        }
    }

    private fun restoreOverlayPositionAfterPromptInput(makeNonFocusable: Boolean) {
        val root = overlayView ?: return
        if (!::params.isInitialized || root.parent == null || taskCompletionOutroRunning) return
        if (makeNonFocusable) {
            params.flags = params.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
            overlayWebView?.clearFocus()
        }

        if (overlayResponseCard?.visibility == View.VISIBLE) {
            resizeOverlayForResponseCard(expanded = true)
            return
        }
        params.width = normalOverlayWidth
        params.height = normalOverlayHeight
        positionOverlayForCurrentMode()
        try {
            windowManager.updateViewLayout(root, params)
        } catch (e: Exception) {
            Log.w(TAG, "Could not restore centered overlay position after prompt input", e)
        }
    }

    private fun updatePromptOnlyPresentation() {
        val promptOnly = promptInputFocused ||
            (powerButtonPromptMode && !powerButtonIntroVisible)
        overlayWebView?.evaluateJavascript(
            "window.setPromptOnlyMode && window.setPromptOnlyMode($promptOnly);",
            null
        )
    }

    private fun toggleOverlayPanel(
        panel: View,
        container: View
    ) {
        if (!incomingCallActive) {
            activateSession()
            val currentSession = sessionGeneration
            showOverlayAndWhenReady(currentSession) {
                startListeningFromOverlay()
            }
        } else {
            startListeningFromOverlay()
        }
    }

    // ---------------------------------------------------------------------
    // OVERLAY ANIMATION
    // ---------------------------------------------------------------------

    private fun animateOverlayEntrance() {
        val root =
            overlayView ?: return

        root.animate().cancel()
        root.alpha = 0f
        root.scaleX = .96f
        root.scaleY = .96f
        root.rotationX = 0f
        root.translationY = if (incomingCallActive) -dp(38).toFloat() else dp(72).toFloat()

        root.animate()
            .alpha(1f)
            .translationY(0f)
            .scaleX(1f)
            .scaleY(1f)
            .setInterpolator(android.view.animation.DecelerateInterpolator(1.7f))
            .setDuration(if (incomingCallActive) 220L else 320L)
            .start()
    }

    private fun animateOverlayHide() {
        val root = overlayView ?: return
        root.animate().cancel()
        root.animate()
            .alpha(0f)
            .translationY(10f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(140L)
            .start()
    }

    // ---------------------------------------------------------------------
    // NAVIGATION / UI
    // ---------------------------------------------------------------------

    private fun publishAudioLevel(rmsdB: Float) {
        val now = android.os.SystemClock.uptimeMillis()
        if (!wakeListening && !commandListening && !listening) return
        if (now - lastAudioLevelAt < 80L || rmsdB.isNaN()) return
        lastAudioLevelAt = now

        val value = rmsdB.coerceIn(-20f, 10f)
        mainHandler.post {
            avatarAudioIntensity = ((value + 20f) / 30f).coerceIn(0f, 1f)
            if (avatarAudioIntensity < .08f) avatarAudioIntensity = 0f
            overlayIntroView?.findViewById<ImageView>(R.id.waterDropAvatar)?.rotation =
                (avatarAudioIntensity - .5f) * 1.6f
            overlayIntroView?.findViewById<View>(R.id.avatarMouth)?.apply {
                val isListening = nativeAvatarExpression == "LISTENING" ||
                    nativeAvatarExpression == "WAKE_DETECTED" ||
                    nativeAvatarExpression == "CALL"
                if (nativeAvatarExpression != "SPEAKING") {
                    visibility = View.VISIBLE
                    scaleY = if (isListening) {
                        .92f + avatarAudioIntensity * .28f
                    } else {
                        1f
                    }
                    scaleX = 1f
                }
            }
            overlayWebView?.evaluateJavascript(
                "window.setNativeAudioLevel && window.setNativeAudioLevel($value);",
                null
            )
        }
    }

    private fun resetAvatarAudioLevel() {
        lastAudioLevelAt = 0L
        avatarAudioIntensity = 0f
        overlayIntroView?.findViewById<ImageView>(R.id.waterDropAvatar)?.rotation = 0f
        overlayIntroView?.findViewById<View>(R.id.avatarMouth)?.apply {
            scaleX = 1f
            scaleY = 1f
            visibility = View.VISIBLE
        }
        stopNativeAvatarListeningAnimation()
        try {
            overlayWebView?.evaluateJavascript(
                "window.setNativeAudioLevel && window.setNativeAudioLevel(-20);",
                null
            )
        } catch (e: Exception) {
            Log.w(TAG, "Unable to reset avatar audio level", e)
        }
    }

    private fun updateNativeAvatarExpression(state: String) {
        val face = overlayIntroView ?: return
        if (!powerButtonIntroVisible) return
        val expression = state.uppercase()
        if (nativeAvatarExpression == expression) return
        nativeAvatarExpression = expression
        if (generalOverlayAvatarStyle != "character") {
            applyGeneralOverlayAvatarStyle(generalOverlayAvatarStyle)
            return
        }

        val leftBrow = face.findViewById<View>(R.id.avatarBrowLeft) ?: return
        val rightBrow = face.findViewById<View>(R.id.avatarBrowRight) ?: return
        val leftEye = face.findViewById<View>(R.id.avatarEyeLeft) ?: return
        val rightEye = face.findViewById<View>(R.id.avatarEyeRight) ?: return
        val mouth = face.findViewById<ImageView>(R.id.avatarMouth) ?: return

        leftBrow.animate().cancel()
        rightBrow.animate().cancel()
        leftEye.animate().cancel()
        rightEye.animate().cancel()
        mouth.animate().cancel()
        avatarMouthAnimator?.cancel()
        avatarMouthAnimator = null
        mouth.visibility = View.VISIBLE
        mouth.setImageResource(R.drawable.water_drop_mouth)

        var leftBrowRotation = 0f
        var rightBrowRotation = 0f
        var eyeScale = 1f
        var gazeY = 0f

        when (expression) {
            "READY", "OVERLAY_SHOWN", "IDLE" -> {
                leftBrowRotation = -4f
                rightBrowRotation = 4f
                eyeScale = 1.04f
            }
            "LISTENING", "WAKE_DETECTED", "CALL" -> {
                leftBrowRotation = -10f
                rightBrowRotation = 10f
                eyeScale = 1.12f
            }
            "PROCESSING", "EXECUTING" -> {
                leftBrowRotation = 12f
                rightBrowRotation = -4f
                eyeScale = .88f
                gazeY = -1.2f
            }
            "SPEAKING" -> {
                leftBrowRotation = -3f
                rightBrowRotation = 3f
                eyeScale = 1.02f
            }
            "ERROR", "STOPPED" -> {
                leftBrowRotation = 16f
                rightBrowRotation = -9f
                eyeScale = .84f
                gazeY = 1f
            }
        }

        val expressionDuration = 260L
        leftBrow.animate().rotation(leftBrowRotation).setDuration(expressionDuration).start()
        rightBrow.animate().rotation(rightBrowRotation).setDuration(expressionDuration).start()
        leftEye.animate().scaleY(eyeScale).translationY(gazeY).setDuration(expressionDuration).start()
        rightEye.animate().scaleY(eyeScale).translationY(gazeY).setDuration(expressionDuration).start()
        mouth.alpha = 1f
        mouth.scaleX = 1f
        if (expression == "SPEAKING") {
            avatarMouthAnimator = ValueAnimator.ofFloat(.9f, 1.2f).apply {
                duration = 220L
                repeatMode = ValueAnimator.REVERSE
                repeatCount = ValueAnimator.INFINITE
                addUpdateListener { animation ->
                    if (nativeAvatarExpression == "SPEAKING" && mouth.isAttachedToWindow) {
                        mouth.scaleY = animation.animatedValue as Float
                    }
                }
                start()
            }
        } else {
            mouth.animate().scaleY(1f).setDuration(expressionDuration).start()
        }
    }

    // ---------------------------------------------------------------------

    fun refreshOverlayWidget(
        title: String,
        subtitle: String,
        state: String
    ) {

        val assistantName = getSharedPreferences("unis_prefs", Context.MODE_PRIVATE)
            .getString("assistant_display_name", "UNIS")
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: "UNIS"
        navTitle =
            title.ifBlank {
                navTitle
            }.replace("UNIS", assistantName, ignoreCase = true)

        navSubtitle =
            subtitle.ifBlank {
                navSubtitle
            }.replace("UNIS", assistantName, ignoreCase = true)

        navState =
            state.ifBlank {
                navState
            }.uppercase()

        val js =
            "window.setFloatingAssistantName && window.setFloatingAssistantName(" +
                JSONObject.quote(assistantName) +
                ");" +
            "window.refreshFloatingNav && " +
                "window.refreshFloatingNav(" +
                JSONObject.quote(navTitle) +
                "," +
                JSONObject.quote(navSubtitle) +
                "," +
                JSONObject.quote(navState) +
                "," +
                JSONObject.quote(incomingCallLanguage()) +
                ");"

        mainHandler.post {

            try {

                updateNativeAvatarExpression(navState)

                overlayWebView
                    ?.evaluateJavascript(
                        js,
                        null
                    )

            } catch (e: Exception) {

                Log.w(
                    TAG,
                    "refreshOverlayWidget failed",
                    e
                )
            }
        }
    }

    private fun setOverlayAvatarStyle(style: String) {
        if (style != "none" && style != "character" && style != "orb" && style != "boy" && style != "girl") {
            Log.w(TAG, "Ignoring unsupported avatar style update")
            return
        }
        generalOverlayAvatarStyle = style
        applyGeneralOverlayAvatarStyle(style)
        overlayWebView?.evaluateJavascript(
            "window.setFloatingAvatarStyle && window.setFloatingAvatarStyle(" +
                JSONObject.quote(style) + ");",
            null
        )
        overlayWebView?.evaluateJavascript(
            "window.setFloatingAvatarColor && window.setFloatingAvatarColor(" +
                JSONObject.quote(generalOverlayAvatarColor) + ");",
            null
        )
    }

    private fun setOverlayAvatarColor(color: String) {
        if (!color.matches(Regex("#[0-9a-fA-F]{6}"))) {
            Log.w(TAG, "Ignoring unsupported avatar color update")
            return
        }
        generalOverlayAvatarColor = color.lowercase()
        applyGeneralOverlayAvatarColor(generalOverlayAvatarColor)
        overlayWebView?.evaluateJavascript(
            "window.setFloatingAvatarColor && window.setFloatingAvatarColor(" +
                JSONObject.quote(generalOverlayAvatarColor) + ");",
            null
        )
    }

    private fun setOverlayAvatarExpression(expression: String) {
        if (expression !in setOf("neutral", "curious", "warm", "concerned", "excited")) {
            Log.w(TAG, "Ignoring unsupported avatar expression update")
            return
        }
        generalOverlayAvatarExpression = expression
        val quotedExpression = JSONObject.quote(expression)
        generalOverlayAvatarWebView?.evaluateJavascript(
            "window.setGeneralOverlayAvatarExpression && window.setGeneralOverlayAvatarExpression($quotedExpression);",
            null
        )
        overlayWebView?.evaluateJavascript(
            "window.setFloatingAvatarExpression && window.setFloatingAvatarExpression($quotedExpression);",
            null
        )
    }

    private fun applyGeneralOverlayAvatarColor(color: String) {
        if (!color.matches(Regex("#[0-9a-fA-F]{6}"))) {
            Log.w(TAG, "Ignoring unsupported general-overlay avatar color")
            return
        }
        generalOverlayAvatarWebView?.evaluateJavascript(
            "window.setGeneralOverlayAvatarColor && window.setGeneralOverlayAvatarColor(" +
                JSONObject.quote(color) + ");",
            null
        )
    }

    private fun applyGeneralOverlayAvatarStyle(style: String) {
        if (style != "none" && style != "character" && style != "orb" && style != "boy" && style != "girl") {
            Log.w(TAG, "Ignoring unsupported general-overlay avatar style update")
            return
        }
        generalOverlayAvatarStyle = style
        val intro = overlayIntroView ?: return
        val isWaterDrop = style == "character"
        val hasAvatar = style != "none"
        val character = intro.findViewById<View>(R.id.waterDropCharacter)
        val wave = intro.findViewById<View>(R.id.waterDropWave)
        val avatarWebView = generalOverlayAvatarWebView

        character?.visibility = if (isWaterDrop) View.VISIBLE else View.GONE
        character?.elevation = dp(4).toFloat()
        wave?.visibility = if (hasAvatar) View.VISIBLE else View.GONE
        wave?.elevation = 0f
        (wave?.layoutParams as? FrameLayout.LayoutParams)?.let { layoutParams ->
            layoutParams.height = if (isWaterDrop) {
                ViewGroup.LayoutParams.MATCH_PARENT
            } else {
                dp(72)
            }
            layoutParams.gravity = if (isWaterDrop) {
                Gravity.CENTER
            } else {
                Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            }
            wave.layoutParams = layoutParams
            wave.translationY = if (isWaterDrop) dp(40).toFloat() else 0f
        }
        avatarWebView?.apply {
            visibility = if (isWaterDrop || !hasAvatar) View.GONE else View.VISIBLE
            elevation = dp(4).toFloat()
        }

        if (isWaterDrop) {
            character?.bringToFront()
        } else {
            avatarWebView?.bringToFront()
        }
        if (powerButtonIntroVisible && powerButtonGatewayReady) {
            showGeneralOverlayAvatar(intro)
        }

        val state = when (nativeAvatarExpression) {
            "LISTENING", "WAKE_DETECTED", "CALL" -> "listening"
            "PROCESSING", "EXECUTING", "THINKING" -> "thinking"
            "SPEAKING" -> "speaking"
            else -> "idle"
        }
        avatarWebView?.evaluateJavascript(
            "window.setGeneralOverlayAvatar && window.setGeneralOverlayAvatar(" +
                JSONObject.quote(style) + "," + JSONObject.quote(state) + ");",
            null
        )
        setOverlayAvatarExpression(generalOverlayAvatarExpression)
        applyGeneralOverlayAvatarColor(generalOverlayAvatarColor)
    }

    private fun showGeneralOverlayAvatar(intro: View) {
        if (generalOverlayAvatarStyle == "none") {
            intro.findViewById<View>(R.id.waterDropCharacter)?.visibility = View.GONE
            generalOverlayAvatarWebView?.visibility = View.GONE
            return
        }
        val avatar = if (generalOverlayAvatarStyle == "character") {
            intro.findViewById<View>(R.id.waterDropCharacter)
        } else {
            generalOverlayAvatarWebView
        } ?: return
        avatar.visibility = View.VISIBLE
        avatar.alpha = 1f
        avatar.translationY = if (generalOverlayAvatarStyle == "character") {
            0f
        } else {
            dp(12).toFloat()
        }
        avatar.scaleX = 1f
        avatar.scaleY = 1f
        avatar.elevation = dp(4).toFloat()
        avatar.bringToFront()
    }

    private fun destroyGeneralOverlayAvatarWebView() {
        generalOverlayAvatarWebView?.let { webView ->
            try {
                webView.loadUrl("about:blank")
                webView.stopLoading()
                webView.destroy()
            } catch (error: RuntimeException) {
                Log.w(TAG, "General-overlay avatar WebView cleanup failed", error)
            }
        }
        generalOverlayAvatarWebView = null
    }

    // ---------------------------------------------------------------------
    // COMMAND ROUTING
    // ---------------------------------------------------------------------

    private fun sendCommandToMainActivity(
        text: String,
        detectedLanguageTag: String? = null
    ) {

        val value =
            text.trim()

        if (value.isEmpty()) {
            return
        }
        continueWaterDropListeningAfterCommand = false

        Log.i(TAG, "UNIS-CallVoice: Recognition result = $value")

        if (!incomingCallActive && value.matches(
                Regex("(?i).*(?:remove|close|hide|dismiss|stop)\\s+(?:the\\s+)?overlay.*")
            )
        ) {
            Log.i(TAG, "UNIS/OVERLAY: close command received")
            closeAssistantSession(force = true)
            return
        }

        // Incoming-call voice commands belong to the call controller.
        // Do this BEFORE checking MainActivity state; otherwise a foreground
        // MainActivity can intercept "answer/reject" and the call never gets
        // handled by the overlay.
        if (incomingCallActive && handleIncomingCallDecision(value)) {
            Log.i(TAG, "UNIS-CallVoice: Command handled as call decision")
            return
        }
        if (handleWhatsAppCallDecision(value)) {
            return
        }

        // Keep overlay commands on the same executor as the main assistant.
        // Normalize polite speech here so app requests can use the fast local
        // launch path; calls and conversations continue through MainActivity.
        val normalizedValue = value.replace(
            Regex("(?i)^(?:please\\s+|can you\\s+|could you\\s+|would you\\s+)"),
            ""
        ).trim()
        overlayResponseImageQuery =
            normalizedValue.takeIf(ImageSearchPolicy::shouldSearch)
        val selectedLanguage = getSharedPreferences("unis_prefs", Context.MODE_PRIVATE)
            .getString("language", "auto")
            .orEmpty()
        val responseLanguage = AssistantResponseLanguagePolicy.resolve(
            normalizedValue,
            selectedLanguage,
            detectedLanguageTag
        )
        lastOverlayCommandLanguageTag = responseLanguage

        val asksForLiveSceneDimensions =
            ImageAnalysisOutputPolicy.shouldIncludeDimensions(normalizedValue)
        if (liveSceneCameraActive &&
            (isLiveSceneQuestion(normalizedValue) || asksForLiveSceneDimensions)
        ) {
            val sceneDescription = lastLiveSceneDescription?.let {
                localizedScenePrefix(responseLanguage) + it
            } ?: if (isLiveSceneQuestion(normalizedValue)) {
                localizedSceneAnalyzing(responseLanguage)
            } else {
                ""
            }
            val dimensions = ImageAnalysisOutputPolicy.requestedDimensionsDescription(
                normalizedValue,
                liveSceneFrameWidth,
                liveSceneFrameHeight,
                responseLanguage
            ) ?: ""
            val frameNotReady = if (asksForLiveSceneDimensions && dimensions.isBlank()) {
                localizedLiveFrameNotReady(responseLanguage)
            } else {
                ""
            }
            val response = listOf(sceneDescription, dimensions, frameNotReady)
                .filter { it.isNotBlank() }
                .joinToString("\n")
                .ifBlank { localizedSceneAnalyzing(responseLanguage) }
            showOverlayConversationCard(response)
            speakOverlayResponse(
                response,
                closeSessionAfterSpeech = false,
                languageTag = responseLanguage
            )
            return
        }

        if (OverlayConversationPolicy.isIdentityQuestion(normalizedValue)) {
            continueWaterDropListeningAfterCommand = true
            stopListeningFromOverlay()
            AssistantStateManager.updateState(AssistantState.SPEAKING)
            val response = identityResponse(responseLanguage)
            showOverlayConversationCard(response)
            speakOverlayResponse(
                response,
                closeSessionAfterSpeech = false,
                afterSpeech = {
                    if (!serviceDestroyed && sessionActive && !incomingCallActive) {
                        if (powerButtonDropMode) powerButtonListeningEnabled = true
                        AssistantStateManager.updateState(AssistantState.LISTENING)
                        startListeningFromOverlay()
                    }
                },
                languageTag = responseLanguage
            )
            Log.i(TAG, "UNIS/OVERLAY: answered identity question using overlay speech")
            return
        }

        val localAnswer = LocalKnowledgeEngine.answer(
            normalizedValue,
            responseLanguage
        )
        if (localAnswer != null) {
            val keepListening = powerButtonDropMode &&
                OverlayConversationPolicy.shouldContinueAfterResponse(normalizedValue)
            continueWaterDropListeningAfterCommand = keepListening
            stopListeningFromOverlay()
            AssistantStateManager.updateState(AssistantState.SPEAKING)
            showOverlayConversationCard(localAnswer, normalizedValue)
            speakOverlayResponse(
                localAnswer,
                closeSessionAfterSpeech = !keepListening,
                afterSpeech = if (keepListening) {
                    {
                        if (!serviceDestroyed && sessionActive && !incomingCallActive) {
                            powerButtonListeningEnabled = true
                            AssistantStateManager.updateState(AssistantState.LISTENING)
                            startListeningFromOverlay()
                        }
                    }
                } else {
                    null
                },
                languageTag = responseLanguage
            )
            Log.i(TAG, "UNIS/OVERLAY: answered built-in local knowledge question")
            return
        }

        if (handleOutgoingCallCommand(normalizedValue)) {
            return
        }

        if (handleOverlayTargetedMusicCommand(normalizedValue)) {
            return
        }

        if (handleOverlayMediaCommand(normalizedValue)) {
            return
        }

        val launchedAppName = launchRequestedApp(normalizedValue)
            ?: repeatedAppLaunchRequest(normalizedValue)?.let(::launchRequestedApp)
        if (launchedAppName != null) {
            AssistantStateManager.updateState(AssistantState.EXECUTING)
            speakOverlayResponse(
                openingAppResponse(launchedAppName, responseLanguage),
                languageTag = responseLanguage
            )
            return
        }

        val intent =
            Intent(
                "com.unis.ACTION_RECOGNIZED_TEXT"
            )

        intent.setPackage(
            packageName
        )

        intent.putExtra(
            "text",
            normalizedValue.ifEmpty { value }
        )

        intent.putExtra(
            "routed_to_main",
            true
        )
        if (!detectedLanguageTag.isNullOrBlank()) {
            intent.putExtra("detected_language", detectedLanguageTag)
        }
        continueWaterDropListeningAfterCommand =
            powerButtonDropMode && OverlayConversationPolicy.shouldContinueAfterResponse(normalizedValue)

        val routedDirectly = try {
            routeCommandToMainActivity(
                normalizedValue.ifEmpty { value },
                detectedLanguageTag
            )
        } catch (e: Exception) {
            Log.w(TAG, "Direct MainActivity overlay route unavailable", e)
            false
        }

        if (!routedDirectly) {
            if (continueWaterDropListeningAfterCommand) {
                val manager = assistantManager
                if (manager == null) {
                    continueWaterDropListeningAfterCommand = false
                    Log.e(TAG, "UNIS/VOICE: assistant manager unavailable for background question")
                    speakOverlayResponse(
                        "I could not process that question right now.",
                        closeSessionAfterSpeech = false,
                        afterSpeech = {
                            if (!serviceDestroyed && sessionActive && !incomingCallActive) {
                                powerButtonListeningEnabled = true
                                AssistantStateManager.updateState(AssistantState.LISTENING)
                                startListeningFromOverlay()
                            }
                        }
                    )
                    return
                }

                pendingOverlayVoiceReply = true
                pendingOverlayVoiceReplyContinueListening = true
                pendingOverlayVoiceReplyLanguageTag = responseLanguage
                overlayResponseImageQuery =
                    normalizedValue.takeIf(ImageSearchPolicy::shouldSearch)
                AssistantStateManager.updateState(AssistantState.PROCESSING)
                Log.i(TAG, "UNIS/VOICE: routing background question through local/online assistant")
                manager.sendMessageToBackend(
                    normalizedValue.ifEmpty { value },
                    detectedLanguageTag
                )
                return
            }

            // Do not force the full app UI to appear just because a command arrived
            // while no MainActivity instance is active. The overlay already owns the
            // voice session and should not trigger an assistant activity launch as a
            // fallback path.
            sendBroadcast(intent)
            if (!isMainActivityForeground()) {
                Log.i(
                    TAG,
                    "UNIS/VOICE: command left on overlay/broadcast path; no MainActivity launch triggered"
                )
            }
        }

        Log.i(
            TAG,
            if (routedDirectly) {
                "UNIS/VOICE: Command routed directly to MainActivity"
            } else {
                "UNIS/VOICE: Command routed via broadcast fallback"
            }

        )
    }

    private fun handleWhatsAppCallDecision(command: String): Boolean {
        val decision = IncomingCallCommandMatcher.match(command)
        if (decision != IncomingCallCommandMatcher.Decision.ANSWER &&
            decision != IncomingCallCommandMatcher.Decision.REJECT
        ) {
            return false
        }
        if (!WhatsAppCallNotificationListener.isIncomingCallActive()) {
            if (!WhatsAppCallNotificationParser.explicitlyTargetsWhatsAppCall(command)) {
                return false
            }
            stopListeningFromOverlay()
            speakOverlayResponse(
                "I cannot detect an active WhatsApp call. Check that WhatsApp call detection and notification access are enabled.",
                closeSessionAfterSpeech = false
            )
            return true
        }

        mainHandler.removeCallbacks(commandTimeoutRunnable)
        stopListeningFromOverlay()
        val result = WhatsAppCallNotificationListener.performActiveCallAction(
            decision == IncomingCallCommandMatcher.Decision.ANSWER
        )
        val response = when (result) {
            WhatsAppCallNotificationListener.CallActionResult.DISPATCHED ->
                if (decision == IncomingCallCommandMatcher.Decision.ANSWER) {
                    "I sent the answer request to WhatsApp."
                } else {
                    "I sent the decline request to WhatsApp."
                }
            WhatsAppCallNotificationListener.CallActionResult.ACTION_UNAVAILABLE ->
                "WhatsApp did not provide that call action. Please use the WhatsApp call screen."
            WhatsAppCallNotificationListener.CallActionResult.FAILED ->
                "WhatsApp did not accept the call action. Please use the WhatsApp call screen."
            WhatsAppCallNotificationListener.CallActionResult.NO_ACTIVE_CALL ->
                return false
        }
        refreshOverlayWidget("UNIS", response, "CALL")
        speakOverlayResponse(response, closeSessionAfterSpeech = false)
        Log.i(TAG, "UNIS/CALL: WhatsApp ${decision.name.lowercase(Locale.ROOT)} action result=$result")
        return true
    }

    private fun identityResponse(languageTag: String): String {
        val language = languageTag
            .lowercase(Locale.ROOT)
        val selectedGender = getSharedPreferences("unis_prefs", Context.MODE_PRIVATE)
            .getInt("gender", 1)
        return when {
            language.startsWith("te") && selectedGender == 2 -> "నేను UNIS, మీ వ్యక్తిగత AI సహాయకుడిని."
            language.startsWith("te") -> "నేను UNIS, మీ వ్యక్తిగత AI సహాయకురాలిని."
            language.startsWith("hi") -> "मैं UNIS हूँ, आपका व्यक्तिगत AI सहायक।"
            language.startsWith("ta") -> "நான் UNIS, உங்கள் தனிப்பட்ட AI உதவியாளர்."
            else -> "I am UNIS, your personal AI assistant."
        }
    }

    private fun openingAppResponse(appName: String, languageTag: String): String {
        return when (languageTag.lowercase(Locale.ROOT).substringBefore('-')) {
            "te" -> "$appName తెరుస్తున్నాను."
            "hi" -> "$appName खोल रहा हूँ।"
            "ta" -> "$appName-ஐ திறக்கிறேன்."
            else -> "Opening $appName."
        }
    }

    private fun isLiveSceneQuestion(request: String): Boolean {
        val text = request.trim().lowercase(Locale.ROOT)
        return text in setOf(
            "what do you see",
            "what can you see",
            "what is around me",
            "what's around me",
            "describe my surroundings",
            "describe the surroundings",
            "what am i looking at",
            "నేను ఏమి చూస్తున్నాను",
            "నా చుట్టూ ఏముంది",
            "చుట్టూ ఏమి కనిపిస్తోంది",
            "आपको क्या दिखाई दे रहा है",
            "मेरे आसपास क्या है",
            "मैं क्या देख रहा हूँ",
            "என்ன தெரிகிறது",
            "என்னைச் சுற்றி என்ன இருக்கிறது",
            "நான் என்ன பார்க்கிறேன்"
        )
    }

    private fun localizedSceneAnalyzing(languageTag: String): String = when (
        languageTag.lowercase(Locale.ROOT).substringBefore('-')
    ) {
        "te" -> "మీ చుట్టూ ఉన్న దృశ్యాన్ని పరికరంలోనే విశ్లేషిస్తున్నాను."
        "hi" -> "मैं आपके आसपास के दृश्य का डिवाइस पर विश्लेषण कर रहा हूँ।"
        "ta" -> "உங்களைச் சுற்றியுள்ள காட்சியை சாதனத்திலேயே பகுப்பாய்வு செய்கிறேன்."
        else -> "I am analyzing the live scene on this device."
    }

    private fun localizedLiveFrameNotReady(languageTag: String): String = when (
        languageTag.lowercase(Locale.ROOT).substringBefore('-')
    ) {
        "te" -> "కెమెరా ఫ్రేమ్ ఇంకా సిద్ధంగా లేదు. దయచేసి కాసేపటికి మళ్లీ అడగండి."
        "hi" -> "कैमरा फ़्रेम अभी तैयार नहीं है। कृपया थोड़ी देर बाद फिर पूछें।"
        "ta" -> "கேமரா காட்சி இன்னும் தயாராகவில்லை. சிறிது நேரம் கழித்து மீண்டும் கேளுங்கள்."
        else -> "The camera frame is not ready yet. Please ask again in a moment."
    }

    private fun handleOverlayMediaCommand(command: String): Boolean {
        val low = command.lowercase(Locale.US).trim()
        val action = when {
            low.matches(Regex(".*\\b(play|resume|continue|start|put\\s+on)\\b.*\\b(music|song|songs|media|audio|playlist)\\b.*")) ||
                low in setOf(
                    "play", "resume", "continue", "play music", "play some music",
                        "play a song", "play song", "play some songs", "play songs",
                        "play the songs", "play something", "play audio", "play a playlist",
                        "start music", "start a song", "start playing", "play my music",
                        "play my songs", "play my playlist", "put on music", "put on a song",
                    "పాట ప్లే చేయి", "పాటలు ప్లే చేయి", "మ్యూజిక్ ప్లే చేయి",
                    "సంగీతం ప్లే చేయి", "పాటలు పెట్టు", "మ్యూజిక్ పెట్టు",
                    "गाना चलाओ", "गाने चलाओ", "म्यूजिक चलाओ", "संगीत चलाओ",
                    "பாட்டு போடு", "பாடல்கள் போடு", "இசை இயக்கு",
                    "ಹಾಡು ಪ್ಲೇ ಮಾಡು", "ಹಾಡು ಹಾಕು", "പാട്ട് പ്ലേ ചെയ്യൂ"
                ) -> "play"
            low.matches(Regex(".*\\b(pause|hold)\\b.*\\b(music|song|media|audio)\\b.*")) ||
                low in setOf("pause", "pause music") -> "pause"
            low.matches(Regex(".*\\bstop\\b.*\\b(music|song|media|audio)\\b.*")) ||
                low in setOf("stop", "stop music") -> "stop"
            low.matches(Regex(".*\\b(next|skip)\\b.*\\b(song|track|music)\\b.*")) ||
                low in setOf("next song", "skip") -> "next"
            low.matches(Regex(".*\\b(previous|prev|back)\\b.*\\b(song|track|music)\\b.*")) ||
                low in setOf("previous song", "go back") -> "previous"
            else -> return false
        }
        return try {
            val key = when (action) {
                "play" -> KeyEvent.KEYCODE_MEDIA_PLAY
                "pause" -> KeyEvent.KEYCODE_MEDIA_PAUSE
                "stop" -> KeyEvent.KEYCODE_MEDIA_STOP
                "next" -> KeyEvent.KEYCODE_MEDIA_NEXT
                else -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            }
            val audio = getSystemService(AUDIO_SERVICE) as AudioManager
            audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, key))
            audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, key))
            speakOverlayResponse(
                when (action) {
                    "play" -> "Playing music."
                    "pause" -> "Music paused."
                    "stop" -> "Music stopped."
                    "next" -> "Next song."
                    else -> "Previous song."
                }
            )
            stopListeningFromOverlay()
            true
        } catch (e: Exception) {
            Log.w(TAG, "Overlay media command failed", e)
            speakOverlayResponse("I could not control the current media player.")
            true
        }
    }

    private fun handleOverlayTargetedMusicCommand(command: String): Boolean {
        val match = Regex("(?i)^(?:play|start)(?:\\s+(?:music|some music|a song|songs|my music|my songs|a playlist))?\\s+(?:on|in|using|with)\\s+(.+)$").matchEntire(command.trim())
            ?: Regex("(?i)^(?:open|launch)\\s+(.+?)\\s+and\\s+play$").matchEntire(command.trim())
            ?: return false
        val requested = match.groupValues[1].trim().replace(Regex("(?i)\\b(the|app|application|music|song|songs|playlist)\\b"), " ").trim().replace(Regex("\\s+"), " ")
        if (requested.isEmpty()) return false
        val launched = launchRequestedApp("open $requested") ?: return false
        mainHandler.postDelayed({
            try {
                val audio = getSystemService(AUDIO_SERVICE) as AudioManager
                audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY))
                audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY))
            } catch (e: Exception) {
                Log.w(TAG, "UNIS/MEDIA: targeted overlay playback failed", e)
            }
        }, 900L)
        speakOverlayResponse("Opening $launched and starting music.")
        stopListeningFromOverlay()
        return true
    }

    private fun handleOutgoingCallCommand(command: String): Boolean {
        val match = Regex("(?i)^(?:call|phone|dial)\\s+(.+?)\\s*$").matchEntire(command.trim())
            ?: return false
        val target = match.groupValues[1].trim()
        val number = target.replace(Regex("[^0-9+]"), "")
        if (number.length >= 7) {
            placeOverlayCall(number, target)
            return true
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CONTACTS) !=
            PackageManager.PERMISSION_GRANTED) {
            speakOverlayResponse("Please open UNIS once to allow contacts access before calling a contact.")
            return true
        }
        Thread {
            val matches = linkedMapOf<String, String>()
            try {
                val query = normalizeOverlayContactQuery(target)
                val uri = ContactsContract.CommonDataKinds.Phone.CONTENT_URI
                contentResolver.query(
                    uri,
                    arrayOf(
                        ContactsContract.CommonDataKinds.Phone.NUMBER,
                        ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME
                    ),
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " LIKE ?",
                    arrayOf("%${query.replace(" ", "%")}%"),
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " ASC"
                )?.use { cursor ->
                    while (cursor.moveToNext()) {
                        val name = cursor.getString(1).orEmpty()
                        val candidate = cursor.getString(0).orEmpty().trim()
                        if (candidate.isNotEmpty() && matchesOverlayContactName(query, name)) {
                            val digits = candidate.filter { it.isDigit() }
                            var key = digits
                            while (key.startsWith("00") && key.length > 10) key = key.drop(2)
                            if (key.length > 10) key = key.takeLast(10)
                            val preferredKey = if (key.length >= 7) key else candidate
                            matches.putIfAbsent(preferredKey, candidate)
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "UNIS/CALL: overlay contact lookup failed", e)
            }
            mainHandler.post {
                if (matches.isEmpty()) {
                    speakOverlayResponse("I could not find $target in your contacts.")
                } else {
                    // Use the best device-contact match and auto-select the saved number rather than
                    // asking which number to call when the user is clearly referring to one person.
                    placeOverlayCall(matches.values.first(), target)
                }
            }
        }.start()
        return true
    }

    private fun normalizeOverlayContactQuery(value: String): String {
        return value
            .replace(Regex("(?i)\\b(now|please|right now|immediately|to)\\b"), " ")
            .replace(Regex("[^a-zA-Z0-9+\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun matchesOverlayContactName(query: String, contactName: String): Boolean {
        val q = query.lowercase(Locale.US)
        val c = contactName.lowercase(Locale.US).replace(Regex("[^a-z0-9]+"), " ").trim()
        if (q.isEmpty() || c.isEmpty()) return false
        if (q == c || c.contains(q)) return true
        val words = q.split(" ").filter { it.length > 1 }
        val hits = words.count { c.contains(it) }
        return hits >= maxOf(1, minOf(2, words.size))
    }

    private fun placeOverlayCall(
        number: String,
        label: String,
        speakResponse: Boolean = true
    ): Boolean {
        val clean = number.replace(Regex("[^0-9+#*]"), "")
        if (clean.length < 7) {
            if (speakResponse) speakOverlayResponse("That does not look like a valid phone number.")
            return false
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CALL_PHONE) !=
            PackageManager.PERMISSION_GRANTED) {
            if (speakResponse) {
                speakOverlayResponse("Please open UNIS once to allow phone permission before calling.")
            }
            Log.w(TAG, "UNIS/CALL: callback or call blocked because CALL_PHONE permission is missing")
            return false
        }
        try {
            startActivity(
                Intent(Intent.ACTION_CALL, Uri.parse("tel:${Uri.encode(clean)}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            if (speakResponse) speakOverlayResponse("Calling $label.")
            return true
        } catch (e: Exception) {
            Log.w(TAG, "UNIS/CALL: overlay call failed", e)
            if (speakResponse) speakOverlayResponse("I could not place that call.")
            return false
        }
    }

    private fun canonicalPhoneDigits(value: String): String {
        return PhoneNumberUtils.normalizeNumber(value)
            .replace(" ", "")
            .filter { it.isDigit() || it == '+' }
            .trim()
    }

    private fun numberLookupVariants(rawNumber: String): List<String> {
        val trimmed = rawNumber.trim()
        if (trimmed.isEmpty()) return emptyList()

        val normalized = canonicalPhoneDigits(trimmed)
        val digitsOnly = normalized.filter(Char::isDigit)
        val variants = linkedSetOf<String>()

        fun addCandidate(candidate: String?) {
            val value = candidate?.trim().orEmpty()
            if (value.isNotEmpty()) variants += value
        }

        addCandidate(trimmed)
        addCandidate(normalized)
        addCandidate(digitsOnly)
        if (digitsOnly.length > 10) {
            addCandidate(digitsOnly.takeLast(10))
            addCandidate("+${digitsOnly.takeLast(10)}")
            addCandidate(digitsOnly.dropWhile { it == '0' }.takeLast(10))
        }
        if (digitsOnly.length >= 10 && digitsOnly.startsWith("91") && digitsOnly.length > 10) {
            addCandidate(digitsOnly.substring(2))
            addCandidate("+${digitsOnly.substring(2)}")
        }
        if (digitsOnly.length >= 10 && digitsOnly.startsWith("0")) {
            addCandidate(digitsOnly.drop(1))
        }

        return variants.toList()
    }

    private fun resolveIncomingCallerName(number: String): String {
        val cleanNumber = number.trim()
        if (cleanNumber.isBlank()) {
            Log.i(TAG, "UNIS/CALL: LOOKUP_RESULT=NUMBER_UNAVAILABLE")
            return ""
        }

        val hasContactsPermission = ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED
        val contactsAccessEnabled = getSharedPreferences("unis_prefs", Context.MODE_PRIVATE)
            .getBoolean("contacts_access_enabled", hasContactsPermission)
        if (!contactsAccessEnabled) {
            Log.i(TAG, "UNIS/CALL: LOOKUP_RESULT=CONTACTS_ACCESS_DISABLED")
            return ""
        }

        if (!hasContactsPermission) {
            Log.i(TAG, "UNIS/CALL: LOOKUP_RESULT=LOOKUP_PERMISSION_DENIED")
            return ""
        }

        val lookupVariants = numberLookupVariants(cleanNumber)
        Log.i(TAG, "UNIS/CALL: CONTACT_LOOKUP_STARTED=true NUMBER_AVAILABLE=true CONTACT_PERMISSION=true SOURCE=PHONE_BOOK VARIANTS=${lookupVariants.size}")

        return try {
            var name = ""

            if (hasContactsPermission) {
                for (candidate in lookupVariants) {
                    val lookupUri = Uri.withAppendedPath(
                        ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                        Uri.encode(candidate)
                    )
                    val directName = contentResolver.query(
                        lookupUri,
                        arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME, ContactsContract.PhoneLookup.NUMBER),
                        null,
                        null,
                        null
                    )?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val candidateName = cursor.getString(0)?.trim().orEmpty()
                            val candidateNumber = cursor.getString(1)?.trim().orEmpty()
                            if (candidateName.isNotBlank() && !isUnknownCallerLabel(candidateName) &&
                                (candidateNumber.isBlank() || incomingNumbersMatch(candidate, candidateNumber) || incomingNumbersMatch(cleanNumber, candidateNumber))) {
                                candidateName
                            } else {
                                ""
                            }
                        } else {
                            ""
                        }
                    }.orEmpty()

                    if (directName.isNotBlank()) {
                        Log.i(TAG, "UNIS/CALL: LOOKUP_RESULT=PHONE_LOOKUP_FOUND DISPLAY_NAME_AVAILABLE=true SOURCE_VARIANT=${candidate}")
                        return directName
                    }
                }

                name = contentResolver.query(
                    ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    arrayOf(
                        ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                        ContactsContract.CommonDataKinds.Phone.NUMBER
                    ),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    while (cursor.moveToNext()) {
                        val contactNumber = cursor.getString(1).orEmpty().trim()
                        if (contactNumber.isNotEmpty()) {
                            val matchesAnyVariant = lookupVariants.any { incomingNumbersMatch(it, contactNumber) }
                            if (matchesAnyVariant || incomingNumbersMatch(cleanNumber, contactNumber)) {
                                val candidateName = cursor.getString(0)?.trim().orEmpty()
                                if (candidateName.isNotEmpty() && !isUnknownCallerLabel(candidateName)) {
                                    return@use candidateName
                                }
                            }
                        }
                    }
                    ""
                }.orEmpty()
            }

            if (name.isBlank()) {
                Log.i(TAG, "UNIS/CALL: LOOKUP_RESULT=CONTACT_NOT_FOUND DISPLAY_NAME_AVAILABLE=false")
            }
            name
        } catch (e: Exception) {
            Log.w(TAG, "UNIS/CALL: contact lookup failed provider=${e.javaClass.simpleName}", e)
            ""
        }
    }

    private fun resolveIncomingCallerNameAsync(number: String, callAt: Long, repeatedRing: Boolean = false) {
        try {
            callerLookupExecutor.execute {
                val resolvedCallerName = resolveIncomingCallerName(number)
                mainHandler.post {
                    val prefs = getSharedPreferences("unis_prefs", Context.MODE_PRIVATE)
                    if (serviceDestroyed || !incomingCallActive || prefs.getLong("incoming_at", 0L) != callAt) {
                        return@post
                    }

                    val storedCallerNameNumber = prefs.getString("incoming_caller_name_number", "").orEmpty().trim()
                    val storedCallerName = if (storedCallerNameNumber == number.trim()) {
                        prefs.getString("incoming_caller_name", "").orEmpty().trim()
                    } else {
                        ""
                    }
                    val callerName = when {
                        resolvedCallerName.isNotEmpty() -> resolvedCallerName
                        storedCallerName.isNotEmpty() && !isUnknownCallerLabel(storedCallerName) -> storedCallerName
                        else -> ""
                    }
                    prefs.edit()
                        .putString("incoming_caller_name", callerName)
                        .putString("incoming_caller_name_number", number.trim())
                        .apply()

                    val announcementsEnabled = prefs.getBoolean("caller_announcements_enabled", false)
                    val callerDescription = incomingCallText(callerName, number)
                    Log.i(TAG, "UNIS/CALL: OVERLAY_UPDATED=true CALLER_NAME_AVAILABLE=${callerName.isNotEmpty()} NUMBER_AVAILABLE=${number.isNotBlank()}")
                    refreshOverlayWidget("UNIS", callerDescription, "CALL")
                    if (repeatedRing) {
                        if (announcementsEnabled) {
                            announceIncomingCallerOnce(callAt, number, callerName)
                        }
                        return@post
                    }
                    if (announcementsEnabled) {
                        announceIncomingCallerOnce(callAt, number, callerName)
                    } else {
                        callAnnouncementHandoffComplete = true
                        Log.i(TAG, "UNIS-CallVoice: caller-name speech disabled by user setting")
                        startListeningFromOverlay()
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "UNIS/CALL: caller lookup could not be scheduled", e)
            mainHandler.post {
                if (!serviceDestroyed && incomingCallActive) {
                    if (getSharedPreferences("unis_prefs", Context.MODE_PRIVATE)
                            .getBoolean("caller_announcements_enabled", false)
                    ) {
                        announceIncomingCallerOnce(callAt, number, "")
                    } else {
                        callAnnouncementHandoffComplete = true
                        startListeningFromOverlay()
                    }
                }
            }
        }
    }

    private fun scheduleCallerAnnouncementLookupFallback(callAt: Long, number: String) {
        callerAnnouncementLookupFallback?.let(mainHandler::removeCallbacks)
        val fallback = Runnable {
            callerAnnouncementLookupFallback = null
            announceIncomingCallerOnce(callAt, number, "")
        }
        callerAnnouncementLookupFallback = fallback
        mainHandler.postDelayed(fallback, callerAnnouncementLookupTimeoutMs)
    }

    private fun announceIncomingCallerOnce(callAt: Long, number: String, callerName: String) {
        val prefs = getSharedPreferences("unis_prefs", Context.MODE_PRIVATE)
        if (serviceDestroyed || !incomingCallActive || prefs.getLong("incoming_at", 0L) != callAt) {
            return
        }
        if (!prefs.getBoolean("caller_announcements_enabled", false)) {
            callerAnnouncementLookupFallback?.let(mainHandler::removeCallbacks)
            callerAnnouncementLookupFallback = null
            if (!callAnnouncementHandoffComplete) {
                callAnnouncementHandoffComplete = true
                callerAnnouncementInFlight = false
                startListeningFromOverlay()
            }
            return
        }

        val session = "$callAt|$number"
        if (prefs.getString("caller_announcement_session", "") == session) {
            callerAnnouncementLookupFallback?.let(mainHandler::removeCallbacks)
            callerAnnouncementLookupFallback = null
            if (!callerAnnouncementInFlight && !callAnnouncementHandoffComplete) {
                callAnnouncementHandoffComplete = true
                startListeningFromOverlay()
            }
            return
        }

        callerAnnouncementLookupFallback?.let(mainHandler::removeCallbacks)
        callerAnnouncementLookupFallback = null
        prefs.edit().putString("caller_announcement_session", session).apply()
        callAnnouncementHandoffComplete = false
        callerAnnouncementInFlight = true
        wakeListening = false
        commandListening = false
        listening = false
        stopListeningFromOverlay()
        Log.i(
            TAG,
            "UNIS-CallVoice: announcing caller source=${if (callerName.isNotBlank()) "contact" else if (number.isNotBlank()) "number" else "unknown"}"
        )
        speakCallAnnouncement(incomingCallAnnouncement(callerName, number))
    }

    private fun incomingNumbersMatch(incomingNumber: String, contactNumber: String): Boolean {
        val incoming = canonicalPhoneDigits(incomingNumber)
        val contact = canonicalPhoneDigits(contactNumber)

        if (incoming.isEmpty() || contact.isEmpty()) return false
        if (PhoneNumberUtils.compare(incomingNumber, contactNumber)) return true
        if (incoming == contact) return true

        val normalizedIncoming = incoming.filter(Char::isDigit)
        val normalizedContact = contact.filter(Char::isDigit)
        if (normalizedIncoming.isEmpty() || normalizedContact.isEmpty()) return false

        val suffixLength = 10
        if (normalizedIncoming.length >= suffixLength && normalizedContact.length >= suffixLength) {
            return normalizedIncoming.takeLast(suffixLength) == normalizedContact.takeLast(suffixLength)
        }
        return false
    }

    private fun isUnknownCallerLabel(value: String): Boolean {
        return value.trim().lowercase(Locale.US) in setOf(
            "unknown", "unknown caller", "private", "private number", "no name"
        )
    }

    private fun incomingCallLanguage(): String {
        val selectedLanguage = getSharedPreferences("unis_prefs", Context.MODE_PRIVATE)
            .getString("language", "en-US")
            .orEmpty()
        val language = TtsVoiceModel.resolveLocale(selectedLanguage, Locale.getDefault())
            .language.lowercase(Locale.US)
        return when {
            language.startsWith("hi") -> "hi"
            language.startsWith("te") -> "te"
            language.startsWith("ta") -> "ta"
            else -> "en"
        }
    }

    private fun localizedCallDecisionPrompt(): String {
        return when (incomingCallLanguage()) {
            "hi" -> "कृपया जवाब दें या अस्वीकार कहें।"
            "te" -> "దయచేసి ఎత్తండి లేదా తిరస్కరించండి అని చెప్పండి."
            "ta" -> "ஏற்கவும் அல்லது நிராகரிக்கவும் என்று சொல்லுங்கள்."
            else -> "Please say answer or reject."
        }
    }

    private fun localizedCallActionConfirmation(answer: Boolean): String {
        return when (incomingCallLanguage()) {
            "hi" -> if (answer) "कॉल का जवाब दे दिया गया है।" else "कॉल अस्वीकार कर दी गई है।"
            "te" -> if (answer) "కాల్‌కు సమాధానం ఇచ్చాం." else "కాల్‌ను తిరస్కరించాం."
            "ta" -> if (answer) "அழைப்பை ஏற்றுக்கொண்டோம்." else "அழைப்பை நிராகரித்தோம்."
            else -> if (answer) "Call answered successfully." else "Call rejected successfully."
        }
    }

    private fun incomingCallText(callerName: String, number: String): String {
        val caller = callerName.ifBlank {
            number.ifBlank {
                when (incomingCallLanguage()) {
                    "hi" -> "आने वाली कॉल"
                    "te" -> "ఇన్‌కమింగ్ కాల్"
                    "ta" -> "உள்வரும் அழைப்பு"
                    else -> "Incoming call"
                }
            }
        }
        return when (incomingCallLanguage()) {
            "hi" -> if (callerName.isBlank()) caller else "${caller} से कॉल आ रहा है\n$number"
            "te" -> if (callerName.isBlank()) caller else "${caller} నుండి కాల్ వస్తోంది\n$number"
            "ta" -> if (callerName.isBlank()) caller else "${caller} அழைக்கிறார்\n$number"
            else -> if (callerName.isBlank()) caller else "Incoming call from $caller\n$number"
        }
    }

    private fun incomingCallAnnouncement(callerName: String, number: String): String {
        val prefs = getSharedPreferences("unis_prefs", Context.MODE_PRIVATE)
        val ownerName = prefs.getString("owner_name", "").orEmpty()
            .replace(Regex("\\s+"), " ").trim().ifBlank { "Boss" }
        val caller = callerName.ifBlank { number.ifBlank { "unknown number" } }
        return when (incomingCallLanguage()) {
            "hi" -> if (callerName.isNotBlank()) {
                "नमस्ते $ownerName। $caller से कॉल आ रहा है। कृपया उत्तर या अस्वीकार कहें।"
            } else {
                "नमस्ते $ownerName। अज्ञात नंबर से कॉल आ रहा है। कृपया उत्तर या अस्वीकार कहें।"
            }
            "te" -> if (callerName.isNotBlank()) {
                "హలో $ownerName. $caller నుండి ఇన్‌కమింగ్ కాల్ వస్తోంది. దయచేసి సమాధానం లేదా తిరస్కరించు అని చెప్పండి."
            } else {
                "హలో $ownerName. తెలియని నంబర్ నుండి ఇన్‌కమింగ్ కాల్ వస్తోంది. దయచేసి సమాధానం లేదా తిరస్కరించు అని చెప్పండి."
            }
            "ta" -> if (callerName.isNotBlank()) {
                "வணக்கம் $ownerName. $caller அழைக்கிறார். பதில் அல்லது நிராகரி என்று சொல்லுங்கள்."
            } else {
                "வணக்கம் $ownerName. தெரியாத எண்ணிலிருந்து அழைப்பு வருகிறது. பதில் அல்லது நிராகரி என்று சொல்லுங்கள்."
            }
            else -> if (callerName.isNotBlank()) {
                "Hello $ownerName. Incoming call from $caller. Please say answer or reject."
            } else {
                "Hello $ownerName. Incoming call from unknown number. Please say answer or reject."
            }
        }
    }

    private fun handleIncomingCallContextualIntent(decision: IncomingCallCommandMatcher.Decision): Boolean {
        val prefs = getSharedPreferences("unis_prefs", Context.MODE_PRIVATE)
        val storedName = prefs.getString("incoming_caller_name", "").orEmpty().trim()
        val callerName = storedName.takeUnless { isUnknownCallerLabel(it) }.orEmpty()
        val number = prefs.getString("incoming_number", "").orEmpty().trim()
        val response = when (decision) {
            IncomingCallCommandMatcher.Decision.CALLER_INFO -> {
                val identity = callerName.ifBlank {
                    number.ifBlank {
                        when (incomingCallLanguage()) {
                            "hi" -> "अज्ञात नंबर"
                            "te" -> "తెలియని నంబర్"
                            "ta" -> "தெரியாத எண்"
                            else -> "unknown number"
                        }
                    }
                }
                when (incomingCallLanguage()) {
                    "hi" -> "यह कॉल $identity से है। क्या आप जवाब देंगे या अस्वीकार करेंगे?"
                    "te" -> "ఈ కాల్ $identity నుండి వచ్చింది. ఎత్తాలా లేదా తిరస్కరించాలా?"
                    "ta" -> "இந்த அழைப்பு $identity இலிருந்து வருகிறது. ஏற்கவா அல்லது நிராகரிக்கவா?"
                    else -> "This call is from $identity. Would you like to answer or reject it?"
                }
            }
            IncomingCallCommandMatcher.Decision.REPEAT_PROMPT -> incomingCallAnnouncement(callerName, number)
            IncomingCallCommandMatcher.Decision.WAIT -> when (incomingCallLanguage()) {
                "hi" -> "ठीक है, कॉल बजती रहेगी। तैयार होने पर जवाब दें या अस्वीकार कहें।"
                "te" -> "సరే, కాల్ రింగ్ అవుతూనే ఉంటుంది. సిద్ధమైనప్పుడు ఎత్తండి లేదా తిరస్కరించండి."
                "ta" -> "சரி, அழைப்பு தொடர்ந்து ஒலிக்கும். தயாரானதும் ஏற்கவும் அல்லது நிராகரிக்கவும்."
                else -> "Okay, I'll keep it ringing. Say answer or reject when you're ready."
            }
            else -> return false
        }

        refreshOverlayWidget("UNIS", response, "CALL")
        speakOverlayResponse(response, callAudio = true) {
            scheduleIncomingCallListenerRestart(
                "context_${decision.name.lowercase(Locale.US)}",
                failedAttempt = false
            )
        }
        Log.i(TAG, "UNIS/CALL: contextual reply delivered intent=${decision.name}")
        return true
    }

    private fun handleIncomingCallDecision(command: String): Boolean {

        val decision = IncomingCallCommandMatcher.match(command)
        if (decision == IncomingCallCommandMatcher.Decision.NONE) {
            return false
        }
        if (decision == IncomingCallCommandMatcher.Decision.CALLER_INFO ||
            decision == IncomingCallCommandMatcher.Decision.REPEAT_PROMPT ||
            decision == IncomingCallCommandMatcher.Decision.WAIT
        ) {
            return handleIncomingCallContextualIntent(decision)
        }
        if (decision == IncomingCallCommandMatcher.Decision.AMBIGUOUS) {
            mainHandler.removeCallbacks(commandTimeoutRunnable)
            stopListeningFromOverlay()
            AssistantStateManager.updateState(AssistantState.CALL_LISTENING)
            refreshOverlayWidget("UNIS", localizedCallDecisionPrompt(), "CALL")
            scheduleIncomingCallListenerRestart("ambiguous_call_command", failedAttempt = false)
            Log.w(TAG, "UNIS/CALL: conflicting answer/reject intent; no call action taken")
            return true
        }
        val answer = decision == IncomingCallCommandMatcher.Decision.ANSWER
        val reject = decision == IncomingCallCommandMatcher.Decision.REJECT

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.ANSWER_PHONE_CALLS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            // A denied action must still release the call listener. Leaving
            // CALL_LISTENING active prevents any later retry from acquiring
            // the shared microphone.
            stopListeningFromOverlay()
            refreshOverlayWidget(
                "UNIS",
                "Call permission required",
                "ERROR"
            )
            speakOverlayResponse("Phone call control permission is required. Use the call screen, or enable Answer Phone Calls permission in UNIS Settings before using voice answer or reject.")

            Log.w(
                TAG,
                "UNIS-CallVoice: ANSWER_PHONE_CALLS permission missing"
            )

            return true
        }

        return try {

            Log.i(
                TAG,
                "UNIS-CallVoice: Parsed command = ${if (answer) "ANSWER" else "DECLINE"}"
            )

            mainHandler.removeCallbacks(commandTimeoutRunnable)
            stopListeningFromOverlay()

            val telecom =
                getSystemService(Context.TELECOM_SERVICE) as? TelecomManager

            val changed =
                if (telecom == null) {
                    false
                } else if (answer) {
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
                        false
                    } else {
                        @Suppress("DEPRECATION")
                        telecom.acceptRingingCall()
                        true
                    }
                } else {
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
                        false
                    } else {
                        @Suppress("DEPRECATION")
                        telecom.endCall()
                    }
                }

            if (changed) {

                // Do not immediately set incomingCallActive=false for ANSWER.
                // The TelephonyManager OFFHOOK event is the authoritative
                // transition to CALL_ACTIVE. This prevents a race where the
                // overlay falls back to normal IDLE listening before OFFHOOK.
                if (!answer) {
                    incomingCallActive = false
                }
                if (!answer) {
                    Log.i(TAG, "UNIS-CallVoice: incoming call rejected; leaving system ringtone volume unchanged")
                }

                getSharedPreferences(
                    "unis_prefs",
                    Context.MODE_PRIVATE
                )
                    .edit()
                    .putBoolean("call_incoming", answer)
                    .putBoolean(KEY_CALL_OVERLAY_DISMISSED, true)
                    .apply()

                AssistantStateManager.updateState(
                    if (answer) {
                        AssistantState.CALL_ACTIVE
                    } else {
                        AssistantState.CALL_ENDED
                    }
                )

                refreshOverlayWidget(
                    "UNIS",
                    if (answer) "Call answered" else "Call rejected",
                    "CALL"
                )
                speakOverlayResponse(localizedCallActionConfirmation(answer), callAudio = true)
                hideOverlayPanel(
                    removeWindow = false,
                    preservePowerButtonIntro = powerButtonIntroPending,
                    force = true
                )
                Log.i(TAG, "UNIS/CALL: call action succeeded; hiding call overlay immediately")
                if (!answer) {
                    mainHandler.postDelayed({
                        if (!serviceDestroyed && !incomingCallActive) {
                            closeAssistantSession()
                        }
                    }, 350L)
                }
            } else {
                refreshOverlayWidget(
                    "UNIS",
                    "Call action unavailable",
                    "ERROR"
                )
            }

            Log.i(
                TAG,
                "UNIS-CallVoice: ${if (answer) "answer" else "reject"} requested result=$changed"
            )

            true

        } catch (e: Exception) {

            refreshOverlayWidget(
                "UNIS",
                "Call action unavailable",
                "ERROR"
            )

            Log.w(
                TAG,
                "UNIS-CallVoice: call action failed",
                e
            )

            true
        }
    }

    private fun speakCallAnnouncement(announcement: String) {
        releaseAnnouncementAudioFocus()
        val announcementGeneration = ++callAnnouncementGeneration
        callAnnouncementWatchdog?.let(mainHandler::removeCallbacks)
        callAnnouncementWatchdog = null
        AssistantStateManager.updateState(AssistantState.ANNOUNCING_CALLER)
        refreshOverlayWidget("UNIS", announcement, "CALL")
        Log.i(TAG, "UNIS-CallVoice: Caller announcement started: $announcement")

        val audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        if (audioManager != null) {
            try {
                Log.i(
                    TAG,
                    "UNIS/CALL_AUDIO: ringer_mode=${audioManager.ringerMode}, " +
                        "ring_volume=${audioManager.getStreamVolume(AudioManager.STREAM_RING)}"
                )
            } catch (e: Exception) {
                Log.w(TAG, "UNIS-CallVoice: Could not inspect call audio", e)
            }
        }

        val tts = textToSpeech
        if (tts == null || !textToSpeechReady) {
            pendingCallAnnouncement = announcement
            Log.w(TAG, "UNIS-CallVoice: TTS not ready, deferring announcement")
            return
        }

        // TTS is ready, so this announcement is being consumed now. Do not
        // leave it queued for a later initialization callback.
        pendingCallAnnouncement = null

        releaseCommandAudioFocus()
        requestAnnouncementAudioFocus()
        try {
            try {
                tts.stop()
            } catch (_: Exception) {
            }

            routeCallAnnouncementAudio(announcementGeneration) {
                if (announcementGeneration != callAnnouncementGeneration ||
                    serviceDestroyed || !incomingCallActive
                ) {
                    releaseAnnouncementAudioFocus()
                    return@routeCallAnnouncementAudio
                }
                speakCallAnnouncementNow(announcement, announcementGeneration)
            }
        } catch (e: Exception) {
            Log.e(TAG, "UNIS-CallVoice: Announcement audio setup failed", e)
            releaseAnnouncementAudioFocus()
            beginCallListeningAfterAnnouncement()
        }
    }

    private fun routeCallAnnouncementAudio(generation: Long, onReady: () -> Unit) {
        if (generation != callAnnouncementGeneration || serviceDestroyed || !incomingCallActive) {
            releaseAnnouncementAudioFocus()
            return
        }
        MicrophoneManager.beginCallAnnouncementNormalAudioMode()
        Log.i(TAG, "UNIS/CALL_AUDIO: using normal audio mode and system media route for caller announcement")
        onReady()
    }

    private fun speakCallAnnouncementNow(announcement: String, announcementGeneration: Long) {
        val tts = textToSpeech ?: run {
            releaseAnnouncementAudioFocus()
            beginCallListeningAfterAnnouncement()
            return
        }
        try {
            tts.setAudioAttributes(
                android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            val requestedLocale = TtsVoiceModel.resolveLocale(
                getSharedPreferences("unis_prefs", Context.MODE_PRIVATE)
                    .getString("language", Locale.getDefault().toLanguageTag())
                    .orEmpty(),
                Locale.getDefault()
            )
            val selectedGender = getSharedPreferences("unis_prefs", Context.MODE_PRIVATE)
                .getInt("gender", 1)
            val preferredGender = TtsVoiceModel.fromLegacyGender(selectedGender)
            val voiceManager = ttsVoiceManager ?: TtsVoiceManager(this, tts).also { ttsVoiceManager = it }
            val voiceStatus = voiceManager.checkVoiceAvailability(requestedLocale, preferredGender)
            val requestedVoice = voiceStatus.voice
            val selectedVoice = requestedVoice
                ?: tts.defaultVoice?.takeIf {
                    !it.isNetworkConnectionRequired && TtsVoiceModel.isVoiceInstalled(it.features)
                }
                ?: tts.voices?.firstOrNull {
                    it.locale != null &&
                        !it.isNetworkConnectionRequired &&
                        TtsVoiceModel.isVoiceInstalled(it.features)
                }
            if (requestedVoice == null) {
                Log.w(
                    TAG,
                    "UNIS/CALL_AUDIO: requested caller voice unavailable locale=$requestedLocale profile=$preferredGender; using the Android default voice"
                )
            }
            val speechLocale = selectedVoice?.locale ?: requestedLocale
            val languageResult = tts.setLanguage(speechLocale)
            if (languageResult == TextToSpeech.LANG_MISSING_DATA ||
                languageResult == TextToSpeech.LANG_NOT_SUPPORTED
            ) {
                Log.w(TAG, "UNIS-CALL_AUDIO: caller voice locale $speechLocale is unsupported; trying the system locale")
                val systemLocale = Locale.getDefault()
                val systemLocaleResult = tts.setLanguage(systemLocale)
                if (systemLocaleResult == TextToSpeech.LANG_MISSING_DATA ||
                    systemLocaleResult == TextToSpeech.LANG_NOT_SUPPORTED
                ) {
                    Log.w(TAG, "UNIS/CALL_AUDIO: system TTS locale $systemLocale is also unavailable; trying the engine's current voice")
                }
            }
            if (requestedVoice != null) {
                voiceManager.applyVoice(requestedVoice, preferredGender, null)
                Log.i(TAG, "UNIS/CALL_AUDIO: caller TTS voice=${requestedVoice.name} profile=$preferredGender locale=${requestedVoice.locale} exactGender=${voiceStatus.requestedGenderAvailable}")
            } else if (selectedVoice != null) {
                tts.voice = selectedVoice
                tts.setPitch(1f)
                tts.setSpeechRate(0.98f)
                Log.i(TAG, "UNIS/CALL_AUDIO: using Android default voice=${selectedVoice.name} locale=${selectedVoice.locale}")
            } else {
                Log.w(TAG, "UNIS/CALL_AUDIO: no voice metadata available; attempting announcement with the TTS engine's current voice")
            }

            val expectedUtteranceId = "unis_call_announcement_$announcementGeneration"
            tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    if (utteranceId != expectedUtteranceId ||
                        announcementGeneration != callAnnouncementGeneration) return
                    Log.i(TAG, "UNIS-CallVoice: Announcement TTS started")
                }

                override fun onDone(utteranceId: String?) {
                    if (utteranceId != expectedUtteranceId ||
                        announcementGeneration != callAnnouncementGeneration) return
                    finishOverlaySpeechPlayback()
                    callAnnouncementWatchdog?.let(mainHandler::removeCallbacks)
                    callAnnouncementWatchdog = null
                    releaseAnnouncementAudioFocus()
                    Log.i(TAG, "UNIS-CallVoice: Announcement TTS completed, now transitioning to CALL_LISTENING")
                    beginCallListeningAfterAnnouncement()
                }

                override fun onError(utteranceId: String?) {
                    if (utteranceId != expectedUtteranceId ||
                        announcementGeneration != callAnnouncementGeneration) return
                    finishOverlaySpeechPlayback()
                    callAnnouncementWatchdog?.let(mainHandler::removeCallbacks)
                    callAnnouncementWatchdog = null
                    releaseAnnouncementAudioFocus()
                    Log.w(TAG, "UNIS-CallVoice: Announcement TTS error, proceeding to listening")
                    beginCallListeningAfterAnnouncement()
                }
            })

            val params = hashMapOf<String, String>().apply {
                put(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, expectedUtteranceId)
                put(TextToSpeech.Engine.KEY_PARAM_VOLUME, "1.0")
            }
            beginOverlaySpeechPlayback()
            val speakResult = tts.speak(announcement, TextToSpeech.QUEUE_FLUSH, params)
            if (speakResult == TextToSpeech.ERROR) {
                finishOverlaySpeechPlayback()
                Log.e(TAG, "UNIS-CallVoice: TTS.speak() returned ERROR")
                callAnnouncementWatchdog?.let(mainHandler::removeCallbacks)
                callAnnouncementWatchdog = null
                releaseAnnouncementAudioFocus()
                beginCallListeningAfterAnnouncement()
            } else {
                Log.i(TAG, "UNIS/CALL_AUDIO: TTS_SPEAK_QUEUED result=$speakResult")
                val watchdog = Runnable {
                    if (announcementGeneration != callAnnouncementGeneration ||
                        callAnnouncementHandoffComplete || !incomingCallActive) return@Runnable
                    Log.w(TAG, "UNIS-CallVoice: announcement callback timed out; stopping TTS and opening call microphone")
                    callAnnouncementGeneration++
                    callAnnouncementWatchdog = null
                    try { textToSpeech?.stop() } catch (_: Exception) { }
                    finishOverlaySpeechPlayback()
                    releaseAnnouncementAudioFocus()
                    beginCallListeningAfterAnnouncement()
                }
                callAnnouncementWatchdog = watchdog
                mainHandler.postDelayed(watchdog, callAnnouncementTimeoutMs)
            }
        } catch (e: Exception) {
            Log.e(TAG, "UNIS-CallVoice: Announcement TTS exception: ${e.message}", e)
            finishOverlaySpeechPlayback()
            callAnnouncementWatchdog?.let(mainHandler::removeCallbacks)
            callAnnouncementWatchdog = null
            releaseAnnouncementAudioFocus()
            beginCallListeningAfterAnnouncement()
        }
    }

    private fun requestAnnouncementAudioFocus(): Boolean {
        val audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
        val listener = AudioManager.OnAudioFocusChangeListener { }
        announcementAudioFocusListener = listener
        return try {
            if (announcementPreviousMusicVolume == null) {
                announcementPreviousMusicVolume =
                    audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                val maximum = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                if (maximum > 0 && announcementPreviousMusicVolume!! < maximum) {
                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, maximum, 0)
                    Log.i(TAG, "UNIS/CALL_AUDIO: temporarily raised TTS music stream for announcement")
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                    .setAudioAttributes(
                        android.media.AudioAttributes.Builder()
                            .setUsage(android.media.AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                            .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    .setOnAudioFocusChangeListener(listener)
                    .build()
                announcementAudioFocusRequest = request
                announcementAudioFocusHeld =
                    audioManager.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
            } else {
                @Suppress("DEPRECATION")
                announcementAudioFocusHeld = audioManager.requestAudioFocus(
                    listener,
                    AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT
                ) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
            }
            Log.i(TAG, "UNIS/CALL_AUDIO: announcement audio focus granted=$announcementAudioFocusHeld")
            announcementAudioFocusHeld
        } catch (e: Exception) {
            Log.w(TAG, "UNIS/CALL_AUDIO: announcement audio focus request failed", e)
            false
        }
    }

    private fun releaseAnnouncementAudioFocus() {
        val audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        if (audioManager == null) {
            announcementAudioFocusRequest = null
            announcementAudioFocusHeld = false
            announcementAudioFocusListener = null
            announcementPreviousMusicVolume = null
            MicrophoneManager.endCallAnnouncementNormalAudioMode()
            return
        }
        try {
            if (announcementAudioFocusHeld) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    announcementAudioFocusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
                } else {
                    @Suppress("DEPRECATION")
                    announcementAudioFocusListener?.let { audioManager.abandonAudioFocus(it) }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "UNIS/CALL_AUDIO: announcement audio focus release failed", e)
        } finally {
            announcementAudioFocusRequest = null
            announcementAudioFocusHeld = false
            announcementAudioFocusListener = null
            MicrophoneManager.endCallAnnouncementNormalAudioMode()
            announcementPreviousMusicVolume?.let { previousVolume ->
                try {
                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, previousVolume, 0)
                    Log.i(TAG, "UNIS/CALL_AUDIO: restored TTS music stream volume=$previousVolume")
                } catch (e: Exception) {
                    Log.w(TAG, "UNIS/CALL_AUDIO: could not restore TTS music stream volume", e)
                }
            }
            announcementPreviousMusicVolume = null
        }
    }

    private fun beginCallListeningAfterAnnouncement() {
        mainHandler.post {
            callerAnnouncementInFlight = false
            callAnnouncementWatchdog?.let(mainHandler::removeCallbacks)
            callAnnouncementWatchdog = null
            if (callAnnouncementHandoffComplete) {
                Log.d(TAG, "UNIS-CallVoice: duplicate announcement callback ignored")
                return@post
            }
            if (serviceDestroyed || !incomingCallActive) {
                Log.w(TAG, "UNIS-CallVoice: announcement handoff cancelled; call is no longer ringing")
                return@post
            }

            callAnnouncementHandoffComplete = true
            AssistantStateManager.updateState(AssistantState.CALL_LISTENING)
            Log.i(TAG, "UNIS/MIC: CALL_ANNOUNCEMENT_DONE -> CALL_LISTENING")
            stopWakeRecognizer()
            startListeningFromOverlay()
        }
    }

    private fun notifyOverlayAvatarSpeech(script: String) {
        val webView = overlayWebView
        val generalAvatarWebView = generalOverlayAvatarWebView
        val dispatcher = webView ?: generalAvatarWebView ?: return
        dispatcher.post {
            if (serviceDestroyed) return@post
            if (webView != null && overlayWebView === webView) {
                webView.evaluateJavascript(script, null)
            }
            if (generalAvatarWebView != null && generalOverlayAvatarWebView === generalAvatarWebView) {
                generalAvatarWebView.evaluateJavascript(script, null)
            }
        }
    }

    @Synchronized
    private fun resetOverlayTtsAudioMeasurement(utteranceId: String) {
        overlayTtsAudioUtteranceId = utteranceId
        overlayTtsAudioSampleRate = 0
        overlayTtsAudioChannelCount = 0
        overlayTtsAudioBytesPerSample = 0
        overlayTtsAudioByteCount = 0L
    }

    @Synchronized
    private fun beginOverlayTtsAudioMeasurement(
        utteranceId: String?,
        sampleRate: Int,
        channelCount: Int,
        audioFormat: Int
    ) {
        if (utteranceId != overlayTtsAudioUtteranceId) return
        overlayTtsAudioSampleRate = sampleRate
        overlayTtsAudioChannelCount = channelCount
        overlayTtsAudioBytesPerSample = when (audioFormat) {
            android.media.AudioFormat.ENCODING_PCM_8BIT -> 1
            android.media.AudioFormat.ENCODING_PCM_16BIT -> 2
            android.media.AudioFormat.ENCODING_PCM_24BIT_PACKED -> 3
            android.media.AudioFormat.ENCODING_PCM_FLOAT,
            android.media.AudioFormat.ENCODING_PCM_32BIT -> 4
            else -> 0
        }
    }

    @Synchronized
    private fun recordOverlayTtsAudio(utteranceId: String?, audio: ByteArray?) {
        if (utteranceId == overlayTtsAudioUtteranceId && audio != null) {
            overlayTtsAudioByteCount += audio.size
        }
    }

    @Synchronized
    private fun overlayTtsAudioDurationMs(utteranceId: String?): Long {
        if (utteranceId != overlayTtsAudioUtteranceId ||
            overlayTtsAudioSampleRate <= 0 ||
            overlayTtsAudioChannelCount <= 0 ||
            overlayTtsAudioBytesPerSample <= 0
        ) {
            return 0L
        }
        val bytesPerSecond = overlayTtsAudioSampleRate.toLong() *
            overlayTtsAudioChannelCount * overlayTtsAudioBytesPerSample
        return if (bytesPerSecond > 0) overlayTtsAudioByteCount * 1000L / bytesPerSecond else 0L
    }

    private fun speakOverlayResponse(
        response: String,
        callAudio: Boolean = false,
        closeSessionAfterSpeech: Boolean = true,
        languageTag: String? = null,
        afterSpeech: (() -> Unit)? = null
    ) {
        val spokenResponse = AssistantSpeechText.clean(personalizeAssistantResponse(response))
        if (spokenResponse.isEmpty()) {
            completeOverlaySpeech(afterSpeech)
            return
        }
        val tts = textToSpeech
        if (tts == null || !textToSpeechReady) {
            pendingOverlaySpeech = spokenResponse
            pendingOverlaySpeechCallAudio = callAudio
            pendingOverlaySpeechContinuation = afterSpeech
            pendingOverlaySpeechCloseSession = closeSessionAfterSpeech
            pendingOverlaySpeechLanguageTag = languageTag
            Log.w(TAG, "UNIS-TTS: overlay response deferred because TTS is not ready")
            return
        }

        try {
            if (callAudio) {
                callConfirmationActive = true
                val audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                if (audioManager != null) {
                    try {
                        audioManager.mode = AudioManager.MODE_NORMAL
                    } catch (e: Exception) {
                        Log.w(TAG, "UNIS/CALL_AUDIO: could not set normal mode for call response", e)
                    }
                }
                releaseCommandAudioFocus()
                requestAnnouncementAudioFocus()
            }
            val requestedLocale = TtsVoiceModel.resolveLocale(
                languageTag ?: getSharedPreferences("unis_prefs", Context.MODE_PRIVATE)
                    .getString("language", Locale.getDefault().toLanguageTag()).orEmpty(),
                Locale.getDefault()
            )
            val selectedGender = getSharedPreferences("unis_prefs", Context.MODE_PRIVATE)
                .getInt("gender", 1)
            val preferredGender = TtsVoiceModel.fromLegacyGender(selectedGender)
            val voiceManager = ttsVoiceManager ?: TtsVoiceManager(this, tts).also { ttsVoiceManager = it }
            val voiceStatus = voiceManager.checkVoiceAvailability(requestedLocale, preferredGender)
            if (!voiceStatus.available || voiceStatus.voice == null) {
                Log.w(TAG, "UNIS/TTS: requested overlay voice unavailable locale=$requestedLocale profile=$preferredGender")
                if (!callAudio) updateOverlayResponseSpeechState(false)
                if (callAudio) {
                    callConfirmationActive = false
                    releaseAnnouncementAudioFocus()
                }
                completeOverlaySpeech(afterSpeech)
                return
            }
            val languageResult = tts.setLanguage(voiceStatus.voice.locale)
            if (languageResult == TextToSpeech.LANG_MISSING_DATA ||
                languageResult == TextToSpeech.LANG_NOT_SUPPORTED
            ) {
                Log.w(TAG, "UNIS/TTS: matching voice locale ${voiceStatus.voice.locale} is unsupported")
                if (!callAudio) updateOverlayResponseSpeechState(false)
                if (callAudio) {
                    callConfirmationActive = false
                    releaseAnnouncementAudioFocus()
                }
                completeOverlaySpeech(afterSpeech)
                return
            }
            voiceManager.applyVoice(voiceStatus.voice, preferredGender, null)
            Log.i(TAG, "UNIS/TTS: overlay voice=${voiceStatus.voice.name} profile=$preferredGender locale=${voiceStatus.voice.locale}")
            if (!callAudio) {
                MicrophoneManager.ensureNormalAudioModeForSpeech("overlay assistant TTS playback")
            }
            tts.setAudioAttributes(
                android.media.AudioAttributes.Builder()
                    .setUsage(
                        if (callAudio) {
                            android.media.AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE
                        } else {
                            android.media.AudioAttributes.USAGE_MEDIA
                        }
                    )
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            val speechParams = hashMapOf<String, String>().apply {
                put(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, "unis_overlay_response")
                if (callAudio) {
                    put(TextToSpeech.Engine.KEY_PARAM_STREAM, AudioManager.STREAM_MUSIC.toString())
                    put(TextToSpeech.Engine.KEY_PARAM_VOLUME, "1.0")
                }
            }
            tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    if (utteranceId == "unis_overlay_response") {
                        notifyOverlayAvatarSpeech("setNativeVoiceState('SPEAKING')")
                        if (!callAudio) {
                            updateOverlayResponseSpeechState(true)
                            val firstSpeechChunk = spokenResponse.takeWhile { !it.isWhitespace() }
                            mainHandler.post {
                                updateOverlayConversationProgress(firstSpeechChunk)
                            }
                        }
                    }
                    Log.i(TAG, "UNIS-TTS: overlay response started")
                }

                override fun onBeginSynthesis(
                    utteranceId: String?,
                    sampleRate: Int,
                    audioFormat: Int,
                    channelCount: Int
                ) {
                    if (utteranceId == "unis_overlay_response") {
                        beginOverlayTtsAudioMeasurement(utteranceId, sampleRate, channelCount, audioFormat)
                    }
                }

                override fun onAudioAvailable(utteranceId: String?, audio: ByteArray?) {
                    if (utteranceId == "unis_overlay_response") {
                        recordOverlayTtsAudio(utteranceId, audio)
                    }
                }

                override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) {
                    if (utteranceId == "unis_overlay_response") {
                        notifyOverlayAvatarSpeech("onTtsWordBoundary($start,$end)")
                        if (!callAudio) {
                            val visibleEnd = end.coerceIn(0, spokenResponse.length)
                            if (visibleEnd > 0) {
                                mainHandler.post {
                                    updateOverlayConversationProgress(
                                        spokenResponse.substring(0, visibleEnd)
                                    )
                                }
                            }
                        }
                    }
                }

                override fun onDone(utteranceId: String?) {
                    if (utteranceId == "unis_overlay_response") finishOverlaySpeechPlayback()
                    if (utteranceId == "unis_overlay_response") {
                        val audioDurationMs = overlayTtsAudioDurationMs(utteranceId)
                        notifyOverlayAvatarSpeech("onTtsSpeechComplete($audioDurationMs)")
                        if (!callAudio) updateOverlayResponseSpeechState(false)
                    }
                    if (callAudio) {
                        callConfirmationActive = false
                        releaseAnnouncementAudioFocus()
                    }
                    if (stopAfterOverlaySpeech) {
                        mainHandler.postDelayed({
                            if (!serviceDestroyed) stopSelf()
                        }, 250L)
                    } else if (!incomingCallActive && closeSessionAfterSpeech) {
                        closeAssistantSession()
                    }
                    completeOverlaySpeech(afterSpeech)
                }

                override fun onError(utteranceId: String?) {
                    if (utteranceId == "unis_overlay_response") finishOverlaySpeechPlayback()
                    if (utteranceId == "unis_overlay_response") {
                        val audioDurationMs = overlayTtsAudioDurationMs(utteranceId)
                        notifyOverlayAvatarSpeech("onTtsSpeechComplete($audioDurationMs)")
                        if (!callAudio) updateOverlayResponseSpeechState(false)
                    }
                    if (callAudio) {
                        callConfirmationActive = false
                        releaseAnnouncementAudioFocus()
                    }
                    Log.w(TAG, "UNIS-TTS: overlay response playback error")
                    if (stopAfterOverlaySpeech) {
                        mainHandler.postDelayed({
                            if (!serviceDestroyed) stopSelf()
                        }, 250L)
                    } else if (!incomingCallActive && closeSessionAfterSpeech) {
                        closeAssistantSession()
                    }
                    completeOverlaySpeech(afterSpeech)
                }
            })
            notifyOverlayAvatarSpeech("onTtsSpeechText(${JSONObject.quote(spokenResponse)})")
            resetOverlayTtsAudioMeasurement("unis_overlay_response")
            beginOverlaySpeechPlayback()
            val result = tts.speak(spokenResponse, TextToSpeech.QUEUE_FLUSH, speechParams)
            if (result == TextToSpeech.ERROR) {
                finishOverlaySpeechPlayback()
                if (!callAudio) updateOverlayResponseSpeechState(false)
                if (callAudio) {
                    callConfirmationActive = false
                    releaseAnnouncementAudioFocus()
                }
                Log.e(TAG, "UNIS-TTS: overlay response speak returned ERROR")
                if (stopAfterOverlaySpeech) {
                    mainHandler.postDelayed({ if (!serviceDestroyed) stopSelf() }, 250L)
                } else if (!incomingCallActive && closeSessionAfterSpeech) {
                    closeAssistantSession()
                }
                completeOverlaySpeech(afterSpeech)
            } else {
                Log.i(TAG, "UNIS-TTS: speaking overlay response: $spokenResponse")
            }
        } catch (e: Exception) {
            Log.e(TAG, "UNIS-TTS: overlay response failed", e)
            finishOverlaySpeechPlayback()
            if (!callAudio) updateOverlayResponseSpeechState(false)
            if (callAudio) {
                callConfirmationActive = false
                releaseAnnouncementAudioFocus()
            }
            if (stopAfterOverlaySpeech) {
                mainHandler.postDelayed({ if (!serviceDestroyed) stopSelf() }, 250L)
            }
            completeOverlaySpeech(afterSpeech)
        }
    }

    private fun personalizeAssistantResponse(response: String): String {
        val assistantName = getSharedPreferences("unis_prefs", Context.MODE_PRIVATE)
            .getString("assistant_display_name", "UNIS")
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: "UNIS"
        return response
            .replace(Regex("(?i)\\bI am UNIS\\b")) { "I am $assistantName" }
            .replace(Regex("(?i)\\bI'm UNIS\\b")) { "I'm $assistantName" }
            .replace(Regex("(?i)\\bmy name is UNIS\\b")) { "my name is $assistantName" }
            .replace(Regex("मैं UNIS")) { "मैं $assistantName" }
            .replace(Regex("నేను UNIS")) { "నేను $assistantName" }
            .replace(Regex("நான் UNIS")) { "நான் $assistantName" }
    }

    private fun completeOverlaySpeech(afterSpeech: (() -> Unit)?) {
        afterSpeech?.let { continuation -> mainHandler.post(continuation) }
    }

    private fun launchRequestedApp(command: String): String? {
        val match = Regex("(?i)^(?:open|launch)\\s+(.+?)\\s*$").matchEntire(command.trim())
            ?: return null
        val requested = correctAppCommand(match.groupValues[1])
        if (requested.isEmpty()) return null

        val requestedKey = requested.lowercase(Locale.US)
        val packageManager = packageManager
        val knownPackages = mapOf(
            "instagram" to listOf("com.instagram.android", "com.instagram.lite"),
            "facebook" to listOf("com.facebook.katana"),
            "whatsapp" to listOf("com.whatsapp"),
            "youtube" to listOf("com.google.android.youtube"),
            "amazon" to listOf("com.amazon.mShop.android.shopping"),
            "spotify" to listOf("com.spotify.music"),
            "telegram" to listOf("org.telegram.messenger")
        )
        val knownAppRequested = knownPackages.containsKey(requestedKey)
        knownPackages[requestedKey]?.let { knownPackage ->
            val exactPackage = knownPackage.firstOrNull { candidate ->
                try {
                    packageManager.getApplicationInfo(candidate, PackageManager.MATCH_ALL).enabled
                } catch (_: Exception) {
                    false
                }
            }
            val exactApplication = exactPackage?.let { candidate ->
                try { packageManager.getApplicationInfo(candidate, PackageManager.MATCH_ALL) } catch (_: Exception) { null }
            }
            if (exactApplication != null && exactApplication.enabled) {
                val exactLaunchIntent = packageManager.getLaunchIntentForPackage(exactPackage!!)
                    ?: findLauncherIntent(exactPackage)
                if (exactLaunchIntent != null) {
                    exactLaunchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    return try {
                        getSharedPreferences("unis_prefs", Context.MODE_PRIVATE)
                            .edit()
                            .putBoolean("overlay_priority", false)
                            .putBoolean("app_voice_priority", false)
                            .apply()
                        startActivity(exactLaunchIntent)
                        packageManager.getApplicationLabel(exactApplication).toString().trim()
                            .ifEmpty { requested }
                    } catch (e: Exception) {
                        Log.w(TAG, "UNIS/APP: exact launch failed for $requested", e)
                        null
                    }
                }
            }
        }
        // Never use fuzzy matching for a known app name. If that app is not
        // installed, let the main executor report it instead of opening a
        // different application.
        if (knownAppRequested) {
            return null
        }
        val applications = try {
            packageManager.getInstalledApplications(PackageManager.GET_META_DATA)
        } catch (e: Exception) {
            Log.w(TAG, "UNIS/APP: installed app lookup failed", e)
            return null
        }

        var bestApplication: android.content.pm.ApplicationInfo? = null
        var bestScore = 0
        for (application in applications) {
            if (application.packageName == packageName || !application.enabled) continue
            val label = packageManager.getApplicationLabel(application)
                .toString()
                .trim()
                .lowercase(Locale.US)
            val packageKey = application.packageName.lowercase(Locale.US)
            val score = when {
                label == requestedKey || packageKey == requestedKey -> 100
                label.replace(" ", "") == requestedKey.replace(" ", "") -> 95
                label.startsWith(requestedKey) || packageKey.startsWith(requestedKey) -> 80
                label.contains(requestedKey) || packageKey.contains(requestedKey) -> 70
                else -> 0
            }
            if (score > bestScore) {
                bestApplication = application
                bestScore = score
            }
        }

        val application = bestApplication ?: return null
        val launchIntent = packageManager.getLaunchIntentForPackage(application.packageName)
            ?: findLauncherIntent(application.packageName)
            ?: return null
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val applicationLabel = packageManager.getApplicationLabel(application)
            .toString()
            .trim()
            .ifEmpty { requested }

        return try {
            getSharedPreferences("unis_prefs", Context.MODE_PRIVATE)
                .edit()
                .putBoolean("overlay_priority", false)
                .putBoolean("app_voice_priority", false)
                .apply()
            startActivity(launchIntent)
            Log.i(TAG, "UNIS/APP: launched ${application.packageName} directly from overlay")
            applicationLabel
        } catch (e: Exception) {
            Log.w(TAG, "UNIS/APP: direct launch failed for $requested", e)
            null
        }
    }

    private fun repeatedAppLaunchRequest(command: String): String? {
        val requests = Regex(
            "(?i)\\b(?:open|launch)\\s+(.+?)(?=\\s+\\b(?:open|launch)\\b|$)"
        ).findAll(command).toList()
        if (requests.size < 2) return null

        val lastTarget = requests.last().groupValues[1]
            .trim()
            .trimEnd('.', ',', '!', '?', ';', ':')
        return lastTarget.takeIf(String::isNotEmpty)?.let { "open $it" }
    }

    private fun correctAppCommand(raw: String): String {
        return raw
            .replace(Regex("(?i)\\binsta\\s*gram\\b"), "instagram")
            .replace(Regex("(?i)\\bwhat'?s\\s+app\\b"), "whatsapp")
            .replace(Regex("(?i)\\bface\\s+book\\b"), "facebook")
            .replace(Regex("(?i)\\byou\\s+tube\\b"), "youtube")
            .replace(Regex("(?i)\\binsta\\b"), "instagram")
            .replace(Regex("(?i)\\bwhat'?sapp\\b"), "whatsapp")
            .replace(Regex("(?i)\\b(the|app|application|please)\\b"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun findLauncherIntent(packageName: String): Intent? {
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return packageManager.queryIntentActivities(launcher, PackageManager.MATCH_DEFAULT_ONLY)
            .firstOrNull { it.activityInfo?.packageName == packageName }
            ?.activityInfo
            ?.let { info ->
                Intent(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_LAUNCHER)
                    .setComponent(android.content.ComponentName(info.packageName, info.name))
            }
    }

    private fun hasActiveMainActivity(): Boolean {
        return try {
            isMainActivityForeground()
        } catch (_: Exception) {
            false
        }
    }

    private fun openAppInterface() {

        /*
         * Opening full application means overlay
         * voice mode is no longer active.
         */
        stopMicrophone(
            "opening_main_interface"
        )

        getSharedPreferences(
            "unis_prefs",
            Context.MODE_PRIVATE
        )
            .edit()
            .putBoolean(
                "overlay_priority",
                false
            )
            .putBoolean(
                "app_voice_priority",
                true
            )
            .apply()

        sessionActive = false
        persistExplicitOverlaySession(false)

        sessionGeneration += 1L

        pendingUiReadyAction = null

        mainHandler.removeCallbacks(
            closeSessionRunnable
        )

        hideOverlayPanel()

        try {

            val intent =
                Intent(
                    this,
                    Class.forName(
                        "com.unis.assistant.MainActivity"
                    )
                )

            intent.addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP
            )

            startActivity(intent)

        } catch (e: Exception) {

            Log.w(
                TAG,
                "Unable to open main interface",
                e
            )
        }

        stopSelf()
    }

    private fun openAppInterface(command: String) {
        stopMicrophone("wake_opening_main_interface")
        sessionActive = false
        persistExplicitOverlaySession(false)
        pendingUiReadyAction = null
        mainHandler.removeCallbacks(closeSessionRunnable)
        stopAfterOverlaySpeech = true
        
        // Execute command directly in overlay - no MainActivity launch needed
        Log.i(TAG, "UNIS/VOICE: Processing wake command in overlay: $command")
        try {
            sendCommandToMainActivity(command)
        } catch (e: Exception) {
            Log.w(TAG, "Error processing wake command in overlay", e)
        }
        mainHandler.postDelayed({
            if (!serviceDestroyed && stopAfterOverlaySpeech) {
                stopSelf()
            }
        }, 7000L)
    }

    // ---------------------------------------------------------------------
    // SCREEN / POSITION
    // ---------------------------------------------------------------------

    private fun isDeviceLocked(): Boolean {

        val keyguard =
            getSystemService(
                Context.KEYGUARD_SERVICE
            ) as? android.app.KeyguardManager

        return keyguard?.isKeyguardLocked == true
    }

    private fun dp(
        value: Int
    ): Int {

        return (
            value *
                resources.displayMetrics.density
            ).roundToInt()
    }

    private fun bottomOffsetPx(): Int {

        val navigationInset =
            if (
                Build.VERSION.SDK_INT >=
                Build.VERSION_CODES.R
            ) {

                windowManager
                    .currentWindowMetrics
                    .windowInsets
                    .getInsets(
                        android.view.WindowInsets.Type
                            .navigationBars()
                    )
                    .bottom

            } else {

                val resourceId =
                    resources.getIdentifier(
                        "navigation_bar_height",
                        "dimen",
                        "android"
                    )

                if (resourceId != 0) {

                    resources
                        .getDimensionPixelSize(
                            resourceId
                        )

                } else {
                    0
                }
            }

        return navigationInset + dp(28)
    }

    private fun topOffsetPx(): Int {
        val statusBarInset = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            windowManager.currentWindowMetrics.windowInsets
                .getInsets(android.view.WindowInsets.Type.statusBars())
                .top
        } else {
            val resourceId = resources.getIdentifier("status_bar_height", "dimen", "android")
            if (resourceId != 0) resources.getDimensionPixelSize(resourceId) else 0
        }
        return statusBarInset + dp(24)
    }

    private fun positionOverlayAtBottom() {
        params.gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        params.x = 0
        params.y = bottomOffsetPx()
    }

    private fun updateResponseWindowToggle() {
        responseWindowToggle?.apply {
            val enabled = OverlayVisibilityPolicy.shouldShowResponseWindow(
                responseWindowEnabled,
                appLiveConversationModeActive
            )
            text = if (enabled) "ON" else "OFF"
            textSize = 11f
            contentDescription = if (enabled) {
                "Response window is ON. Tap to turn it OFF."
            } else {
                "Response window is OFF. Tap to turn it ON."
            }
            background = GradientDrawable().apply {
                setColor(if (enabled) 0xE51C5272.toInt() else 0xE53B4654.toInt())
                cornerRadius = dp(12).toFloat()
                setStroke(
                    dp(1),
                    if (enabled) 0xB359DFFF.toInt() else 0x806F8499.toInt()
                )
            }
        }
    }

    private fun updateResponseWindowToggleVisibility(visible: Boolean) {
        val shouldShow = visible &&
            overlayView?.visibility == View.VISIBLE &&
            !powerButtonIntroVisible &&
            !incomingCallActive &&
            !appLiveConversationModeActive
        val toggle = responseWindowToggle
        if (toggle != null) {
            if (shouldShow) {
                if (toggle.visibility != View.VISIBLE) {
                    toggle.alpha = 0f
                    toggle.translationY = -dp(6).toFloat()
                    toggle.visibility = View.VISIBLE
                    toggle.animate()
                        .alpha(1f)
                        .translationY(0f)
                        .setDuration(180L)
                        .start()
                }
            } else if (toggle.visibility != View.GONE) {
                toggle.animate().cancel()
                toggle.visibility = View.GONE
                toggle.alpha = 1f
                toggle.translationY = 0f
            }
        }
    }

    private fun setResponseWindowEnabled(enabled: Boolean) {
        if (responseWindowEnabled == enabled) return
        responseWindowEnabled = enabled
        overlayPrefs.edit().putBoolean("response_window_enabled_v2", enabled).apply()
        updateResponseWindowToggle()

        if (enabled) {
            responseWindowPendingUntilAvatarReady = false
        } else {
            responseWindowPendingUntilAvatarReady = false
            if (liveSceneCameraActive || liveSceneCameraStartupPending) {
                stopLiveSceneCamera()
                liveSceneCameraStartupPending = false
            }
            overlayResponseGeneration++
            hideOverlayConversationCard()
        }
    }

    private fun showOverlayConversationCard(message: String, imageSearchQuery: String? = null) {
        val root = overlayView ?: return
        val card = overlayResponseCard ?: return
        val responseText = overlayResponseText ?: return
        if (serviceDestroyed ||
            incomingCallActive ||
            root.visibility != View.VISIBLE ||
            message.isBlank()
        ) return
        lastOverlayResponseText = message
        lastOverlayResponseQuery = imageSearchQuery
        val responseWindowEnabledForSession =
            OverlayVisibilityPolicy.shouldEnableResponseWindowForSession(
                responseWindowEnabled,
                liveSceneScanUiVisible,
                powerButtonDropMode || powerButtonPromptMode
            )
        if (!OverlayVisibilityPolicy.shouldShowResponseWindow(
                responseWindowEnabledForSession,
                appLiveConversationModeActive
            )
        ) return

        if (isPowerButtonPresentationInProgress()) {
            responseWindowPendingUntilAvatarReady = true
            return
        }

        val avatarReady = isPowerButtonAvatarReadyForResponse()
        if (!OverlayVisibilityPolicy.shouldShowResponseWindow(
                responseWindowEnabledForSession,
                appLiveConversationModeActive,
                avatarReady
            )
        ) {
            if (!avatarReady) {
                responseWindowPendingUntilAvatarReady = true
            }
            return
        }
        responseWindowPendingUntilAvatarReady = false

        overlayResponseHideRunnable?.let(mainHandler::removeCallbacks)
        overlayResponseHideRunnable = null
        overlayImageSearchTimeoutRunnable?.let(mainHandler::removeCallbacks)
        overlayImageSearchTimeoutRunnable = null
        overlayImageSearchGeneration = null
        closeAfterOverlayImageSearch = false
        val generation = ++overlayResponseGeneration

        val shouldShowImages = imageSearchQuery?.let(ImageSearchPolicy::shouldSearch) == true
        val markdownImage = Regex("""!\[[^\]]*]\((https://[^)\s]+)\)""", RegexOption.IGNORE_CASE)
        val inlineImageUrls = if (shouldShowImages) {
            markdownImage.findAll(message)
                .map { it.groupValues[1] }
                .distinct()
                .take(3)
                .toList()
        } else {
            emptyList()
        }
        val visibleText = if (shouldShowImages) {
            markdownImage.replace(message, "").trim()
                .ifEmpty { "Here is the image you requested." }
        } else {
            markdownImage.replace(message) { it.groupValues[1] }.trim()
        }
        responseText.text = visibleText
        overlayResponseScroll?.scrollTo(0, 0)
        setOverlayResponseImages(inlineImageUrls, generation)
        card.animate().cancel()

        val cardLayout = card.layoutParams as? FrameLayout.LayoutParams
        if (cardLayout != null) {
            cardLayout.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            cardLayout.topMargin = dp(64)
            card.layoutParams = cardLayout
        }
        card.visibility = View.VISIBLE
        card.alpha = 1f
        card.scaleX = 1f
        card.scaleY = 1f
        card.translationY = 0f
        card.bringToFront()
        startResponseTextFloatAnimation(responseText)
        resizeOverlayForResponseCard(true)

        if (inlineImageUrls.isEmpty() && shouldShowImages) {
            requestOverlayImageSearch(ImageSearchPolicy.getSearchQuery(imageSearchQuery), generation)
        }

        scheduleOverlayResponseHide(generation)
    }

    private fun updateOverlayConversationProgress(message: String) {
        val responseText = overlayResponseText ?: return
        val card = overlayResponseCard ?: return
        if (message.isBlank()) return
        lastOverlayResponseText = message
        if (isPowerButtonPresentationInProgress()) {
            showOverlayConversationCard(message, lastOverlayResponseQuery)
            return
        }
        if (!isPowerButtonAvatarReadyForResponse()) {
            responseWindowPendingUntilAvatarReady = true
            return
        }
        if (card.visibility != View.VISIBLE) {
            showOverlayConversationCard(message)
            return
        }
        responseText.text = message
        resizeOverlayForResponseCard(expanded = true)
    }

    private fun isPowerButtonAvatarReadyForResponse(): Boolean =
        OverlayVisibilityPolicy.isPowerButtonAvatarReadyForResponse(
            powerButtonIntroPending,
            powerButtonIntroVisible,
            avatarIntroAnimator?.isRunning == true,
            powerButtonGatewayReady,
            powerButtonTransitionAnimator?.isRunning == true
        )

    private fun isPowerButtonPresentationInProgress(): Boolean =
        OverlayVisibilityPolicy.isPowerButtonPresentationInProgress(
            powerButtonDropMode,
            powerButtonPromptMode,
            powerButtonIntroPending,
            powerButtonIntroVisible,
            avatarIntroAnimator?.isRunning == true,
            powerButtonTransitionAnimator?.isRunning == true,
            powerButtonGatewayReady
        )

    private fun scheduleOverlayResponseHide(generation: Int) {
        overlayResponseHideRunnable?.let(mainHandler::removeCallbacks)
        overlayResponseHideRunnable = null
        if (appLiveConversationModeActive) return
        val hideRunnable = object : Runnable {
            override fun run() {
                if (generation != overlayResponseGeneration || liveSceneCameraActive) return
                if (OverlayVisibilityPolicy.shouldKeepResponseWindowVisible(
                        overlayResponseSpeechActive,
                        overlayImageSearchGeneration == generation ||
                            (sessionActive && AssistantStateManager.getState() in setOf(
                                AssistantState.PROCESSING,
                                AssistantState.EXECUTING,
                                AssistantState.SPEAKING
                            )),
                        sessionActive,
                        AssistantStateManager.getState()
                    )
                ) {
                    mainHandler.postDelayed(this, 1_000L)
                    return
                }
                hideOverlayConversationCard()
            }
        }
        overlayResponseHideRunnable = hideRunnable
        if (!liveSceneCameraActive && !overlayResponseSpeechActive) {
            mainHandler.postDelayed(hideRunnable, 15_000L)
        }
    }

    private fun updateOverlayResponseSpeechState(speaking: Boolean) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { updateOverlayResponseSpeechState(speaking) }
            return
        }

        overlayResponseSpeechActive = speaking
        if (speaking) {
            overlayResponseHideRunnable?.let(mainHandler::removeCallbacks)
            overlayResponseHideRunnable = null
            return
        }
        dismissOverlayRelatedImagesWindow()

        if (overlayCloseDeferredForSpeech) {
            overlayCloseDeferredForSpeech = false
            closeAssistantSession()
            return
        }

        if (overlayHideDeferredForSpeech) {
            overlayHideDeferredForSpeech = false
            hideOverlayPanel(removeWindow = false)
            return
        }

        if (overlayResponseCard?.visibility == View.VISIBLE &&
            OverlayVisibilityPolicy.shouldShowResponseWindow(
                OverlayVisibilityPolicy.shouldEnableResponseWindowForSession(
                    responseWindowEnabled,
                    liveSceneScanUiVisible,
                    powerButtonDropMode || powerButtonPromptMode
                ),
                appLiveConversationModeActive
            )
        ) {
            if (hideOverlayResponseIfConversationComplete(AssistantStateManager.getState())) {
                return
            }
            scheduleOverlayResponseHide(overlayResponseGeneration)
        }
    }

    private fun hideOverlayResponseIfConversationComplete(state: AssistantState): Boolean {
        if (overlayResponseCard?.visibility != View.VISIBLE ||
            liveSceneCameraActive ||
            appLiveConversationModeActive ||
            incomingCallActive ||
            incomingCallCallbackActive
        ) {
            return false
        }
        val responseWorkPending = overlayImageSearchGeneration == overlayResponseGeneration
        if (OverlayVisibilityPolicy.shouldKeepResponseWindowVisible(
                overlayResponseSpeechActive,
                responseWorkPending,
                sessionActive,
                state
            )
        ) {
            return false
        }
        hideOverlayConversationCard()
        Log.i(TAG, "UNIS/OVERLAY: response window hidden when conversation completed")
        return true
    }

    private fun hideOverlayConversationCard() {
        if (liveSceneCameraActive) return
        val card = overlayResponseCard ?: return
        stopResponseTextFloatAnimation()
        overlayResponseHideRunnable?.let(mainHandler::removeCallbacks)
        overlayResponseHideRunnable = null
        val generation = overlayResponseGeneration
        card.animate().cancel()
        card.animate()
            .alpha(0f)
            .translationY(-dp(10).toFloat())
            .scaleX(.98f)
            .scaleY(.98f)
            .setDuration(190L)
            .withEndAction {
                if (generation != overlayResponseGeneration || serviceDestroyed) return@withEndAction
                card.visibility = View.GONE
                card.scaleX = 1f
                card.scaleY = 1f
                card.translationY = 0f
                dismissOverlayRelatedImagesWindow()
                resizeOverlayForResponseCard(false)
            }
            .start()
    }

    private fun startResponseTextFloatAnimation(text: TextView) {
        stopResponseTextFloatAnimation()
        val float = ObjectAnimator.ofFloat(
            text,
            View.TRANSLATION_Y,
            0f,
            -dp(3).toFloat(),
            0f
        ).apply {
            duration = 2_200L
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
            interpolator = android.view.animation.AccelerateDecelerateInterpolator()
        }
        val fade = ObjectAnimator.ofFloat(text, View.ALPHA, 1f, .88f, .96f, .86f, 1f).apply {
            duration = 2_200L
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
            interpolator = android.view.animation.AccelerateDecelerateInterpolator()
        }
        responseTextFloatAnimator = AnimatorSet().apply {
            playTogether(float, fade)
            start()
        }
    }

    private fun stopResponseTextFloatAnimation() {
        responseTextFloatAnimator?.cancel()
        responseTextFloatAnimator = null
        overlayResponseText?.apply {
            alpha = 1f
            translationY = 0f
        }
    }

    private fun resizeOverlayForResponseCard(expanded: Boolean) {
        val root = overlayView ?: return
        val card = overlayResponseCard ?: return
        val web = overlayWebView ?: return
        val intro = overlayIntroView ?: return
        if (normalOverlayHeight <= 0 || normalOverlayWidth <= 0) return

        val webLayout = web.layoutParams as? FrameLayout.LayoutParams
        val avatarLayout = intro.layoutParams as? FrameLayout.LayoutParams
        val avatarOnlyGateway = powerButtonIntroVisible && powerButtonGatewayReady
        val responseOnlyWindow = card.visibility == View.VISIBLE &&
            web.visibility != View.VISIBLE &&
            intro.visibility != View.VISIBLE
        val avatarHeight = when {
            responseOnlyWindow -> 0
            avatarOnlyGateway -> dp(164)
            else -> normalOverlayHeight
        }
        val gatewayBottom = if (avatarOnlyGateway) params.y + params.height else 0
        if (expanded) {
            webLayout?.gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            avatarLayout?.gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            root.findViewWithTag<View>("unis_overlay_handle")?.visibility = View.GONE

            val cardWidth = maxOf(dp(120), normalOverlayWidth - dp(20))
            val innerWidth = maxOf(dp(80), cardWidth - dp(28))
            val textView = overlayResponseText ?: return
            val text = textView.text
            val textHeight = if (text.isEmpty()) {
                0
            } else {
                StaticLayout.Builder.obtain(text, 0, text.length, textView.paint, innerWidth)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setLineSpacing(dp(2).toFloat(), 1.08f)
                    .setIncludePad(textView.includeFontPadding)
                    .build()
                    .height
            }
            val cameraPreviewHeight = if (liveScenePreviewContainer?.visibility == View.VISIBLE) dp(176) else 0
            val desiredHeight = textHeight + dp(24) + cameraPreviewHeight
            val screenHeight = resources.displayMetrics.heightPixels
            val cardTopOffset = dp(64)
            val cardAvatarGap = if (responseOnlyWindow) 0 else dp(18)
            val availableCardHeight = if (avatarOnlyGateway) {
                gatewayBottom - topOffsetPx() - dp(24) -
                    avatarHeight - cardAvatarGap - cardTopOffset
            } else {
                screenHeight - bottomOffsetPx() - dp(24) -
                    avatarHeight - cardAvatarGap - cardTopOffset
            }
            val maxCardHeight = minOf(
                (screenHeight * 0.50f).toInt(),
                dp(420),
                availableCardHeight.coerceAtLeast(dp(56))
            )
            val cardHeight = desiredHeight.coerceIn(dp(56), maxCardHeight.coerceAtLeast(dp(56)))
            val cardLayout = card.layoutParams as? FrameLayout.LayoutParams
                ?: FrameLayout.LayoutParams(cardWidth, cardHeight, Gravity.TOP or Gravity.CENTER_HORIZONTAL)
            cardLayout.width = cardWidth
            cardLayout.height = cardHeight
            card.layoutParams = cardLayout
            val responseScroll = overlayResponseScroll
            if (responseScroll != null && desiredHeight > cardHeight) {
                responseScroll.post { responseScroll.fullScroll(View.FOCUS_DOWN) }
            }

            params.width = normalOverlayWidth
            params.height = cardTopOffset + cardHeight + cardAvatarGap + avatarHeight
            if (avatarOnlyGateway) {
                params.gravity = Gravity.TOP or Gravity.LEFT
                params.x = ((resources.displayMetrics.widthPixels - normalOverlayWidth) / 2)
                    .coerceAtLeast(0)
                params.y = (gatewayBottom - params.height).coerceAtLeast(topOffsetPx())
            }
        } else {
            webLayout?.gravity = Gravity.TOP or Gravity.START
            avatarLayout?.gravity = Gravity.CENTER
            root.findViewWithTag<View>("unis_overlay_handle")?.visibility = View.VISIBLE
            if (avatarOnlyGateway) {
                params.width = normalOverlayWidth
                params.height = dp(164)
                params.gravity = Gravity.TOP or Gravity.LEFT
                params.x = ((resources.displayMetrics.widthPixels - normalOverlayWidth) / 2).coerceAtLeast(0)
                params.y = (gatewayBottom - params.height).coerceAtLeast(topOffsetPx())
            } else {
                params.width = normalOverlayWidth
                params.height = normalOverlayHeight
            }
        }
        if (webLayout != null) web.layoutParams = webLayout
        if (avatarLayout != null) intro.layoutParams = avatarLayout
        if (!avatarOnlyGateway) positionOverlayForCurrentMode()
        positionOverlayActionButtons()
        try {
            if (root.parent != null) windowManager.updateViewLayout(root, params)
        } catch (error: RuntimeException) {
            Log.w(TAG, "Could not resize overlay for conversation response", error)
        }
    }

    private fun setOverlayResponseImages(imageUrls: List<String>, generation: Int) {
        val imageRow = overlayResponseImages ?: return
        val imageViewport = overlayResponseImageViewport ?: return
        val status = overlayImageSearchStatus ?: return
        imageRow.removeAllViews()
        val safeUrls = imageUrls.asSequence()
            .mapNotNull { rawUrl ->
                try {
                    URL(rawUrl).takeIf { it.protocol.equals("https", ignoreCase = true) }
                } catch (_: Exception) {
                    null
                }
            }
            .distinctBy(URL::toExternalForm)
            .take(3)
            .toList()

        if (safeUrls.isEmpty()) {
            imageRow.visibility = View.GONE
            imageViewport.visibility = View.GONE
            dismissOverlayRelatedImagesWindow()
            return
        }

        status.visibility = View.GONE
        imageRow.visibility = View.VISIBLE
        imageViewport.visibility = View.VISIBLE
        safeUrls.forEachIndexed { index, imageUrl ->
            val imageView = ImageView(this).apply {
                contentDescription = "Assistant image ${index + 1}"
                scaleType = ImageView.ScaleType.CENTER_CROP
                isClickable = true
                isFocusable = true
                setOnClickListener { showOverlayImagePreview(imageUrl) }
                background = GradientDrawable().apply {
                    setColor(0xFF1A2B3E.toInt())
                    cornerRadius = dp(12).toFloat()
                    setStroke(dp(1), 0x6659DFFF)
                }
                clipToOutline = true
            }
            val imageLayout = LinearLayout.LayoutParams(dp(146), dp(104)).apply {
                if (index > 0) marginStart = dp(8)
            }
            imageRow.addView(imageView, imageLayout)
            val cacheKey = imageUrl.toExternalForm()
            val cachedBitmap = overlayImageCache.get(cacheKey)
            if (cachedBitmap != null) {
                imageView.setImageBitmap(cachedBitmap)
            } else {
                overlayMediaExecutor.execute {
                    val bitmap = loadOverlayPreviewBitmap(imageUrl)
                    if (bitmap != null) overlayImageCache.put(cacheKey, bitmap)
                    mainHandler.post {
                        if (
                            bitmap != null &&
                            generation == overlayResponseGeneration &&
                            overlayResponseImages === imageRow &&
                            imageView.isAttachedToWindow
                        ) {
                            imageView.setImageBitmap(bitmap)
                        }
                    }
                }
            }
        }
        showOverlayRelatedImagesWindow(searching = false)
    }

    private fun showOverlayRelatedImagesWindow(searching: Boolean) {
        val panel = overlayRelatedImagesPanel ?: return
        val viewport = overlayResponseImageViewport ?: return
        val status = overlayImageSearchStatus ?: return
        if (serviceDestroyed || !Settings.canDrawOverlays(this)) {
            Log.w(TAG, "Cannot show related images because overlay permission is unavailable")
            return
        }

        if (searching) {
            status.text = "Searching for images…"
            status.visibility = View.VISIBLE
            viewport.visibility = View.GONE
        } else {
            status.visibility = View.GONE
            viewport.visibility = View.VISIBLE
        }

        val dialog = overlayRelatedImagesDialog ?: Dialog(this).also { created ->
            created.setContentView(panel)
            created.setCancelable(false)
            created.setCanceledOnTouchOutside(false)
            overlayRelatedImagesDialog = created
        }
        val window = dialog.window
        if (window != null) {
            window.setType(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY)
            window.setBackgroundDrawableResource(android.R.color.transparent)
            window.addFlags(
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
            )
            window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            window.attributes = window.attributes.apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                y = topOffsetPx()
            }
        }
        if (!dialog.isShowing) {
            dialog.show()
        }
        val panelHeight = dp(174)
        dialog.window?.setLayout(
            (resources.displayMetrics.widthPixels - dp(24)).coerceAtLeast(dp(240)),
            panelHeight
        )
        val overlayRoot = overlayView
        if (overlayRoot != null && overlayRoot.isAttachedToWindow) {
            val rootLocation = IntArray(2)
            overlayRoot.getLocationOnScreen(rootLocation)
            val gap = dp(8)
            val screenHeight = resources.displayMetrics.heightPixels
            val rootHeight = overlayRoot.height.takeIf { it > 0 } ?: params.height
            val aboveOverlay = rootLocation[1] - panelHeight - gap
            val belowOverlay = rootLocation[1] + rootHeight + gap
            val panelY = (if (aboveOverlay >= topOffsetPx()) aboveOverlay else belowOverlay)
                .coerceIn(topOffsetPx(), (screenHeight - panelHeight).coerceAtLeast(topOffsetPx()))
            dialog.window?.attributes = dialog.window?.attributes?.apply { y = panelY }
        }
        panel.bringToFront()
    }

    private fun dismissOverlayRelatedImagesWindow() {
        overlayRelatedImagesDialog?.let { dialog ->
            if (dialog.isShowing) dialog.dismiss()
        }
    }

    private fun showOverlayImagePreview(imageUrl: URL) {
        if (serviceDestroyed || !Settings.canDrawOverlays(this)) {
            Log.w(TAG, "Cannot show image preview because overlay permission is unavailable")
            return
        }

        overlayImagePreviewDialog?.dismiss()
        val dialog = Dialog(this)
        val preview = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = "Expanded assistant image. Use the close button or Back to return."
            setBackgroundColor(0xFF080B10.toInt())
        }
        val loadingText = TextView(this).apply {
            text = "Loading image…"
            textSize = 15f
            setTextColor(0xFFEAF2FA.toInt())
            gravity = Gravity.CENTER
            isClickable = false
        }
        val closeButton = TextView(this).apply {
            text = "×"
            textSize = 30f
            gravity = Gravity.CENTER
            setTextColor(0xFFFFFFFF.toInt())
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(0x99000000.toInt())
                setStroke(dp(1), 0x66FFFFFF)
            }
            contentDescription = "Close expanded image"
            isClickable = true
            isFocusable = true
            setOnClickListener { dialog.dismiss() }
        }
        val previewRoot = FrameLayout(this).apply {
            setBackgroundColor(0xFF080B10.toInt())
            addView(
                preview,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
            addView(
                loadingText,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
            addView(
                closeButton,
                FrameLayout.LayoutParams(dp(48), dp(48), Gravity.TOP or Gravity.END).apply {
                    topMargin = dp(24)
                    rightMargin = dp(20)
                }
            )
        }
        dialog.setContentView(previewRoot)
        dialog.setOnDismissListener {
            if (overlayImagePreviewDialog === dialog) overlayImagePreviewDialog = null
        }
        val window = dialog.window
        if (window != null) {
            window.setType(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY)
            window.setBackgroundDrawableResource(android.R.color.transparent)
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            window.setDimAmount(0.92f)
            window.setLayout(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            window.decorView.systemUiVisibility =
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        }
        dialog.show()
        dialog.window?.setLayout(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        overlayImagePreviewDialog = dialog

        val cacheKey = imageUrl.toExternalForm()
        val cachedBitmap = overlayImageCache.get(cacheKey)
        if (cachedBitmap != null) {
            preview.setImageBitmap(cachedBitmap)
            loadingText.visibility = View.GONE
            return
        }

        overlayMediaExecutor.execute {
            val bitmap = loadOverlayPreviewBitmap(imageUrl)
            if (bitmap != null) overlayImageCache.put(cacheKey, bitmap)
            mainHandler.post {
                if (overlayImagePreviewDialog !== dialog || !dialog.isShowing) return@post
                if (bitmap != null) {
                    preview.setImageBitmap(bitmap)
                    loadingText.visibility = View.GONE
                } else {
                    loadingText.text = "This image could not be loaded."
                    Log.w(TAG, "Could not load expanded assistant image preview")
                }
            }
        }
    }

    private fun requestOverlayImageSearch(query: String, generation: Int) {
        val preferences = getSharedPreferences("unis_prefs", Context.MODE_PRIVATE)
        val backendUrl = BackendConfigurationStore.getBackendUrl(this).trim()
        val token = BackendConfigurationStore.getBackendToken(this).trim()
        val backendConfigured = SecureServerConfig.isValidBackendUrl(backendUrl) && token.isNotEmpty()
        val onlineAvailable = SmartSwitchPolicy.canAttemptBackendRequest(
            backendConfigured,
            preferences.getBoolean("smart_switch_online", false),
            SmartSwitchConnectivity.hasValidatedInternet(this),
            false
        )
        if (!onlineAvailable) {
            Log.i(TAG, "Overlay image search skipped: backend or online access is unavailable")
            dismissOverlayRelatedImagesWindow()
            return
        }

        overlayImageSearchGeneration = generation
        showOverlayRelatedImagesWindow(searching = true)
        overlayMediaExecutor.execute {
            var connection: HttpURLConnection? = null
            try {
                val endpoint = "${backendUrl.trimEnd('/')}/api/search/images?q=" +
                    URLEncoder.encode(query, "UTF-8")
                connection = URL(endpoint).openConnection() as HttpURLConnection
                connection.requestMethod = "GET"
                connection.connectTimeout = 5_000
                connection.readTimeout = 10_000
                connection.setRequestProperty("Authorization", "Bearer " + token)
                connection.setRequestProperty("Accept", "application/json")
                val status = connection.responseCode
                if (status !in 200..299) {
                    throw IllegalStateException("Image search returned HTTP $status")
                }
                val payload = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val images = JSONObject(payload).optJSONArray("images")
                val imageUrls = images?.let { results ->
                    (0 until results.length()).mapNotNull { index ->
                        results.optJSONObject(index)?.optString("imageUrl")
                            ?.takeIf { it.isNotBlank() }
                    }.take(3)
                }.orEmpty()
                if (imageUrls.isEmpty()) {
                    Log.i(TAG, "Overlay image search returned no image previews for the query")
                }
                mainHandler.post { finishOverlayImageSearch(generation, imageUrls) }
            } catch (error: Exception) {
                Log.w(TAG, "Overlay image search failed", error)
                mainHandler.post { finishOverlayImageSearch(generation, emptyList()) }
            } finally {
                connection?.disconnect()
            }
        }
    }

    private fun finishOverlayImageSearch(generation: Int, imageUrls: List<String>) {
        if (overlayImageSearchGeneration != generation) return

        overlayImageSearchGeneration = null
        overlayImageSearchTimeoutRunnable?.let(mainHandler::removeCallbacks)
        overlayImageSearchTimeoutRunnable = null

        if (!serviceDestroyed && generation == overlayResponseGeneration && imageUrls.isNotEmpty()) {
            setOverlayResponseImages(imageUrls, generation)
            scheduleOverlayResponseHide(generation)
        }

        if (closeAfterOverlayImageSearch) {
            closeAfterOverlayImageSearch = false
            closeAssistantSession()
        }
    }

    private fun loadOverlayPreviewBitmap(imageUrl: URL): android.graphics.Bitmap? {
        var connection: HttpURLConnection? = null
        return try {
            connection = imageUrl.openConnection() as HttpURLConnection
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 4_000
            connection.readTimeout = 7_000
            connection.setRequestProperty("Accept", "image/avif,image/webp,image/*")
            if (connection.responseCode !in 200..299) return null
            if (!connection.contentType.orEmpty().startsWith("image/", ignoreCase = true)) return null
            val maxBytes = 6 * 1024 * 1024
            if (connection.contentLengthLong > maxBytes) return null
            val bytes = ByteArrayOutputStream()
            connection.inputStream.use { input ->
                val buffer = ByteArray(8192)
                var total = 0
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    if (total > maxBytes) return null
                    bytes.write(buffer, 0, count)
                }
            }
            val encoded = bytes.toByteArray()
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(encoded, 0, encoded.size, bounds)
            var sampleSize = 1
            while (bounds.outWidth / sampleSize > 640 || bounds.outHeight / sampleSize > 440) {
                sampleSize *= 2
            }
            BitmapFactory.decodeByteArray(
                encoded,
                0,
                encoded.size,
                BitmapFactory.Options().apply { inSampleSize = sampleSize }
            )
        } catch (error: Exception) {
            Log.w(TAG, "Could not load overlay image preview", error)
            null
        } finally {
            connection?.disconnect()
        }
    }

    private fun positionOverlayAtTop() {
        params.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        params.x = 0
        params.y = topOffsetPx()
    }

    private fun positionOverlayForCurrentMode() {
        if (powerButtonIntroVisible || waterDropCompletionOutroEnabled || taskCompletionOutroRunning) {
            return
        }
        if (incomingCallActive) positionOverlayAtTop() else positionOverlayAtBottom()
    }

    private fun registerScreenPositionReceiver() {
        if (screenReceiver != null) {
            return
        }

        try {

            screenReceiver =
                object : BroadcastReceiver() {

                    override fun onReceive(
                        context: Context?,
                        intent: Intent?
                    ) {

                        when (
                            intent?.action
                        ) {

                            Intent.ACTION_SCREEN_OFF -> {
                                Log.i(TAG, "UNIS/POWER: screen-off event received; retaining explicit overlay request")
                                stopMicrophone(
                                    "screen_off"
                                )

                                if (wakeEngineEnabled()) {
                                    mainHandler.postDelayed({
                                        if (!serviceDestroyed && !sessionActive && !commandListening) {
                                            startWakeListening()
                                        }
                                    }, 350L)
                                }

                                positionOverlayForCurrentMode()
                            }

                            Intent.ACTION_USER_PRESENT,
                            Intent.ACTION_SCREEN_ON -> {

                                positionOverlayForCurrentMode()

                                if (incomingCallActive && incomingCallLifecycleActive) {
                                    Log.i(TAG, "UNIS/POWER: screen-on/unlock event; restoring active incoming-call overlay")
                                    showOverlayPanel()
                                } else if (OverlayVisibilityPolicy.shouldRestoreExplicitOverlaySession(
                                        getSharedPreferences("unis_prefs", Context.MODE_PRIVATE)
                                            .getBoolean(KEY_POWER_BUTTON_OVERLAY_SESSION, false),
                                        incomingCallActive || incomingCallLifecycleActive
                                    ) &&
                                        powerButtonOverlaySessionActive
                                ) {
                                    Log.i(TAG, "UNIS/POWER: screen-on/unlock event; restoring explicit overlay")
                                    showOverlayPanel()
                                }

                                if (wakeEngineEnabled()) {
                                    mainHandler.postDelayed({
                                        if (!serviceDestroyed && !sessionActive && !commandListening) {
                                            startWakeListening()
                                        }
                                    }, 250L)
                                }
                            }
                        }
                    }
                }

            val filter =
                IntentFilter().apply {

                    addAction(
                        Intent.ACTION_SCREEN_OFF
                    )

                    addAction(
                        Intent.ACTION_SCREEN_ON
                    )

                    addAction(
                        Intent.ACTION_USER_PRESENT
                    )
                }

            ContextCompat.registerReceiver(
                this,
                screenReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED
            )

        } catch (e: Exception) {

            Log.w(
                TAG,
                "Screen receiver failed",
                e
            )
        }
    }

    // ---------------------------------------------------------------------
    // WAKE WORD
    // ---------------------------------------------------------------------

    private fun extractWakeCommand(
        raw: String
    ): String? {

        val value = raw
            .lowercase(Locale.US)
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

        if (value.isEmpty()) {
            return null
        }

        val wakePattern =
            "(?:unis|units|younis|eunice|hay\\s*unis|hey\\s*unis|hello\\s*unis|halo\\s*unis|hallo\\s*unis|hayunis|halounis|hi\\s*unis|yo\\s*unis)"

        val match =
            Regex(
                "(?i)^(?:hey|hello|hi|halo|hallo|hay|yo|ok|okay|wake(?:\\s+up)?)[\\s,:-]*$wakePattern\\b[\\s,:-]*(.*)$"
            ).matchEntire(value)
                ?: Regex(
                    "(?i)^(?:$wakePattern)\\b[\\s,:-]*(.*)$"
                ).matchEntire(value)
                ?: return null

        val remainder = match.groupValues
            .getOrElse(1) {
                ""
            }
            .trim()
        return remainder.ifBlank { "__unis_wake_greeting__" }
    }

    private fun scheduleExplicitOverlayForegroundRetry() {
        if (explicitOverlayForegroundRetryScheduled) return
        explicitOverlayForegroundRetryScheduled = true
        mainHandler.postDelayed(
            explicitOverlayForegroundRetry,
            EXPLICIT_OVERLAY_FOREGROUND_RETRY_DELAY_MS
        )
    }

    // ---------------------------------------------------------------------
    // SERVICE
    // ---------------------------------------------------------------------

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int
    ): Int {

        // Ensure the service is foregrounded before any heavier overlay/call work.
        // Some devices are strict about assistant invocation timing and can reject
        // a service that only becomes foreground in onCreate.
        val startingLiveCamera = intent?.action == ACTION_START_LIVE_SCENE_CAMERA
        val startingAppLiveConversation =
            intent?.action == ACTION_SET_APP_CONVERSATION_MODE &&
                intent.getBooleanExtra(EXTRA_APP_CONVERSATION_MODE_ACTIVE, false) &&
                intent.getBooleanExtra(EXTRA_APP_LIVE_MODE_ACTIVE, false)
        val microphoneRequested = intent?.getBooleanExtra("start_command", false) == true ||
            intent?.getBooleanExtra("external_voice", false) == true ||
            startingAppLiveConversation ||
            appLiveConversationModeActive ||
            MicrophoneManager.getMode() != MicrophoneManager.MicMode.IDLE
        val foregroundReady = ensureOverlayForeground(
            cameraActive = startingLiveCamera || liveSceneCameraActive,
            microphoneActive = microphoneRequested
        )
        if (intent?.hasExtra("hide_overlay_on_outside_touch") == true) {
            val enabled = intent.getBooleanExtra("hide_overlay_on_outside_touch", true)
            if (::params.isInitialized) {
                params.flags = if (enabled) {
                    params.flags or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
                } else {
                    params.flags and WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH.inv()
                }
                overlayView?.takeIf { it.parent != null }?.let { view ->
                    try {
                        windowManager.updateViewLayout(view, params)
                    } catch (e: Exception) {
                        Log.w(TAG, "Could not apply outside-touch overlay setting", e)
                    }
                }
            }
        }

        when (intent?.action) {
            ACTION_SET_APP_CONVERSATION_MODE -> {
                val wasAppConversationModeActive = appConversationModeActive
                appConversationModeActive =
                    intent.getBooleanExtra(EXTRA_APP_CONVERSATION_MODE_ACTIVE, false)
                appLiveConversationModeActive =
                    appConversationModeActive &&
                        intent.getBooleanExtra(EXTRA_APP_LIVE_MODE_ACTIVE, false)
                liveConversationSentHome = false
                if (appLiveConversationModeActive) {
                    releaseOverlayRecognitionForLiveSession()
                }
                if (!ensureOverlayForeground(
                        cameraActive = liveSceneCameraActive,
                        microphoneActive = appLiveConversationModeActive ||
                            MicrophoneManager.getMode() != MicrophoneManager.MicMode.IDLE
                    )
                ) {
                    Log.e(
                        TAG,
                        "UNIS/LIVE: foreground service could not update its microphone type " +
                            "(liveActive=$appLiveConversationModeActive)"
                    )
                }
                updateResponseWindowToggle()
                mainHandler.removeCallbacks(closeSessionRunnable)
                if (appConversationModeActive) {
                    clearTaskCompletionOverlayDismissal()
                    sessionActive = true
                    explicitOverlayRequestActive = true
                    overlayExplicitlyDismissed = false
                    handleMainActivityVisibility(MainActivity.isActiveInForeground())
                } else {
                    if (wasAppConversationModeActive &&
                        (liveSceneCameraFromLiveConversation || liveSceneCameraStartupPending)
                    ) {
                        liveSceneCameraStartupPending = false
                        stopLiveSceneCamera()
                    }
                    sessionActive = false
                    explicitOverlayRequestActive = false
                    persistExplicitOverlaySession(false)
                    handleMainActivityVisibility(MainActivity.isActiveInForeground())
                }
                refreshForegroundNotification()
                return START_STICKY
            }
            ACTION_EXECUTE_LIVE_APP_COMMAND -> {
                val command = intent?.getStringExtra(EXTRA_LIVE_APP_COMMAND).orEmpty()
                val target = AppLaunchCommandMatcher.target(
                    MultilingualVoiceCommandNormalizer.normalizeActionCommand(command)
                )
                if (target == null) {
                    Log.e(TAG, "UNIS/LIVE: rejected an invalid local app-launch command")
                } else {
                    val launchedApp = launchRequestedApp("open $target")
                    if (launchedApp == null) {
                        Log.e(TAG, "UNIS/LIVE: could not launch requested app '$target'")
                    } else {
                        if (appLiveConversationModeActive) {
                            overlayExplicitlyDismissed = true
                            hideOverlayPanel()
                        }
                        Log.i(TAG, "UNIS/LIVE: launched '$target' from the single Live microphone session")
                    }
                }
                return START_STICKY
            }
            ACTION_HIDE_LIVE_OVERLAY_FOR_DEVICE_ACTION -> {
                if (appLiveConversationModeActive && !incomingCallActive) {
                    overlayExplicitlyDismissed = true
                    hideOverlayPanel()
                    Log.i(TAG, "UNIS/LIVE: hidden overlay for an app, music, or outgoing-call action")
                }
                return START_STICKY
            }
            ACTION_STOP_APP_LIVE_MODE -> {
                appLiveConversationModeActive = false
                appConversationModeActive = false
                liveConversationSentHome = false
                liveSceneCameraStartupPending = false
                liveSceneCameraFromLiveConversation = false
                stopLiveSceneCamera()
                if (!ensureOverlayForeground(
                        cameraActive = liveSceneCameraActive,
                        microphoneActive =
                            MicrophoneManager.getMode() != MicrophoneManager.MicMode.IDLE
                    )
                ) {
                    Log.e(TAG, "UNIS/LIVE: foreground service could not clear its Live microphone type")
                }
                sessionActive = false
                explicitOverlayRequestActive = false
                persistExplicitOverlaySession(false)
                handleMainActivityVisibility(MainActivity.isActiveInForeground())
                MainActivity.stopLiveConversationFromNotification()
                refreshForegroundNotification()
                return START_STICKY
            }
            ACTION_START_LIVE_SCENE_CAMERA -> {
                liveSceneCameraStartupPending = false
                liveSceneCameraFromLiveConversation =
                    intent?.getBooleanExtra(EXTRA_LIVE_CONVERSATION_CAMERA, false) == true
                if (!foregroundReady) {
                    val belongsToLiveConversation = liveSceneCameraFromLiveConversation
                    notifyLiveConversationCameraStartFailed()
                    if (!belongsToLiveConversation) {
                        showOverlayConversationCard(localizedCameraStartupFailed(cameraResponseLanguageTag()))
                    }
                    return START_STICKY
                }
                if (liveSceneCameraFromLiveConversation) {
                    liveSceneScanUiVisible = false
                }
                startLiveSceneCamera()
                if (liveSceneCameraFromLiveConversation) {
                    liveSceneStatus?.text = localizedLiveCameraStatus(cameraOn = liveSceneCameraActive)
                } else {
                    showOverlayPanel()
                    MainActivity.returnToOverlayAfterCameraForegroundStart()
                }
                return START_STICKY
            }
            ACTION_STOP_LIVE_SCENE_CAMERA -> {
                val stopLiveConversationCamera =
                    intent?.getBooleanExtra(EXTRA_LIVE_CONVERSATION_CAMERA, false) == true
                liveSceneCameraStartupPending = false
                stopLiveSceneCamera()
                if (stopLiveConversationCamera && !appConversationModeActive) {
                    sessionActive = false
                    explicitOverlayRequestActive = false
                    clearTaskCompletionOverlayDismissal()
                    persistExplicitOverlaySession(false)
                    handleMainActivityVisibility(MainActivity.isActiveInForeground())
                }
                return START_STICKY
            }
            ACTION_LIVE_SCENE_CAMERA_DENIED -> {
                liveSceneCameraStartupPending = false
                showOverlayConversationCard(localizedCameraPermissionDenied(cameraResponseLanguageTag()))
                return START_STICKY
            }
            ACTION_REQUEST_LIVE_SCENE_CAMERA -> {
                requestLiveSceneCameraStartup()
                return START_STICKY
            }
            ACTION_SCAN_LIVE_SCENE_NOW -> {
                liveSceneCameraFromLiveConversation = appConversationModeActive
                if (liveSceneCameraFromLiveConversation) {
                    liveSceneScanUiVisible = false
                    liveConversationPreview?.let(MainActivity::showLiveScenePreview)
                } else {
                    liveSceneScanUiVisible = true
                    showLiveScenePreviewCard("Identifying the object in view…")
                }
                liveSceneScanRequested.set(true)
                lastLiveSceneAnalysisAt = 0L
                if (!liveSceneCameraActive) {
                    Log.i(TAG, "UNIS/OVERLAY_CAMERA: scan requested while camera is stopped; restarting camera")
                    startLiveSceneCamera()
                }
                return START_STICKY
            }
        }

        if (intent?.action == ACTION_ANNOUNCE_WHATSAPP_INCOMING_CALL) {
            val callPrefs = getSharedPreferences("unis_prefs", Context.MODE_PRIVATE)
            if (callPrefs.getBoolean("whatsapp_call_detection_enabled", false) &&
                callPrefs.getBoolean("caller_announcements_enabled", false)
            ) {
                val caller = intent.getStringExtra(EXTRA_WHATSAPP_CALLER_NAME)
                    ?.trim()
                    .orEmpty()
                    .ifBlank { "Unknown caller" }
                val language = callPrefs.getString("language", "en").orEmpty()
                    .lowercase(Locale.ROOT)
                val announcement = when {
                    language.startsWith("hi") -> "व्हाट्सऐप पर $caller का कॉल आ रहा है।"
                    language.startsWith("te") -> "వాట్సాప్‌లో $caller నుండి కాల్ వస్తోంది."
                    else -> "Incoming WhatsApp call from $caller."
                }
                speakOverlayResponse(announcement, closeSessionAfterSpeech = false)
            }
            return START_STICKY
        }

        if (isRepeatedPowerButtonActivation(intent)) {
            if (overlayView?.parent == null || overlayView?.visibility != View.VISIBLE) {
                showOverlayPanel()
            }
            Log.i(TAG, "UNIS/OVERLAY: repeated power-button activation kept the active session and animation")
            return START_STICKY
        }

        if (intent?.getBooleanExtra("power_button_intro", false) == true &&
            intent.action != ACTION_INCOMING_CALL_EVENT
        ) {
            setPowerButtonOverlaySessionActive(true)
            explicitOverlayRequestActive = true
            getSharedPreferences("unis_prefs", Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_CALL_OVERLAY_DISMISSED, false)
                .apply()
            cancelWaterDropTaskCompletionOutro(resetIntroIfIdle = false)
            powerButtonDropMode = true
            powerButtonListeningEnabled = true
            powerButtonIntroPending = true
            powerButtonPromptMode = true
            pendingCommandAfterIntro = true
            stopWakeRecognizer()
        }
        if (intent?.getBooleanExtra("voice_assist_from_keyguard", false) == true) {
            setPowerButtonOverlaySessionActive(true)
            explicitOverlayRequestActive = true
            powerButtonOverlayFromKeyguard = true
        }

        if (intent?.action == ACTION_INCOMING_CALL_EVENT) {
            // Process incoming call events even if MainActivity is active
            // so the call listening works in all scenarios
            setPowerButtonOverlaySessionActive(false)
            val state = intent.getStringExtra(TelephonyManager.EXTRA_STATE)
            Log.i(TAG, "UNIS/CALL: INCOMING_CALL_EVENT_RECEIVED state=$state")
            if (state == TelephonyManager.EXTRA_STATE_RINGING) {
                if (intent.getBooleanExtra("reset_stale_call_lifecycle", false)) {
                    Log.w(TAG, "UNIS/CALL: resetting stale call lifecycle before processing a new ring")
                    if (incomingCallCallbackActive) {
                        dismissIncomingCallCallbackPanel()
                    }
                    getSharedPreferences("unis_prefs", Context.MODE_PRIVATE)
                        .edit()
                        .putBoolean("overlay_call_callback_active", false)
                        .apply()
                    clearStaleIncomingCallState("new_ring_after_stale_lifecycle")
                }
                if (incomingCallLifecycleActive) {
                    if (incomingCallActive && !incomingCallOverlayDismissed) {
                        val repeatedNumber = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER).orEmpty().trim()
                        if (repeatedNumber.isNotEmpty()) {
                            val repeatedPrefs = getSharedPreferences("unis_prefs", Context.MODE_PRIVATE)
                            val callAt = repeatedPrefs.getLong("incoming_at", 0L)
                            resolveIncomingCallerNameAsync(repeatedNumber, callAt, repeatedRing = true)
                        }
                        Log.i(TAG, "UNIS-CallVoice: duplicate RINGING event kept active")
                    } else {
                        Log.i(TAG, "UNIS/CALL: duplicate RINGING ignored until current lifecycle reaches IDLE")
                    }
                    return START_STICKY
                }
                cancelWaterDropTaskCompletionOutro()
                cancelIncomingCallListenerRestart()
                callListenerConsecutiveFailures = 0
                callListenerCircuitOpen = false
                useOnDeviceForNextRecognition = false
                incomingCallOverlayDismissed = false
                incomingCallLifecycleActive = true
                callerAnnouncementInFlight = false
                callerAnnouncementLookupFallback?.let(mainHandler::removeCallbacks)
                callerAnnouncementLookupFallback = null
                pendingUiReadyAction = null
                mainHandler.removeCallbacks(idleOverlayAutoHideRunnable)
                mainHandler.removeCallbacks(closeSessionRunnable)
                mainHandler.removeCallbacks(commandTimeoutRunnable)
                val callPrefs = getSharedPreferences("unis_prefs", Context.MODE_PRIVATE)
                val numberFromEvent = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER)
                    .orEmpty()
                    .trim()
                val number = numberFromEvent.ifBlank {
                    callPrefs.getString("incoming_number", "").orEmpty().trim()
                }
                
                // Inspect the current ringtone state without mutating it. The
                // announcement uses its own temporary TTS audio focus.
                val audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                if (audioManager != null) {
                    try {
                        Log.i(
                            TAG,
                            "UNIS/CALL_AUDIO: incoming ringer_mode=${audioManager.ringerMode}, " +
                                "ring_volume=${audioManager.getStreamVolume(AudioManager.STREAM_RING)}"
                        )
                    } catch (e: Exception) {
                        Log.w(TAG, "UNIS-CallVoice: Could not inspect ringtone state", e)
                    }
                }
                
                callPrefs
                    .edit()
                    .putString("incoming_number", number)
                    .putLong("incoming_at", System.currentTimeMillis())
                    .putBoolean("call_incoming", true)
                    .putBoolean("overlay_call_lifecycle_active", true)
                    .putBoolean("overlay_call_callback_active", false)
                    .putBoolean(KEY_CALL_OVERLAY_DISMISSED, false)
                    .putBoolean(KEY_EXPLICIT_OVERLAY_SESSION, false)
                    .apply()
                sessionActive = true
                incomingCallActive = true
                incomingCallCallbackActive = false
                musicOverlayActive = false
                // A ringing call owns the single floating window. Clear any
                // previously requested standby session so READY cannot remain
                // visible behind the call overlay or be restored during it.
                persistentOverlayRequested = false
                explicitOverlayRequestActive = false
                overlayExplicitlyDismissed = true
                callAnnouncementHandoffComplete = false

                // Incoming calls take exclusive microphone ownership. Stop the
                // centralized wake recognizer before the announcement begins.
                // The announcement itself is TTS-only; listening starts only
                // after TTS onDone().
                MicrophoneManager.stopListening("incoming_call_detected")
                wakeListening = false
                commandListening = false
                listening = false

                val prefs = callPrefs
                if (!prefs.getBoolean("incoming_call_overlay_enabled", false)) {
                    incomingCallActive = false
                    incomingCallOverlayDismissed = true
                    cancelIncomingCallListenerRestart()
                    sessionActive = false
                    callAnnouncementHandoffComplete = true
                    MicrophoneManager.stopListening("incoming_call_overlay_disabled")
                    Log.i(TAG, "UNIS-CallVoice: call panel disabled; retaining call lifecycle until IDLE")
                    hideOverlayPanel(removeWindow = false)
                    return START_STICKY
                }

                AssistantStateManager.updateState(AssistantState.INCOMING_CALL)
                Log.i(TAG, "UNIS-CallVoice: Incoming call detected, background listener paused")
                showOverlayPanel()
                // Resolve at the point the overlay is rendered as well as in the
                // phone-state receiver. This removes the receiver/service race
                // and makes the displayed and spoken caller identity identical.
                if (!prefs.getBoolean("caller_announcements_enabled", false)) {
                    callAnnouncementHandoffComplete = true
                    refreshOverlayWidget("UNIS", incomingCallText("", number), "CALL")
                    Log.i(TAG, "UNIS-CallVoice: caller announcement disabled; starting call listening without waiting for contact lookup")
                    startListeningFromOverlay()
                } else {
                    scheduleCallerAnnouncementLookupFallback(
                        callPrefs.getLong("incoming_at", 0L),
                        number
                    )
                }
                resolveIncomingCallerNameAsync(number, callPrefs.getLong("incoming_at", 0L))
            } else if (state == TelephonyManager.EXTRA_STATE_OFFHOOK) {
                // The call has been answered. No incoming-call command listener
                // should remain attached to the microphone.
                if (!callConfirmationActive) {
                    releaseAnnouncementAudioFocus()
                }
                MicrophoneManager.stopListening("call_offhook")
                wakeListening = false
                commandListening = false
                listening = false
                incomingCallActive = false
                getSharedPreferences("unis_prefs", Context.MODE_PRIVATE)
                    .edit()
                    .putBoolean(KEY_CALL_OVERLAY_DISMISSED, true)
                    .apply()
                cancelIncomingCallListenerRestart()
                mainHandler.removeCallbacks(commandTimeoutRunnable)
                commandRecognizerReady = false
                callAnnouncementHandoffComplete = true
                
                AssistantStateManager.updateState(AssistantState.CALL_ACTIVE)
                refreshOverlayWidget("UNIS", "Call active", "CALL")
                hideOverlayPanel(removeWindow = false, force = true)
            } else if (state == TelephonyManager.EXTRA_STATE_IDLE &&
                OverlayVisibilityPolicy.shouldFinalizeIncomingCall(
                    incomingCallLifecycleActive,
                    getSharedPreferences("unis_prefs", Context.MODE_PRIVATE)
                        .getBoolean("overlay_call_lifecycle_active", false)
                )) {
                    callAnnouncementGeneration++
                    callAnnouncementWatchdog?.let(mainHandler::removeCallbacks)
                    callAnnouncementWatchdog = null
                    Log.i(TAG, "UNIS-CallVoice: call ended or missed; closing the call overlay immediately")
                    finalizeIncomingCallLifecycle("call_idle")
            }
        }

        val explicitOverlayRequested =
            intent?.getBooleanExtra("show_overlay", false) == true ||
                intent?.getBooleanExtra("start_command", false) == true ||
                intent?.getBooleanExtra("external_voice", false) == true
        if (explicitOverlayRequested && intent?.action != ACTION_INCOMING_CALL_EVENT) {
            getSharedPreferences("unis_prefs", Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_CALL_OVERLAY_DISMISSED, false)
                .apply()
        }
        if (OverlayVisibilityPolicy.shouldDismissCallCallbackForExplicitOverlay(
                incomingCallActive,
                incomingCallCallbackActive,
                explicitOverlayRequested
            )
        ) {
            Log.i(TAG, "UNIS/OVERLAY: explicit activation dismissing the ended-call callback panel")
            dismissIncomingCallCallbackPanel()
        }

        if (intent?.hasExtra("main_activity_foreground") == true) {
            if (intent.hasExtra(EXTRA_LIVE_CONVERSATION_HOME_EXIT)) {
                liveConversationSentHome =
                    intent.getBooleanExtra(EXTRA_LIVE_CONVERSATION_HOME_EXIT, false) &&
                        appLiveConversationModeActive
            }
            handleMainActivityVisibility(
                intent.getBooleanExtra("main_activity_foreground", false)
            )
        }

        if (intent?.getBooleanExtra("show_overlay", false) == true) {
            if (powerButtonOverlaySessionActive) {
                clearTaskCompletionOverlayDismissal()
                getSharedPreferences("unis_prefs", Context.MODE_PRIVATE)
                    .edit()
                    .putBoolean(KEY_CALL_OVERLAY_DISMISSED, false)
                    .apply()
                explicitOverlayRequestActive = true
                overlayExplicitlyDismissed = false
                persistExplicitOverlaySession(true)
            }
        }

        if (serviceDestroyed) {
            return START_NOT_STICKY
        }

        if (!wakeEngineEnabled() &&
            intent?.getBooleanExtra("start_command", false) != true &&
            intent?.getBooleanExtra("external_voice", false) != true
        ) {
            stopWakeRecognizer()
            releaseWakeCpuLock()
        }

        if (ensureOverlayPermission() && (overlayView == null || overlayView?.parent == null)) {
            createOverlay()
        }

        if (intent?.getBooleanExtra("voice_permission_degraded", false) == true &&
            ensureOverlayPermission()
        ) {
            powerButtonIntroPending = true
            showOverlayPanel()
            refreshOverlayWidget("UNIS", "Microphone permission required", "READY")
            Log.w(TAG, "Voice interaction running in visual-only fallback mode")
        }

        if (!ensureOverlayPermission()) {
            Log.w(TAG, "Overlay start rejected: overlay permission not granted; keeping service alive without a floating view")
            return START_STICKY
        }

        when {

            intent?.getBooleanExtra(
                "start_command",
                false
            ) == true -> {

                powerButtonIntroPending = true
                explicitOverlayRequestActive = powerButtonOverlaySessionActive
                overlayExplicitlyDismissed = false
                powerButtonDropMode = true
                powerButtonListeningEnabled = true
                powerButtonPromptMode = true
                pendingCommandAfterIntro = true
                stopWakeRecognizer()
                activateSession()
                showOverlayPanel()
            }

            intent?.getBooleanExtra(
                "external_voice",
                false
            ) == true -> {

                powerButtonIntroPending = true
                pendingCommandAfterIntro = true
                explicitOverlayRequestActive = powerButtonOverlaySessionActive
                stopWakeRecognizer()
                activateSession()
            }

            intent?.getBooleanExtra(
                "show_overlay",
                false
            ) == true -> {
                showOverlayPanel()
            }
        }

        if (
            persistentOverlayRequested &&
            wakeEngineEnabled() &&
            !powerButtonIntroPending &&
            !powerButtonIntroVisible &&
            !pendingCommandAfterIntro &&
            !sessionActive &&
            !incomingCallActive &&
            !commandListening &&
            !wakeListening
        ) {
            mainHandler.postDelayed({
                if (!serviceDestroyed && persistentOverlayRequested && wakeEngineEnabled()) {
                    startWakeListening()
                }
            }, 350L)
        }

        return START_STICKY
    }

    private fun isRepeatedPowerButtonActivation(intent: Intent?): Boolean {
        if (intent?.getBooleanExtra("power_button_intro", false) != true ||
            intent.action == ACTION_INCOMING_CALL_EVENT ||
            incomingCallActive ||
            incomingCallLifecycleActive ||
            appConversationModeActive ||
            !sessionActive
        ) {
            return false
        }

        if (powerButtonIntroVisible ||
            (powerButtonIntroPending && pendingCommandAfterIntro)
        ) {
            return true
        }

        val microphoneListening =
            MicrophoneManager.getMode() == MicrophoneManager.MicMode.COMMAND_LISTENING
        val assistantWorking = AssistantStateManager.getState() in setOf(
            AssistantState.LISTENING,
            AssistantState.PROCESSING,
            AssistantState.EXECUTING,
            AssistantState.SPEAKING
        )
        return microphoneListening || assistantWorking
    }

    // ---------------------------------------------------------------------
    // DESTROY
    // ---------------------------------------------------------------------

    override fun onDestroy() {

        serviceDestroyed = true
        liveSceneCameraActive = false
        liveSceneAnalysisUseCase?.clearAnalyzer()
        try {
            liveSceneCameraProvider?.unbindAll()
        } catch (error: IllegalStateException) {
            Log.w(TAG, "CameraX resources were already released during service shutdown", error)
        }
        liveSceneAnalysisUseCase = null
        liveScenePreviewUseCase = null
        liveSceneCameraProvider = null
        if (lifecycleRegistry.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        }
        if (lifecycleRegistry.currentState != Lifecycle.State.DESTROYED) {
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        }
        liveSceneExecutor.shutdown()
        mainHandler.removeCallbacks(backgroundOverlayVisibilityRunnable)
        mainHandler.removeCallbacks(idleOverlayAutoHideRunnable)
        mainHandler.removeCallbacks(overlaySpeechCooldownListener)
        overlayListenerStartDeferredForSpeech = false
        assistantMessageStateResetRunnable?.let(mainHandler::removeCallbacks)
        assistantMessageStateResetRunnable = null
        assistantManager?.stop()
        assistantManager = null
        avatarMouthAnimator?.cancel()
        avatarMouthAnimator = null

        /*
         * FIRST:
         * hard microphone shutdown.
         */
        stopMicrophone(
            "service_destroyed"
        )

        releaseWakeCpuLock()

        mainHandler.removeCallbacks(
            closeSessionRunnable
        )
        mainHandler.removeCallbacks(waterDropNoInputRunnable)
        cancelIncomingCallListenerRestart()
        mainHandler.removeCallbacks(wakeRestartRunnable)
        mainHandler.removeCallbacks(commandTimeoutRunnable)
        overlayResponseHideRunnable?.let(mainHandler::removeCallbacks)
        overlayResponseHideRunnable = null
        callAnnouncementWatchdog?.let(mainHandler::removeCallbacks)
        callAnnouncementWatchdog = null
        callerAnnouncementLookupFallback?.let(mainHandler::removeCallbacks)
        callerAnnouncementLookupFallback = null
        callerAnnouncementInFlight = false
        callerLookupExecutor.shutdownNow()
        overlayMediaExecutor.shutdownNow()
        AssistantStateManager.removeListener(overlayStateListener)
        dismissOverlayRelatedImagesWindow()
        overlayRelatedImagesDialog = null

        longPressHandler.removeCallbacksAndMessages(
            null
        )

        try {

            overlayWebView?.let {

                try {
                    it.loadUrl("about:blank")
                } catch (_: Exception) {
                }

                try {
                    it.stopLoading()
                } catch (_: Exception) {
                }

                try {
                    it.onPause()
                } catch (_: Exception) {
                }

                try {
                    it.clearHistory()
                } catch (_: Exception) {
                }

                try {
                    (it.parent as? ViewGroup)
                        ?.removeView(it)
                } catch (_: Exception) {
                }

                try {
                    it.removeAllViews()
                } catch (_: Exception) {
                }

                try {
                    it.destroy()
                } catch (_: Exception) {
                }
            }

        } catch (e: Exception) {

            Log.w(
                TAG,
                "WebView destroy failed",
                e
            )
        }

        try {

            overlayResponseReceiver?.let {
                unregisterReceiver(it)
            }

        } catch (_: Exception) {
        }

        try {
            overlayAvatarSpeechReceiver?.let {
                unregisterReceiver(it)
            }
        } catch (_: Exception) {
        }

        try {

            accessibilityReceiver?.let {
                unregisterReceiver(it)
            }

        } catch (_: Exception) {
        }

        try {

            recognizedTextReceiver?.let {
                unregisterReceiver(it)
            }

        } catch (_: Exception) {
        }

        try {

            commandCompleteReceiver?.let {
                unregisterReceiver(it)
            }

        } catch (_: Exception) {
        }

        try {

            overlayWsReceiver?.let {
                unregisterReceiver(it)
            }

        } catch (_: Exception) {
        }

        try {

            overlayNavReceiver?.let {
                unregisterReceiver(it)
            }

        } catch (_: Exception) {
        }

        try {

            screenReceiver?.let {
                unregisterReceiver(it)
            }

        } catch (_: Exception) {
        }

        try {

            overlayView?.let {

                if (it.parent != null) {

                    windowManager
                        .removeViewImmediate(it)
                }
            }

        } catch (e: Exception) {

            Log.w(
                TAG,
                "Overlay removal failed",
                e
            )
        }

        overlayView = null
        overlayWebView = null
        destroyGeneralOverlayAvatarWebView()
        overlayIntroView = null

        try {
            overlayImagePreviewDialog?.dismiss()
            overlayImagePreviewDialog = null
            releaseAnnouncementAudioFocus()
            textToSpeech?.stop()
            textToSpeech?.shutdown()
        } catch (_: Exception) {
        }
        textToSpeech = null
        textToSpeechReady = false
        pendingCallAnnouncement = null

        getSharedPreferences("unis_prefs", Context.MODE_PRIVATE)
            .edit()
            .putBoolean("overlay_running", false)
            .apply()

        Log.i(
            TAG,
            "OverlayService destroyed"
        )

        stopForeground(true)

        super.onDestroy()
    }

    override fun onBind(
        intent: Intent?
    ): IBinder? {
        return null
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        // Do not restart microphone capture when the task is removed.
    }

    // ---------------------------------------------------------------------
    // DRAGGING
    // ---------------------------------------------------------------------

    inner class DragTouchListener : View.OnTouchListener {

        private var initialTouchX = 0f
        private var initialTouchY = 0f

        private val touchSlop =
            ViewConfiguration
                .get(this@OverlayService)
                .scaledTouchSlop

        private var longPressTriggered =
            false

        private var moved =
            false

        private val longPressAction =
            Runnable {

                if (!moved) {

                    longPressTriggered = true

                    /*
                     * Long press opens main app.
                     * Microphone MUST be OFF.
                     */
                    stopMicrophone(
                        "long_press"
                    )

                    openAppInterface()
                }
            }

        override fun onTouch(
            v: View,
            event: MotionEvent
        ): Boolean {

            when (event.action) {

                MotionEvent.ACTION_DOWN -> {

                    initialTouchX =
                        event.rawX

                    initialTouchY =
                        event.rawY

                    longPressTriggered = false
                    moved = false

                    longPressHandler
                        .postDelayed(
                            longPressAction,
                            650L
                        )

                    return true
                }

                MotionEvent.ACTION_MOVE -> {

                    val dx =
                        (
                            event.rawX -
                                initialTouchX
                            ).toInt()

                    val dy =
                        (
                            event.rawY -
                                initialTouchY
                            ).toInt()

                    if (
                        abs(dx) < touchSlop &&
                        abs(dy) < touchSlop
                    ) {
                        return true
                    }

                    moved = true

                    longPressHandler
                        .removeCallbacks(
                            longPressAction
                        )
                    return true
                }

                MotionEvent.ACTION_CANCEL -> {
                    longPressHandler
                        .removeCallbacks(
                            longPressAction
                        )
                    longPressTriggered = false
                    moved = false
                    return true
                }

                MotionEvent.ACTION_UP -> {

                    longPressHandler
                        .removeCallbacks(
                            longPressAction
                        )

                    val dx =
                        (
                            event.rawX -
                                initialTouchX
                            ).toInt()

                    val dy =
                        (
                            event.rawY -
                                initialTouchY
                            ).toInt()

                    if (
                        !longPressTriggered &&
                        abs(dx) < touchSlop &&
                        abs(dy) < touchSlop
                    ) {
                        if (appLiveConversationModeActive) {
                            Log.i(TAG, "UNIS/LIVE: overlay tapped; returning to the existing full-duplex session")
                            returnToLiveConversation()
                        } else if (powerButtonIntroVisible) {
                            revealPowerButtonOverlay()
                        } else if (powerButtonDropMode) {
                            mainHandler.removeCallbacks(waterDropNoInputRunnable)
                            powerButtonListeningEnabled = true
                            Log.i(TAG, "UNIS/OVERLAY: floating avatar tapped; starting command listening")
                            startListeningFromOverlay()
                        } else if (powerButtonPromptMode) {
                            togglePowerButtonPresentation()
                        } else {
                            toggleOverlayPanel(v, overlayView ?: v)
                        }

                        return true
                    }

                    return true
                }
            }

            return false
        }
    }

    // ---------------------------------------------------------------------
    // NOTIFICATION
    // ---------------------------------------------------------------------

    private fun buildNotification():
        Notification {

        val intent =
            Intent(
                this,
                Class.forName(
                    "com.unis.assistant.MainActivity"
                )
            )

        intent.addFlags(
            Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
        )

        val pi =
            PendingIntent.getActivity(
                this,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or
                    PendingIntent.FLAG_IMMUTABLE
            )

        val liveModeActive = appLiveConversationModeActive
        val notification = NotificationCompat
            .Builder(
                this,
                CHANNEL_ID
            )
            .setContentTitle(
                if (liveModeActive) "UNIS Live" else "UNIS Overlay"
            )
            .setContentText(
                if (liveModeActive) {
                    "Listening for your commands in the background"
                } else {
                    "UNIS assistant is running"
                }
            )
            .setSmallIcon(
                android.R.drawable.ic_dialog_info
            )
            .setContentIntent(pi)
            .setOngoing(true)
        if (liveModeActive) {
            val stopIntent = Intent(this, OverlayService::class.java)
                .setAction(ACTION_STOP_APP_LIVE_MODE)
            val stopPendingIntent = PendingIntent.getService(
                this,
                STOP_LIVE_NOTIFICATION_REQUEST,
                stopIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            notification.addAction(
                android.R.drawable.ic_media_pause,
                "Stop Live",
                stopPendingIntent
            )
        }
        return notification.build()
    }

    private fun refreshForegroundNotification() {
        if (!foregroundServiceStarted) return
        try {
            val notificationManager =
                getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            notificationManager.notify(FOREGROUND_ID, buildNotification())
        } catch (error: RuntimeException) {
            Log.e(TAG, "Unable to refresh the Live foreground notification", error)
        }
    }

    private fun createNotificationChannel() {

        if (
            Build.VERSION.SDK_INT >=
            Build.VERSION_CODES.O
        ) {

            val nm =
                getSystemService(
                    NOTIFICATION_SERVICE
                ) as NotificationManager

            val channel =
                NotificationChannel(
                    CHANNEL_ID,
                    "UNIS Overlay",
                    NotificationManager.IMPORTANCE_LOW
                )

            nm.createNotificationChannel(
                channel
            )
        }
    }

    companion object {
        const val ACTION_REQUEST_LIVE_SCENE_CAMERA = "com.unis.ACTION_REQUEST_LIVE_SCENE_CAMERA"
        const val ACTION_START_LIVE_SCENE_CAMERA = "com.unis.ACTION_START_LIVE_SCENE_CAMERA"
        const val ACTION_SCAN_LIVE_SCENE_NOW = "com.unis.ACTION_SCAN_LIVE_SCENE_NOW"
        const val ACTION_STOP_LIVE_SCENE_CAMERA = "com.unis.ACTION_STOP_LIVE_SCENE_CAMERA"
        const val ACTION_LIVE_SCENE_CAMERA_DENIED = "com.unis.ACTION_LIVE_SCENE_CAMERA_DENIED"
        const val ACTION_SET_APP_CONVERSATION_MODE = "com.unis.ACTION_SET_APP_CONVERSATION_MODE"
        const val ACTION_STOP_APP_LIVE_MODE = "com.unis.ACTION_STOP_APP_LIVE_MODE"
        const val ACTION_EXECUTE_LIVE_APP_COMMAND = "com.unis.ACTION_EXECUTE_LIVE_APP_COMMAND"
        const val ACTION_HIDE_LIVE_OVERLAY_FOR_DEVICE_ACTION =
            "com.unis.ACTION_HIDE_LIVE_OVERLAY_FOR_DEVICE_ACTION"
        const val EXTRA_APP_CONVERSATION_MODE_ACTIVE = "app_conversation_mode_active"
        const val EXTRA_APP_LIVE_MODE_ACTIVE = "app_live_mode_active"
        const val EXTRA_LIVE_CONVERSATION_HOME_EXIT = "live_conversation_home_exit"
        const val EXTRA_LIVE_APP_COMMAND = "live_app_command"
        private const val STOP_LIVE_NOTIFICATION_REQUEST = 2207
        const val EXTRA_LIVE_CONVERSATION_CAMERA = "live_conversation_camera"
        private const val LIVE_SCENE_ANALYSIS_INTERVAL_MS = 4_000L
        const val ACTION_INCOMING_CALL_EVENT =
            "com.unis.ACTION_INCOMING_CALL_EVENT"
        const val ACTION_ANNOUNCE_WHATSAPP_INCOMING_CALL =
            "com.unis.action.ANNOUNCE_WHATSAPP_INCOMING_CALL"
        const val EXTRA_WHATSAPP_CALLER_NAME = "whatsapp_caller_name"
        const val ACTION_OVERLAY_RESPONSE_UPDATED = "com.unis.ACTION_OVERLAY_RESPONSE_UPDATED"
        const val EXTRA_OVERLAY_RESPONSE_TEXT = "overlay_response_text"
        const val EXTRA_OVERLAY_RESPONSE_PROGRESS = "overlay_response_progress"
        const val ACTION_OVERLAY_AVATAR_SPEECH = "com.unis.ACTION_OVERLAY_AVATAR_SPEECH"
        const val EXTRA_OVERLAY_AVATAR_SPEECH_SCRIPT = "overlay_avatar_speech_script"
        const val EXTRA_OVERLAY_AVATAR_SPEECH_STATE = "overlay_avatar_speech_state"
        private const val KEY_EXPLICIT_OVERLAY_SESSION = "overlay.explicit_session_active"
        private const val KEY_POWER_BUTTON_OVERLAY_SESSION = "overlay.power_button_session_active"
        private const val KEY_TASK_COMPLETION_OVERLAY_DISMISSED =
            "overlay.task_completion_dismissed"
        private const val KEY_CALL_OVERLAY_DISMISSED =
            IncomingCallReceiver.PREF_CALL_OVERLAY_DISMISSED
        private const val OVERLAY_IMAGE_SEARCH_CLOSE_TIMEOUT_MS = 17_000L
        private const val MAX_EXPLICIT_OVERLAY_FOREGROUND_RETRIES = 12
        private const val EXPLICIT_OVERLAY_FOREGROUND_RETRY_DELAY_MS = 100L
        private const val OVERLAY_SPEECH_RECOGNITION_COOLDOWN_MS = 1000L
        private const val OVERLAY_SPEECH_RECOGNITION_COOLDOWN_POLL_MS = 200L

        const val CHANNEL_ID =
            "unis_overlay_channel"

        const val FOREGROUND_ID =
            1001

        const val ACTION_REFRESH_NAV_WIDGET =
            "com.unis.ACTION_REFRESH_NAV_WIDGET"

        fun refreshWidget(
            context: Context,
            title: String,
            subtitle: String,
            state: String = "READY"
        ) {

            val intent =
                Intent(
                    ACTION_REFRESH_NAV_WIDGET
                )
                    .setPackage(
                        context.packageName
                    )

            intent.putExtra(
                "title",
                title
            )

            intent.putExtra(
                "subtitle",
                subtitle
            )

            intent.putExtra(
                "state",
                state
            )

            context.sendBroadcast(
                intent
            )
        }
    }
}

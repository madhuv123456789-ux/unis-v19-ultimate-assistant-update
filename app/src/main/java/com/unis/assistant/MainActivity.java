package com.unis.assistant;

import android.annotation.SuppressLint;
import android.Manifest;

import android.app.*;

import android.app.role.RoleManager;

import android.content.*;

import android.content.pm.PackageManager;

import android.provider.ContactsContract;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.media.MediaMetadataRetriever;
import android.media.AudioManager;
import android.media.AudioFocusRequest;
import android.os.PowerManager;

import android.telecom.TelecomManager;

import android.telephony.TelephonyManager;
import android.telephony.PhoneNumberUtils;

import android.view.KeyEvent;

import android.net.Uri;
import androidx.core.content.FileProvider;
import androidx.webkit.WebViewAssetLoader;
import androidx.camera.view.PreviewView;
import android.net.wifi.WifiManager;
import android.view.Gravity;
import android.view.View;
import android.view.MotionEvent;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.view.WindowManager;

import android.os.*;

import android.provider.Settings;

import android.speech.*;

import android.speech.tts.TextToSpeech;

import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;

import com.unis.assistant.tts.TtsVoiceManager;
import com.unis.assistant.tts.TtsVoiceModel;

import android.webkit.*;

import android.database.Cursor;
import android.provider.OpenableColumns;

import android.database.sqlite.SQLiteDatabase;

import android.database.sqlite.SQLiteOpenHelper;

import android.widget.Toast;

import android.util.Log;

import androidx.core.app.ActivityCompat;

import androidx.core.content.ContextCompat;

import java.io.*;
import java.util.zip.GZIPOutputStream;

import java.lang.ref.WeakReference;

import java.net.*;

import java.nio.charset.StandardCharsets;

import java.security.Key;

import java.security.KeyStore;

import java.security.SecureRandom;


import java.text.SimpleDateFormat;
import java.text.DateFormatSymbols;

import java.util.*;

import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import java.util.regex.*;

import javax.crypto.Cipher;

import javax.crypto.KeyGenerator;

import javax.crypto.SecretKey;

import javax.crypto.spec.GCMParameterSpec;

import javax.net.ssl.HttpsURLConnection;

import android.security.keystore.KeyGenParameterSpec;

import android.security.keystore.KeyProperties;

import org.json.*;



public class MainActivity extends Activity implements TextToSpeech.OnInitListener {

    private static final String TAG="UNIS-MainActivity";

    private static final int REQ_AUDIO=10, REQ_NOTIF=11, REQ_CALL=12, REQ_CONTACTS=13, REQ_SMS=14, REQ_CALL_LOG=15, REQ_ANSWER=16, REQ_ASSISTANT_ROLE=17, REQ_BLUETOOTH=18, REQ_MEDIA=19, REQ_SCAN_CAMERA=20, REQ_CAMERA_PERMISSION=21, REQ_CALLER_ID=22, REQ_TEXT_DOCUMENT=23, REQ_TTS_VOICE_DATA=24, REQ_VOIP_AVAILABILITY=25;
    private boolean pendingVoipAvailabilityEnable;

    private static final String PREFS="unis_prefs";
    private static final int MAX_LOCAL_DOCUMENT_BYTES = 48 * 1024;

    private static final String KEY_LANGUAGE_GENDER_MAP = "tts_voice_gender_by_language_v1";

    private static final String KEY_APP_LIST_INITIALIZED="app_list_initialized";

    private static final Object PACKAGE_QUEUE_LOCK = new Object();

    private static final String KEY_APP_LIST="installed_apps_v1";

    private static WeakReference<MainActivity> activeActivity=new WeakReference<>(null);

    private static final String KEY_ALIAS="unis_smartthings_key_v2";

    private static final String SECURE_PREFS="unis_secure_blob_v2";

    private static final long OAUTH_STATE_TTL=5*60*1000L;

    private static final long REMINDER_MIN_DELAY=1000L;

    private static final long REMINDER_MAX_DELAY=365L*24*60*60*1000L;



    private WebView web;
    private FrameLayout liveCameraPreviewHost;
    private PreviewView liveCameraPreviewView;
    private volatile boolean webPageReady = false;
    private volatile String pendingNativeVoiceStateCall;
    private BluetoothLeRemote bluetoothLeRemote;
    private BluetoothHidMouseRemote bluetoothHidMouseRemote;
    private volatile AndroidTvRemoteClient androidTvRemoteClient;
    private volatile boolean bluetoothRemoteVoiceContext;

    private PermissionManager permissionManager;

    // DELEGATED: Microphone management now through MicrophoneManager
    // private SpeechRecognizer recognizer; - REMOVED, delegates to MicrophoneManager.INSTANCE
    private long microphoneManagerGeneration = -1L;  // Track generation from MicrophoneManager
    private AudioFocusRequest activityAudioFocusRequest;
    private Integer callResponsePreviousMusicVolume;
    private String pendingPhoneCallNumber;
    private String pendingPhoneCallLabel;

    private TextToSpeech tts;
    private Uri scanOutputUri;
    private boolean scanCameraForChat;

    private TtsVoiceManager ttsVoiceManager;

    private boolean ttsReady=false, continuous=false, passive=false, restarting=false, destroyed=false, foreground=true;
    // When true, a special trigger (power button) requested immediate listening; scoped to one startVoice() call.
    private volatile boolean powerButtonTriggered = false;
    private volatile boolean developerVerificationActive = false;
    private volatile boolean pendingLiveModeStart = false;
    private volatile boolean pendingManualVoiceStart = false;
    private volatile LiveAudioSession liveAudioSession;
    private volatile long liveAudioSessionGeneration = 0L;
    private Runnable liveImagePlaybackTimeout;
    // Reopen one-shot listening after the assistant finishes the reply that followed a quick avatar tap.
    private volatile boolean listenAfterTts = false;
    private volatile boolean chatModeSilent = false;
    private volatile boolean avatarConversationMode = true;
    private boolean overlayOnlyLaunch = false;
    private boolean powerButtonOverlayLaunchPending = false;
    private boolean overlayCommandProxy = false;

    private volatile boolean appListInitializing=false;

    // Local UI state for MainActivity (separate from microphone ownership)
    private enum VoiceState { IDLE, WAKE_DETECTED, LISTENING, PROCESSING, SPEAKING, LIVE_LISTENING, ERROR, STOPPED }

    private enum TtsState { TTS_IDLE, TTS_INITIALIZING, TTS_SPEAKING, TTS_FINISHED, TTS_ERROR }

    private volatile VoiceState voiceState=VoiceState.IDLE;

    private volatile TtsState ttsState=TtsState.TTS_INITIALIZING;

    private long ttsGeneration=0;
    private volatile String activeOverlaySpeechText="";
    private String ttsAudioUtteranceId;
    private int ttsAudioSampleRate;
    private int ttsAudioChannelCount;
    private int ttsAudioBytesPerSample;
    private long ttsAudioByteCount;

    private boolean temporarySpeechProfilePrepared = false;
    private long temporarySpeechProfileGeneration = -1L;

    private static final String[] SUPPORTED_ASSISTANT_LANGUAGES = {
        "auto", "en-US", "hi-IN", "ta-IN", "te-IN"
    };
    private static final String KEY_MULTILINGUAL_RECOGNITION_DEFAULT_V1 =
            "multilingual_recognition_default_v1";

    private static String supportedAssistantLanguage(String value) {
        if (value == null) return null;
        String requested = value.trim().replace('_', '-');
        if (requested.equalsIgnoreCase("en")) requested = "en-US";
        if (requested.equalsIgnoreCase("hi")) requested = "hi-IN";
        if (requested.equalsIgnoreCase("te")) requested = "te-IN";
        if (requested.equalsIgnoreCase("ta")) requested = "ta-IN";
        for (String supported : SUPPORTED_ASSISTANT_LANGUAGES) {
            if (supported.equalsIgnoreCase(requested)) return supported;
        }
        return null;
    }

    private void notifyOverlayAvatarSpeech(String script, String state){
        try{
            Intent update = new Intent(OverlayService.ACTION_OVERLAY_AVATAR_SPEECH)
                    .setPackage(getPackageName())
                    .putExtra(OverlayService.EXTRA_OVERLAY_AVATAR_SPEECH_SCRIPT, script);
            if (state != null) {
                update.putExtra(OverlayService.EXTRA_OVERLAY_AVATAR_SPEECH_STATE, state);
            }
            sendBroadcast(update);
        }catch(Exception e){
            Log.w(TAG, "Could not synchronize assistant speech with floating avatars", e);
        }
    }

    private void stopLiveConversation() {
        if (prefs != null) prefs.edit().putBoolean("quick_tile_live_mode", false).apply();
        refreshQuickSettingsTile();
        stopVoice();
        liveConversationCameraPermissionChecked = false;
        pendingLiveConversationCameraPermission = false;
        pendingLiveCameraScanPermission = false;
        stopLiveConversationCamera();
        setAppConversationOverlayMode(false, false);
        js("window.onNativeLiveModeStopped && window.onNativeLiveModeStopped()");
    }

    public static void stopLiveConversationFromNotification() {
        MainActivity activity = activeActivity.get();
        if (activity == null) return;
        activity.runOnUiThread(() -> {
            if (activity.destroyed) return;
            activity.stopLiveConversation();
        });
    }

    private boolean isLiveConversationBackgroundActive() {
        return appConversationOverlayModeActive || (continuous && liveConversationCameraStarted);
    }

    private void setAppConversationOverlayMode(boolean active, boolean liveMode) {
        appConversationOverlayModeActive = active;
        appLiveConversationOverlayModeActive = active && liveMode;
        Intent modeIntent = new Intent(this, OverlayService.class)
                .setAction(OverlayService.ACTION_SET_APP_CONVERSATION_MODE)
                .putExtra(OverlayService.EXTRA_APP_CONVERSATION_MODE_ACTIVE, active)
                .putExtra(OverlayService.EXTRA_APP_LIVE_MODE_ACTIVE, active && liveMode);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(modeIntent);
            } else {
                startService(modeIntent);
            }
        } catch (RuntimeException error) {
            Log.w(TAG, "Could not synchronize conversation overlay visibility", error);
        }
    }

    private Map<String, Integer> readLanguageGenderMap() {
        Map<String, Integer> result = new HashMap<>();
        if (prefs == null) return result;
        String raw = prefs.getString(KEY_LANGUAGE_GENDER_MAP, null);
        if (raw == null || raw.trim().isEmpty()) return result;
        try {
            JSONObject json = new JSONObject(raw);
            Iterator<String> keys = json.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                int value = TtsVoiceModel.normalizeGender(json.optInt(key, 1));
                result.put(TtsVoiceModel.canonicalLanguageKey(key), value);
            }
        } catch (Exception ignored) {
            return result;
        }
        return result;
    }

    private void persistLanguageGenderMap(Map<String, Integer> map) {
        if (prefs == null) return;
        JSONObject json = new JSONObject();
        try {
            for (Map.Entry<String, Integer> entry : map.entrySet()) {
                json.put(entry.getKey(), TtsVoiceModel.normalizeGender(entry.getValue()));
            }
            prefs.edit().putString(KEY_LANGUAGE_GENDER_MAP, json.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    private Bitmap decodeSampledBitmapFromUri(Uri uri, int maxDimension) throws IOException {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try(InputStream input = getContentResolver().openInputStream(uri)) {
            if(input == null) throw new IOException("image input is unavailable");
            BitmapFactory.decodeStream(input, null, bounds);
        }
        if(bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw new IOException("image dimensions are unavailable");
        }

        int sampleSize = 1;
        while(Math.max(bounds.outWidth / sampleSize, bounds.outHeight / sampleSize) > maxDimension) {
            sampleSize *= 2;
        }
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = sampleSize;
        Bitmap bitmap;
        try(InputStream input = getContentResolver().openInputStream(uri)) {
            bitmap = input == null ? null : BitmapFactory.decodeStream(input, null, options);
            if(bitmap == null) throw new IOException("image could not be decoded");
        }
        int orientation = ExifInterface.ORIENTATION_NORMAL;
        try(InputStream input = getContentResolver().openInputStream(uri)) {
            if (input == null) throw new IOException("image orientation metadata is unavailable");
            orientation = new ExifInterface(input).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL);
        } catch (IOException error) {
            Log.w(TAG, "Could not read selected-photo orientation; using its stored orientation", error);
        }
        Matrix transform = new Matrix();
        switch (orientation) {
            case ExifInterface.ORIENTATION_FLIP_HORIZONTAL:
                transform.setScale(-1f, 1f);
                break;
            case ExifInterface.ORIENTATION_ROTATE_180:
                transform.setRotate(180f);
                break;
            case ExifInterface.ORIENTATION_FLIP_VERTICAL:
                transform.setScale(1f, -1f);
                break;
            case ExifInterface.ORIENTATION_TRANSPOSE:
                transform.setRotate(90f);
                transform.postScale(-1f, 1f);
                break;
            case ExifInterface.ORIENTATION_ROTATE_90:
                transform.setRotate(90f);
                break;
            case ExifInterface.ORIENTATION_TRANSVERSE:
                transform.setRotate(-90f);
                transform.postScale(-1f, 1f);
                break;
            case ExifInterface.ORIENTATION_ROTATE_270:
                transform.setRotate(-90f);
                break;
            default:
                return bitmap;
        }
        try {
            Bitmap oriented = Bitmap.createBitmap(
                    bitmap, 0, 0, bitmap.getWidth(), bitmap.getHeight(), transform, true);
            if (oriented != bitmap) bitmap.recycle();
            return oriented;
        } catch (RuntimeException error) {
            bitmap.recycle();
            throw new IOException("Image orientation could not be applied.", error);
        }
    }

    private int resolveGenderForCurrentLanguagePreference(String currentLanguage, int fallbackGender) {
        return TtsVoiceModel.resolveGenderForLanguage(currentLanguage, fallbackGender, readLanguageGenderMap());
    }

    private void persistVoiceGenderForCurrentLanguage(int selectedGender) {
        if (prefs == null) return;
        gender = TtsVoiceModel.normalizeGender(selectedGender);
        prefs.edit().putInt("gender", gender).apply();
        Map<String, Integer> updated = readLanguageGenderMap();
        updated.put(TtsVoiceModel.canonicalLanguageKey(language), gender);
        persistLanguageGenderMap(updated);
    }

    private void refreshVoiceProfileUi() {
        String uiGender = gender == 2 ? "MALE" : gender == 0 ? "AUTO" : "FEMALE";
        js("setNativeGender(" + JSONObject.quote(uiGender)
                + ");refreshTtsVoiceStatus&&refreshTtsVoiceStatus()");
    }

    private String language="auto";
    private final ThreadLocal<String> commandLanguageContext = new ThreadLocal<>();

    private volatile boolean webSearchEnabled=true;

    private final Object chatRequestLock = new Object();
    private volatile boolean chatRequestInFlight = false;
    private volatile String activeChatRequestId = "";
    private final java.util.ArrayDeque<PendingChatRequest> pendingChatRequests = new java.util.ArrayDeque<>();

    private static final class PendingChatRequest {
        final String message;
        final boolean webSearch;
        final String language;

        PendingChatRequest(String message, boolean webSearch, String language) {
            this.message = message;
            this.webSearch = webSearch;
            this.language = language;
        }
    }
    private volatile String activeChatTraceRequestId = "";

    private int gender=1; // default to FEMALE (1)

    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private final ExecutorService imageSearchIo=Executors.newFixedThreadPool(3);
    private final ExecutorService imagePreviewIo=Executors.newFixedThreadPool(4);
    private final ExecutorService videoGenerationIo=Executors.newSingleThreadExecutor();
    private final ExecutorService voiceIntentExecutor=Executors.newSingleThreadExecutor();
    private final ExecutorService contactLookupExecutor=Executors.newSingleThreadExecutor();
    private final AtomicBoolean voiceIntentRequestInFlight=new AtomicBoolean(false);
    private final AtomicLong voiceIntentRequestGeneration=new AtomicLong();

    private SharedPreferences prefs, secureBlobPrefs;

    private final SecureRandom random=new SecureRandom();

    // Touch blocker overlay view used to disable touch when requested from the web UI
    private View touchBlocker = null;

    // Simple flag to remember touch state
    private volatile boolean touchDisabled = false;

    private final Handler mainHandler=new Handler(Looper.getMainLooper());
    private long lastAudioLevelAt=0L;
    private String lastRoutedCommand="";
    private android.content.BroadcastReceiver hotwordReceiver = null;
    private android.content.BroadcastReceiver recognizedTextReceiver = null;
    private static final long APP_RECOGNITION_TIMEOUT_MS = 20000L;
    private static final long APP_SPEECH_TIMEOUT_MS = 30000L;
    private static final long APP_RESULTS_TIMEOUT_MS = 8000L;
    private int oneShotNoSpeechRetriesRemaining = 0;
    private volatile String activeRecognitionPartial = "";
    private volatile String activeRecognitionDetectedLanguage = null;
    private boolean pendingOverlayLiveCameraStart = false;
    private boolean pendingLiveConversationCameraPermission = false;
    private boolean pendingLiveCameraScanPermission = false;
    private boolean liveConversationCameraPermissionChecked = false;
    private boolean liveConversationCameraStarted = false;
    private boolean liveModeReadyNotified = false;
    private volatile boolean appConversationOverlayModeActive = false;
    private volatile boolean appLiveConversationOverlayModeActive = false;
    private boolean userRequestedHomeExit = false;
    private volatile boolean pendingLiveNotificationPermission = false;
    private volatile String currentLiveSceneDescription = "";
    private volatile int currentLiveSceneWidth = 0;
    private volatile int currentLiveSceneHeight = 0;
    private static final long POST_TTS_LISTEN_DELAY_MS = 1000L;
    private static final long CHAT_REQUEST_DEADLINE_MS = BackendRetryPolicy.ONLINE_RESPONSE_DEADLINE_MS;
    private final Runnable appRecognitionTimeout = () -> {
        if (microphoneManagerGeneration < 0 || destroyed) return;
        String partial = activeRecognitionPartial.trim();
        Log.w(TAG, "UNIS/MIC: app recognition timeout; releasing stuck listening session");
        stopManagedRecognition("MainActivity_timeout");
        if (!partial.isEmpty()) {
            activeRecognitionPartial = "";
            setVoiceState(VoiceState.PROCESSING);
            Log.i(TAG, "UNIS/MIC: processing partial recognition after final-result timeout");
            runCommand(partial, activeRecognitionDetectedLanguage);
            return;
        }
        if (continuous || passive) {
            setVoiceState(VoiceState.IDLE);
            scheduleVoiceRestart();
        } else {
            setVoiceState(VoiceState.ERROR);
            speak("Speech recognition timed out. Please tap the microphone and try again.");
        }
    };

    private long lastRoutedCommandAt=0L;

    private long voiceEpoch=0;

    private final ArrayList<String> history=new ArrayList<>();

    private final ArrayList<JSONObject> dialogue=new ArrayList<>();
    private final Object dialogueLock=new Object();

    private final ArrayList<String> memories=new ArrayList<>();

    private final Map<String,JSONObject> devices=new HashMap<>();

    private final Map<String,AppEntry> installedApps=new TreeMap<>();

    private NotesDb notesDb;

    private String chatSessionId="";

    private volatile boolean incomingCallDecisionActive = false;
    private volatile boolean resumeCallListeningAfterTts = false;
    private volatile boolean callAnnouncementAwaitingListening = false;
    private volatile String pendingCallAnnouncementText = null;
    private String pendingCallAction = null;
    private static final long INCOMING_CALL_DECISION_TIMEOUT_MS = 5000L;
    private static final long INCOMING_CALL_ANNOUNCEMENT_HANDOFF_TIMEOUT_MS = 8000L;
    private int lastPhoneState = TelephonyManager.CALL_STATE_IDLE;
    private android.content.BroadcastReceiver phoneStateReceiver = null;
    private final Runnable incomingCallAnnouncementHandoffTimeout = () -> {
        if (!incomingCallDecisionActive || !callAnnouncementAwaitingListening) return;
        Log.w(TAG, "CALL_ASSIST: Caller announcement did not finish; starting call listening");
        pendingCallAnnouncementText = null;
        beginIncomingCallCommandListening();
    };
    private final Runnable incomingCallDecisionTimeout = new Runnable() {
        @Override public void run() {
            if (!incomingCallDecisionActive) return;
            incomingCallDecisionActive = false;
            mainHandler.post(() -> {
                String decision = prefs.getBoolean("caller_decision_enabled", false)
                    ? localizedResponse(
                        "Sorry. Please say answer, accept, or pick up to answer. Say reject, decline, hang up, or end call to end it.",
                        "क्षमा करें। जवाब देने के लिए उठाओ या स्वीकार करो कहें। अस्वीकार करने के लिए कॉल काटो या अस्वीकार करो कहें।",
                        "క్షమించండి. కాల్ ఎత్తడానికి ఎత్తు లేదా స్వీకరించు అని చెప్పండి. తిరస్కరించడానికి కట్ చేయి లేదా తిరస్కరించు అని చెప్పండి.",
                        "மன்னிக்கவும். ஏற்க எடு அல்லது ஏற்றுக்கொள் என்றும், நிராகரிக்க கால் கட் பண்ணு அல்லது நிராகரி என்றும் சொல்லுங்கள்."
                    )
                    : localizedResponse(
                        "Sorry. Please answer or end the call.",
                        "மன்னிக்கவும். அழைப்பை ஏற்கவும் அல்லது நிராகரிக்கவும்.",
                        "క్షమించండి. కాల్ ఎత్తండి లేదా తిరస్కరించండి.",
                        "மன்னிக்கவும். அழைப்பை ஏற்கவும் அல்லது நிராகரிக்கவும்."
                    );
                speak(decision);
                refreshOverlayWidget("UNIS", "Call waiting", "RINGING");
                AssistantStateManager.updateState(AssistantState.CALL_LISTENING);
            });
        }
    };

    private String pendingDangerousSmartCommand="";

    private long pendingDangerousSmartCommandAt=0L;

    private static final long DANGEROUS_CONFIRM_TTL=30_000L;

    private static final String DEFAULT_BACKEND_URL = BuildConfig.BACKEND_BASE_URL;
    private static final String SERVER_CONFIG_LOCKED_KEY = "server_config_locked";
    private static final String SERVER_STAGE_URL_KEY = "server_stage_backend_url";
    private static final String SERVER_STAGE_TOKEN_KEY = "server_stage_backend_token";
    private static final String SMART_SWITCH_ONLINE_KEY = "smart_switch_online";
    private static final String SMART_SWITCH_LAST_SIGNAL_LOSS_KEY = "smart_switch_last_signal_loss";
    private static final String SMART_SWITCH_MESSAGE_KEY = "smart_switch_message";
    private static final long SMART_SWITCH_RECHECK_INTERVAL_MS = 30_000L;
    private volatile boolean backendOnline = false;
    private volatile boolean backendReachable = false;
    private volatile boolean backendProbeScheduled = false;
    private volatile boolean smartSwitchChecking = true;
    private volatile String smartSwitchMessage = "Checking internet and online services";
    private volatile long smartSwitchLastSignalLossAt = 0L;
    private final Runnable smartSwitchHealthCheck = () -> {
        if (destroyed || !backendAccessEnabled() || !hasValidatedInternet()) return;
        setSmartSwitchChecking("Checking online services; local features remain available");
        scheduleBackendConnectivityProbe(true);
    };
    private android.net.ConnectivityManager connectivityManager;
    private final android.net.ConnectivityManager.NetworkCallback backendNetworkCallback =
            new android.net.ConnectivityManager.NetworkCallback() {
                @Override public void onAvailable(android.net.Network network) {
                    setSmartSwitchChecking("Internet available; checking online services");
                    scheduleBackendConnectivityProbe(true);
                }

                @Override public void onCapabilitiesChanged(
                        android.net.Network network,
                        android.net.NetworkCapabilities capabilities) {
                    if (capabilities.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED)) {
                        setSmartSwitchChecking("Internet available; checking online services");
                        scheduleBackendConnectivityProbe(true);
                    } else if (network.equals(connectivityManager == null ? null : connectivityManager.getActiveNetwork())) {
                        backendReachable = false;
                        setSmartSwitchState(false, "Internet signal lost; local features remain active");
                    }
                }

                @Override public void onLost(android.net.Network network) {
                    mainHandler.postDelayed(() -> {
                        if (destroyed || connectivityManager == null) return;
                        if (!hasValidatedInternet()) {
                            backendReachable = false;
                            setSmartSwitchState(false, "Internet signal lost; local features remain active");
                        } else {
                            scheduleBackendConnectivityProbe(true);
                        }
                    }, 250L);
                }
            };

    private boolean serverConfigLocked(){
        return prefs != null && prefs.getBoolean(SERVER_CONFIG_LOCKED_KEY, false);
    }

    private String trimBackendUrl(String value) {
        return SecureServerConfig.trimBackendUrl(value);
    }

    private String stagedBackendUrl(){
        String staged = prefs.getString(SERVER_STAGE_URL_KEY, "").trim();
        if (staged.isEmpty()) {
            return "";
        }
        if (isBackendUrl(staged)) {
            return staged;
        }
        prefs.edit().remove(SERVER_STAGE_URL_KEY).apply();
        return "";
    }

    private String stagedBackendToken(){
        String staged = secureGet(SERVER_STAGE_TOKEN_KEY, "").trim();
        return staged == null ? "" : staged;
    }

    private String backendToken(){
        if (temporaryBackendToken != null && !temporaryBackendToken.isEmpty()) return temporaryBackendToken;
        if (serverConfigLocked()) return BuildConfig.APP_CLIENT_TOKEN;
        String staged = stagedBackendToken();
        return staged.isEmpty() ? BuildConfig.APP_CLIENT_TOKEN : staged;
    }

    private boolean offlineAssistantMode(){
        return !hasValidatedInternet();
    }

    private boolean strictLocalSpeechMode(){
        return !hasValidatedInternet() &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                SpeechRecognizer.isOnDeviceRecognitionAvailable(this);
    }

    private void requestOfflineSpeechModelDownload(){
        if(Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return;
        String languageTag = prefs != null ? prefs.getString("language", "") : "";
        if(languageTag == null || languageTag.trim().isEmpty() || "auto".equalsIgnoreCase(languageTag.trim())){
            languageTag = Locale.getDefault().toLanguageTag();
        }
        Intent downloadIntent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        downloadIntent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        downloadIntent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag);
        try{
            SpeechRecognizer modelDownloader = SpeechRecognizer.createOnDeviceSpeechRecognizer(this);
            modelDownloader.triggerModelDownload(downloadIntent);
            modelDownloader.destroy();
            Log.i(TAG, "UNIS/MIC: requested on-device speech model for " + languageTag);
        }catch(Exception e){
            Log.w(TAG, "UNIS/MIC: on-device speech model download request failed for " + languageTag, e);
        }
    }

    private boolean backendKeyEnabled(){
        return backendAccessEnabled();
    }

    private boolean backendAccessEnabled(){
        if (prefs == null) return false;
        return isBackendUrl(resolvedBackendUrl()) && !backendToken().isEmpty();
    }

    private boolean onlineAssistantAvailable(){
        return prefs != null && prefs.getBoolean(SMART_SWITCH_ONLINE_KEY, false) && backendAccessEnabled();
    }

    private boolean canAttemptAssistantBackend(){
        return SmartSwitchPolicy.canAttemptBackendRequest(
                backendAccessEnabled(), onlineAssistantAvailable(), hasValidatedInternet(),
                false);
    }

    private void invalidateBackendConnectivity(){
        backendReachable = false;
        if (backendOnline) {
            setSmartSwitchState(false, "Online service configuration changed; local features remain active");
        }
    }

    private void scheduleBackendConnectivityProbe(){
        scheduleBackendConnectivityProbe(false);
    }

    private void scheduleBackendConnectivityProbe(boolean force){
        if (destroyed || backendProbeScheduled || (!force && onlineAssistantAvailable())) return;
        if (!backendAccessEnabled()) {
            backendReachable = false;
            setSmartSwitchState(false, "Online services are not configured; local features remain active");
            return;
        }
        backendProbeScheduled = true;
        setSmartSwitchChecking("Checking online services; local features remain available");
        mainHandler.postDelayed(() -> {
            if (destroyed || !backendAccessEnabled()) {
                backendProbeScheduled = false;
                backendReachable = false;
                setSmartSwitchState(false, "Online services are not configured; local features remain active");
                return;
            }
            io.execute(this::probeSmartSwitch);
        }, 250L);
    }

    private boolean hasValidatedInternet(){
        return SmartSwitchConnectivity.hasValidatedInternet(this);
    }

    private void setSmartSwitchChecking(String message){
        smartSwitchChecking = true;
        smartSwitchMessage = message;
        if (prefs != null) prefs.edit().putString(SMART_SWITCH_MESSAGE_KEY, message).apply();
    }

    private void setSmartSwitchState(boolean online, String message){
        boolean signalLost = SmartSwitchPolicy.hasLostOnlineSignal(backendOnline, online) &&
                message.toLowerCase(Locale.ROOT).contains("signal lost");
        backendOnline = online;
        smartSwitchChecking = false;
        smartSwitchMessage = message;
        if (signalLost) smartSwitchLastSignalLossAt = System.currentTimeMillis();
        if (prefs != null) {
            prefs.edit()
                    .putBoolean(SMART_SWITCH_ONLINE_KEY, online)
                    .putString(SMART_SWITCH_MESSAGE_KEY, message)
                    .putLong(SMART_SWITCH_LAST_SIGNAL_LOSS_KEY, smartSwitchLastSignalLossAt)
                    .apply();
        }
        scheduleNextSmartSwitchCheck();
    }

    private void scheduleNextSmartSwitchCheck(){
        mainHandler.removeCallbacks(smartSwitchHealthCheck);
        if (!destroyed && backendAccessEnabled() && hasValidatedInternet()) {
            mainHandler.postDelayed(smartSwitchHealthCheck, SMART_SWITCH_RECHECK_INTERVAL_MS);
        }
    }

    private long getSmartSwitchLastSignalLossAt(){
        return prefs == null ? smartSwitchLastSignalLossAt :
            prefs.getLong(SMART_SWITCH_LAST_SIGNAL_LOSS_KEY, smartSwitchLastSignalLossAt);
        }

    private void probeSmartSwitch(){
        if (!backendAccessEnabled()) {
            mainHandler.post(() -> {
                backendProbeScheduled = false;
                setSmartSwitchState(false, "Online services are not configured; local features remain active");
            });
            return;
        }
        HttpURLConnection connection = null;
        try {
            String token = backendToken();
            connection = openBackendConnection(backendUrl() + "/api/ai/health");
            connection.setRequestMethod("GET");
            connection.setConnectTimeout(3000);
            connection.setReadTimeout(3000);
            connection.setRequestProperty("Authorization", "Bearer " + token);
            connection.setRequestProperty("Accept", "application/json");
            int responseCode = connection.getResponseCode();
            String body = read(responseCode >= 400 ? connection.getErrorStream() : connection.getInputStream());
            if (responseCode < 200 || responseCode >= 300) throw new IOException("online health HTTP " + responseCode);
            JSONObject health = new JSONObject(body);
            backendReachable = health.optBoolean("backendReachable", true);
            boolean onlineReady = SmartSwitchPolicy.isSelectedProviderReady(
                    health.has("providerConfigured") ? health.optBoolean("providerConfigured") : null,
                    health.has("onlineAvailable") ? health.optBoolean("onlineAvailable") : null);
            String message = onlineReady
                    ? "Online AI connected; local features remain available"
                    : "Online server reachable but AI unavailable; local features active";
            mainHandler.post(() -> {
                backendProbeScheduled = false;
                setSmartSwitchState(onlineReady, message);
            });
        } catch (Exception error) {
            backendReachable = false;
            Log.i(TAG, "UNIS/SMART_SWITCH: online probe failed; using local features", error);
            mainHandler.post(() -> {
                backendProbeScheduled = false;
                setSmartSwitchState(false, hasValidatedInternet()
                        ? "Online service unavailable; local features remain active"
                        : "Internet signal lost; local features remain active");
                if (hasValidatedInternet() && backendAccessEnabled()) {
                    mainHandler.postDelayed(
                            () -> scheduleBackendConnectivityProbe(true),
                            SMART_SWITCH_RECHECK_INTERVAL_MS);
                }
            });
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private void registerBackendConnectivityMonitor(){
        connectivityManager = (android.net.ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
        if (connectivityManager == null) return;
        try {
            connectivityManager.registerDefaultNetworkCallback(backendNetworkCallback);
        } catch (Exception e) {
            Log.w(TAG, "Backend connectivity monitor unavailable", e);
        }
    }

    private void unregisterBackendConnectivityMonitor(){
        if (connectivityManager == null) return;
        try {
            connectivityManager.unregisterNetworkCallback(backendNetworkCallback);
        } catch (Exception ignored) {
        }
        connectivityManager = null;
    }

    private boolean isBackendUrl(String value){
        return SecureServerConfig.isValidBackendUrl(value);
    }



    @Override public void onCreate(Bundle state){

        super.onCreate(state);

        prefs=getSharedPreferences(PREFS,MODE_PRIVATE);
        if (!prefs.getBoolean("assistant_display_name_migration_v1", false)) {
            SharedPreferences.Editor assistantNameMigration = prefs.edit()
                    .putBoolean("assistant_display_name_migration_v1", true);
            if ("Eunice".equalsIgnoreCase(prefs.getString("assistant_display_name", ""))) {
                assistantNameMigration.putString("assistant_display_name", "UNIS");
            }
            assistantNameMigration.apply();
        }

        smartSwitchLastSignalLossAt = prefs.getLong(SMART_SWITCH_LAST_SIGNAL_LOSS_KEY, 0L);
        prefs.edit()
            .putBoolean(SMART_SWITCH_ONLINE_KEY, false)
            .putString(SMART_SWITCH_MESSAGE_KEY, "Checking internet and online services")
            .apply();

        if (serverConfigLocked()) {
            prefs.edit()
                .remove("backend_url")
                .remove("backend_token")
                .apply();
        }

        if (prefs.getBoolean("assistant_restore_pending", false)) {
            boolean wakeWasEnabled = prefs.getBoolean("wake.engine.enabled", false);
            prefs.edit()
                .remove("assistant_restore_pending")
                .remove("assistant_restore_pending_at")
                .apply();
            Log.i(TAG, "Boot recovery acknowledged; wake engine restored=" + wakeWasEnabled);
        }

        // Wake-word listening is opt-in. The overlay microphone starts only after
        // an explicit user action.
        if (!prefs.getBoolean("wake.engine.configured_v2", false)) {
            prefs.edit()
            .putBoolean("wake.engine.enabled", false)
                .putBoolean("wake.engine.configured_v2", true)
                .apply();
        } else if (!prefs.getBoolean("wake.engine.configured_v3", false)) {
            prefs.edit()
                .putBoolean("wake.engine.enabled", prefs.getBoolean("wake.engine.enabled", true))
                .putBoolean("wake.engine.configured_v3", true)
                .apply();
        }

        if (!prefs.getBoolean("wake.engine.configured_v4", false)) {
            prefs.edit()
                .putBoolean("wake.engine.enabled", prefs.getBoolean("wake.engine.enabled", false))
                .putBoolean("wake.engine.configured_v4", true)
                .apply();
        }

        if (!prefs.getBoolean("wake.engine.configured_v5", false)) {
            prefs.edit()
                .putBoolean("wake.engine.enabled", prefs.getBoolean("wake.engine.enabled", false))
                .putBoolean("wake.engine.configured_v5", true)
                .apply();
        }

        if (isOverlayOnlyIntent(getIntent())) {
            overlayOnlyLaunch = true;
        }

        if (getIntent() != null && getIntent().getBooleanExtra("request_overlay_permission", false)) {
            requestOverlayPermission();
        }
        overlayCommandProxy = getIntent() != null && getIntent().getBooleanExtra("overlay_command_proxy", false);

        // Default to overlay-owned listening so the assistant can enter the
        // normal overlay/listening flow without being stuck in app-only mode.
        // Preserve any explicit user selection if it has already been saved.
        if (!prefs.contains("app_voice_priority") || !prefs.contains("overlay_priority")) {
            prefs.edit()
                    .putBoolean("app_voice_priority", true)
                    .putBoolean("overlay_priority", false)
                    .apply();
        }
        if (!prefs.getBoolean("settings_defaults_v3", false)) {
            prefs.edit()
                .putBoolean("app_voice_priority", true)
                .putBoolean("overlay_priority", false)
                .putBoolean("incoming_call_overlay_enabled",
                        prefs.getBoolean("incoming_call_overlay_enabled", false))
                .putBoolean("caller_announcements_enabled",
                        prefs.getBoolean("caller_announcements_enabled", false))
                .putBoolean("caller_decision_enabled",
                        prefs.getBoolean("caller_decision_enabled", false))
                .putBoolean("settings_defaults_v3", true)
                .apply();
        }

        activeActivity=new WeakReference<>(this);

        secureBlobPrefs=getSharedPreferences(SECURE_PREFS,MODE_PRIVATE);

        notesDb=new NotesDb(this);

        if (!prefs.getBoolean(KEY_MULTILINGUAL_RECOGNITION_DEFAULT_V1, false)) {
            String savedLanguage = prefs.getString("language", null);
            android.content.SharedPreferences.Editor languageMigration =
                    prefs.edit().putBoolean(KEY_MULTILINGUAL_RECOGNITION_DEFAULT_V1, true);
            if (savedLanguage == null || savedLanguage.trim().isEmpty() ||
                    savedLanguage.equalsIgnoreCase("en") ||
                    savedLanguage.equalsIgnoreCase("en-US")) {
                languageMigration.putString("language", "auto");
            }
            languageMigration.remove("recognition_locale_fallback").apply();
        }

        language = supportedAssistantLanguage(prefs.getString("language", "auto"));
        if (language == null) language = "auto";

        // Restore the selected voice profile independently for each language.
        gender = resolveGenderForCurrentLanguagePreference(language, prefs.getInt("gender", 1));
        prefs.edit().putInt("gender", gender).apply();

        webSearchEnabled=prefs.getBoolean("web_search",true);

        try {
            loadHistory();
            loadDialogue();
            loadMemories();
            migrateLegacyTokenSet();
        } catch (Throwable t) {
            Log.w(TAG, "Startup data load failed; continuing with defaults", t);
        }

        try {
            buildWeb();
        } catch (Throwable t) {
            Log.e(TAG, "Web UI bootstrap failed; showing safe fallback UI", t);
            showLaunchFallback("UNIS failed to load the UI. Please reopen the app.");
        }

        try {
            initializePermissionManager();
        } catch (Throwable t) {
            Log.w(TAG, "Permission manager init failed", t);
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && !isDefaultAssistant()) {
            Log.i(TAG, "UNIS is not the default assistant role; user can select it manually from Settings.");
        }

        try {
            tts = new TextToSpeech(this, this);
        } catch (Throwable t) {
            Log.w(TAG, "TTS init failed during app startup", t);
            tts = null;
            ttsReady = false;
        }

        // Initialize the centralized microphone manager
        try {
            MicrophoneManager.INSTANCE.initialize(this);
            Log.i(TAG, "MicrophoneManager initialized");
        } catch (Throwable t) {
            Log.w(TAG, "MicrophoneManager init failed", t);
        }

        registerBackendConnectivityMonitor();

        chatSessionId = prefs.getString("chat_session_id", "");

        try {
            handleIntent(getIntent());
            handleOverlayCommandProxy(getIntent());
            handleOverlayScanIntent(getIntent());
            handleOverlayMediaIntent(getIntent());
            handleOverlayLiveCameraIntent(getIntent());
            handleIncomingCallFallbackIntent(getIntent());
            // NOTE: DO NOT call handleIncomingCallIntent here - phoneStateReceiver is the single authoritative path
            reschedulePersistedReminders(this);
            handleQuickTileLiveIntent(getIntent());
        } catch (Throwable t) {
            Log.w(TAG, "Intent and reminder startup handlers failed", t);
        }

        // Register hotword broadcast receiver so the UI can react to Always-On hotword events
        // Note: Command recognition is now handled by OverlayService through central state, not by MainActivity
        try{
            hotwordReceiver = new android.content.BroadcastReceiver(){
                @Override public void onReceive(Context ctx, Intent intent){
                    if(intent==null) return;
                    final String act = intent.getAction();
                    if("com.unis.ACTION_HOTWORD_DETECTED".equals(act)){
                        runOnUiThread(()->{
                            // Notify UI of hotword detection
                            try{ js("onNativeHotword()"); }catch(Exception ignored){}
                            // Note: Do NOT call startVoice() here - OverlayService handles command recognition through central state
                        });
                    }
                }
            };
            ContextCompat.registerReceiver(this, hotwordReceiver, new IntentFilter("com.unis.ACTION_HOTWORD_DETECTED"), ContextCompat.RECEIVER_NOT_EXPORTED);
        }catch(Exception e){ Log.w(TAG, "Could not register hotword receiver", e); }

        // Recognized text forwarded by overlay/voice components
        try{
            recognizedTextReceiver = new android.content.BroadcastReceiver(){
                @Override public void onReceive(Context ctx, Intent intent){
                    if(intent==null) return;
                    String text = intent.getStringExtra("text");
                    if(text==null) return;
                    final String t = text;
                    final String detectedLanguage = intent.getStringExtra("detected_language");
                    final String dedupeKey=t.trim().toLowerCase(Locale.ROOT);
                    long now=SystemClock.uptimeMillis();
                    if(!dedupeKey.isEmpty() && dedupeKey.equals(lastRoutedCommand) && now-lastRoutedCommandAt<1500L) return;
                    lastRoutedCommand=dedupeKey;
                    lastRoutedCommandAt=now;
                    runOnUiThread(()->{
                        try{
                            js("onNativeRecognitionResult("+JSONObject.quote(t)+")");
                            if (developerVerificationActive) {
                                developerVerificationActive = false;
                                Log.i(TAG, "UNIS/AUTH: developer verification response consumed");
                                return;
                            }
                            AssistantStateManager.updateState(AssistantState.PROCESSING);
                            runCommand(t, detectedLanguage);
                            Log.i(TAG, "UNIS/ACTION: Command routed to existing executor");
                        }catch(Exception e){ Log.w(TAG,"recognized command routing failed",e); }
                    });
                }
            };
            ContextCompat.registerReceiver(this, recognizedTextReceiver, new IntentFilter("com.unis.ACTION_RECOGNIZED_TEXT"), ContextCompat.RECEIVER_NOT_EXPORTED);
        }catch(Exception e){ Log.w(TAG, "Could not register recognized text receiver", e); }

        // Register phone state receiver to detect call state changes and clean up call decision state
        // THIS IS THE SINGLE AUTHORITATIVE PATH FOR ALL INCOMING-CALL EVENTS
        try{
            phoneStateReceiver = new android.content.BroadcastReceiver(){
                @Override public void onReceive(Context ctx, Intent intent){
                    if(intent==null) return;
                    String state = intent.getStringExtra(TelephonyManager.EXTRA_STATE);
                    if(state==null) return;
                    
                    int phoneState = TelephonyManager.CALL_STATE_IDLE;
                    if(TelephonyManager.EXTRA_STATE_RINGING.equals(state)) phoneState = TelephonyManager.CALL_STATE_RINGING;
                    else if(TelephonyManager.EXTRA_STATE_OFFHOOK.equals(state)) phoneState = TelephonyManager.CALL_STATE_OFFHOOK;

                    if (foreground) {
                        updateIncomingCallPromptVisibility(
                                phoneState != TelephonyManager.CALL_STATE_IDLE);
                    }
                    if(!foreground) return;
                    
                    // OverlayService is the single owner of incoming-call
                    // announcement and answer/reject listening. MainActivity
                    // only tracks the phone state for its existing UI.
                    if((lastPhoneState == TelephonyManager.CALL_STATE_RINGING || lastPhoneState == TelephonyManager.CALL_STATE_OFFHOOK) 
                        && phoneState == TelephonyManager.CALL_STATE_IDLE){
                        Log.i(TAG, "CALL_ASSIST: Phone state changed to IDLE; clearing incoming call state");
                        handleIncomingCallLifecycleState(state);
                    } else if (phoneState == TelephonyManager.CALL_STATE_OFFHOOK &&
                            lastPhoneState == TelephonyManager.CALL_STATE_RINGING) {
                        handleIncomingCallLifecycleState(state);
                    }
                    lastPhoneState = phoneState;
                }
            };
            // PHONE_STATE is a system broadcast. NOT_EXPORTED receivers do not
            // receive broadcasts sent by the telephony process on modern Android.
            ContextCompat.registerReceiver(this, phoneStateReceiver, new IntentFilter(TelephonyManager.ACTION_PHONE_STATE_CHANGED), ContextCompat.RECEIVER_EXPORTED);
            Log.i(TAG, "CALL_ASSIST: Phone state receiver registered (SINGLE AUTHORITATIVE PATH)");
        }catch(Exception e){ Log.w(TAG, "Could not register phone state receiver", e); }

        // Build the shared app list exactly once on first setup. Afterwards it is

        // maintained incrementally from PACKAGE_ADDED / PACKAGE_REMOVED broadcasts.

        loadPersistedInstalledApps();

        if(!prefs.getBoolean(KEY_APP_LIST_INITIALIZED,false)){

            appListInitializing=true;

            prefs.edit().putBoolean("app_list_initializing",true).apply();

            scanInstalledApps(true);

        }

        // Request sensitive permissions just in time from the feature that needs

        // them. Startup should not interrupt the user with unrelated prompts.

        Log.i(TAG, "Startup permission prompts disabled; user can request permissions manually from Settings.");
        handleWakeCommandIntent(getIntent());

    }

    private void handleWakeCommandIntent(Intent intent){
        if(intent==null) return;
        String command=intent.getStringExtra("wake_command");
        intent.removeExtra("wake_command");
        if(command!=null && !command.trim().isEmpty()){
            runOnUiThread(()->runCommand(command));
        }
    }

    private void initializePermissionManager(){
        permissionManager=new PermissionManager(this);
        permissionManager.setPermissionListener(new PermissionManager.PermissionListener(){
            @Override public void onPermissionGranted(int requestCode){
                Log.i(TAG,"Permission request granted: "+requestCode);
                if(requestCode==PermissionManager.REQ_ALL_CRITICAL){
                    startPersistentForegroundService();
                }
            }

            @Override public void onPermissionDenied(int requestCode,String[] deniedPermissions){
                Log.w(TAG,"Permission request denied: "+requestCode+" ("+deniedPermissions.length+")");
                if(requestCode==PermissionManager.REQ_ALL_CRITICAL){
                    toastOnUiThread("Microphone, foreground service, network, and notification access are required for background listening.");
                }
            }

            @Override public void onPermissionRationale(int requestCode,String[] permissions){
                Log.i(TAG,"Permission rationale required: "+requestCode);
            }
        });
    }

    private void requestCriticalAssistantPermissions(){
        if(permissionManager==null) return;
        if(permissionManager.hasCriticalPermissions()
                && permissionManager.hasForegroundServicePermissions()
                && permissionManager.hasNotificationPermission()){
                Log.i(TAG,"All background assistant permissions are already granted");
                startPersistentForegroundService();
                return;
        }
        permissionManager.requestCriticalPermissions(this);
    }

    private void startPersistentForegroundService(){
        try{
            Intent service=new Intent(this,UnisForegroundService.class)
                    .setAction(UnisForegroundService.ACTION_START);
            if(Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(service);
            else startService(service);
            Log.i(TAG,"Persistent foreground assistant service started");
        }catch(Exception e){
            Log.w(TAG,"Unable to start persistent foreground assistant service",e);
        }
    }

    private void toastOnUiThread(String message){
        runOnUiThread(()->Toast.makeText(this,message,Toast.LENGTH_LONG).show());
    }



    private void buildWeb(){
        try {
            web = new WebView(this);

            WebSettings s = web.getSettings();
            s.setJavaScriptEnabled(true);
            s.setDomStorageEnabled(true);
            s.setDatabaseEnabled(true);
            s.setCacheMode(WebSettings.LOAD_DEFAULT);
            s.setSupportZoom(false);
            s.setBuiltInZoomControls(false);
            s.setSavePassword(false);
            s.setSaveFormData(false);
            s.setAllowFileAccess(false);
            s.setAllowContentAccess(false);
            s.setAllowFileAccessFromFileURLs(false);
            s.setAllowUniversalAccessFromFileURLs(false);
            s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
            s.setJavaScriptCanOpenWindowsAutomatically(false);
            s.setSafeBrowsingEnabled(true);
            s.setMediaPlaybackRequiresUserGesture(false);

            WebViewAssetLoader assetLoader = new WebViewAssetLoader.Builder()
                    .addPathHandler("/assets/", new WebViewAssetLoader.AssetsPathHandler(this))
                    .build();

            web.setWebViewClient(new WebViewClient() {
                @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                    return assetLoader.shouldInterceptRequest(request.getUrl());
                }

                @Override public void onPageFinished(WebView view, String url) {
                    super.onPageFinished(view, url);
                    Log.i(TAG, "UNIS UI page finished: " + url);
                    if ("https://appassets.androidplatform.net/assets/index.html".equals(url)) {
                        webPageReady = true;
                        updateIncomingCallPromptVisibility(isPhoneCallActive());
                        js("setNativeLanguage(" + JSONObject.quote(language) + ")");
                        publishInstalledAppsToUi();
                        int appCount;
                        synchronized (installedApps) {
                            appCount = installedApps.size();
                        }
                        publishInstalledAppsScanStatus(appCount + " apps loaded from the shared app registry. Tap Scan Installed Apps to refresh.", false);
                        String pendingVoiceState = pendingNativeVoiceStateCall;
                        pendingNativeVoiceStateCall = null;
                        if (pendingVoiceState != null) js(pendingVoiceState);
                    }
                }

                @Override public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                    super.onReceivedError(view, request, error);
                    if (request != null && request.isForMainFrame()) {
                        String url = request.getUrl() != null ? request.getUrl().toString() : "unknown";
                        Log.w(TAG, "UNIS UI load error: " + url + " code=" + error.getErrorCode());
                    }
                }

                @Override public void onReceivedHttpError(WebView view, WebResourceRequest request, WebResourceResponse errorResponse) {
                    super.onReceivedHttpError(view, request, errorResponse);
                    if (request != null && request.isForMainFrame()) {
                        String url = request.getUrl() != null ? request.getUrl().toString() : "unknown";
                        Log.w(TAG, "UNIS UI HTTP error: " + url + " code=" + (errorResponse != null ? errorResponse.getStatusCode() : -1));
                    }
                }

                @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                    Uri u = request.getUrl();
                    if (u == null) return true;
                    if ("https".equalsIgnoreCase(u.getScheme())
                            && "appassets.androidplatform.net".equalsIgnoreCase(u.getHost())
                            && u.getPath() != null && u.getPath().startsWith("/assets/")) return false;
                    return true;
                }
            });

            web.setWebChromeClient(new WebChromeClient() {
                @Override public boolean onConsoleMessage(ConsoleMessage message) {
                    String msg = message.message();
                    if (msg != null && !msg.trim().isEmpty()) {
                        Log.d(TAG, "UNIS UI console: " + msg + " @" + message.lineNumber() + " (source=" + message.sourceId() + ")");
                    }
                    return true;
                }

                @Override public void onPermissionRequest(PermissionRequest request) {
                    try {
                        request.deny();
                    } catch (Throwable t) {
                        Log.w(TAG, "UNIS UI permission request rejected by WebView", t);
                    }
                }
            });

            WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG);
            web.addJavascriptInterface(new Bridge(), "UNISAndroid");
            FrameLayout appRoot = new FrameLayout(this);
            appRoot.addView(web, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
            ));
            liveCameraPreviewHost = new FrameLayout(this);
            liveCameraPreviewHost.setVisibility(View.GONE);
            android.graphics.drawable.GradientDrawable previewBackground =
                    new android.graphics.drawable.GradientDrawable();
            previewBackground.setColor(Color.rgb(8, 18, 31));
            previewBackground.setCornerRadius(dp(16));
            previewBackground.setStroke(Math.max(1, dp(1)), Color.rgb(80, 205, 204));
            liveCameraPreviewHost.setBackground(previewBackground);
            liveCameraPreviewHost.setClipToOutline(true);
            FrameLayout.LayoutParams previewParams = new FrameLayout.LayoutParams(
                    dp(220),
                    dp(165),
                    Gravity.TOP | Gravity.END
            );
            previewParams.topMargin = dp(88);
            previewParams.rightMargin = dp(12);
            appRoot.addView(liveCameraPreviewHost, previewParams);
            setContentView(appRoot);

            try {
                web.loadUrl("https://appassets.androidplatform.net/assets/index.html");
            } catch (Exception e) {
                Log.w(TAG, "UNIS UI asset load failed; showing fallback message", e);
                showLaunchFallback("UNIS UI could not be loaded. Please reopen the app.");
            }
            mainHandler.postDelayed(
                    () -> OnDeviceLanguageModel.INSTANCE.warmUpIfAvailable(getApplicationContext()),
                    1_500L
            );
        } catch (Throwable t) {
            Log.e(TAG, "WebView bootstrap crashed during app launch", t);
            showLaunchFallback("The app hit a runtime UI error and restarted safely.");
        }
    }

    private void showLaunchFallback(String message) {
        try {
            TextView fallback = new TextView(this);
            fallback.setText(message);
            fallback.setGravity(Gravity.CENTER);
            fallback.setPadding(32, 32, 32, 32);
            fallback.setTextSize(18f);
            fallback.setTextColor(0xFFFFFFFF);
            fallback.setBackgroundColor(0xFF061018);
            setContentView(fallback);
        } catch (Throwable t) {
            Log.e(TAG, "Fallback UI also failed to render", t);
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    public static void showLiveScenePreview(PreviewView preview) {
        MainActivity activity = activeActivity.get();
        if (activity == null || activity.destroyed || preview == null) return;
        activity.runOnUiThread(() -> {
            if (activity.destroyed || activity.isFinishing() || activity.liveCameraPreviewHost == null) return;
            if (preview.getParent() instanceof ViewGroup) {
                ((ViewGroup) preview.getParent()).removeView(preview);
            }
            if (preview.getParent() != activity.liveCameraPreviewHost) {
                activity.liveCameraPreviewHost.removeAllViews();
                activity.liveCameraPreviewHost.addView(preview, new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT
                ));
            }
            activity.liveCameraPreviewView = preview;
            activity.liveCameraPreviewHost.setVisibility(View.VISIBLE);
            activity.liveCameraPreviewHost.bringToFront();
        });
    }

    public static void hideLiveScenePreview() {
        MainActivity activity = activeActivity.get();
        if (activity == null || activity.destroyed) return;
        activity.runOnUiThread(() -> {
            if (activity.liveCameraPreviewHost != null) {
                activity.liveCameraPreviewHost.setVisibility(View.GONE);
            }
        });
    }



    private byte[] readBytes(InputStream in)throws IOException{

        ByteArrayOutputStream out=new ByteArrayOutputStream();

        byte[] buf=new byte[8192]; int n;

        while((n=in.read(buf))!=-1) out.write(buf,0,n);

        return out.toByteArray();

    }



    private void ensureOverlayPermission(){
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            return;
        }
        if (!Settings.canDrawOverlays(this)) {
            Log.w(TAG, "SYSTEM_ALERT_WINDOW permission not granted; keeping the assistant in the app.");
        }
    }

    private void requestPermissionsIfNeeded(){

        if(Build.VERSION.SDK_INT>=23 && checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){

            ActivityCompat.requestPermissions(this,new String[]{Manifest.permission.RECORD_AUDIO},REQ_AUDIO);

            return;

        }

        if(Build.VERSION.SDK_INT>=33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED){

            ActivityCompat.requestPermissions(MainActivity.this,new String[]{Manifest.permission.POST_NOTIFICATIONS},REQ_NOTIF);

            return;

        }

        if(Build.VERSION.SDK_INT>=23 &&
                (checkSelfPermission(Manifest.permission.READ_PHONE_STATE)!=PackageManager.PERMISSION_GRANTED ||
                 Build.VERSION.SDK_INT>=26 && checkSelfPermission(Manifest.permission.ANSWER_PHONE_CALLS)!=PackageManager.PERMISSION_GRANTED ||
                 checkSelfPermission(Manifest.permission.READ_CONTACTS)!=PackageManager.PERMISSION_GRANTED)){
            java.util.ArrayList<String> callPermissions = new java.util.ArrayList<>();
            if(checkSelfPermission(Manifest.permission.READ_PHONE_STATE)!=PackageManager.PERMISSION_GRANTED){
                callPermissions.add(Manifest.permission.READ_PHONE_STATE);
            }
            if(Build.VERSION.SDK_INT>=26 && checkSelfPermission(Manifest.permission.ANSWER_PHONE_CALLS)!=PackageManager.PERMISSION_GRANTED){
                callPermissions.add(Manifest.permission.ANSWER_PHONE_CALLS);
            }
            if(checkSelfPermission(Manifest.permission.READ_CONTACTS)!=PackageManager.PERMISSION_GRANTED){
                callPermissions.add(Manifest.permission.READ_CONTACTS);
            }
            ActivityCompat.requestPermissions(this, callPermissions.toArray(new String[0]), REQ_ANSWER);
        }

    }

    private void openCallPermissionSettings(){
        try{
            Intent settingsIntent = new Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:"+getPackageName()));
            startActivity(settingsIntent);
            speak("Please enable Phone and Answer calls permissions for incoming call control.");
        }catch(Exception e){
            Log.w(TAG,"Unable to open call permission settings",e);
        }
    }





    private boolean isDefaultAssistant() {

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false;

        try {

            RoleManager rm = getSystemService(RoleManager.class);

            return rm != null && rm.isRoleAvailable(RoleManager.ROLE_ASSISTANT)

                    && rm.isRoleHeld(RoleManager.ROLE_ASSISTANT);

        } catch (RuntimeException e) {

            Log.w(TAG, "Unable to query assistant role", e);

            return false;

        }

    }



    private boolean assistantRoleAvailable() {

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false;

        try {

            RoleManager rm = getSystemService(RoleManager.class);

            return rm != null && rm.isRoleAvailable(RoleManager.ROLE_ASSISTANT);

        } catch (RuntimeException e) {

            Log.w(TAG, "Unable to query assistant role availability", e);

            return false;

        }

    }



    private void requestDefaultAssistantRole() {

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {

            openAssistantSettings();

            return;

        }

        try {

            RoleManager rm = getSystemService(RoleManager.class);

            if (rm == null || !rm.isRoleAvailable(RoleManager.ROLE_ASSISTANT)) {

                openAssistantSettings();

                return;

            }

            if (rm.isRoleHeld(RoleManager.ROLE_ASSISTANT)) {

                speak("UNIS is already the default assistant.");

                js("refreshAssistantRole && refreshAssistantRole()");

                return;

            }

            startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_ASSISTANT), REQ_ASSISTANT_ROLE);

        } catch (SecurityException e) {

            Log.w(TAG, "Assistant role request denied by system", e);

            openAssistantSettings();

        } catch (RuntimeException e) {

            Log.w(TAG, "Assistant role request failed", e);

            openAssistantSettings();

        }

    }



    private void openAssistantSettings() {

        try {

            Intent i = new Intent(Settings.ACTION_VOICE_INPUT_SETTINGS);

            startActivity(i);

        } catch (ActivityNotFoundException e) {

            try {

                startActivity(new Intent(Settings.ACTION_SETTINGS));

            } catch (Exception ignored) {

                Toast.makeText(this, "Assistant settings are unavailable on this device.", Toast.LENGTH_LONG).show();

            }

        } catch (Exception e) {

            Toast.makeText(this, "Could not open assistant settings.", Toast.LENGTH_LONG).show();

        }

    }



    @SuppressLint("WrongConstant")
    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {

        super.onActivityResult(requestCode, resultCode, data);

        if (requestCode == BluetoothHidMouseRemote.REQUEST_ENABLE_BLUETOOTH
                || requestCode == BluetoothHidMouseRemote.REQUEST_DISCOVERABLE) {
            if (bluetoothHidMouseRemote != null) {
                bluetoothHidMouseRemote.onActivityResult(requestCode, resultCode);
            }
            return;
        }

        if (requestCode == BluetoothLeRemote.REQUEST_ENABLE_BLUETOOTH) {
            if (bluetoothLeRemote != null) bluetoothLeRemote.onActivityResult(resultCode);
            return;
        }

        if (requestCode == REQ_ASSISTANT_ROLE) {

            boolean held = isDefaultAssistant();

            js("refreshAssistantRole && refreshAssistantRole()");

            if (held) speak("UNIS is now the default assistant.");

            else if (resultCode != RESULT_OK) speak("UNIS was not selected as the default assistant.");

        }

        if (requestCode == REQ_TTS_VOICE_DATA) {
            applyTtsVoice();
            js("refreshTtsVoiceStatus && refreshTtsVoiceStatus()");
        }

        if (requestCode == REQ_TEXT_DOCUMENT && resultCode == RESULT_OK && data != null && data.getData() != null) {
            int readFlags = data.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION;
            if (readFlags != 0) {
                try { getContentResolver().takePersistableUriPermission(data.getData(), readFlags); }
                catch (SecurityException ignored) { Log.w(TAG, "Unable to persist text-document permission", ignored); }
            }
            readTextDocument(data.getData());
        }

        if (requestCode == REQ_MEDIA && resultCode == RESULT_OK && data != null) {
            ArrayList<Uri> selectedUris = new ArrayList<>();
            android.content.ClipData clipData = data.getClipData();
            if (clipData != null) {
                if (clipData.getItemCount() > 4) toastOnUiThread("Choose up to four images at a time.");
                for (int index = 0; index < clipData.getItemCount() && selectedUris.size() < 4; index++) {
                    Uri uri = clipData.getItemAt(index).getUri();
                    if (uri != null && !selectedUris.contains(uri)) selectedUris.add(uri);
                }
            } else if (data.getData() != null) {
                selectedUris.add(data.getData());
            }

            JSONArray selectedMedia = new JSONArray();
            int persistableFlags = data.getFlags()
                    & (Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            for (Uri selected : selectedUris) {
                if (persistableFlags != 0) {
                    try {
                        getContentResolver().takePersistableUriPermission(selected, persistableFlags);
                    } catch (SecurityException ignored) {
                        Log.w(TAG, "Unable to persist selected media permission", ignored);
                    }
                }
                String mediaType = getContentResolver().getType(selected);
                String displayName = "";
                try (Cursor cursor = getContentResolver().query(
                        selected,
                        new String[]{OpenableColumns.DISPLAY_NAME},
                        null,
                        null,
                        null)) {
                    if (cursor != null && cursor.moveToFirst()) {
                        int nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                        if (nameIndex >= 0) displayName = cursor.getString(nameIndex);
                    }
                } catch (Exception error) {
                    Log.w(TAG, "Unable to read selected media name", error);
                }
                JSONObject item = new JSONObject();
                try {
                    item.put("uri", selected.toString());
                    item.put("mediaType", mediaType == null ? "" : mediaType);
                    item.put("name", displayName == null ? "" : displayName);
                    selectedMedia.put(item);
                } catch (Exception error) {
                    Log.w(TAG, "Unable to package selected media metadata", error);
                }

                String normalizedMediaType = mediaType == null
                        ? ""
                        : mediaType.toLowerCase(Locale.US);
                if (normalizedMediaType.startsWith("image/")
                        || normalizedMediaType.startsWith("video/")) {
                    final String selectedSource = selected.toString();
                    final boolean isVideo = normalizedMediaType.startsWith("video/");
                    io.execute(() -> {
                        Bitmap previewBitmap = null;
                        try {
                            previewBitmap = isVideo
                                    ? decodeChatVideoThumbnail(selected)
                                    : decodeChatImage(selectedSource);
                            String previewData = "data:image/jpeg;base64," + encodeChatImage(previewBitmap);
                            js("onMediaThumbnail(" + JSONObject.quote(selectedSource) + ","
                                    + JSONObject.quote(previewData) + ")");
                        } catch (Exception error) {
                            Log.w(TAG, "Unable to create selected-media thumbnail", error);
                        } finally {
                            if (previewBitmap != null && !previewBitmap.isRecycled()) previewBitmap.recycle();
                        }
                    });
                }
            }

            if (selectedMedia.length() == 1) {
                JSONObject item = selectedMedia.optJSONObject(0);
                js("onMediaSelected(" + JSONObject.quote(item.optString("uri")) + ","
                        + JSONObject.quote(item.optString("mediaType")) + ","
                        + JSONObject.quote(item.optString("name")) + ")");
            } else if (selectedMedia.length() > 1) {
                js("onMediaSelections(" + JSONObject.quote(selectedMedia.toString()) + ")");
            }
        }

        if (requestCode == REQ_SCAN_CAMERA && resultCode == RESULT_OK) {
            boolean attachToChat = scanCameraForChat;
            scanCameraForChat = false;
            Bitmap bitmap = data == null ? null : data.getParcelableExtra("data");
            if (bitmap != null) {
                showScanImagePreview(bitmap);
                if (!attachToChat) analyzeScanImage(bitmap);
                else bitmap.recycle();
            } else if (attachToChat) {
                loadScanImageFromUri(false);
            } else {
                analyzeScanImageFromUri();
            }
        }
        if (requestCode == REQ_SCAN_CAMERA && resultCode != RESULT_OK) scanCameraForChat = false;

    }

    private void readTextDocument(Uri uri){
        io.execute(() -> {
            String displayName = "Text document";
            try (Cursor cursor = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
                if (cursor != null && cursor.moveToFirst()) {
                    int nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                    if (nameIndex >= 0 && cursor.getString(nameIndex) != null) displayName = cursor.getString(nameIndex);
                }
            } catch (Exception error) {
                Log.w(TAG, "Unable to read text-document name", error);
            }

            try (InputStream input = getContentResolver().openInputStream(uri);
                 ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                if (input == null) throw new IOException("The selected text document could not be opened.");
                byte[] buffer = new byte[4096];
                int total = 0;
                int count;
                while ((count = input.read(buffer)) != -1) {
                    total += count;
                    if (total > MAX_LOCAL_DOCUMENT_BYTES) throw new IOException("Choose a text document smaller than 48 KB.");
                    output.write(buffer, 0, count);
                }
                String text = new String(output.toByteArray(), StandardCharsets.UTF_8).replace("\uFEFF", "").trim();
                if (text.isEmpty()) throw new IOException("The selected text document is empty.");
                js("onTextDocumentLoaded(" + JSONObject.quote(displayName) + "," + JSONObject.quote(text) + ")");
            } catch (Exception error) {
                Log.w(TAG, "Unable to read selected text document", error);
                String message = error.getMessage() == null ? "The text document could not be read." : error.getMessage();
                js("onImagePromptError(" + JSONObject.quote(message) + ")");
            }
        });
    }



    @Override public void onRequestPermissionsResult(int requestCode,String[] permissions,int[] grantResults){

        super.onRequestPermissionsResult(requestCode,permissions,grantResults);

        if (requestCode == BluetoothHidMouseRemote.REQUEST_PERMISSIONS) {
            if (bluetoothHidMouseRemote != null) bluetoothHidMouseRemote.onPermissionResult(grantResults);
            return;
        }

        if (requestCode == BluetoothLeRemote.REQUEST_PERMISSIONS) {
            if (bluetoothLeRemote != null) bluetoothLeRemote.onPermissionResult(grantResults);
            return;
        }

        if(permissionManager!=null && requestCode>=PermissionManager.REQ_MICROPHONE){
            permissionManager.handlePermissionResult(requestCode,permissions,grantResults);
        }

        boolean granted = permissions != null && grantResults != null &&
                permissions.length > 0 && permissions.length == grantResults.length;
        if (granted) {
            for (int result : grantResults) {
                if (result != PackageManager.PERMISSION_GRANTED) {
                    granted = false;
                    break;
                }
            }
        }

        if (requestCode == REQ_VOIP_AVAILABILITY) {
            boolean enable = pendingVoipAvailabilityEnable;
            pendingVoipAvailabilityEnable = false;
            if (enable && granted) {
                try {
                    VoipAvailabilityService.startAvailability(this);
                } catch (RuntimeException error) {
                    Log.e(TAG, "Could not enable background UNIS calling", error);
                    toastOnUiThread("Could not enable background UNIS calling.");
                }
            } else if (enable) {
                toastOnUiThread("Microphone and notification permissions are required for background UNIS calling.");
            }
            js("window.refreshUnisVoipSettings && window.refreshUnisVoipSettings()");
            return;
        }

        if(requestCode==REQ_AUDIO){

            if (pendingLiveModeStart) {
                pendingLiveModeStart = false;
                if (granted) {
                    startLiveVoiceSession();
                } else {
                    continuous = false;
                    prefs.edit().putBoolean("quick_tile_live_mode", false).apply();
                    refreshQuickSettingsTile();
                    setVoiceState(VoiceState.ERROR);
                    liveConversationCameraPermissionChecked = false;
                    setAppConversationOverlayMode(false, false);
                    js("window.onNativeLiveModeStartFailed && window.onNativeLiveModeStartFailed()");
                    speak("Microphone permission is required for Live mode.");
                }
                return;
            }

            if(granted){
                if (pendingManualVoiceStart) {
                    pendingManualVoiceStart = false;
                    startVoiceInternal(false);
                    return;
                }
                if(continuous||passive) startVoice();
            }

            else if(!granted) {
                pendingManualVoiceStart = false;
                continuous = false;
                passive = false;
                if (prefs != null) prefs.edit().putBoolean("quick_tile_live_mode", false).apply();
                setVoiceState(VoiceState.ERROR);
                speak("Microphone permission is required for voice control.");
            }

            return;

        }

        if(requestCode==REQ_NOTIF){

            if (pendingLiveNotificationPermission) {
                pendingLiveNotificationPermission = false;
                if (granted) {
                    startLiveVoiceSession();
                } else {
                    continuous = false;
                    prefs.edit().putBoolean("quick_tile_live_mode", false).apply();
                    refreshQuickSettingsTile();
                    liveConversationCameraPermissionChecked = false;
                    pendingLiveConversationCameraPermission = false;
                    stopLiveConversationCamera();
                    setAppConversationOverlayMode(false, false);
                    js("window.onNativeLiveModeStartFailed && window.onNativeLiveModeStartFailed()");
                    toastOnUiThread("Allow notifications to show Live mode while UNIS is in the background.");
                }
                return;
            }

            if(!granted) speak("Notification permission is optional, but reminders may not show notifications without it.");

            return;

        }

        if(requestCode==REQ_ANSWER){

            boolean enablingCallerDecision = prefs.getBoolean("pending_caller_decision_enabled", false);
            if (enablingCallerDecision) {
                prefs.edit().remove("pending_caller_decision_enabled")
                        .putBoolean("caller_decision_enabled", granted).apply();
                js("(()=>{const button=document.getElementById('callerDecisionToggle');if(button){button.textContent='" + (granted ? "ENABLED" : "DISABLED") + "';button.setAttribute('aria-pressed','" + granted + "');try{localStorage.setItem('caller_decision_enabled','" + (granted ? "1" : "0") + "')}catch(e){}}})()");
                speak(granted
                        ? "Voice answer and reject is enabled."
                        : "Answer calls permission was not granted. Voice answer and reject remains disabled.");
            }

            if(granted && pendingCallAction != null) {
                String action = pendingCallAction;
                pendingCallAction = null;
                if (incomingCallDecisionActive) {
                    if ("answer".equals(action)) answerCurrentCall();
                    else if ("reject".equals(action)) rejectCurrentCall();
                }
            } else if(!granted) {
                pendingCallAction = null;
                if (!enablingCallerDecision) {
                    speak("Answer calls permission was not granted. Enable it in Android app permissions to control calls by voice.");
                }
            }

            return;
        }

        if(requestCode==REQ_CALLER_ID){
            boolean requested = prefs.getBoolean("pending_caller_announcements_enabled", false);
            boolean contactsGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.M ||
                    checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED;
            prefs.edit()
                    .remove("pending_caller_announcements_enabled")
                    .putBoolean("contacts_access_enabled", contactsGranted)
                    .apply();
            js("refreshCallerAnnouncementButton()");
            if(requested){
                if(contactsGranted) speak("Caller announcements are enabled. Saved caller names are available.");
                else speak("Caller announcements remain enabled. Without Contacts access, I will announce the number or an unknown caller.");
            }
            return;
        }

        if(requestCode==REQ_BLUETOOTH){
            // Bluetooth is optional and is requested only when the user enables
            // Bluetooth call audio. Do not announce a denied optional permission
            // during normal app startup.
            return;
        }

        if(requestCode==REQ_MEDIA){
            if(granted) setFlashlightEnabled(prefs.getBoolean("device_torch_enabled", false));
            else {
                prefs.edit().putBoolean("device_torch_enabled", false)
                        .putBoolean("voice_control_torch_enabled", false).apply();
                js("window.refreshTorchToggle && window.refreshTorchToggle()");
                speak("Camera permission was not granted, so I cannot control the flashlight.");
            }
            return;
        }

        if(requestCode==REQ_CALL){

            String pending=prefs.getString("pending_call_number","");
            String pendingLabel=prefs.getString("pending_call_label","");

            if(granted && !pending.isEmpty()){

                prefs.edit().remove("pending_call_number").remove("pending_call_label").apply();

                placePhoneCall(pending,pendingLabel);

            }else if(!granted){

                prefs.edit().remove("pending_call_number").remove("pending_call_label").apply();

                speak("Phone permission was not granted, so I did not place the call.");

            }

            return;

        }

        if(requestCode==REQ_CONTACTS){

            prefs.edit().putBoolean("contacts_access_enabled", granted).apply();

            String pending=prefs.getString("pending_call_target","");

            String smsTarget=prefs.getString("pending_sms_target","");

            String smsBody=prefs.getString("pending_sms_body","");

            if(granted && !pending.isEmpty()){

                prefs.edit().remove("pending_call_target").apply();

                callContactOrNumber(pending);

            }else if(granted && !smsTarget.isEmpty()){

                prefs.edit().remove("pending_sms_target").remove("pending_sms_body").apply();

                io.execute(()->{String found=findContactNumber(smsTarget);runOnUiThread(()->{if(found==null)speak("I could not find "+smsTarget+" in your contacts.");else openSmsComposer(found,smsBody);});});

            }else if(!granted){

                prefs.edit().remove("pending_call_target").remove("pending_sms_target").remove("pending_sms_body").apply();

                speak("Contacts permission was not granted, so I could not find that contact.");

            }

        }

        if(requestCode==REQ_CAMERA_PERMISSION){
            if (pendingLiveCameraScanPermission) {
                pendingLiveCameraScanPermission = false;
                if (granted && continuous) {
                    if (!liveConversationCameraStarted) startLiveConversationCamera();
                    requestLiveSceneScanInOverlay();
                } else if (!granted) {
                    js("onNativeLiveCameraPermissionDenied && onNativeLiveCameraPermissionDenied()");
                }
                return;
            }
            if (pendingLiveConversationCameraPermission) {
                pendingLiveConversationCameraPermission = false;
                liveConversationCameraPermissionChecked = true;
                if (granted) {
                    startLiveConversationCamera();
                } else {
                    js("onNativeLiveCameraPermissionDenied && onNativeLiveCameraPermissionDenied()");
                }
                startLiveVoiceSession();
            } else if (pendingOverlayLiveCameraStart) {
                if (granted) {
                    startOverlayLiveSceneCamera();
                } else {
                    pendingOverlayLiveCameraStart = false;
                    notifyOverlayLiveCameraPermissionDenied();
                }
            } else if(granted) startScanCamera(scanCameraForChat);
            else {
                scanCameraForChat = false;
                speak("Camera permission was not granted, so I could not scan the surroundings.");
            }
            return;
        }

        if(requestCode==REQ_SMS){

            if(granted) readRecentMessages(5);

            else speak("SMS permission was not granted, so I cannot read your messages.");

            return;

        }

        if(requestCode==REQ_CALL_LOG){

            if(granted) readRecentCalls(5);

            else speak("Call history permission was not granted, so I cannot check recent calls.");

            return;

        }

    }



    @Override public void onInit(int status){

        ttsReady=status==TextToSpeech.SUCCESS;

        ttsState=ttsReady?TtsState.TTS_IDLE:TtsState.TTS_ERROR;

        if(ttsReady){

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                tts.setAudioAttributes(new android.media.AudioAttributes.Builder()
                        .setUsage(android.media.AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build());
            }

            tts.setSpeechRate(.98f);
            tts.setPitch(1.0f);

            if (ttsVoiceManager == null) {
                ttsVoiceManager = new TtsVoiceManager(this, tts);
            }

            applyTtsVoice();

            tts.setOnUtteranceProgressListener(new UtteranceProgressListener(){

                @Override public void onStart(String id){
                    if(!isCurrentTtsUtterance(id))return;
                    ttsState=TtsState.TTS_SPEAKING;
                    setVoiceState(VoiceState.SPEAKING);
                    AudioManager audioManager = (AudioManager)getSystemService(Context.AUDIO_SERVICE);
                    if (audioManager != null) {
                        Log.i(TAG, "UNIS/TTS: playback started musicVolume=" +
                                audioManager.getStreamVolume(AudioManager.STREAM_MUSIC) + "/" +
                                audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
                    }
                    if(id != null && id.startsWith("unis_reply_")){
                        notifyOverlayAvatarSpeech("setNativeVoiceState('SPEAKING')", "SPEAKING");
                        notifyOverlayResponseProgress(firstSpeechChunk(activeOverlaySpeechText));
                    }
                    String traceId=activeChatTraceRequestId;
                    if(id!=null && id.startsWith("unis_reply_") && !traceId.isEmpty()){
                        activeChatTraceRequestId="";
                        Log.i(TAG,"[UNIS_TRACE]["+traceId+"] TTS started");
                    }
                }

                @Override public void onRangeStart(String id,int start,int end,int frame){
                    if(id==null||!id.startsWith("unis_reply_")||!isCurrentTtsUtterance(id))return;
                    mainHandler.post(()->{
                        if(!isCurrentTtsUtterance(id))return;
                        String script="onTtsWordBoundary("+start+","+end+")";
                        js(script);
                        notifyOverlayAvatarSpeech(script, null);
                        String speechText=activeOverlaySpeechText;
                        int visibleEnd=Math.max(0,Math.min(speechText.length(),end));
                        if(visibleEnd>0)notifyOverlayResponseProgress(speechText.substring(0,visibleEnd));
                    });
                }

                @Override public void onBeginSynthesis(String id, int sampleRate, int audioFormat, int channelCount) {
                    if (!isCurrentTtsUtterance(id)) return;
                    beginTtsAudioMeasurement(id, sampleRate, channelCount, audioFormat);
                }

                @Override public void onAudioAvailable(String id, byte[] audio) {
                    if (!isCurrentTtsUtterance(id)) return;
                    recordTtsAudio(id, audio);
                }

                @Override public void onDone(String id){ if(!isCurrentTtsUtterance(id))return; long audioDurationMs=ttsAudioDurationMs(id); mainHandler.post(()->{ if(!isCurrentTtsUtterance(id))return; notifyOverlayResponseProgress(activeOverlaySpeechText); restoreTemporarySpeechProfile(id); String script="onTtsSpeechComplete("+audioDurationMs+")"; js(script); notifyOverlayAvatarSpeech(script, "IDLE"); restoreCallResponseAudio(); launchPendingPhoneCall(); ttsState=TtsState.TTS_FINISHED; if(callAnnouncementAwaitingListening){ beginIncomingCallCommandListening(); } else if(!destroyed && (foreground || isLiveConversationBackgroundActive()) && (continuous || passive || listenAfterTts)){ scheduleVoiceStartAfterTts(); } else { setVoiceState(VoiceState.IDLE); } notifyOverlayCommandComplete("tts_done"); }); }

                @Override public void onError(String id){ if(!isCurrentTtsUtterance(id))return; Log.e(TAG, "UNIS/TTS: utterance playback failed id=" + id); long audioDurationMs=ttsAudioDurationMs(id); mainHandler.post(()->{ if(!isCurrentTtsUtterance(id))return; notifyOverlayResponseProgress(activeOverlaySpeechText); restoreTemporarySpeechProfile(id); String script="onTtsSpeechComplete("+audioDurationMs+")"; js(script); notifyOverlayAvatarSpeech(script, "IDLE"); restoreCallResponseAudio(); launchPendingPhoneCall(); ttsState=TtsState.TTS_ERROR; if(callAnnouncementAwaitingListening){ beginIncomingCallCommandListening(); } else if(!destroyed && (foreground || isLiveConversationBackgroundActive()) && (continuous || passive || listenAfterTts)){ scheduleVoiceStartAfterTts(); } else { setVoiceState(VoiceState.ERROR); } notifyOverlayCommandComplete("tts_error"); }); }

            });

            String pendingAnnouncement = pendingCallAnnouncementText;
            pendingCallAnnouncementText = null;
            if (pendingAnnouncement != null && callAnnouncementAwaitingListening) {
                speak(pendingAnnouncement);
            }

        } else if (callAnnouncementAwaitingListening) {
            mainHandler.postDelayed(this::beginIncomingCallCommandListening, 300L);
        }

    }



    private Locale localeFor(String value){

        if(value==null||value.equals("auto")) return Locale.getDefault();

        Locale l=Locale.forLanguageTag(value); return l.getLanguage().isEmpty()?Locale.getDefault():l;

    }



    private void applyTtsVoice(){
        temporarySpeechProfilePrepared = false;
        temporarySpeechProfileGeneration = -1L;
        applyTtsVoice(localeFor(language), TtsVoiceModel.fromLegacyGender(gender), true);
    }

    private boolean applyTtsVoice(Locale loc, TtsVoiceModel.Gender preferred, boolean updateStatus){
        if(!ttsReady || tts == null) return false;

        // Invalidate and stop the previous utterance before changing the
        // engine voice; otherwise an old profile can continue speaking after
        // the user selects a new one.
        ttsGeneration++;
        try { tts.stop(); } catch (Exception ignored) { }
        ttsState = TtsState.TTS_IDLE;
        Log.i(TAG, "UNIS/TTS: applying profile=" + preferred + " locale=" + loc.toLanguageTag());

        if (ttsVoiceManager == null) {
            ttsVoiceManager = new TtsVoiceManager(this, tts);
        }

        try {
            TtsVoiceModel.Status status = ttsVoiceManager.checkVoiceAvailability(loc, preferred);
            if (status.profileUnavailable) {
                Log.w(TAG, "UNIS/TTS: no " + preferred + " voice installed for " + loc.toLanguageTag());
                if (updateStatus) {
                    js("(()=>{const status=document.getElementById('ttsVoiceStatus');if(status)status.textContent=" +
                            JSONObject.quote("No " + preferred.name().toLowerCase(Locale.ROOT) + " voice is installed for " + loc.toLanguageTag() + ". Install a matching Android voice pack.") + ";})()");
                }
                return false;
            }
            if (status.available && status.voice != null) {
                int languageResult = tts.setLanguage(status.voice.getLocale());
                Log.i(TAG, "TTS language request: " + status.voice.getLocale().toLanguageTag());
                if (languageResult == TextToSpeech.LANG_MISSING_DATA
                        || languageResult == TextToSpeech.LANG_NOT_SUPPORTED) {
                    Log.w(TAG, "TTS language data unavailable for " + loc.toLanguageTag());
                    if (updateStatus) notifyTtsDataMissing(loc);
                    return false;
                }
                boolean voiceApplied = ttsVoiceManager.applyVoice(status.voice, preferred, new TtsVoiceManager.Callback() {
                    @Override public void onReady(Voice voice) {
                        Log.i(TAG, "UNIS/TTS: selected profile=" + preferred +
                                " voice=" + voice.getName() + " locale=" + loc.toLanguageTag());
                    }

                    @Override public void onMissingVoiceData() {
                        Log.w(TAG, "Missing TTS voice data; installation requested.");
                    }

                    @Override public void onError(String message) {
                        Log.w(TAG, "TTS voice manager error: " + message);
                    }
                });
                if (!voiceApplied && updateStatus) {
                    js("(()=>{const status=document.getElementById('ttsVoiceStatus');if(status)status.textContent=" +
                            JSONObject.quote("Android did not activate the requested "
                                    + preferred.name().toLowerCase(Locale.ROOT) + " voice for "
                                    + loc.toLanguageTag() + ". Check the selected TTS engine's voice settings.") + ";})()");
                }
                return voiceApplied;
            } else {
                Log.w(TAG, "No matching TTS voice available for locale " + loc.toLanguageTag() + ": " + status.message);
                if (updateStatus) notifyTtsDataMissing(loc);
            }
        } catch (Exception e) {
            Log.w(TAG, "applyTtsVoice failed", e);
        }
        return false;
    }

    private void restoreTemporarySpeechProfile(String utteranceId){
        if (temporarySpeechProfileGeneration < 0L
                || !("unis_reply_" + temporarySpeechProfileGeneration).equals(utteranceId)) return;
        temporarySpeechProfileGeneration = -1L;
        applyTtsVoice();
    }

    private void notifyTtsDataMissing(Locale locale) {
        Log.i(TAG, "UNIS/TTS: voice data unavailable for " + locale.toLanguageTag() + "; waiting for explicit user install action");
        try {
            js("window.onTtsDataMissing && window.onTtsDataMissing(" +
                    JSONObject.quote(locale.getDisplayLanguage(Locale.getDefault())) + ")");
        } catch (Exception ignored) {
        }
    }

    // Helper to decide if a Voice appears to match requested gender
    private boolean matchesRequestedGender(android.speech.tts.Voice v){
        if(v==null) return false;
        try{
            // Check features first (some engines add gender features)
            Set<String> features = v.getFeatures();
            if(features!=null){
                for(String f:features){
                    if(f==null) continue;
                    String s = f.toLowerCase(Locale.US);
                    if(s.contains("gender=female") || s.contains("gender:female") || s.contains("female")){
                        if(gender==1) return true;
                        if(gender==2) return false;
                    }
                    if(s.contains("gender=male") || s.contains("gender:male") || s.matches(".*\\bmale\\b.*")) {
                        if(gender==2) return true;
                        if(gender==1) return false;
                    }
                }
            }

            String n = v.getName(); if(n!=null) n = n.toLowerCase(Locale.US);
            if(n!=null){
                boolean female = n.contains("female")||n.contains("woman")||n.contains("femin")||n.contains("_female")||n.contains("-female")||n.contains("samantha")||n.contains("jade")||n.contains("susan")||n.contains("victoria");
                boolean male = (!female && (n.contains("male")||n.contains("man")||n.contains("mascul")||n.contains("_male")||n.contains("-male")||n.contains("david")||n.contains("daniel")||n.contains("john")||n.contains("sam")||n.contains("bass")));
                if(gender==1 && female) return true;
                if(gender==1 && male) return false;
                if(gender==2 && male) return true;
                if(gender==2 && female) return false;
            }
        }catch(Exception ignored){}

        // Some Android TTS engines expose neither gender metadata nor descriptive voice names.
        // Do not reject those voices for male mode; pitch/rate still provide the requested tone.
        return true;
    }



    private boolean isCurrentTtsUtterance(String id){ return id!=null && id.equals("unis_reply_"+ttsGeneration); }

    private synchronized void resetTtsAudioMeasurement(String id) {
        ttsAudioUtteranceId = id;
        ttsAudioSampleRate = 0;
        ttsAudioChannelCount = 0;
        ttsAudioBytesPerSample = 0;
        ttsAudioByteCount = 0L;
    }

    private synchronized void beginTtsAudioMeasurement(String id, int sampleRate, int channelCount, int audioFormat) {
        if (!id.equals(ttsAudioUtteranceId)) return;
        ttsAudioSampleRate = sampleRate;
        ttsAudioChannelCount = channelCount;
        ttsAudioBytesPerSample = switch (audioFormat) {
            case android.media.AudioFormat.ENCODING_PCM_8BIT -> 1;
            case android.media.AudioFormat.ENCODING_PCM_16BIT -> 2;
            case android.media.AudioFormat.ENCODING_PCM_24BIT_PACKED -> 3;
            case android.media.AudioFormat.ENCODING_PCM_FLOAT,
                    android.media.AudioFormat.ENCODING_PCM_32BIT -> 4;
            default -> 0;
        };
    }

    private synchronized void recordTtsAudio(String id, byte[] audio) {
        if (id.equals(ttsAudioUtteranceId) && audio != null) {
            ttsAudioByteCount += audio.length;
        }
    }

    private synchronized long ttsAudioDurationMs(String id) {
        if (!id.equals(ttsAudioUtteranceId)
                || ttsAudioSampleRate <= 0
                || ttsAudioChannelCount <= 0
                || ttsAudioBytesPerSample <= 0) {
            return 0L;
        }
        long bytesPerSecond = (long) ttsAudioSampleRate * ttsAudioChannelCount * ttsAudioBytesPerSample;
        return bytesPerSecond > 0 ? ttsAudioByteCount * 1000L / bytesPerSecond : 0L;
    }

    private void notifyOverlayCommandComplete(String reason){
        try{
            Intent complete = new Intent("com.unis.ACTION_COMMAND_COMPLETE")
                    .setPackage(getPackageName())
                    .putExtra("command_complete", true)
                    .putExtra("reason", reason);
            sendBroadcast(complete);
        }catch(Exception e){
            Log.w(TAG,"UNIS/OVERLAY: completion notification failed",e);
        }
    }



    public void speak(String text){
        if (chatModeSilent) {
            final String reply = personalizeAssistantText(text == null ? "" : text.trim());
            if (!reply.isEmpty()) {
                runOnUiThread(() -> js("assistantReply(" + JSONObject.quote(reply) + ")"));
            }
            finishSilentReplyState();
            return;
        }
        speak(text, false);
    }

    private void speak(String text, boolean callAudio){
        speak(text, callAudio, true);
    }

    private void prepareCommandLanguageSpeechProfile(String text, String responseLanguageTag) {
        String selectedLanguage = supportedAssistantLanguage(language);
        if (selectedLanguage == null) selectedLanguage = "auto";
        String commandLanguage = responseLanguageTag;
        if (commandLanguage == null || commandLanguage.trim().isEmpty()) {
            commandLanguage = commandLanguageContext.get();
        }
        if (commandLanguage == null || commandLanguage.trim().isEmpty()) {
            commandLanguage = TtsVoiceModel.detectLanguageTag(text, language);
        }
        String requestedLanguage = supportedAssistantLanguage(commandLanguage);
        if (requestedLanguage == null || requestedLanguage.equalsIgnoreCase(selectedLanguage)) return;
        int requestedGender = resolveGenderForCurrentLanguagePreference(
                requestedLanguage,
                prefs == null ? gender : prefs.getInt("gender", gender)
        );
        Locale requestedLocale = localeFor(requestedLanguage);
        if (applyTtsVoice(
                requestedLocale,
                TtsVoiceModel.fromLegacyGender(requestedGender),
                false
        )) {
            temporarySpeechProfilePrepared = true;
        } else {
            Log.w(TAG, "UNIS/TTS: response language voice unavailable for " + requestedLanguage);
            applyTtsVoice();
        }
    }

    private void speak(String text, boolean callAudio, boolean renderReply){
        speak(text, callAudio, renderReply, commandLanguageContext.get());
    }

    private void speak(String text, boolean callAudio, boolean renderReply, String responseLanguageTag){

        if(text==null||text.trim().isEmpty())return;
        if (appLiveConversationOverlayModeActive && !callAudio) {
            Log.d(TAG, "UNIS/TTS: suppressing native command speech during Live mode");
            return;
        }

        final String reply=personalizeAssistantText(text.trim());
        final String spokenReply=AssistantSpeechText.clean(reply);
        if (spokenReply.isEmpty()) return;
        addDialogue("model",reply);

        runOnUiThread(()->{

            if(!ttsReady || tts==null){
                if(callAnnouncementAwaitingListening){
                    pendingCallAnnouncementText = reply;
                    return;
                }
                ttsState=TtsState.TTS_ERROR;
                setVoiceState(VoiceState.ERROR);
                if (continuous || passive) scheduleVoiceStartAfterTts();
                return;
            }

            try{

                if (temporarySpeechProfileGeneration == ttsGeneration) {
                    temporarySpeechProfileGeneration = -1L;
                    applyTtsVoice();
                }
                prepareCommandLanguageSpeechProfile(spokenReply, responseLanguageTag);

                // Cancel any active recognition from MicrophoneManager
                if(microphoneManagerGeneration >= 0){ 
                    destroyRecognizerSafely(); 
                }

                if (callAudio) {
                    prepareCallResponseAudio();
                    tts.setAudioAttributes(new android.media.AudioAttributes.Builder()
                            .setUsage(android.media.AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                            .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build());
                } else {
                    MicrophoneManager.INSTANCE.ensureNormalAudioModeForSpeech("assistant TTS playback");
                    tts.setAudioAttributes(new android.media.AudioAttributes.Builder()
                            .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                            .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build());
                }

                final long generation=++ttsGeneration;
                if (temporarySpeechProfilePrepared) {
                    temporarySpeechProfilePrepared = false;
                    temporarySpeechProfileGeneration = generation;
                }

                ttsState=TtsState.TTS_SPEAKING;

                if(renderReply) js("assistantReply("+JSONObject.quote(reply)+")");
                js("onTtsSpeechText("+JSONObject.quote(spokenReply)+")");
                notifyOverlayAvatarSpeech(
                        "onTtsSpeechText("+JSONObject.quote(spokenReply)+")",
                        null);

                String utteranceId = "unis_reply_" + generation;
                resetTtsAudioMeasurement(utteranceId);
                activeOverlaySpeechText=spokenReply;
                Bundle speechParameters = new Bundle();
                speechParameters.putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f);
                int result=tts.speak(spokenReply,TextToSpeech.QUEUE_FLUSH,speechParameters,utteranceId);
                if(result==TextToSpeech.ERROR){
                    String completionScript = "onTtsSpeechComplete(0)";
                    js(completionScript);
                    notifyOverlayAvatarSpeech(completionScript, "IDLE");
                    restoreCallResponseAudio();
                    ttsState=TtsState.TTS_ERROR;
                    setVoiceState(VoiceState.ERROR);
                    notifyOverlayResponseProgress(activeOverlaySpeechText);
                    Log.w(TAG,"TTS.speak returned ERROR");
                    if (callAnnouncementAwaitingListening) {
                        beginIncomingCallCommandListening();
                    } else if (continuous || passive) {
                        scheduleVoiceStartAfterTts();
                    }
                } else {
                    AudioManager audioManager = (AudioManager)getSystemService(Context.AUDIO_SERVICE);
                    int musicVolume = audioManager == null ? -1 :
                            audioManager.getStreamVolume(AudioManager.STREAM_MUSIC);
                    int maximumMusicVolume = audioManager == null ? -1 :
                            audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
                    Log.i(TAG, "UNIS/TTS: utterance queued id=" + utteranceId +
                            " musicVolume=" + musicVolume + "/" + maximumMusicVolume);
                }

            } catch(Exception e) {
                String completionScript = "onTtsSpeechComplete(0)";
                js(completionScript);
                notifyOverlayAvatarSpeech(completionScript, "IDLE");
                restoreCallResponseAudio();
                ttsState=TtsState.TTS_ERROR;
                setVoiceState(VoiceState.ERROR);
                notifyOverlayResponseProgress(activeOverlaySpeechText);
                Log.e(TAG, "TTS playback failed", e);
                if (callAnnouncementAwaitingListening) {
                    beginIncomingCallCommandListening();
                } else if (continuous || passive) {
                    scheduleVoiceStartAfterTts();
                }
            }

        });

    }

    private String assistantDisplayName() {
        if (prefs == null) return "UNIS";
        String name = prefs.getString("assistant_display_name", "UNIS");
        return name == null || name.trim().isEmpty() ? "UNIS" : name.trim();
    }

    private String personalizeAssistantText(String text) {
        String name = assistantDisplayName();
        if (text == null || name.equalsIgnoreCase("UNIS")) return text == null ? "" : text;
        String safeName = java.util.regex.Matcher.quoteReplacement(name);
        return text
                .replaceAll("(?i)\\bI am UNIS\\b", "I am " + safeName)
                .replaceAll("(?i)\\bI'm UNIS\\b", "I'm " + safeName)
                .replaceAll("(?i)\\bmy name is UNIS\\b", "my name is " + safeName)
                .replaceAll("(?i)मैं UNIS", "मैं " + safeName)
                .replaceAll("(?i)నేను UNIS", "నేను " + safeName)
                .replaceAll("(?i)நான் UNIS", "நான் " + safeName);
    }

    private void notifyOverlayResponseProgress(String response){
        try{
            Intent update = new Intent(OverlayService.ACTION_OVERLAY_RESPONSE_UPDATED)
                    .setPackage(getPackageName())
                    .putExtra(OverlayService.EXTRA_OVERLAY_RESPONSE_TEXT, response)
                    .putExtra(OverlayService.EXTRA_OVERLAY_RESPONSE_PROGRESS, true);
            sendBroadcast(update);
        }catch(Exception e){
            Log.w(TAG, "Could not synchronize live speech text with the overlay response window", e);
        }
    }

    private static String firstSpeechChunk(String response){
        String text = response == null ? "" : response.trim();
        for (int index = 0; index < text.length(); index++) {
            if (Character.isWhitespace(text.charAt(index))) {
                return text.substring(0, index);
            }
        }
        return text;
    }

    private void prepareCallResponseAudio(){
        AudioManager audioManager = (AudioManager) getSystemService(AUDIO_SERVICE);
        if (audioManager == null) return;
        try {
            audioManager.setMode(AudioManager.MODE_NORMAL);
            if (callResponsePreviousMusicVolume == null) {
                callResponsePreviousMusicVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC);
                int maximum = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
                int target = Math.max(1, Math.round(maximum * 0.85f));
                if (maximum > 0 && callResponsePreviousMusicVolume < target) {
                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0);
                }
            }
            Log.i(TAG, "UNIS/CALL_AUDIO: outgoing response volume prepared=" +
                    audioManager.getStreamVolume(AudioManager.STREAM_MUSIC));
        } catch (Exception e) {
            Log.w(TAG, "UNIS/CALL_AUDIO: could not prepare outgoing response audio", e);
        }
    }

    private void restoreCallResponseAudio() {
        if (callResponsePreviousMusicVolume == null) return;
        AudioManager audioManager = (AudioManager) getSystemService(AUDIO_SERVICE);
        try {
            if (audioManager != null) {
                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, callResponsePreviousMusicVolume, 0);
            }
        } catch (Exception e) {
            Log.w(TAG, "UNIS/CALL_AUDIO: could not restore outgoing response volume", e);
        } finally {
            callResponsePreviousMusicVolume = null;
        }
    }



    private void setVoiceState(VoiceState state){

        // Always update internal state
        voiceState = state;

        // If the power button explicitly requested listening, force the UI to show LISTENING
        if (powerButtonTriggered && state == VoiceState.IDLE) {
            // clear the trigger - it's scoped to the next startVoice call
            powerButtonTriggered = false;
            try { js("setNativeVoiceState("+JSONObject.quote("LISTENING")+")"); } catch(Exception ignored){}
            return;
        }

        // Map voice states to the UI string. Intentionally do not push the IDLE state to the web UI
        // so the UI can choose to hide the shield or present a minimal view when idle.
        String ui;

        switch(state){
            case WAKE_DETECTED: ui="WAKE_DETECTED"; break;
            case LISTENING: ui="LISTENING"; break;
            case PROCESSING: ui="PROCESSING"; break;
            case SPEAKING: ui="SPEAKING"; break;
            case LIVE_LISTENING: ui="LIVE_LISTENING"; break;
            case ERROR: ui="ERROR"; break;
            case STOPPED: ui="STOPPED"; break;
            default: ui="IDLE";
        }

        // Do not notify the web UI about 'IDLE' to allow the UI to hide the shield. For any other
        // meaningful state, forward it so the UI can show animations / listening indicators.
        if (!"IDLE".equals(ui)){
            try { js("setNativeVoiceState("+JSONObject.quote(ui)+")"); } catch(Exception ignored){}
        }

    }



    private void scheduleVoiceStartAfterTts(){

        final long epoch=voiceEpoch;

        mainHandler.postDelayed(()->{

            if(destroyed||(!foreground&&!isLiveConversationBackgroundActive())||epoch!=voiceEpoch||(!continuous&&!passive&&!listenAfterTts)||ttsState==TtsState.TTS_SPEAKING)return;

            AssistantState centralState = AssistantStateManager.getState();
            MicrophoneManager.MicMode microphoneMode = MicrophoneManager.INSTANCE.getMode();
            if (centralState == AssistantState.LISTENING || centralState == AssistantState.PROCESSING ||
                    centralState == AssistantState.EXECUTING || centralState == AssistantState.SPEAKING) {
                if (microphoneMode == MicrophoneManager.MicMode.IDLE) {
                    Log.w(TAG, "UNIS/STATE: clearing stale " + centralState + " before post-TTS listening");
                    AssistantStateManager.updateState(AssistantState.IDLE);
                } else if (microphoneMode != MicrophoneManager.MicMode.WAKE_LISTENING) {
                    Log.i(TAG, "UNIS/STATE: post-TTS listening already owned by " + microphoneMode);
                    return;
                }
            }

            listenAfterTts=false;
            if (resumeCallListeningAfterTts && incomingCallDecisionActive) {
                resumeCallListeningAfterTts = false;
                mainHandler.removeCallbacks(incomingCallDecisionTimeout);
                mainHandler.postDelayed(incomingCallDecisionTimeout, INCOMING_CALL_DECISION_TIMEOUT_MS);
                startVoiceInternal(true);
            } else {
                resumeCallListeningAfterTts = false;
                startVoice();
            }

        }, POST_TTS_LISTEN_DELAY_MS);

    }



    public void startVoice(){
        oneShotNoSpeechRetriesRemaining = 2;
        startVoiceInternal(false);
    }

    private void startVoiceInternal(boolean callListening){

        runOnUiThread(()->{

            if(destroyed||(!foreground&&!isLiveConversationBackgroundActive()))return;

            if (ttsState == TtsState.TTS_SPEAKING) {
                Log.i(TAG, "UNIS/MIC: start deferred until startup TTS completes");
                return;
            }
            if (listenAfterTts && ttsState != TtsState.TTS_FINISHED) {
                Log.i(TAG, "UNIS/MIC: start deferred until TTS reaches a terminal state");
                return;
            }
            listenAfterTts = false;

            // Check if already listening through MicrophoneManager
            if(microphoneManagerGeneration >= 0 && voiceState == VoiceState.LISTENING){
                return;
            }

            // The microphone owner is authoritative; clear stale UI state only when it owns no session.
            AssistantState centralState = AssistantStateManager.getState();
            MicrophoneManager.MicMode microphoneMode = MicrophoneManager.INSTANCE.getMode();
            if (!callListening && microphoneMode == MicrophoneManager.MicMode.COMMAND_LISTENING) {
                Log.i(TAG, "UNIS/MIC: refusing duplicate command start while recognizer is initializing/listening");
                return;
            }
            if (centralState == AssistantState.LISTENING || centralState == AssistantState.PROCESSING ||
                    centralState == AssistantState.EXECUTING || centralState == AssistantState.SPEAKING) {
                if (microphoneMode == MicrophoneManager.MicMode.IDLE) {
                    Log.w(TAG, "UNIS/STATE: clearing stale " + centralState + " state; microphone owner is idle");
                    AssistantStateManager.updateState(AssistantState.IDLE);
                } else if (microphoneMode != MicrophoneManager.MicMode.WAKE_LISTENING) {
                    Log.i(TAG, "UNIS/STATE: refusing duplicate voice start; microphone mode=" + microphoneMode);
                    return;
                }
            }

            if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){

                pendingManualVoiceStart = true;
                ActivityCompat.requestPermissions(this,new String[]{Manifest.permission.RECORD_AUDIO},REQ_AUDIO);

                return;

            }

            if(!SpeechRecognizer.isRecognitionAvailable(this)){setVoiceState(VoiceState.ERROR);speak("Speech recognition is unavailable on this device.");return;}

            // MicrophoneManager is the single owner of recognizer audio focus.
            // Do not request a second Activity-owned focus session here.

            if(powerButtonTriggered){
                powerButtonTriggered = false;
                continuous = false;
                passive = false;
                if(ttsReady && ttsState==TtsState.TTS_SPEAKING){ try{ tts.stop(); }catch(Exception ignored){} ttsState=TtsState.TTS_FINISHED; }
            }
            
            // FIX #2: Delegate to MicrophoneManager instead of creating independent recognizer
            final String[] partialRecognition = {""};
            final boolean[] recognizerReady = {false};
            final boolean recognitionStartedOnDevice = strictLocalSpeechMode();
            activeRecognitionPartial = "";
            activeRecognitionDetectedLanguage = null;
            RecognitionListener mainActivityListener = new RecognitionListener(){

                public void onReadyForSpeech(Bundle p){ 
                    recognizerReady[0] = true;
                    if (continuous) {
                        setVoiceState(VoiceState.LIVE_LISTENING);
                        if (!liveModeReadyNotified) {
                            liveModeReadyNotified = true;
                            js("window.onNativeLiveModeStarted && window.onNativeLiveModeStarted()");
                        }
                    } else {
                        setVoiceState(VoiceState.LISTENING);
                    }
                    AssistantStateManager.updateState(AssistantState.LISTENING);
                    mainHandler.removeCallbacks(appRecognitionTimeout);
                    mainHandler.postDelayed(appRecognitionTimeout, APP_RECOGNITION_TIMEOUT_MS);
                }

                public void onBeginningOfSpeech(){
                    recognizerReady[0] = true;
                    Log.i(TAG, "UNIS/MIC: SPEECH_BEGIN");
                    setVoiceState(VoiceState.LISTENING);
                    mainHandler.removeCallbacks(appRecognitionTimeout);
                    mainHandler.postDelayed(appRecognitionTimeout, APP_SPEECH_TIMEOUT_MS);
                }

                public void onRmsChanged(float r){
                    long now=SystemClock.uptimeMillis();
                    if(now-lastAudioLevelAt>=100L){
                        lastAudioLevelAt=now;
                        js("setNativeAudioLevel("+r+")");
                    }
                }

                public void onBufferReceived(byte[] b){}

                public void onEndOfSpeech(){
                    if(voiceState==VoiceState.LISTENING)
                        setVoiceState(VoiceState.PROCESSING);
                    AssistantStateManager.updateState(AssistantState.PROCESSING);
                    mainHandler.removeCallbacks(appRecognitionTimeout);
                    mainHandler.postDelayed(appRecognitionTimeout, APP_RESULTS_TIMEOUT_MS);
                }

                public void onError(int e){
                    mainHandler.removeCallbacks(appRecognitionTimeout);
                    Log.i(TAG, "UNIS/MIC: MainActivity recognizer error " + e);
                    if(recognitionStartedOnDevice && e==SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE){
                        stopManagedRecognition("offline_speech_language_model_unavailable");
                        releaseActivityAudioFocus();
                        requestOfflineSpeechModelDownload();
                        setVoiceState(VoiceState.ERROR);
                        speak("The offline speech model for this language is not installed. Android has been asked to download it; connect to the Internet for setup, then try again.");
                        return;
                    }
                    if(e==SpeechRecognizer.ERROR_NO_MATCH || e==SpeechRecognizer.ERROR_SPEECH_TIMEOUT){
                        if (!recognizerReady[0]) {
                            stopManagedRecognition("recognizer_failed_before_ready");
                            releaseActivityAudioFocus();
                            setVoiceState(VoiceState.ERROR);
                            speak("Speech recognition did not become ready. Please try the microphone again.");
                            return;
                        }
                        String partialText = partialRecognition[0].trim();
                        String partialCommand = extractWakeCommand(partialText);
                        if(!partialText.isEmpty() && (!passive || partialCommand != null)){
                            stopManagedRecognition("partial_recognition_fallback");
                            if(!continuous && !passive) releaseActivityAudioFocus();
                            if(partialCommand == null) partialCommand = partialText;
                            if(!partialCommand.isEmpty()){
                                setVoiceState(VoiceState.PROCESSING);
                                runCommand(partialCommand, activeRecognitionDetectedLanguage);
                                return;
                            }
                        }
                        stopManagedRecognition("no_speech_detected");
                        if(continuous || passive){
                            setVoiceState(VoiceState.IDLE);
                            scheduleVoiceRestart();
                            return;
                        }
                        if (oneShotNoSpeechRetriesRemaining > 0) {
                            oneShotNoSpeechRetriesRemaining--;
                            setVoiceState(VoiceState.LISTENING);
                            final long retryEpoch = voiceEpoch;
                            Log.i(TAG, "UNIS/MIC: retrying one-shot listening once after empty recognition");
                            mainHandler.postDelayed(() -> {
                                if (!destroyed && (foreground || isLiveConversationBackgroundActive()) && retryEpoch == voiceEpoch &&
                                        microphoneManagerGeneration < 0 && !continuous && !passive) {
                                    startVoiceInternal(false);
                                }
                            }, 350L);
                            return;
                        }
                        releaseActivityAudioFocus();
                        setVoiceState(VoiceState.ERROR);
                        speak("I didn't hear a command. Tap the microphone and speak after the listening indicator appears.");
                        return;
                    }
                    if(!recognitionStartedOnDevice && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                            SpeechRecognizer.isOnDeviceRecognitionAvailable(MainActivity.this) &&
                            (e==SpeechRecognizer.ERROR_NETWORK || e==SpeechRecognizer.ERROR_SERVER)){
                        stopManagedRecognition("online_speech_lost_switching_local");
                        setSmartSwitchState(false, hasValidatedInternet()
                                ? "Online speech service unavailable; local features remain active"
                                : "Internet signal lost; local features remain active");
                        if(continuous || passive){
                            setVoiceState(VoiceState.IDLE);
                            scheduleVoiceRestart();
                            return;
                        }
                        if(oneShotNoSpeechRetriesRemaining > 0){
                            oneShotNoSpeechRetriesRemaining--;
                            final long retryEpoch = voiceEpoch;
                            mainHandler.postDelayed(() -> {
                                if(!destroyed && (foreground || isLiveConversationBackgroundActive()) && retryEpoch == voiceEpoch &&
                                        microphoneManagerGeneration < 0 && !continuous && !passive){
                                    startVoiceInternal(false);
                                }
                            }, 350L);
                            return;
                        }
                    }
                    if(recognitionStartedOnDevice && (e==SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ||
                            e==SpeechRecognizer.ERROR_SERVER || e==SpeechRecognizer.ERROR_NETWORK || e==SpeechRecognizer.ERROR_CLIENT)){
                        stopManagedRecognition("strict_offline_recognition_unavailable");
                        releaseActivityAudioFocus();
                        setVoiceState(VoiceState.ERROR);
                        speak("The on-device speech model is unavailable for this language. Download the selected language model in Android speech settings, then try again.");
                        return;
                    }
                    if(e==SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED){
                        stopManagedRecognition("selected_speech_language_unavailable");
                        releaseActivityAudioFocus();
                        setVoiceState(VoiceState.ERROR);
                        speak("Speech recognition could not use " + language +
                                ". Choose Automatic or install that language in Android speech settings, then try again.");
                        return;
                    }
                    stopManagedRecognition("MainActivity_error");
                    if(e==SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS){
                        releaseActivityAudioFocus();
                        setVoiceState(VoiceState.ERROR); 
                        return;
                    }
                    if(continuous||passive){
                        setVoiceState(VoiceState.IDLE);
                        scheduleVoiceRestart();
                    }else{
                        releaseActivityAudioFocus();
                        setVoiceState(VoiceState.ERROR);
                    }
                }

                public void onResults(Bundle b){

                    mainHandler.removeCallbacks(appRecognitionTimeout);
                    stopManagedRecognition("MainActivity_result");

                    if(b==null){
                        Log.w(TAG, "UNIS/MIC: recognizer returned null results");
                        if (continuous || passive) {
                            setVoiceState(VoiceState.IDLE);
                            scheduleVoiceRestart();
                        } else {
                            setVoiceState(VoiceState.ERROR);
                            releaseActivityAudioFocus();
                        }
                        return;
                    }

                    ArrayList<String> a=b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    String raw = OverlayConversationPolicy.INSTANCE.selectRecognizedCommand(
                            a,
                            b.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES),
                            partialRecognition[0]
                    );
                        activeRecognitionPartial = raw;

                    if(raw.isEmpty()){
                        if(continuous||passive)scheduleVoiceRestart();
                        else { releaseActivityAudioFocus(); setVoiceState(VoiceState.IDLE); }
                        return;
                    }

                    String cmd=extractWakeCommand(raw);

                    if(passive && cmd==null){ setVoiceState(VoiceState.IDLE); scheduleVoiceRestart(); return; }

                    if(cmd==null)cmd=raw;

                    if(cmd.isEmpty()){
                        if(!continuous&&!passive)releaseActivityAudioFocus();
                        setVoiceState(VoiceState.LISTENING);
                        mainHandler.post(() -> {
                            if(!destroyed && (foreground || isLiveConversationBackgroundActive()) && microphoneManagerGeneration < 0){
                                startVoiceInternal(false);
                            }
                        });
                        return;
                    }

                    if(!continuous&&!passive)releaseActivityAudioFocus();
                    setVoiceState(VoiceState.PROCESSING);

                    runCommand(cmd, activeRecognitionDetectedLanguage);

                }

                public void onLanguageDetection(Bundle results){
                    if (Build.VERSION.SDK_INT < 34 || results == null ||
                            !RecognitionLanguagePolicy.DEFAULT_RECOGNITION_LANGUAGE_TAG.equalsIgnoreCase(
                                    prefs.getString(
                                            RecognitionLanguagePolicy.RECOGNITION_LANGUAGE_PREFERENCE,
                                            RecognitionLanguagePolicy.DEFAULT_RECOGNITION_LANGUAGE_TAG))) return;
                    activeRecognitionDetectedLanguage = RecognitionLanguagePolicy.detectedLanguageTag(
                            results.getString(SpeechRecognizer.DETECTED_LANGUAGE),
                            results.getInt(
                                    SpeechRecognizer.LANGUAGE_DETECTION_CONFIDENCE_LEVEL,
                                    SpeechRecognizer.LANGUAGE_DETECTION_CONFIDENCE_LEVEL_UNKNOWN));
                }

                public void onPartialResults(Bundle b){
                    if(b==null)return;
                    ArrayList<String> partials=b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    if(partials!=null && !partials.isEmpty() && partials.get(0)!=null && !partials.get(0).trim().isEmpty()){
                        partialRecognition[0]=partials.get(0).trim();
                        activeRecognitionPartial = partialRecognition[0];
                    }
                }
                public void onEvent(int t,Bundle p){}

            };

            restarting=false;
            
            Log.i(TAG, "UNIS/MIC: MainActivity delegating command listening to MicrophoneManager");
            microphoneManagerGeneration = callListening
                    ? MicrophoneManager.INSTANCE.startCallListening(mainActivityListener)
                    : MicrophoneManager.INSTANCE.startCommandListening(
                            mainActivityListener,
                            !continuous,
                            continuous,
                            continuous && !liveModeReadyNotified
                    );
            
            if(microphoneManagerGeneration < 0){
                Log.w(TAG, "UNIS/MIC: MicrophoneManager rejected command listening (already in use)");
                releaseActivityAudioFocus();
                setVoiceState(VoiceState.ERROR);
                speak(strictLocalSpeechMode()
                        ? "On-device speech recognition is unavailable. Install a supported Android speech service or language model."
                        : "Microphone is busy. Try again later.");
            } else {
                Log.i(TAG, "UNIS/MIC: recognizer requested; waiting for onReadyForSpeech before showing LISTENING");
            }

        });

    }



    private String extractWakeCommand(String raw){

        if(raw==null)return null;

        String x=raw.trim();

        String pattern="(?i)^(?:(?:hey|hello|hi|ok|okay|yo|wake(?:\\s+up)?)\\s+)?(?:unis|eunice)\\b[\\s,:-]*(.*)$";

        Matcher m=Pattern.compile(pattern).matcher(x);

        if(m.matches()){
            String rest = m.group(1) == null ? "" : m.group(1).trim();
            return rest.isEmpty() ? "__unis_wake_greeting__" : rest;
        }

        if(x.matches("(?i)^unis\\s+.*$")){return x.replaceFirst("(?i)^unis\\s+","").trim();}

        return null;

    }

    private void destroyRecognizerSafely(){
        // Stop listening from MicrophoneManager if active
        if(microphoneManagerGeneration >= 0){
            Log.i(TAG, "UNIS/MIC: MainActivity stopping MicrophoneManager listening (gen=" + microphoneManagerGeneration + ")");
            MicrophoneManager.INSTANCE.stopListening("MainActivity");
            microphoneManagerGeneration = -1L;
        }
        releaseActivityAudioFocus();
    }

    private void stopManagedRecognition(String reason){
        if(microphoneManagerGeneration < 0){
            return;
        }
        mainHandler.removeCallbacks(appRecognitionTimeout);
        Log.i(TAG, "UNIS/MIC: MainActivity releasing session (" + reason + ")");
        MicrophoneManager.INSTANCE.stopListening(reason);
        microphoneManagerGeneration = -1L;
        releaseActivityAudioFocus();
        if (voiceState == VoiceState.LISTENING || voiceState == VoiceState.PROCESSING) {
            voiceState = VoiceState.IDLE;
            AssistantState state = AssistantStateManager.getState();
            if (state == AssistantState.LISTENING || state == AssistantState.PROCESSING) {
                AssistantStateManager.updateState(AssistantState.IDLE);
            }
        }
    }

    private boolean requestActivityAudioFocus(){
        AudioManager audioManager=(AudioManager)getSystemService(AUDIO_SERVICE);
        if(audioManager==null)return false;
        try{
            if(Build.VERSION.SDK_INT>=Build.VERSION_CODES.O){
                activityAudioFocusRequest=new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
                        .setOnAudioFocusChangeListener(change -> {})
                        .build();
                return audioManager.requestAudioFocus(activityAudioFocusRequest)==AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
            }
            return audioManager.requestAudioFocus(change -> {},AudioManager.STREAM_VOICE_CALL,AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)==AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
        }catch(Exception e){
            Log.w(TAG,"Activity microphone audio focus request failed",e);
            return false;
        }
    }

    private void releaseActivityAudioFocus(){
        AudioManager audioManager=(AudioManager)getSystemService(AUDIO_SERVICE);
        if(audioManager==null)return;
        try{
            if(Build.VERSION.SDK_INT>=Build.VERSION_CODES.O && activityAudioFocusRequest!=null){
                audioManager.abandonAudioFocusRequest(activityAudioFocusRequest);
                activityAudioFocusRequest=null;
            }
        }catch(Exception e){ Log.w(TAG,"Activity microphone audio focus release failed",e); }
    }



    private void scheduleVoiceRestart(){

        if(destroyed||(!foreground&&!isLiveConversationBackgroundActive())||(!continuous&&!passive)||restarting||ttsState==TtsState.TTS_SPEAKING)return;

        restarting=true; final long epoch=voiceEpoch;

        mainHandler.postDelayed(()->{

            if(destroyed||(!foreground&&!isLiveConversationBackgroundActive())||epoch!=voiceEpoch||(!continuous&&!passive)||ttsState==TtsState.TTS_SPEAKING){restarting=false;return;}

            restarting=false; startVoice();

        }, continuous ? 120L : 350L);

    }



    public void stopVoice(){

        runOnUiThread(()->{

            continuous=false;passive=false;listenAfterTts=false;voiceEpoch++;restarting=false;mainHandler.removeCallbacksAndMessages(null);
            liveModeReadyNotified = false;
            liveAudioSessionGeneration++;
            LiveAudioSession activeLiveAudio = liveAudioSession;
            liveAudioSession = null;
            if (activeLiveAudio != null) activeLiveAudio.close();

            destroyRecognizerSafely();

            ttsGeneration++;

            if(ttsReady)tts.stop();

            ttsState=TtsState.TTS_IDLE;

            if (prefs != null && prefs.getBoolean("overlay_priority", false)) {
                Intent mode = new Intent("com.unis.ACTION_OVERLAY_WS")
                        .setPackage(getPackageName())
                        .putExtra("msg", "MIC_OFF");
                sendBroadcast(mode);
            }

            setVoiceState(VoiceState.STOPPED);

        });

    }



    private SecretKey getSecretKey() throws Exception{

        KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);

        Key k=ks.getKey(KEY_ALIAS,null);if(k instanceof SecretKey)return (SecretKey)k;

        KeyGenerator kg=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");

        kg.init(new KeyGenParameterSpec.Builder(KEY_ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)

                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());

        return kg.generateKey();

    }

    private String encrypt(String plain)throws Exception{Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,getSecretKey());byte[] iv=c.getIV();if(iv==null)throw new IOException("encryption IV unavailable");return Base64.getEncoder().encodeToString(iv)+":"+Base64.getEncoder().encodeToString(c.doFinal(plain.getBytes(StandardCharsets.UTF_8)));}

    private String decrypt(String packed)throws Exception{String[] p=packed.split(":",2);if(p.length!=2)throw new IOException("bad secure value");Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.DECRYPT_MODE,getSecretKey(),new GCMParameterSpec(128,Base64.getDecoder().decode(p[0])));return new String(c.doFinal(Base64.getDecoder().decode(p[1])),StandardCharsets.UTF_8);}

    private boolean secureReady(){try{getSecretKey();return true;}catch(Exception e){return false;}}

    private String secureGet(String key,String def){try{String packed=secureBlobPrefs.getString("secure_"+key,"");return packed.isEmpty()?def:decrypt(packed);}catch(Exception e){return def;}}

    private long secureGetLong(String key,long def){try{return Long.parseLong(secureGet(key,String.valueOf(def)));}catch(Exception e){return def;}}

    private boolean securePut(String key,String value){try{return secureBlobPrefs.edit().putString("secure_"+key,encrypt(value)).commit();}catch(Exception e){Log.e(TAG,"Secure preference write failed for key "+key,e);return false;}}

    private void migrateLegacyTokenSet(){

        try{

            if(!secureGet("st_token_set","").isEmpty())return;

            String access=secureGet("st_access","");

            String refresh=secureGet("st_refresh","");

            long expiry=secureGetLong("st_expiry",0);

            if(!access.isEmpty())securePutTokenSet(access,refresh,expiry);

        }catch(Exception ignored){}

    }



    private JSONObject secureGetTokenSet(){

        try{

            String blob=secureGet("st_token_set","");

            if(!blob.isEmpty())return new JSONObject(blob);

        }catch(Exception ignored){}

        return null;

    }

    private String secureAccessToken(){JSONObject o=secureGetTokenSet();return o==null?secureGet("st_access",""):o.optString("access_token","");}

    private String secureRefreshToken(){JSONObject o=secureGetTokenSet();return o==null?secureGet("st_refresh",""):o.optString("refresh_token","");}

    private long secureExpiry(){JSONObject o=secureGetTokenSet();if(o==null)return secureGetLong("st_expiry",0);return o.optLong("expires_at",0);}

    private boolean securePutTokenSet(String access,String refresh,long expiry){

        try{

            JSONObject o=new JSONObject();o.put("access_token",access);o.put("refresh_token",refresh==null?"":refresh);o.put("expires_at",expiry);

            return securePut("st_token_set",o.toString());

        }catch(Exception e){return false;}

    }



    private void loadHistory(){

        history.clear();try{JSONArray a=new JSONArray(prefs.getString("history_json","[]"));for(int i=0;i<a.length();i++){String s=a.optString(i,null);if(s!=null&&!s.isEmpty())history.add(s);}}catch(Exception ignored){}

    }

    private void saveHistory(){JSONArray a=new JSONArray();for(String s:history)a.put(s);prefs.edit().putString("history_json",a.toString()).apply();}

    private void loadDialogue(){

        dialogue.clear();

        try{JSONArray a=new JSONArray(prefs.getString("dialogue_json","[]"));for(int i=0;i<a.length();i++){JSONObject o=a.optJSONObject(i);if(o!=null&&o.optString("text","").length()>0)dialogue.add(o);}}catch(Exception ignored){}

        while(dialogue.size()>24)dialogue.remove(0);

    }

    private void saveDialogue(){
        final String serialized;
        synchronized(dialogueLock){
            JSONArray a=new JSONArray();
            for(JSONObject o:dialogue)a.put(o);
            serialized=a.toString();
        }
        try{io.execute(()->prefs.edit().putString("dialogue_json",serialized).apply());}
        catch(RejectedExecutionException ignored){}
    }

    private void addDialogue(String role,String text){

        if(text==null||text.trim().isEmpty())return;

        try{
            synchronized(dialogueLock){
                JSONObject o=new JSONObject();
                o.put("role",role);
                o.put("text",text.trim());
                dialogue.add(o);
                while(dialogue.size()>24)dialogue.remove(0);
            }
            saveDialogue();
        }catch(Exception ignored){}

    }

    private String previousUserRequest(String currentRequest){
        String current=currentRequest==null?"":currentRequest.trim();
        synchronized(dialogueLock){
            boolean skippedCurrent=false;
            for(int i=dialogue.size()-1;i>=0;i--){
                JSONObject entry=dialogue.get(i);
                if(!"user".equals(entry.optString("role",""))) continue;
                String candidate=entry.optString("text","").trim();
                if(!skippedCurrent && candidate.equalsIgnoreCase(current)){
                    skippedCurrent=true;
                    continue;
                }
                if(!candidate.isEmpty()) return candidate;
            }
        }
        return null;
    }

    private void loadMemories(){

        memories.clear();try{JSONArray a=new JSONArray(prefs.getString("memory_json","[]"));for(int i=0;i<a.length();i++){String s=a.optString(i,null);if(s!=null&&!s.isEmpty())memories.add(s);}}catch(Exception ignored){}

    }

    private void saveMemories(){JSONArray a=new JSONArray();for(String s:memories)a.put(s);prefs.edit().putString("memory_json",a.toString()).apply();}

    private boolean isExplicitCallDecisionCommand(String low){
        if(low == null) return false;
        IncomingCallCommandMatcher.Decision decision = IncomingCallCommandMatcher.match(low);
        return decision == IncomingCallCommandMatcher.Decision.ANSWER ||
            decision == IncomingCallCommandMatcher.Decision.REJECT;
    }

    private boolean isIncomingCallContextDecision(IncomingCallCommandMatcher.Decision decision){
        return decision == IncomingCallCommandMatcher.Decision.CALLER_INFO ||
            decision == IncomingCallCommandMatcher.Decision.REPEAT_PROMPT ||
            decision == IncomingCallCommandMatcher.Decision.WAIT;
    }

    private boolean isAllowedDuringIncomingCall(String low){
        if(low == null) return false;
        if(isIncomingCallContextDecision(IncomingCallCommandMatcher.match(low))) return true;

        // Strictly allow ordinary assistant and app actions while the call is ringing,
        // but keep actual call actions (answer/reject/accept/decline) gated.
        if(low.matches("^(open|launch|show|go to|take me to|navigate to)\\s+.+$")) return true;
        if(low.matches("^(home|go home|go to home|home screen|home page|homepage|main screen)$")) return true;
        if(low.matches(".*\\b(go|open|take me|navigate to|show)\\s+(to\\s+)?(home|home screen|home page|homepage|main screen)\\b.*")) return true;
        if(low.matches(".*\\b(home screen|home page|homepage|main screen)\\b.*")) return true;

        if(low.matches("^(hello|hi|hey|good morning|good afternoon|good evening|good night|how are you|how are you doing|who are you|what is your name|who developed you|who made you|who is your developer|what is your developer name|what time is it|what's the time|what is the time|what day is it|what is the date|what's the date|when were you launched|what is your launch year|when was unis launched)\\b.*")) return true;
        if(low.matches("^(who|what|when|where|why|how|tell|search|check|find|show|open|play|pause|stop|next|previous|volume up|volume down)\\b.*")) return true;

        // Do not allow explicit call actions through this path; they must be handled by the
        // dedicated answer/reject logic below.
        if(low.contains("call") && !low.matches("^(open|launch|show|go to|take me to|navigate to)\\s+.+$")) return false;

        return false;
    }

    private String incomingCallContextResponse(IncomingCallCommandMatcher.Decision decision){
        if (decision == IncomingCallCommandMatcher.Decision.REPEAT_PROMPT) {
            String callerName = prefs.getString("incoming_caller_name", "");
            return localizedFallbackCallerAnnouncement(
                isKnownCallerName(callerName) ? callerName : null,
                prefs.getString("incoming_number", "")
            );
        }

        if (decision == IncomingCallCommandMatcher.Decision.WAIT) {
            return localizedResponse(
                "Okay, I will keep it ringing. Say answer or reject when you are ready.",
                "ठीक है, कॉल बजती रहेगी। तैयार होने पर जवाब दें या अस्वीकार कहें।",
                "సరే, కాల్ రింగ్ అవుతూనే ఉంటుంది. సిద్ధమైనప్పుడు ఎత్తండి లేదా తిరస్కరించండి.",
                "சரி, அழைப்பு தொடர்ந்து ஒலிக்கும். தயாரானதும் ஏற்கவும் அல்லது நிராகரிக்கவும்."
            );
        }

        String callerName = prefs.getString("incoming_caller_name", "");
        String number = prefs.getString("incoming_number", "");
        String identity = isKnownCallerName(callerName) ? callerName : number;
        if (identity == null || identity.trim().isEmpty()) {
            identity = localizedResponse("an unknown number", "अज्ञात नंबर", "తెలియని నంబర్", "தெரியாத எண்");
        }
        return localizedResponse(
            "This call is from " + identity + ". Would you like to answer or reject it?",
            "यह कॉल " + identity + " से है। जवाब दें या अस्वीकार करें?",
            "ఈ కాల్ " + identity + " నుండి వచ్చింది. ఎత్తాలా లేదా తిరస్కరించాలా?",
            "இந்த அழைப்பு " + identity + " இலிருந்து வருகிறது. ஏற்கவா அல்லது நிராகரிக்கவா?"
        );
    }

    private boolean isKnownCallerName(String name){
        if(name==null) return false;
        String cleaned=name.trim();
        if(cleaned.isEmpty()) return false;
        String lower=cleaned.toLowerCase(Locale.US);
        return !(lower.equals("unknown") || lower.equals("unknown caller") || lower.equals("private")
            || lower.equals("private number") || lower.equals("blocked") || lower.equals("unavailable")
            || lower.contains("unknown") || lower.contains("private number") || lower.contains("blocked number"));
    }


    private boolean analyzeParagraphInBackground(String request){
        if (!LocalTextAnalysisEngine.isAutoAnalysisCandidate(request)) return false;
        io.execute(() -> {
            String answer = LocalTextAnalysisEngine.analyzeParagraph(request, language);
            if (answer == null || answer.trim().isEmpty()) return;
            mainHandler.post(() -> {
                if (!destroyed) speak(answer);
            });
        });
        return true;
    }


    public void runCommand(String text){
        runCommand(text, null);
    }

    public void runCommand(String text, String detectedLanguageTag){
        String previousCommandLanguage = commandLanguageContext.get();
        commandLanguageContext.set(resolveCommandLanguage(text, detectedLanguageTag));
        try {
            runCommandWithLanguage(text, false);
        } finally {
            if (previousCommandLanguage == null) commandLanguageContext.remove();
            else commandLanguageContext.set(previousCommandLanguage);
        }
    }

    private String resolveCommandLanguage(String text) {
        return resolveCommandLanguage(text, null);
    }

    private String resolveCommandLanguage(String text, String detectedLanguageTag) {
        return AssistantResponseLanguagePolicy.resolve(text, language, detectedLanguageTag);
    }

    private boolean tryNormalizeVoiceIntent(String transcript, String languageTag) {
        String lang = languageTag == null ? "" : languageTag.toLowerCase(Locale.ROOT);
        if (!(lang.startsWith("te") || lang.startsWith("hi") || lang.startsWith("ta")) ||
                !mayContainDeviceAction(transcript)) {
            return false;
        }
        if (!onlineAssistantAvailable() || !backendAccessEnabled()) return false;

        if (!voiceIntentRequestInFlight.compareAndSet(false, true)) return false;
        long requestGeneration = voiceIntentRequestGeneration.incrementAndGet();
        boolean callActive = isIncomingCallOverlayRequired();
        try {
            voiceIntentExecutor.execute(() -> {
                HttpURLConnection connection = null;
                String normalizedCommand = "";
                try {
                    String token = backendToken();
                    if (token == null || token.isEmpty()) throw new IOException("backend token missing");
                    JSONObject request = new JSONObject()
                            .put("transcript", transcript)
                            .put("language", lang)
                            .put("incomingCallActive", callActive);
                    connection = openBackendConnection(backendUrl() + "/api/voice/intent");
                    connection.setRequestMethod("POST");
                    connection.setDoOutput(true);
                    connection.setConnectTimeout(4000);
                    connection.setReadTimeout(9000);
                    connection.setRequestProperty("Authorization", "Bearer " + token);
                    connection.setRequestProperty("Content-Type", "application/json");
                    connection.setRequestProperty("Accept", "application/json");
                    writeJsonRequest(connection, request);

                    int status = connection.getResponseCode();
                    String body = read(status >= 400
                            ? connection.getErrorStream()
                            : connection.getInputStream());
                    if (status < 200 || status >= 300) {
                        throw new IOException("voice intent HTTP " + status);
                    }
                    normalizedCommand = validatedVoiceIntentCommand(
                            new JSONObject(body),
                            callActive
                    );
                } catch (Exception error) {
                    Log.w(TAG, "Multilingual voice intent normalization failed; using local command handling", error);
                } finally {
                    if (connection != null) connection.disconnect();
                }

                String command = normalizedCommand;
                mainHandler.post(() -> {
                    if (requestGeneration != voiceIntentRequestGeneration.get() || destroyed) return;
                    voiceIntentRequestInFlight.set(false);
                    if (("answer call".equals(command) || "reject call".equals(command)) &&
                            !isIncomingCallOverlayRequired()) {
                        runVoiceCommandWithLanguage(transcript, lang);
                        return;
                    }
                    runVoiceCommandWithLanguage(command.isEmpty() ? transcript : command, lang);
                });
            });
        } catch (RejectedExecutionException error) {
            voiceIntentRequestInFlight.set(false);
            Log.w(TAG, "Voice intent executor is unavailable; using local command handling", error);
            return false;
        }
        return true;
    }

    private void runVoiceCommandWithLanguage(String text, String languageTag) {
        String previousLanguage = commandLanguageContext.get();
        commandLanguageContext.set(languageTag);
        try {
            runCommandWithLanguage(text, true, false);
        } finally {
            if (previousLanguage == null) commandLanguageContext.remove();
            else commandLanguageContext.set(previousLanguage);
        }
    }

    private boolean mayContainDeviceAction(String transcript) {
        if (transcript == null || transcript.isEmpty()) return false;
        String normalized = transcript.toLowerCase(Locale.ROOT);
        String[] actionCues = {
                "open", "launch", "play", "music", "song",
                "खोल", "ओपन", "चलाओ", "गाना", "संगीत", "म्यूजिक", "उठाओ", "उठाइए",
                "स्वीकार", "अस्वीकार", "काटो", "कॉल", "फोन",
                "తెర", "ఓపెన్", "ప్లే", "పాట", "సంగీతం", "మ్యూజిక్", "పెట్ట", "ఎత్తు",
                "స్వీకరించు", "తిరస్కరించు", "కట్", "కాల్", "ఫోన్",
                "திற", "ஓபன்", "பாட்டு", "இசை", "போடு", "இயக்கு", "எடு", "ஏற்று",
                "நிராகரி", "கட்", "கால்", "போன்"
        };
        for (String cue : actionCues) {
            if (normalized.contains(cue)) return true;
        }
        return false;
    }

    private String validatedVoiceIntentCommand(JSONObject response, boolean callActive) {
        if (!response.optBoolean("ok", false)) return "";
        String command = response.optString("command", "").trim();
        if ("play music".equals(command)) return command;
        if (callActive && ("answer call".equals(command) || "reject call".equals(command))) {
            return command;
        }
        if (!command.regionMatches(true, 0, "open ", 0, 5) || command.length() > 85) return "";
        String target = command.substring(5).trim();
        if (target.isEmpty() || target.matches(".*[\\r\\n\\p{Cntrl}].*")) return "";
        return "open " + target;
    }

    private boolean handleBluetoothRemoteVoiceCommand(String text) {
        String request = text == null ? "" : text.toLowerCase(Locale.ROOT)
                .replaceAll("[^\\p{L}\\p{N}\\s]", " ")
                .replaceAll("\\s+", " ")
                .trim();
        request = request.replaceFirst("^(?:(?:hey|hello|hi|okay|ok)\\s+)?(?:unis|units|younis)\\s+", "")
                .replaceAll("\\bplease\\b", "").replaceAll("\\s+", " ").trim();
        if (request.isEmpty()) return false;

        boolean opensRemote = request.matches("(?:(?:open|show|launch|display|bring up)(?: the)? )?"
                + "(?:(?:unis|bluetooth|tv|mouse) )?(?:remote|remote control|tv remote|mouse remote)");
        if (opensRemote) {
            js("openBluetoothMouseRemote()");
            speak("The TV remote is open. Say pair Bluetooth mouse to connect, or ask for a remote command.");
            return true;
        }

        if (request.matches(".*\\b(pair|connect|reconnect)\\b.*")
                && request.matches(".*\\b(bluetooth|mouse|tv|remote)\\b.*")) {
            js("closeBluetoothMouseRemote(); openBluetoothRemote('mouse')");
            speak("Starting Bluetooth mouse pairing. Select UNIS Mouse on your TV or computer. The remote will open when connected.");
            return true;
        }

        if (request.matches(".*\\b(scan|find|discover)\\b.*")
                && request.matches(".*\\b(bluetooth|ble|device|devices)\\b.*")) {
            js("openBluetoothRemote('ble')");
            speak("Opening the Bluetooth LE device scanner.");
            return true;
        }

        BluetoothHidMouseRemote remote = bluetoothHidMouseRemote;
        boolean connected = remote != null && remote.isConnected();
        AndroidTvRemoteClient tvRemote = androidTvRemoteClient;
        boolean tvConnected = tvRemote != null && tvRemote.isConnected();
        if (!bluetoothRemoteVoiceContext && !connected && !tvConnected) return false;

        if (request.matches(".*\\b(help|commands|what can you do)\\b.*")
                && request.matches(".*\\b(remote|bluetooth|tv|mouse)\\b.*")) {
            speak("Say volume up or down, mute, play or pause, rewind, fast forward, back, home, menu, channel up or down, scroll up or down, show keypad, or click.");
            return true;
        }

        if (request.matches(".*\\b(keypad|number pad|numbers)\\b.*")
                && request.matches(".*\\b(show|open|hide|close|number|keypad|pad)\\b.*")) {
            boolean show = request.matches(".*\\b(show|open)\\b.*");
            js("setBluetoothRemoteKeypadVisible(" + show + ")");
            speak(show ? "Number keypad opened." : "Number keypad closed.");
            return true;
        }

        boolean explicitAppLaunch = request.matches("^(open|launch|reopen|start)\\s+.+");
        if (explicitAppLaunch) {
            if (!tvConnected) {
                boolean explicitlyTargetsTv = request.matches(
                        "^(open|launch|reopen|start)\\s+.+\\s+(?:on|in)\\s+(?:(?:my|the)\\s+)?(?:android\\s+)?tv$"
                );
                if (explicitlyTargetsTv) {
                    promptAndroidTvAppLaunchUnavailable();
                    return true;
                }
                return false;
            }
            String appLink = AndroidTvAppLinkResolver.resolve(request);
            if (appLink == null) {
                speak("I couldn't match that name to a supported Android TV app. You can say open package followed by the app's package name.");
                js("setAndroidTvRemoteStatus && setAndroidTvRemoteStatus("
                        + JSONObject.quote("App name not recognized. Try YouTube, Netflix, Prime Video, or an explicit TV app package.") + ", true)");
                return true;
            }
            if (tvRemote.launchAppLink(appLink)) {
                speak("Opening that app on the Android TV.");
            } else {
                speak("I couldn't send the app request to the Android TV. Check the Wi-Fi remote connection.");
            }
            return true;
        }

        int usage = 0;
        String action = "";
        if (request.matches(".*\\b(volume up|turn up (the )?volume|increase (the )?volume|louder)\\b.*")) {
            usage = 233; action = "Volume up";
        } else if (request.matches(".*\\b(volume down|turn down (the )?volume|decrease (the )?volume|quieter)\\b.*")) {
            usage = 234; action = "Volume down";
        } else if (request.matches(".*\\b(mute|unmute|silence)\\b.*")) {
            usage = 226; action = "Mute";
        } else if (request.matches(".*\\b(play|pause|resume|toggle playback)\\b.*")) {
            usage = 205; action = "Play or pause";
        } else if (request.matches(".*\\b(rewind|previous|skip back|go back in video)\\b.*")) {
            usage = 180; action = "Rewind";
        } else if (request.matches(".*\\b(fast forward|forward|next|skip ahead)\\b.*")) {
            usage = 179; action = "Fast forward";
        } else if (request.matches(".*\\b(closed captions|captions|subtitles)\\b.*")) {
            usage = 97; action = "Captions";
        } else if (request.matches(".*\\b(brightness up|brighter)\\b.*")) {
            usage = 111; action = "Brightness up";
        } else if (request.matches(".*\\b(brightness down|dimmer)\\b.*")) {
            usage = 112; action = "Brightness down";
        } else if (request.matches(".*\\b(channel up|next channel)\\b.*")) {
            usage = 156; action = "Channel up";
        } else if (request.matches(".*\\b(channel down|previous channel)\\b.*")) {
            usage = 157; action = "Channel down";
        } else if (request.matches(".*\\b(power|turn (the )?tv off|turn (the )?tv on)\\b.*")) {
            usage = 48; action = "Power";
        } else if (request.matches(".*\\b(back|go back)\\b.*")) {
            usage = 548; action = "Back";
        } else if (request.matches(".*\\b(home|go home)\\b.*")) {
            usage = 547; action = "Home";
        } else if (request.matches(".*\\b(menu|open menu)\\b.*")) {
            usage = 64; action = "Menu";
        }

        if (usage != 0) {
            if (!connected) {
                promptBluetoothRemoteConnection();
                return true;
            }
            remote.sendConsumerControl(usage);
            speak(action + " sent to the connected device.");
            js("setBluetoothRemoteMouseStatus(" + JSONObject.quote(action + " sent.") + ", false)");
            return true;
        }
        if (request.matches(".*\\bscroll up\\b.*")) {
            if (!connected) {
                promptBluetoothRemoteConnection();
                return true;
            }
            remote.scroll(3);
            speak("Scroll up sent.");
            return true;
        }
        if (request.matches(".*\\bscroll down\\b.*")) {
            if (!connected) {
                promptBluetoothRemoteConnection();
                return true;
            }
            remote.scroll(-3);
            speak("Scroll down sent.");
            return true;
        }
        if (request.matches(".*\\bmove (the )?(mouse|pointer|cursor) (left|right|up|down)\\b.*")) {
            if (!connected) {
                promptBluetoothRemoteConnection();
                return true;
            }
            String direction = request.replaceFirst(".*\\bmove (the )?(mouse|pointer|cursor) (left|right|up|down)\\b.*", "$3");
            int deltaX = "left".equals(direction) ? -24 : "right".equals(direction) ? 24 : 0;
            int deltaY = "up".equals(direction) ? -24 : "down".equals(direction) ? 24 : 0;
            remote.move(deltaX, deltaY);
            speak("Pointer moved " + direction + ".");
            return true;
        }
        if (request.matches(".*\\b(click|select|press ok)\\b.*")) {
            if (!connected) {
                promptBluetoothRemoteConnection();
                return true;
            }
            remote.setButton(0, true);
            remote.setButton(0, false);
            speak("Click sent.");
            return true;
        }
        return false;
    }

    private void promptBluetoothRemoteConnection() {
        js("openBluetoothMouseRemote()");
        js("setBluetoothRemoteMouseStatus("
                + JSONObject.quote("Pair UNIS Mouse with your TV or computer before sending remote commands.")
                + ", true)");
        speak("The TV remote is not connected. Say pair Bluetooth mouse and select UNIS Mouse on your TV or computer.");
    }

    private void promptAndroidTvAppLaunchUnavailable() {
        String message = "Pair Android TV Remote over Wi-Fi to open apps on the TV. The phone will not open a phone app for this command.";
        js("openBluetoothMouseRemote()");
        js("openAndroidTvRemoteSetup && openAndroidTvRemoteSetup()");
        js("setBluetoothRemoteMouseStatus(" + JSONObject.quote(message) + ", true)");
        speak("I won't open that app on your phone. Open the Android TV Wi-Fi section, scan for your TV, and pair using the code shown on its screen.");
    }

    private void runCommandWithLanguage(String text, boolean skipVoiceIntentNormalization){
        runCommandWithLanguage(text, skipVoiceIntentNormalization, true);
    }

    private void runCommandWithLanguage(
            String text,
            boolean skipVoiceIntentNormalization,
            boolean displayUserTranscript
    ){

        if(text==null)return;
        long commandDispatchStartedNanos = System.nanoTime();
        if (handleBluetoothRemoteVoiceCommand(text)) return;

        String spokenCommand=correctCommonCommandErrors(text.trim());

        if(spokenCommand.isEmpty())return;

        if ((continuous || isLiveConversationBackgroundActive()) &&
                OverlayConversationPolicy.INSTANCE.isAssistantStopCommand(spokenCommand)) {
            Log.i(TAG, "UNIS/VOICE: live conversation stop command recognized");
            stopLiveConversation();
            return;
        }

        if ("__unis_wake_greeting__".equalsIgnoreCase(spokenCommand)) {
            spokenCommand = "hello";
            listenAfterTts = true;
        }

        if (displayUserTranscript) {
            js("nativeCommand(" + JSONObject.quote(spokenCommand) + ")");
        }

        String activeCommandLanguage = commandLanguageContext.get();
        String commandLanguage = activeCommandLanguage == null
                ? resolveCommandLanguage(spokenCommand)
                : activeCommandLanguage;

        String t = MultilingualVoiceCommandNormalizer.normalizeActionCommand(spokenCommand);
        boolean normalizedActionCommand = !t.equals(spokenCommand);
        String low=t.toLowerCase(Locale.US).trim();
        boolean locallyMatchedAppCommand = AppLaunchCommandMatcher.target(t) != null;
        boolean locallyMatchedCallCommand = low.matches("^(call|phone|dial)\\s+.+$");
        if (!skipVoiceIntentNormalization &&
                !normalizedActionCommand &&
                !locallyMatchedAppCommand &&
                !locallyMatchedCallCommand &&
                tryNormalizeVoiceIntent(
                        spokenCommand,
                        activeRecognitionDetectedLanguage != null
                                ? activeRecognitionDetectedLanguage
                                : commandLanguage)) {
            return;
        }

        history.add(0,spokenCommand);

        while(history.size()>100)history.remove(history.size()-1);

        saveHistory();

        addDialogue("user",spokenCommand);

        if (incomingCallDecisionActive && !isExplicitCallDecisionCommand(low) && !isAllowedDuringIncomingCall(low)) {
            String decision = prefs.getBoolean("caller_decision_enabled", false)
            ? localizedResponse(
                "Please say answer, accept, or pick up to answer. Say reject, decline, hang up, or end call to end it.",
                "जवाब देने के लिए उठाओ या स्वीकार करो कहें। अस्वीकार करने के लिए कॉल काटो या अस्वीकार करो कहें।",
                "కాల్ ఎత్తడానికి ఎత్తు లేదా స్వీకరించు అని చెప్పండి. తిరస్కరించడానికి కట్ చేయి లేదా తిరస్కరించు అని చెప్పండి.",
                "ஏற்க எடு அல்லது ஏற்றுக்கொள் என்றும், நிராகரிக்க கால் கட் பண்ணு அல்லது நிராகரி என்றும் சொல்லுங்கள்."
            )
            : localizedResponse(
                "Please answer or end the call.",
                "कृपया कॉल उठाएँ या समाप्त करें।",
                "దయచేసి కాల్ ఎత్తండి లేదా ముగించండి.",
                "தயவுசெய்து அழைப்பை ஏற்கவும் அல்லது முடிக்கவும்."
            );
            speak(decision);
            return;
        }

        if (speakLiveSceneDimensionsIfRequested(t)) {
            return;
        }

        if (dispatchMediaGenerationRequest(t)) {
            return;
        }

        if (handleLocalAppOrMediaCommand(t)) {
            Log.i(TAG, "UNIS/VOICE: local app/media command dispatched after " +
                    ((System.nanoTime() - commandDispatchStartedNanos) / 1_000_000L) + "ms");
            return;
        }

        if (ImageSearchPolicy.isExplicitImageRequest(t)) {
            String imageQuery = ImageSearchPolicy.getSearchQuery(t);
            String response = imageQuery.isEmpty()
                ? localizedResponse(
                    "What would you like to see?",
                    "आप क्या देखना चाहेंगे?",
                    "మీరు ఏమి చూడాలనుకుంటున్నారు?",
                    "நீங்கள் எதைப் பார்க்க விரும்புகிறீர்கள்?"
                )
                : localizedResponse(
                    "I'll find relevant images and show them here.",
                    "मैं संबंधित तस्वीरें खोजकर यहाँ दिखाऊँगा।",
                    "సంబంధిత చిత్రాలను వెతికి ఇక్కడ చూపిస్తాను.",
                    "தொடர்புடைய படங்களைத் தேடி இங்கே காட்டுகிறேன்."
                );
            speak(response);
            if (!imageQuery.isEmpty()) requestImageSearch(imageQuery, t);
            return;
        }

        if (low.startsWith("call ") || low.startsWith("phone ") || low.startsWith("dial ")) {
            String target=t.replaceFirst("(?i)^(call|phone|dial)\\s+","").trim();
            Log.i(TAG, "UNIS/VOICE: call command dispatched after " +
                    ((System.nanoTime() - commandDispatchStartedNanos) / 1_000_000L) + "ms");
            callContactOrNumber(target);
            return;
        }

        boolean onlineAvailable = canAttemptAssistantBackend();
        long localRoutingStartedNanos = System.nanoTime();
        LocalAssistantRouter.Decision localDecision = normalizedActionCommand ? null : !onlineAvailable &&
            LocalTextAnalysisEngine.isAutoAnalysisCandidate(t)
            ? null
            : LocalAssistantRouter.route(
                t,
                commandLanguage,
                previousUserRequest(t),
                onlineAvailable,
                this,
                OnDeviceLanguageModel.INSTANCE.isAvailable(this)
            );
        long localRoutingElapsedMs = (System.nanoTime() - localRoutingStartedNanos) / 1_000_000L;
        if (localRoutingElapsedMs >= 40L) {
            Log.i(TAG, "UNIS/VOICE: local request routing took " + localRoutingElapsedMs +
                    "ms route=" + (localDecision == null ? "DEFERRED" : localDecision.getRoute()));
        }

        if (!pendingDangerousSmartCommand.isEmpty()) {

            if (System.currentTimeMillis() - pendingDangerousSmartCommandAt > DANGEROUS_CONFIRM_TTL) {

                pendingDangerousSmartCommand=""; pendingDangerousSmartCommandAt=0L;

            } else if (low.matches("^(yes|yeah|yep|confirm|confirmed|do it|go ahead|proceed)$")) {

                String confirmed=pendingDangerousSmartCommand; pendingDangerousSmartCommand=""; pendingDangerousSmartCommandAt=0L;

                smartCommand(confirmed,true); return;

            } else if (low.matches("^(no|nope|cancel|stop|don't|do not)$")) {

                pendingDangerousSmartCommand=""; pendingDangerousSmartCommandAt=0L;

                speak("Okay, I cancelled that action."); return;

            }

        }


        if (HomeNavigationCommandMatcher.matches(low)) {
            Intent homeIntent = new Intent(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_HOME)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            if (startIntent(homeIntent)) {
                speak(localizedResponse(
                        "Going to your home screen.",
                        "मैं होम स्क्रीन पर जा रहा हूँ।",
                        "హోమ్ స్క్రీన్‌కు వెళ్తున్నాను.",
                        "முகப்புத் திரைக்குச் செல்கிறேன்."
                ));
            }
            return;
        }


        // Common conversational commands

        if(isGreeting(low)){

            speak(greetingReply());

            return;

        }

        if(low.matches("^(who are you|who r u|who r you|who are u|tell me who you are|tell me about yourself|what are you|what is your name|what's your name|నువ్వు ఎవరు|నీ పేరు ఏమిటి|आप कौन हैं|तुम कौन हो|நீங்கள் யார்|நீ யார்)\\??$")){

            String teluguIdentity = gender == 2
                    ? "నేను UNIS, మీ వ్యక్తిగత AI సహాయకుడిని."
                    : "నేను UNIS, మీ వ్యక్తిగత AI సహాయకురాలిని.";
            speak(localizedResponse(
                    "I am UNIS, your personal AI assistant.",
                    "मैं UNIS हूँ, आपका व्यक्तिगत AI सहायक।",
                    teluguIdentity,
                    "நான் UNIS, உங்கள் தனிப்பட்ட AI உதவியாளர்."
            ));

            return;
        }

        if(low.matches("^(who developed you|who made you|who created you|who is your developer|who is the developer|what is your developer name|tell me your developer|మీ డెవలపర్ ఎవరు)\\??$")){

            showDeveloperDetailsInUi(low);
            speak(localizedResponse(
                    "I was developed by Madhu Veeragattu at Anithyogah Tech Solutions.",
                    "मुझे Anithyogah Tech Solutions में Madhu Veeragattu ने विकसित किया है।",
                    "Anithyogah Tech Solutions‌లో Madhu Veeragattu నన్ను అభివృద్ధి చేశారు.",
                    "Anithyogah Tech Solutions-இல் Madhu Veeragattu என்னை உருவாக்கினார்."
            ));

            return;

        }

        if(low.matches("^(when were you launched|what is your launch year|when was unis launched|when were you developed|what year were you developed|which year were you developed|which year are you developed|when was you developed|tell me development year|tell me the development year|when was the assistant developed|when was this assistant developed|what year was the assistant developed|what year was unis developed|when was unis developed|in which year were you developed|in what year were you developed|development year|assistant development year|what is your development year|మీ லాంచ் ஆண்டு என்ன|మీ లాంచ్ సంవత్సరం ఏమిటి|మీ అభివృద్ధి సంవత్సరం ఏమిటి|అసిస్టెంట్ అభివృద్ధి సంవత్సరం|మీరు ఏ సంవత్సరంలో అభివృద్ధి చేయబడ్డారు|आपका विकास वर्ष क्या है|आपको किस वर्ष विकसित किया गया|வளர்ச்சி ஆண்டு என்ன|நீங்கள் எந்த ஆண்டில் உருவாக்கப்பட்டீர்கள்)\\??$")){

            speak(localizedResponse(
                    "UNIS was developed in 2026.",
                    "UNIS को 2026 में विकसित किया गया था।",
                    "UNIS 2026లో అభివృద్ధి చేయబడింది.",
                    "UNIS 2026-ஆம் ஆண்டில் உருவாக்கப்பட்டது."
            ));

            return;

        }

        if(low.matches("^(hello|hi|hey|good morning|good afternoon|good evening|good night)\\b.*")){

            speak(greetingReply());

            return;

        }

        if(low.matches("^(thank you|thanks|thank u|thanks a lot|thank you very much|many thanks|thank you so much|dhanyavad|shukriya|dhanyavaad|ధన్యవాదాలు|నమస్కారం|కృతజ్ఞతలు|மிக்க நன்றி|நன்றி|thanks a ton)\\b.*")){

            speak(localizedResponse(
                    "You’re welcome! I’m always happy to help.",
                    "आपका स्वागत है! मैं हमेशा मदद के लिए तैयार हूँ।",
                    "సరే! నేను ఎప్పుడూ సహాయం చేయడానికి సిద్ధంగా ఉన్నాను.",
                    "வரவேற்கிறேன்! எப்போதும் உதவத் தயார்."
            ));

            return;

        }

        if(handleCombinedGeneralQuestions(low)){
            return;
        }

        if(handleLocalGeneralPurposeQuestion(low)){
            return;
        }

        if(low.matches(".*\\b(what(?:'s| is)\\s+)?tomorrow\\b.*") ||
           low.matches(".*\\b(what day is tomorrow|which day is tomorrow)\\b.*")){
            speakCalendarDate(1, "Tomorrow is ");
            return;
        }

        if(low.matches(".*\\b(what(?:'s| is)\\s+)?yesterday\\b.*") ||
           low.matches(".*\\b(what day was yesterday|which day was yesterday)\\b.*")){
            speakCalendarDate(-1, "Yesterday was ");
            return;
        }

        if(low.matches(".*\\b(what(?:'s| is)\\s+)?today\\b.*") ||

           low.matches(".*\\b(what day is it|what is the day|which day is today)\\b.*")){

            speak("Today is " + new SimpleDateFormat("EEEE, d MMMM yyyy",Locale.getDefault()).format(new Date()));

            return;

        }

        if (speakRequestedCalendarDate(t)) {
            return;
        }

        if(low.matches(".*\\b(what(?:'s| is) the )?(date|today's date)\\b.*")){

            speak(new SimpleDateFormat("d MMMM yyyy",Locale.getDefault()).format(new Date()));

            return;

        }

        if(low.matches(".*\\b(what(?:'s| is) the )?time\\b.*")){

            speak("The current time is " + new SimpleDateFormat("h:mm a",Locale.getDefault()).format(new Date()));

            return;

        }



        // Incoming-call actions require the user's explicit voice command.

        IncomingCallCommandMatcher.Decision callDecision = IncomingCallCommandMatcher.match(t);
        boolean explicitlyTargetsWhatsApp =
                WhatsAppCallNotificationParser.explicitlyTargetsWhatsAppCall(t);
        if ((WhatsAppCallNotificationListener.isIncomingCallActive() || explicitlyTargetsWhatsApp) &&
                (callDecision == IncomingCallCommandMatcher.Decision.ANSWER ||
                        callDecision == IncomingCallCommandMatcher.Decision.REJECT)) {
            WhatsAppCallNotificationListener.CallActionResult result =
                    WhatsAppCallNotificationListener.performActiveCallAction(
                            callDecision == IncomingCallCommandMatcher.Decision.ANSWER
                    );
            switch (result) {
                case DISPATCHED:
                    speak(callDecision == IncomingCallCommandMatcher.Decision.ANSWER
                            ? "I sent the answer request to WhatsApp."
                            : "I sent the decline request to WhatsApp.");
                    break;
                case ACTION_UNAVAILABLE:
                    speak("WhatsApp did not provide a voice answer action for this call. Please answer from WhatsApp.");
                    break;
                case FAILED:
                    speak("WhatsApp did not accept the call action. Please use the WhatsApp call screen.");
                    break;
                case NO_ACTIVE_CALL:
                    speak("I cannot detect an active WhatsApp call. Check that WhatsApp call detection and notification access are enabled.");
                    break;
            }
            return;
        }
        if (incomingCallDecisionActive && isIncomingCallContextDecision(callDecision)) {
            mainHandler.removeCallbacks(incomingCallDecisionTimeout);
            resumeCallListeningAfterTts = true;
            listenAfterTts = true;
            speak(incomingCallContextResponse(callDecision));
            return;
        }
        if (callDecision == IncomingCallCommandMatcher.Decision.ANSWER) {
            answerCurrentCall();
            return;
        }
        if (callDecision == IncomingCallCommandMatcher.Decision.REJECT) {
            rejectCurrentCall();
            return;
        }
        if (incomingCallDecisionActive && callDecision == IncomingCallCommandMatcher.Decision.AMBIGUOUS) {
            speak(localizedResponse(
                    "Please say either answer or reject, not both.",
                    "कृपया जवाब देने या अस्वीकार करने में से एक स्पष्ट आदेश दें।",
                    "దయచేసి ఎత్తండి లేదా తిరస్కరించండి అని స్పష్టంగా ఒక్కటే చెప్పండి.",
                    "ஏற்கவும் அல்லது நிராகரிக்கவும் என்பதில் ஒன்றை மட்டும் தெளிவாகச் சொல்லுங்கள்."
            ));
            return;
        }



        if(low.equals("stop")||low.contains("stop speaking")||low.contains("be quiet")){

            stopVoice(); speak("Okay.");

            return;

        }



        // One-time alarm commands: "set alarm at 7:30 AM", "wake me at 6", etc.

        if(low.matches(".*\\b(set|create|make)\\s+(an?\\s+)?alarm\\b.*") ||

           low.matches(".*\\b(wake me|alarm)\\b.*\\b(at|for)\\b.*")){

            if(setVoiceAlarm(t)){

                return;

            }

            speak("I could not understand the alarm time. Try saying set alarm at 7 30 AM.");

            return;

        }



        // Timers are implemented as reminders with a timer-friendly response.

        Matcher timer=Pattern.compile("(?i)^(?:set\\s+)?timer\\s+for\\s+(\\d+)\\s*(second|seconds|minute|minutes|hour|hours)$").matcher(t);

        if(timer.find()){

            try{

                long n=Long.parseLong(timer.group(1));

                String unit=timer.group(2).toLowerCase(Locale.US);

                long mult=unit.startsWith("second")?1000L:unit.startsWith("minute")?60000L:3600000L;

                if(n>0 && n<=365L*24L && n<=Long.MAX_VALUE/mult && scheduleReminder("Timer finished.",n*mult)){

                    speak("Timer set for "+n+" "+unit+".");

                }else speak("I could not set that timer.");

            }catch(Exception e){ speak("I could not understand that timer."); }

            return;

        }



        if(low.equals("take a note")||low.equals("create a note")){

            speak("What would you like me to write down?");

            prefs.edit().putBoolean("awaiting_note",true).apply();

            return;

        }

        if(prefs.getBoolean("awaiting_note",false)){

            prefs.edit().putBoolean("awaiting_note",false).apply();

            notesDb.addNote("Quick note",t);

            speak("I saved that note.");

            return;

        }

        if(low.startsWith("create a note called ")){

            String title=t.substring("create a note called ".length()).trim();

            if(title.isEmpty()){speak("Tell me the note title.");return;}

            notesDb.addNote(title,""); speak("I created the note called "+title+"."); return;

        }

        if(low.startsWith("add ") && low.contains(" to my ") && low.endsWith(" note")){

            int at=low.indexOf(" to my ");

            String body=t.substring(4,at).trim(); String title=t.substring(at+7,t.length()-5).trim();

            if(!body.isEmpty()&&!title.isEmpty()){notesDb.appendNote(title,body);speak("I added that to your "+title+" note.");}else speak("I could not understand the note.");

            return;

        }

        if(low.equals("show my notes")||low.equals("list my notes")){

            speak(notesDb.summary()); return;

        }

        if(low.startsWith("delete my ") && low.endsWith(" note")){

            String title=t.substring(10,t.length()-5).trim();

            if(notesDb.deleteNote(title))speak("I deleted your "+title+" note.");else speak("I could not find that note.");

            return;

        }



        if(low.startsWith("remember ")){

            String m=t.substring(9).trim();

            if(m.isEmpty()){speak("Tell me what to remember.");return;}

            if(!memories.contains(m))memories.add(0,m);

            while(memories.size()>50)memories.remove(memories.size()-1);

            saveMemories();js("refreshMemory()");speak("I remembered that.");return;

        }

        if(low.contains("forget everything")||low.contains("clear memory")){

            memories.clear();saveMemories();js("refreshMemory()");speak("I cleared my saved memories.");return;

        }

        if(low.contains("recall memory")||low.contains("what do you remember")||low.contains("list memories")){

            if(memories.isEmpty())speak("I don't have any saved memories yet.");

            else speak("I remember "+String.join(". ",memories.subList(0,Math.min(5,memories.size())))+".");

            return;

        }

        if (localDecision == null && !normalizedActionCommand) {
            analyzeParagraphInBackground(t);
            return;
        }
        LocalAssistantRouter.Route localRoute = localDecision == null ? null : localDecision.getRoute();
        if (localRoute == LocalAssistantRouter.Route.ON_DEVICE_AI) {
            answerWithOnDeviceModel(t, commandLanguage, onlineAvailable);
            return;
        }
        if (localDecision != null && (localRoute == LocalAssistantRouter.Route.LOCAL_CALCULATION ||
            localRoute == LocalAssistantRouter.Route.LOCAL_KNOWLEDGE ||
                localRoute == LocalAssistantRouter.Route.LOCAL_PROBLEM_SOLVING ||
                localRoute == LocalAssistantRouter.Route.LOCAL_CONTENT ||
                localRoute == LocalAssistantRouter.Route.LOCAL_PREDICTION ||
                localRoute == LocalAssistantRouter.Route.CLARIFICATION)) {
            speak(localDecision.getAnswer());
            return;
        }



        Matcher absRem=Pattern.compile("(?i)^remind me (?:tomorrow\\s+)?at\\s+(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)?\\s+to\\s+(.+)$").matcher(t);

        if(absRem.find()){

            try{

                Calendar when=Calendar.getInstance();

                if(low.contains("tomorrow"))when.add(Calendar.DAY_OF_YEAR,1);

                int hour=Integer.parseInt(absRem.group(1)); int minute=absRem.group(2)==null?0:Integer.parseInt(absRem.group(2)); String ap=absRem.group(3);

                if (!ReminderTimePolicy.isValid(hour, minute, ap != null)) {
                    speak("That reminder time is invalid.");
                    return;
                }
                if(ap!=null){ if(ap.equalsIgnoreCase("pm")&&hour<12)hour+=12; if(ap.equalsIgnoreCase("am")&&hour==12)hour=0; }

                when.set(Calendar.HOUR_OF_DAY,hour);when.set(Calendar.MINUTE,minute);when.set(Calendar.SECOND,0);when.set(Calendar.MILLISECOND,0);

                if(when.getTimeInMillis()<=System.currentTimeMillis() && !low.contains("tomorrow"))when.add(Calendar.DAY_OF_YEAR,1);

                if(scheduleReminderAt(absRem.group(4).trim(),when.getTimeInMillis()))speak("Reminder set.");else speak("I could not save that reminder.");

            }catch(Exception e){speak("I could not understand that reminder.");}

            return;

        }



        Matcher rem=Pattern.compile("(?i)^remind me in (\\d+) (second|seconds|minute|minutes|hour|hours|day|days) to (.+)$").matcher(t);

        if(rem.find()){

            try{

                long n=Long.parseLong(rem.group(1));String unit=rem.group(2).toLowerCase(Locale.US);

                long mult=unit.startsWith("second")?1000L:unit.startsWith("minute")?60000L:unit.startsWith("hour")?3600000L:86400000L;

                if(n<=0||n>Long.MAX_VALUE/mult||n*mult>REMINDER_MAX_DELAY){speak("That reminder time is too large.");return;}

                if(scheduleReminder(rem.group(3).trim(),n*mult))speak("Reminder set.");else speak("I could not save that reminder.");

            }catch(Exception e){speak("I could not understand that reminder.");}

            return;

        }

        if(low.equals("list reminders")||low.contains("show reminders")){speakReminderList();return;}

        if(low.startsWith("cancel reminder ")){cancelReminderByIndex(t.substring(16).trim());return;}



        if(low.startsWith("send sms ")||low.startsWith("send message ")){

            String rest=t.replaceFirst("(?i)^send (sms|message)\\s+","").trim();

            sendSms(rest);return;

        }



        if(low.matches("^(read|show|check)\\s+(my\\s+)?(sms|messages|texts|text messages|inbox)$") || low.contains("read my messages") || low.contains("read recent messages")){

            requestReadSms(); return;

        }

        if(low.matches("^(check|show|read)\\s+(my\\s+)?(calls|call history|recent calls|missed calls)$") || low.contains("who called me")){

            requestReadCallLog(); return;

        }



        if(low.startsWith("search the web for ") || low.startsWith("google ") || low.startsWith("search web for ")){

            String q=t.replaceFirst("(?i)^(search the web for|search web for|google)\\s+","").trim();

            if(!q.isEmpty()) askBackend(q,true); else speak("Tell me what you want me to search for.");

            return;

        }

        if(isSmartCommand(low)){smartCommand(t,false);return;}

        if(low.matches("^(scan|rescan|refresh)\\s+(installed\\s+)?apps?$")||low.equals("scan device apps")||low.equals("scan apps")){

            speak("Scanning installed apps now. I will update the shared app registry and use that list for future open app commands.");

            scanInstalledApps();

            return;

        }

        if(low.matches("^(list|show)\\s+(installed\\s+)?apps?$")){

            speak("Open Settings and use App Scanner to view the installed launchable apps.");

            return;

        }

        if(low.matches("^(show|open)\\s+(unis\\s+)?(home|portal|assistant)$")){

            Intent home=new Intent(this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);startIntent(home);return;

        }

        if(low.matches(".*\\b(go|open|take me|navigate to|show)\\s+(to\\s+)?(home|home screen|home page|homepage|main screen)\\b.*") ||
           low.matches(".*\\b(home screen|home page|homepage|main screen)\\b.*")){

            Intent homeIntent=new Intent(Intent.ACTION_MAIN);
            homeIntent.addCategory(Intent.CATEGORY_HOME);
            homeIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            if(startIntent(homeIntent)) return;

            Intent launcher=new Intent(this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
            startIntent(launcher);
            return;

        }

        if(low.matches("^(scan|scan this|scan that|scan the surroundings|identify this|identify that|what am i looking at|what is this)\\??$")){
            startScanCamera();
            return;
        }

        if(handleDeviceToggleCommand(low)){
            return;
        }

        if(low.contains("wifi")){startIntent(new Intent(Settings.ACTION_WIFI_SETTINGS));speak("Opening Wi-Fi settings.");return;}

        if(low.contains("bluetooth")){startIntent(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));speak("Opening Bluetooth settings.");return;}

        if(low.contains("volume")||low.contains("mute")){if(handleVolume(low))return;}



        if (localDecision == null) {
            if (onlineAvailable) {
                boolean explicitSearch = LocalAssistantRouter.isExplicitSearchRequest(t);
                askBackend(withLiveSceneContext(t), continuous || explicitSearch);
            } else {
                speak(localizedResponse(
                    "I couldn't handle that command while offline.",
                    "ऑफ़लाइन रहते हुए मैं यह आदेश पूरा नहीं कर सका।",
                    "ఆఫ్‌లైన్‌లో ఈ ఆదేశాన్ని పూర్తి చేయలేకపోయాను.",
                    "ஆஃப்லைனில் இந்தக் கட்டளையைச் செய்ய முடியவில்லை."
                ));
            }
        } else if (localRoute == LocalAssistantRouter.Route.CONTROLLED_FALLBACK) {
            speak(localDecision.getAnswer());
        } else {
            String forwardedRequest = localDecision.getForwardedRequest();
            boolean explicitSearch = LocalAssistantRouter.isExplicitSearchRequest(t);
            askBackend(
                    withLiveSceneContext(forwardedRequest == null ? t : forwardedRequest),
                    continuous || explicitSearch);
        }

    }

    private String withLiveSceneContext(String request) {
        String scene = currentLiveSceneDescription;
        if (!continuous || scene == null || scene.trim().isEmpty()) return request;
        String requestedDimensions = ImageAnalysisOutputPolicy.requestedDimensionsDescription(
                request,
                currentLiveSceneWidth,
                currentLiveSceneHeight,
                language);
        String dimensions = requestedDimensions == null
                ? ""
                : "\nThe live camera frame resolution is " + requestedDimensions;
        return "Use this recent on-device live-camera scene description as visual context. "
                + "Answer the user's spoken question naturally, and do not claim to see details "
                + "that are not in the description.\nScene: " + scene.trim()
                + dimensions + "\nUser's question: " + request;
    }

    private boolean speakLiveSceneDimensionsIfRequested(String request) {
        if (!continuous || appConversationOverlayModeActive || !liveConversationCameraStarted) return false;
        if (!ImageAnalysisOutputPolicy.shouldIncludeDimensions(request)) return false;
        String dimensions = ImageAnalysisOutputPolicy.requestedDimensionsDescription(
                request,
                currentLiveSceneWidth,
                currentLiveSceneHeight,
                language);
        if (dimensions == null) {
            speak(localizedResponse(
                    "The camera frame is not ready yet. Please ask again in a moment.",
                    "कैमरा फ़्रेम अभी तैयार नहीं है। कृपया थोड़ी देर बाद फिर पूछें।",
                    "కెమెరా ఫ్రేమ్ ఇంకా సిద్ధంగా లేదు. దయచేసి కాసేపటికి మళ్లీ అడగండి.",
                    "கேமரா காட்சி இன்னும் தயாராகவில்லை. சிறிது நேரம் கழித்து மீண்டும் கேளுங்கள்."
            ));
        } else {
            speak(dimensions);
        }
        return true;
    }

    private void speakCalendarDate(int dayOffset, String prefix) {
        Calendar calendar = Calendar.getInstance();
        calendar.add(Calendar.DAY_OF_YEAR, dayOffset);
        speak(prefix + new SimpleDateFormat("EEEE, d MMMM yyyy", Locale.getDefault()).format(calendar.getTime()));
    }

    private boolean speakRequestedCalendarDate(String text) {
        Matcher matcher = Pattern.compile(
                "(?i)\\b(?:what(?:\\s+is|['’]s)?|which day is|tell me)\\s+(?:the\\s+)?(?:day\\s+of\\s+)?(\\d{1,2})(?:st|nd|rd|th)?(?:\\s+of)?\\s+([a-z]+)(?:\\s+(\\d{4}))?\\b"
        ).matcher(text == null ? "" : text.trim());
        if (!matcher.find()) return false;
        int day;
        try {
            day = Integer.parseInt(matcher.group(1));
        } catch (NumberFormatException e) {
            return false;
        }
        String month = matcher.group(2);
        String year = matcher.group(3);
        Calendar calendar = Calendar.getInstance();
        int selectedYear = year == null ? calendar.get(Calendar.YEAR) : Integer.parseInt(year);
        int monthIndex = -1;
        String[] months = new DateFormatSymbols(Locale.ENGLISH).getMonths();
        for (int i = 0; i < 12; i++) {
            if (months[i].toLowerCase(Locale.US).startsWith(month.toLowerCase(Locale.US))) {
                monthIndex = i;
                break;
            }
        }
        if (monthIndex < 0 || day < 1 || day > 31) return false;
        calendar.setLenient(false);
        try {
            calendar.set(selectedYear, monthIndex, day, 12, 0, 0);
            calendar.getTime();
        } catch (IllegalArgumentException e) {
            speak("That is not a valid calendar date.");
            return true;
        }
        speak(new SimpleDateFormat("EEEE, d MMMM yyyy", Locale.getDefault()).format(calendar.getTime()));
        return true;
    }


    private String correctCommonCommandErrors(String input){

        String t=input==null?"":input.trim();

        // Convert common localized voice phrases to the internal command grammar.
        // The response language remains controlled by the selected TTS locale.
        if(t.matches(".*(कॉल करो|कॉल करें|फोन करो|फोन करें).*")) t=t.replaceFirst(".*?(?:कॉल करो|कॉल करें|फोन करो|फोन करें)","call ");
        // Small, conservative corrections for frequent speech-recognition errors.

        t=t.replaceAll("(?i)^unist\\b","UNIS");

        t=t.replaceAll("(?i)\\balram\\b","alarm");

        t=t.replaceAll("(?i)\\balarmm\\b","alarm");

        t=t.replaceAll("(?i)^cal\\s+","call ");

        t=t.replaceAll("(?i)^diall\\s+","dial ");

        t=t.replaceAll("(?i)^reminder me\\b","remind me");

        // Voice commands from the overlay commonly include a polite request prefix.
        // Remove it so the existing app, call, and conversation handlers can match.
        t=t.replaceFirst("(?i)^(?:please\\s+|can you\\s+|could you\\s+|would you\\s+)", "");

        t=t.replaceAll("(?i)\\bwhats\\b","what's");

        t=t.replaceAll("\\s+"," ").trim();

        return t;

    }



    private boolean isGreeting(String low){

        return low.matches("^(hi|hello|hey|hiya|namaste|good morning|good afternoon|good evening|good night|హలో|హాయ్|నమస్తే|నమస్కారం)[.!?, ]*.*$");

    }



    private String localizedResponse(String english, String hindi, String telugu){
        String activeCommandLanguage = commandLanguageContext.get();
        String responseLanguage = activeCommandLanguage != null ? activeCommandLanguage : language;
        if(responseLanguage!=null && responseLanguage.toLowerCase(Locale.US).startsWith("te")) return telugu;
        if(responseLanguage!=null && responseLanguage.toLowerCase(Locale.US).startsWith("hi")) return hindi;
        return english;
    }

    private String localizedResponse(String english, String hindi, String telugu, String tamil){
        String activeCommandLanguage = commandLanguageContext.get();
        String responseLanguage = activeCommandLanguage != null ? activeCommandLanguage : language;
        if(responseLanguage!=null && responseLanguage.toLowerCase(Locale.US).startsWith("ta")) return tamil;
        return localizedResponse(english, hindi, telugu);
    }

    private String localizedOpening(String name){
        return localizedResponse("Opening "+name+".", "मैं "+name+" खोल रहा हूँ।",
            "నేను "+name+" తెరుస్తున్నాను.", name+"-ஐ திறக்கிறேன்.");
    }

    private String localizedCallPermission(){
        return localizedResponse("Please allow contacts access. I will continue the call automatically.",
            "कृपया संपर्कों की अनुमति दें। मैं कॉल अपने आप जारी रखूँगा।",
            "దయచేసి కాంటాక్ట్స్ అనుమతిని ఇవ్వండి. నేను కాల్‌ను స్వయంచాలకంగా కొనసాగిస్తాను.",
            "தொடர்புகளுக்கான அனுமதியை வழங்கவும். அழைப்பைத் தானாக தொடர்கிறேன்.");
    }

    private String getSavedOwnerName(){
        if (prefs == null) return "";
        String value = prefs.getString("owner_name", "");
        if (value == null) return "";
        value = value.trim().replaceAll("\\s+", " ");
        return value.isEmpty() ? "" : value;
    }

    private boolean isCallerDecisionEnabled(){
        return prefs != null &&
                prefs.getBoolean("caller_decision_enabled", false) &&
                (Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
                        checkSelfPermission(Manifest.permission.ANSWER_PHONE_CALLS) ==
                                PackageManager.PERMISSION_GRANTED);
    }

    private String greetingReply(){
        String commandLanguage = commandLanguageContext.get();
        String greetingLanguage = commandLanguage == null ? language : commandLanguage;
        return AssistantGreetingPolicy.greeting(
                getSavedOwnerName(),
                greetingLanguage,
                Calendar.getInstance().get(Calendar.HOUR_OF_DAY));
    }

    private boolean handleLocalGeneralPurposeQuestion(String low){

        if(low==null||low.trim().isEmpty()) return false;

        String q=low.trim().toLowerCase(Locale.US);

        if(q.matches(".*\\b(what is the meaning of unis|what does unis mean|meaning of unis|full form of unis|full form of the name unis|expand unis|unis full form|what does the name unis stand for|what is the meaning of the name unis|what is your meaning|what is the meaning of your name|what does your name mean|meaning of your name|explain your name meaning|explain the meaning of your name|what does unis stand for|what is unis stand for)\\b.*") ||
           (q.contains("unis") && (q.contains("mean") || q.contains("meaning") || q.contains("full form") || q.contains("stand for") || q.contains("expand"))) ||
           (q.contains("your name") && (q.contains("mean") || q.contains("meaning") || q.contains("explain")))){
            speak(localizedResponse(
                "UNIS stands for User Name Individual System. U means User, N means Name, I means Individual, and S means System.",
                "UNIS का पूरा रूप User Name Individual System है। U का अर्थ User, N का अर्थ Name, I का अर्थ Individual, और S का अर्थ System है।",
                "UNIS అంటే User Name Individual System. U అనేది User, N అనేది Name, I అనేది Individual, S అనేది System.",
                "UNIS என்பது User Name Individual System என்று பொருள். U என்பது User, N என்பது Name, I என்பது Individual, S என்பது System."
            ));
            return true;
        }

        if(q.matches(".*\\b(where are you from|where were you made|where do you come from|what is your origin|what company are you from)\\b.*")){
            speak(localizedResponse(
                "I am UNIS from Anithyogah Tech Solutions. I was developed by Madhu Veeragattu.",
                "मैं Anithyogah Tech Solutions का UNIS हूँ। मुझे मधु वीरगट्टु ने विकसित किया है।",
                "నేను Anithyogah Tech Solutions నుంచి వచ్చిన UNIS. నన్ను మధు వీరగట్టు అభివృద్ధి చేశారు.",
                "நான் Anithyogah Tech Solutions நிறுவனத்தின் UNIS. என்னை மது வீரகட்டு உருவாக்கினார்."
            ));
            return true;
        }

        if(q.matches(".*\\b(what is your specialty|what are you specialized in|what is your special feature|your specialty)\\b.*")){
            speak(localizedResponse(
                "My specialty is voice-first assistance: understanding spoken commands, speaking naturally, controlling supported phone features, and helping with calls, reminders, alarms, notes, languages, and smart devices.",
                "मेरी विशेषता वॉइस-फर्स्ट सहायता है: बोलकर दिए गए कमांड समझना, स्वाभाविक रूप से बोलना, फोन के समर्थित फीचर नियंत्रित करना और कॉल, रिमाइंडर, अलार्म, नोट्स, भाषाओं व स्मार्ट डिवाइस में मदद करना।",
                "నా ప్రత్యేకత వాయిస్ ఆధారిత సహాయం: మాట్లాడే కమాండ్లను అర్థం చేసుకోవడం, సహజంగా మాట్లాడటం, ఫోన్ ఫీచర్లను నియంత్రించడం, కాల్స్, రిమైండర్లు, అలారాలు, నోట్స్, భాషలు మరియు స్మార్ట్ డివైస్‌లలో సహాయం చేయడం.",
                "எனது சிறப்பு குரல் அடிப்படையிலான உதவி: குரல் கட்டளைகளைப் புரிந்துகொள்வது, இயல்பாகப் பேசுவது, தொலைபேசி அம்சங்களை கட்டுப்படுத்துவது, அழைப்புகள், நினைவூட்டல்கள், அலாரங்கள், குறிப்புகள், மொழிகள் மற்றும் ஸ்மார்ட் சாதனங்களில் உதவுவது."
            ));
            return true;
        }

        if(q.matches(".*\\b(tell me about this app|app information|what features do you have|list your features|what are your capabilities|what can this app do)\\b.*")){
            speak(localizedResponse(
                "UNIS is a voice-first Android assistant from Anithyogah Tech Solutions. I support voice and text commands, multilingual TTS, male and female voice profiles, app launching, alarms, reminders, notes, calls, messages, contact lookup, incoming-call overlays, caller-name announcements, local calculations, camera capture, Live Conversation, avatar touch reactions, and a Quick Settings Live shortcut.",
                "UNIS Anithyogah Tech Solutions का वॉइस-फर्स्ट Android असिस्टेंट है। इसमें वॉइस और टेक्स्ट कमांड, बहुभाषी TTS, पुरुष और महिला वॉइस प्रोफाइल, ऐप खोलना, अलार्म, रिमाइंडर, नोट्स, कॉल, संदेश, कॉन्टैक्ट खोज, इनकमिंग-कॉल ओवरले, caller-name announcement, SmartThings, कैमरा स्कैन, AI सर्वर, Live Conversation, avatar प्रतिक्रियाएँ और Quick Settings Live shortcut शामिल हैं।",
                "UNIS Anithyogah Tech Solutions యొక్క వాయిస్-ఫస్ట్ Android అసిస్టెంట్. ఇందులో వాయిస్ మరియు టెక్స్ట్ కమాండ్లు, బహుభాషా TTS, పురుష మరియు మహిళా వాయిస్ ప్రొఫైల్స్, యాప్స్, అలారాలు, రిమైండర్లు, నోట్స్, కాల్స్, మెసేజ్లు, కాంటాక్ట్ లుక్‌అప్, ఇన్‌కమింగ్ కాల్ ఓవర్లే, caller-name announcement, SmartThings, కెమెరా స్కాన్, AI సర్వర్, Live Conversation, అవతార్ స్పందనలు మరియు Quick Settings Live shortcut ఉన్నాయి.",
                "UNIS என்பது Anithyogah Tech Solutions நிறுவனத்தின் குரல் மைய Android உதவியாளர். குரல் மற்றும் உரை கட்டளைகள், பலமொழி TTS, குரல் சுயவிவரங்கள், செயலி திறப்பு, அலாரங்கள், நினைவூட்டல்கள், குறிப்புகள், அழைப்புகள், தொடர்பு தேடல், உள்வரும் அழைப்பு ஓவர்லே, SmartThings, கேமரா ஸ்கேன், AI சர்வர், Live Conversation, அவதார் செயல்பாடுகள் மற்றும் Quick Settings Live shortcut ஆகியவை உள்ளன."
            ));
            return true;
        }

        if(q.matches(".*\\b(is the server connected|is your server connected|server status|start server|do you have a server)\\b.*")){
            if (!onlineAssistantAvailable()) {
                speak("Smart Switch is using local features. " + smartSwitchMessage + ". Local commands and built-in answers remain available.");
            } else {
                speak("Local commands are handled on this device first. Online AI is ready for other questions.");
            }
            return true;
        }

        if(q.matches(".*\\b(who are you|what are you|who is unis|what is unis|tell me about yourself|what is your name|what's your name|what is the name of your assistant|what is the name of you|what is the name of your|who r u|who r you|who are u|what are u)\\b.*") ||
                q.matches(".*\\b(i am unis|my name is unis|this is unis|name of your assistant)\\b.*") ||
                (q.contains("name") && q.contains("you") && (q.contains("what") || q.contains("who")))){
            speak(localizedResponse(
                "I am UNIS from Anithyogah Tech Solutions, your personal voice assistant. I was developed by Madhu Veeragattu.",
                "मैं Anithyogah Tech Solutions का UNIS हूँ, आपका व्यक्तिगत वॉइस असिस्टेंट। मुझे मधु वीरगट्टु ने विकसित किया है।",
                "నేను Anithyogah Tech Solutions నుంచి వచ్చిన UNIS, మీ వ్యక్తిగత వాయిస్ అసిస్టెంట్. నన్ను మధు వీరగట్టు అభివృద్ధి చేశారు.",
                "நான் Anithyogah Tech Solutions நிறுவனத்தின் UNIS, உங்கள் தனிப்பட்ட குரல் உதவியாளர். என்னை மது வீரகட்டு உருவாக்கினார்."
            ));
            return true;
        }

        if(q.matches(".*\\b(how are you|how are you doing|are you okay|are you fine|how's it going|are you there|are you ready)\\b.*")){
            speak(localizedResponse(
                    "I am doing great, thank you for asking. I am here and ready to help you whenever you need me.",
                    "मैं अच्छा हूँ, पूछने के लिए धन्यवाद। मैं यहाँ हूँ और जब भी मुझे आपकी जरूरत हो, आपकी मदद के लिए तैयार हूँ।",
                    "నేను బాగా ఉన్నాను, అడిగినందుకు ధన్యవాదాలు. నేను ఇక్కడ ఉన్నాను, మీకు అవసరమైనప్పుడు సహాయానికి సిద్ధంగా ఉన్నాను."
            ));
            return true;
        }

        if(isDeveloperIdentityQuestion(q) ||
                q.matches(".*\\b(madhu veeragattu|madhu|veeragattu)\\b.*")){
            showDeveloperDetailsInUi(q);
            speak(localizedResponse(
                    "I was developed by Madhu Veeragattu at Anithyogah Tech Solutions.",
                    "मुझे Anithyogah Tech Solutions में मधु वीरगट्टु ने विकसित किया है।",
                    "నేను Anithyogah Tech Solutions లో మధు వీరగట్టు ద్వారా అభివృద్ధి చేయబడ్డాను."
            ));
            return true;
        }

        if(q.matches(".*\\b(what is your company|what company are you from|what company do you belong to|which company|what is your company name|company name|your company)\\b.*") ||
                q.matches(".*\\b(anithyogah|anithyogah tech solutions)\\b.*")){
            speak(localizedResponse(
                    "I am built by Anithyogah Tech Solutions.",
                    "मैं Anithyogah Tech Solutions द्वारा बनाया गया हूँ।",
                    "నేను Anithyogah Tech Solutions ద్వారా రూపొందించబడ్డాను."
            ));
            return true;
        }

        if(q.matches(".*\\b(what can you do|what are your features|what can you help me with|how can you help|what can you do for me)\\b.*")){
            speak(localizedResponse(
                    "I can answer built-in questions, calculate, set alarms and reminders, open installed apps, manage calls and messages, look up contacts, read notes, control supported local settings and media, use multiple languages, and work without Internet access.",
                    "मैं सामान्य सवालों के जवाब दे सकता हूँ, अलार्म और टाइमर सेट कर सकता हूँ, ऐप खोल सकता हूँ, कॉल मैनेज कर सकता हूँ, नोट पढ़ सकता हूँ, सेटिंग्स बदल सकता हूँ, और वॉइस कमांड में मदद कर सकता हूँ।",
                    "నేను సాధారణ ప్రశ్నలకు సమాధానం ఇవ్వగలను, అలారం మరియు టైమర్లు సెట్ చేయగలను, యాప్లు తెరవగలను, కాల్లను నిర్వహించగలను, నోట్‌లను చదవగలను, సెట్టింగ్లు మార్చగలను, మరియు వాయిస్ కమెండ్లలో సహాయం చేయగలను."
            ));
            return true;
        }

        if(q.matches(".*\\b(how are you|how are you doing|are you there|are you awake|are you online|are you ready)\\b.*")){
            speak(localizedResponse(
                    "I am here and ready to help. How can I assist you?",
                    "मैं यहाँ हूँ और मदद के लिए तैयार हूँ। मैं आपकी कैसे सहायता कर सकता हूँ?",
                    "నేను ఇక్కడ ఉన్నాను మరియు సహాయానికి సిద్ధంగా ఉన్నాను. నేను మీకు ఎలా సహాయం చేయగలను?"
            ));
            return true;
        }

        if(q.matches(".*\\b(hello|hi|hey|good morning|good afternoon|good evening|good night|namaste)\\b.*") && q.contains("unis")){
            speak(greetingReply());
            return true;
        }

        if(q.matches(".*\\b(what is your purpose|what do you do|why do you exist|why were you made)\\b.*")){
            speak(localizedResponse(
                    "I am designed to help you with voice commands, device control, personal assistant tasks, and quick everyday information.",
                    "मैं आपको वॉइस कमांड, डिवाइस कंट्रोल, पर्सनल असिस्टेंट कार्यों, और दैनिक जानकारी में मदद करने के लिए डिज़ाइन किया गया हूँ।",
                    "నేను మీకు వాయిస్ కమెండ్లు, డివైస్ నియంత్రణ, వ్యక్తిగత సహాయక పనులు, మరియు రోజువారీ సమాచారం అందించడానికి రూపొందించబడినవాణ్ణి."
            ));
            return true;
        }

        if(q.matches(".*\\b(what time is it|what is the time)\\b.*")){
            speak(localizedResponse(
                    new SimpleDateFormat("h:mm a",Locale.getDefault()).format(new Date()),
                    new SimpleDateFormat("h:mm a", new Locale("hi","IN")).format(new Date()),
                    new SimpleDateFormat("h:mm a", new Locale("te","IN")).format(new Date())
            ));
            return true;
        }

        if(q.matches(".*\\b(what day is it|what is the date|what date is it|today's date|today date)\\b.*")){
            speak(localizedResponse(
                    new SimpleDateFormat("EEEE, d MMMM yyyy",Locale.getDefault()).format(new Date()),
                    new SimpleDateFormat("EEEE, d MMMM yyyy", new Locale("hi","IN")).format(new Date()),
                    new SimpleDateFormat("EEEE, d MMMM yyyy", new Locale("te","IN")).format(new Date())
            ));
            return true;
        }

        if(q.matches(".*\\b(what is your favorite color|favorite color|what color do you like)\\b.*")){
            speak(localizedResponse(
                    "I like a soft cyan and blue glow, which matches the UNIS interface.",
                    "मुझे नरम साइअन और नीला प्रकाश पसंद है, जो UNIS इंटरफ़ेस से मेल खाता है।",
                    "నాకు మృదువైన సైఅన్ మరియు నీలం ప్రకాశం ఇష్టమైనది, ఇది UNIS ఇంటర్ఫేస్‌కి సరిపోతుంది."
            ));
            return true;
        }

        if(q.matches(".*\\b(what is your name|what are you called|who are you|tell me who you are)\\b.*")){
            speak(localizedResponse("I am UNIS, your personal voice assistant.", "मैं UNIS हूँ, आपका व्यक्तिगत वॉइस असिस्टेंट।", "నేను UNIS, మీ వ్యక్తిగత వాయిస్ అసిస్టెంట్."));
            return true;
        }

        if(q.matches(".*\\b(do you have a family|do you have parents|who created you|who is your family)\\b.*")){
            speak(localizedResponse(
                    "I am a digital assistant from Anithyogah Tech Solutions, developed by Madhu Veeragattu.",
                    "मैं एक डिजिटल असिस्टेंट हूँ, जिसे मधु वीरगट्टु ने बनाया है और Anithyogah Tech Solutions ने विकसित किया है।",
                    "నేను మధు వీరగట్టు రూపొందించిన డిజిటల్ అసిస్టెంట్, మరియు Anithyogah Tech Solutions నిర్మించింది."
            ));
            return true;
        }

        return false;
    }

    private boolean isDeveloperIdentityQuestion(String question) {
        if (question == null) return false;
        String normalized = question.toLowerCase(Locale.ROOT);
        boolean mentionsDeveloper = normalized.matches("(?s).*\\b(developer|creator|madhu|veeragattu)\\b.*");
        boolean asksAboutDeveloper = normalized.matches("(?s).*\\b(who|what|tell|show|more|detail|details|about|image|photo|picture|display|info)\\b.*");
        return mentionsDeveloper && asksAboutDeveloper;
    }

    private void showDeveloperDetailsInUi(String question) {
        if (question == null) return;
        String normalized = question.toLowerCase(Locale.ROOT);
        boolean asksForDetails = normalized.contains("what is your developer") ||
                normalized.matches("(?s).*\\b(more|detail|details|about|image|photo|picture|show|see|display|info)\\b.*");
        if (isDeveloperIdentityQuestion(normalized) && asksForDetails) {
            js("onNativeDeveloperDetailsRequested(" + JSONObject.quote(question) + ")");
        }
    }

    private boolean handleCombinedGeneralQuestions(String low){
        if(low==null || low.trim().isEmpty()) return false;
        String q=low.trim().toLowerCase(Locale.US);
        boolean hasSeparator=q.matches(".*(?:\\band\\b|\\balso\\b|\\?|,).*" );
        if(!hasSeparator) return false;

        ArrayList<String> answers=new ArrayList<>();
        if(q.matches(".*\\b(who are you|what are you|who is unis|what is unis|tell me about yourself|what is your name|what's your name)\\b.*"))
            answers.add(localizedResponse("I am UNIS, your personal voice assistant.","मैं UNIS हूँ, आपका व्यक्तिगत वॉइस असिस्टेंट।","నేను UNIS, మీ వ్యక్తిగత వాయిస్ అసिस्टెంట్."));
        if(q.matches(".*\\b(where are you from|where were you made|where do you come from|what is your origin)\\b.*"))
                    answers.add(localizedResponse("I am from Anithyogah Tech Solutions.","मैं Anithyogah Tech Solutions से हूँ।","నేను Anithyogah Tech Solutions నుంచి వచ్చాను."));
        if(q.matches(".*\\b(who developed you|who built you|who made you|who created you|who is your developer|who is your creator|your developer|developer name)\\b.*"))
            answers.add(localizedResponse("I was developed by Madhu Veeragattu at Anithyogah Tech Solutions.","मुझे Anithyogah Tech Solutions में मधु वीरगट्टु ने विकसित किया है।","Anithyogah Tech Solutions లో మధు వీరగట్టు నన్ను అభివృద్ధి చేశారు."));
        if(q.matches(".*\\b(what can you do|what are your features|what can you help me with|how can you help|what is your purpose|what do you do)\\b.*"))
            answers.add(localizedResponse("I can answer questions, open apps, control supported device settings, and manage alarms, reminders, calls, notes, and voice tasks.","मैं सवालों के जवाब दे सकता हूँ, ऐप खोल सकता हूँ, समर्थित डिवाइस सेटिंग्स नियंत्रित कर सकता हूँ और अलार्म, रिमाइंडर, कॉल, नोट्स व वॉइस कार्य संभाल सकता हूँ।","నేను ప్రశ్నలకు సమాధానం ఇవ్వగలను, యాప్లు తెరవగలను, మద్దతు ఉన్న పరికర సెట్టింగ్లను నియంత్రించగలను, అలారాలు, రిమైండర్లు, కాల్స్, నోట్స్ మరియు వాయిస్ పనులను నిర్వహించగలను."));
        if(q.matches(".*\\b(how are you|how are you doing|are you there|are you awake|are you online|are you ready|how's it going|are you okay)\\b.*"))
            answers.add(localizedResponse("I am doing great, thank you for asking. I am here and ready to help you.","मैं अच्छा हूँ, पूछने के लिए धन्यवाद। मैं यहाँ हूँ और आपकी मदद के लिए तैयार हूँ।","నేను బాగా ఉన్నాను, అడిగినందుకు ధన్యవాదాలు. నేను ఇక్కడ ఉన్నాను మరియు మీకు సహాయం చేయడానికి సిద్ధంగా ఉన్నాను."));
        if(answers.size()<2) return false;
        speak(String.join(" ",answers));
        return true;
    }



    private boolean setVoiceAlarm(String text){

        Matcher m=Pattern.compile("(?i)\\b(?:set\\s+)?(?:alarm|wake me)\\b(?:\\s+(?:at|for))?\\s+(\\d{1,2})(?::|\\s+)?(\\d{2})?\\s*(am|pm)?\\b").matcher(text);

        if(!m.find())return false;

        try{

            int hour=Integer.parseInt(m.group(1));

            int minute=m.group(2)==null?0:Integer.parseInt(m.group(2));

            String ap=m.group(3);

            if (!ReminderTimePolicy.isValid(hour, minute, ap != null)) return false;

            if(ap!=null){
                if("pm".equalsIgnoreCase(ap)&&hour<12)hour+=12;

                if("am".equalsIgnoreCase(ap)&&hour==12)hour=0;
            }



            Calendar when=Calendar.getInstance();

            when.set(Calendar.HOUR_OF_DAY,hour);

            when.set(Calendar.MINUTE,minute);

            when.set(Calendar.SECOND,0);

            when.set(Calendar.MILLISECOND,0);

            if(when.getTimeInMillis()<=System.currentTimeMillis())when.add(Calendar.DAY_OF_YEAR,1);



            long alarmWhen=when.getTimeInMillis();

            if(Build.VERSION.SDK_INT>=31){

                AlarmManager am=(AlarmManager)getSystemService(ALARM_SERVICE);

                if(!am.canScheduleExactAlarms()){

                    prefs.edit().putLong("pending_alarm_when",alarmWhen).putString("pending_alarm_text","Alarm").apply();

                    try{ startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,Uri.parse("package:"+getPackageName()))); }catch(Exception ignored){}

                    String shown=new SimpleDateFormat("h:mm a",Locale.getDefault()).format(when.getTime());

                    speak("Exact alarm permission is required for an accurate alarm at "+shown+". Please allow it, and I will finish setting the alarm.");

                    return true;

                }

            }

            if(scheduleReminderAt("Alarm",alarmWhen)){

                String shown=new SimpleDateFormat("h:mm a",Locale.getDefault()).format(when.getTime());

                speak("Alarm set for "+shown+".");

                return true;

            }

        }catch(Exception ignored){}

        return false;

    }



    private boolean scheduleReminderAt(String text,long when){

        if(when<=System.currentTimeMillis())return false;

        int id=nextReminderId();

        AlarmManager am=(AlarmManager)getSystemService(ALARM_SERVICE);

        Intent i=new Intent(this,ReminderReceiver.class).putExtra("text",text).putExtra("reminder_id",id);

        PendingIntent pi=PendingIntent.getBroadcast(this,id,i,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);

        boolean alarm="Alarm".equalsIgnoreCase(text);

        if(alarm){

            Intent show=new Intent(this,MainActivity.class).setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);

            PendingIntent showPi=PendingIntent.getActivity(this,id,show,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);

            am.setAlarmClock(new AlarmManager.AlarmClockInfo(when,showPi),pi);

        }else if(Build.VERSION.SDK_INT>=31 && am.canScheduleExactAlarms()){

            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,when,pi);

        }else if(Build.VERSION.SDK_INT>=23){

            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,when,pi);

        }else{

            am.set(AlarmManager.RTC_WAKEUP,when,pi);

        }

        try{

            JSONArray a=new JSONArray(prefs.getString("reminders","[]"));

            JSONObject r=new JSONObject();r.put("id",id);r.put("when",when);r.put("text",text);a.put(r);

            if(!prefs.edit().putString("reminders",a.toString()).commit()){

                am.cancel(pi);

                return false;

            }

            return true;

        }catch(Exception e){am.cancel(pi);return false;}

    }



    private String normalizeContactQuery(String value){
        if(value==null)return "";
        String normalized=value.trim();
        normalized=normalized.replaceAll("(?i)^(call|dial|phone|call to|dial to|make a call to|make call to)\\s+","");
        normalized=normalized.replaceAll("(?i)\\b(now|please|right now|immediately|to)\\b", " ");
        normalized=normalized.replaceAll("[^a-zA-Z0-9+\\s]", " ");
        normalized=normalized.replaceAll("\\s+", " ").trim();
        return normalized;
    }

    private boolean matchesContactName(String query, String contactName){
        if(query==null||contactName==null)return false;
        String q=normalizeContactQuery(query).toLowerCase(Locale.US);
        String c=contactName.toLowerCase(Locale.US).replaceAll("[^a-z0-9]+"," ").trim();
        if(q.isEmpty()||c.isEmpty())return false;
        if(q.equals(c))return true;
        if(c.contains(q))return true;
        String[] qWords=q.split(" ");
        int hits=0;
        for(String w:qWords){ if(w.length()<=1) continue; if(c.contains(w)) hits++; }
        return hits >= Math.max(1, Math.min(2, qWords.length));
    }

    private void callContactOrNumber(String target){

        if(target==null||target.trim().isEmpty()){speak("Please tell me a phone number or contact name.");return;}

        String cleaned=normalizeContactQuery(target);
        String number=cleaned.replaceAll("[^0-9+]","");

        if(number.length()>=7){
            placePhoneCall(number,cleaned);
            return;
        }

        if(Build.VERSION.SDK_INT>=23 && checkSelfPermission(Manifest.permission.READ_CONTACTS)!=PackageManager.PERMISSION_GRANTED){
            prefs.edit().putString("pending_call_target",target).apply();
            ActivityCompat.requestPermissions(this,new String[]{Manifest.permission.READ_CONTACTS},REQ_CONTACTS);
            speak(localizedCallPermission());
            return;
        }

        contactLookupExecutor.execute(()->{
            List<String> matches=findContactNumbers(cleaned);
            runOnUiThread(()->{
                if(matches.isEmpty()){
                    speak("I could not find "+cleaned+" in your contacts.");
                    return;
                }
                // Prefer the best saved contact match and auto-select its primary/default device number.
                // This avoids asking the user to choose when the target is a single person with multiple
                // numbers saved on the phone and keeps lookups limited to the local device contact database.
                placePhoneCall(matches.get(0),cleaned);
            });
        });

    }



    private String findContactName(String number){

        if(number==null||number.trim().isEmpty()) return null;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M &&
            checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return null;
        if (prefs != null && !prefs.getBoolean("contacts_access_enabled", true)) return null;

        Cursor c=null;

        try{

            Uri filterUri = Uri.withAppendedPath(
                    ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                    Uri.encode(number.trim()));
            c=getContentResolver().query(filterUri,
                new String[]{ContactsContract.PhoneLookup.DISPLAY_NAME},null,null,null);
            if(c!=null && c.moveToFirst()) {
                String name=c.getString(0);
                if(isKnownCallerName(name)) return name.trim();
            }

        }catch(Exception ignored){}finally{if(c!=null)c.close();}

        String digits=number.replaceAll("[^0-9]","");
        if(digits.isEmpty()) return null;
        c=null;
        try{
            c=getContentResolver().query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                new String[]{ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER},null,null,null);
            while(c!=null && c.moveToNext()){
                String contactNumber=c.getString(1);
                if(contactNumber==null) continue;
                String contactDigits=contactNumber.replaceAll("[^0-9]","");
                boolean same=PhoneNumberUtils.compare(number, contactNumber) || contactDigits.equals(digits);
                if(!same && contactDigits.length()>=10 && digits.length()>=10){
                    same=contactDigits.substring(contactDigits.length()-10)
                        .equals(digits.substring(digits.length()-10));
                }
                if(same){
                    String name=c.getString(0);
                    if(isKnownCallerName(name)) return name.trim();
                }
            }
        }catch(Exception ignored){}finally{if(c!=null)c.close();}
        return null;

    }



    private String findContactNumber(String name){
        List<String> matches = findContactNumbers(name);
        return matches.isEmpty() ? null : matches.get(0);
    }

    private List<String> findContactNumbers(String name){

        String query=normalizeContactQuery(name);
        if(query.isEmpty())return Collections.emptyList();

        LinkedHashMap<String, LinkedHashSet<String>> byDisplayName = new LinkedHashMap<>();

        try{
            Uri filterUri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(query));
            try(Cursor c=getContentResolver().query(filterUri,
                    new String[]{ContactsContract.PhoneLookup.NUMBER, ContactsContract.PhoneLookup.DISPLAY_NAME},
                    null, null, ContactsContract.PhoneLookup.DISPLAY_NAME+" ASC")){
                if(c!=null){
                    while(c.moveToNext()){
                        String n=c.getString(0);
                        String displayName=c.getString(1);
                        if(n!=null && !n.trim().isEmpty() && displayName != null && matchesContactName(query, displayName)){
                            byDisplayName.computeIfAbsent(displayName.trim(), k -> new LinkedHashSet<>()).add(n.trim());
                        }
                    }
                }
            }

            if (byDisplayName.isEmpty()) {
                try(Cursor c=getContentResolver().query(
                        ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                        new String[]{ContactsContract.CommonDataKinds.Phone.NUMBER, ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME},
                        ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME+" LIKE ?",
                        new String[]{"%"+query+"%"},
                        ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME+" ASC")){
                    if(c!=null){
                        while(c.moveToNext()){
                            String n=c.getString(0);
                            String displayName=c.getString(1);
                            if(n!=null&&!n.trim().isEmpty() && displayName != null && matchesContactName(query, displayName)){
                                byDisplayName.computeIfAbsent(displayName.trim(), k -> new LinkedHashSet<>()).add(n.trim());
                            }
                        }
                    }
                }
            }

        }catch(Exception e){
            Log.w(TAG,"Contact lookup failed for "+query,e);
        }

        if(byDisplayName.isEmpty()){
            return Collections.emptyList();
        }

        List<Map.Entry<String, LinkedHashSet<String>>> entries = new ArrayList<>(byDisplayName.entrySet());
        entries.sort((left, right) -> {
            int leftScore = scoreContactMatch(query, left.getKey());
            int rightScore = scoreContactMatch(query, right.getKey());
            if (leftScore != rightScore) return Integer.compare(rightScore, leftScore);
            return Integer.compare(left.getValue().size(), right.getValue().size());
        });

        // Prefer the single best exact or closest contact match and return its saved numbers.
        // This avoids ambiguity when a person has multiple phone numbers saved on the device.
        LinkedHashSet<String> preferredNumbers = entries.get(0).getValue();
        ArrayList<String> result = new ArrayList<>(preferredNumbers);
        if (result.size() > 1) {
            result.sort((a, b) -> Integer.compare(b.length(), a.length()));
        }
        return result;
    }

    private int scoreContactMatch(String query, String displayName){
        String normalizedQuery = normalizeContactQuery(query).toLowerCase(Locale.US);
        String normalizedName = normalizeContactQuery(displayName).toLowerCase(Locale.US);
        if (normalizedQuery.isEmpty() || normalizedName.isEmpty()) return 0;
        if (normalizedQuery.equals(normalizedName)) return 100;
        if (normalizedName.startsWith(normalizedQuery) || normalizedName.endsWith(normalizedQuery)) return 70;
        String[] queryWords = normalizedQuery.split(" ");
        int hits = 0;
        for (String word : queryWords) {
            if (word.length() <= 1) continue;
            if (normalizedName.contains(word)) hits++;
        }
        return hits == 0 ? 0 : Math.min(60, hits * 20);
    }



    private void placePhoneCall(String number){
        placePhoneCall(number,"");
    }

    private void placePhoneCall(String number,String spokenLabel){

        String clean=number.replaceAll("[^0-9+#*]","");

        if(clean.length()<7){speak("That does not look like a valid phone number.");return;}

        if(Build.VERSION.SDK_INT>=23 && checkSelfPermission(Manifest.permission.CALL_PHONE)!=PackageManager.PERMISSION_GRANTED){

            ActivityCompat.requestPermissions(this,new String[]{Manifest.permission.CALL_PHONE},REQ_CALL);

            prefs.edit().putString("pending_call_number",clean).putString("pending_call_label",spokenLabel==null?"":spokenLabel.trim()).apply();

            speak("Please allow phone permission. I will continue the call automatically.");

            return;

        }

        try{
            String destination=(spokenLabel==null||spokenLabel.trim().isEmpty())?clean:spokenLabel.trim();
            pendingPhoneCallNumber = clean;
            pendingPhoneCallLabel = destination;
            speak("Calling "+destination+".", true);

        }catch(SecurityException e){

            try{
                startActivity(new Intent(Intent.ACTION_DIAL,Uri.parse("tel:"+Uri.encode(clean))));
                speak("Opening the dialer.");
            }catch(Exception dialFail){
                speak("I could not place that call.");
            }

        }catch(Exception e){

            speak("I could not place that call.");

        }

    }

    private void launchPendingPhoneCall(){
        String number = pendingPhoneCallNumber;
        String label = pendingPhoneCallLabel;
        if(number == null || number.trim().isEmpty()) return;
        pendingPhoneCallNumber = null;
        pendingPhoneCallLabel = null;
        try{
            startActivity(new Intent(Intent.ACTION_CALL,Uri.parse("tel:"+Uri.encode(number))));
            Log.i(TAG,"UNIS/CALL_AUDIO: call launched after confirmation speech completed for "+label);
        }catch(SecurityException e){
            try{
                startActivity(new Intent(Intent.ACTION_DIAL,Uri.parse("tel:"+Uri.encode(number))));
            }catch(Exception dialFail){
                Log.w(TAG,"UNIS: unable to open dialer after call confirmation",dialFail);
            }
        }catch(Exception e){
            Log.w(TAG,"UNIS: unable to place pending phone call",e);
        }
    }



    private boolean isSmartCommand(String low){

        if(low.contains("smartthings"))return true;

        if(low.equals("list devices")||low.equals("show devices")||low.equals("refresh devices"))return true;

        return low.matches(".*\\b(turn|switch|set|dim|brighten|lock|unlock|open|close)\\b.*\\b(light|lights|plug|plugs|switch|switches|fan|fans|thermostat|heater|cooler|door|lock|locks)\\b.*")||low.matches(".*\\b(temperature|brightness)\\b.*");

    }



    private boolean handleVolume(String low){

        AudioManager am=(AudioManager)getSystemService(AUDIO_SERVICE);
        if(am==null){speak("Media volume controls are unavailable on this device.");return true;}
        int max=am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);Matcher m=Pattern.compile("(?:volume|set volume)\\s*(?:to)?\\s*(\\d{1,3})\\s*%?").matcher(low);

        if(m.find()){int pct=Math.max(0,Math.min(100,Integer.parseInt(m.group(1))));am.setStreamVolume(AudioManager.STREAM_MUSIC,Math.round(max*pct/100f),AudioManager.FLAG_SHOW_UI);speak("Volume set to "+pct+" percent.");return true;}

        if(low.contains("volume up")){am.adjustStreamVolume(AudioManager.STREAM_MUSIC,AudioManager.ADJUST_RAISE,AudioManager.FLAG_SHOW_UI);return true;}if(low.contains("volume down")){am.adjustStreamVolume(AudioManager.STREAM_MUSIC,AudioManager.ADJUST_LOWER,AudioManager.FLAG_SHOW_UI);return true;}

        if(low.contains("unmute")){am.adjustStreamVolume(AudioManager.STREAM_MUSIC,AudioManager.ADJUST_UNMUTE,AudioManager.FLAG_SHOW_UI);return true;}

        if(low.contains("mute")){am.adjustStreamVolume(AudioManager.STREAM_MUSIC,AudioManager.ADJUST_MUTE,AudioManager.FLAG_SHOW_UI);return true;}

        return false;

    }



    private void requestReadSms(){

        if(Build.VERSION.SDK_INT<23 || checkSelfPermission(Manifest.permission.READ_SMS)==PackageManager.PERMISSION_GRANTED){readRecentMessages(5);return;}

        ActivityCompat.requestPermissions(this,new String[]{Manifest.permission.READ_SMS},REQ_SMS);

        speak("Please allow SMS access so I can read your recent messages.");

    }

    private void requestReadCallLog(){

        if (!isDefaultAssistant()) {
            speak("Recent call history requires UNIS to be selected as your default Assistant. No call-history permission was requested.");
            return;
        }

        if(Build.VERSION.SDK_INT<23 || checkSelfPermission(Manifest.permission.READ_CALL_LOG)==PackageManager.PERMISSION_GRANTED){readRecentCalls(5);return;}

        ActivityCompat.requestPermissions(this,new String[]{Manifest.permission.READ_CALL_LOG},REQ_CALL_LOG);

        speak("Please allow call history access so I can check your recent calls.");

    }

    private void readRecentMessages(int limit){

        io.execute(()->{

            StringBuilder b=new StringBuilder(); int count=0;

            try(Cursor c=getContentResolver().query(android.provider.Telephony.Sms.Inbox.CONTENT_URI,new String[]{"address","body","date"},null,null,"date DESC")){

                if(c!=null)while(c.moveToNext()&&count<limit){String from=c.getString(0);String body=c.getString(1);long date=c.getLong(2);String when=new SimpleDateFormat("h:mm a",Locale.getDefault()).format(new Date(date));b.append("Message from ").append(from==null?"unknown":from).append(" at ").append(when).append(": ").append(body==null?"":body).append(". ");count++;}

            }

            final String result=count==0?"I couldn't find any recent messages.":"Here are your latest "+count+" messages. "+b;

            runOnUiThread(()->speak(result));

        });

    }

    private void readRecentCalls(int limit){

        io.execute(()->{

            StringBuilder b=new StringBuilder(); int count=0;

            try(Cursor c=getContentResolver().query(android.provider.CallLog.Calls.CONTENT_URI,new String[]{"number","type","date","duration"},null,null,"date DESC")){

                if(c!=null)while(c.moveToNext()&&count<limit){String number=c.getString(0);int type=c.getInt(1);long date=c.getLong(2);String when=new SimpleDateFormat("h:mm a",Locale.getDefault()).format(new Date(date));String kind=type==android.provider.CallLog.Calls.MISSED_TYPE?"missed call":type==android.provider.CallLog.Calls.INCOMING_TYPE?"incoming call":"outgoing call";String name=findContactName(number);String destination=name==null||name.trim().isEmpty()?(number==null?"unknown":number):name; b.append(kind).append(" from ").append(destination).append(" at ").append(when).append(". ");count++;}

            }

            final String result=count==0?"I couldn't find any recent calls.":"Here are your latest "+count+" calls. "+b;

            runOnUiThread(()->speak(result));

        });

    }



    private void sendSms(String rest){

        Matcher sm=Pattern.compile("^([+0-9][0-9 -]{6,})\\s+(.+)$").matcher(rest);

        if(sm.find()){String number=sm.group(1).replaceAll("\\s","");openSmsComposer(number,sm.group(2));return;}

        int split=rest.indexOf(' ');

        if(split<1){speak("Tell me the contact and message.");return;}

        String target=rest.substring(0,split).trim();String message=rest.substring(split+1).trim();

        if(Build.VERSION.SDK_INT>=23 && checkSelfPermission(Manifest.permission.READ_CONTACTS)!=PackageManager.PERMISSION_GRANTED){prefs.edit().putString("pending_sms_target",target).putString("pending_sms_body",message).apply();ActivityCompat.requestPermissions(this,new String[]{Manifest.permission.READ_CONTACTS},REQ_CONTACTS);speak("Please allow contacts access so I can find that person.");return;}

        io.execute(()->{String found=findContactNumber(target);runOnUiThread(()->{if(found==null){speak("I could not find "+target+" in your contacts.");return;}openSmsComposer(found,message);});});

    }

    private void openSmsComposer(String number,String body){

        try{Intent in=new Intent(Intent.ACTION_SENDTO,Uri.parse("smsto:"+Uri.encode(number)));in.putExtra("sms_body",body);startIntent(in);speak("Opening messages with the SMS prepared.");}catch(Exception e){speak("I could not open messages for that contact.");}

    }



    private boolean scheduleReminder(String text,long delay){

        long when=System.currentTimeMillis()+Math.max(REMINDER_MIN_DELAY,delay);int id=nextReminderId();

        AlarmManager am=(AlarmManager)getSystemService(ALARM_SERVICE);Intent i=new Intent(this,ReminderReceiver.class).putExtra("text",text).putExtra("reminder_id",id);PendingIntent pi=PendingIntent.getBroadcast(this,id,i,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);

        if(Build.VERSION.SDK_INT>=31 && am.canScheduleExactAlarms())am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,when,pi);else if(Build.VERSION.SDK_INT>=23)am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,when,pi);else am.set(AlarmManager.RTC_WAKEUP,when,pi);

        try{JSONArray a=new JSONArray(prefs.getString("reminders","[]"));JSONObject r=new JSONObject();r.put("id",id);r.put("when",when);r.put("text",text);a.put(r);if(!prefs.edit().putString("reminders",a.toString()).commit()){am.cancel(pi);return false;}return true;}catch(Exception e){am.cancel(pi);return false;}

    }

    private int nextReminderId(){for(int n=0;n<100;n++){int id=random.nextInt(0x7fffffff)+1;try{JSONArray a=new JSONArray(prefs.getString("reminders","[]"));boolean used=false;for(int i=0;i<a.length();i++)if(a.optJSONObject(i)!=null&&a.optJSONObject(i).optInt("id",-1)==id){used=true;break;}if(!used)return id;}catch(Exception ignored){return id;}}throw new IllegalStateException("no reminder id");}

    private void speakReminderList(){try{JSONArray a=new JSONArray(prefs.getString("reminders","[]"));if(a.length()==0){speak("You have no active reminders.");return;}StringBuilder s=new StringBuilder("You have ").append(a.length()).append(" active reminder").append(a.length()==1?".":"s.");for(int i=0;i<Math.min(5,a.length());i++){JSONObject r=a.optJSONObject(i);s.append(" ").append(i+1).append(": ").append(r.optString("text","reminder")).append(".");}speak(s.toString());}catch(Exception e){speak("I could not read the reminders.");}}

    private void cancelReminderByIndex(String raw){try{int index=Integer.parseInt(raw)-1;JSONArray a=new JSONArray(prefs.getString("reminders","[]"));if(index<0||index>=a.length()){speak("That reminder number does not exist.");return;}JSONObject r=a.getJSONObject(index);int id=r.getInt("id");Intent i=new Intent(this,ReminderReceiver.class);PendingIntent pi=PendingIntent.getBroadcast(this,id,i,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);((AlarmManager)getSystemService(ALARM_SERVICE)).cancel(pi);removePersistedReminder(this,id);speak("Reminder cancelled.");}catch(Exception e){speak("Say cancel reminder followed by its number.");}}

    public static void reschedulePersistedReminders(Context context){try{SharedPreferences p=context.getSharedPreferences(PREFS,Context.MODE_PRIVATE);JSONArray src=new JSONArray(p.getString("reminders","[]"));JSONArray keep=new JSONArray();AlarmManager am=(AlarmManager)context.getSystemService(Context.ALARM_SERVICE);long now=System.currentTimeMillis();for(int i=0;i<src.length();i++){JSONObject r=src.optJSONObject(i);if(r==null)continue;long when=r.optLong("when",0);int id=r.optInt("id",-1);if(id<1||when<=now)continue;keep.put(r);Intent in=new Intent(context,ReminderReceiver.class).putExtra("text",r.optString("text","UNIS reminder")).putExtra("reminder_id",id);PendingIntent pi=PendingIntent.getBroadcast(context,id,in,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);if("Alarm".equalsIgnoreCase(r.optString("text",""))){Intent show=new Intent(context,MainActivity.class).setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);PendingIntent showPi=PendingIntent.getActivity(context,id,show,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);am.setAlarmClock(new AlarmManager.AlarmClockInfo(when,showPi),pi);}else if(Build.VERSION.SDK_INT>=31 && am.canScheduleExactAlarms())am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,when,pi);else if(Build.VERSION.SDK_INT>=23)am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,when,pi);else am.set(AlarmManager.RTC_WAKEUP,when,pi);}p.edit().putString("reminders",keep.toString()).apply();}catch(Exception ignored){}}

    public static void removePersistedReminder(Context context,int id){try{SharedPreferences p=context.getSharedPreferences(PREFS,Context.MODE_PRIVATE);JSONArray src=new JSONArray(p.getString("reminders","[]"));JSONArray dst=new JSONArray();for(int i=0;i<src.length();i++){JSONObject r=src.optJSONObject(i);if(r!=null&&r.optInt("id",-1)!=id)dst.put(r);}p.edit().putString("reminders",dst.toString()).apply();}catch(Exception ignored){}}

    // Restore settings that were put into 'sleep mode' if the scheduled until time has passed.
    public static void restoreSleepSettingsIfDue(Context context){
        try{
            // Placeholder implementation: if a real restore is required, implement idempotent logic here.
            // Currently no-op to satisfy callers (prevents compile errors).
        }catch(Exception ignored){}
    }



    private static class AppEntry{

        final String label, packageName;

        AppEntry(String label,String packageName){this.label=label;this.packageName=packageName;}

    }



    private String appKey(String value){

        return AppSearchPolicy.key(value);

    }



    private String normalizeAppQuery(String raw){

        return AppSearchPolicy.normalizeQuery(raw);

    }



    private void scanInstalledApps(){ scanInstalledApps(true); }



    private void scanInstalledApps(boolean markInitialized){

        runOnUiThread(()->publishInstalledAppsScanStatus("Scanning installed apps…",false));

        io.execute(()->{

            try{

                TreeMap<String,AppEntry> found=new TreeMap<>();

                PackageManager pm=getPackageManager();



                // Build the App Scanner from the complete installed-application set,

                // not only ACTION_MAIN/CATEGORY_LAUNCHER activities. The old approach

                // missed system apps, OEM apps, helper apps, dialers, and apps whose

                // launcher activity is not exposed through the default launcher query.

                // QUERY_ALL_PACKAGES is declared in the manifest for this local/sideloaded

                // assistant so PackageManager can see the complete installed set.

                List<android.content.pm.ApplicationInfo> applications=

                        pm.getInstalledApplications(PackageManager.GET_META_DATA);

                for(android.content.pm.ApplicationInfo ai:applications){

                    if(ai==null)continue;

                    String pkg=ai.packageName;

                    if(pkg==null||pkg.trim().isEmpty()||pkg.equals(getPackageName()))continue;

                    CharSequence cs=pm.getApplicationLabel(ai);

                    String label=cs==null?pkg:cs.toString().trim();

                    if(label.isEmpty())label=pkg;

                    found.put(appKey(label)+"|"+pkg,new AppEntry(label,pkg));

                }



                // Keep launcher resolution as a secondary validation pass. It is useful

                // for OEM packages where ApplicationInfo exists but label metadata is

                // incomplete. It does not remove non-launchable applications from the

                // scanner; those applications remain visible as detected/installed.

                Intent launcher=new Intent(Intent.ACTION_MAIN);

                launcher.addCategory(Intent.CATEGORY_LAUNCHER);

                List<android.content.pm.ResolveInfo> resolved=

                        pm.queryIntentActivities(launcher,PackageManager.MATCH_DEFAULT_ONLY);

                for(android.content.pm.ResolveInfo ri:resolved){

                    if(ri==null||ri.activityInfo==null)continue;

                    String pkg=ri.activityInfo.packageName;

                    if(pkg==null||pkg.equals(getPackageName()))continue;

                    CharSequence cs=ri.loadLabel(pm);

                    String label=cs==null?pkg:cs.toString().trim();

                    if(label.isEmpty())label=pkg;

                    found.put(appKey(label)+"|"+pkg,new AppEntry(label,pkg));

                }

                synchronized(installedApps){installedApps.clear();installedApps.putAll(found);}

                persistInstalledApps();

                if(markInitialized){

                    prefs.edit().putBoolean(KEY_APP_LIST_INITIALIZED,true).putBoolean("app_list_initializing",false).apply();

                    appListInitializing=false;

                    applyQueuedPackageChanges();

                }

                runOnUiThread(()->{
                    publishInstalledAppsToUi();
                    publishInstalledAppsScanStatus("Scan complete: "+found.size()+" apps detected.",false);
                });

            }catch(Exception e){

                Log.e(TAG,"UNIS/APP: installed app scan failed",e);
                if(markInitialized){
                    prefs.edit().putBoolean(KEY_APP_LIST_INITIALIZED,false).putBoolean("app_list_initializing",false).apply();
                    appListInitializing=false;
                }
                runOnUiThread(()->{
                    publishInstalledAppsToUi();
                    String detail=e.getMessage();
                    publishInstalledAppsScanStatus("App scan failed"+(detail==null||detail.trim().isEmpty()?".":": "+detail),true);
                });

            }

        });

    }



    private void loadPersistedInstalledApps(){

        try{

            JSONArray a=new JSONArray(prefs.getString(KEY_APP_LIST,"[]"));

            synchronized(installedApps){

                installedApps.clear();

                for(int i=0;i<a.length();i++){

                    JSONObject o=a.optJSONObject(i);

                    if(o==null)continue;

                    String label=o.optString("name","").trim();

                    String pkg=o.optString("package","").trim();

                    if(!label.isEmpty()&&!pkg.isEmpty()) installedApps.put(appKey(label)+"|"+pkg,new AppEntry(label,pkg));

                }

            }

        }catch(Exception error){
            Log.w(TAG,"UNIS/APP: unable to load the saved installed-app list",error);
        }

    }



    private void persistInstalledApps(){

        prefs.edit().putString(KEY_APP_LIST,installedAppsJson()).apply();

    }



    private void publishInstalledAppsToUi(){

        if(!webPageReady)return;

        MainActivity a=activeActivity.get();

        if(a!=null&&a.webPageReady&&!a.destroyed){

            String json=a.installedAppsJson();

            a.runOnUiThread(()->a.js("setInstalledApps("+JSONObject.quote(json)+")"));

        }

    }

    private void publishInstalledAppsScanStatus(String message,boolean error){
        if(!webPageReady)return;
        MainActivity a=activeActivity.get();
        if(a!=null&&a.webPageReady&&!a.destroyed){
            String script="setInstalledAppsScanStatus("+JSONObject.quote(message)+","+error+")";
            a.runOnUiThread(()->a.js(script));
        }
    }



    public static void handlePackageChange(Context context,Intent intent){

        String action=intent.getAction();

        Uri data=intent.getData();

        String pkg=data==null?null:data.getSchemeSpecificPart();

        if(pkg==null||pkg.trim().isEmpty())return;

        // Package updates emit REMOVE followed by ADD. Treat the replacing REMOVE

        // as an internal update step so the persisted app entry is not briefly

        // deleted while the package is being replaced. The subsequent ADD refreshes

        // the label/launcher state.

        boolean replacing=intent.getBooleanExtra(Intent.EXTRA_REPLACING,false);

        if(Intent.ACTION_PACKAGE_REMOVED.equals(action) && replacing)return;

        MainActivity a=activeActivity.get();

        if(a!=null&&!a.destroyed){

            if(a.appListInitializing){

                a.queuePackageChange(action,pkg);

            }else{

                a.updateAppListForPackage(action,pkg);

            }

            return;

        }

        // Activity may be stopped. Update the persisted shared list directly.

        SharedPreferences p=context.getSharedPreferences(PREFS,Context.MODE_PRIVATE);

        // Never let a package broadcast initialize a partial list before the

        // first real full scan. The first app launch must remain the source

        // of truth for the initial App List.

        if(!p.getBoolean(KEY_APP_LIST_INITIALIZED,false)){

            try{

                String q=p.getString("pending_package_changes", "[]");

                JSONArray pending=new JSONArray(q);

                JSONObject change=new JSONObject();

                change.put("action",action);

                change.put("package",pkg);

                pending.put(change);

                p.edit().putString("pending_package_changes",pending.toString()).apply();

            }catch(Exception ignored){}

            return;

        }

        try{

            JSONArray src=new JSONArray(p.getString(KEY_APP_LIST,"[]"));

            JSONArray dst=new JSONArray();

            for(int i=0;i<src.length();i++){

                JSONObject o=src.optJSONObject(i);

                if(o==null)continue;

                if(pkg.equals(o.optString("package","")) && Intent.ACTION_PACKAGE_REMOVED.equals(action))continue;

                dst.put(o);

            }

            if(Intent.ACTION_PACKAGE_ADDED.equals(action) || Intent.ACTION_PACKAGE_CHANGED.equals(action) || Intent.ACTION_PACKAGE_REPLACED.equals(action)){

                PackageManager pm=context.getPackageManager();

                try{

                    CharSequence cs=pm.getApplicationLabel(pm.getApplicationInfo(pkg,0));

                    String label=cs==null?pkg:cs.toString().trim();

                    JSONArray deduped=new JSONArray();

                    for(int i=0;i<dst.length();i++){

                        JSONObject existing=dst.optJSONObject(i);

                        if(existing!=null&&!pkg.equals(existing.optString("package","")))deduped.put(existing);

                    }

                    JSONObject o=new JSONObject();o.put("name",label.isEmpty()?pkg:label);o.put("package",pkg);deduped.put(o);

                    dst=deduped;

                }catch(Exception ignored){}

            }

            p.edit().putString(KEY_APP_LIST,dst.toString()).putBoolean(KEY_APP_LIST_INITIALIZED,true).apply();

        }catch(Exception ignored){}

    }



    private void queuePackageChange(String action,String pkg){

        if(pkg==null||pkg.trim().isEmpty())return;

        synchronized(PACKAGE_QUEUE_LOCK){

            try{

                JSONArray pending=new JSONArray(prefs.getString("pending_package_changes","[]"));

                // Keep only the latest state per package. This prevents install/update/uninstall

                // bursts from replaying stale operations after the initial scan.

                JSONArray next=new JSONArray();

                for(int i=0;i<pending.length();i++){

                    JSONObject c=pending.optJSONObject(i);

                    if(c==null||pkg.equals(c.optString("package","")))continue;

                    next.put(c);

                }

                JSONObject change=new JSONObject();

                change.put("action",action);

                change.put("package",pkg);

                next.put(change);

                prefs.edit().putString("pending_package_changes",next.toString()).commit();

            }catch(Exception ignored){}

        }

    }



    private void applyQueuedPackageChanges(){

        final JSONArray pending;

        synchronized(PACKAGE_QUEUE_LOCK){

            try{

                pending=new JSONArray(prefs.getString("pending_package_changes","[]"));

                prefs.edit().remove("pending_package_changes").commit();

            }catch(Exception e){return;}

        }

        if(pending.length()==0)return;

        io.execute(()->{

            boolean changed=false;

            try{

                // Collapse the queue to the latest operation for each package.

                LinkedHashMap<String,String> latest=new LinkedHashMap<>();

                for(int i=0;i<pending.length();i++){

                    JSONObject c=pending.optJSONObject(i); if(c==null)continue;

                    String pkg=c.optString("package","").trim();

                    String action=c.optString("action","");

                    if(!pkg.isEmpty()&&(Intent.ACTION_PACKAGE_ADDED.equals(action)||Intent.ACTION_PACKAGE_REMOVED.equals(action)||Intent.ACTION_PACKAGE_CHANGED.equals(action)||Intent.ACTION_PACKAGE_REPLACED.equals(action))) latest.put(pkg,action);

                }

                for(Map.Entry<String,String> e:latest.entrySet()) changed |= updateAppListForPackageSync(e.getValue(),e.getKey());

                if(changed)persistInstalledApps();

                publishInstalledAppsToUi();

            }catch(Exception ignored){}

        });

    }



    private boolean updateAppListForPackageSync(String action,String pkg){

        if(pkg==null||pkg.isEmpty()||pkg.equals(getPackageName()))return false;

        boolean changed=false;

        synchronized(installedApps){

            if(Intent.ACTION_PACKAGE_REMOVED.equals(action)){

                Iterator<Map.Entry<String,AppEntry>> it=installedApps.entrySet().iterator();

                while(it.hasNext()) if(pkg.equals(it.next().getValue().packageName)){it.remove();changed=true;}

            }else if(Intent.ACTION_PACKAGE_ADDED.equals(action) || Intent.ACTION_PACKAGE_CHANGED.equals(action) || Intent.ACTION_PACKAGE_REPLACED.equals(action)){

                try{

                    PackageManager pm=getPackageManager();

                    android.content.pm.ApplicationInfo ai=pm.getApplicationInfo(pkg,0);

                    CharSequence cs=pm.getApplicationLabel(ai);

                    String label=cs==null?pkg:cs.toString().trim(); if(label.isEmpty())label=pkg;

                    Iterator<Map.Entry<String,AppEntry>> it=installedApps.entrySet().iterator();

                    while(it.hasNext()) if(pkg.equals(it.next().getValue().packageName)){it.remove();changed=true;}

                    installedApps.put(appKey(label)+"|"+pkg,new AppEntry(label,pkg));

                    changed=true;

                }catch(Exception ignored){}

            }

        }

        return changed;

    }



    private void updateAppListForPackage(String action,String pkg){

        if(pkg==null||pkg.isEmpty()||pkg.equals(getPackageName()))return;

        io.execute(()->{

            if(updateAppListForPackageSync(action,pkg)){persistInstalledApps();publishInstalledAppsToUi();}

        });

    }



    private String installedAppsJson(){

        JSONArray a=new JSONArray();

        synchronized(installedApps){

            for(AppEntry e:installedApps.values()){

                try{JSONObject o=new JSONObject();o.put("name",e.label);o.put("package",e.packageName);a.put(o);}catch(Exception ignored){}

            }

        }

        return a.toString();

    }



    private AppEntry findInstalledApp(String requested){
        String q=normalizeAppQuery(requested);
        if(q.isEmpty())return null;
        AppEntry partial=null;

        synchronized(installedApps){
            for(AppEntry e:installedApps.values()){
                String label=appKey(e.label), pkg=appKey(e.packageName);
                if(q.equals(label)||q.equals(pkg)||q.equals(pkg.replace(" com "," ")))return e;
                // Only accept a prefix when the requested phrase is a single app name.
                // Broad contains checks can turn unrelated speech such as "restart now"
                // into an arbitrary installed app.
                if(!q.contains(" ") && (label.startsWith(q)||pkg.startsWith(q))){
                    if(partial==null)partial=e;
                }
            }

        }

        return partial;

    }



    // Resolve an app only when the user explicitly asks to open it.

    // This does not run at startup and does not maintain a background app scan.

    private AppEntry findLaunchableAppByLabel(String requested){

        String q=normalizeAppQuery(requested);

        if(q.isEmpty())return null;

        try{

            PackageManager pm=getPackageManager();

            Intent launcher=new Intent(Intent.ACTION_MAIN);

            launcher.addCategory(Intent.CATEGORY_LAUNCHER);

            List<android.content.pm.ResolveInfo> resolved=pm.queryIntentActivities(launcher,PackageManager.MATCH_DEFAULT_ONLY);

            AppEntry partial=null;

            for(android.content.pm.ResolveInfo ri:resolved){

                if(ri==null||ri.activityInfo==null)continue;

                String pkg=ri.activityInfo.packageName;

                if(pkg==null||pkg.equals(getPackageName()))continue;

                CharSequence cs=ri.loadLabel(pm);

                String label=cs==null?pkg:cs.toString().trim();

                String lk=appKey(label), pk=appKey(pkg);

                if(q.equals(lk)||q.equals(pk))return new AppEntry(label,pkg);

                if(partial==null&&(lk.startsWith(q)||lk.contains(q)||q.contains(lk)||pk.contains(q)||q.contains(pk)))partial=new AppEntry(label,pkg);

            }

            return partial;

        }catch(Exception ignored){return null;}

    }



    private boolean launchAppEntry(AppEntry e){

        if(e==null||e.packageName==null||e.packageName.isEmpty())return false;

        PackageManager pm=getPackageManager();

        // First use Android's normal package launch intent.

        Intent in=pm.getLaunchIntentForPackage(e.packageName);

        if(in!=null){

            in.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);

            if(startIntent(in))return true;

        }

        // Some OEM launchers/apps expose a launcher activity even when

        // getLaunchIntentForPackage() returns null. Resolve it explicitly.

        try{

            Intent launcher=new Intent(Intent.ACTION_MAIN);

            launcher.addCategory(Intent.CATEGORY_LAUNCHER);

            List<android.content.pm.ResolveInfo> resolved=pm.queryIntentActivities(launcher,PackageManager.MATCH_DEFAULT_ONLY);

            for(android.content.pm.ResolveInfo ri:resolved){

                if(ri==null||ri.activityInfo==null)continue;

                if(!e.packageName.equals(ri.activityInfo.packageName))continue;

                Intent explicit=new Intent(Intent.ACTION_MAIN);

                explicit.addCategory(Intent.CATEGORY_LAUNCHER);

                explicit.setComponent(new android.content.ComponentName(ri.activityInfo.packageName,ri.activityInfo.name));

                explicit.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);

                if(startIntent(explicit))return true;

            }

        }catch(Exception ex){

            Log.w(TAG,"Launcher activity lookup failed for "+e.packageName,ex);

        }

        return false;

    }



    private void openInstalledApp(String requested){

        AppEntry e=findInstalledApp(requested);

        if(e==null){speak("I could not find that installed app.");return;}

        if(launchAppEntry(e))speak("Opening "+e.label+".");

        else {

            try{

                Intent details=new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+e.packageName));

                details.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);

                startActivity(details);

                speak(e.label+" is installed, but Android does not expose a direct launch screen. I opened its app settings.");

            }catch(Exception ignored){

                speak(e.label+" is installed, but Android does not expose a direct launch screen.");

            }

        }

    }



    private void openAppOrUrl(String name){

        if(name==null||name.trim().isEmpty()){speak("Tell me which app to open.");return;}

        String raw=name.trim();

        String normalizedRaw=raw.replaceAll("(?i)\\binsta\\s*gram\\b","instagram")
                .replaceAll("(?i)\\b(?:on|in)\\s+(?:my|this|the)\\s+(?:phone|mobile|device)\\b"," ")
                .replaceAll("(?i)\\b(?:on|in)\\s+(?:phone|mobile|device)\\b"," ")
                .replaceAll("(?i)\\b(the|app|application|please)\\b"," ");
        String n=normalizeAppQuery(normalizedRaw);
        Log.i(TAG,"UNIS/APP: open request raw="+raw+" normalized="+n);

        boolean website=n.contains(" website")||n.startsWith("search ")||n.contains(" web");

        if(website){

            if (offlineAssistantMode()) {
                speak("The online service is unavailable right now. Local commands remain available, and Smart Switch will retry automatically.");
                return;
            }

            String target=raw.replaceFirst("(?i)\\b(website|web)\\b"," ").trim();

            if(n.startsWith("search ")){

                target=raw.substring(7).trim();

                startIntent(new Intent(Intent.ACTION_VIEW,Uri.parse("https://www.google.com/search?q="+Uri.encode(target))));

                return;

            }

            String key=target.toLowerCase(Locale.US).trim();

            String site=null;

            if(key.equals("instagram"))site="https://www.instagram.com/";

            else if(key.equals("youtube"))site="https://www.youtube.com/";

            else if(key.equals("whatsapp"))site="https://www.whatsapp.com/";

            else if(key.equals("gmail"))site="https://mail.google.com/";

            else if(key.equals("google maps")||key.equals("maps"))site="https://maps.google.com/";

            else if(key.equals("facebook"))site="https://www.facebook.com/";

            if(site!=null)startIntent(new Intent(Intent.ACTION_VIEW,Uri.parse(site)));

            else startIntent(new Intent(Intent.ACTION_VIEW,Uri.parse("https://www.google.com/search?q="+Uri.encode(target))));

            return;

        }

        String[] exactPackages = exactVoiceAppPackages(n);
        if(exactPackages != null){
            Intent exactLaunch = null;
            for(String exactPackage : exactPackages){
                exactLaunch = getPackageManager().getLaunchIntentForPackage(exactPackage);
                if(exactLaunch == null) exactLaunch = findLauncherIntent(exactPackage);
                if(exactLaunch != null) break;
            }
            if(exactLaunch != null && startIntent(exactLaunch)){
                speak("Opening "+name+".");
                return;
            }
            speak("I couldn't find "+name+" installed on this device.");
            return;
        }

        // Voice Assistant uses the same persisted App List as Settings.

        // It never performs a full installed-app scan during a voice command.

        AppEntry discovered=findInstalledApp(n);

        if(discovered!=null&&launchAppEntry(discovered)){

            speak(localizedOpening(discovered.label));

            return;

        }



        if(n.equals("settings")){startIntent(new Intent(Settings.ACTION_SETTINGS));return;}

        if(n.equals("camera")){startIntent(new Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE));return;}

        if(n.equals("files")){startIntent(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE));return;}

        if(n.contains("wi-fi")||n.contains("wifi")){startIntent(new Intent(Settings.ACTION_WIFI_SETTINGS));return;}

        if(n.contains("bluetooth")){startIntent(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));return;}

        if(n.contains("display")){startIntent(new Intent(Settings.ACTION_DISPLAY_SETTINGS));return;}

        if(n.contains("sound")){startIntent(new Intent(Settings.ACTION_SOUND_SETTINGS));return;}

        if(n.contains("battery")){startIntent(new Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS));return;}

        if(n.contains("notification")){startIntent(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,getPackageName()));return;}

        if(n.contains("app settings")){startIntent(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName())));return;}

        if(n.contains("location")){startIntent(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS));return;}

        if(n.contains("accessibility")){startIntent(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));return;}

        // No hard-coded package fallback: Voice Assistant must use the same

        // persisted App List as Settings.

        discovered=findInstalledApp(n);

        if(discovered!=null&&launchAppEntry(discovered)){

            speak(localizedOpening(discovered.label));

            return;

        }

        speak("I couldn't find that app installed on your device.");

    }

    private String exactVoiceAppPackage(String normalizedName){
        if("instagram".equals(normalizedName)) return "com.instagram.android";
        if("facebook".equals(normalizedName)) return "com.facebook.katana";
        if("whatsapp".equals(normalizedName)) return "com.whatsapp";
        if("youtube".equals(normalizedName)) return "com.google.android.youtube";
        if("amazon".equals(normalizedName)) return "com.amazon.mShop.android.shopping";
        if("spotify".equals(normalizedName)) return "com.spotify.music";
        if("telegram".equals(normalizedName)) return "org.telegram.messenger";
        return null;
    }

    private String[] exactVoiceAppPackages(String normalizedName){
        if("instagram".equals(normalizedName)) return new String[]{"com.instagram.android","com.instagram.lite"};
        if("youtube music".equals(normalizedName) || "yt music".equals(normalizedName)) return new String[]{"com.google.android.apps.youtube.music"};
        if("apple music".equals(normalizedName)) return new String[]{"com.apple.android.music"};
        if("amazon music".equals(normalizedName)) return new String[]{"com.amazon.music"};
        if("jiosaavn".equals(normalizedName) || "jio saavn".equals(normalizedName)) return new String[]{"com.jio.media.jiobeats"};
        if("gaana".equals(normalizedName)) return new String[]{"com.gaana"};
        String exact = exactVoiceAppPackage(normalizedName);
        return exact == null ? null : new String[]{exact};
    }

    private Intent findLauncherIntent(String packageName){
        Intent launcher=new Intent(Intent.ACTION_MAIN);
        launcher.addCategory(Intent.CATEGORY_LAUNCHER);
        List<android.content.pm.ResolveInfo> resolved=getPackageManager()
                .queryIntentActivities(launcher,PackageManager.MATCH_DEFAULT_ONLY);
        for(android.content.pm.ResolveInfo ri:resolved){
            if(ri!=null&&ri.activityInfo!=null&&packageName.equals(ri.activityInfo.packageName)){
                return new Intent(Intent.ACTION_MAIN)
                        .addCategory(Intent.CATEGORY_LAUNCHER)
                        .setComponent(new ComponentName(ri.activityInfo.packageName,ri.activityInfo.name));
            }
        }
        return null;
    }



    private Intent app(String pkg){return getPackageManager().getLaunchIntentForPackage(pkg);}

    private boolean handleTargetedMusicCommand(String low){
        if(low == null || low.isEmpty()) return false;
        String requested = null;
        Matcher onMatcher = Pattern.compile("^(?:play|start)(?:\\s+(?:music|some music|a song|songs|my music|my songs|a playlist))?\\s+(?:on|in|using|with)\\s+(.+)$", Pattern.CASE_INSENSITIVE).matcher(low);
        Matcher directMatcher = Pattern.compile("^(?:play|start)\\s+(.+?)(?:\\s+(?:and\\s+)?play)?$", Pattern.CASE_INSENSITIVE).matcher(low);
        Matcher openMatcher = Pattern.compile("^(?:open|launch)\\s+(.+?)\\s+and\\s+play$", Pattern.CASE_INSENSITIVE).matcher(low);
        if(onMatcher.matches()) requested = onMatcher.group(1).trim();
        else if(openMatcher.matches()) requested = openMatcher.group(1).trim();
        else if(directMatcher.matches()) requested = directMatcher.group(1).trim();
        if(requested == null || requested.isEmpty()) return false;
        requested = requested.replaceAll("(?i)\\b(the|app|application|music|song|songs|playlist)\\b", " ").trim().replaceAll("\\s+", " ");
        if(requested.isEmpty() || requested.equals("some") || requested.equals("a")) return false;
        AppEntry appEntry = null;
        String[] exactPackages = exactVoiceAppPackages(requested);
        if(exactPackages != null){
            for(String packageName : exactPackages){
                appEntry = new AppEntry(requested, packageName);
                if(getPackageManager().getLaunchIntentForPackage(packageName) != null || findLauncherIntent(packageName) != null) break;
            }
        }
        if(appEntry == null || (getPackageManager().getLaunchIntentForPackage(appEntry.packageName) == null && findLauncherIntent(appEntry.packageName) == null)){
            appEntry = findLaunchableAppByLabel(requested);
        }
        if(appEntry == null || !launchAppEntry(appEntry)) return false;
        final String appLabel = appEntry.label == null || appEntry.label.isEmpty() ? requested : appEntry.label;
        speak("Opening " + appLabel + " and starting music.");
        mainHandler.postDelayed(() -> {
            try {
                AudioManager audio = (AudioManager)getSystemService(AUDIO_SERVICE);
                audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY));
                audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY));
            } catch(Exception e){ Log.w(TAG, "UNIS/MEDIA: targeted playback failed", e); }
        }, 900L);
        return true;
    }

    private boolean startIntent(Intent i){
        try{
            if (i == null) return false;

            ComponentName component = i.getComponent();
            String targetPackage = i.getPackage();
            boolean isAssistantSelf = (component != null && MainActivity.class.getName().equals(component.getClassName()))
                    || (targetPackage != null && getPackageName().equals(targetPackage));

            if (!isAssistantSelf && prefs != null) {
                prefs.edit().putBoolean("app_voice_priority", false).putBoolean("overlay_priority", false).apply();
            }

            startActivity(i);
            return true;
        }catch(Exception e){Toast.makeText(this,"UNIS could not open that action",Toast.LENGTH_SHORT).show();speak("I could not open that action.");return false;}
    }





    private boolean handleMediaCommand(String low){

        if(low==null||low.isEmpty()) return false;

        String action=null;

        if(low.matches(".*\\b(play|resume|continue|start|put\\s+on)\\b.*\\b(music|song|songs|media|audio|playlist)\\b.*")
                || low.matches(".*\\b(play|start)\\b.*\\b(songs?|music|playlist)\\b.*")
                || low.equals("play") || low.equals("resume") || low.equals("continue")
                || low.equals("play some music") || low.equals("play a song") || low.equals("play song")
                || low.equals("play some songs") || low.equals("play songs") || low.equals("play the songs")
                || low.equals("play something") || low.equals("play audio") || low.equals("play a playlist")
                || low.equals("start music") || low.equals("start a song") || low.equals("start playing")
                || low.equals("play my music") || low.equals("play my songs") || low.equals("play my playlist")
                || low.equals("put on music") || low.equals("put on a song")
                || low.equals("పాట ప్లే చేయి") || low.equals("పాటలు ప్లే చేయి") || low.equals("మ్యూజిక్ ప్లే చేయి")
                || low.equals("సంగీతం ప్లే చేయి") || low.equals("పాటలు పెట్టు") || low.equals("మ్యూజిక్ పెట్టు")
                || low.equals("गाना चलाओ") || low.equals("गाने चलाओ") || low.equals("म्यूजिक चलाओ") || low.equals("संगीत चलाओ")
                || low.equals("பாட்டு போடு") || low.equals("பாடல்கள் போடு") || low.equals("இசை இயக்கு")
                || low.equals("ಹಾಡು ಪ್ಲೇ ಮಾಡು") || low.equals("ಹಾಡು ಹಾಕು") || low.equals("പാട്ട് പ്ലേ ചെയ്യൂ")) action="play";

        else if(low.matches(".*\\b(pause|hold)\\b.*\\b(music|song|media|audio)\\b.*") || low.equals("pause music") || low.equals("pause")) action="pause";

        else if(low.matches(".*\\bstop\\b.*\\b(music|song|media|audio)\\b.*") || low.equals("stop music") || low.equals("stop")) action="stop";

        else if(low.matches(".*\\b(next|skip)\\b.*\\b(song|track|music)\\b.*") || low.equals("next song") || low.equals("skip")) action="next";

        else if(low.matches(".*\\b(previous|prev|back)\\b.*\\b(song|track|music)\\b.*") || low.equals("previous song") || low.equals("go back")) action="previous";

        else if(low.matches(".*\\b(volume)\\b.*\\b(up|increase|higher|louder)\\b.*") || low.matches(".*\\b(increase|raise)\\b.*\\b(volume)\\b.*")) action="volume_up";

        else if(low.matches(".*\\b(volume)\\b.*\\b(down|decrease|lower|quieter)\\b.*") || low.matches(".*\\b(decrease|lower)\\b.*\\b(volume)\\b.*")) action="volume_down";

        else return false;

        try{

            if(action.equals("volume_up")||action.equals("volume_down")){

                AudioManager am=(AudioManager)getSystemService(AUDIO_SERVICE);
                if(am==null)throw new IllegalStateException("Media volume controls are unavailable.");

                am.adjustStreamVolume(AudioManager.STREAM_MUSIC,action.equals("volume_up")?AudioManager.ADJUST_RAISE:AudioManager.ADJUST_LOWER,AudioManager.FLAG_SHOW_UI);

                speak(action.equals("volume_up")?"Volume increased.":"Volume decreased.");

                return true;

            }

            int key=action.equals("play")?KeyEvent.KEYCODE_MEDIA_PLAY:action.equals("pause")?KeyEvent.KEYCODE_MEDIA_PAUSE:action.equals("stop")?KeyEvent.KEYCODE_MEDIA_STOP:action.equals("next")?KeyEvent.KEYCODE_MEDIA_NEXT:KeyEvent.KEYCODE_MEDIA_PREVIOUS;

            AudioManager am=(AudioManager)getSystemService(AUDIO_SERVICE);
            if(am==null)throw new IllegalStateException("Media playback controls are unavailable.");

            am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,key));
            am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,key));

            speak(action.equals("play")||action.equals("resume")?"Playing music.":action.equals("pause")?"Music paused.":action.equals("stop")?"Music stopped.":action.equals("next")?"Next song.":"Previous song.");

            return true;

        }catch(Exception e){
            Log.w(TAG,"Media control request failed for action "+action,e);
            speak("I could not control the current media player.");
            return true;
        }

    }



    private boolean handleDeviceToggleCommand(String low){
        if(low == null || low.isEmpty()) return false;

        boolean enableWifi = low.matches(".*\\b(turn on|enable|switch on|start)\\b.*\\b(wi-fi|wifi)\\b.*") || low.matches(".*\\b(wi-fi|wifi)\\b.*\\b(on|enabled|enable)\\b.*") || low.equals("wifi on") || low.equals("turn on wifi") || low.equals("enable wifi");
        boolean disableWifi = low.matches(".*\\b(turn off|disable|switch off|stop)\\b.*\\b(wi-fi|wifi)\\b.*") || low.matches(".*\\b(wi-fi|wifi)\\b.*\\b(off|disabled|disable)\\b.*") || low.equals("wifi off") || low.equals("turn off wifi") || low.equals("disable wifi");
        if(enableWifi || disableWifi){
            setDeviceWifiEnabled(enableWifi);
            return true;
        }

        boolean enableBluetooth = low.matches(".*\\b(turn on|enable|switch on|start)\\b.*\\b(bluetooth)\\b.*") || low.matches(".*\\b(bluetooth)\\b.*\\b(on|enabled|enable)\\b.*") || low.equals("bluetooth on") || low.equals("turn on bluetooth") || low.equals("enable bluetooth");
        boolean disableBluetooth = low.matches(".*\\b(turn off|disable|switch off|stop)\\b.*\\b(bluetooth)\\b.*") || low.matches(".*\\b(bluetooth)\\b.*\\b(off|disabled|disable)\\b.*") || low.equals("bluetooth off") || low.equals("turn off bluetooth") || low.equals("disable bluetooth");
        if(enableBluetooth || disableBluetooth){
            setDeviceBluetoothEnabled(enableBluetooth);
            return true;
        }

        boolean enableHotspot = low.matches(".*\\b(turn on|enable|switch on|start)\\b.*\\b(hotspot|portable hotspot|tethering)\\b.*") || low.matches(".*\\b(hotspot|portable hotspot|tethering)\\b.*\\b(on|enabled|enable)\\b.*") || low.equals("hotspot on") || low.equals("turn on hotspot") || low.equals("enable hotspot");
        boolean disableHotspot = low.matches(".*\\b(turn off|disable|switch off|stop)\\b.*\\b(hotspot|portable hotspot|tethering)\\b.*") || low.matches(".*\\b(hotspot|portable hotspot|tethering)\\b.*\\b(off|disabled|disable)\\b.*") || low.equals("hotspot off") || low.equals("turn off hotspot") || low.equals("disable hotspot");
        if(enableHotspot || disableHotspot){
            setHotspotEnabled(enableHotspot);
            return true;
        }

        boolean enableTorch = low.matches(".*\\b(turn on|enable|switch on|start)\\b.*\\b(flashlight|torch|touch light|touchlight)\\b.*") || low.matches(".*\\b(flashlight|torch|touch light|touchlight)\\b.*\\b(on|enabled|enable)\\b.*") || low.equals("flashlight on") || low.equals("torch on") || low.equals("turn on flashlight") || low.equals("turn on torch");
        boolean disableTorch = low.matches(".*\\b(turn off|disable|switch off|stop)\\b.*\\b(flashlight|torch|touch light|touchlight)\\b.*") || low.matches(".*\\b(flashlight|torch|touch light|touchlight)\\b.*\\b(off|disabled|disable)\\b.*") || low.equals("flashlight off") || low.equals("torch off") || low.equals("turn off flashlight") || low.equals("turn off torch");
        if(enableTorch || disableTorch){
            setFlashlightEnabled(enableTorch);
            return true;
        }

        return false;
    }

    private void setDeviceWifiEnabled(boolean enabled){
        runOnUiThread(() -> {
            try {
                WifiManager wm = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
                if (wm == null) {
                    prefs.edit().putBoolean("device_wifi_enabled", enabled).apply();
                    startIntent(new Intent(Settings.ACTION_WIFI_SETTINGS));
                    return;
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && checkSelfPermission(Manifest.permission.ACCESS_WIFI_STATE) != PackageManager.PERMISSION_GRANTED) {
                    prefs.edit().putBoolean("device_wifi_enabled", enabled).apply();
                    speak("Please allow Wi‑Fi access in the app permissions before toggling it.");
                    startIntent(new Intent(Settings.ACTION_WIFI_SETTINGS));
                    return;
                }
                boolean ok = false;
                try {
                    ok = wm.setWifiEnabled(enabled);
                } catch (SecurityException se) {
                    ok = false;
                }
                prefs.edit().putBoolean("device_wifi_enabled", enabled).apply();
                if (!ok) {
                    startActivity(new Intent(Settings.ACTION_WIFI_SETTINGS));
                } else {
                    speak(enabled ? "Wi‑Fi turned on." : "Wi‑Fi turned off.");
                }
            } catch (Exception e) {
                prefs.edit().putBoolean("device_wifi_enabled", enabled).apply();
                Log.w(TAG, "setDeviceWifiEnabled failed", e);
                startIntent(new Intent(Settings.ACTION_WIFI_SETTINGS));
            }
        });
    }

    private void setDeviceBluetoothEnabled(boolean enabled){
        runOnUiThread(() -> {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
                    prefs.edit().putBoolean("device_bluetooth_enabled", enabled).apply();
                    ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.BLUETOOTH_CONNECT}, REQ_BLUETOOTH);
                    speak("Please allow Bluetooth permission first.");
                    startIntent(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));
                    return;
                }
                BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
                if (adapter == null) {
                    prefs.edit().putBoolean("device_bluetooth_enabled", enabled).apply();
                    startIntent(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));
                    return;
                }
                if (enabled) {
                    if (adapter.isEnabled()) {
                        prefs.edit().putBoolean("device_bluetooth_enabled", true).apply();
                        speak("Bluetooth is already on.");
                    } else if (adapter.enable()) {
                        prefs.edit().putBoolean("device_bluetooth_enabled", true).apply();
                        speak("Bluetooth turned on.");
                    } else {
                        prefs.edit().putBoolean("device_bluetooth_enabled", enabled).apply();
                        startIntent(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));
                    }
                } else {
                    if (!adapter.isEnabled()) {
                        prefs.edit().putBoolean("device_bluetooth_enabled", false).apply();
                        speak("Bluetooth is already off.");
                    } else if (adapter.disable()) {
                        prefs.edit().putBoolean("device_bluetooth_enabled", false).apply();
                        speak("Bluetooth turned off.");
                    } else {
                        prefs.edit().putBoolean("device_bluetooth_enabled", enabled).apply();
                        startIntent(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));
                    }
                }
            } catch (Exception e) {
                prefs.edit().putBoolean("device_bluetooth_enabled", enabled).apply();
                Log.w(TAG, "setDeviceBluetoothEnabled failed", e);
                startIntent(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));
            }
        });
    }

    private void setHotspotEnabled(boolean enabled){
        runOnUiThread(() -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                prefs.edit().remove("device_hotspot_enabled").apply();
                openHotspotSettings();
                speak("Android requires you to change the hotspot in system settings.");
                return;
            }
            try {
                WifiManager wm = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
                if (wm == null) {
                    openHotspotSettings();
                    return;
                }
                try {
                    Class<?> clazz = WifiManager.class;
                    java.lang.reflect.Method method = clazz.getMethod("setWifiApEnabled", android.net.wifi.WifiConfiguration.class, boolean.class);
                    Object result = method.invoke(wm, null, enabled);
                    if (!(result instanceof Boolean) || !((Boolean) result)) {
                        throw new IllegalStateException("Android did not accept the hotspot toggle.");
                    }
                    prefs.edit().putBoolean("device_hotspot_enabled", enabled).apply();
                    speak(enabled ? "Hotspot turned on." : "Hotspot turned off.");
                    return;
                } catch (NoSuchMethodException ignored) {
                } catch (Exception e) {
                    Log.w(TAG, "setHotspotEnabled direct toggle failed", e);
                }
                openHotspotSettings();
            } catch (Exception e) {
                Log.w(TAG, "setHotspotEnabled failed", e);
                openHotspotSettings();
            }
        });
    }

    private void openHotspotSettings() {
        try {
            startActivity(new Intent("android.settings.TETHER_SETTINGS"));
        } catch (Exception e) {
            Log.i(TAG, "Tether settings unavailable; opening wireless settings.", e);
            startIntent(new Intent(Settings.ACTION_WIRELESS_SETTINGS));
        }
    }

    private void setFlashlightEnabled(boolean enabled){
        runOnUiThread(() -> {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
                    prefs.edit().putBoolean("device_torch_enabled", enabled).apply();
                    ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.CAMERA}, REQ_MEDIA);
                    speak("Please allow camera permission for the flashlight.");
                    return;
                }
                CameraManager cameraManager = (CameraManager) getSystemService(Context.CAMERA_SERVICE);
                if (cameraManager == null) {
                    prefs.edit().putBoolean("device_torch_enabled", false)
                            .putBoolean("voice_control_torch_enabled", false).apply();
                    js("window.refreshTorchToggle && window.refreshTorchToggle()");
                    speak("This device does not support a flashlight.");
                    return;
                }
                String cameraId = null;
                for (String id : cameraManager.getCameraIdList()) {
                    if (cameraManager.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) != null && cameraManager.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE)) {
                        cameraId = id;
                        break;
                    }
                }
                if (cameraId == null) {
                    prefs.edit().putBoolean("device_torch_enabled", false)
                            .putBoolean("voice_control_torch_enabled", false).apply();
                    js("window.refreshTorchToggle && window.refreshTorchToggle()");
                    speak("This device does not support a flashlight.");
                    return;
                }
                cameraManager.setTorchMode(cameraId, enabled);
                prefs.edit().putBoolean("device_torch_enabled", enabled).putBoolean("voice_control_torch_enabled", enabled).apply();
                js("window.refreshTorchToggle && window.refreshTorchToggle()");
                speak(enabled ? "Touch light turned on." : "Touch light turned off.");
            } catch (CameraAccessException e) {
                js("window.refreshTorchToggle && window.refreshTorchToggle()");
                Log.w(TAG, "Flashlight access denied", e);
                speak("Android blocked the flashlight toggle. You can use the system flashlight settings instead.");
            } catch (Exception e) {
                js("window.refreshTorchToggle && window.refreshTorchToggle()");
                Log.w(TAG, "setFlashlightEnabled failed", e);
                speak("I could not change the flashlight state on this device.");
            }
        });
    }

    private void refreshOverlayWidget(String title, String subtitle, String state){
        try {
            String safeTitle = title == null || title.trim().isEmpty() ? "UNIS" : title.trim();
            String safeSubtitle = subtitle == null || subtitle.trim().isEmpty() ? "Ready" : subtitle.trim();
            String safeState = state == null || state.trim().isEmpty() ? "READY" : state.trim().toUpperCase(Locale.US);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
                return;
            }
            Intent refreshIntent = new Intent("com.unis.ACTION_REFRESH_NAV_WIDGET");
            refreshIntent.setPackage(getPackageName());
            refreshIntent.putExtra("title", safeTitle);
            refreshIntent.putExtra("subtitle", safeSubtitle);
            refreshIntent.putExtra("state", safeState);
            sendBroadcast(refreshIntent);
        } catch (Exception e) {
            Log.w(TAG, "Failed to refresh overlay widget", e);
        }
    }

    private void answerCurrentCall(){

        if(Build.VERSION.SDK_INT<26){ 
            stopManagedRecognition("answer_unsupported");
            incomingCallDecisionActive = false;
            callAnnouncementAwaitingListening = false;
            speak("Call answering is not supported on this Android version."); 
            AssistantStateManager.updateState(AssistantState.IDLE);
            return; 
        }

        if(checkSelfPermission(Manifest.permission.ANSWER_PHONE_CALLS)!=PackageManager.PERMISSION_GRANTED){
            pendingCallAction = "answer";
            stopManagedRecognition("answer_permission");
            ActivityCompat.requestPermissions(this,new String[]{Manifest.permission.ANSWER_PHONE_CALLS},REQ_ANSWER);
            speak("Please allow call answering permission first.");
            return;
        }

        pendingCallAction = null;
        try{
            routeCallAudioToBluetoothIfEnabled();
            TelecomManager tm=(TelecomManager)getSystemService(TELECOM_SERVICE);
            if(tm!=null){ 
                tm.acceptRingingCall(); 
                incomingCallDecisionActive = false;
                callAnnouncementAwaitingListening = false;
                pendingCallAnnouncementText = null;
                mainHandler.removeCallbacks(incomingCallDecisionTimeout);
                AssistantStateManager.updateState(AssistantState.CALL_ACTIVE);
                speak(localizedCallActionConfirmation(true));
                Log.i(TAG, "CALL_ASSIST: Call answered successfully");
            }
            else {
                speak("I could not access the phone call service.");
                AssistantStateManager.updateState(AssistantState.IDLE);
            }
        }catch(Exception e){ 
            Log.w(TAG, "CALL_ASSIST: Failed to answer call", e);
            speak("Android did not allow UNIS to answer this call. You can answer it from the call screen.");
            AssistantStateManager.updateState(AssistantState.IDLE);
        }
    }



    private void rejectCurrentCall(){

        if(Build.VERSION.SDK_INT<28){ 
            stopManagedRecognition("reject_unsupported");
            incomingCallDecisionActive = false;
            callAnnouncementAwaitingListening = false;
            speak("Call rejection is not supported on this Android version."); 
            AssistantStateManager.updateState(AssistantState.IDLE);
            return; 
        }

        if(checkSelfPermission(Manifest.permission.ANSWER_PHONE_CALLS)!=PackageManager.PERMISSION_GRANTED){
            pendingCallAction = "reject";
            stopManagedRecognition("reject_permission");
            ActivityCompat.requestPermissions(this,new String[]{Manifest.permission.ANSWER_PHONE_CALLS},REQ_ANSWER);
            speak("Please allow call control permission first.");
            return;
        }

        pendingCallAction = null;
        try{
            TelecomManager tm=(TelecomManager)getSystemService(TELECOM_SERVICE);
            if(tm!=null){ 
                tm.endCall(); 
                incomingCallDecisionActive = false;
                callAnnouncementAwaitingListening = false;
                pendingCallAnnouncementText = null;
                mainHandler.removeCallbacks(incomingCallDecisionTimeout);
                AssistantStateManager.updateState(AssistantState.CALL_ENDED);
                speak(localizedCallActionConfirmation(false));
                Log.i(TAG, "CALL_ASSIST: Call rejected successfully");
                mainHandler.postDelayed(() -> AssistantStateManager.updateState(AssistantState.IDLE), 1000);
            }
            else {
                speak("I could not access the phone call service.");
                AssistantStateManager.updateState(AssistantState.IDLE);
            }
        }catch(Exception e){ 
            Log.w(TAG, "CALL_ASSIST: Failed to reject call", e);
            speak("Android did not allow UNIS to reject this call.");
            AssistantStateManager.updateState(AssistantState.IDLE);
        }
    }

    private void clearCallAudioRouting(){
        try {
            AudioManager audio = (AudioManager) getSystemService(AUDIO_SERVICE);
            if (audio == null) return;
            if (Build.VERSION.SDK_INT >= 31) {
                audio.clearCommunicationDevice();
            } else if (Build.VERSION.SDK_INT >= 26) {
                audio.setBluetoothScoOn(false);
                audio.stopBluetoothSco();
            }
            MicrophoneManager.INSTANCE.synchronizeAudioModeWithBluetoothRoute(
                    "call Bluetooth audio route cleared");
        } catch (Exception e) {
            Log.w(TAG, "Bluetooth call audio cleanup failed", e);
        }
    }

    private void waitForBluetoothScoConnection(AudioManager audio){
        long deadline = android.os.SystemClock.uptimeMillis() + 1800L;
        Runnable routeCheck = new Runnable() {
            @Override public void run() {
                boolean scoConnected;
                try {
                    scoConnected = false;
                    for (android.media.AudioDeviceInfo device :
                            audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
                        if (device.getType() == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_SCO) {
                            scoConnected = true;
                            break;
                        }
                    }
                } catch (Exception e) {
                    Log.w(TAG, "Bluetooth SCO connection check failed", e);
                    scoConnected = false;
                }

                if (scoConnected) {
                    MicrophoneManager.INSTANCE.synchronizeAudioModeWithBluetoothRoute(
                            "call Bluetooth SCO connected");
                    return;
                }
                if (android.os.SystemClock.uptimeMillis() < deadline) {
                    mainHandler.postDelayed(this, 100L);
                    return;
                }

                try {
                    audio.setBluetoothScoOn(false);
                    audio.stopBluetoothSco();
                } catch (Exception e) {
                    Log.w(TAG, "Bluetooth SCO connection timed out; cleanup failed", e);
                }
                MicrophoneManager.INSTANCE.synchronizeAudioModeWithBluetoothRoute(
                        "call Bluetooth SCO connection timed out");
                Log.w(TAG, "Bluetooth SCO did not connect; restored default audio routing");
            }
        };
        mainHandler.postDelayed(routeCheck, 100L);
    }

    private void routeCallAudioToBluetoothIfEnabled(){
        if(!prefs.getBoolean("bluetooth_call_audio_enabled",false)) return;
        try{
            AudioManager audio=(AudioManager)getSystemService(AUDIO_SERVICE);
            if(audio==null) return;
            if(Build.VERSION.SDK_INT>=31){
                for(android.media.AudioDeviceInfo device:audio.getAvailableCommunicationDevices()){
                    if(device.getType()==android.media.AudioDeviceInfo.TYPE_BLUETOOTH_SCO || device.getType()==android.media.AudioDeviceInfo.TYPE_BLE_HEADSET){
                        if (audio.setCommunicationDevice(device)) {
                            MicrophoneManager.INSTANCE.synchronizeAudioModeWithBluetoothRoute(
                                    "call Bluetooth communication route selected");
                            return;
                        }
                    }
                }
            }else if(Build.VERSION.SDK_INT>=26 && audio.isBluetoothScoAvailableOffCall()){
                boolean bluetoothOutputAvailable = false;
                for (android.media.AudioDeviceInfo device :
                        audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
                    if (device.getType() == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                            device.getType() == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP) {
                        bluetoothOutputAvailable = true;
                        break;
                    }
                }
                if (!bluetoothOutputAvailable) return;
                audio.setMode(AudioManager.MODE_IN_COMMUNICATION);
                audio.startBluetoothSco();
                audio.setBluetoothScoOn(true);
                waitForBluetoothScoConnection(audio);
            }
        }catch(Exception e){ Log.w(TAG,"Bluetooth call audio routing unavailable",e); }
    }



    private void smartCommand(String text){ smartCommand(text,false); }

    private void smartCommand(String text, boolean confirmed){

        if (offlineAssistantMode()) {
            speak("SmartThings cloud control is paused in offline assistant mode.");
            return;
        }

        String low=text==null?"":text.toLowerCase(Locale.US).trim();

        if(low.equals("list devices")||low.equals("list smartthings devices")||low.equals("show smartthings devices")||low.equals("refresh smartthings devices")||low.equals("refresh devices")){

            if(!secureReady()){speak("Secure SmartThings storage is unavailable.");return;}

            io.execute(()->{try{String token=secureAccessToken();if(token.isEmpty()){speak("SmartThings is not connected. Open Connect SmartThings first.");return;}String fresh=refreshIfNeeded(token);loadDevicesWithRetry(fresh);speakDeviceCount();}catch(Exception e){speak("I could not refresh SmartThings devices.");}});

            return;

        }

        if(!secureReady()){speak("Secure SmartThings storage is unavailable.");return;}

        boolean dangerous=low.matches(".*\\b(unlock|open)\\b.*\\b(door|lock|front door|back door)\\b.*");

        if(dangerous && !confirmed){

            pendingDangerousSmartCommand=text; pendingDangerousSmartCommandAt=System.currentTimeMillis();

            speak("This action may unlock or open a door. Say yes to confirm, or no to cancel."); return;

        }

        io.execute(()->{try{

            String token=secureAccessToken();if(token.isEmpty()){speak("SmartThings is not connected. Open Connect SmartThings first.");return;}

            token=refreshIfNeeded(token);

            if(devices.isEmpty())token=loadDevicesWithRetry(token);

            JSONObject d=findDevice(text);if(d==null){speak("I could not identify one SmartThings device. Please say the exact device name.");return;}

            String body=commandBody(text);if(body==null){speak("That SmartThings action is not supported for that command.");return;}

            String component=chooseComponent(d,body);if(component==null){speak("That device does not support this action.");return;}

            int code=smartPost(token,d.getString("deviceId"),component,body);

            if(code==401){token=refreshAccessToken();code=smartPost(token,d.getString("deviceId"),component,body);}

            if(code>=200&&code<300)speak("SmartThings accepted the command for "+d.optString("label",d.optString("name","device"))+".");else if(code==429)speak("SmartThings is rate limited. Try again shortly.");else speak("SmartThings returned an error.");

        }catch(Exception e){speak("SmartThings is temporarily unavailable.");}});

    }

    private void speakDeviceCount(){int count; synchronized(devices){count=devices.size();}speak("I found "+count+" SmartThings devices.");}

    private String loadDevicesWithRetry(String token)throws Exception{try{loadDevices(token);return token;}catch(IOException ex){if("401".equals(ex.getMessage())){String fresh=refreshAccessToken();loadDevices(fresh);return fresh;}throw ex;}}

    private String refreshAccessToken()throws Exception{String refresh=secureRefreshToken();if(refresh.isEmpty())throw new IOException("no refresh token");String endpoint=prefs.getString("oauth_refresh_url","");if(!isHttps(endpoint))throw new IOException("invalid refresh endpoint");return refreshToken(endpoint,refresh);}

    private String refreshIfNeeded(String access)throws Exception{long exp=secureExpiry();if(exp>System.currentTimeMillis()+60000)return access;return refreshAccessToken();}

    private String refreshToken(String endpoint,String refresh)throws Exception{HttpURLConnection c=(HttpURLConnection)new URL(endpoint).openConnection();try{if(!(c instanceof HttpsURLConnection))throw new IOException("HTTPS required");c.setRequestMethod("POST");c.setDoOutput(true);c.setConnectTimeout(10000);c.setReadTimeout(15000);c.setRequestProperty("Content-Type","application/x-www-form-urlencoded");String body="refresh_token="+URLEncoder.encode(refresh,"UTF-8");try(OutputStream out=c.getOutputStream()){out.write(body.getBytes(StandardCharsets.UTF_8));}int hc=c.getResponseCode();String s=read(hc>=400?c.getErrorStream():c.getInputStream());if(hc<200||hc>=300)throw new IOException("refresh "+hc);JSONObject o=new JSONObject(s);String a=o.optString("access_token","");if(a.isEmpty())throw new IOException("no refreshed access token");if(!securePutTokenSet(a,o.optString("refresh_token",refresh),System.currentTimeMillis()+o.optLong("expires_in",86400)*1000L))throw new IOException("secure store failed");return a;}finally{if(c!=null)c.disconnect();}}

    private void loadDevices(String token)throws Exception{Map<String,JSONObject> loaded=new HashMap<>();String url="https://api.smartthings.com/v1/devices?max=200";for(int page=0;page<20&&url!=null&&!url.isEmpty();page++){HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();try{c.setRequestProperty("Authorization","Bearer "+token);c.setRequestProperty("Accept","application/json");c.setConnectTimeout(10000);c.setReadTimeout(15000);int code=c.getResponseCode();if(code==401)throw new IOException("401");if(code==429)throw new IOException("429");if(code<200||code>=300)throw new IOException("HTTP "+code);JSONObject o=new JSONObject(read(c.getInputStream()));JSONArray a=o.optJSONArray("items");if(a!=null)for(int i=0;i<a.length();i++){JSONObject d=a.optJSONObject(i);if(d==null)continue;String key=d.optString("label",d.optString("name",d.optString("deviceId","device"))).toLowerCase(Locale.US);loaded.put(key,d);}JSONObject links=o.optJSONObject("_links");JSONObject next=links==null?null:links.optJSONObject("next");url=next==null?null:next.optString("href","");}finally{if(c!=null)c.disconnect();}}synchronized(devices){devices.clear();devices.putAll(loaded);}}

    private JSONObject findDevice(String text){

        String low=normalize(text);JSONObject best=null;int bestScore=0;boolean tie=false;

        synchronized(devices){for(Map.Entry<String,JSONObject> e:devices.entrySet()){String label=normalize(e.getKey());if(label.isEmpty())continue;int score=0;if(low.contains(label))score=10000+label.length();else{Set<String> words=new HashSet<>(Arrays.asList(label.split(" ")));for(String w:words)if(w.length()>2&&low.contains(w))score+=w.length()*10;}if(score>bestScore){best=e.getValue();bestScore=score;tie=false;}else if(score>0&&score==bestScore){tie=true;}}}

        return tie?null:best;

    }

    private String normalize(String s){return s.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+"," ").trim().replaceAll("\\s+"," ");}

    private String chooseComponent(JSONObject d,String body){String requested=capabilityFromBody(body);JSONArray comps=d.optJSONArray("components");if(comps==null)return null;for(int i=0;i<comps.length();i++){JSONObject c=comps.optJSONObject(i);if(c==null)continue;JSONArray caps=c.optJSONArray("capabilities");if(caps==null)continue;for(int j=0;j<caps.length();j++){JSONObject cap=caps.optJSONObject(j);if(cap!=null&&requested.equals(cap.optString("id")))return c.optString("id","");}}return null;}

    private String capabilityFromBody(String body){if(body.contains("\"capability\":\"switchLevel\""))return "switchLevel";if(body.contains("\"capability\":\"lock\""))return "lock";if(body.contains("\"capability\":\"thermostatHeatingSetpoint\""))return "thermostatHeatingSetpoint";if(body.contains("\"capability\":\"thermostatCoolingSetpoint\""))return "thermostatCoolingSetpoint";return "switch";}

    private String commandBody(String t){

        String l=t.toLowerCase(Locale.US);

        if(l.contains("unlock"))return cmd("lock","unlock",Collections.emptyList());

        if(l.matches(".*\\b(lock|lock the|close)\\b.*"))return cmd("lock","lock",Collections.emptyList());

        Matcher temp=Pattern.compile("(?i)(?:set|change|make)?\\s*(?:the\\s*)?(?:thermostat|temperature|temp)\\s*(?:to|at)?\\s*(-?\\d+(?:\\.\\d+)?)\\s*(?:degrees?|°)?").matcher(t);

        if(temp.find()){double v=Double.parseDouble(temp.group(1));if(v<5||v>40)return null;boolean cooling=l.contains("cool");String cap=cooling?"thermostatCoolingSetpoint":"thermostatHeatingSetpoint";String command=cooling?"setCoolingSetpoint":"setHeatingSetpoint";return cmd(cap,command,Collections.singletonList(v));}

        Matcher level=Pattern.compile("(?i)(?:to|at|by)\\s*(\\d{1,3})\\s*%?").matcher(t);if((l.contains("dim")||l.contains("brightness")||l.contains("set level")||l.contains("brighten"))&&level.find()){int v=Math.max(0,Math.min(100,Integer.parseInt(level.group(1))));return cmd("switchLevel","setLevel",Collections.singletonList(v));}

        if(l.contains("turn on")||l.contains("switch on")||l.contains("fan on")||l.matches(".*\\bopen\\b.*"))return cmd("switch","on",Collections.emptyList());

        if(l.contains("turn off")||l.contains("switch off")||l.contains("fan off")||l.matches(".*\\bclose\\b.*"))return cmd("switch","off",Collections.emptyList());

        return null;

    }

    private String cmd(String cap,String command,List<?> args){JSONObject root=new JSONObject();JSONArray arr=new JSONArray();JSONObject c=new JSONObject();try{c.put("component","main");c.put("capability",cap);c.put("command",command);c.put("arguments",new JSONArray(args));arr.put(c);root.put("commands",arr);return root.toString();}catch(Exception e){return null;}}

    private int smartPost(String token,String id,String component,String body)throws Exception{HttpURLConnection c=(HttpURLConnection)new URL("https://api.smartthings.com/v1/devices/"+URLEncoder.encode(id,"UTF-8")+"/commands").openConnection();try{c.setRequestMethod("POST");c.setDoOutput(true);c.setConnectTimeout(10000);c.setReadTimeout(15000);c.setRequestProperty("Authorization","Bearer "+token);c.setRequestProperty("Content-Type","application/json");c.setRequestProperty("Accept","application/json");JSONObject root=new JSONObject(body);JSONArray commands=root.optJSONArray("commands");if(commands==null||commands.length()==0)throw new IOException("invalid command");JSONObject first=commands.optJSONObject(0);if(first==null)throw new IOException("invalid command");first.put("component",component);byte[] b=root.toString().getBytes(StandardCharsets.UTF_8);try(OutputStream out=c.getOutputStream()){out.write(b);}return c.getResponseCode();}finally{if(c!=null)c.disconnect();}}

    private String read(InputStream in)throws Exception{if(in==null)return "";try(BufferedReader r=new BufferedReader(new InputStreamReader(in,StandardCharsets.UTF_8))){StringBuilder b=new StringBuilder();String x;while((x=r.readLine())!=null)b.append(x);return b.toString();}}

    public void smartRefresh(){if(offlineAssistantMode()){speak("SmartThings cloud control is paused in offline assistant mode.");return;}if(!secureReady()){speak("Secure SmartThings storage is unavailable.");return;}io.execute(()->{try{String token=secureAccessToken();if(token.isEmpty()){speak("Connect SmartThings first.");return;}String fresh=refreshIfNeeded(token);loadDevicesWithRetry(fresh);speakDeviceCount();}catch(Exception e){speak("I could not refresh SmartThings devices.");}});}



    public void smartSetup(){if(offlineAssistantMode()){speak("SmartThings cloud control is paused in offline assistant mode.");return;}String oauth=prefs.getString("oauth_start_url","");if(oauth.isEmpty()){speak("Set the SmartThings OAuth start URL in settings first.");return;}if(!isHttps(oauth)){speak("SmartThings OAuth URL must use HTTPS.");return;}String state=randomState();prefs.edit().putString("oauth_state",state).putLong("oauth_state_created",System.currentTimeMillis()).apply();startIntent(new Intent(Intent.ACTION_VIEW,Uri.parse(oauth+(oauth.contains("?")?"&":"?")+"state="+Uri.encode(state))));}

    public void openSmartThings(){if(offlineAssistantMode()){speak("SmartThings cloud access is paused in offline assistant mode.");return;}startIntent(new Intent(Intent.ACTION_VIEW,Uri.parse("https://my.smartthings.com/")));}

    private boolean isHttps(String value){try{URL u=new URL(value);return "https".equalsIgnoreCase(u.getProtocol())&&u.getHost()!=null&&!u.getHost().isEmpty()&&u.getUserInfo()==null;}catch(Exception e){return false;}}

    public boolean configureOAuthUrls(String start,String exchange,String refresh){if(offlineAssistantMode()){speak("SmartThings cloud configuration is unavailable in local-only mode.");return false;}if(!isHttps(start)||!isHttps(exchange)||!isHttps(refresh)){speak("All SmartThings server URLs must use HTTPS.");return false;}boolean saved=prefs.edit().putString("oauth_start_url",start.trim()).putString("oauth_exchange_url",exchange.trim()).putString("oauth_refresh_url",refresh.trim()).commit();if(!saved){speak("SmartThings server settings could not be saved.");return false;}speak("SmartThings server settings saved.");return true;}

    private String randomState(){byte[] b=new byte[24];random.nextBytes(b);return Base64.getUrlEncoder().withoutPadding().encodeToString(b);}

    private void handleIntent(Intent in){if(offlineAssistantMode()){speak("SmartThings cloud authorization is paused in offline assistant mode.");return;}if(in==null||in.getData()==null)return;Uri u=in.getData();if(!"unis".equals(u.getScheme())||!"oauth".equals(u.getHost()))return;String state=u.getQueryParameter("state"),code=u.getQueryParameter("code");long created=prefs.getLong("oauth_state_created",0);String expected=prefs.getString("oauth_state","");if(state==null||code==null||expected.isEmpty()||!state.equals(expected)||created<=0||System.currentTimeMillis()-created>OAUTH_STATE_TTL){speak("SmartThings authorization could not be verified.");return;}prefs.edit().remove("oauth_state").remove("oauth_state_created").apply();String exchange=prefs.getString("oauth_exchange_url","");if(!isHttps(exchange)){speak("SmartThings token exchange URL must use HTTPS.");return;}io.execute(()->exchangeOAuth(exchange,code,state));}

    private void exchangeOAuth(String endpoint,String code,String state){try{if(offlineAssistantMode()||!secureReady()||!isHttps(endpoint))throw new IOException("secure OAuth unavailable");HttpURLConnection c=(HttpURLConnection)new URL(endpoint).openConnection();try{c.setRequestMethod("POST");c.setDoOutput(true);c.setConnectTimeout(10000);c.setReadTimeout(15000);c.setRequestProperty("Content-Type","application/x-www-form-urlencoded");String body="code="+URLEncoder.encode(code,"UTF-8")+"&state="+URLEncoder.encode(state,"UTF-8");try(OutputStream out=c.getOutputStream()){out.write(body.getBytes(StandardCharsets.UTF_8));}int hc=c.getResponseCode();String s=read(hc>=400?c.getErrorStream():c.getInputStream());if(hc<200||hc>=300)throw new IOException("OAuth HTTP "+hc);JSONObject o=new JSONObject(s);String access=o.optString("access_token","");if(access.isEmpty())throw new IOException("no access token");if(!securePutTokenSet(access,o.optString("refresh_token",""),System.currentTimeMillis()+o.optLong("expires_in",86400)*1000L))throw new IOException("secure store failed");speak("SmartThings connected successfully.");smartRefresh();}finally{if(c!=null)c.disconnect();}}catch(Exception e){speak("SmartThings connection failed.");}}



    private ArrayList<String> backendUrlCandidates(){
        LinkedHashSet<String> urls = new LinkedHashSet<>();
        if (serverConfigLocked()) {
            String[] candidates = new String[] {
                DEFAULT_BACKEND_URL,
                System.getenv("UNIS_BACKEND_URL"),
                System.getenv("UNIS_PUBLIC_BACKEND_URL"),
                System.getenv("PUBLIC_BASE_URL"),
                System.getenv("BACKEND_URL")
            };
            String resolved = SecureServerConfig.resolvePrimaryUrl(true, DEFAULT_BACKEND_URL, "", "", candidates);
            if (!resolved.isEmpty()) {
                urls.add(resolved);
            }
            return new ArrayList<>(urls);
        }

        String[] candidates = new String[] {
            stagedBackendUrl(),
            prefs.getString("backend_url", ""),
            DEFAULT_BACKEND_URL,
            System.getenv("UNIS_BACKEND_URL"),
            System.getenv("UNIS_PUBLIC_BACKEND_URL"),
            System.getenv("PUBLIC_BASE_URL"),
            System.getenv("BACKEND_URL")
        };

        for (String candidate : candidates) {
            if (candidate == null) continue;
            String value = trimBackendUrl(candidate);
            if (!value.isEmpty() && isBackendUrl(value)) {
                urls.add(value);
            }
        }

        String legacy = prefs.getString("backend_url", "").trim();
        if (!legacy.isEmpty() && isBackendUrl(legacy)) {
            urls.add(trimBackendUrl(legacy));
        }
        return new ArrayList<>(urls);
    }

    private String resolvedBackendUrl(){
        String resolved = SecureServerConfig.resolvePrimaryUrl(
                serverConfigLocked(),
                DEFAULT_BACKEND_URL,
                stagedBackendUrl(),
                prefs.getString("backend_url", ""),
                System.getenv("UNIS_BACKEND_URL"),
                System.getenv("UNIS_PUBLIC_BACKEND_URL"),
                System.getenv("PUBLIC_BASE_URL"),
                System.getenv("BACKEND_URL")
        );

        if (!resolved.isEmpty()) {
            return resolved;
        }

        if (!serverConfigLocked()) {
            String u = prefs.getString("backend_url", "").trim();
            if (!u.isEmpty() && isBackendUrl(u)) {
                return trimBackendUrl(u);
            }
            if (!u.isEmpty()) {
                prefs.edit().remove("backend_url").apply();
            }
        } else {
            prefs.edit().remove("backend_url").apply();
        }
        return "";
    }

    private String backendUrl(){
        return backendAccessEnabled() ? resolvedBackendUrl() : "";
    }

    private boolean isLocalNetworkHost(String host){
        if(host == null || host.trim().isEmpty()) return false;
        String normalized = host.trim().toLowerCase(Locale.US);
        if("localhost".equals(normalized) || "127.0.0.1".equals(normalized)) return true;
        return normalized.startsWith("10.") || normalized.startsWith("192.168.") || normalized.startsWith("172.") || normalized.endsWith(".local");
    }

    private HttpURLConnection openBackendConnection(String endpoint) throws Exception{
        if (!backendAccessEnabled()) {
            throw new IOException("Internet connectivity is unavailable; local features remain active.");
        }
        URL url = new URL(endpoint);
        if (!isBackendUrl(url.toString())) {
            throw new IOException("Backend URL is not supported.");
        }
        HttpURLConnection connection = (HttpURLConnection) url.openConnection();
        connection.setUseCaches(false);
        return connection;
    }

    private void writeJsonRequest(HttpURLConnection connection, JSONObject request) throws IOException {
        byte[] payload = request.toString().getBytes(StandardCharsets.UTF_8);
        if (payload.length < 512) {
            connection.setFixedLengthStreamingMode(payload.length);
            try (OutputStream output = connection.getOutputStream()) {
                output.write(payload);
            }
            return;
        }
        ByteArrayOutputStream compressed = new ByteArrayOutputStream(payload.length);
        try (GZIPOutputStream gzip = new GZIPOutputStream(compressed)) {
            gzip.write(payload);
        }
        byte[] encoded = compressed.toByteArray();
        connection.setRequestProperty("Content-Encoding", "gzip");
        connection.setFixedLengthStreamingMode(encoded.length);
        try (OutputStream output = connection.getOutputStream()) {
            output.write(encoded);
        }
    }

    private boolean isRetryableBackendCode(int code) {
        return BackendRetryPolicy.shouldRetryResponse(code);
    }

    private void waitForBackendRetry(int attempt) throws IOException {
        long base = Math.min(8000L, 1000L << Math.min(attempt, 3));
        long jitter = ThreadLocalRandom.current().nextLong(0L, 350L);
        try {
            Thread.sleep(base + jitter);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IOException("Backend retry interrupted", interrupted);
        }
    }

    private void startScanCamera(){
        startScanCamera(false);
    }

    private void startScanCamera(boolean attachToChat){
        scanCameraForChat = attachToChat;
        if(Build.VERSION.SDK_INT>=23 && checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED){
            ActivityCompat.requestPermissions(this,new String[]{Manifest.permission.CAMERA},REQ_CAMERA_PERMISSION);
            speak("Please allow camera access to scan your surroundings.");
            return;
        }
        try {
            File output = new File(new File(getCacheDir(), "scan"), "unis_scan.jpg");
            File parent = output.getParentFile();
            if(parent != null && !parent.exists() && !parent.mkdirs()) {
                speak("I could not prepare the camera scan.");
                return;
            }
            scanOutputUri = FileProvider.getUriForFile(this, getPackageName()+".fileprovider", output);
            Intent scanIntent = new Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE);
            if(scanIntent.resolveActivity(getPackageManager()) == null){
                speak("Camera is not available on this device.");
                return;
            }
            scanIntent.putExtra(android.provider.MediaStore.EXTRA_OUTPUT, scanOutputUri);
            scanIntent.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivityForResult(scanIntent, REQ_SCAN_CAMERA);
        } catch(Exception e) {
            Log.w(TAG, "Could not start camera scan", e);
            speak("I could not start the camera scan.");
        }
    }

    private void handleOverlayLiveCameraIntent(Intent intent) {
        if (intent == null || !OverlayService.ACTION_REQUEST_LIVE_SCENE_CAMERA.equals(intent.getAction())) {
            return;
        }
        pendingOverlayLiveCameraStart = true;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M &&
                checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(
                    this,
                    new String[]{Manifest.permission.CAMERA},
                    REQ_CAMERA_PERMISSION
            );
            return;
        }
        startOverlayLiveSceneCamera();
    }

    private void startLiveConversationCamera() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M &&
                checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            pendingLiveConversationCameraPermission = true;
            ActivityCompat.requestPermissions(
                    this,
                    new String[]{Manifest.permission.CAMERA},
                    REQ_CAMERA_PERMISSION
            );
            return;
        }
        liveConversationCameraStarted = true;
        currentLiveSceneDescription = "";
        currentLiveSceneWidth = 0;
        currentLiveSceneHeight = 0;
        Intent cameraIntent = new Intent(this, OverlayService.class)
                .setAction(OverlayService.ACTION_START_LIVE_SCENE_CAMERA)
                .putExtra(OverlayService.EXTRA_LIVE_CONVERSATION_CAMERA, true);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(cameraIntent);
            } else {
                startService(cameraIntent);
            }
        } catch (RuntimeException e) {
            liveConversationCameraStarted = false;
            Log.e(TAG, "Could not start live-conversation camera service", e);
            js("onNativeLiveCameraStateChanged && onNativeLiveCameraStateChanged(false)");
            js("onNativeLiveCameraStartFailed && onNativeLiveCameraStartFailed()");
        }
    }

    private void scanLiveSceneFromWeb() {
        if (!continuous) {
            js("onNativeLiveCameraStartFailed && onNativeLiveCameraStartFailed()");
            return;
        }
        if (!canAttemptAssistantBackend() || !isBackendUrl(backendUrl()) || backendToken().isEmpty()) {
            js("onNativeLiveCameraServerUnavailable && onNativeLiveCameraServerUnavailable()");
            return;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M &&
                checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            pendingLiveCameraScanPermission = true;
            ActivityCompat.requestPermissions(
                    this,
                    new String[]{Manifest.permission.CAMERA},
                    REQ_CAMERA_PERMISSION
            );
            return;
        }
        if (!liveConversationCameraStarted) startLiveConversationCamera();
        requestLiveSceneScanInOverlay();
    }

    private void requestLiveSceneScanInOverlay() {
        Intent scanIntent = new Intent(this, OverlayService.class)
                .setAction(OverlayService.ACTION_SCAN_LIVE_SCENE_NOW);
        try {
            startService(scanIntent);
        } catch (RuntimeException e) {
            Log.e(TAG, "Could not request a live scene scan", e);
            js("onNativeLiveCameraStartFailed && onNativeLiveCameraStartFailed()");
        }
    }

    private void stopLiveConversationCamera() {
        if (!liveConversationCameraStarted) return;
        liveConversationCameraStarted = false;
        currentLiveSceneDescription = "";
        currentLiveSceneWidth = 0;
        currentLiveSceneHeight = 0;
        Intent stopIntent = new Intent(this, OverlayService.class)
                .setAction(OverlayService.ACTION_STOP_LIVE_SCENE_CAMERA)
                .putExtra(OverlayService.EXTRA_LIVE_CONVERSATION_CAMERA, true);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(stopIntent);
            } else {
                startService(stopIntent);
            }
        } catch (RuntimeException e) {
            Log.e(TAG, "Could not stop live-conversation camera service", e);
        }
        js("onNativeLiveCameraStateChanged && onNativeLiveCameraStateChanged(false)");
    }

    private void startOverlayLiveSceneCamera() {
        pendingOverlayLiveCameraStart = false;
        try {
            Intent cameraIntent = new Intent(this, OverlayService.class)
                    .setAction(OverlayService.ACTION_START_LIVE_SCENE_CAMERA);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(cameraIntent);
            } else {
                startService(cameraIntent);
            }
        } catch (RuntimeException e) {
            Log.e(TAG, "Could not start overlay live scene camera service", e);
            speak("I could not start the live camera. Please try again from the overlay.");
        }
    }

    private void notifyOverlayLiveCameraPermissionDenied() {
        try {
            Intent denied = new Intent(this, OverlayService.class)
                    .setAction(OverlayService.ACTION_LIVE_SCENE_CAMERA_DENIED);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(denied);
            } else {
                startService(denied);
            }
        } catch (RuntimeException e) {
            Log.e(TAG, "Could not notify overlay about camera permission denial", e);
        }
    }

    private void analyzeScanImageFromUri(){
        loadScanImageFromUri(true);
    }

    private void loadScanImageFromUri(boolean analyzeImmediately){
        Uri outputUri = scanOutputUri;
        if(outputUri == null){
            speak("The camera did not return an image. Please try the scan again.");
            return;
        }
        io.execute(() -> {
            try {
                Bitmap bitmap = decodeSampledBitmapFromUri(outputUri, 1600);
                showScanImagePreview(bitmap);
                if(analyzeImmediately) analyzeScanImage(bitmap);
                else bitmap.recycle();
            } catch(Exception e) {
                Log.w(TAG, "Could not read camera scan output", e);
                speak("The camera did not return an image. Please try the scan again.");
            }
        });
    }

    private void showScanImagePreview(Bitmap bitmap){
        if(bitmap == null) return;
        Bitmap previewBitmap = bitmap;
        int maxDimension = 480;
        int longestSide = Math.max(bitmap.getWidth(), bitmap.getHeight());
        if(longestSide > maxDimension){
            float scale = maxDimension / (float) longestSide;
            int width = Math.max(1, Math.round(bitmap.getWidth() * scale));
            int height = Math.max(1, Math.round(bitmap.getHeight() * scale));
            previewBitmap = Bitmap.createScaledBitmap(bitmap, width, height, true);
        }
        try(ByteArrayOutputStream previewBytes = new ByteArrayOutputStream()){
            if(!previewBitmap.compress(Bitmap.CompressFormat.JPEG, 72, previewBytes)){
                throw new IOException("camera preview encoding failed");
            }
            String dataUri = "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(previewBytes.toByteArray());
            js("onScanImageCaptured(" + JSONObject.quote(dataUri) + ")");
        }catch(Exception e){
            Log.w(TAG, "Could not prepare camera preview for chat", e);
        }finally{
            if(previewBitmap != bitmap) previewBitmap.recycle();
        }
    }

    private Bitmap decodeChatImage(String source) throws IOException {
        if(source.startsWith("data:image/")){
            int comma = source.indexOf(',');
            if(comma < 0 || !source.substring(0, comma).toLowerCase(Locale.US).endsWith(";base64")){
                throw new IOException("The attached image is invalid.");
            }
            byte[] bytes = Base64.getDecoder().decode(source.substring(comma + 1));
            Bitmap bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
            if(bitmap == null) throw new IOException("The attached image could not be decoded.");
            return bitmap;
        }

        return decodeSampledBitmapFromUri(Uri.parse(source), 960);
    }

    private Bitmap decodeChatVideoThumbnail(Uri uri) throws IOException {
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        Bitmap frame = null;
        try {
            retriever.setDataSource(this, uri);
            frame = retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
            if (frame == null) throw new IOException("The selected video has no preview frame.");

            String rotationValue = retriever.extractMetadata(
                    MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION);
            int rotation = 0;
            try {
                rotation = Integer.parseInt(rotationValue == null ? "0" : rotationValue);
            } catch (NumberFormatException error) {
                Log.w(TAG, "Selected video has invalid rotation metadata", error);
            }
            if (rotation % 360 == 0) {
                Bitmap thumbnail = frame;
                frame = null;
                return thumbnail;
            }

            Matrix transform = new Matrix();
            transform.postRotate(rotation);
            Bitmap rotated = Bitmap.createBitmap(
                    frame, 0, 0, frame.getWidth(), frame.getHeight(), transform, true);
            frame.recycle();
            frame = null;
            return rotated;
        } catch (RuntimeException error) {
            throw new IOException("The selected video thumbnail could not be decoded.", error);
        } finally {
            try {
                retriever.release();
            } catch (RuntimeException error) {
                Log.w(TAG, "Could not release selected-video thumbnail retriever", error);
            }
            if (frame != null && !frame.isRecycled()) frame.recycle();
        }
    }

    private String encodeChatImage(Bitmap source) throws IOException {
        int longestSide = Math.max(source.getWidth(), source.getHeight());
        for(int maxDimension = 480; maxDimension >= 320; maxDimension -= 80){
            float scale = Math.min(1f, maxDimension / (float) longestSide);
            int width = Math.max(1, Math.round(source.getWidth() * scale));
            int height = Math.max(1, Math.round(source.getHeight() * scale));
            Bitmap scaled = width == source.getWidth() && height == source.getHeight()
                    ? source
                    : Bitmap.createScaledBitmap(source, width, height, true);
            try(ByteArrayOutputStream bytes = new ByteArrayOutputStream()){
                if(!scaled.compress(Bitmap.CompressFormat.JPEG, 68, bytes)) throw new IOException("Image compression failed.");
                byte[] encoded = bytes.toByteArray();
                if(encoded.length <= 145000) return Base64.getEncoder().encodeToString(encoded);
            }finally{
                if(scaled != source) scaled.recycle();
            }
        }
        throw new IOException("The image is too large to attach. Please choose a smaller photo.");
    }

    private Bitmap decodeChatVideoContactSheet(Uri uri) throws IOException {
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        Bitmap contactSheet = null;
        boolean completed = false;
        try {
            retriever.setDataSource(this, uri);
            String durationValue = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            long durationUs;
            try {
                durationUs = Math.max(0L, Long.parseLong(durationValue == null ? "0" : durationValue)) * 1000L;
            } catch (NumberFormatException ignored) {
                durationUs = 0L;
            }

            final int cellWidth = 320;
            final int cellHeight = 240;
            contactSheet = Bitmap.createBitmap(cellWidth * 2, cellHeight * 2, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(contactSheet);
            canvas.drawColor(Color.BLACK);
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            long lastFrameUs = Math.max(0L, durationUs - 1L);
            long[] frameTimesUs = durationUs > 1L
                    ? new long[]{0L, durationUs / 3L, (durationUs * 2L) / 3L, lastFrameUs}
                    : new long[]{0L, 0L, 0L, 0L};
            int drawnFrames = 0;

            for (int index = 0; index < frameTimesUs.length; index++) {
                Bitmap frame = retriever.getFrameAtTime(
                        frameTimesUs[index],
                        MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                if (frame == null) continue;

                try {
                    float scale = Math.min(
                            cellWidth / (float) frame.getWidth(),
                            cellHeight / (float) frame.getHeight());
                    int width = Math.max(1, Math.round(frame.getWidth() * scale));
                    int height = Math.max(1, Math.round(frame.getHeight() * scale));
                    int column = index % 2;
                    int row = index / 2;
                    int left = column * cellWidth + (cellWidth - width) / 2;
                    int top = row * cellHeight + (cellHeight - height) / 2;
                    canvas.drawBitmap(frame, null, new Rect(left, top, left + width, top + height), paint);
                    drawnFrames++;
                } finally {
                    frame.recycle();
                }
            }

            if (drawnFrames == 0) throw new IOException("No readable frames were found in the selected video.");
            completed = true;
            return contactSheet;
        } catch (RuntimeException error) {
            throw new IOException("The selected video could not be decoded.", error);
        } finally {
            try {
                retriever.release();
            } catch (RuntimeException ignored) {
            }
            if (!completed && contactSheet != null && !contactSheet.isRecycled()) contactSheet.recycle();
        }
    }

    private void submitChatImagePrompt(String prompt, String imageSource){
        submitChatMediaPrompt(prompt, imageSource, false);
    }

    private void analyzeTextDocument(String title, String text){
        String documentTitle = title == null || title.trim().isEmpty() ? "Text document" : title.trim();
        String document = text == null ? "" : text.trim();
        if (document.isEmpty()) {
            js("onImagePromptError(" + JSONObject.quote("The selected text document is empty.") + ")");
            return;
        }
        String request = "Analyze this uploaded text. Give a concise summary, key points, and answer any questions explicitly included. Only use information supported by the text. Document: " + documentTitle + "\n\n" + document;
        if (!LocalTextAnalysisEngine.isAnalysisRequestWithinLimit(request)) {
            js("onImagePromptError(" + JSONObject.quote(
                    "This document is too long to analyze in one request. Please choose a shorter text document.") + ")");
            return;
        }
        if (onlineAssistantAvailable()) {
            askBackend(request);
            return;
        }
        io.execute(() -> {
            String answer = LocalTextAnalysisEngine.analyzeDocument(document, null, language);
            if (answer == null || answer.trim().isEmpty()) {
                answer = "I could not extract readable text to analyze. Try a UTF-8 .txt or .md file.";
            }
            js("onImagePromptResult(" + JSONObject.quote(answer) + ")");
            speakStreamedReply(answer);
        });
    }

    private void submitChatImagesPrompt(String prompt, String imageSourcesJson){
        final String cleanPrompt = prompt == null ? "" : prompt.trim();
        final ArrayList<String> sources = new ArrayList<>();
        try {
            JSONArray selected = new JSONArray(imageSourcesJson == null ? "[]" : imageSourcesJson);
            if (selected.length() > 4) throw new IllegalArgumentException("Too many images");
            for (int index = 0; index < selected.length(); index++) {
                String source = selected.optString(index, "").trim();
                if (!source.isEmpty() && !sources.contains(source)) sources.add(source);
            }
        } catch (Exception error) {
            js("onImagePromptError(" + JSONObject.quote("The selected images could not be read. Please choose them again.") + ")");
            return;
        }
        if (cleanPrompt.isEmpty() || sources.isEmpty()) {
            js("onImagePromptError(" + JSONObject.quote("Add a question and at least one photo, then try again.") + ")");
            return;
        }
        if (!onlineAssistantAvailable()) {
            analyzeChatImagesLocally(cleanPrompt, sources);
            return;
        }

        io.execute(() -> {
            ArrayList<Bitmap> bitmaps = new ArrayList<>();
            HttpURLConnection connection = null;
            try {
                String token = backendToken();
                if ((token == null || token.isEmpty()) && temporaryBackendToken != null) token = temporaryBackendToken;
                if (token == null || token.isEmpty()) throw new IOException("The AI server token is unavailable.");

                JSONArray images = new JSONArray();
                int totalEncodedLength = 0;
                for (String source : sources) {
                    Bitmap bitmap = decodeChatImage(source);
                    bitmaps.add(bitmap);
                    String encoded = encodeChatImage(bitmap);
                    totalEncodedLength += encoded.length();
                    if (totalEncodedLength > 800000) throw new IOException("The selected images are too large to send together.");
                    images.put(new JSONObject().put("image", encoded).put("mediaType", "image/jpeg"));
                }

                JSONObject request = new JSONObject();
                request.put("prompt", cleanPrompt);
                request.put("images", images);
                request.put("language", language);
                connection = openBackendConnection(backendUrl() + "/api/vision");
                connection.setRequestMethod("POST");
                connection.setDoOutput(true);
                connection.setConnectTimeout(20000);
                connection.setReadTimeout(60000);
                connection.setRequestProperty("Authorization", "Bearer " + token);
                connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
                connection.setRequestProperty("Accept", "application/json");
                writeJsonRequest(connection, request);
                int status = connection.getResponseCode();
                InputStream responseStream = status >= 400 ? connection.getErrorStream() : connection.getInputStream();
                String responseText = responseStream == null ? "" : read(responseStream);
                JSONObject response = new JSONObject(responseText.isEmpty() ? "{}" : responseText);
                if (status < 200 || status >= 300) {
                    String detail = response.optString("error", response.optString("message", "Image request failed (HTTP " + status + ")."));
                    throw new IOException(detail);
                }
                String answer = response.optString("text", "").trim();
                if (answer.isEmpty()) throw new IOException("The image service returned an empty answer.");
                js("onImagePromptResult(" + JSONObject.quote(answer) + ")");
                speakStreamedReply(answer);
            } catch (Exception error) {
                Log.w(TAG, "Chat multi-image prompt request failed", error);
                for (Bitmap bitmap : bitmaps) if (bitmap != null && !bitmap.isRecycled()) bitmap.recycle();
                bitmaps.clear();
                try {
                    String localAnswer = analyzeChatImageSourcesLocally(cleanPrompt, sources);
                    js("onImagePromptResult(" + JSONObject.quote(localAnswer) + ")");
                    speakStreamedReply(localAnswer);
                    return;
                } catch (Exception localError) {
                    Log.w(TAG, "Local multi-image analysis failed", localError);
                }
                js("onImagePromptError(" + JSONObject.quote("I could not read those photos. Please try selecting them again.") + ")");
            } finally {
                if (connection != null) connection.disconnect();
                for (Bitmap bitmap : bitmaps) if (bitmap != null && !bitmap.isRecycled()) bitmap.recycle();
            }
        });
    }

    private void submitChatVideoPrompt(String prompt, String videoSource){
        submitChatMediaPrompt(prompt, videoSource, true);
    }

    private void submitChatMediaPrompt(String prompt, String mediaSource, boolean video){
        final String cleanPrompt = prompt == null ? "" : prompt.trim();
        final String source = mediaSource == null ? "" : mediaSource.trim();
        final String mediaLabel = video ? "video" : "photo";
        if(cleanPrompt.isEmpty() || source.isEmpty()){
            js("onImagePromptError(" + JSONObject.quote("Add a question and " + mediaLabel + ", then try again.") + ")");
            return;
        }
        if (!video && !onlineAssistantAvailable()) {
            analyzeChatImagesLocally(cleanPrompt, Collections.singletonList(source));
            return;
        }
        if(!backendAccessEnabled() || !isBackendUrl(backendUrl())){
            if (!video) analyzeChatImagesLocally(cleanPrompt, Collections.singletonList(source));
            else js("onImagePromptError(" + JSONObject.quote("Offline video analysis is not available. The video remains on this device.") + ")");
            return;
        }

        io.execute(() -> {
            Bitmap bitmap = null;
            HttpURLConnection connection = null;
            try{
                String token = backendToken();
                if((token == null || token.isEmpty()) && temporaryBackendToken != null) token = temporaryBackendToken;
                if(token == null || token.isEmpty()) throw new IOException("The AI server token is unavailable.");
                bitmap = video ? decodeChatVideoContactSheet(Uri.parse(source)) : decodeChatImage(source);
                JSONObject request = new JSONObject();
                request.put("prompt", video
                    ? "Analyze the attached contact sheet of video frames in chronological order, then answer the user's request. " + cleanPrompt
                    : cleanPrompt);
                request.put("image", encodeChatImage(bitmap));
                request.put("mediaType", "image/jpeg");
                request.put("language", language);
                connection = openBackendConnection(backendUrl() + "/api/vision");
                connection.setRequestMethod("POST");
                connection.setDoOutput(true);
                connection.setConnectTimeout(20000);
                connection.setReadTimeout(60000);
                connection.setRequestProperty("Authorization", "Bearer " + token);
                connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
                connection.setRequestProperty("Accept", "application/json");
                writeJsonRequest(connection, request);
                int status = connection.getResponseCode();
                InputStream responseStream = status >= 400 ? connection.getErrorStream() : connection.getInputStream();
                String responseText = responseStream == null ? "" : read(responseStream);
                JSONObject response = new JSONObject(responseText.isEmpty() ? "{}" : responseText);
                if(status < 200 || status >= 300){
                    String detail = response.optString("error", response.optString("message", "Image request failed (HTTP " + status + ")."));
                    throw new IOException(detail);
                }
                String answer = response.optString("text", "").trim();
                if(answer.isEmpty()) throw new IOException("The image service returned an empty answer.");
                js("onImagePromptResult(" + JSONObject.quote(answer) + ")");
                speakStreamedReply(answer);
            }catch(Exception error){
                Log.w(TAG, "Chat media prompt request failed", error);
                if (!video) {
                    try {
                        String localAnswer = analyzeChatImageSourcesLocally(cleanPrompt, Collections.singletonList(source));
                        js("onImagePromptResult(" + JSONObject.quote(localAnswer) + ")");
                        speakStreamedReply(localAnswer);
                        return;
                    } catch (Exception localError) {
                        Log.w(TAG, "Local image analysis failed", localError);
                    }
                }
                String message = !video
                    ? "I could not read that photo. Please try selecting another image."
                    : error.getMessage();
                if(message == null || message.trim().isEmpty()) message = "I could not analyze that video. Please try again.";
                js("onImagePromptError(" + JSONObject.quote(message) + ")");
            }finally{
                if(connection != null) connection.disconnect();
                if(bitmap != null && !bitmap.isRecycled()) bitmap.recycle();
            }
        });
    }

    private void analyzeChatImagesLocally(String prompt, List<String> sources){
        io.execute(() -> {
            try {
                String answer = analyzeChatImageSourcesLocally(prompt, sources);
                js("onImagePromptResult(" + JSONObject.quote(answer) + ")");
                speakStreamedReply(answer);
            } catch (Exception error) {
                Log.w(TAG, "Local image analysis failed", error);
                String message = "I could not read that image. Please try selecting another photo.";
                js("onImagePromptError(" + JSONObject.quote(message) + ")");
            }
        });
    }

    private String analyzeChatImageSourcesLocally(String prompt, List<String> sources) throws IOException {
        ArrayList<String> findings = new ArrayList<>();
        for (int index = 0; index < sources.size(); index++) {
            Bitmap bitmap = decodeChatImage(sources.get(index));
            try {
                String finding = LocalImageAnalysisEngine.analyze(bitmap, prompt, language);
                findings.add(sources.size() > 1 ? "Photo " + (index + 1) + ":\n" + finding : finding);
            } finally {
                if (!bitmap.isRecycled()) bitmap.recycle();
            }
        }
        return String.join("\n\n", findings);
    }

    private void analyzeLiveCameraFrameInternal(byte[] jpeg, String languageTag) {
        if (!canAttemptAssistantBackend() || !isBackendUrl(backendUrl()) || backendToken().isEmpty()) {
            reportLiveCameraServerUnavailable(new IOException("Live vision server is unavailable."));
            return;
        }
        Bitmap bitmap = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length);
        if (bitmap == null) {
            reportLiveCameraServerUnavailable(new IOException("Live camera frame could not be decoded."));
            return;
        }
        String answer;
        try {
            String token = backendToken();
            JSONObject request = new JSONObject();
            request.put("image", Base64.getEncoder().encodeToString(jpeg));
            request.put("mediaType", "image/jpeg");
            request.put(
                    "prompt",
                    "Identify the main object the camera is pointed at. Prioritize the object " +
                            "near the center and closest to the camera. Explain what it is commonly " +
                            "used for and mention notable visible features. If you are uncertain, " +
                            "say so instead of guessing. Answer concisely."
            );
            request.put("language", languageTag == null || languageTag.trim().isEmpty()
                    ? language : languageTag);
            HttpURLConnection connection = null;
            try {
                connection = openBackendConnection(backendUrl() + "/api/vision");
                connection.setRequestMethod("POST");
                connection.setDoOutput(true);
                connection.setConnectTimeout(20000);
                connection.setReadTimeout(60000);
                connection.setRequestProperty("Authorization", "Bearer " + token);
                connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
                connection.setRequestProperty("Accept", "application/json");
                writeJsonRequest(connection, request);
                int status = connection.getResponseCode();
                InputStream responseStream = status >= 400
                        ? connection.getErrorStream() : connection.getInputStream();
                String responseText = responseStream == null ? "" : read(responseStream);
                JSONObject response = new JSONObject(responseText.isEmpty() ? "{}" : responseText);
                if (status < 200 || status >= 300) {
                    throw new IOException(response.optString(
                            "error", "Live camera vision failed (HTTP " + status + ")."));
                }
                answer = response.optString("text", "").trim();
                if (answer.isEmpty()) throw new IOException("Live camera vision returned an empty answer.");
            } finally {
                if (connection != null) connection.disconnect();
            }
        } catch (Exception error) {
            reportLiveCameraServerUnavailable(error);
            return;
        } finally {
            if (!bitmap.isRecycled()) bitmap.recycle();
        }
        publishLiveObjectAnswer(answer);
    }

    private void reportLiveCameraServerUnavailable(Exception error) {
        Log.w(TAG, "Live camera request could not be completed by the server", error);
        runOnUiThread(() -> {
            if (destroyed) return;
            if (liveConversationCameraStarted) stopLiveConversationCamera();
            js("onNativeLiveCameraServerUnavailable && onNativeLiveCameraServerUnavailable()");
        });
    }

    private void publishLiveObjectAnswer(String answer) {
        String cleanAnswer = answer == null ? "" : answer.trim();
        if (cleanAnswer.isEmpty()) return;
        runOnUiThread(() -> {
            if (destroyed || !liveConversationCameraStarted) return;
            js("onNativeLiveObjectAnswer && onNativeLiveObjectAnswer("
                    + JSONObject.quote(cleanAnswer) + ")");
            speakStreamedReply(cleanAnswer);
        });
    }

    private void analyzeScanImage(Bitmap bitmap){
        if(bitmap == null) return;
        io.execute(() -> {
            HttpURLConnection connection = null;
            try {
                if (!onlineAssistantAvailable()) {
                    speak(LocalImageAnalysisEngine.analyze(bitmap, "Describe the visible scene and readable text.", language));
                    return;
                }
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                bitmap.compress(Bitmap.CompressFormat.JPEG, 82, bytes);
                String token = backendToken();
                if((token == null || token.isEmpty()) && temporaryBackendToken != null) token = temporaryBackendToken;
                if(!backendAccessEnabled() || !isBackendUrl(backendUrl()) || token == null || token.isEmpty()){
                    speak(LocalImageAnalysisEngine.analyze(bitmap, "Describe the visible scene and readable text.", language));
                    return;
                }
                JSONObject request = new JSONObject();
                request.put("image", Base64.getEncoder().encodeToString(bytes.toByteArray()));
                request.put("mediaType", "image/jpeg");
                request.put("prompt", "Scan this camera view as an assistant. Describe the surroundings, people, objects, readable text, signs, colors, and useful safety or navigation details. Be concise and say clearly when something cannot be identified.");
                request.put("language", language);
                connection = openBackendConnection(backendUrl()+"/api/vision");
                connection.setRequestMethod("POST");
                connection.setDoOutput(true);
                connection.setConnectTimeout(10000);
                connection.setReadTimeout(30000);
                connection.setRequestProperty("Authorization","Bearer "+token);
                connection.setRequestProperty("Content-Type","application/json");
                writeJsonRequest(connection, request);
                int code=connection.getResponseCode();
                String body=read(code>=400?connection.getErrorStream():connection.getInputStream());
                if(code==404){
                    speak(LocalImageAnalysisEngine.analyze(bitmap, "Describe the visible scene and readable text.", language));
                    return;
                }
                if(code<200 || code>=300) throw new IOException("vision http "+code);
                String result=new JSONObject(body).optString("text","").trim();
                if(result.isEmpty()) throw new IOException("empty vision response");
                speak(result);
            } catch(Exception e) {
                Log.w(TAG, "Camera image analysis failed", e);
                try {
                    speak(LocalImageAnalysisEngine.analyze(bitmap, "Describe the visible scene and readable text.", language));
                } catch (Exception localError) {
                    Log.w(TAG, "Local camera image analysis failed", localError);
                    speak("I could not analyze that image. Please try again.");
                }
            } finally {
                if (connection != null) connection.disconnect();
                bitmap.recycle();
            }
        });
    }

    private void askBackend(String message){ askBackend(message,false); }

    private void routeAssistantRequest(String message){
        String request = message == null ? "" : message;
        if (dispatchMediaGenerationRequest(request)) return;
        if (ImageSearchPolicy.isExplicitImageRequest(request)) {
            String imageQuery = ImageSearchPolicy.getSearchQuery(request);
            String response = imageQuery.isEmpty()
                    ? "What would you like to see?"
                    : "I'll find relevant images and show them here.";
            js("window.assistantStreamingComplete && window.assistantStreamingComplete("
                    + JSONObject.quote(response) + ")");
            speak(response);
            if (!imageQuery.isEmpty()) requestImageSearch(imageQuery, request);
            return;
        }
        String normalizedRequest = MultilingualVoiceCommandNormalizer.normalizeActionCommand(
            correctCommonCommandErrors(request.trim())
        );
        if (handleLocalAppOrMediaCommand(normalizedRequest)) return;

        boolean onlineAvailable = canAttemptAssistantBackend();
        if (!onlineAvailable && analyzeParagraphInBackground(request)) return;
        LocalAssistantRouter.Decision decision = LocalAssistantRouter.route(
            request,
                language,
            previousUserRequest(request),
            onlineAvailable,
                this,
            OnDeviceLanguageModel.INSTANCE.isAvailable(this)
        );
        LocalAssistantRouter.Route route = decision.getRoute();
        if (route == LocalAssistantRouter.Route.ON_DEVICE_AI) {
            answerWithOnDeviceModel(request, language, onlineAvailable);
            return;
        }
        if (route == LocalAssistantRouter.Route.ONLINE_AI) {
            String forwardedRequest = decision.getForwardedRequest();
            String onlineRequest = forwardedRequest == null ? message : forwardedRequest;
            askBackend(onlineRequest, LocalAssistantRouter.isExplicitSearchRequest(onlineRequest));
            return;
        }
        speak(decision.getAnswer());
    }

    private void answerWithOnDeviceModel(
            String request,
            String responseLanguage,
            boolean onlineAvailable
    ) {
        new Thread(() -> {
            String requestId = java.util.UUID.randomUUID().toString();
            try {
                NotesDb conversationDb = new NotesDb(MainActivity.this);
                String answer = OnDeviceLanguageModel.INSTANCE.generate(
                        MainActivity.this,
                        request,
                        responseLanguage,
                        new JSONArray()
                );
                String sessionId = prefs.getString("chat_session_id", "");
                try {
                    conversationDb.beginAssistantTurn(
                            requestId,
                            sessionId == null ? "" : sessionId,
                            request,
                            responseLanguage
                    );
                    conversationDb.completeAssistantTurnAndRead(requestId, answer, "SUCCESS");
                } catch (RuntimeException databaseError) {
                    Log.e(TAG, "[UNIS_TRACE][" + requestId + "] could not save local AI response", databaseError);
                }
                runOnUiThread(() -> speak(answer));
            } catch (Exception modelError) {
                Log.e(TAG, "[UNIS_TRACE][" + requestId + "] on-device AI failed", modelError);
                LocalAssistantRouter.Decision fallback = LocalAssistantRouter.route(
                        request,
                        responseLanguage,
                        previousUserRequest(request),
                        onlineAvailable,
                        MainActivity.this,
                        false
                );
                runOnUiThread(() -> {
                    if (fallback.getRoute() == LocalAssistantRouter.Route.ONLINE_AI) {
                        String forwardedRequest = fallback.getForwardedRequest();
                        askBackend(forwardedRequest == null ? request : forwardedRequest);
                    } else {
                        String fallbackAnswer = fallback.getAnswer();
                        speak(fallbackAnswer == null || fallbackAnswer.trim().isEmpty()
                                ? "The on-device AI model could not answer. Check its installation in Settings."
                                : fallbackAnswer);
                    }
                });
            }
        }, "unis-on-device-ai").start();
    }

    private boolean handleLocalAppOrMediaCommand(String command) {
        String normalized = MultilingualVoiceCommandNormalizer.normalizeActionCommand(command);
        String low = normalized.toLowerCase(Locale.US).trim();
        if (handleTargetedMusicCommand(low) || handleMediaCommand(low)) return true;

        String appTarget = AppLaunchCommandMatcher.target(normalized);
        if (appTarget == null) return false;

        openAppOrUrl(appTarget);
        return true;
    }

    private String requestTemporaryBackendToken(String adminToken) throws Exception {
        if (adminToken == null || adminToken.trim().isEmpty()) throw new IOException("backend token missing");
        adminToken = adminToken.trim();
        HttpURLConnection tokenRequest = null;
        try {
            tokenRequest = openBackendConnection(backendUrl() + "/auth/token");
            tokenRequest.setRequestMethod("POST");
            tokenRequest.setConnectTimeout(10000);
            tokenRequest.setReadTimeout(15000);
            tokenRequest.setRequestProperty("Authorization", "Bearer " + adminToken);
            tokenRequest.setRequestProperty("Content-Type", "application/json");
            tokenRequest.setRequestProperty("Accept", "application/json");

            int code = tokenRequest.getResponseCode();
            String body = read(code >= 400 ? tokenRequest.getErrorStream() : tokenRequest.getInputStream());
            if (code == 401) {
                throw new IOException("backend token rejected while refreshing access token");
            }
            if (code < 200 || code >= 300) {
                throw new IOException("token refresh http " + code + " " + body);
            }

            JSONObject payload = new JSONObject(body);
            String accessToken = payload.optString("accessToken", "").trim();
            if (accessToken.isEmpty()) {
                throw new IOException("token refresh response missing accessToken");
            }

            temporaryBackendToken = accessToken;
            return accessToken;
        } finally {
            if (tokenRequest != null) tokenRequest.disconnect();
        }
    }

    private String refreshTemporaryBackendToken() throws Exception {
        if (offlineAssistantMode()) throw new IOException("Network access is disabled in local-only mode.");
        String storedToken = backendToken();
        try {
            return requestTemporaryBackendToken(storedToken);
        } catch (IOException storedFailure) {
            throw storedFailure;
        }
    }

    private void clearStoredBackendTokenForRecovery() {
        temporaryBackendToken = null;
        try {
            secureBlobPrefs.edit()
                    .remove("secure_" + SERVER_STAGE_TOKEN_KEY)
                    .remove("secure_backend_token")
                    .apply();
        } catch (Exception e) {
            Log.w(TAG, "Could not clear a rejected saved backend credential", e);
        }
    }

    private String readStreamingChat(HttpURLConnection connection) throws IOException {
        StringBuilder answer = new StringBuilder();
        boolean started = false;
        String event = "";
        try(BufferedReader reader = new BufferedReader(new InputStreamReader(connection.getInputStream(), StandardCharsets.UTF_8))){
            String line;
            while((line = reader.readLine()) != null){
                if(line.startsWith("event:")){
                    event = line.substring(6).trim();
                    continue;
                }
                if(!line.startsWith("data:")){
                    if(line.isEmpty()) event = "";
                    continue;
                }
                String data = line.substring(5).trim();
                if(data.isEmpty()) continue;
                JSONObject payload;
                try {
                    payload = new JSONObject(data);
                } catch(Exception error) {
                    throw new IOException("invalid AI stream event", error);
                }
                if("error".equals(event) || "error".equals(payload.optString("type"))){
                    String providerError = payload.optString("error", "").trim();
                    if(providerError.isEmpty()) providerError = payload.optString("message", "").trim();
                    if(providerError.isEmpty()) providerError = "The AI provider request failed.";
                    throw new IOException(providerError);
                }
                if(!"chunk".equals(event) && !"chunk".equals(payload.optString("type"))) continue;
                String chunk = payload.optString("text", "");
                if(chunk.isEmpty()) continue;
                if(!started){
                    started = true;
                    js("assistantStreamingStart()");
                }
                answer.append(chunk);
                js("assistantStreamingChunk("+JSONObject.quote(chunk)+")");
                event = "";
            }
        }
        String result = answer.toString().trim();
        if(result.isEmpty()) throw new IOException("empty AI response");
        return result;
    }

    private String readOrchestratedResponse(HttpURLConnection connection) throws IOException {
        JSONObject payload;
        try {
            payload = new JSONObject(read(connection.getInputStream()));
        } catch (Exception error) {
            throw new IOException("Invalid AI orchestration response", error);
        }

        String text = payload.optString("answer", payload.optString("text", "")).trim();
        if (text.isEmpty()) throw new IOException("AI orchestration returned an empty response");
        return text;
    }

    private void speakStreamedReply(String text){
        speakStreamedReply(text, null);
    }

    private void speakStreamedReply(String text, String responseLanguageTag){
        if(text == null || text.trim().isEmpty()) return;
        if(chatModeSilent){
            addDialogue("model", text.trim());
            finishSilentReplyState();
            return;
        }
        String spokenText = text.replaceFirst("(?is)\\n\\s*Sources:\\s*\\n.*$", "").trim();
        speak(spokenText.isEmpty() ? text : spokenText, false, false, responseLanguageTag);
    }

    private void finishSilentReplyState(){
        boolean resumeListening = powerButtonTriggered || continuous || passive;
        setVoiceState(VoiceState.IDLE);
        if (AssistantStateManager.getState() == AssistantState.PROCESSING) {
            AssistantStateManager.updateState(AssistantState.IDLE);
        }
        if (continuous || passive) {
            scheduleVoiceRestart();
        } else if (!resumeListening) {
            js("setNativeVoiceState('IDLE')");
        }
    }

    private void fallbackToLocalAssistant(String message, String statusMessage){
        setSmartSwitchState(false, statusMessage);
        if (hasValidatedInternet()) scheduleNextSmartSwitchCheck();
        LocalAssistantRouter.Decision fallback = LocalAssistantRouter.route(
            message, language, previousUserRequest(message), false, this);
        String answer = localFallbackAnswer(fallback, language, statusMessage);
        speak(withOnlineFailureNotice(answer, statusMessage));
    }

    private void fallbackToLocalAssistantForTurn(
            String requestId,
            String message,
            String responseLanguage,
            String statusMessage,
            String outcome) {
        js("assistantStreamingAbort()");
        setSmartSwitchState(false, statusMessage);
        if (hasValidatedInternet()) scheduleNextSmartSwitchCheck();
        LocalAssistantRouter.Decision fallback = LocalAssistantRouter.route(
                message,
                responseLanguage,
                previousUserRequest(message),
                false,
                this,
                OnDeviceLanguageModel.INSTANCE.isAvailable(this));
        if (fallback.getRoute() == LocalAssistantRouter.Route.ON_DEVICE_AI) {
            runOnDeviceFallbackForTurn(requestId, message, responseLanguage, statusMessage, outcome);
            return;
        }
        String answer = localFallbackAnswer(fallback, responseLanguage, statusMessage);
        answer = withOnlineFailureNotice(answer, statusMessage);
        try {
            String storedAnswer = notesDb.completeAssistantTurnAndRead(requestId, answer, outcome);
            speak(storedAnswer, false, true, responseLanguage);
        } catch (RuntimeException databaseError) {
            Log.e(TAG, "[UNIS_TRACE][" + requestId + "] could not persist local fallback response", databaseError);
            speak("I couldn't save the assistant response locally.");
        }
    }

    private void runOnDeviceFallbackForTurn(
            String requestId,
            String message,
            String responseLanguage,
            String statusMessage,
            String outcome) {
        new Thread(() -> {
            String answer;
            try {
                JSONArray history = notesDb.recentAssistantHistory(requestId);
                answer = OnDeviceLanguageModel.INSTANCE.generate(
                        this,
                        message,
                        responseLanguage,
                        history
                );
            } catch (Exception modelError) {
                Log.e(TAG, "[UNIS_TRACE][" + requestId + "] on-device fallback failed", modelError);
                LocalAssistantRouter.Decision fallback = LocalAssistantRouter.route(
                        message,
                        responseLanguage,
                        previousUserRequest(message),
                        false,
                        this,
                        false
                );
                answer = localFallbackAnswer(fallback, responseLanguage, statusMessage);
            }

            String response = withOnlineFailureNotice(answer, statusMessage);
            try {
                String storedAnswer = notesDb.completeAssistantTurnAndRead(requestId, response, outcome);
                speak(storedAnswer, false, true, responseLanguage);
            } catch (RuntimeException databaseError) {
                Log.e(TAG, "[UNIS_TRACE][" + requestId + "] could not persist on-device fallback", databaseError);
                speak("I couldn't save the assistant response locally.");
            }
        }, "unis-on-device-fallback").start();
    }

    private String localFallbackAnswer(
            LocalAssistantRouter.Decision fallback,
            String responseLanguage,
            String statusMessage) {
        if (fallback.getRoute() == LocalAssistantRouter.Route.CONTROLLED_FALLBACK &&
                statusMessage != null &&
                (statusMessage.toLowerCase(Locale.ROOT).contains("rate-limit") ||
                        statusMessage.toLowerCase(Locale.ROOT).contains("quota"))) {
            return LocalAssistantRouter.rateLimitedMessage(responseLanguage);
        }
        String answer = fallback.getAnswer();
        return answer == null || answer.trim().isEmpty()
                ? "The online assistant is unavailable. Local commands and built-in features remain available."
                : answer;
    }

    private String withOnlineFailureNotice(String answer, String statusMessage) {
        String notice = "Online AI could not complete this request";
        if (statusMessage != null && !statusMessage.trim().isEmpty()) {
            notice += ": " + statusMessage.trim();
        }
        return notice + ". Local response (may be limited): " + answer;
    }

    private void requestGeneratedMedia(String kind, String prompt){
        final String mediaKind = "video".equalsIgnoreCase(kind) ? "video" : "image";
        final String cleanPrompt = prompt == null ? "" : prompt.trim();
        if(cleanPrompt.isEmpty()){
            js("onGenerationError(" + JSONObject.quote("Please describe the media you want to create.") + ")");
            return;
        }
        if(!backendAccessEnabled() || !isBackendUrl(backendUrl())){
            js("onGenerationError(" + JSONObject.quote(
                    "Connect the main UNIS backend to generate images or videos."
            ) + ")");
            return;
        }
        io.execute(() -> {
            HttpURLConnection connection = null;
            try {
                String token = backendToken();
                if((token == null || token.isEmpty()) && temporaryBackendToken != null) token = temporaryBackendToken;
                if(token == null || token.isEmpty()) throw new IOException("backend token missing");
                JSONObject request = new JSONObject().put("prompt", cleanPrompt).put("language", language);
                connection = openBackendConnection(backendUrl()+"/api/generate/"+mediaKind);
                connection.setRequestMethod("POST");
                connection.setDoOutput(true);
                connection.setConnectTimeout(10000);
                connection.setReadTimeout(90000);
                connection.setRequestProperty("Authorization", "Bearer " + token);
                connection.setRequestProperty("Content-Type", "application/json");
                writeJsonRequest(connection, request);
                int code = connection.getResponseCode();
                String body = read(code >= 400 ? connection.getErrorStream() : connection.getInputStream());
                if(code < 200 || code >= 300){
                    String message = "Media generation is unavailable right now.";
                    try { message = new JSONObject(body).optString("error", message); } catch(Exception ignored) {}
                    if ("image".equals(mediaKind) && code == 429) {
                        message = "The image provider has reached its quota or rate limit. Check the server's Gemini billing and image-generation quota.";
                    } else if ("image".equals(mediaKind) && code == 503) {
                        message = "Image generation is not configured on the server.";
                    }
                    final String errorMessage = message;
                    js("onGenerationError(" + JSONObject.quote(errorMessage) + ")");
                    return;
                }
                JSONObject response = new JSONObject(body);
                if ("video".equals(mediaKind) && code == HttpURLConnection.HTTP_ACCEPTED) {
                    String taskId = response.optString("taskId", "").trim();
                    if (!taskId.matches("[A-Fa-f0-9]{8}-[A-Fa-f0-9]{4}-[A-Fa-f0-9]{4}-[A-Fa-f0-9]{4}-[A-Fa-f0-9]{12}")) {
                        throw new IOException("Video generator returned an invalid task identifier.");
                    }
                    videoGenerationIo.execute(() -> pollGeneratedVideo(taskId));
                    return;
                }
                String dataUrl = response.optString("dataUrl", response.optString("url", "")).trim();
                if(dataUrl.isEmpty()) throw new IOException("generator returned no media");
                deliverGeneratedMedia(mediaKind, dataUrl);
            } catch(Exception e) {
                Log.w(TAG, "Media generation request failed", e);
                if ("image".equals(mediaKind)) {
                    js("onGenerationError(" + JSONObject.quote("Image generation request failed. Check the HTTPS connection and try again.") + ")");
                } else {
                    js("onGenerationError(" + JSONObject.quote("Media generation failed. Please try again.") + ")");
                }
            } finally {
                if(connection != null) connection.disconnect();
            }
        });
    }

    private void pollGeneratedVideo(String taskId) {
        String token = backendToken();
        if ((token == null || token.isEmpty()) && temporaryBackendToken != null) {
            token = temporaryBackendToken;
        }
        if (token == null || token.isEmpty()) {
            js("onGenerationError(\"Video status authentication is unavailable.\")");
            return;
        }

        String endpoint = backendUrl().trim().replaceAll("/+$", "") +
                "/api/generate/video/" + taskId;
        int consecutiveFailures = 0;
        for (int attempt = 0; attempt < 120; attempt++) {
            if (destroyed || Thread.currentThread().isInterrupted()) return;
            HttpURLConnection connection = null;
            try {
                connection = openBackendConnection(endpoint);
                connection.setRequestMethod("GET");
                connection.setConnectTimeout(10000);
                connection.setReadTimeout(15000);
                connection.setInstanceFollowRedirects(false);
                connection.setRequestProperty("Authorization", "Bearer " + token);
                connection.setRequestProperty("Accept", "application/json");
                int code = connection.getResponseCode();
                String body = read(code >= 400 ? connection.getErrorStream() : connection.getInputStream());
                if (code < 200 || code >= 300) {
                    String message = "Video status request failed.";
                    try {
                        message = new JSONObject(body).optString("error", message);
                    } catch (org.json.JSONException ignored) {
                    }
                    throw new IOException(message);
                }
                JSONObject status = new JSONObject(body);
                consecutiveFailures = 0;
                String state = status.optString("status", "").trim().toLowerCase(Locale.ROOT);
                if ("completed".equals(state)) {
                    String videoUrl = status.optString("videoUrl", "").trim();
                    URL parsedVideoUrl = new URL(videoUrl);
                    if (!"https".equalsIgnoreCase(parsedVideoUrl.getProtocol()) ||
                            parsedVideoUrl.getHost().isEmpty() ||
                            parsedVideoUrl.getUserInfo() != null) {
                        throw new IOException("Video generator returned an invalid video URL.");
                    }
                    deliverGeneratedMedia("video", videoUrl);
                    return;
                }
                if ("failed".equals(state)) {
                    String error = status.optString("error", "Video generation failed.");
                    js("onGenerationError(" + JSONObject.quote(error) + ")");
                    return;
                }
                if (!"pending".equals(state) && !"processing".equals(state) && !"queued".equals(state)) {
                    throw new IOException("Video generator returned an unknown task status.");
                }
            } catch (IOException error) {
                Log.w(TAG, "Video generation status request failed", error);
                if (++consecutiveFailures >= 3) {
                    if (!destroyed) {
                        js("onGenerationError(" + JSONObject.quote(
                                "Video generation status could not be retrieved. Please try again.") + ")");
                    }
                    return;
                }
            } catch (Exception error) {
                Log.w(TAG, "Invalid video generation status response", error);
                if (!destroyed) {
                    js("onGenerationError(\"Video generation returned an invalid status response.\")");
                }
                return;
            } finally {
                if (connection != null) connection.disconnect();
            }

            if (attempt < 119) {
                try {
                    Thread.sleep(5000L);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }
        if (!destroyed) {
            js("onGenerationError(\"Video generation timed out. Please try again.\")");
        }
    }

    private void deliverGeneratedMedia(String kind, String source){
        if(source == null || source.isEmpty()){
            js("onGenerationError(\"The generator returned no media.\")");
            return;
        }
        if(!source.startsWith("data:")){
            js("onGeneratedMedia(" + JSONObject.quote(kind) + "," + JSONObject.quote(source) + ")");
            return;
        }
        int separator = source.indexOf(',');
        String metadata = separator > 5 ? source.substring(5, separator) : "";
        String mimeType = metadata.split(";", 2)[0].trim().toLowerCase(Locale.US);
        if(separator < 0 || !metadata.toLowerCase(Locale.US).endsWith(";base64") || mimeType.isEmpty()){
            js("onGenerationError(\"The generated image has an invalid format.\")");
            return;
        }
        if(!"image".equalsIgnoreCase(kind)){
            js("onGeneratedMedia(" + JSONObject.quote(kind) + "," + JSONObject.quote(source) + ")");
            return;
        }
        if(!mimeType.startsWith("image/")){
            js("onGenerationError(\"The generated image has an invalid format.\")");
            return;
        }
        String encoded = source.substring(separator + 1);
        if(encoded.isEmpty()){
            js("onGenerationError(\"The generator returned an empty image.\")");
            return;
        }
        String transferId = randomState();
        int chunkCount = (encoded.length() + 48 * 1024 - 1) / (48 * 1024);
        runOnUiThread(() -> {
            if(destroyed || isFinishing() || web == null) return;
            String begin = "window.beginNativeMediaTransfer(" + JSONObject.quote(transferId) + "," +
                    JSONObject.quote(kind) + "," + JSONObject.quote(mimeType) + "," + chunkCount + ")";
            web.evaluateJavascript(begin, result ->
                    sendGeneratedMediaChunk(transferId, encoded, 0));
        });
    }

    private void sendGeneratedMediaChunk(String transferId, String encoded, int offset){
        if(destroyed || isFinishing() || web == null) return;
        if(offset >= encoded.length()){
            web.evaluateJavascript("window.finishNativeMediaTransfer(" + JSONObject.quote(transferId) + ")", null);
            return;
        }
        int end = Math.min(offset + 48 * 1024, encoded.length());
        String chunk = encoded.substring(offset, end);
        String append = "window.appendNativeMediaTransferChunk(" + JSONObject.quote(transferId) + "," +
                JSONObject.quote(chunk) + ")";
        web.evaluateJavascript(append, result ->
                sendGeneratedMediaChunk(transferId, encoded, end));
    }

    private void requestImageSearch(String query, String requestQuestion){
        requestImageSearch(query, requestQuestion, null, null);
    }

    private void requestImageSearch(String query, String requestQuestion, String targetBubbleId){
        requestImageSearch(query, requestQuestion, targetBubbleId, null);
    }

    private void requestImageSearch(String query, String requestQuestion, String targetBubbleId, String requestId){
        String cleanQuery = query == null ? "" : query.trim();
        String cleanRequestQuestion = requestQuestion == null ? "" : requestQuestion.trim();
        String cleanTargetBubbleId = targetBubbleId == null ? "" : targetBubbleId.trim();
        String cleanRequestId = requestId == null ? "" : requestId.trim();
        if(cleanQuery.isEmpty()){
            js("onImageSearchError(" + JSONObject.quote("Enter a person or topic to search for images.") + ", "
                    + JSONObject.quote(cleanTargetBubbleId) + ", " + JSONObject.quote(cleanRequestId) + ")");
            return;
        }
        if (!backendAccessEnabled() || !isBackendUrl(backendUrl())) {
            js("onImageSearchError(" + JSONObject.quote("Online image search is unavailable; local features remain active.") + ", "
                    + JSONObject.quote(cleanTargetBubbleId) + ", " + JSONObject.quote(cleanRequestId) + ")");
            return;
        }
        if (!cleanTargetBubbleId.isEmpty()) {
            js("onImageSearchLoading(" + JSONObject.quote(cleanTargetBubbleId) + ", "
                    + JSONObject.quote(cleanRequestId) + ")");
        }
        imageSearchIo.execute(() -> {
            HttpURLConnection connection = null;
            try {
                String token = backendToken();
                if((token == null || token.isEmpty()) && temporaryBackendToken != null) token = temporaryBackendToken;
                if(token == null || token.isEmpty()) throw new IOException("backend token missing");
                String endpoint = backendUrl() + "/api/search/images?q=" + URLEncoder.encode(cleanQuery, "UTF-8");
                connection = openBackendConnection(endpoint);
                connection.setRequestMethod("GET");
                connection.setConnectTimeout(10000);
                connection.setReadTimeout(20000);
                connection.setRequestProperty("Authorization", "Bearer " + token);
                connection.setRequestProperty("Accept", "application/json");
                int code = connection.getResponseCode();
                String body = read(code >= 400 ? connection.getErrorStream() : connection.getInputStream());
                if(code < 200 || code >= 300) throw new IOException("image search http " + code);
                js("onImageSearchResults(" + JSONObject.quote(body) + ", "
                        + JSONObject.quote(cleanRequestQuestion.isEmpty() ? cleanQuery : cleanRequestQuestion) + ", "
                        + JSONObject.quote(cleanTargetBubbleId) + ", " + JSONObject.quote(cleanRequestId) + ")");
            } catch(Exception error) {
                Log.w(TAG, "Image search request failed", error);
                js("onImageSearchError(" + JSONObject.quote("Image search is unavailable right now.") + ", "
                        + JSONObject.quote(cleanTargetBubbleId) + ", " + JSONObject.quote(cleanRequestId) + ")");
            } finally {
                if(connection != null) connection.disconnect();
            }
        });
    }

    private void askBackend(String message, boolean webSearch){

        if(message == null || message.trim().isEmpty()) return;

        final String cleanMessage = message.trim();
        String activeCommandLanguage = commandLanguageContext.get();
        final String requestLanguage = activeCommandLanguage != null
                ? activeCommandLanguage
                : resolveCommandLanguage(cleanMessage);
        final String requestId = java.util.UUID.randomUUID().toString();
        synchronized(chatRequestLock){
            if(chatRequestInFlight){
                pendingChatRequests.addLast(
                        new PendingChatRequest(cleanMessage, webSearch, requestLanguage));
                Log.i(TAG,"UNIS/CHAT: question queued behind the active request; pending="
                        +pendingChatRequests.size());
                return;
            }
            chatRequestInFlight = true;
            activeChatRequestId = requestId;
        }
        dispatchChatRequest(cleanMessage, webSearch, requestId, requestLanguage);
    }

    private void dispatchChatRequest(
            String message,
            boolean webSearch,
            String requestId,
            String requestLanguage){
        final long requestStartedNanos = System.nanoTime();
        final String requestBackendUrl = backendUrl();
        Log.i(TAG,"[UNIS_TRACE]["+requestId+"] command received messageLength="+(message==null?0:message.length())
                +" backendUrlPresent="+(!requestBackendUrl.isEmpty())
                +" https="+requestBackendUrl.regionMatches(true,0,"https://",0,8));

        final String session=chatSessionId;
        final String persistedMessage;
        try {
            persistedMessage = notesDb.beginAssistantTurn(requestId, session, message, requestLanguage);
        } catch (RuntimeException databaseError) {
            Log.e(TAG, "[UNIS_TRACE][" + requestId + "] could not persist user request locally", databaseError);
            releaseChatRequest(requestId);
            speak("I couldn't save your request locally, so I did not send it to the assistant server.");
            return;
        }

        if (!canAttemptAssistantBackend()) {
            fallbackToLocalAssistantForTurn(requestId, persistedMessage, requestLanguage,
                    hasValidatedInternet()
                            ? "Online AI unavailable; local features remain active"
                            : "Internet signal lost; local features remain active",
                    "ERROR");
            releaseChatRequest(requestId);
            return;
        }

        if(!backendAccessEnabled()){
            fallbackToLocalAssistantForTurn(requestId, persistedMessage, requestLanguage,
                    "Online services are not configured; local features remain active", "ERROR");
            releaseChatRequest(requestId);
            return;
        }

        if(!isBackendUrl(requestBackendUrl)){
            fallbackToLocalAssistantForTurn(requestId, persistedMessage, requestLanguage,
                    "Online service URL is unavailable; local features remain active", "ERROR");
            releaseChatRequest(requestId);
            return;
        }

        final AtomicBoolean requestFinished = new AtomicBoolean(false);
        final AtomicReference<HttpURLConnection> activeConnection = new AtomicReference<>();
        final Runnable requestDeadline = () -> {
            if (!requestFinished.compareAndSet(false, true)) return;
            HttpURLConnection connection = activeConnection.getAndSet(null);
            if (connection != null) connection.disconnect();
            Log.w(TAG,"[UNIS_TRACE]["+requestId+"] request deadline reached elapsedMs="
                    +((System.nanoTime()-requestStartedNanos)/1_000_000L));
            fallbackToLocalAssistantForTurn(
                    requestId, persistedMessage, requestLanguage,
                    "Online AI request timed out; local features remain available", "TIMEOUT");
            releaseChatRequest(requestId);
        };
        mainHandler.postDelayed(requestDeadline, CHAT_REQUEST_DEADLINE_MS);

        try {
        io.execute(()->{

            try{
                if (requestFinished.get()) return;
                JSONArray h=notesDb.recentAssistantHistory(requestId);

                JSONObject req=new JSONObject();req.put("requestId",requestId);req.put("sessionId",session);req.put("message",persistedMessage);req.put("history",h);req.put("language",requestLanguage);req.put("voiceGender",gender);req.put("webSearch",WebSearchPolicy.shouldEnableSearch(webSearch,continuous,webSearchEnabled));req.put("liveMode",continuous);

                for(int attempt=0; attempt<3; attempt++){
                    if (requestFinished.get()) return;
                    js("assistantStreamingAbort();showChatProcessingBubble()");
                    HttpURLConnection c=openBackendConnection(requestBackendUrl+"/api/chat/stream");
                    activeConnection.set(c);
                    if (requestFinished.get()) {
                        activeConnection.compareAndSet(c, null);
                        c.disconnect();
                        return;
                    }
                    c.setRequestMethod("POST");c.setDoOutput(true);c.setConnectTimeout(20000);c.setReadTimeout(120000);c.setRequestProperty("Content-Type","application/json");c.setRequestProperty("Accept","text/event-stream");

                    String tokenToUse = backendToken();
                    if((tokenToUse==null||tokenToUse.isEmpty()) && temporaryBackendToken!=null && !temporaryBackendToken.isEmpty()) tokenToUse = temporaryBackendToken;

                    if(tokenToUse==null||tokenToUse.isEmpty()){
                        activeConnection.compareAndSet(c, null);
                        c.disconnect();
                        if (requestFinished.compareAndSet(false, true)) {
                            mainHandler.removeCallbacks(requestDeadline);
                            fallbackToLocalAssistantForTurn(requestId, persistedMessage, requestLanguage,
                                    "Backend authentication is not configured; local features remain active", "AUTH_ERROR");
                        }
                        return;
                    }

                    c.setRequestProperty("Authorization","Bearer "+tokenToUse);
                    long attemptStartedNanos = System.nanoTime();
                    Log.i(TAG,"[UNIS_TRACE]["+requestId+"] backend request started attempt="+(attempt+1)
                            +" tokenPresent=true tokenLength="+tokenToUse.length()+" authorizationAttached=true");

                    int code;
                    try{
                        writeJsonRequest(c, req);
                        code=c.getResponseCode();
                        Log.i(TAG,"[UNIS_TRACE]["+requestId+"] backend response headers received status="+code
                                +" attempt="+(attempt+1)+" elapsedMs="+((System.nanoTime()-attemptStartedNanos)/1_000_000L));
                    }catch(IOException networkError){
                        Log.w(TAG,"[UNIS_TRACE]["+requestId+"] backend request failed attempt="+(attempt+1)
                                +" elapsedMs="+((System.nanoTime()-attemptStartedNanos)/1_000_000L),networkError);
                        c.disconnect();
                        if(attempt<2 && isTransientChatNetworkFailure(networkError)){
                            Log.w(TAG,"UNIS/CHAT: network connection interrupted; retrying on the current network",networkError);
                            try{
                                Thread.sleep(1000L * (attempt + 1));
                            }catch(InterruptedException interrupted){
                                Thread.currentThread().interrupt();
                                throw new IOException("Chat connection retry interrupted",interrupted);
                            }
                            continue;
                        }
                        throw networkError;
                    }
                    Log.i(TAG,"UNIS/CHAT: stream response code="+code+" attempt="+(attempt+1));

                    if(isRetryableBackendCode(code) && attempt<2){
                        c.disconnect();
                        Log.w(TAG,"UNIS/CHAT: retryable server response "+code+"; backing off before retry");
                        waitForBackendRetry(attempt);
                        continue;
                    }

                    if(code==429){
                        activeConnection.compareAndSet(c, null);
                        c.disconnect();
                        if (requestFinished.compareAndSet(false, true)) {
                            mainHandler.removeCallbacks(requestDeadline);
                            fallbackToLocalAssistantForTurn(requestId, persistedMessage, requestLanguage,
                                    "Online AI is rate-limited; local features remain active", "RATE_LIMITED");
                        }
                        return;
                    }

                    if(code==401 && attempt == 0){
                        activeConnection.compareAndSet(c, null);
                        c.disconnect();
                        try{
                            clearStoredBackendTokenForRecovery();
                            String refreshed = refreshTemporaryBackendToken();
                            if(refreshed!=null && !refreshed.isEmpty()){
                                temporaryBackendToken = refreshed;
                                continue;
                            }
                        }catch(Exception e){
                            Log.w(TAG, "UNIS/CHAT: failed to refresh expired backend token", e);
                        }
                        if (requestFinished.compareAndSet(false, true)) {
                            mainHandler.removeCallbacks(requestDeadline);
                            fallbackToLocalAssistantForTurn(requestId, persistedMessage, requestLanguage,
                                    "Online AI authentication failed; local features remain active", "AUTH_ERROR");
                        }
                        return;
                    }

                    if(code<200||code>=300){
                        activeConnection.compareAndSet(c, null);
                        c.disconnect();
                        if(code==401){
                            if (requestFinished.compareAndSet(false, true)) {
                                mainHandler.removeCallbacks(requestDeadline);
                                fallbackToLocalAssistantForTurn(requestId, persistedMessage, requestLanguage,
                                        "Online AI authentication failed; local features remain active", "AUTH_ERROR");
                            }
                            return;
                        }
                        if(code==404){
                            Log.e(TAG,"UNIS/CHAT: required AI orchestration route is missing");
                            if (requestFinished.compareAndSet(false, true)) {
                                mainHandler.removeCallbacks(requestDeadline);
                                fallbackToLocalAssistantForTurn(requestId, persistedMessage, requestLanguage,
                                        "Online AI endpoint is unavailable; local features remain active", "ERROR");
                            }
                            return;
                        }
                        if(code>=500){
                            if (requestFinished.compareAndSet(false, true)) {
                                mainHandler.removeCallbacks(requestDeadline);
                                fallbackToLocalAssistantForTurn(requestId, persistedMessage, requestLanguage,
                                        "Online AI provider is unavailable; local features remain active", "ERROR");
                            }
                            return;
                        }
                        throw new IOException("chat http "+code);
                    }

                    String text=readStreamingChat(c).trim();
                    text = ImageSearchPolicy.responseForImageRequest(persistedMessage, text);
                    activeConnection.compareAndSet(c, null);
                    c.disconnect();
                    if (!requestFinished.compareAndSet(false, true)) return;
                    mainHandler.removeCallbacks(requestDeadline);
                    try {
                        text = notesDb.completeAssistantTurnAndRead(requestId, text, "SUCCESS");
                    } catch (RuntimeException databaseError) {
                        Log.e(TAG, "[UNIS_TRACE][" + requestId + "] could not persist server response locally", databaseError);
                        mainHandler.post(() -> speak("The server replied, but I couldn't save its answer locally."));
                        return;
                    }
                    Log.i(TAG,"[UNIS_TRACE]["+requestId+"] response parsed answerLength="+text.length()
                            +" totalElapsedMs="+((System.nanoTime()-requestStartedNanos)/1_000_000L));

                    if(!session.isEmpty()){chatSessionId=session;prefs.edit().putString("chat_session_id",session).apply();}

                    Log.i(TAG,"UNIS/CHAT: answer received length="+text.length());
                    final String completedText = text;
                    runOnUiThread(() -> {
                        if (destroyed || isFinishing() || web == null) {
                            activeChatTraceRequestId = requestId;
                            speakStreamedReply(completedText, requestLanguage);
                            return;
                        }

                        final WebView responseWeb = web;
                        responseWeb.evaluateJavascript(
                                "window.assistantStreamingComplete && window.assistantStreamingComplete("
                                        + JSONObject.quote(completedText) + ")",
                                result -> responseWeb.postDelayed(() -> {
                                    if (destroyed) return;
                                    Log.i(TAG, "[UNIS_TRACE][" + requestId + "] text rendered; starting TTS");
                                    activeChatTraceRequestId = requestId;
                                    speakStreamedReply(completedText, requestLanguage);
                                }, 16L)
                        );
                    });
                    String imageSearchQuery = ImageSearchPolicy.getSearchQueryForContent(persistedMessage);
                    if (!imageSearchQuery.isEmpty()) {
                        requestImageSearch(imageSearchQuery, persistedMessage);
                    }
                    return;
                }

            }catch(Exception e){

                Log.w(TAG,"[UNIS_TRACE]["+requestId+"] request failed totalElapsedMs="
                        +((System.nanoTime()-requestStartedNanos)/1_000_000L),e);
                Log.w(TAG,"UNIS/CHAT: request failed",e);
                if (!requestFinished.compareAndSet(false, true)) return;
                mainHandler.removeCallbacks(requestDeadline);
                String failure = e.getMessage() == null ? "" : e.getMessage().toLowerCase(Locale.US);
                if (e instanceof IOException && isTransientChatNetworkFailure((IOException)e)) {
                    fallbackToLocalAssistantForTurn(requestId, persistedMessage, requestLanguage,
                            "Internet signal lost; local features remain active", "ERROR");
                    return;
                }
                if(failure.contains("quota exhausted") || failure.contains("quota exceeded") || failure.contains("resource_exhausted")){
                    fallbackToLocalAssistantForTurn(requestId, persistedMessage, requestLanguage,
                            "Online AI quota is unavailable; local features remain active", "RATE_LIMITED");
                }else if(failure.contains("rate limited") || failure.contains("429")){
                    fallbackToLocalAssistantForTurn(requestId, persistedMessage, requestLanguage,
                            "Online AI is rate-limited; local features remain active", "RATE_LIMITED");
                }else if(e instanceof java.net.SocketTimeoutException || failure.contains("timed out")){
                    fallbackToLocalAssistantForTurn(requestId, persistedMessage, requestLanguage,
                            "Online AI timed out; local features remain active", "TIMEOUT");
                }else if(failure.contains("404")){
                    fallbackToLocalAssistantForTurn(requestId, persistedMessage, requestLanguage,
                            "Online AI endpoint is unavailable; local features remain active", "ERROR");
                }else if(e instanceof java.net.ConnectException){
                    fallbackToLocalAssistantForTurn(requestId, persistedMessage, requestLanguage,
                            "Online service unavailable; local features remain active", "ERROR");
                }else{
                    fallbackToLocalAssistantForTurn(requestId, persistedMessage, requestLanguage,
                            "Online service unavailable; local features remain active", "ERROR");
                }

            }finally{
                mainHandler.removeCallbacks(requestDeadline);
                requestFinished.compareAndSet(false, true);
                HttpURLConnection connection = activeConnection.getAndSet(null);
                if (connection != null) connection.disconnect();
                releaseChatRequest(requestId);
            }

        });
        } catch (RejectedExecutionException rejected) {
            mainHandler.removeCallbacks(requestDeadline);
            if (requestFinished.compareAndSet(false, true)) {
                Log.e(TAG,"[UNIS_TRACE]["+requestId+"] request executor rejected request",rejected);
                fallbackToLocalAssistantForTurn(requestId, persistedMessage, requestLanguage,
                        "Online AI request could not be started; local features remain available", "ERROR");
                releaseChatRequest(requestId);
            }
        }

    }

    private void releaseChatRequest(String requestId) {
        PendingChatRequest nextRequest = null;
        String nextRequestId = null;
        int remainingCount = 0;
        synchronized(chatRequestLock) {
            if (requestId.equals(activeChatRequestId)) {
                nextRequest = pendingChatRequests.pollFirst();
                if (nextRequest == null) {
                    chatRequestInFlight = false;
                    activeChatRequestId = "";
                } else {
                    nextRequestId = java.util.UUID.randomUUID().toString();
                    activeChatRequestId = nextRequestId;
                    remainingCount = pendingChatRequests.size();
                }
            }
        }
        if (nextRequest != null && nextRequestId != null) {
            PendingChatRequest queued = nextRequest;
            String queuedRequestId = nextRequestId;
            Log.i(TAG, "UNIS/CHAT: dispatching next queued question; remaining="
                    + remainingCount);
            mainHandler.post(() ->
                    dispatchChatRequest(
                            queued.message, queued.webSearch, queuedRequestId, queued.language));
        }
    }

    private boolean isTransientChatNetworkFailure(IOException error){
        for(Throwable cause=error;cause!=null;cause=cause.getCause()){
            if(cause instanceof java.net.UnknownHostException
                    || cause instanceof java.net.ConnectException
                    || cause instanceof java.net.NoRouteToHostException
                    || cause instanceof java.net.SocketException
                    || cause instanceof java.net.SocketTimeoutException){
                return true;
            }
        }
        return false;
    }

    private boolean dispatchMediaGenerationRequest(String request) {
        MediaGenerationPolicy.Kind kind = MediaGenerationPolicy.classify(request);
        if (kind == MediaGenerationPolicy.Kind.NONE) return false;
        requestGeneratedMedia(kind == MediaGenerationPolicy.Kind.VIDEO ? "video" : "image", request);
        return true;
    }

    private void js(String call){

        if(destroyed||isFinishing()||web==null)return;

        if (!webPageReady && call != null && call.startsWith("setNativeVoiceState(")) {
            pendingNativeVoiceStateCall = call;
            return;
        }

        runOnUiThread(()->{if(!destroyed&&!isFinishing()&&web!=null)web.evaluateJavascript("window."+call,null);});

    }

    @Override protected void onPause(){

        super.onPause();

        foreground=false;
        boolean keepLiveConversation = isLiveConversationBackgroundActive();

        if (continuous && !keepLiveConversation && !pendingLiveConversationCameraPermission) {
            continuous = false;
            restarting = false;
            Log.i(TAG, "UNIS/LIVE: stopped because MainActivity left foreground");
            liveConversationCameraPermissionChecked = false;
            stopLiveConversationCamera();
            js("onNativeLiveModeStopped && onNativeLiveModeStopped()");
        } else if (keepLiveConversation) {
            Log.i(TAG, "UNIS/LIVE: keeping full-duplex audio and camera active in overlay mode");
        }

        if (prefs != null && (prefs.getBoolean("app_voice_priority", false)
                || prefs.getBoolean("overlay_priority", false))) {
            prefs.edit().putBoolean("app_voice_priority", false).putBoolean("overlay_priority", true).apply();
        }

        if (!keepLiveConversation) {
            voiceEpoch++;
            mainHandler.removeCallbacksAndMessages(null);
            liveAudioSessionGeneration++;
            LiveAudioSession activeLiveAudio = liveAudioSession;
            liveAudioSession = null;
            if (activeLiveAudio != null) activeLiveAudio.close();
            if(!destroyed && microphoneManagerGeneration >= 0){
                destroyRecognizerSafely();
            }
        }

        if(web!=null && !keepLiveConversation) js("setNativeVoiceState('IDLE')");

    }

    @Override protected void onNewIntent(Intent intent){
        super.onNewIntent(intent);
        setIntent(intent);
        handleQuickTileLiveIntent(intent);
        if(isOverlayOnlyIntent(intent)){
            overlayOnlyLaunch = true;
            startOverlayServiceForPowerButton();
            overlayOnlyLaunch = false;
            try { moveTaskToBack(true); } catch (Exception ignored) {}
        }
        if (intent != null && intent.getBooleanExtra("overlay_command_proxy", false)) {
            overlayCommandProxy = true;
        }
        handleIntent(intent);
        handleOverlayCommandProxy(intent);
        handleOverlayScanIntent(intent);
        handleOverlayMediaIntent(intent);
        handleOverlayLiveCameraIntent(intent);
        handleIncomingCallFallbackIntent(intent);
        // NOTE: DO NOT call handleIncomingCallIntent here - phoneStateReceiver is now the single authoritative path
        handleWakeCommandIntent(intent);
    }

    @Override protected void onStop(){
        super.onStop();
        boolean liveConversationHomeExit =
                userRequestedHomeExit && appLiveConversationOverlayModeActive;
        notifyOverlayActivityVisibility(false, liveConversationHomeExit);
        userRequestedHomeExit = false;
    }

    @Override protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        userRequestedHomeExit = true;
    }

    @Override public void onBackPressed() {
        if (isLiveConversationBackgroundActive()) {
            moveTaskToBack(true);
            return;
        }
        super.onBackPressed();
    }

    private void notifyOverlayActivityVisibility(boolean isForeground, boolean liveConversationHomeExit){
        try {
            Intent visibility = new Intent(this, OverlayService.class)
                    .putExtra("main_activity_foreground", isForeground)
                    .putExtra(OverlayService.EXTRA_LIVE_CONVERSATION_HOME_EXIT, liveConversationHomeExit);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(visibility);
            else startService(visibility);
        } catch (Exception e) {
            Log.w(TAG, "Could not update overlay visibility for MainActivity", e);
        }
    }

    private void handleIncomingCallFallbackIntent(Intent intent){
        if (intent == null || !"com.unis.ACTION_INCOMING_CALL_EVENT".equals(intent.getAction())) {
            return;
        }

        String state = intent.getStringExtra(TelephonyManager.EXTRA_STATE);
        if (TelephonyManager.EXTRA_STATE_RINGING.equals(state)) {
            Log.i(TAG, "CALL_ASSIST: handling lock-screen fallback call UI");
            handleIncomingCallDetected(intent);
        } else if (TelephonyManager.EXTRA_STATE_OFFHOOK.equals(state) ||
                TelephonyManager.EXTRA_STATE_IDLE.equals(state)) {
            // When overlay permission is unavailable the foreground host sends
            // lifecycle events back to this activity. The old fallback only
            // handled RINGING, leaving the call UI and microphone state stale.
            handleIncomingCallLifecycleState(state);
        }
    }

    private String localizedFallbackCallerAnnouncement(String callerName, String number){
        return localizedFallbackCallerAnnouncement(
                callerName,
                number,
                isCallerDecisionEnabled()
        );
    }

    private String localizedFallbackCallerAnnouncement(
            String callerName,
            String number,
            boolean includeVoiceActions
    ){
        String caller = callerName == null || callerName.trim().isEmpty()
                ? (number == null || number.trim().isEmpty()
                        ? null
                        : number.trim())
                : callerName.trim();
        String owner = getSavedOwnerName();
        String selectedLanguage = language == null ? "en" : language.toLowerCase(Locale.US);
        if(selectedLanguage.startsWith("hi")){
            String greeting = owner.isEmpty() ? "" : "नमस्ते " + owner + "। ";
            String callerMessage = caller == null
                    ? "अज्ञात नंबर से आने वाली कॉल।"
                    : caller + " से कॉल आ रहा है।";
            return greeting + callerMessage + (includeVoiceActions
                    ? " आपके कहने तक कॉल का जवाब नहीं दिया जाएगा। जवाब देने या अस्वीकार करने के लिए कहें।"
                    : "");
        }
        if(selectedLanguage.startsWith("te")){
            String greeting = owner.isEmpty() ? "" : "హలో " + owner + " గారు. ";
            String callerMessage = caller == null
                    ? "తెలియని నంబర్ నుండి కాల్ వస్తోంది."
                    : caller + " నుండి కాల్ వస్తోంది.";
            return greeting + callerMessage + (includeVoiceActions
                    ? " మీరు చెప్పేవరకు కాల్‌ను ఎత్తను. ఎత్తడానికి లేదా తిరస్కరించడానికి చెప్పండి."
                    : "");
        }
        if(selectedLanguage.startsWith("ta")){
            String greeting = owner.isEmpty() ? "" : "வணக்கம் " + owner + ". ";
            String callerMessage = caller == null
                    ? "அறியப்படாத எண்ணிலிருந்து அழைப்பு வருகிறது."
                    : caller + " அழைக்கிறார்.";
            return greeting + callerMessage + (includeVoiceActions
                    ? " நீங்கள் சொல்லும் வரை அழைப்பை ஏற்கமாட்டேன். ஏற்க அல்லது நிராகரிக்கச் சொல்லுங்கள்."
                    : "");
        }
        String greeting = owner.isEmpty() ? "" : "Hello " + owner + ". ";
        String callerMessage = caller == null
                ? "You have an incoming call from an unknown number."
                : "Incoming call from " + caller + ".";
        return greeting + callerMessage + (includeVoiceActions
                ? " I will not answer until you tell me to. Please say answer or reject."
                : "");
    }

    private String localizedCallActionConfirmation(boolean answered){
        String selectedLanguage = language == null ? "en" : language.toLowerCase(Locale.US);
        if(selectedLanguage.startsWith("hi")) return answered ? "कॉल का जवाब दे दिया गया है।" : "कॉल अस्वीकार कर दी गई है।";
        if(selectedLanguage.startsWith("te")) return answered ? "కాల్‌కు సమాధానం ఇచ్చాం." : "కాల్‌ను తిరస్కరించాం.";
        if(selectedLanguage.startsWith("ta")) return answered ? "அழைப்பை ஏற்றுக்கொண்டோம்." : "அழைப்பை நிராகரித்தோம்.";
        return answered ? "Call answered successfully." : "Call rejected successfully.";
    }

    private String localizedCallListeningPrompt(){
        String selectedLanguage = language == null ? "en" : language.toLowerCase(Locale.US);
        if(selectedLanguage.startsWith("hi")) return "सुन रहा हूँ: जवाब दें या अस्वीकार कहें";
        if(selectedLanguage.startsWith("te")) return "వింటున్నాను: ఎత్తండి లేదా తిరస్కరించండి అని చెప్పండి";
        if(selectedLanguage.startsWith("ta")) return "கேட்கிறேன்: ஏற்கவும் அல்லது நிராகரிக்கவும் என்று சொல்லுங்கள்";
        return "Listening: say answer or reject";
    }

    private void handleQuickTileLiveIntent(Intent intent){
        if(intent == null || !intent.hasExtra("quick_tile_live_mode")) return;
        boolean enabled = intent.getBooleanExtra("quick_tile_live_mode", false);
        intent.removeExtra("quick_tile_live_mode");
        mainHandler.postDelayed(() -> {
            if(destroyed) return;
            if(enabled) {
                if(!continuous) {
                    if (!foreground) {
                        prefs.edit().putBoolean("quick_tile_live_mode", false).apply();
                        refreshQuickSettingsTile();
                        return;
                    }
                    startLiveVoiceSession();
                }
            } else {
                if(prefs != null) prefs.edit().putBoolean("quick_tile_live_mode", false).apply();
                refreshQuickSettingsTile();
                stopLiveConversation();
            }
        }, 650L);
    }

    private void refreshQuickSettingsTile(){
        try {
            android.service.quicksettings.TileService.requestListeningState(
                    this,
                    new android.content.ComponentName(this, UnisQuickSettingsTileService.class)
            );
        } catch (RuntimeException e) {
            Log.w(TAG, "Unable to refresh Quick Settings tile state.", e);
        }
    }

    private void startLiveVoiceSession(){
        if (destroyed || !foreground) return;
        if (!continuous && microphoneManagerGeneration >= 0 &&
                MicrophoneManager.INSTANCE.getMode() == MicrophoneManager.MicMode.COMMAND_LISTENING) {
            Log.i(TAG, "UNIS/MIC: refusing live-mode takeover while a one-shot command is listening");
            if (prefs != null) prefs.edit().putBoolean("quick_tile_live_mode", false).apply();
            refreshQuickSettingsTile();
            js("window.onNativeLiveModeStartFailed && window.onNativeLiveModeStartFailed()");
            return;
        }
        setAppConversationOverlayMode(true, false);
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            pendingLiveModeStart = true;
            ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.RECORD_AUDIO}, REQ_AUDIO);
            return;
        }
        if (Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            pendingLiveNotificationPermission = true;
            ActivityCompat.requestPermissions(
                    this,
                    new String[]{Manifest.permission.POST_NOTIFICATIONS},
                    REQ_NOTIF
            );
            return;
        }
        pendingLiveModeStart = false;
        setAppConversationOverlayMode(true, true);
        if (prefs != null) {
            prefs.edit().putBoolean("app_voice_priority", true)
                    .putBoolean("overlay_priority", false).apply();
        }
        continuous = true;
        liveModeReadyNotified = false;
        passive = false;
        powerButtonTriggered = false;
        listenAfterTts = false;
        voiceEpoch++;
        restarting = false;
        if (microphoneManagerGeneration >= 0) stopManagedRecognition("live_mode_restart");
        if (ttsState == TtsState.TTS_SPEAKING) {
            ttsGeneration++;
            try { if (tts != null) tts.stop(); } catch (Exception ignored) {}
            ttsState = TtsState.TTS_FINISHED;
        }

        AssistantState centralState = AssistantStateManager.getState();
        if (centralState == AssistantState.INCOMING_CALL ||
                centralState == AssistantState.ANNOUNCING_CALLER ||
                centralState == AssistantState.CALL_LISTENING ||
                centralState == AssistantState.CALL_PROCESSING ||
                centralState == AssistantState.CALL_ACTIVE) {
            continuous = false;
            if (prefs != null) prefs.edit().putBoolean("quick_tile_live_mode", false).apply();
            refreshQuickSettingsTile();
            liveConversationCameraPermissionChecked = false;
            setAppConversationOverlayMode(false, false);
            setVoiceState(VoiceState.ERROR);
            js("window.onNativeLiveModeStartFailed && window.onNativeLiveModeStartFailed()");
            speak("Live mode is unavailable while a phone call is active.");
            return;
        }
        if (centralState == AssistantState.LISTENING || centralState == AssistantState.PROCESSING ||
                centralState == AssistantState.EXECUTING || centralState == AssistantState.SPEAKING) {
            AssistantStateManager.updateState(AssistantState.IDLE);
        }

        mainHandler.post(() -> {
            if (destroyed || !foreground || !continuous) return;
            startFullDuplexLiveAudio();
        });
    }

    private void startFullDuplexLiveAudio() {
        String backendUrl = BackendConfigurationStore.getBackendUrl(this);
        String backendToken = BackendConfigurationStore.getBackendToken(this);
        String liveLanguage = prefs == null ? "auto" : prefs.getString("language", "auto");
        int selectedGender = prefs == null ? gender : prefs.getInt("gender", gender);
        String liveVoiceGender = selectedGender == 2 ? "male" : "female";
        long generation = ++liveAudioSessionGeneration;
        LiveAudioSession session = new LiveAudioSession(
                this,
                backendUrl,
                backendToken,
                liveLanguage == null ? "auto" : liveLanguage,
                liveVoiceGender,
                new LiveAudioSession.Listener() {
                    @Override public void onReady() {
                        runOnUiThread(() -> {
                            if (destroyed || generation != liveAudioSessionGeneration || !continuous) return;
                            liveModeReadyNotified = true;
                            setVoiceState(VoiceState.LIVE_LISTENING);
                            AssistantStateManager.updateState(AssistantState.LISTENING);
                            js("window.onNativeLiveModeStarted && window.onNativeLiveModeStarted()");
                        });
                    }

                    @Override public void onTranscript(String speaker, String text, boolean isFinal) {
                        if (text == null || text.trim().isEmpty()) return;
                        if ("user".equalsIgnoreCase(speaker) && isFinal
                                && ImageSearchPolicy.shouldSearch(text)) {
                            beginLiveImageFirstResponse(generation, text.trim());
                        }
                        runOnUiThread(() -> {
                            if (destroyed || generation != liveAudioSessionGeneration || !continuous) return;
                            js("window.onNativeLiveTranscript && window.onNativeLiveTranscript(" +
                                    JSONObject.quote(speaker) + "," + JSONObject.quote(text) + "," + isFinal + ")");
                        });
                    }

                    @Override public void onAudioLevel(float level) {
                        runOnUiThread(() -> {
                            if (destroyed || generation != liveAudioSessionGeneration || !continuous) return;
                            js("window.onNativeLiveAudioLevel && window.onNativeLiveAudioLevel(" +
                                    level + ")");
                        });
                    }

                    @Override public void onAssistantAudioLevel(float level) {
                        runOnUiThread(() -> {
                            if (destroyed || generation != liveAudioSessionGeneration || !continuous) return;
                            js("window.onNativeLiveAssistantAudioLevel && " +
                                    "window.onNativeLiveAssistantAudioLevel(" + level + ")");
                        });
                    }

                    @Override public void onSpeaking() {
                        runOnUiThread(() -> {
                            if (destroyed || generation != liveAudioSessionGeneration || !continuous) return;
                            setVoiceState(VoiceState.SPEAKING);
                            AssistantStateManager.updateState(AssistantState.SPEAKING);
                        });
                    }

                    @Override public void onListening() {
                        runOnUiThread(() -> {
                            if (destroyed || generation != liveAudioSessionGeneration || !continuous) return;
                            js("window.onNativeLiveAssistantAudioLevel && " +
                                    "window.onNativeLiveAssistantAudioLevel(0)");
                            setVoiceState(VoiceState.LIVE_LISTENING);
                            AssistantStateManager.updateState(AssistantState.LISTENING);
                        });
                    }

                    @Override public void onAssistantPlaybackFinished() {
                        runOnUiThread(() -> {
                            if (destroyed || generation != liveAudioSessionGeneration || !continuous) return;
                            js("window.onNativeLiveAssistantPlaybackFinished && " +
                                    "window.onNativeLiveAssistantPlaybackFinished()");
                        });
                    }

                    @Override public void onFailure(String message) {
                        Log.e(TAG, "UNIS/LIVE: full-duplex audio session failed: " + message);
                        runOnUiThread(() -> {
                            if (destroyed || generation != liveAudioSessionGeneration) return;
                            liveAudioSession = null;
                            continuous = false;
                            liveModeReadyNotified = false;
                            if (prefs != null) prefs.edit().putBoolean("quick_tile_live_mode", false).apply();
                            refreshQuickSettingsTile();
                            liveConversationCameraPermissionChecked = false;
                            stopLiveConversationCamera();
                            setAppConversationOverlayMode(false, false);
                            AssistantStateManager.updateState(AssistantState.IDLE);
                            setVoiceState(VoiceState.ERROR);
                            if (web != null) {
                                js("window.onNativeLiveModeError && window.onNativeLiveModeError(" +
                                        JSONObject.quote(message) + ")");
                            }
                        });
                    }
                }
        );
        liveAudioSession = session;
        try {
            session.start();
        } catch (RuntimeException error) {
            Log.e(TAG, "UNIS/LIVE: could not create the full-duplex audio session", error);
            session.close();
        }
    }

    private void beginLiveImageFirstResponse(long generation, String question) {
        LiveAudioSession session = liveAudioSession;
        if (session == null || generation != liveAudioSessionGeneration) return;
        session.setAssistantPlaybackPaused(true);
        mainHandler.post(() -> {
            if (destroyed || generation != liveAudioSessionGeneration || !continuous
                    || liveAudioSession != session) {
                session.setAssistantPlaybackPaused(false);
                return;
            }
            if (liveImagePlaybackTimeout != null) mainHandler.removeCallbacks(liveImagePlaybackTimeout);
            js("window.onNativeLiveImageTurnStarted && window.onNativeLiveImageTurnStarted("
                    + JSONObject.quote(question) + ")");
            liveImagePlaybackTimeout = () -> {
                liveImagePlaybackTimeout = null;
                if (generation != liveAudioSessionGeneration || liveAudioSession != session) return;
                js("window.onLiveImageFirstResponseTimeout && window.onLiveImageFirstResponseTimeout()");
            };
            mainHandler.postDelayed(liveImagePlaybackTimeout, 8_000L);
        });
    }

    private void completeLiveImageFirstResponse() {
        mainHandler.post(() -> {
            if (liveImagePlaybackTimeout != null) {
                mainHandler.removeCallbacks(liveImagePlaybackTimeout);
                liveImagePlaybackTimeout = null;
            }
            LiveAudioSession session = liveAudioSession;
            if (session != null) session.setAssistantPlaybackPaused(false);
        });
    }

    private void handleOverlayCommandProxy(Intent intent){
        if(intent == null || !intent.getBooleanExtra("overlay_command_proxy", false)) return;
        String command = intent.getStringExtra("overlay_command");
        if(command == null || command.trim().isEmpty()) return;
        Log.i(TAG, "UNIS/ACTION: processing standalone overlay command through main executor");
        runCommand(command.trim());
        overlayCommandProxy = true;
        mainHandler.postDelayed(() -> {
            if(!destroyed && overlayCommandProxy){
                overlayCommandProxy = false;
                try { moveTaskToBack(true); } catch (Exception ignored) {}
            }
        }, 250L);
    }

    private void handleOverlayScanIntent(Intent intent){
        if(intent == null || !intent.getBooleanExtra("overlay_scan_image", false)) return;
        intent.removeExtra("overlay_scan_image");
        startScanCamera();
    }

    private void handleOverlayMediaIntent(Intent intent){
        if(intent == null || !intent.getBooleanExtra("overlay_pick_media", false)) return;
        intent.removeExtra("overlay_pick_media");
        Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("*/*")
                .putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"image/*", "video/*"})
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try {
            startActivityForResult(picker, REQ_MEDIA);
        } catch (Exception e) {
            Log.w(TAG, "Overlay media picker unavailable", e);
            toastOnUiThread("Media picker is unavailable on this device.");
        }
    }

    private void handleIncomingCallLifecycleState(String state) {
        if (TelephonyManager.EXTRA_STATE_OFFHOOK.equals(state)) {
            mainHandler.removeCallbacks(incomingCallAnnouncementHandoffTimeout);
            if (!incomingCallDecisionActive && !callAnnouncementAwaitingListening &&
                    AssistantStateManager.getState() != AssistantState.CALL_LISTENING &&
                    AssistantStateManager.getState() != AssistantState.CALL_PROCESSING) {
                return;
            }
            stopManagedRecognition("call_offhook");
            incomingCallDecisionActive = false;
            callAnnouncementAwaitingListening = false;
            resumeCallListeningAfterTts = false;
            listenAfterTts = false;
            pendingCallAnnouncementText = null;
            pendingCallAction = null;
            mainHandler.removeCallbacks(incomingCallDecisionTimeout);
            AssistantStateManager.updateState(AssistantState.CALL_ACTIVE);
            refreshOverlayWidget("UNIS", "Call active", "CALL");
            return;
        }

        if (TelephonyManager.EXTRA_STATE_IDLE.equals(state)) {
            mainHandler.removeCallbacks(incomingCallAnnouncementHandoffTimeout);
            if (!incomingCallDecisionActive && !callAnnouncementAwaitingListening &&
                    AssistantStateManager.getState() == AssistantState.IDLE) {
                return;
            }
            stopManagedRecognition("call_idle");
            clearCallAudioRouting();
            incomingCallDecisionActive = false;
            callAnnouncementAwaitingListening = false;
            resumeCallListeningAfterTts = false;
            listenAfterTts = false;
            pendingCallAnnouncementText = null;
            pendingCallAction = null;
            mainHandler.removeCallbacks(incomingCallDecisionTimeout);
            prefs.edit().putBoolean("call_incoming", false).apply();
            prefs.edit().remove("caller_announcement_session").apply();
            AssistantStateManager.updateState(AssistantState.CALL_ENDED);
            mainHandler.postDelayed(() -> {
                if (!destroyed && AssistantStateManager.getState() == AssistantState.CALL_ENDED) {
                    AssistantStateManager.updateState(AssistantState.IDLE);
                }
            }, 1000L);
        }
    }

    private void handleIncomingCallDetected(Intent phoneStateIntent){

        // Some OEM/carrier stacks delay TelephonyManager.getCallState() or replay
        // a stale ringing intent after the state has moved on. Prefer the actual
        // EXTRA_STATE from the broadcast, with the live TelephonyManager value as a
        // secondary check and the persisted call state as fallback recovery.
        TelephonyManager tm = (TelephonyManager) getSystemService(TELEPHONY_SERVICE);
        String intentState = phoneStateIntent != null
                ? phoneStateIntent.getStringExtra(TelephonyManager.EXTRA_STATE)
                : null;
        boolean ringingFromIntent = TelephonyManager.EXTRA_STATE_RINGING.equals(intentState);
        boolean ringingFromTelephony = tm != null && tm.getCallState() == TelephonyManager.CALL_STATE_RINGING;
        boolean persistedRecentRing = prefs != null &&
                prefs.getBoolean("call_incoming", false) &&
                TelephonyManager.EXTRA_STATE_RINGING.equals(prefs.getString("incoming_state", "")) &&
                (System.currentTimeMillis() - prefs.getLong("incoming_at", 0L) <= 30000L);

        if (!ringingFromIntent && !ringingFromTelephony && !persistedRecentRing) {
            Log.w(TAG, "CALL_ASSIST: Phone not in RINGING state; ignoring stale event");
            return;
        }

        if (!prefs.getBoolean("incoming_call_overlay_enabled", false)) {
            stopManagedRecognition("incoming_call_assistant_disabled");
            incomingCallDecisionActive = false;
            callAnnouncementAwaitingListening = false;
            pendingCallAnnouncementText = null;
            pendingCallAction = null;
            mainHandler.removeCallbacks(incomingCallDecisionTimeout);
            mainHandler.removeCallbacks(incomingCallAnnouncementHandoffTimeout);
            updateIncomingCallPromptVisibility(false);
            Log.i(TAG, "CALL_ASSIST: incoming-call assistant disabled; leaving call to the phone app");
            return;
        }

        if (phoneStateIntent != null && intentState != null) {
            prefs.edit().putString("incoming_state", intentState).apply();
        }

        AssistantStateManager.updateState(AssistantState.INCOMING_CALL);

        String incomingNumber = phoneStateIntent != null
            ? phoneStateIntent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER)
            : null;
        if (incomingNumber == null || incomingNumber.trim().isEmpty()) {
            incomingNumber = prefs.getString("incoming_number", "");
        }
        if (incomingNumber != null && !incomingNumber.trim().isEmpty()) {
            prefs.edit().putString("incoming_number", incomingNumber.trim()).apply();
        }

        long now = System.currentTimeMillis();
        long incomingAt = prefs.getLong("incoming_at", 0L);
        if (incomingAt == 0L || now - incomingAt > 45000L) {
            prefs.edit().putLong("incoming_at", now).apply();
        }

        incomingCallDecisionActive = true;
        callAnnouncementAwaitingListening = true;
        updateIncomingCallPromptVisibility(true);
        mainHandler.removeCallbacks(incomingCallDecisionTimeout);
        mainHandler.removeCallbacks(incomingCallAnnouncementHandoffTimeout);
        mainHandler.postDelayed(
                incomingCallAnnouncementHandoffTimeout,
                INCOMING_CALL_ANNOUNCEMENT_HANDOFF_TIMEOUT_MS);

        final String number = incomingNumber == null ? "" : incomingNumber.trim();

        Log.i(TAG, "CALL_ASSIST: Incoming call from: " + (number.isEmpty() ? "unknown" : number));
        boolean callerAnnouncementsEnabled =
                prefs.getBoolean("caller_announcements_enabled", false);
        boolean voiceDecisionEnabled = isCallerDecisionEnabled();
        if (!callerAnnouncementsEnabled && !voiceDecisionEnabled) {
            callAnnouncementAwaitingListening = false;
            Log.i(TAG, "CALL_ASSIST: caller announcement and voice decision are disabled");
            return;
        }
        if (!callerAnnouncementsEnabled) {
            String announcement = localizedFallbackCallerAnnouncement(null, number, true);
            speak(announcement, false, false);
            refreshOverlayWidget("UNIS", announcement, "RINGING");
            return;
        }

        contactLookupExecutor.execute(() -> {
            final String resolvedName = findContactName(number);
            final String callerName = isKnownCallerName(resolvedName) ? resolvedName : null;

            runOnUiThread(() -> {
                if (!callAnnouncementAwaitingListening || !incomingCallDecisionActive || destroyed) {
                    return;
                }
                AssistantStateManager.updateState(AssistantState.ANNOUNCING_CALLER);
                prefs.edit()
                    .putString("incoming_caller_name", callerName == null ? "" : callerName)
                    .putString("incoming_caller_name_number", number)
                    .apply();

                String announcementSession = prefs.getLong("incoming_at", 0L) + "|" + number + "|" + (callerName == null ? "" : callerName);
                boolean alreadyAnnounced = announcementSession.equals(
                        prefs.getString("caller_announcement_session", ""));
                if (alreadyAnnounced) {
                    Log.i(TAG, "CALL_ASSIST: caller announcement skipped because this call was already announced");
                    beginIncomingCallCommandListening();
                    return;
                }
                prefs.edit().putString("caller_announcement_session", announcementSession).apply();

                String announcement = localizedFallbackCallerAnnouncement(
                        callerName,
                        number,
                        voiceDecisionEnabled
                );

                speak(announcement, false, false);

                refreshOverlayWidget("UNIS", announcement, "RINGING");
            });
        });

    }

    private void beginIncomingCallCommandListening(){
        if(!callAnnouncementAwaitingListening || !incomingCallDecisionActive || destroyed) return;
        mainHandler.removeCallbacks(incomingCallAnnouncementHandoffTimeout);
        callAnnouncementAwaitingListening = false;
        if (!isCallerDecisionEnabled()) {
            setVoiceState(VoiceState.IDLE);
            refreshOverlayWidget("UNIS", "Tap to answer or reject", "RINGING");
            AssistantStateManager.updateState(AssistantState.INCOMING_CALL);
            Log.i(TAG, "CALL_ASSIST: voice decision is disabled; leaving call controls to the phone UI");
            return;
        }
        setVoiceState(VoiceState.LISTENING);
        refreshOverlayWidget("UNIS", localizedCallListeningPrompt(), "LISTENING");
        mainHandler.removeCallbacks(incomingCallDecisionTimeout);
        mainHandler.postDelayed(incomingCallDecisionTimeout, INCOMING_CALL_DECISION_TIMEOUT_MS);
        startVoiceInternal(true);
        AssistantStateManager.updateState(AssistantState.LISTENING);
    }

    @Override protected void onDestroy(){

        if(activeActivity.get()==this)activeActivity.clear();

        destroyed=true;foreground=false;voiceEpoch++;ttsGeneration++;
        mainHandler.removeCallbacks(incomingCallAnnouncementHandoffTimeout);
        voiceIntentRequestGeneration.incrementAndGet();
        voiceIntentRequestInFlight.set(false);

        mainHandler.removeCallbacksAndMessages(null);
        if (bluetoothLeRemote != null) bluetoothLeRemote.close();
        if (bluetoothHidMouseRemote != null) bluetoothHidMouseRemote.close();
        if (androidTvRemoteClient != null) androidTvRemoteClient.close();

        destroyRecognizerSafely();
        liveAudioSessionGeneration++;
        LiveAudioSession activeLiveAudio = liveAudioSession;
        liveAudioSession = null;
        if (activeLiveAudio != null) activeLiveAudio.close();

        if(tts!=null){try{tts.stop();tts.shutdown();}catch(Exception ignored){}}

        // Clear any temporary in-memory backend token on exit
        temporaryBackendToken = null;

        unregisterBackendConnectivityMonitor();

        io.shutdownNow();
        imageSearchIo.shutdownNow();
        imagePreviewIo.shutdownNow();
        videoGenerationIo.shutdownNow();
        voiceIntentExecutor.shutdownNow();
        contactLookupExecutor.shutdownNow();

        // Unregister native receivers and release audio/tts resources
        try{ if(hotwordReceiver!=null){ try{ unregisterReceiver(hotwordReceiver); }catch(Exception ignored){} hotwordReceiver=null; } }catch(Exception ignored){}
        try{ if(recognizedTextReceiver!=null){ try{ unregisterReceiver(recognizedTextReceiver); }catch(Exception ignored){} recognizedTextReceiver=null; } }catch(Exception ignored){}
        try{ if(phoneStateReceiver!=null){ try{ unregisterReceiver(phoneStateReceiver); }catch(Exception ignored){} phoneStateReceiver=null; } }catch(Exception ignored){}
        try{ if(notesDb!=null){ notesDb.close(); notesDb=null; } }catch(Exception ignored){}
        super.onDestroy();

    }



    private void updateIncomingCallPromptVisibility(boolean active) {
        if (web != null) {
            web.evaluateJavascript(
                    "window.setIncomingCallOverlayActive && window.setIncomingCallOverlayActive(" +
                            active + ")",
                    null);
        }
    }

    private boolean isPhoneCallActive() {
        try {
            TelephonyManager telephonyManager =
                    (TelephonyManager) getSystemService(Context.TELEPHONY_SERVICE);
            int state = telephonyManager == null
                    ? TelephonyManager.CALL_STATE_IDLE
                    : telephonyManager.getCallState();
            String persistedState = prefs.getString("incoming_state", "");
            boolean persistedCall = prefs.getBoolean("call_incoming", false) &&
                    (TelephonyManager.EXTRA_STATE_RINGING.equals(persistedState) ||
                            TelephonyManager.EXTRA_STATE_OFFHOOK.equals(persistedState));
            return state != TelephonyManager.CALL_STATE_IDLE || persistedCall;
        } catch (Exception e) {
            Log.w(TAG, "Unable to determine whether the main prompt should be hidden during a call", e);
            return incomingCallDecisionActive || callAnnouncementAwaitingListening;
        }
    }

    @Override protected void onResume(){

        super.onResume();

        if (web != null) {
            web.evaluateJavascript("window.refreshOverlayPermission && window.refreshOverlayPermission()", null);
            web.evaluateJavascript("window.onNativeBluetoothMouseResume && window.onNativeBluetoothMouseResume()", null);
            web.evaluateJavascript("window.refreshWhatsAppCallDetectionButton && window.refreshWhatsAppCallDetectionButton()", null);
        }

        foreground=true;
        userRequestedHomeExit = false;
        updateIncomingCallPromptVisibility(isPhoneCallActive());
        scheduleBackendConnectivityProbe();
        prefs.edit().putBoolean("app_voice_priority", true).putBoolean("overlay_priority", false).apply();
        startPersistentForegroundService();
        notifyOverlayActivityVisibility(true, false);
        if (overlayOnlyLaunch) {
            startOverlayServiceForPowerButton();
            overlayOnlyLaunch = false;
            try { moveTaskToBack(true); } catch (Exception ignored) {}
        }

        if (overlayCommandProxy) {
            overlayCommandProxy = false;
            moveTaskToBack(true);
        }
        long pendingWhen=prefs.getLong("pending_alarm_when",0L);

        if(pendingWhen>System.currentTimeMillis() && Build.VERSION.SDK_INT>=31){

            AlarmManager am=(AlarmManager)getSystemService(ALARM_SERVICE);

            if(am.canScheduleExactAlarms()){

                String pendingText=prefs.getString("pending_alarm_text","Alarm");

                if(!scheduleReminderAt(pendingText,pendingWhen)){

                    speak("I could not finish scheduling the alarm.");

                }else{

                    prefs.edit().remove("pending_alarm_when").remove("pending_alarm_text").apply();

                    String shown=new SimpleDateFormat("h:mm a",Locale.getDefault()).format(new Date(pendingWhen));

                    speak("Alarm set for "+shown+".");

                }

            }

        }

        if(!destroyed &&
                LiveAudioSessionKt.shouldStartForegroundVoiceRecognition(continuous, passive) &&
                !prefs.getBoolean("overlay_priority", false)){

            mainHandler.removeCallbacksAndMessages(null);

            mainHandler.postDelayed(() -> {
                if (!destroyed && foreground &&
                        LiveAudioSessionKt.shouldStartForegroundVoiceRecognition(continuous, passive)) {
                    startVoice();
                }
            }, 350);

        }

    }



    private volatile String temporaryBackendToken = null;

    private BluetoothLeRemote bluetoothLeRemote() {
        if (bluetoothLeRemote == null) {
            bluetoothLeRemote = new BluetoothLeRemote(this, event ->
                    js("onBluetoothRemoteEvent && onBluetoothRemoteEvent("
                            + JSONObject.quote(event.toString()) + ")"));
        }
        return bluetoothLeRemote;
    }

    private BluetoothHidMouseRemote bluetoothHidMouseRemote() {
        if (bluetoothHidMouseRemote == null) {
            bluetoothHidMouseRemote = new BluetoothHidMouseRemote(this, event ->
                    js("onBluetoothHidMouseEvent && onBluetoothHidMouseEvent("
                            + JSONObject.quote(event.toString()) + ")"),
                    command -> mainHandler.post(command));
        }
        return bluetoothHidMouseRemote;
    }

    private AndroidTvRemoteClient androidTvRemoteClient() {
        AndroidTvRemoteClient client = androidTvRemoteClient;
        if (client != null) return client;
        synchronized (this) {
            if (androidTvRemoteClient == null) {
                androidTvRemoteClient = new AndroidTvRemoteClient(this,
                        event -> js("onAndroidTvRemoteEvent && onAndroidTvRemoteEvent("
                                + JSONObject.quote(event.toString()) + ")"));
            }
            return androidTvRemoteClient;
        }
    }

    public class Bridge{

        @JavascriptInterface public String getAssistantName(){
            return assistantDisplayName();
        }
        @JavascriptInterface public boolean setAssistantName(String name){
            if (prefs == null || name == null) return false;
            String clean = name.trim().replaceAll("\\s+", " ");
            int length = clean.codePointCount(0, clean.length());
            if (length < 1 || length > 30) return false;
            for (int i = 0; i < clean.length();) {
                int codePoint = clean.codePointAt(i);
                if (Character.isISOControl(codePoint)) return false;
                i += Character.charCount(codePoint);
            }
            prefs.edit()
                    .putString("assistant_display_name", clean)
                    .putBoolean("assistant_display_name_migration_v1", true)
                    .apply();
            Intent nameChanged = new Intent("com.unis.ACTION_OVERLAY_WS")
                    .setPackage(getPackageName())
                    .putExtra("msg", "CMD_SET_ASSISTANT_NAME:" + clean);
            sendBroadcast(nameChanged);
            sendBroadcast(new Intent(UnisForegroundService.ACTION_ASSISTANT_NAME_CHANGED)
                    .setPackage(getPackageName()));
            return true;
        }
        @JavascriptInterface public String getAvatarStyle(){
            return prefs.getString("avatar_style", "");
        }
        @JavascriptInterface public String getAvatarColor(){
            return prefs.getString("avatar_orb_color", "#7566ed");
        }
        @JavascriptInterface public void setAvatarStyle(String style){
            if(!"none".equals(style) && !"character".equals(style) && !"orb".equals(style)
                    && !"boy".equals(style) && !"girl".equals(style)){
                return;
            }
            prefs.edit().putString("avatar_style", style).apply();
            Intent avatarStyleChanged = new Intent("com.unis.ACTION_OVERLAY_WS")
                    .setPackage(getPackageName())
                    .putExtra("msg", "CMD_SET_AVATAR_STYLE:" + style);
            sendBroadcast(avatarStyleChanged);
        }
        @JavascriptInterface public void setAvatarColor(String color){
            if(color == null || !color.matches("#[0-9a-fA-F]{6}")) return;
            String normalizedColor = color.toLowerCase(java.util.Locale.ROOT);
            prefs.edit().putString("avatar_orb_color", normalizedColor).apply();
            Intent avatarColorChanged = new Intent("com.unis.ACTION_OVERLAY_WS")
                    .setPackage(getPackageName())
                    .putExtra("msg", "CMD_SET_AVATAR_COLOR:" + normalizedColor);
            sendBroadcast(avatarColorChanged);
        }
        @JavascriptInterface public void setAvatarExpression(String expression){
            if(!"neutral".equals(expression) && !"curious".equals(expression)
                    && !"warm".equals(expression) && !"concerned".equals(expression)
                    && !"excited".equals(expression)){
                return;
            }
            Intent avatarExpressionChanged = new Intent("com.unis.ACTION_OVERLAY_WS")
                    .setPackage(getPackageName())
                    .putExtra("msg", "CMD_SET_AVATAR_EXPRESSION:" + expression);
            sendBroadcast(avatarExpressionChanged);
        }

        @JavascriptInterface public void startBluetoothRemoteScan(){
            runOnUiThread(() -> bluetoothLeRemote().startScan());
        }
        @JavascriptInterface public void stopBluetoothRemoteScan(){
            runOnUiThread(() -> {
                if (bluetoothLeRemote != null) bluetoothLeRemote.stopScan();
            });
        }
        @JavascriptInterface public void connectBluetoothRemoteDevice(String address){
            runOnUiThread(() -> bluetoothLeRemote().connect(address));
        }
        @JavascriptInterface public void readBluetoothRemoteCharacteristic(String serviceUuid, String characteristicUuid){
            runOnUiThread(() -> bluetoothLeRemote().readCharacteristic(serviceUuid, characteristicUuid));
        }
        @JavascriptInterface public void writeBluetoothRemoteCharacteristic(String serviceUuid, String characteristicUuid, String hexValue){
            runOnUiThread(() -> bluetoothLeRemote().writeCharacteristic(serviceUuid, characteristicUuid, hexValue));
        }
        @JavascriptInterface public void disconnectBluetoothRemoteDevice(){
            runOnUiThread(() -> {
                if (bluetoothLeRemote != null) bluetoothLeRemote.disconnect();
            });
        }
        @JavascriptInterface public void closeBluetoothRemote(){
            runOnUiThread(() -> {
                if (bluetoothLeRemote != null) bluetoothLeRemote.close();
            });
        }
        @JavascriptInterface public void startBluetoothMousePairing(){
            runOnUiThread(() -> bluetoothHidMouseRemote().startPairing());
        }
        @JavascriptInterface public void setBluetoothRemoteVoiceContext(boolean active){
            bluetoothRemoteVoiceContext = active;
        }
        @JavascriptInterface public void moveBluetoothMouse(int deltaX, int deltaY){
            runOnUiThread(() -> bluetoothHidMouseRemote().move(deltaX, deltaY));
        }
        @JavascriptInterface public void scrollBluetoothMouse(int delta){
            runOnUiThread(() -> bluetoothHidMouseRemote().scroll(delta));
        }
        @JavascriptInterface public void setBluetoothMouseButton(int button, boolean pressed){
            runOnUiThread(() -> bluetoothHidMouseRemote().setButton(button, pressed));
        }
        @JavascriptInterface public void sendBluetoothMouseConsumerControl(int usage){
            runOnUiThread(() -> bluetoothHidMouseRemote().sendConsumerControl(usage));
        }
        @JavascriptInterface public void sendBluetoothMouseKeyboardKey(int usage){
            runOnUiThread(() -> bluetoothHidMouseRemote().sendKeyboardKey(usage));
        }
        @JavascriptInterface public void connectBluetoothMouseHost(String address){
            runOnUiThread(() -> bluetoothHidMouseRemote().connectBondedHost(address));
        }
        @JavascriptInterface public void refreshBluetoothMouseHosts(){
            runOnUiThread(() -> bluetoothHidMouseRemote().refreshBondedHosts());
        }
        @JavascriptInterface public void startAndroidTvRemoteDiscovery(){
            androidTvRemoteClient().startDiscovery();
        }
        @JavascriptInterface public void stopAndroidTvRemoteDiscovery(){
            AndroidTvRemoteClient client = androidTvRemoteClient;
            if (client != null) client.stopDiscovery();
        }
        @JavascriptInterface public void pairAndroidTvRemote(String address, String name){
            androidTvRemoteClient().pairWithTv(address, name);
        }
        @JavascriptInterface public void submitAndroidTvPairingCode(String code){
            AndroidTvRemoteClient client = androidTvRemoteClient;
            if (client != null) client.submitPairingCode(code);
        }
        @JavascriptInterface public void reconnectAndroidTvRemote(){
            androidTvRemoteClient().reconnectSavedTv();
        }

        @JavascriptInterface public void setOwnerName(String name){
            if (prefs == null) return;
            String clean = name == null ? "" : name.trim().replaceAll("\\s+", " ");
            prefs.edit().putString("owner_name", clean).apply();
        }

        @JavascriptInterface public String getOwnerName(){
            if (prefs == null) return "";
            String value = prefs.getString("owner_name", "");
            return value == null ? "" : value.trim();
        }

        @JavascriptInterface public void speakStartupGreeting(String text){
            if (text == null || text.trim().isEmpty()) {
                speak(greetingReply());
                return;
            }
            speak(text);
        }

        @JavascriptInterface public void startVoice(){ MainActivity.this.startVoice(); }
        @JavascriptInterface public void startVoiceFromApp(){ runOnUiThread(()->{
                if (destroyed || !foreground) return;
                if (prefs != null) {
                prefs.edit().putBoolean("app_voice_priority", true)
                    .putBoolean("overlay_priority", false).apply();
                }
                powerButtonTriggered = true;
                oneShotNoSpeechRetriesRemaining = 1;
                continuous = false;
                passive = false;
                listenAfterTts = ttsState == TtsState.TTS_SPEAKING;
                startVoiceInternal(false);
            }); }
        @JavascriptInterface public void startLiveVoice(){ runOnUiThread(MainActivity.this::startLiveVoiceSession); }
        @JavascriptInterface public void stopLiveConversation(){
            runOnUiThread(MainActivity.this::stopLiveConversation);
        }
        @JavascriptInterface public void scanLiveScene(){
            runOnUiThread(MainActivity.this::scanLiveSceneFromWeb);
        }
        @JavascriptInterface public void stopLiveConversationCamera(){
            runOnUiThread(MainActivity.this::stopLiveConversationCamera);
        }
        @JavascriptInterface public void pickMedia(){ runOnUiThread(() -> {
            Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            picker.addCategory(Intent.CATEGORY_OPENABLE);
            picker.setType("*/*");
            picker.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"image/*", "video/*"});
            picker.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
            picker.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
            try { startActivityForResult(picker, REQ_MEDIA); } catch (Exception e) { toastOnUiThread("Media picker is unavailable on this device."); }
        }); }
        // Start voice from a power-button style trigger: bypass idle and start listening immediately.
        @JavascriptInterface public void startVoiceFromPower(){ runOnUiThread(()->{
                    powerButtonTriggered=true; // scope flag for the next startVoice() call
                    continuous = false;
                    passive = false;
                    boolean wasSpeaking = ttsState == TtsState.TTS_SPEAKING;
                    listenAfterTts = !wasSpeaking;
                    // If TTS is speaking, stop it immediately to let recognizer hear the user instead
                    try{ if(ttsReady && ttsState==TtsState.TTS_SPEAKING){ tts.stop(); ttsState=TtsState.TTS_FINISHED; } }catch(Exception ignored){}
                    startVoice();
                }); }

        @JavascriptInterface public void stopVoice(){ MainActivity.this.stopVoice(); }
        @JavascriptInterface public void setLocalAuthSession(boolean active){
            if (prefs != null) prefs.edit().putBoolean("local_auth_session", active).apply();
        }
        @JavascriptInterface public boolean hasLocalAuthSession(){
            return prefs != null && prefs.getBoolean("local_auth_session", false);
        }
        @JavascriptInterface public void setLocalAuthToken(String email, String token){
            if (prefs != null) prefs.edit()
                    .putBoolean("local_auth_session", true)
                    .putString("local_auth_email", email == null ? "" : email)
                    .putString("local_auth_token", token == null ? "" : token)
                    .apply();
        }
        @JavascriptInterface public String getLocalAuthToken(){
            return prefs == null ? "" : prefs.getString("local_auth_token", "");
        }
        @JavascriptInterface public String getLocalAuthEmail(){
            return prefs == null ? "" : prefs.getString("local_auth_email", "");
        }
        @JavascriptInterface public void clearLocalAuthToken(){
            if (prefs != null) prefs.edit()
                    .remove("local_auth_session")
                    .remove("local_auth_email")
                    .remove("local_auth_token")
                    .apply();
        }
        @JavascriptInterface public void setDeveloperVerificationActive(boolean active){ developerVerificationActive = active; }

        @JavascriptInterface public boolean hasLiveModePermissions(){
            return Build.VERSION.SDK_INT < Build.VERSION_CODES.M ||
                    checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
        }

        @JavascriptInterface public boolean requestLiveModePermissions(){
            if (hasLiveModePermissions()) return true;
            if (pendingLiveModeStart) return false;
            pendingLiveModeStart = true;
            runOnUiThread(() -> {
                if (!destroyed && !hasLiveModePermissions()) {
                    ActivityCompat.requestPermissions(
                            MainActivity.this,
                            new String[]{Manifest.permission.RECORD_AUDIO},
                            REQ_AUDIO
                    );
                }
            });
            return false;
        }

        @JavascriptInterface public boolean isMusicPlaying(){
            try {
                AudioManager audioManager = (AudioManager)getSystemService(AUDIO_SERVICE);
                return audioManager != null && audioManager.isMusicActive();
            } catch (Exception ignored) {
                return false;
            }
        }

        @JavascriptInterface public boolean getWakeEngineEnabled(){ return prefs != null && prefs.getBoolean("wake.engine.enabled", false); }
        @JavascriptInterface public boolean getOnDeviceSpeechAvailable(){
            try {
                return Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                        SpeechRecognizer.isOnDeviceRecognitionAvailable(MainActivity.this);
            } catch (Exception e) {
                Log.w(TAG, "On-device speech availability check failed", e);
                return false;
            }
        }
        @JavascriptInterface public boolean getOfflineSpeechOnly(){
            return strictLocalSpeechMode();
        }
        @JavascriptInterface public void setOfflineSpeechOnly(boolean enabled){
            scheduleBackendConnectivityProbe(true);
        }
        @JavascriptInterface public void requestOverlayPermission(){ runOnUiThread(()->MainActivity.this.requestOverlayPermission()); }
        @JavascriptInterface public void postMessage(String message){
            if(!"CMD_CANCEL_CALL_OVERLAY".equals(message)) return;
            runOnUiThread(() -> {
                stopManagedRecognition("incoming_call_overlay_cancelled");
                incomingCallDecisionActive = false;
                callAnnouncementAwaitingListening = false;
                pendingCallAnnouncementText = null;
                pendingCallAction = null;
                mainHandler.removeCallbacks(incomingCallDecisionTimeout);
                Intent cancel = new Intent("com.unis.ACTION_OVERLAY_WS")
                        .setPackage(getPackageName())
                        .putExtra("msg", "CMD_CANCEL_CALL_OVERLAY");
                sendBroadcast(cancel);
                Log.i(TAG, "CALL_ASSIST: call overlay cancelled; call remains monitored in background");
            });
        }
        @JavascriptInterface public boolean getIncomingCallOverlayEnabled(){ return prefs.getBoolean("incoming_call_overlay_enabled", false); }
        @JavascriptInterface public boolean setIncomingCallOverlayEnabled(boolean enabled){
            if (prefs == null) {
                Log.e(TAG, "CALL_ASSIST: cannot save incoming-call assistant setting; preferences unavailable");
                return false;
            }
            boolean saved = prefs.edit()
                    .putBoolean("incoming_call_overlay_enabled", enabled)
                    .commit();
            if (!saved) {
                Log.e(TAG, "CALL_ASSIST: failed to persist incoming-call assistant setting enabled=" + enabled);
                return false;
            }
            Log.i(TAG, "CALL_ASSIST: incoming-call assistant setting enabled=" + enabled);
            if (!enabled) {
                runOnUiThread(() -> {
                    stopManagedRecognition("incoming_call_assistant_disabled");
                    incomingCallDecisionActive = false;
                    callAnnouncementAwaitingListening = false;
                    resumeCallListeningAfterTts = false;
                    listenAfterTts = false;
                    pendingCallAnnouncementText = null;
                    pendingCallAction = null;
                    mainHandler.removeCallbacks(incomingCallDecisionTimeout);
                    mainHandler.removeCallbacks(incomingCallAnnouncementHandoffTimeout);
                    updateIncomingCallPromptVisibility(false);
                    Intent disableAssistant = new Intent("com.unis.ACTION_OVERLAY_WS")
                            .setPackage(getPackageName())
                            .putExtra("msg", "CMD_DISABLE_CALL_ASSISTANT");
                    sendBroadcast(disableAssistant);
                    Log.i(TAG, "CALL_ASSIST: incoming-call assistant disabled by user");
                });
            }
            return true;
        }
        @JavascriptInterface public boolean getHideOverlayOnOutsideTouch(){
            return prefs != null && prefs.getBoolean("hide_overlay_on_outside_touch", true);
        }
        @JavascriptInterface public boolean setHideOverlayOnOutsideTouch(boolean enabled){
            if (prefs == null) return false;
            boolean previousValue = prefs.getBoolean("hide_overlay_on_outside_touch", true);
            prefs.edit().putBoolean("hide_overlay_on_outside_touch", enabled).apply();
            try {
                Intent overlayIntent = new Intent(MainActivity.this, OverlayService.class)
                        .putExtra("hide_overlay_on_outside_touch", enabled);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(overlayIntent);
                else startService(overlayIntent);
                return true;
            } catch (Exception e) {
                prefs.edit().putBoolean("hide_overlay_on_outside_touch", previousValue).apply();
                Log.w(TAG, "Could not update outside-touch overlay dismissal", e);
                return false;
            }
        }
        @JavascriptInterface public boolean isBatteryOptimizationIgnored(){
            if(Build.VERSION.SDK_INT<Build.VERSION_CODES.M) return true;
            PowerManager pm=(PowerManager)getSystemService(POWER_SERVICE);
            return pm!=null && pm.isIgnoringBatteryOptimizations(getPackageName());
        }
        @JavascriptInterface public void requestBatteryOptimizationExemption(){ runOnUiThread(MainActivity.this::requestBatteryOptimizationIfNeeded); }
        @JavascriptInterface public boolean getCallerAnnouncementsEnabled(){ return prefs.getBoolean("caller_announcements_enabled",false); }
        @JavascriptInterface public boolean getContactsPermissionGranted(){
            return Build.VERSION.SDK_INT < Build.VERSION_CODES.M
                    || checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED;
        }
        @JavascriptInterface public boolean getContactsAccessEnabled(){
            return prefs.getBoolean("contacts_access_enabled", getContactsPermissionGranted());
        }
        @JavascriptInterface public void setContactsAccessEnabled(boolean enabled){
            if(enabled && !getContactsPermissionGranted()){
                prefs.edit().putBoolean("contacts_access_enabled", true).apply();
                runOnUiThread(() -> ActivityCompat.requestPermissions(
                        MainActivity.this,
                        new String[]{Manifest.permission.READ_CONTACTS},
                        REQ_CONTACTS));
                speak("Please allow contacts access so I can identify saved callers.");
                return;
            }
            prefs.edit().putBoolean("contacts_access_enabled", enabled).apply();
        }
        @JavascriptInterface public void requestContactsPermission(){
            runOnUiThread(() -> {
                if(getContactsPermissionGranted()){
                    speak("Contacts access is already allowed.");
                    return;
                }
                ActivityCompat.requestPermissions(MainActivity.this,
                        new String[]{Manifest.permission.READ_CONTACTS}, REQ_CONTACTS);
            });
        }
        @JavascriptInterface public void setCallerAnnouncementsEnabled(boolean enabled){
            if(!enabled){
                prefs.edit().remove("pending_caller_announcements_enabled")
                        .putBoolean("caller_announcements_enabled", false).apply();
                return;
            }
            prefs.edit().remove("pending_caller_announcements_enabled")
                    .putBoolean("caller_announcements_enabled", true).apply();
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M &&
                    checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
                runOnUiThread(() -> ActivityCompat.requestPermissions(
                        MainActivity.this,
                        new String[]{Manifest.permission.READ_CONTACTS},
                        REQ_CONTACTS));
                speak("Caller announcements are enabled. Allow Contacts access to announce saved caller names; otherwise I will announce the number or an unknown caller.");
            }
        }
        @JavascriptInterface public boolean getWhatsAppCallDetectionEnabled(){
            return prefs.getBoolean("whatsapp_call_detection_enabled", false);
        }
        @JavascriptInterface public boolean hasWhatsAppNotificationAccess(){
            String enabledListeners = Settings.Secure.getString(
                    getContentResolver(), "enabled_notification_listeners");
            if (enabledListeners == null) return false;
            String expected = new android.content.ComponentName(
                    MainActivity.this, WhatsAppCallNotificationListener.class).flattenToString();
            for (String listener : enabledListeners.split(":")) {
                if (expected.equals(listener)) return true;
            }
            return false;
        }
        @JavascriptInterface public void setWhatsAppCallDetectionEnabled(boolean enabled){
            prefs.edit().putBoolean("whatsapp_call_detection_enabled", enabled).apply();
            if (!enabled) {
                WhatsAppCallNotificationListener.clearCallNotification(MainActivity.this);
                return;
            }
            runOnUiThread(() -> {
                if (hasWhatsAppNotificationAccess()) return;
                try {
                    startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
                } catch (android.content.ActivityNotFoundException e) {
                    toastOnUiThread("Android Notification Access settings are unavailable.");
                }
            });
        }
        @JavascriptInterface public boolean getCallerDecisionEnabled(){
            return isCallerDecisionEnabled();
        }
        @JavascriptInterface public void setCallerDecisionEnabled(boolean enabled){runOnUiThread(()->{
            if (!enabled) {
            prefs.edit().remove("pending_caller_decision_enabled")
                .putBoolean("caller_decision_enabled", false).apply();
            return;
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                checkSelfPermission(Manifest.permission.ANSWER_PHONE_CALLS) != PackageManager.PERMISSION_GRANTED) {
            prefs.edit().putBoolean("caller_decision_enabled", false)
                .putBoolean("pending_caller_decision_enabled", true).apply();
            js("(()=>{const button=document.getElementById('callerDecisionToggle');if(button){button.textContent='DISABLED';button.setAttribute('aria-pressed','false');try{localStorage.setItem('caller_decision_enabled','0')}catch(e){}}})()");
            ActivityCompat.requestPermissions(MainActivity.this,
                new String[]{Manifest.permission.ANSWER_PHONE_CALLS}, REQ_ANSWER);
            return;
            }
            prefs.edit().remove("pending_caller_decision_enabled")
                .putBoolean("caller_decision_enabled", true).apply();
        });}
        @JavascriptInterface public boolean getBluetoothCallAudioEnabled(){ return prefs.getBoolean("bluetooth_call_audio_enabled",false); }
        @JavascriptInterface public void setBluetoothCallAudioEnabled(boolean enabled){
            prefs.edit().putBoolean("bluetooth_call_audio_enabled",enabled).apply();
            if(enabled && Build.VERSION.SDK_INT>=31 && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)!=PackageManager.PERMISSION_GRANTED){
                ActivityCompat.requestPermissions(MainActivity.this,new String[]{Manifest.permission.BLUETOOTH_CONNECT},REQ_BLUETOOTH);
            }
        }

        @JavascriptInterface public boolean getWifiEnabled(){
            try {
                WifiManager wm = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
                return wm != null && wm.isWifiEnabled();
            } catch (Exception e) {
                return prefs.getBoolean("device_wifi_enabled", false);
            }
        }
        @JavascriptInterface public boolean requiresWifiSettingsForToggle(){
            return Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q;
        }
        @JavascriptInterface public boolean getBluetoothEnabled(){
            try {
                BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
                return adapter != null && adapter.isEnabled();
            } catch (Exception e) {
                return prefs.getBoolean("device_bluetooth_enabled", false);
            }
        }
        @JavascriptInterface public String getBluetoothToggleMode(){
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                    && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
                    != PackageManager.PERMISSION_GRANTED) return "permission";
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return "settings";
            return "direct";
        }
        @JavascriptInterface public boolean getHotspotEnabled(){
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) return false;
            try {
                WifiManager wm = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
                if (wm == null) return false;
                java.lang.reflect.Method method = WifiManager.class.getMethod("isWifiApEnabled");
                Object value = method.invoke(wm);
                return value instanceof Boolean && (Boolean) value;
            } catch (Exception e) {
                return false;
            }
        }
        @JavascriptInterface public String getHotspotToggleMode(){
            return Build.VERSION.SDK_INT >= Build.VERSION_CODES.O ? "settings" : "direct";
        }
        @JavascriptInterface public boolean getTorchEnabled(){
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                return prefs.getBoolean("device_torch_enabled", false);
            }
            try {
                CameraManager cameraManager = (CameraManager) getSystemService(Context.CAMERA_SERVICE);
                if (cameraManager != null) {
                    for (String id : cameraManager.getCameraIdList()) {
                        CameraCharacteristics characteristics = cameraManager.getCameraCharacteristics(id);
                        Boolean flashAvailable = characteristics.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                        if (flashAvailable != null && flashAvailable && characteristics.get(CameraCharacteristics.LENS_FACING) != null) {
                            try {
                                boolean enabled = cameraManager.getTorchStrengthLevel(id) > 0;
                                prefs.edit().putBoolean("device_torch_enabled", enabled).apply();
                                return enabled;
                            } catch (Exception ignored) {
                                boolean enabled = prefs.getBoolean("device_torch_enabled", false);
                                return enabled;
                            }
                        }
                    }
                }
            } catch (Exception e) {
                Log.w(TAG, "getTorchEnabled failed", e);
            }
            return prefs.getBoolean("voice_control_torch_enabled", false) || prefs.getBoolean("device_torch_enabled", false);
        }
        @JavascriptInterface public void setTorchEnabled(boolean enabled){
            setFlashlightEnabled(enabled);
        }
        @JavascriptInterface public boolean getVoiceControlWifiEnabled(){ return prefs.getBoolean("voice_control_wifi_enabled", true); }
        @JavascriptInterface public void setVoiceControlWifiEnabled(boolean enabled){
            prefs.edit().putBoolean("voice_control_wifi_enabled", enabled).apply();
            setDeviceWifiEnabled(enabled);
        }
        @JavascriptInterface public boolean getVoiceControlBluetoothEnabled(){ return prefs.getBoolean("voice_control_bluetooth_enabled", true); }
        @JavascriptInterface public void setVoiceControlBluetoothEnabled(boolean enabled){
            prefs.edit().putBoolean("voice_control_bluetooth_enabled", enabled).apply();
            setDeviceBluetoothEnabled(enabled);
        }
        @JavascriptInterface public boolean getVoiceControlHotspotEnabled(){ return prefs.getBoolean("voice_control_hotspot_enabled", false); }
        @JavascriptInterface public void setVoiceControlHotspotEnabled(boolean enabled){
            prefs.edit().putBoolean("voice_control_hotspot_enabled", enabled).apply();
            setHotspotEnabled(enabled);
        }
        @JavascriptInterface public boolean getVoiceControlTorchEnabled(){ return prefs.getBoolean("voice_control_torch_enabled", false); }
        @JavascriptInterface public void setVoiceControlTorchEnabled(boolean enabled){
            setFlashlightEnabled(enabled);
        }

        @JavascriptInterface public void vibrateTouch(){

            runOnUiThread(()->{

                try{

                    android.os.Vibrator v=(android.os.Vibrator)getSystemService(VIBRATOR_SERVICE);

                    if(v==null||!v.hasVibrator())return;

                    if(Build.VERSION.SDK_INT>=26)v.vibrate(VibrationEffect.createOneShot(18,VibrationEffect.DEFAULT_AMPLITUDE));

                    else v.vibrate(18);

                }catch(Exception ignored){}

            });

        }

        @JavascriptInterface public void runCommand(String t){runOnUiThread(()->MainActivity.this.runCommand(t));}

        @JavascriptInterface public void askAI(String message){runOnUiThread(()->MainActivity.this.routeAssistantRequest(message));}
        @JavascriptInterface public void runLiveAssistantCommand(String command){
            final String request = command == null ? "" : command.trim();
            if (request.isEmpty()) return;
            runOnUiThread(() -> {
                if (destroyed || !continuous ||
                        (!foreground && !appLiveConversationOverlayModeActive)) return;
                if (OverlayConversationPolicy.INSTANCE.isAssistantStopCommand(request)) {
                    stopLiveConversation();
                    return;
                }
                if (dispatchMediaGenerationRequest(request)) return;
                String normalized = MultilingualVoiceCommandNormalizer.normalizeActionCommand(
                        correctCommonCommandErrors(request)
                );
                String low = normalized.toLowerCase(Locale.ROOT).trim();
                boolean backgroundLive = !foreground && appLiveConversationOverlayModeActive;
                String appTarget = AppLaunchCommandMatcher.target(normalized);
                if (backgroundLive && appTarget != null) {
                    Intent launchIntent = new Intent(MainActivity.this, OverlayService.class)
                            .setAction(OverlayService.ACTION_EXECUTE_LIVE_APP_COMMAND)
                            .putExtra(OverlayService.EXTRA_LIVE_APP_COMMAND, normalized);
                    try {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            startForegroundService(launchIntent);
                        } else {
                            startService(launchIntent);
                        }
                    } catch (RuntimeException error) {
                        Log.e(TAG, "UNIS/LIVE: could not launch app command from the background", error);
                    }
                    return;
                }
                if (handleLocalAppOrMediaCommand(normalized)) {
                    if (backgroundLive) hideLiveOverlayForDeviceAction();
                    return;
                }

                boolean outgoingCall = low.matches("^(call|phone|dial)\\s+.+$");
                IncomingCallCommandMatcher.Decision callDecision =
                        IncomingCallCommandMatcher.match(normalized);
                boolean incomingCallDecision =
                        callDecision == IncomingCallCommandMatcher.Decision.ANSWER
                                || callDecision == IncomingCallCommandMatcher.Decision.REJECT;
                if (!isSmartCommand(low) && !outgoingCall && !incomingCallDecision) return;
                if (backgroundLive && outgoingCall) hideLiveOverlayForDeviceAction();

                String previousLanguage = commandLanguageContext.get();
                commandLanguageContext.set(resolveCommandLanguage(request));
                try {
                    runCommandWithLanguage(normalized, true, false);
                } finally {
                    if (previousLanguage == null) commandLanguageContext.remove();
                    else commandLanguageContext.set(previousLanguage);
                }
            });
        }
        private void hideLiveOverlayForDeviceAction() {
            Intent hideIntent = new Intent(MainActivity.this, OverlayService.class)
                    .setAction(OverlayService.ACTION_HIDE_LIVE_OVERLAY_FOR_DEVICE_ACTION);
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    startForegroundService(hideIntent);
                } else {
                    startService(hideIntent);
                }
            } catch (RuntimeException error) {
                Log.e(TAG, "UNIS/LIVE: could not hide the overlay for a device action", error);
            }
        }
        @JavascriptInterface public void searchImages(String query){runOnUiThread(()->MainActivity.this.requestImageSearch(query, query));}
        @JavascriptInterface public void searchRelevantImagesForLiveTurn(
                String question, String answer, String targetBubbleId, String requestId){
            final String cleanQuestion = question == null ? "" : question.trim();
            final String cleanAnswer = answer == null ? "" : answer.trim();
            final String cleanTargetBubbleId = targetBubbleId == null ? "" : targetBubbleId.trim();
            final String cleanRequestId = requestId == null ? "" : requestId.trim();
                if (!continuous || (!cleanAnswer.isEmpty() && !ImageSearchPolicy.shouldSearch(cleanQuestion))
                    || !cleanTargetBubbleId.matches("[A-Za-z0-9_-]{1,100}")) return;
                String imageQuery = ImageSearchPolicy.getSearchQuery(cleanQuestion);
            if (!imageQuery.isEmpty()) {
                MainActivity.this.requestImageSearch(imageQuery, cleanQuestion, cleanTargetBubbleId, cleanRequestId);
            } else if (cleanAnswer.isEmpty()) {
                completeLiveImageFirstResponse();
            }
        }
        @JavascriptInterface public void completeLiveImageFirstResponse(){
            MainActivity.this.completeLiveImageFirstResponse();
        }
        @JavascriptInterface public void loadImagePreview(String previewId, String previewUrl){
            final String safePreviewId = previewId == null ? "" : previewId.trim();
            final String safePreviewUrl = previewUrl == null ? "" : previewUrl.trim();
            if (safePreviewId.isEmpty()) return;
            imagePreviewIo.execute(() -> {
                HttpURLConnection connection = null;
                try {
                    Uri imageUri = Uri.parse(safePreviewUrl);
                    Uri backendUri = Uri.parse(backendUrl());
                    if (!"https".equalsIgnoreCase(imageUri.getScheme())
                            || imageUri.getHost() == null
                            || !imageUri.getHost().equalsIgnoreCase(backendUri.getHost())
                            || imageUri.getPort() != backendUri.getPort()
                            || !"/api/search/image".equals(imageUri.getPath())
                            || imageUri.getQueryParameter("url") == null
                            || imageUri.getQueryParameter("sig") == null) {
                        throw new IOException("image preview URL is not a signed UNIS preview");
                    }
                    connection = openBackendConnection(safePreviewUrl);
                    connection.setRequestMethod("GET");
                    connection.setConnectTimeout(10000);
                    connection.setReadTimeout(20000);
                    connection.setRequestProperty("Accept", "image/jpeg,image/png,image/webp,image/gif,image/avif");
                    int status = connection.getResponseCode();
                    if (status < 200 || status >= 300) {
                        throw new IOException("image preview HTTP " + status);
                    }
                    String contentType = connection.getContentType();
                    if (contentType == null) throw new IOException("image preview content type is missing");
                    contentType = contentType.split(";", 2)[0].trim().toLowerCase(Locale.US);
                    if (!("image/jpeg".equals(contentType) || "image/png".equals(contentType)
                            || "image/webp".equals(contentType) || "image/gif".equals(contentType)
                            || "image/avif".equals(contentType))) {
                        throw new IOException("image preview returned an unsupported content type");
                    }
                    ByteArrayOutputStream imageBytes = new ByteArrayOutputStream();
                    byte[] buffer = new byte[8192];
                    int totalBytes = 0;
                    try (InputStream input = connection.getInputStream()) {
                        int count;
                        while ((count = input.read(buffer)) != -1) {
                            totalBytes += count;
                            if (totalBytes > 4 * 1024 * 1024) {
                                throw new IOException("image preview exceeds the 4 MiB app limit");
                            }
                            imageBytes.write(buffer, 0, count);
                        }
                    }
                    if (totalBytes == 0) throw new IOException("image preview is empty");
                    String dataUrl = "data:" + contentType + ";base64,"
                            + android.util.Base64.encodeToString(imageBytes.toByteArray(), android.util.Base64.NO_WRAP);
                    js("onImagePreviewLoaded(" + JSONObject.quote(safePreviewId) + ", "
                            + JSONObject.quote(dataUrl) + ", null)");
                } catch (Exception error) {
                    Log.w(TAG, "Image preview download failed", error);
                    js("onImagePreviewLoaded(" + JSONObject.quote(safePreviewId) + ", null, "
                            + JSONObject.quote("Photo could not be loaded. Tap to open the source.") + ")");
                } finally {
                    if (connection != null) connection.disconnect();
                }
            });
        }
        @JavascriptInterface public void generateImageInsight(String title, String imageUrl, String sourceUrl){
            final String safeTitle = title == null ? "" : title.trim();
            final String safeImageUrl = imageUrl == null ? "" : imageUrl.trim();
            final String safeSourceUrl = sourceUrl == null ? "" : sourceUrl.trim();

            if (safeTitle.isEmpty() && safeImageUrl.isEmpty()) {
                String fallbackJson = "{\"title\":\"Image details\",\"description\":\"This image was found in the app search results.\"}";
                js("onImageInsight(" + JSONObject.quote(fallbackJson) + ")");
                return;
            }

            io.execute(() -> {
                HttpURLConnection connection = null;
                try {
                    String token = backendToken();
                    if ((token == null || token.isEmpty()) && temporaryBackendToken != null) token = temporaryBackendToken;
                    if (token == null || token.isEmpty()) throw new IOException("backend token missing");

                    String prompt = "Analyze this image and explain what it is, why it matters, and the most important facts visible in it. " +
                            "Use a helpful and factual tone. Title: " + (safeTitle.isEmpty() ? "Unknown item" : safeTitle) + ". " +
                            "Image URL: " + (safeImageUrl.isEmpty() ? "Not provided" : safeImageUrl) + ". " +
                            (safeSourceUrl.isEmpty() ? "" : "Source: " + safeSourceUrl + ". ") +
                            "Give a short but clear summary and a few useful context details in natural language.";

                    JSONObject request = new JSONObject()
                            .put("prompt", prompt)
                            .put("history", new JSONArray())
                            .put("language", language)
                            .put("webSearch", WebSearchPolicy.shouldEnableSearch(true, false, webSearchEnabled));

                    connection = openBackendConnection(backendUrl() + "/api/interactions/content");
                    connection.setRequestMethod("POST");
                    connection.setDoOutput(true);
                    connection.setConnectTimeout(10000);
                    connection.setReadTimeout(30000);
                    connection.setRequestProperty("Authorization", "Bearer " + token);
                    connection.setRequestProperty("Content-Type", "application/json");
                    connection.setRequestProperty("Accept", "application/json");
                    writeJsonRequest(connection, request);

                    int code = connection.getResponseCode();
                    String body = read(code >= 400 ? connection.getErrorStream() : connection.getInputStream());
                    if (code < 200 || code >= 300) throw new IOException("image insight http " + code);

                    JSONObject response = new JSONObject(body);
                    String text = response.optString("text", "").trim();
                    if (text.isEmpty()) throw new IOException("empty image insight response");

                    JSONObject payload = new JSONObject()
                            .put("title", safeTitle.isEmpty() ? "Image details" : safeTitle)
                            .put("description", text);
                    js("onImageInsight(" + JSONObject.quote(payload.toString()) + ")");
                } catch (Exception error) {
                    Log.w(TAG, "Image insight generation failed", error);
                    String fallbackTitle = safeTitle.isEmpty() ? "Image details" : safeTitle;
                    String fallbackDescription = safeTitle.isEmpty()
                            ? "This image was found in the app search results."
                            : "This image shows " + safeTitle + ". It was retrieved from the live search results and opened in-app for review.";
                    String escapedTitle = fallbackTitle.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n");
                    String escapedDescription = fallbackDescription.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n");
                    String fallbackJson = "{\"title\":\"" + escapedTitle + "\",\"description\":\"" + escapedDescription + "\"}";
                    js("onImageInsight(" + JSONObject.quote(fallbackJson) + ")");
                } finally {
                    if (connection != null) connection.disconnect();
                }
            });
        }

        @JavascriptInterface public void setVoiceMode(boolean c,boolean p){runOnUiThread(()->{
            mainHandler.removeCallbacksAndMessages(null);voiceEpoch++;restarting=false;

            // Standard/continuous voice mode must not hold SpeechRecognizer open.
            // Microphone access is reserved for explicit commands or opt-in wake mode.
            continuous=false;
            passive=p;
            Log.i(TAG,"UNIS/MIC: continuous voice request ignored; microphone requires explicit interaction");

            if(prefs != null) prefs.edit().putBoolean("wake.engine.enabled", p).putBoolean("wake.engine.configured_v2", true).apply();
            if(p) requestBatteryOptimizationForWake();
            if(prefs != null && prefs.getBoolean("overlay_priority", false)){
                Intent mode=new Intent("com.unis.ACTION_OVERLAY_WS").setPackage(getPackageName());
                mode.putExtra("msg", p ? "WAKE_ON" : "MIC_OFF");
                sendBroadcast(mode);
                return;
            }
            if(p) startOverlayService(); else stopVoice();
        });}

        private void requestBatteryOptimizationForWake(){
            if(Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return;
            try{
                PowerManager pm=(PowerManager)getSystemService(POWER_SERVICE);
                if(pm != null && !pm.isIgnoringBatteryOptimizations(getPackageName())){
                        startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
                }
            }catch(Exception e){ Log.w(TAG,"Battery optimization exemption request unavailable",e); }
        }

        @JavascriptInterface public void cycleLanguage(){runOnUiThread(()->{int i=0;for(int x=0;x<SUPPORTED_ASSISTANT_LANGUAGES.length;x++)if(SUPPORTED_ASSISTANT_LANGUAGES[x].equals(language))i=x;language=SUPPORTED_ASSISTANT_LANGUAGES[(i+1)%SUPPORTED_ASSISTANT_LANGUAGES.length];prefs.edit().putString("language",language).remove("recognition_locale_fallback").apply();gender = resolveGenderForCurrentLanguagePreference(language, prefs.getInt("gender", 1));prefs.edit().putInt("gender", gender).apply();applyTtsVoice();js("setNativeLanguage("+JSONObject.quote(language)+")");refreshVoiceProfileUi();MicrophoneManager.INSTANCE.restartListeningForLanguageChange();});}

        @JavascriptInterface public void setLanguage(String value){runOnUiThread(()->{
            String requested = supportedAssistantLanguage(value);
            if (requested == null) return;
            language = requested;
            prefs.edit().putString("language",language).remove("recognition_locale_fallback").apply();
            gender = resolveGenderForCurrentLanguagePreference(language, prefs.getInt("gender", 1));
            prefs.edit().putInt("gender", gender).apply();
            applyTtsVoice();
            refreshVoiceProfileUi();
            MicrophoneManager.INSTANCE.restartListeningForLanguageChange();
        });}

        @JavascriptInterface public void cycleVoiceGender(){runOnUiThread(()->setVoiceGender(gender==0?1:gender==1?2:0));}

        @JavascriptInterface public void setVoiceGender(int value){runOnUiThread(()->{persistVoiceGenderForCurrentLanguage(value);applyTtsVoice();refreshVoiceProfileUi();});}

        @JavascriptInterface public void setVoiceGenderForLanguage(String languageTag, int value){runOnUiThread(()->{
            String requested = supportedAssistantLanguage(languageTag);
            if (requested == null) return;
            language = requested;
            prefs.edit().putString("language", language).remove("recognition_locale_fallback").apply();
            persistVoiceGenderForCurrentLanguage(value);
            applyTtsVoice();
            refreshVoiceProfileUi();
            MicrophoneManager.INSTANCE.restartListeningForLanguageChange();
        });}

        @JavascriptInterface public void installVoiceData(){runOnUiThread(()->{
            Intent installIntent = new Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA);
            if (tts != null && tts.getDefaultEngine() != null) {
                installIntent.setPackage(tts.getDefaultEngine());
            }
            if (installIntent.resolveActivity(getPackageManager()) == null) {
                installIntent.setPackage(null);
            }
            if (installIntent.resolveActivity(getPackageManager()) == null) {
                speak("Android does not provide a text-to-speech voice-data installer on this device.");
                return;
            }
            try {
                startActivityForResult(installIntent, REQ_TTS_VOICE_DATA);
            } catch (Exception e) {
                Log.w(TAG, "Unable to open TTS voice-data installer", e);
                speak("Could not open Android voice-data settings.");
            }
        });}

        @JavascriptInterface public void testSelectedVoice(){runOnUiThread(()->{
            String profile=gender==1?"female":gender==2?"male":"default";
            String languageName = localeFor(language).getDisplayLanguage(Locale.getDefault());
            Locale loc = localeFor(language);
            TtsVoiceModel.Status status = ttsVoiceManager != null && tts != null
                    ? ttsVoiceManager.checkVoiceAvailability(loc, TtsVoiceModel.fromLegacyGender(gender))
                    : TtsVoiceModel.Status.missing("No TTS voice manager available");
            if (status != null && status.voice != null) {
                ttsVoiceManager.applyVoice(status.voice, TtsVoiceModel.fromLegacyGender(gender), null);
            }
            if (status == null || !status.available || status.voice == null) {
                if (status != null && status.profileUnavailable) {
                    js("(()=>{const status=document.getElementById('ttsVoiceStatus');if(status)status.textContent=" +
                            JSONObject.quote("No installed " + profile + " voice is available for " + loc.toLanguageTag() + ". Install a matching Android voice pack.") + ";})()");
                } else {
                    speak("This device does not have a usable TTS voice for " + languageName + ". Please install the required voice data first.");
                }
                return;
            }
                String profileDescription = status.requestedGenderAvailable || gender == 0
                    ? profile + " UNIS voice"
                        : "default " + languageName + " voice; the " + profile + " voice is unavailable";
                speak("This is the " + profileDescription + " in " + languageName + ".");
        });}

        @JavascriptInterface public String getTtsVoiceStatus(){
            if(!ttsReady||tts==null) return "Android text-to-speech is unavailable or still starting.";
            try{
                Locale loc=localeFor(language);
                TtsVoiceModel.Gender preferred=TtsVoiceModel.fromLegacyGender(gender);
                TtsVoiceModel.Status status=ttsVoiceManager==null?null:ttsVoiceManager.checkVoiceAvailability(loc,preferred);
                if(status==null) return "Text to speech status is unavailable.";
                String engineName = tts.getDefaultEngine();
                if (engineName != null && !engineName.isEmpty()) {
                    try {
                        android.content.pm.ApplicationInfo engineInfo =
                            getPackageManager().getApplicationInfo(engineName, 0);
                        CharSequence label = getPackageManager().getApplicationLabel(engineInfo);
                        if (label != null && !label.toString().trim().isEmpty()) engineName = label.toString();
                    } catch (PackageManager.NameNotFoundException ignored) {
                    }
                } else {
                    engineName = "Android TTS";
                }
                if(status.profileUnavailable) return "No "+preferred.name().toLowerCase(Locale.ROOT)+" voice installed for "+loc.toLanguageTag()+". Install a matching Android voice pack.";
                if(!status.available) return "Missing voice data for "+loc.toLanguageTag()+". Use Install Missing Voice Data.";
                String voiceName=status.voice==null?"Android default voice":status.voice.getName();
                Voice activeVoice = tts.getVoice();
                String activeVoiceName = activeVoice == null ? "unreported" : activeVoice.getName();
                String selected=gender==1?"female":gender==2?"male":"default";
                if (!status.requestedGenderAvailable && gender != 0) {
                    return engineName + " - requested " + selected + " voice unavailable; using default "
                    + loc.toLanguageTag() + " voice: " + voiceName + "; active voice: " + activeVoiceName;
                }
                return engineName + " - requested " + selected + " profile: " + voiceName
                    + " (" + loc.toLanguageTag() + "); active voice: " + activeVoiceName;
            }catch(Exception e){
                return "Text to speech voice status is unavailable.";
            }
        }

        @JavascriptInterface public void smartThingsSetup(){runOnUiThread(MainActivity.this::smartSetup);}

        @JavascriptInterface public void smartThingsRefresh(){smartRefresh();}

        @JavascriptInterface public void openSmartThings(){runOnUiThread(MainActivity.this::openSmartThings);}

        @JavascriptInterface public boolean configureOAuthUrls(String a,String b,String c){return MainActivity.this.configureOAuthUrls(a,b,c);}

        @JavascriptInterface public String getMemory(){return String.join("\n",memories);}

        @JavascriptInterface public String getHistory(){return String.join("\n",history);}

        @JavascriptInterface public String getOAuthStartUrl(){return prefs.getString("oauth_start_url","");}

        @JavascriptInterface public String getOAuthExchangeUrl(){return prefs.getString("oauth_exchange_url","");}

        @JavascriptInterface public String getOAuthRefreshUrl(){return prefs.getString("oauth_refresh_url","");}

        private void reportBackendTestResult(boolean connected, String message){
            setSmartSwitchState(connected && backendAccessEnabled(), message);
            speak(message);
        }

        @JavascriptInterface public void testBackend(){

            if(!backendAccessEnabled()){
                reportBackendTestResult(false, "SERVER ACCESS DISABLED");
                return;
            }

            String endpoint=backendUrl();

            if(!isBackendUrl(endpoint)){
                reportBackendTestResult(false, "HTTPS BACKEND URL MISSING OR INVALID");
                return;
            }

            String token=backendToken();

            if((token==null||token.isEmpty()) && temporaryBackendToken!=null && !temporaryBackendToken.isEmpty()) token = temporaryBackendToken;

            if(token==null||token.isEmpty()){
                reportBackendTestResult(false, "BACKEND TOKEN MISSING");
                return;
            }

            final String authToken = token;
            io.execute(()->{

                try{

                    HttpURLConnection h=openBackendConnection(endpoint+"/health/details");

                    h.setRequestMethod("GET"); h.setConnectTimeout(8000); h.setReadTimeout(10000);
                    h.setRequestProperty("Authorization","Bearer "+authToken);

                    int hc=h.getResponseCode();

                    String health=read(hc>=400?h.getErrorStream():h.getInputStream());
                    h.disconnect();

                    if(hc==404){
                        reportBackendTestResult(false, "SERVER HOST RETURNED 404 FOR /health/details; CHECK THE HTTPS BASE URL");
                        return;
                    }
                    if(hc<200||hc>=300)throw new IOException("health http "+hc);

                    backendReachable = true;
                    JSONObject status=new JSONObject(health);

                    boolean gemini=status.optBoolean("aiConfigured",false);

                    JSONObject req=new JSONObject();

                    req.put("sessionId","unis-test");

                    req.put("message","Open YouTube");

                    req.put("history",new JSONArray());

                    req.put("language",language);

                    req.put("webSearch",false);

                    req.put("liveMode",false);

                    HttpURLConnection c=openBackendConnection(endpoint+"/api/ai/orchestrate");

                    c.setRequestMethod("POST");c.setDoOutput(true);c.setConnectTimeout(8000);c.setReadTimeout(20000);

                    c.setRequestProperty("Authorization","Bearer "+authToken);

                    c.setRequestProperty("Content-Type","application/json");

                    c.setRequestProperty("Accept","application/json");

                    writeJsonRequest(c, req);

                    int code=c.getResponseCode();

                    String body=read(code>=400?c.getErrorStream():c.getInputStream());
                    c.disconnect();

                    if(code==503){
                        String aiStatus=body.contains("_NOT_CONFIGURED")
                            ? "ONLINE AI PROVIDER NOT CONFIGURED"
                            : "ONLINE AI PROVIDER UNAVAILABLE";
                        reportBackendTestResult(false, "SERVER REACHABLE · "+aiStatus+" · LOCAL FEATURES REMAIN AVAILABLE");
                        return;
                    }
                    if(code<200||code>=300)throw new IOException("orchestrator http "+code+" "+body);
                    JSONObject orchestration=new JSONObject(body);
                    if(!orchestration.optBoolean("success",false) ||
                            orchestration.optString("answer",orchestration.optString("text","")).trim().isEmpty()){
                        throw new IOException("orchestrator returned no answer");
                    }

                        reportBackendTestResult(gemini, gemini
                            ? "CONNECTED · AI ORCHESTRATOR · ONLINE PROVIDER READY"
                            : "CONNECTED · AI ORCHESTRATOR · LOCAL MODE READY");

                }catch(Exception e){
                    String failure = e.getMessage() == null ? "" : e.getMessage().toLowerCase(Locale.US);
                    if(failure.contains("429") || failure.contains("rate limit") || failure.contains("quota")){
                        reportBackendTestResult(false, "SERVER REACHABLE, BUT AI PROVIDER IS RATE LIMITED");
                    }else if(failure.contains("timeout") || failure.contains("timed out")){
                        reportBackendTestResult(false, "SERVER REACHABLE, BUT AI RESPONSE TIMED OUT");
                    }else if(failure.contains("401") || failure.contains("unauthorized")){
                        reportBackendTestResult(false, "SERVER REACHABLE, BUT BACKEND TOKEN IS INVALID");
                    }else if(failure.contains("404")){
                        reportBackendTestResult(false, "SERVER IS MISSING /api/ai/orchestrate; UPDATE THE BACKEND");
                    }else if(e instanceof java.net.ConnectException || e instanceof java.net.UnknownHostException || e instanceof javax.net.ssl.SSLException){
                        reportBackendTestResult(false, "SERVER CONNECTION FAILED · CHECK URL, DNS, TLS, AND NETWORK");
                    }else{
                        reportBackendTestResult(false, "SERVER TEST FAILED · " + (e.getMessage() == null ? "UNKNOWN ERROR" : e.getMessage()));
                    }
                }

            });

        }

            @JavascriptInterface public String getSmartSwitchStatus(){
                JSONObject status = new JSONObject();
                try {
                    String state = SmartSwitchPolicy.resolveState(
                        backendAccessEnabled(), smartSwitchChecking, onlineAssistantAvailable(), backendReachable
                    ).name();
                    status.put("state", state);
                    status.put("message", prefs.getString(SMART_SWITCH_MESSAGE_KEY, smartSwitchMessage));
                    status.put("lastSignalLossAt", getSmartSwitchLastSignalLossAt());
                    status.put("localAvailable", true);
                    status.put("onlineConfigured", backendAccessEnabled());
                } catch (Exception ignored) {
                }
                return status.toString();
            }

        @JavascriptInterface public void setBackendUrl(String url){runOnUiThread(()->{

            invalidateBackendConnectivity();
            if (serverConfigLocked()) {
                speak("Main server configuration is read-only. The active HTTPS backend cannot be changed from here.");
                return;
            }

            String v=url==null?"":url.trim();

            if(v.isEmpty()){
                prefs.edit().remove(SERVER_STAGE_URL_KEY).apply();
                setSmartSwitchState(false, "Online services are not configured; local features remain active");
                speak("Staged server URL cleared.");
                return;
            }

            if(isBackendUrl(v)){
                prefs.edit().putString(SERVER_STAGE_URL_KEY,v).apply();
                scheduleBackendConnectivityProbe(true);
                speak("Server URL saved.");
            } else {
                speak("Server URL is invalid.");
            }

        });}

        @JavascriptInterface public void clearBackendUrl(){runOnUiThread(()->{
            invalidateBackendConnectivity();
            if (serverConfigLocked()) {
                speak("Main server configuration is read-only. The active HTTPS backend cannot be changed from here.");
                return;
            }
            prefs.edit().remove(SERVER_STAGE_URL_KEY).apply();
            setSmartSwitchState(false, "Online services are not configured; local features remain active");
            speak("Staged server URL cleared.");
        });}

        @JavascriptInterface public boolean getOfflineAssistantMode(){
            return offlineAssistantMode();
        }

        @JavascriptInterface public void setOfflineAssistantMode(boolean enabled){
            scheduleBackendConnectivityProbe(true);
        }

        @JavascriptInterface public boolean getBackendKeyEnabled(){
            return backendKeyEnabled();
        }

        @JavascriptInterface public void setBackendKeyEnabled(boolean enabled){
            scheduleBackendConnectivityProbe(true);
        }

        @JavascriptInterface public void clearBackendToken(){runOnUiThread(()->{
            invalidateBackendConnectivity();
            try{secureBlobPrefs.edit().remove("secure_" + SERVER_STAGE_TOKEN_KEY).apply();}catch(Exception ignored){}
            temporaryBackendToken = null;
            setSmartSwitchState(false, "Online services are not configured; local features remain active");
            speak("Local server token stage cleared.");
        });}

        @JavascriptInterface public void setBackendToken(String token){runOnUiThread(()->{
            invalidateBackendConnectivity();
            if (serverConfigLocked()) {
                speak("Main server configuration is read-only. The active backend token cannot be changed from here.");
                return;
            }
            String v=token==null?"":token.trim();if(v.length()<16||v.length()>512){speak("Server token is invalid.");return;}if(securePut(SERVER_STAGE_TOKEN_KEY,v)){scheduleBackendConnectivityProbe(true);speak("Server token saved securely.");}else speak("Server token save failed.");});}

        @JavascriptInterface public void setBackendTokenTemporary(String token, boolean temporary){runOnUiThread(()->{
            invalidateBackendConnectivity();
            if (serverConfigLocked() && !temporary) {
                speak("Main server configuration is read-only. The active backend token cannot be changed from here.");
                return;
            }
            String v = token==null?"":token.trim();
            if(v.isEmpty()){speak("Server token is empty.");return;}
            // Allow any non-empty key when saving temporarily. Enforce length only for persistent storage.
            if(temporary){
                temporaryBackendToken = v;
                scheduleBackendConnectivityProbe(true);
                speak("Server token saved temporarily.");
            } else {
                if(v.length()<16||v.length()>512){speak("Server token is invalid.");return;}
                if(securePut(SERVER_STAGE_TOKEN_KEY,v)) {
                    scheduleBackendConnectivityProbe(true);
                    speak("Server token saved securely.");
                }
                else speak("Server token save failed.");
            }
        });}

        @JavascriptInterface public boolean isServerConfigLocked(){
            return serverConfigLocked();
        }

        @JavascriptInterface public void setServerConfigLocked(boolean locked){
            runOnUiThread(() -> {
                prefs.edit().putBoolean(SERVER_CONFIG_LOCKED_KEY, locked).apply();
                speak(locked ? "Online server settings locked." : "Online server settings unlocked.");
            });
        }

        @JavascriptInterface public void lockServerConfig(){
            setServerConfigLocked(true);
        }

        @JavascriptInterface public void clearServerConfigStage(){
            runOnUiThread(() -> {
                prefs.edit().remove(SERVER_STAGE_URL_KEY)
                    .remove("backend_url")
                    .remove("backend_token")
                        .putBoolean(SERVER_CONFIG_LOCKED_KEY, false)
                        .apply();
                try { secureBlobPrefs.edit().remove("secure_" + SERVER_STAGE_TOKEN_KEY).apply(); } catch (Exception ignored) {}
                temporaryBackendToken = null;
                setSmartSwitchState(false, "Online services are not configured; local features remain active");
                speak("Online server settings cleared. Smart Switch will continue with local features until a server is configured.");
            });
        }

        @JavascriptInterface public boolean isDefaultAssistant(){return MainActivity.this.isDefaultAssistant();}

        @JavascriptInterface public boolean isAssistantRoleAvailable(){return MainActivity.this.assistantRoleAvailable();}

        @JavascriptInterface public void requestDefaultAssistant(){runOnUiThread(MainActivity.this::requestDefaultAssistantRole);}

        @JavascriptInterface public void openAssistantSettings(){runOnUiThread(MainActivity.this::openAssistantSettings);}
        @JavascriptInterface public boolean getVoipAvailabilityEnabled(){
            return VoipAvailabilityService.isEnabled(MainActivity.this);
        }
        @JavascriptInterface public boolean getVoipAutoAnswerEnabled(){
            return VoipAvailabilityService.isAutoAnswerEnabled(MainActivity.this);
        }
        @JavascriptInterface public void openCallScreeningSettings(){
            runOnUiThread(() -> {
                try {
                    startActivity(new Intent(MainActivity.this, CallScreeningSettingsActivity.class));
                } catch (RuntimeException error) {
                    Log.e(TAG, "Could not open local call-screening settings", error);
                    toastOnUiThread("Could not open call-screening settings.");
                }
            });
        }
        @JavascriptInterface public void openAICallHandlingSettings(){
            runOnUiThread(() -> {
                try {
                    startActivity(new Intent(MainActivity.this, AICallHandlingActivity.class));
                } catch (RuntimeException error) {
                    Log.e(TAG, "Could not open local AI call handling settings", error);
                    toastOnUiThread("Could not open local AI call handling settings.");
                }
            });
        }
        @JavascriptInterface public void setVoipAutoAnswerEnabled(boolean enabled){
            VoipAvailabilityService.setAutoAnswerEnabled(MainActivity.this, enabled);
            js("window.refreshUnisVoipSettings && window.refreshUnisVoipSettings()");
        }
        @JavascriptInterface public void setVoipAvailabilityEnabled(boolean enabled){
            runOnUiThread(() -> {
                if (!enabled) {
                    pendingVoipAvailabilityEnable = false;
                    VoipAvailabilityService.stopAvailability(MainActivity.this);
                    js("window.refreshUnisVoipSettings && window.refreshUnisVoipSettings()");
                    return;
                }
                java.util.ArrayList<String> required = new java.util.ArrayList<>();
                if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                    required.add(Manifest.permission.RECORD_AUDIO);
                }
                if (Build.VERSION.SDK_INT >= 33 &&
                        checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                    required.add(Manifest.permission.POST_NOTIFICATIONS);
                }
                if (!required.isEmpty()) {
                    pendingVoipAvailabilityEnable = true;
                    ActivityCompat.requestPermissions(
                            MainActivity.this,
                            required.toArray(new String[0]),
                            REQ_VOIP_AVAILABILITY
                    );
                    return;
                }
                try {
                    VoipAvailabilityService.startAvailability(MainActivity.this);
                } catch (RuntimeException error) {
                    Log.e(TAG, "Could not enable background UNIS calling", error);
                    toastOnUiThread("Could not enable background UNIS calling.");
                }
                js("window.refreshUnisVoipSettings && window.refreshUnisVoipSettings()");
            });
        }
        @JavascriptInterface public void openCamera(){ runOnUiThread(() -> MainActivity.this.startScanCamera(true)); }
        @JavascriptInterface public void scanImage(){ runOnUiThread(() -> MainActivity.this.startScanCamera(false)); }
        @JavascriptInterface public void pickTextDocument(){ runOnUiThread(() -> {
            Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            picker.addCategory(Intent.CATEGORY_OPENABLE);
            picker.setType("text/*");
            picker.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"text/plain", "text/markdown"});
            picker.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
            try { startActivityForResult(picker, REQ_TEXT_DOCUMENT); }
            catch (Exception error) { toastOnUiThread("Text document picker is unavailable on this device."); }
        }); }
        @JavascriptInterface public void analyzeTextDocument(String title, String text){
            runOnUiThread(() -> MainActivity.this.analyzeTextDocument(title, text));
        }
        @JavascriptInterface public void submitChatImagePrompt(String prompt, String imageSource){ MainActivity.this.submitChatImagePrompt(prompt, imageSource); }
        @JavascriptInterface public void submitChatImagesPrompt(String prompt, String imageSourcesJson){ MainActivity.this.submitChatImagesPrompt(prompt, imageSourcesJson); }
        @JavascriptInterface public void submitChatVideoPrompt(String prompt, String videoSource){ MainActivity.this.submitChatVideoPrompt(prompt, videoSource); }
        @JavascriptInterface public void setChatModeSilent(boolean silent){ chatModeSilent = silent; }
        @JavascriptInterface public void setAppConversationOverlayMode(boolean active, boolean liveMode){
            appConversationOverlayModeActive = active;
            appLiveConversationOverlayModeActive = active && liveMode;
            runOnUiThread(() -> MainActivity.this.setAppConversationOverlayMode(active, liveMode));
        }
        @JavascriptInterface public void setAvatarConversationMode(boolean enabled){ avatarConversationMode = enabled; }
        @JavascriptInterface public void speakText(String text){runOnUiThread(()->{
            try {
                String selectedLanguage = supportedAssistantLanguage(language);
                String speechLanguage = TtsVoiceModel.detectLanguageTag(text, language);
                String detectedLanguage = supportedAssistantLanguage(speechLanguage);
                if (detectedLanguage != null && !detectedLanguage.equalsIgnoreCase(selectedLanguage)) {
                    speakTextInLanguage(text, detectedLanguage);
                } else {
                    MainActivity.this.speak(text, false);
                }
            } catch (Exception ignored) {
                MainActivity.this.speak(text, false);
            }
        });}

        private void speakTextInLanguage(String text, String languageTag){
            String requestedLanguage = supportedAssistantLanguage(languageTag);
            if (text == null || text.trim().isEmpty() || requestedLanguage == null) return;
            int requestedGender = resolveGenderForCurrentLanguagePreference(
                    requestedLanguage, prefs.getInt("gender", 1));
            Locale requestedLocale = localeFor(requestedLanguage);
            if (!applyTtsVoice(requestedLocale,
                    TtsVoiceModel.fromLegacyGender(requestedGender), false)) {
                notifyTtsDataMissing(requestedLocale);
                applyTtsVoice();
                MainActivity.this.speak(text, false);
                return;
            }
            temporarySpeechProfilePrepared = true;
            MainActivity.this.speak(text, false);
        }
        @JavascriptInterface public void speakTextOnly(String text){
            final String value=AssistantSpeechText.clean(
                    personalizeAssistantText(text==null?"":text.trim()));
            if(value.isEmpty()) return;
            runOnUiThread(()->{
                try{
                    if(!ttsReady || tts==null){
                        setVoiceState(VoiceState.ERROR);
                        return;
                    }
                    if(microphoneManagerGeneration >= 0) destroyRecognizerSafely();
                    final long generation=++ttsGeneration;
                    ttsState=TtsState.TTS_SPEAKING;
                    setVoiceState(VoiceState.SPEAKING);
                    int result=tts.speak(value,TextToSpeech.QUEUE_FLUSH,null,"unis_read_aloud_"+generation);
                    if(result==TextToSpeech.ERROR){
                        ttsState=TtsState.TTS_ERROR;
                        setVoiceState(VoiceState.ERROR);
                    }
                }catch(Exception ignored){
                    ttsState=TtsState.TTS_ERROR;
                    setVoiceState(VoiceState.ERROR);
                }
            });
        }
        @JavascriptInterface public boolean hasOverlayPermission(){ return MainActivity.this.hasOverlayPermission(); }

        @JavascriptInterface public void refreshOverlayWidget(String title, String subtitle, String state){
            try {
                String safeTitle = title == null || title.trim().isEmpty() ? "UNIS" : title.trim();
                String safeSubtitle = subtitle == null || subtitle.trim().isEmpty() ? "Ready" : subtitle.trim();
                String safeState = state == null || state.trim().isEmpty() ? "READY" : state.trim().toUpperCase(Locale.US);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(MainActivity.this)) {
                    return;
                }
                Intent refreshIntent = new Intent("com.unis.ACTION_REFRESH_NAV_WIDGET");
                refreshIntent.setPackage(getPackageName());
                refreshIntent.putExtra("title", safeTitle);
                refreshIntent.putExtra("subtitle", safeSubtitle);
                refreshIntent.putExtra("state", safeState);
                sendBroadcast(refreshIntent);
            } catch (Exception e) {
                Log.w(TAG, "Failed to refresh overlay widget from AI button context", e);
            }
        }

        @JavascriptInterface public String getVoiceState(){return voiceState.name();}

        @JavascriptInterface public boolean getWakeMode(){return passive;}

        @JavascriptInterface public boolean getLiveMode(){return continuous;}

        @JavascriptInterface public String getTtsState(){return ttsState.name();}

        @JavascriptInterface public String getLanguage(){return language;}

        @JavascriptInterface public void setWebSearch(boolean enabled){webSearchEnabled=enabled; prefs.edit().putBoolean("web_search",enabled).apply();}

        @JavascriptInterface public boolean getWebSearch(){return webSearchEnabled;}

        @JavascriptInterface public String getGender(){return gender==1?"FEMALE":gender==2?"MALE":"DEFAULT";}

        @JavascriptInterface public String getDiagnostics(){

            String mic=checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED?"MIC OK":"MIC DENIED";

            String notif=Build.VERSION.SDK_INT<33||checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)==PackageManager.PERMISSION_GRANTED?"NOTIF OK":"NOTIF DENIED";

            String answer=Build.VERSION.SDK_INT<26||checkSelfPermission(Manifest.permission.ANSWER_PHONE_CALLS)==PackageManager.PERMISSION_GRANTED?"CALL ANSWER OK":"CALL ANSWER DENIED";

            return "Voice "+voiceState.name()+" • TTS "+ttsState.name()+" • "+mic+" • "+notif+" • "+answer+" • WEB "+(webSearchEnabled?"ON":"OFF");

        }

        @JavascriptInterface public String getPermissionSummary(){

            String mic=checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED?"microphone granted":"microphone denied";

            String contacts=checkSelfPermission(Manifest.permission.READ_CONTACTS)==PackageManager.PERMISSION_GRANTED?"contacts granted":"contacts denied";

            String call=checkSelfPermission(Manifest.permission.CALL_PHONE)==PackageManager.PERMISSION_GRANTED?"phone granted":"phone not granted";

            String answer=Build.VERSION.SDK_INT<26||checkSelfPermission(Manifest.permission.ANSWER_PHONE_CALLS)==PackageManager.PERMISSION_GRANTED?"answer-call granted":"answer-call not granted";

            String notif=Build.VERSION.SDK_INT<33||checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)==PackageManager.PERMISSION_GRANTED?"notifications granted":"notifications denied";

            return mic+", "+contacts+", "+call+", "+answer+", "+notif+".";

        }

        @JavascriptInterface public void requestNotifications(){runOnUiThread(()->{if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)ActivityCompat.requestPermissions(MainActivity.this,new String[]{Manifest.permission.POST_NOTIFICATIONS},REQ_NOTIF);else speak("Notifications are already allowed.");});}

        @JavascriptInterface public void requestAssistantSetup(){runOnUiThread(MainActivity.this::requestCriticalAssistantPermissions);}
        @JavascriptInterface public void generateImage(String prompt){ MainActivity.this.requestGeneratedMedia("image", prompt); }
        @JavascriptInterface public void generateVideo(String prompt){ MainActivity.this.requestGeneratedMedia("video", prompt); }

        @JavascriptInterface public String getAssistantSetupStatus(){
            boolean mic=checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED;
            boolean notifications=Build.VERSION.SDK_INT<33||checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)==PackageManager.PERMISSION_GRANTED;
            boolean defaultAssistant=isDefaultAssistant();
            boolean battery=true;
            if(Build.VERSION.SDK_INT>=Build.VERSION_CODES.M){
                PowerManager power=(PowerManager)getSystemService(POWER_SERVICE);
                battery=power!=null&&power.isIgnoringBatteryOptimizations(getPackageName());
            }
                boolean noiseSuppression=android.media.audiofx.NoiseSuppressor.isAvailable();
                boolean echoCancellation=android.media.audiofx.AcousticEchoCanceler.isAvailable();
            return "Microphone: "+(mic?"READY":"NEEDS ACCESS")+
                    " | Notifications: "+(notifications?"READY":"NEEDS ACCESS")+
                    " | Default assistant: "+(defaultAssistant?"UNIS":"NOT UNIS")+
                    " | Battery: "+(battery?"UNRESTRICTED":"RESTRICTED")+
                    " | Noise suppression: "+(noiseSuppression?"AVAILABLE":"DEVICE DEFAULT")+
                    " | Echo cancellation: "+(echoCancellation?"AVAILABLE":"DEVICE DEFAULT")+
                    " | Wake phrase: Hey UNIS / Hello UNIS / UNIS";
        }

        @JavascriptInterface public void acceptCall(String phoneNumber){
            runOnUiThread(() -> {
                try {
                    if (phoneNumber != null && !phoneNumber.trim().isEmpty()) {
                        // Keep the current call context aligned with the UI if it was opened from an incoming call modal.
                        prefs.edit().putString("incoming_number", phoneNumber).apply();
                    }
                    answerCurrentCall();
                } catch (Exception e) {
                    Log.w(TAG, "acceptCall failed", e);
                    speak("I could not accept the call on this device.");
                }
            });
        }

        @JavascriptInterface public void rejectCall(String phoneNumber){
            runOnUiThread(() -> {
                try {
                    if (phoneNumber != null && !phoneNumber.trim().isEmpty()) {
                        prefs.edit().putString("incoming_number", phoneNumber).apply();
                    }
                    rejectCurrentCall();
                } catch (Exception e) {
                    Log.w(TAG, "rejectCall failed", e);
                    speak("I could not reject the call on this device.");
                }
            });
        }

        @JavascriptInterface public void sendSMS(String phoneNumber, String message){
            runOnUiThread(() -> {
                try {
                    if (phoneNumber == null || phoneNumber.trim().isEmpty() || message == null || message.trim().isEmpty()) {
                        return;
                    }
                    Intent intent = new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + phoneNumber));
                    intent.putExtra("sms_body", message);
                    startActivity(intent);
                } catch (Exception e) {
                    Log.w(TAG, "sendSMS failed", e);
                }
            });
        }

        @JavascriptInterface public void scanInstalledApps(){MainActivity.this.scanInstalledApps();}

        @JavascriptInterface public String getInstalledApps(){return installedAppsJson();}

        @JavascriptInterface public void openInstalledApp(String name){runOnUiThread(()->MainActivity.this.openInstalledApp(name));}

        @JavascriptInterface public void openPortal(){runOnUiThread(()->{Intent home=new Intent(MainActivity.this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);startIntent(home);});}

        @JavascriptInterface public String getAppInfo(){return "UNIS Assistant • Developer: Madhu Veeragattu";}

        @JavascriptInterface public void clearConversation(){
            runOnUiThread(()->{
                history.clear();
                saveHistory();
                synchronized(dialogueLock){dialogue.clear();}
                saveDialogue();
                chatSessionId="";
                prefs.edit().remove("chat_session_id").apply();
                try {
                    notesDb.clearAssistantTurns();
                } catch (RuntimeException databaseError) {
                    Log.e(TAG, "Could not clear local assistant conversation history", databaseError);
                    toastOnUiThread("Conversation history could not be cleared from local storage.");
                }
            });
        }

        // Media control via sending media button intents to the system. Actions: playpause, play, pause, next, prev, stop
        @JavascriptInterface public void mediaControl(String action){ if(action==null) return; final String a=action.toLowerCase(); runOnUiThread(()->{ try{ int code=0; if(a.equals("play")||a.equals("playpause")||a.equals("play_pause")||a.equals("play-pause")) code=KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE; else if(a.equals("pause")) code=KeyEvent.KEYCODE_MEDIA_PAUSE; else if(a.equals("stop")) code=KeyEvent.KEYCODE_MEDIA_STOP; else if(a.equals("next")) code=KeyEvent.KEYCODE_MEDIA_NEXT; else if(a.equals("prev")||a.equals("previous")) code=KeyEvent.KEYCODE_MEDIA_PREVIOUS; if(code!=0){ long now=SystemClock.uptimeMillis(); Intent down=new Intent(Intent.ACTION_MEDIA_BUTTON); KeyEvent kd=new KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0); down.putExtra(Intent.EXTRA_KEY_EVENT,kd); sendOrderedBroadcast(down,null); Intent up=new Intent(Intent.ACTION_MEDIA_BUTTON); KeyEvent ku=new KeyEvent(now, now, KeyEvent.ACTION_UP, code, 0); up.putExtra(Intent.EXTRA_KEY_EVENT,ku); sendOrderedBroadcast(up,null);} }catch(Exception e){Log.w(TAG,"mediaControl failed",e);} }); }

        // Adjust media volume (STREAM_MUSIC) - actions: up, down, mute, unmute, max, min
        @JavascriptInterface public void adjustMediaVolume(String action){ if(action==null) return; final String a=action.toLowerCase(); runOnUiThread(()->{ try{ AudioManager am = (AudioManager)getSystemService(Context.AUDIO_SERVICE); if(am==null) return; if(a.equals("up")) am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, 0); else if(a.equals("down")) am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, 0); else if(a.equals("mute")){ if(Build.VERSION.SDK_INT>=23) am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, 0); else am.setStreamMute(AudioManager.STREAM_MUSIC, true);} else if(a.equals("unmute")){ if(Build.VERSION.SDK_INT>=23) am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, 0); else am.setStreamMute(AudioManager.STREAM_MUSIC, false);} else if(a.equals("max")) am.setStreamVolume(AudioManager.STREAM_MUSIC, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC), 0); else if(a.equals("min")) am.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0); toastOnUiThread("Volume " + a); }catch(Exception e){Log.w(TAG,"adjustMediaVolume failed",e);} }); }

        // Enable or disable touch by adding/removing a fullscreen blocking view that consumes all touches
        @JavascriptInterface public void setTouchEnabled(boolean enabled){ runOnUiThread(()->{ try{ ViewGroup root=(ViewGroup)findViewById(android.R.id.content); if(!enabled){ if(touchBlocker==null){ touchBlocker = new FrameLayout(MainActivity.this){ @Override public boolean onInterceptTouchEvent(MotionEvent ev){ return true; } @Override public boolean onTouchEvent(MotionEvent ev){ return true; } }; touchBlocker.setClickable(true); touchBlocker.setFocusable(true); touchBlocker.setLayoutParams(new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)); } if(touchBlocker.getParent()==null) root.addView(touchBlocker); touchDisabled=true; toastOnUiThread("Touch disabled"); } else { if(touchBlocker!=null && touchBlocker.getParent()!=null) root.removeView(touchBlocker); touchDisabled=false; toastOnUiThread("Touch enabled"); } }catch(Exception e){Log.w(TAG,"setTouchEnabled failed",e);} }); }

        // Set Wi-Fi on/off. If setting programmatically fails (restricted), opens Wi-Fi settings as a fallback
        @JavascriptInterface public void setWifiEnabled(boolean enabled){
            runOnUiThread(() -> {
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        startActivity(new Intent(Settings.ACTION_WIFI_SETTINGS));
                        return;
                    }
                    WifiManager wm = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
                    if (wm != null) {
                        try {
                            boolean ok = wm.setWifiEnabled(enabled);
                            prefs.edit().putBoolean("device_wifi_enabled", enabled).apply();
                            if (!ok) {
                                startActivity(new Intent(Settings.ACTION_WIFI_SETTINGS));
                            } else {
                                toastOnUiThread("Wi-Fi " + (enabled ? "enabled" : "disabled"));
                            }
                        } catch (SecurityException se) {
                            prefs.edit().putBoolean("device_wifi_enabled", enabled).apply();
                            startActivity(new Intent(Settings.ACTION_WIFI_SETTINGS));
                        } catch (Exception e) {
                            prefs.edit().putBoolean("device_wifi_enabled", enabled).apply();
                            Log.w(TAG, "setWifiEnabled inner failed", e);
                            startActivity(new Intent(Settings.ACTION_WIFI_SETTINGS));
                        }
                    } else {
                        prefs.edit().putBoolean("device_wifi_enabled", enabled).apply();
                        startActivity(new Intent(Settings.ACTION_WIFI_SETTINGS));
                    }
                } catch (Exception e) {
                    prefs.edit().putBoolean("device_wifi_enabled", enabled).apply();
                    Log.w(TAG, "setWifiEnabled failed", e);
                    startActivity(new Intent(Settings.ACTION_WIFI_SETTINGS));
                }
            });
        }
        @JavascriptInterface public void setBluetoothEnabled(boolean enabled){
            runOnUiThread(() -> {
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                            && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
                            != PackageManager.PERMISSION_GRANTED) {
                        ActivityCompat.requestPermissions(MainActivity.this,
                                new String[]{Manifest.permission.BLUETOOTH_CONNECT}, REQ_BLUETOOTH);
                        toastOnUiThread("Please allow Bluetooth permission first.");
                        return;
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));
                        return;
                    }
                    BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
                    if (adapter == null) {
                        startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));
                        return;
                    }
                    boolean accepted = enabled ? adapter.enable() : adapter.disable();
                    if (!accepted) {
                        startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));
                        return;
                    }
                    prefs.edit().putBoolean("device_bluetooth_enabled", enabled).apply();
                    toastOnUiThread("Bluetooth " + (enabled ? "enable" : "disable") + " request sent.");
                } catch (Exception e) {
                    Log.w(TAG, "setBluetoothEnabled failed", e);
                    startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));
                }
            });
        }
        @JavascriptInterface public void setHotspotEnabled(boolean enabled){
            MainActivity.this.setHotspotEnabled(enabled);
        }

        // Helper used by web bridge to show a toast from non-UI threads
        private void toastOnUiThread(String msg){ runOnUiThread(()-> Toast.makeText(MainActivity.this,msg,Toast.LENGTH_SHORT).show()); }

    }



    static class NotesDb extends SQLiteOpenHelper{

        private static final int MAX_ASSISTANT_TURNS = 500;

        NotesDb(Context c){super(c,"unis_notes.db",null,2);}

        @Override public void onCreate(SQLiteDatabase db){
            db.execSQL("CREATE TABLE notes(id INTEGER PRIMARY KEY AUTOINCREMENT,title TEXT UNIQUE NOT NULL,body TEXT NOT NULL,updated INTEGER NOT NULL)");
            createAssistantTurnsTable(db);
        }

        @Override public void onUpgrade(SQLiteDatabase db,int oldV,int newV){
            if(oldV<2) createAssistantTurnsTable(db);
        }

        private void createAssistantTurnsTable(SQLiteDatabase db) {
            db.execSQL("CREATE TABLE IF NOT EXISTS assistant_turns(" +
                    "request_id TEXT PRIMARY KEY NOT NULL," +
                    "session_id TEXT NOT NULL," +
                    "user_request TEXT NOT NULL," +
                    "response_language TEXT NOT NULL," +
                    "assistant_response TEXT," +
                    "status TEXT NOT NULL," +
                    "created_at INTEGER NOT NULL," +
                    "updated_at INTEGER NOT NULL)");
            db.execSQL("CREATE INDEX IF NOT EXISTS assistant_turns_recent " +
                    "ON assistant_turns(status, created_at DESC)");
        }

        String beginAssistantTurn(String requestId, String sessionId, String request, String language) {
            SQLiteDatabase db = getWritableDatabase();
            long now = System.currentTimeMillis();
            android.content.ContentValues values = new android.content.ContentValues();
            values.put("request_id", requestId);
            values.put("session_id", sessionId == null ? "" : sessionId);
            values.put("user_request", request);
            values.put("response_language", language);
            values.putNull("assistant_response");
            values.put("status", "PENDING");
            values.put("created_at", now);
            values.put("updated_at", now);
            db.beginTransaction();
            try {
                db.insertOrThrow("assistant_turns", null, values);
                String storedRequest;
                try (Cursor cursor = db.query("assistant_turns",
                        new String[]{"user_request"},
                        "request_id=?", new String[]{requestId}, null, null, null, "1")) {
                    if (!cursor.moveToFirst()) {
                        throw new IllegalStateException("Locally stored assistant request could not be read");
                    }
                    storedRequest = cursor.getString(0);
                }
                pruneAssistantTurns(db);
                db.setTransactionSuccessful();
                return storedRequest;
            } finally {
                db.endTransaction();
            }
        }

        String completeAssistantTurnAndRead(String requestId, String response, String status) {
            SQLiteDatabase db = getWritableDatabase();
            db.beginTransaction();
            try {
                android.content.ContentValues values = new android.content.ContentValues();
                values.put("assistant_response", response);
                values.put("status", status);
                values.put("updated_at", System.currentTimeMillis());
                int updated = db.update("assistant_turns", values,
                        "request_id=? AND status='PENDING'", new String[]{requestId});
                if (updated != 1) {
                    throw new IllegalStateException("Assistant turn is missing or already completed");
                }

                String storedResponse;
                try (Cursor cursor = db.query("assistant_turns",
                        new String[]{"assistant_response"},
                        "request_id=? AND status=?",
                        new String[]{requestId, status}, null, null, null, "1")) {
                    if (!cursor.moveToFirst()) {
                        throw new IllegalStateException("Stored assistant response could not be read");
                    }
                    storedResponse = cursor.getString(0);
                }
                pruneAssistantTurns(db);
                db.setTransactionSuccessful();
                return storedResponse;
            } finally {
                db.endTransaction();
            }
        }

        JSONArray recentAssistantHistory(String currentRequestId) {
            SQLiteDatabase db = getReadableDatabase();
            java.util.ArrayList<String[]> turns = new java.util.ArrayList<>();
            try (Cursor cursor = db.query("assistant_turns",
                    new String[]{"user_request", "assistant_response"},
                    "request_id<>? AND status='SUCCESS' AND assistant_response IS NOT NULL",
                    new String[]{currentRequestId}, null, null,
                    "created_at DESC, rowid DESC", "4")) {
                while (cursor.moveToNext()) {
                    turns.add(new String[]{cursor.getString(0), cursor.getString(1)});
                }
            }

            JSONArray history = new JSONArray();
            for (int index = turns.size() - 1; index >= 0; index--) {
                String[] turn = turns.get(index);
                try {
                    history.put(new JSONObject().put("role", "user").put("text", turn[0]));
                    history.put(new JSONObject().put("role", "model").put("text", turn[1]));
                } catch (org.json.JSONException error) {
                    throw new IllegalStateException("Could not build local conversation history", error);
                }
            }
            return history;
        }

        java.util.List<String[]> recentSuccessfulAssistantAnswers(int limit) {
            int boundedLimit = Math.max(1, Math.min(limit, MAX_ASSISTANT_TURNS));
            java.util.ArrayList<String[]> turns = new java.util.ArrayList<>();
            try (Cursor cursor = getReadableDatabase().query("assistant_turns",
                    new String[]{"user_request", "assistant_response"},
                    "status='SUCCESS' AND assistant_response IS NOT NULL",
                    null, null, null, "created_at DESC, rowid DESC",
                    Integer.toString(boundedLimit))) {
                while (cursor.moveToNext()) {
                    turns.add(new String[]{cursor.getString(0), cursor.getString(1)});
                }
            }
            return turns;
        }

        void clearAssistantTurns() {
            getWritableDatabase().delete("assistant_turns", null, null);
        }

        private void pruneAssistantTurns(SQLiteDatabase db) {
            db.delete("assistant_turns",
                    "request_id NOT IN (SELECT request_id FROM assistant_turns " +
                            "ORDER BY created_at DESC, rowid DESC LIMIT " + MAX_ASSISTANT_TURNS + ")",
                    null);
        }

        void addNote(String title,String body){SQLiteDatabase db=getWritableDatabase();android.content.ContentValues v=new android.content.ContentValues();v.put("title",title);v.put("body",body);v.put("updated",System.currentTimeMillis());db.insertWithOnConflict("notes",null,v,SQLiteDatabase.CONFLICT_REPLACE);}

        void appendNote(String title,String body){SQLiteDatabase db=getWritableDatabase();Cursor c=db.query("notes",new String[]{"body"},"title=?",new String[]{title},null,null,null);String old="";try{if(c.moveToFirst())old=c.getString(0);}finally{c.close();}addNote(title,old.isEmpty()?body:old+"\n"+body);}

        boolean deleteNote(String title){return getWritableDatabase().delete("notes","title=?",new String[]{title})>0;}

        String summary(){Cursor c=getReadableDatabase().query("notes",new String[]{"title","body"},null,null,null,null,"updated DESC","10");try{if(!c.moveToFirst())return "You have no saved notes.";StringBuilder b=new StringBuilder("You have ").append(c.getCount()).append(" saved notes.");do{b.append(" ").append(c.getString(0));String body=c.getString(1);if(body!=null&&!body.isEmpty())b.append(": ").append(body);}while(c.moveToNext());return b.toString();}finally{c.close();}}

    }

    // --- Overlay permission helpers and starter ---
    public boolean hasOverlayPermission(){
        if(Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true;
        try{ return Settings.canDrawOverlays(this); }catch(Exception e){ return false; }
    }

    public void requestOverlayPermission(){
        if(Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return;
        try {
            Intent settings = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName()));
            startActivity(settings);
        } catch (Exception error) {
            Log.w(TAG, "Could not open overlay permission settings", error);
            Toast.makeText(this, "Open Android app settings to change overlay permission.", Toast.LENGTH_LONG).show();
        }
    }

    private boolean isIncomingCallOverlayRequired() {
        try {
            TelephonyManager tm = (TelephonyManager) getSystemService(Context.TELEPHONY_SERVICE);
            boolean callStateRinging = tm != null && tm.getCallState() == TelephonyManager.CALL_STATE_RINGING;
            boolean persistedRing = prefs != null && prefs.getBoolean("call_incoming", false)
                    && TelephonyManager.EXTRA_STATE_RINGING.equals(prefs.getString("incoming_state", ""));
            return incomingCallDecisionActive || callAnnouncementAwaitingListening || callStateRinging || persistedRing;
        } catch (Exception e) {
            Log.w(TAG, "Unable to determine whether the incoming-call overlay should be allowed in foreground", e);
            return false;
        }
    }

    public void startOverlayService(){
        if (destroyed || isFinishing()) {
            return;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
            Log.w(TAG, "Overlay not started: SYSTEM_ALERT_WINDOW permission missing; keeping controls in the app");
            return;
        }
        try {
            // Keep the background service available without making its view persistent.
            startPersistentForegroundService();
            Intent svc = new Intent(this, OverlayService.class);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(svc);
            else startService(svc);
        } catch (Exception e) {
            Log.w(TAG, "startOverlayService failed", e);
        }
    }

    private void requestBatteryOptimizationIfNeeded(){
        if(Build.VERSION.SDK_INT < Build.VERSION_CODES.M || prefs == null) return;
        try{
            PowerManager pm=(PowerManager)getSystemService(POWER_SERVICE);
            if(pm == null || pm.isIgnoringBatteryOptimizations(getPackageName())) return;
            long lastRequest = prefs.getLong("battery.optimization.requested_at", 0L);
            if(System.currentTimeMillis() - lastRequest < 24L * 60L * 60L * 1000L) return;
            prefs.edit().putLong("battery.optimization.requested_at", System.currentTimeMillis()).apply();
                startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
        }catch(Exception e){
            Log.w(TAG,"Battery optimization request unavailable",e);
            try{ startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)); }catch(Exception ignored){}
        }
    }

    private void startOverlayServiceForPowerButton(){
        if (destroyed || isFinishing()) {
            return;
        }
        try{
            if(Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)){
                requestOverlayPermission();
                return;
            }
            if (powerButtonOverlayLaunchPending) return;
            powerButtonOverlayLaunchPending = true;
            try {
                launchPowerButtonOverlayService();
            } finally {
                powerButtonOverlayLaunchPending = false;
            }
        }catch(Exception e){ Log.w(TAG,"Power-button overlay start failed",e); }
    }

    private void launchPowerButtonOverlayService(){
        if (destroyed || isFinishing()) return;
        try{
            Intent svc=new Intent(this,OverlayService.class)
                    .putExtra("show_overlay",true)
                    .putExtra("start_command",true)
                    .putExtra("power_button_intro",true);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(svc);
            else startService(svc);
            try { moveTaskToBack(true); } catch (Exception ignored) {}
        }catch(Exception e){ Log.w(TAG,"Power-button overlay start failed",e); }
    }

    private boolean isOverlayOnlyIntent(Intent intent){
        if(intent == null) return false;
        String action = intent.getAction();
        return Intent.ACTION_ASSIST.equals(action) || "android.intent.action.VOICE_ASSIST".equals(action);
    }

    public static boolean isActiveInForeground(){
        MainActivity activity = activeActivity.get();
        return activity != null && !activity.destroyed && activity.foreground;
    }

    public static boolean routeOverlayCommand(String command){
        return routeOverlayCommand(command, null);
    }

    public static void returnToOverlayAfterCameraForegroundStart() {
        MainActivity activity = activeActivity.get();
        if (activity == null || activity.destroyed) return;
        activity.runOnUiThread(() -> {
            if (!activity.destroyed && !activity.isFinishing()) {
                activity.moveTaskToBack(true);
            }
        });
    }

    public static void onLiveSceneDescription(String description, int width, int height) {
        MainActivity activity = activeActivity.get();
        if (activity == null || activity.destroyed || description == null || description.trim().isEmpty()) {
            return;
        }
        activity.runOnUiThread(() -> {
            if (activity.destroyed || !activity.liveConversationCameraStarted) return;
            String scene = description.trim();
            activity.currentLiveSceneDescription = scene;
            activity.currentLiveSceneWidth = width;
            activity.currentLiveSceneHeight = height;
            if (activity.foreground && activity.continuous &&
                    !activity.appConversationOverlayModeActive) {
                activity.js("onNativeLiveSceneDescription("
                        + JSONObject.quote(scene) + ")");
            }
        });
    }

    public static void analyzeLiveCameraFrame(byte[] jpeg, String languageTag) {
        MainActivity activity = activeActivity.get();
        if (activity == null || activity.destroyed || jpeg == null || jpeg.length == 0) return;
        byte[] frame = jpeg.clone();
        activity.io.execute(() -> activity.analyzeLiveCameraFrameInternal(frame, languageTag));
    }

    public static void onLiveCameraFrameCaptureFailed() {
        MainActivity activity = activeActivity.get();
        if (activity == null || activity.destroyed) return;
        activity.reportLiveCameraServerUnavailable(
                new IOException("Could not capture a frame for the server vision request."));
    }

    public static void sendLiveCameraFrame(byte[] jpeg) {
        MainActivity activity = activeActivity.get();
        if (activity == null || activity.destroyed || !activity.continuous ||
                !activity.liveConversationCameraStarted || jpeg == null || jpeg.length == 0) {
            return;
        }
        LiveAudioSession session = activity.liveAudioSession;
        if (session != null) session.sendCameraFrame(jpeg);
    }

    public static void onLiveSceneCameraStartFailed() {
        MainActivity activity = activeActivity.get();
        if (activity == null || activity.destroyed) return;
        hideLiveScenePreview();
        activity.runOnUiThread(() -> {
            if (activity.destroyed || !activity.liveConversationCameraStarted) return;
            activity.liveConversationCameraStarted = false;
            activity.currentLiveSceneDescription = "";
            activity.currentLiveSceneWidth = 0;
            activity.currentLiveSceneHeight = 0;
            activity.js("onNativeLiveCameraStateChanged && onNativeLiveCameraStateChanged(false)");
            activity.js("onNativeLiveCameraStartFailed && onNativeLiveCameraStartFailed()");
        });
    }

    public static void onLiveSceneCameraStopped() {
        MainActivity activity = activeActivity.get();
        if (activity == null || activity.destroyed) return;
        hideLiveScenePreview();
        activity.runOnUiThread(() -> {
            if (activity.liveConversationCameraStarted) {
                activity.liveConversationCameraStarted = false;
                activity.currentLiveSceneDescription = "";
                activity.currentLiveSceneWidth = 0;
                activity.currentLiveSceneHeight = 0;
                activity.js("onNativeLiveCameraStateChanged && onNativeLiveCameraStateChanged(false)");
            }
        });
    }

    public static void onLiveSceneCameraStarted() {
        MainActivity activity = activeActivity.get();
        if (activity == null || activity.destroyed) return;
        activity.runOnUiThread(() -> {
            if (activity.destroyed || !activity.liveConversationCameraStarted) return;
            if (activity.foreground && activity.continuous) {
                activity.js("onNativeLiveCameraStateChanged && onNativeLiveCameraStateChanged(true)");
            }
        });
    }

    public static boolean routeOverlayCommand(String command, String detectedLanguageTag){
        MainActivity activity = activeActivity.get();
        if(activity == null || activity.destroyed || command == null || command.trim().isEmpty()){
            return false;
        }
        final String value = command.trim();
        activity.runOnUiThread(() -> {
            try{
                activity.runCommand(value, detectedLanguageTag);
                Log.i(TAG, "UNIS/ACTION: Overlay command routed directly to MainActivity");
            }catch(Exception e){
                Log.w(TAG, "Direct overlay command routing failed", e);
            }
        });
        return true;
    }

    public void stopAssistantService(){
        try{
            stopService(new Intent(this, OverlayService.class));
            stopService(new Intent(this, UnisForegroundService.class));
        }catch(Exception e){ Log.w(TAG,"stopAssistantService failed",e); }
    }


    // Play an animated breakup/expansion of the app logo. Place your logo in res/drawable/app_logo.png (or a vector drawable with that name).
    public void playLogoAnimation(){
        try{
            runOnUiThread(()->{
                try{
                    ViewGroup root = (ViewGroup)findViewById(android.R.id.content);
                    LogoAnimationView v = new LogoAnimationView(MainActivity.this);
                    v.setLogoResource(getResources().getIdentifier("app_logo","drawable",getPackageName()));
                    v.setGrid(6,6);
                    root.addView(v, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
                    v.startAnimationAndAutoRemove();
                }catch(Exception e){ Log.w(TAG, "playLogoAnimation failed", e); }
            });
        }catch(Exception ignored){ }
    }

}

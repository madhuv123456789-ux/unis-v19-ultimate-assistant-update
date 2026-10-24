package com.unis.assistant

import android.app.Application
import android.os.Build
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.messaging.FirebaseMessaging
import java.util.Locale

class UnisApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        PlatformDiagnostics.initialize(this)
        PlatformDiagnostics.recordEvent("application_started")
        Log.i("UNIS-Platform", PlatformDiagnostics.environmentSummary())
        MicrophoneManager.initialize(this)
        initializeOwnerCallPush()
    }

    private fun initializeOwnerCallPush() {
        val config = listOf(
            BuildConfig.FIREBASE_ANDROID_API_KEY,
            BuildConfig.FIREBASE_ANDROID_APP_ID,
            BuildConfig.FIREBASE_PROJECT_ID,
            BuildConfig.FIREBASE_SENDER_ID
        )
        if (config.any(String::isBlank)) {
            Log.i("UNIS-CallPush", "Firebase push is not configured in this build")
            return
        }

        try {
            if (FirebaseApp.getApps(this).none { it.name == FirebaseApp.DEFAULT_APP_NAME }) {
                FirebaseApp.initializeApp(
                    this,
                    FirebaseOptions.Builder()
                        .setApiKey(BuildConfig.FIREBASE_ANDROID_API_KEY)
                        .setApplicationId(BuildConfig.FIREBASE_ANDROID_APP_ID)
                        .setProjectId(BuildConfig.FIREBASE_PROJECT_ID)
                        .setGcmSenderId(BuildConfig.FIREBASE_SENDER_ID)
                        .build()
                )
            }
            FirebaseMessaging.getInstance().token
                .addOnSuccessListener {
                    TwilioCallPushClient.registerDevice(this, it)
                    TwilioCallPushClient.fetchPendingMessages(this)
                }
                .addOnFailureListener { error ->
                    Log.e("UNIS-CallPush", "Could not obtain an FCM device token", error)
                }
        } catch (error: IllegalArgumentException) {
            Log.e("UNIS-CallPush", "Firebase push configuration is invalid", error)
        } catch (error: IllegalStateException) {
            Log.e("UNIS-CallPush", "Firebase could not initialize owner call notifications", error)
        }
    }
}

object PlatformDiagnostics {
    private const val TAG = "UNIS-Platform"
    private const val PREFS = "unis_diagnostics"
    private const val EVENTS_KEY = "events"
    private const val MAX_EVENTS = 40

    @Volatile
    private var app: Application? = null

    fun initialize(application: Application) {
        app = application
        val previousCrash = application
            .getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)
            .getString("last_crash", null)
        if (!previousCrash.isNullOrBlank()) {
            Log.w(TAG, "Previous process crash captured: $previousCrash")
            application.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)
                .edit()
                .remove("last_crash")
                .apply()
        }

        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            recordError("uncaught_exception", error, "thread=${thread.name}")
            previousHandler?.uncaughtException(thread, error)
        }
    }

    fun recordEvent(name: String, details: String = "") {
        val application = app ?: return
        val entry = "${System.currentTimeMillis()}|$name|$details"
        val prefs = application.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)
        val events = prefs.getStringSet(EVENTS_KEY, emptySet()).orEmpty().toMutableSet()
        events.add(entry)
        while (events.size > MAX_EVENTS) {
            events.remove(events.minOrNull())
        }
        prefs.edit().putStringSet(EVENTS_KEY, events).apply()
        Log.i(TAG, "$name${if (details.isBlank()) "" else " $details"}")
    }

    fun recordError(name: String, error: Throwable, details: String = "") {
        val application = app ?: return
        val summary = "${error::class.java.name}: ${error.message.orEmpty()}"
        application.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)
            .edit()
            .putString("last_crash", "$name|$summary|$details")
            .apply()
        Log.e(TAG, "$name ${if (details.isBlank()) "" else "$details "}summary=$summary", error)
    }

    fun environmentSummary(): String {
        val application = app ?: return "environment=uninitialized"
        val metrics = application.resources.displayMetrics
        val configuration = application.resources.configuration
        val deviceClass = if (application.packageManager.hasSystemFeature("android.hardware.type.watch")) {
            "watch-capable"
        } else {
            "handheld"
        }
        return String.format(
            Locale.US,
            "sdk=%d release=%s deviceClass=%s widthDp=%.0f heightDp=%.0f density=%.2f night=%d",
            Build.VERSION.SDK_INT,
            Build.VERSION.RELEASE,
            deviceClass,
            metrics.widthPixels / metrics.density,
            metrics.heightPixels / metrics.density,
            metrics.density,
            configuration.uiMode and 0x30
        )
    }
}

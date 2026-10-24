package com.unis.assistant

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import androidx.core.app.NotificationCompat
import java.text.DateFormat
import java.util.Date
import java.util.Locale

internal class AICallNotificationManager(context: Context) {
    private val appContext = context.applicationContext

    fun notifyOwner(entry: AICallHistoryEntry, languageTag: String) {
        val peerLabel = entry.callerName.ifBlank { entry.peerId }
        val purpose = entry.purpose.displayName(languageTag)
        val details = "$peerLabel\n${purposeLabel(languageTag)}: $purpose\n${entry.transcript}"
        val manager = appContext.getSystemService(NotificationManager::class.java)
        if (manager == null) {
            Log.e(TAG, "Android notification service is unavailable for AI call result")
            announceOwner(peerLabel, purpose, languageTag)
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            appContext.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            Log.w(TAG, "Notification permission denied; announcing the AI call result with local TTS")
            announceOwner(peerLabel, purpose, languageTag)
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            manager.getNotificationChannel(CHANNEL_ID) == null
        ) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Local AI call results", NotificationManager.IMPORTANCE_HIGH)
            )
        }
        val openIntent = PendingIntent.getActivity(
            appContext,
            entry.timestamp.toInt(),
            Intent(appContext, AICallHandlingActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.app_logo)
            .setContentTitle(resultTitle(languageTag))
            .setContentText("$peerLabel • ${purposeLabel(languageTag)}: $purpose")
            .setStyle(NotificationCompat.BigTextStyle().bigText(details))
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setContentIntent(openIntent)
            .setAutoCancel(true)
            .build()
        try {
            manager.notify(entry.timestamp.toInt(), notification)
        } catch (error: SecurityException) {
            Log.e(TAG, "Android rejected the local AI call notification", error)
        }
        announceOwner(peerLabel, purpose, languageTag)
    }

    fun notifyEmergency(entry: AICallHistoryEntry, languageTag: String) {
        val manager = appContext.getSystemService(NotificationManager::class.java)
        if (manager == null) {
            Log.e(TAG, "Android notification service is unavailable for emergency call alert")
            announceOwner(entry.callerName, entry.purpose.displayName(languageTag), languageTag)
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            manager.getNotificationChannel(EMERGENCY_CHANNEL_ID) == null
        ) {
            manager.createNotificationChannel(
                NotificationChannel(
                    EMERGENCY_CHANNEL_ID,
                    emergencyTitle(languageTag),
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = emergencyAlert(languageTag)
                    enableVibration(true)
                    setBypassDnd(false)
                }
            )
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            appContext.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            Log.w(TAG, "Notification permission denied; using local TTS for emergency caller alert")
            announceOwner(entry.callerName, entry.purpose.displayName(languageTag), languageTag)
            return
        }
        val openIntent = PendingIntent.getActivity(
            appContext,
            entry.timestamp.toInt(),
            Intent(appContext, AICallHandlingActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(appContext, EMERGENCY_CHANNEL_ID)
            .setSmallIcon(R.drawable.app_logo)
            .setContentTitle(emergencyTitle(languageTag))
            .setContentText("${entry.callerName}: ${emergencyAlert(languageTag)}")
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText("${entry.callerName}: ${emergencyAlert(languageTag)}")
            )
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setContentIntent(openIntent)
            .setAutoCancel(false)
            .build()
        try {
            manager.notify(entry.timestamp.toInt(), notification)
        } catch (error: SecurityException) {
            Log.e(TAG, "Android rejected the local emergency call alert", error)
        }
        announceOwner(entry.callerName, entry.purpose.displayName(languageTag), languageTag)
    }

    private fun announceOwner(caller: String, purpose: String, languageTag: String) {
        var engine: TextToSpeech? = null
        engine = TextToSpeech(appContext) { status ->
            val activeEngine = engine
            if (activeEngine == null) {
                Log.e(TAG, "Text-to-speech engine was unavailable for the AI call summary")
                return@TextToSpeech
            }
            if (status != TextToSpeech.SUCCESS) {
                Log.e(TAG, "Text-to-speech initialization failed for the AI call summary")
                activeEngine.shutdown()
                return@TextToSpeech
            }
            val locale = Locale.forLanguageTag(languageTag)
            val voiceStatus = activeEngine.setLanguage(locale)
            if (voiceStatus == TextToSpeech.LANG_MISSING_DATA ||
                voiceStatus == TextToSpeech.LANG_NOT_SUPPORTED
            ) {
                Log.w(TAG, "Selected owner announcement voice is unavailable")
            }
            val offlineVoice = activeEngine.voices.orEmpty()
                .asSequence()
                .filter {
                    !it.isNetworkConnectionRequired &&
                        it.locale.language.equals(locale.language, ignoreCase = true)
                }
                .sortedWith(
                    compareBy<android.speech.tts.Voice> { if (it.locale == locale) 0 else 1 }
                        .thenByDescending { it.quality }
                )
                .firstOrNull()
            if (offlineVoice == null) {
                Log.e(TAG, "No offline Text-to-Speech voice is installed for $languageTag")
                activeEngine.shutdown()
                return@TextToSpeech
            }
            if (activeEngine.setVoice(offlineVoice) != TextToSpeech.SUCCESS) {
                Log.e(TAG, "Could not select the offline Text-to-Speech voice for $languageTag")
                activeEngine.shutdown()
                return@TextToSpeech
            }
            activeEngine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) = Unit
                override fun onError(utteranceId: String?) {
                    Log.e(TAG, "Text-to-speech failed while announcing AI call result")
                    activeEngine.shutdown()
                }
                override fun onDone(utteranceId: String?) {
                    activeEngine.shutdown()
                }
            })
            val result = activeEngine.speak(
                localizedSummary(caller, purpose, languageTag),
                TextToSpeech.QUEUE_FLUSH,
                null,
                "unis-ai-call-summary-${System.nanoTime()}"
            )
            if (result == TextToSpeech.ERROR) {
                Log.e(TAG, "Text-to-speech rejected the AI call summary")
                activeEngine.shutdown()
            }
        }
    }

    private fun localizedSummary(caller: String, purpose: String, languageTag: String): String =
        when (Locale.forLanguageTag(languageTag).language) {
            "hi" -> "UNIS कॉल का सारांश। कॉल $caller से थी। कारण: $purpose।"
            "te" -> "UNIS కాల్ సారాంశం. $caller నుండి కాల్ వచ్చింది. కారణం: $purpose."
            "ta" -> "UNIS அழைப்பு சுருக்கம். $caller இலிருந்து அழைப்பு வந்தது. காரணம்: $purpose."
            "ml" -> "UNIS കോൾ സംഗ്രഹം. $caller-ൽ നിന്ന് കോൾ വന്നു. കാരണം: $purpose."
            "kn" -> "UNIS ಕರೆ ಸಾರಾಂಶ. $caller ಅವರಿಂದ ಕರೆ ಬಂದಿದೆ. ಕಾರಣ: $purpose."
            else -> "Incoming UNIS call from $caller. The caller says: $purpose."
        }

    private fun emergencyTitle(languageTag: String): String =
        when (Locale.forLanguageTag(languageTag).language) {
            "hi" -> "संभावित आपातकालीन कॉल"
            "te" -> "అత్యవసర కాల్ అయ్యి ఉండవచ్చు"
            "ta" -> "அவசர அழைப்பாக இருக்கலாம்"
            "ml" -> "അടിയന്തര കോൾ ആയിരിക്കാം"
            "kn" -> "ತುರ್ತು ಕರೆ ಆಗಿರಬಹುದು"
            else -> appContext.getString(R.string.ai_call_emergency_title)
        }

    private fun emergencyAlert(languageTag: String): String =
        when (Locale.forLanguageTag(languageTag).language) {
            "hi" -> "कॉल करने वाले को तत्काल सहायता की आवश्यकता हो सकती है। UNIS ने मालिक को कॉल से नहीं जोड़ा है।"
            "te" -> "కాలర్‌కు తక్షణ సహాయం అవసరం కావచ్చు. UNIS యజమానిని కాల్‌కు కలపలేదు."
            "ta" -> "அழைப்பவருக்கு உடனடி உதவி தேவைப்படலாம். UNIS உரிமையாளரை அழைப்புடன் இணைக்கவில்லை."
            "ml" -> "വിളിക്കുന്നയാൾക്ക് അടിയന്തര സഹായം ആവശ്യമായിരിക്കാം. UNIS ഉടമയെ കോളിലേക്ക് ബന്ധിപ്പിച്ചിട്ടില്ല."
            "kn" -> "ಕರೆ ಮಾಡಿದವರಿಗೆ ತಕ್ಷಣದ ಸಹಾಯ ಬೇಕಾಗಿರಬಹುದು. UNIS ಮಾಲೀಕರನ್ನು ಕರೆಗೆ ಸಂಪರ್ಕಿಸಿಲ್ಲ."
            else -> appContext.getString(R.string.ai_call_emergency_alert)
        }

    private fun resultTitle(languageTag: String): String =
        when (Locale.forLanguageTag(languageTag).language) {
            "hi" -> "UNIS कॉल संभाली गई"
            "te" -> "UNIS కాల్ నిర్వహించబడింది"
            "ta" -> "UNIS அழைப்பு கையாளப்பட்டது"
            "ml" -> "UNIS കോൾ കൈകാര്യം ചെയ്തു"
            "kn" -> "UNIS ಕರೆ ನಿರ್ವಹಿಸಲಾಗಿದೆ"
            else -> "UNIS call handled"
        }

    private fun purposeLabel(languageTag: String): String =
        when (Locale.forLanguageTag(languageTag).language) {
            "hi" -> "कारण"
            "te" -> "కారణం"
            "ta" -> "காரணம்"
            "ml" -> "കാരണം"
            "kn" -> "ಕಾರಣ"
            else -> "Purpose"
        }

    private fun CallerIntentClassifier.Purpose.displayName(languageTag: String): String {
        val key = name.lowercase(Locale.ROOT)
        val labels = when (Locale.forLanguageTag(languageTag).language) {
            "hi" -> mapOf(
                "family" to "परिवार", "friend" to "दोस्त", "work" to "काम",
                "delivery" to "डिलीवरी", "spam" to "स्पैम", "emergency" to "आपातकाल",
                "appointment" to "अपॉइंटमेंट", "personal" to "निजी", "other" to "अन्य"
            )
            "te" -> mapOf(
                "family" to "కుటుంబం", "friend" to "స్నేహితుడు", "work" to "పని",
                "delivery" to "డెలివరీ", "spam" to "స్పామ్", "emergency" to "అత్యవసరం",
                "appointment" to "అపాయింట్‌మెంట్", "personal" to "వ్యక్తిగతం", "other" to "ఇతర"
            )
            "ta" -> mapOf(
                "family" to "குடும்பம்", "friend" to "நண்பர்", "work" to "வேலை",
                "delivery" to "விநியோகம்", "spam" to "ஸ்பேம்", "emergency" to "அவசரம்",
                "appointment" to "சந்திப்பு", "personal" to "தனிப்பட்டது", "other" to "மற்றவை"
            )
            "ml" -> mapOf(
                "family" to "കുടുംബം", "friend" to "സുഹൃത്ത്", "work" to "ജോലി",
                "delivery" to "വിതരണം", "spam" to "സ്പാം", "emergency" to "അടിയന്തരം",
                "appointment" to "കൂടിക്കാഴ്ച", "personal" to "വ്യക്തിപരം", "other" to "മറ്റുള്ളവ"
            )
            "kn" -> mapOf(
                "family" to "ಕುಟುಂಬ", "friend" to "ಸ್ನೇಹಿತ", "work" to "ಕೆಲಸ",
                "delivery" to "ವಿತರಣೆ", "spam" to "ಸ್ಪ್ಯಾಮ್", "emergency" to "ತುರ್ತು",
                "appointment" to "ಸಭೆ", "personal" to "ವೈಯಕ್ತಿಕ", "other" to "ಇತರೆ"
            )
            else -> emptyMap()
        }
        return labels[key] ?: key.replaceFirstChar { it.uppercase() }
    }

    companion object {
        private const val TAG = "UNIS-AICallNotification"
        private const val CHANNEL_ID = "unis_local_ai_call_results"
        private const val EMERGENCY_CHANNEL_ID = "unis_local_ai_call_emergency_v1"
    }
}

internal fun formatAICallTimestamp(timestamp: Long): String =
    DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
        .format(Date(timestamp))

package com.unis.assistant

import android.content.Context
import android.speech.tts.TextToSpeech
import android.util.Log
import java.util.Locale

class CallAnnouncementManager(
    context: Context,
    private val onStatus: (String) -> Unit
) : TextToSpeech.OnInitListener {
    private val appContext = context.applicationContext
    private var tts: TextToSpeech? = TextToSpeech(appContext, this)
    private var pendingAnnouncement: Pair<String, String>? = null
    private var initialized = false

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) {
            Log.e(TAG, "TextToSpeech initialization failed with status=$status")
            onStatus("Text-to-speech is unavailable; use the incoming-call notification.")
            return
        }
        initialized = true
        pendingAnnouncement?.let { (caller, languageTag) ->
            pendingAnnouncement = null
            speak(caller, languageTag)
        }
    }

    fun announceIncomingCall(caller: String, languageTag: String) {
        if (!initialized) {
            pendingAnnouncement = caller to languageTag
            return
        }
        speak(caller, languageTag)
    }

    private fun speak(caller: String, languageTag: String) {
        val engine = tts ?: return
        val locale = Locale.forLanguageTag(languageTag)
        val languageStatus = engine.setLanguage(locale)
        if (languageStatus == TextToSpeech.LANG_MISSING_DATA ||
            languageStatus == TextToSpeech.LANG_NOT_SUPPORTED
        ) {
            Log.w(TAG, "Selected TTS language is unavailable: $languageTag")
            onStatus("The selected TTS voice is unavailable; using the device voice.")
            engine.setLanguage(Locale.getDefault())
        }
        val message = announcementText(caller, languageTag)
        val result = engine.speak(message, TextToSpeech.QUEUE_FLUSH, null, "unis-screened-call")
        if (result == TextToSpeech.ERROR) {
            Log.e(TAG, "TextToSpeech rejected the incoming-call announcement")
            onStatus("Text-to-speech could not announce the caller; use the incoming-call notification.")
        } else {
            onStatus("Incoming caller announced. Caller audio and purpose are not available to this service.")
        }
    }

    fun close() {
        pendingAnnouncement = null
        tts?.shutdown()
        tts = null
    }

    private fun announcementText(caller: String, languageTag: String): String {
        val identity = caller.ifBlank { "an unknown number" }
        return when (languageTag) {
            "hi-IN" -> "अज्ञात कॉल। कॉल $identity से है।"
            "te-IN" -> "వచ్చిన కాల్. ఈ కాల్ $identity నుండి."
            "ta-IN" -> "உள்வரும் அழைப்பு. இந்த அழைப்பு $identity இலிருந்து."
            else -> "Incoming call from $identity."
        }
    }

    private companion object {
        const val TAG = "UNIS-CallAnnouncement"
    }
}

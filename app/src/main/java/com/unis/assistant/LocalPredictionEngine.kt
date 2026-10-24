package com.unis.assistant

import java.util.Locale

object LocalPredictionEngine {
    data class Prediction(val prompt: String, val contextMatched: Boolean)

    private val openItPattern = Regex("(?i)^(?:please\\s+)?(?:open|launch|start)\\s+(?:it|that)$")
    private val tomorrowPattern = Regex("(?i)^(?:tomorrow|tomorrow please)$")
    private val reminderPattern = Regex("(?i)\\b(?:remind me|set (?:a )?reminder)\\b")
    private val reminderTimePattern = Regex("(?i)\\b\\d{1,2}(?::\\d{2})?\\s*(?:am|pm)\\b")
    private val openedAppPattern = Regex("(?i)^(?:please\\s+)?(?:open|launch|start)\\s+(.+)$")
    private val youtubeSearchPattern = Regex("(?i)^search\\s+(.+)$")

    fun predict(request: String, previousUserRequest: String?, languageTag: String?): Prediction? {
        val current = request.trim().trimEnd('.', '!', '?')
        val previous = previousUserRequest?.trim()?.trimEnd('.', '!', '?').orEmpty()
        val language = languageTag?.lowercase(Locale.ROOT)?.substringBefore('-')

        if (openItPattern.matches(current)) {
            val app = openedAppPattern.matchEntire(previous)?.groupValues?.get(1)?.trim()
            return if (!app.isNullOrEmpty()) {
                Prediction(localized(language,
                    "Do you mean $app?",
                    "क्या आपका मतलब $app है?",
                    "మీ ఉద్దేశం ${app}నా?",
                    "நீங்கள் $app-ஐக் குறிப்பிடுகிறீர்களா?"), true)
            } else {
                Prediction(localized(language,
                    "Which app should I open?",
                    "मुझे कौन-सा ऐप खोलना चाहिए?",
                    "నేను ఏ యాప్‌ను తెరవాలి?",
                    "எந்த செயலியைத் திறக்க வேண்டும்?"), false)
            }
        }

        if (tomorrowPattern.matches(current)) {
            if (reminderPattern.containsMatchIn(previous)) {
                val time = reminderTimePattern.find(previous)?.value?.trim()
                val detail = time?.let { " at $it" }.orEmpty()
                return Prediction(localized(language,
                    "Do you want to set the same reminder for tomorrow$detail?",
                    "அதே நினைவூட்டலை நாளைக்கு$detail அமைக்கவா?",
                    "అదే రిమైండర్‌ను రేపు$detail పెట్టాలా?",
                    "அதே நினைவூட்டலை நாளைக்கு$detail அமைக்கவா?"), true)
            }
            return Prediction(localized(language,
                "Which task or reminder do you mean?",
                "మీరు ఏ పని లేదా రిమైండర్‌ను సూచిస్తున్నారు?",
                "మీరు ఏ పని లేదా రిమైండర్‌ను సూచిస్తున్నారు?",
                "எந்தப் பணி அல்லது நினைவூட்டலைக் குறிப்பிடுகிறீர்கள்?"), false)
        }

        val search = youtubeSearchPattern.matchEntire(current)
        if (search != null && previous.equals("open youtube", ignoreCase = true)) {
            val query = search.groupValues[1].trim()
            if (query.isNotEmpty()) {
                return Prediction(localized(language,
                    "Do you want to search YouTube for $query?",
                    "क्या आप YouTube पर $query खोजना चाहते हैं?",
                    "YouTubeలో $query వెతకాలా?",
                    "YouTube-இல் $query தேட வேண்டுமா?"), true)
            }
        }

        return null
    }

    private fun localized(language: String?, english: String, hindi: String, telugu: String, tamil: String): String =
        when (language) {
            "hi" -> hindi
            "te" -> telugu
            "ta" -> tamil
            else -> english
        }
}
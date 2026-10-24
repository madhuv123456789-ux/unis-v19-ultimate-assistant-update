package com.unis.assistant

import java.util.Locale

object LocalContentEngine {
    private val summaryPrefix = Regex("(?is)^(?:summarize(?: this short text)?|summary of)\\s*:?\\s*(.+)$")
    private val uppercasePrefix = Regex("(?is)^(?:uppercase|make uppercase|convert to uppercase)\\s*:?\\s*(.+)$")
    private val uppercaseSuffix = Regex("(?is)^make\\s+(.+?)\\s+uppercase$")
    private val lowercasePrefix = Regex("(?is)^(?:lowercase|make lowercase|convert to lowercase)\\s*:?\\s*(.+)$")
    private val lowercaseSuffix = Regex("(?is)^make\\s+(.+?)\\s+lowercase$")
    private val reversePrefix = Regex("(?is)^reverse(?: this text)?\\s*:?\\s*(.+)$")
    private val wordCountPrefix = Regex("(?is)^(?:count words in|word count of)\\s+(.+)$")

    fun canHandle(request: String): Boolean = generate(request, "en-US") != null

    fun isExtractiveSummaryRequest(request: String): Boolean = summaryPrefix.matches(request.trim())

    fun generate(request: String, languageTag: String?): String? {
        val text = request.trim().replace(Regex("\\s+"), " ")
        if (text.isEmpty() || text.length > MAX_REQUEST_LENGTH) return null
        val normalized = text.trimEnd('.', '!', '?').lowercase(Locale.ROOT)
        val language = languageTag?.lowercase(Locale.ROOT)?.substringBefore('-')

        when (normalized) {
            "hello", "hi", "hey", "give me a short greeting", "write a short greeting" ->
                return localized(language,
                    "Hello! How can I help you?",
                    "नमस्ते! मैं आपकी कैसे मदद कर सकता हूँ?",
                    "హలో! నేను మీకు ఎలా సహాయం చేయగలను?",
                    "வணக்கம்! நான் உங்களுக்கு எப்படி உதவலாம்?")
            "thanks", "thank you" ->
                return localized(language,
                    "You're welcome. Happy to help.",
                    "आपका स्वागत है। मदद करके खुशी हुई।",
                    "స్వాగతం. సహాయం చేయడం ఆనందంగా ఉంది.",
                    "நன்றி. உதவுவதில் மகிழ்ச்சி.")
            "give me a short reply to thank someone", "write a short thank-you reply" ->
                return localized(language,
                    "Thank you, I really appreciate it.",
                    "धन्यवाद, मैं इसकी सचमुच सराहना करता हूँ।",
                    "ధన్యవాదాలు, నేను దీన్ని నిజంగా అభినందిస్తున్నాను.",
                    "நன்றி, இதை நான் மிகவும் மதிக்கிறேன்.")
            "give me a short reminder", "write a short reminder" ->
                return localized(language,
                    "Reminder: Please complete your task today.",
                    "याद दिलाना: कृपया आज अपना काम पूरा करें।",
                    "రిమైండర్: దయచేసి ఈరోజు మీ పనిని పూర్తి చేయండి.",
                    "நினைவூட்டல்: இன்றே உங்கள் பணியை முடிக்கவும்.")
            "how are you", "how are you doing" ->
                return localized(language,
                    "I'm here and ready to help.",
                    "मैं यहाँ हूँ और मदद के लिए तैयार हूँ।",
                    "నేను ఇక్కడ ఉన్నాను, సహాయం చేయడానికి సిద్ధంగా ఉన్నాను.",
                    "நான் இங்கே உதவத் தயாராக இருக்கிறேன்.")
        }

        extract(uppercasePrefix, text)?.let { return it.uppercase(Locale.ROOT) }
        extract(uppercaseSuffix, text)?.let { return it.uppercase(Locale.ROOT) }
        extract(lowercasePrefix, text)?.let { return it.lowercase(Locale.ROOT) }
        extract(lowercaseSuffix, text)?.let { return it.lowercase(Locale.ROOT) }
        extract(reversePrefix, text)?.let { return it.reversed() }
        extract(wordCountPrefix, text)?.let { content ->
            val count = content.trim().split(Regex("\\s+")).count { it.isNotEmpty() }
            return localized(language, "$count words.", "$count शब्द।", "$count పదాలు.", "$count சொற்கள்.")
        }

        val summary = extract(summaryPrefix, text) ?: return null
        if (summary.length > MAX_SUMMARY_LENGTH) return null
        val firstSentences = Regex("(?<=[.!?])\\s+")
            .split(summary.trim().trim('"', '\''))
            .take(MAX_SUMMARY_SENTENCES)
            .joinToString(" ")
            .trim()
        if (firstSentences.isEmpty()) return null
        return if (firstSentences.length <= MAX_SUMMARY_OUTPUT_LENGTH) firstSentences
        else firstSentences.take(MAX_SUMMARY_OUTPUT_LENGTH).substringBeforeLast(' ').ifEmpty {
            firstSentences.take(MAX_SUMMARY_OUTPUT_LENGTH)
        }
    }

    private fun extract(pattern: Regex, text: String): String? =
        pattern.matchEntire(text)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }

    private fun localized(language: String?, english: String, hindi: String, telugu: String, tamil: String): String =
        when (language) {
            "hi" -> hindi
            "te" -> telugu
            "ta" -> tamil
            else -> english
        }

    private const val MAX_REQUEST_LENGTH = 1800
    private const val MAX_SUMMARY_LENGTH = 1200
    private const val MAX_SUMMARY_OUTPUT_LENGTH = 280
    private const val MAX_SUMMARY_SENTENCES = 2
}
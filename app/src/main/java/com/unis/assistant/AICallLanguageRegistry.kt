package com.unis.assistant

import java.util.Locale

enum class AICallLanguage(
    val tag: String,
    val label: String
) {
    ENGLISH("en-US", "English"),
    HINDI("hi-IN", "Hindi"),
    TELUGU("te-IN", "Telugu"),
    TAMIL("ta-IN", "Tamil"),
    MALAYALAM("ml-IN", "Malayalam"),
    KANNADA("kn-IN", "Kannada")
}

internal object AICallLanguageRegistry {
    val tags: List<String> = AICallLanguage.entries.map(AICallLanguage::tag)

    fun normalize(tag: String?): String? {
        if (tag.isNullOrBlank()) return null
        val locale = Locale.forLanguageTag(tag)
        return AICallLanguage.entries.firstOrNull {
            it.tag.equals(tag, ignoreCase = true) ||
                it.tag.substringBefore('-').equals(locale.language, ignoreCase = true)
        }?.tag
    }

    fun fromSpeechResult(tag: String?, confidence: Int): String? {
        if (confidence < MIN_DETECTION_CONFIDENCE) return null
        return normalize(tag)
    }

    private const val MIN_DETECTION_CONFIDENCE = 2
}

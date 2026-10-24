package com.unis.assistant

object RecognitionLanguagePolicy {
    const val RECOGNITION_LANGUAGE_PREFERENCE = "voice_recognition_language"
    const val DEFAULT_RECOGNITION_LANGUAGE_TAG = "auto"

    private const val MIN_CONFIDENT_DETECTION_LEVEL = 2

    @JvmStatic
    fun detectedLanguageTag(languageTag: String?, confidenceLevel: Int): String? {
        if (confidenceLevel < MIN_CONFIDENT_DETECTION_LEVEL) return null
        val language = languageTag
            ?.trim()
            ?.replace('_', '-')
            ?.substringBefore('-')
            ?.lowercase()
            ?: return null
        return when (language) {
            "en" -> "en-US"
            "hi" -> "hi-IN"
            "ta" -> "ta-IN"
            "te" -> "te-IN"
            else -> null
        }
    }

    @JvmStatic
    fun resolveLanguageTag(selectedLanguageTag: String?): String {
        val selected = selectedLanguageTag?.trim().orEmpty()
        return if (selected.isBlank() || selected.equals("auto", ignoreCase = true)) "auto" else selected
    }

    @JvmStatic
    fun shouldConstrainRecognitionLanguage(selectedLanguageTag: String?): Boolean =
        selectedLanguageTag?.trim()?.let { it.isNotEmpty() && !it.equals("auto", ignoreCase = true) } == true

    @JvmStatic
    fun shouldUseAutomaticDetection(
        selectedLanguageTag: String?,
        languageDetectionSupported: Boolean
    ): Boolean {
        return selectedLanguageTag?.trim().equals("auto", ignoreCase = true) &&
            languageDetectionSupported
    }
}
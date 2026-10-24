package com.unis.assistant

object AssistantResponseLanguagePolicy {
    private val responseLanguageRequest = Regex(
        """\b(?:reply|respond|answer|speak|talk|write|continue)\b.{0,60}\b(?:in|using)\s+(english|telugu|tamil|hindi)\b|\b(?:use|switch to)\s+(english|telugu|tamil|hindi)\b""",
        RegexOption.IGNORE_CASE
    )

    @JvmStatic
    fun requestedResponseLanguageTag(request: String?): String? {
        val match = responseLanguageRequest.find(request.orEmpty()) ?: return null
        return when ((match.groupValues[1].ifBlank { match.groupValues[2] }).lowercase()) {
            "english" -> "en-US"
            "telugu" -> "te-IN"
            "tamil" -> "ta-IN"
            "hindi" -> "hi-IN"
            else -> null
        }
    }

    @JvmStatic
    fun resolve(request: String?, preferredLanguageTag: String?): String =
        resolve(request, preferredLanguageTag, null)

    @JvmStatic
    fun resolve(
        request: String?,
        preferredLanguageTag: String?,
        detectedLanguageTag: String?
    ): String {
        val text = request.orEmpty()
        requestedResponseLanguageTag(text)?.let { return it }
        RecognitionLanguagePolicy.detectedLanguageTag(detectedLanguageTag, 2)?.let { return it }
        if (text.any { it.code in 0x0C00..0x0C7F }) return "te-IN"
        if (text.any { it.code in 0x0900..0x097F }) return "hi-IN"
        if (text.any { it.code in 0x0B80..0x0BFF }) return "ta-IN"
        return preferredLanguageTag?.trim()?.takeIf {
            it.isNotEmpty() && !it.equals("auto", ignoreCase = true)
        } ?: "en-US"
    }
}
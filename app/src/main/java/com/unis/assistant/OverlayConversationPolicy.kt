package com.unis.assistant

import java.util.Locale

internal object OverlayConversationPolicy {
    private val actionPattern = Regex(
        "^(?:(?:please|can you|could you|would you|will you)\\s+)*(?:open|launch|play|pause|resume|continue|stop|skip|next|previous|set|call|dial|send|text|message|search|find|navigate|remind|turn on|turn off|increase|decrease|వెతుకు|తెరువు|ప్లే చేయి|పాటలు పెట్టు|కాల్ చేయి|పంపు|చూపించు|ప్రారంభించు|खोलो|चलाओ|भेजो)\\b"
    )
    private val questionPattern = Regex(
        ".*\\b(what|why|when|where|who|whom|which|how|is|are|do|does|did|can|could|would|will)\\b.*"
    )
    private val identityQuestionPattern = Regex(
        "^(?:who\\s+(?:are|r)\\s+(?:you|u)|what\\s+is\\s+your\\s+name|what'?s\\s+your\\s+name|నువ్వు\\s+ఎవరు|నీ\\s+పేరు\\s+ఏమిటి|आप\\s+कौन\\s+हैं|तुम\\s+कौन\\s+हो|நீங்கள்\\s+யார்|நீ\\s+யார்)[.!? ]*$"
    )
    private val assistantStopCommandPattern = Regex(
        "^(?:(?:please|kindly)\\s+)?(?:(?:you\\s+can|you\\s+may|could\\s+you|would\\s+you)\\s+)?" +
            "(?:leave(?:\\s+now)?|go(?:\\s+(?:now|back|home|to\\s+home))?|go\\s+back\\s+to\\s+avatar|" +
            "return\\s+to\\s+avatar|switch\\s+to\\s+avatar|avatar\\s+mode|" +
            "hide(?:\\s+(?:now|yourself|the\\s+overlay))?|" +
            "stop(?:\\s+(?:now|it|listening|the\\s+assistant|(?:the\\s+)?(?:live(?:\\s+(?:mode|conversation))?|conversation)))?|" +
            "end\\s+(?:the\\s+)?(?:live(?:\\s+(?:mode|conversation))?|conversation)|" +
            "close\\s+(?:yourself|the\\s+assistant|the\\s+overlay)|" +
            "dismiss\\s+(?:yourself|the\\s+assistant|the\\s+overlay)|" +
            "లైవ్\\s*(?:మోడ్\\s*)?ఆపు|ఆపు|ఆపండి|అవతార్\\s+మోడ్\\s+కి\\s+వెళ్ళు|" +
            "लाइव\\s*(?:मोड\\s*)?बंद\\s+करो|वापस\\s+अवतार\\s+मोड\\s+पर\\s+जाओ|" +
            "நேரலை(?:\\s+பயன்முறையை)?\\s+நிறுத்து|அவதார்\\s+பயன்முறைக்கு\\s+திரும்பு)[.!? ]*$"
    )

    fun isIdentityQuestion(command: String): Boolean =
        identityQuestionPattern.matches(command.trim().lowercase(Locale.ROOT))

    fun isAssistantStopCommand(command: String): Boolean {
        val normalized = command.lowercase(Locale.ROOT)
            .replace(Regex("[^\\p{L}\\p{N}\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        return assistantStopCommandPattern.matches(normalized)
    }

    fun selectRecognizedCommand(
        candidates: List<String>?,
        confidenceScores: FloatArray?,
        partialResult: String?
    ): String {
        val usableCandidates = candidates.orEmpty()
            .mapIndexedNotNull { index, candidate ->
                candidate.trim().takeIf { it.isNotEmpty() }?.let { index to it }
            }
        if (usableCandidates.isEmpty()) return partialResult?.trim().orEmpty()

        val bestScoredCandidate = confidenceScores?.let { scores ->
            usableCandidates
                .filter { (index, _) ->
                    scores.getOrNull(index)?.let { it.isFinite() && it >= 0f } == true
                }
                .maxByOrNull { (index, _) -> scores[index] }
        }

        return (bestScoredCandidate ?: usableCandidates.first()).second
    }

    fun shouldCloseOverlayAfterNoInput(
        sessionActive: Boolean,
        commandListening: Boolean,
        recognizerReady: Boolean,
        incomingCallActive: Boolean
    ): Boolean = sessionActive &&
        commandListening &&
        recognizerReady &&
        !incomingCallActive

    fun shouldStartOverlayRecognition(appLiveConversationModeActive: Boolean): Boolean =
        !appLiveConversationModeActive

    fun shouldContinueAfterResponse(command: String): Boolean {
        val normalized = command.trim().lowercase(Locale.ROOT)
        if (normalized.isEmpty() || actionPattern.containsMatchIn(normalized)) return false

        return normalized.matches(Regex("^(hi|hello|hey|హలో|నమస్కారం|नमस्ते|வணக்கம்)[.!? ]*$")) ||
            normalized.contains("?") ||
            questionPattern.matches(normalized) ||
            normalized.contains(Regex("ఎలా|ఎవరు|ఏమిటి|ఏమి|ఎప్పుడు|ఎక్కడ|ఎందుకు|ఉన్నావు")) ||
            normalized.contains(Regex("कैसे|कौन|क्या|कब|कहाँ|क्यों")) ||
            normalized.contains(Regex("எப்படி|யார்|என்ன|எப்போது|எங்கே|ஏன்"))
    }
}

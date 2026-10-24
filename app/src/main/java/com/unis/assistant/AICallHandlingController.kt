package com.unis.assistant

import java.util.Locale

internal class AICallHandlingController(
    private val peerId: String,
    languageTag: String,
    private val assistantName: String = "UNIS",
    private val ownerName: String = "",
    private val shareOwnerName: Boolean = false,
    private val discloseAiAssistance: Boolean = false,
    private val classifyPurpose: (String) -> CallerIntentClassifier.Purpose = {
        CallerIntentClassifier.classify(it)
    },
    private val clock: () -> Long = System::currentTimeMillis
) {
    private var languageTag = AICallLanguageRegistry.normalize(languageTag) ?: "en-US"

    enum class State {
        IDLE,
        RINGING,
        ANSWERING,
        GREETING,
        LISTENING,
        THINKING,
        SPEAKING,
        TAKING_MESSAGE,
        NOTIFYING,
        ENDED
    }

    data class Completion(
        val entry: AICallHistoryEntry,
        val callerResponse: String
    )

    sealed interface Outcome {
        data class Prompt(val text: String) : Outcome
        data class Completed(val completion: Completion) : Outcome
        data class Emergency(val entry: AICallHistoryEntry, val prompt: String) : Outcome
        data class AdviceEscalation(val entry: AICallHistoryEntry, val prompt: String) : Outcome
    }

    var state: State = State.IDLE
        private set
    private var callerName = ""
    private var purposeResponse = ""
    private var followUpResponse = ""
    private var followUpAsked = false
    private var silentTurns = 0
    private var emergencyReported = false
    private var adviceEscalationReported = false

    fun begin(): Outcome.Prompt {
        state = State.GREETING
        return Outcome.Prompt(questionWho())
    }

    fun updateLanguage(languageTag: String) {
        this.languageTag = AICallLanguageRegistry.normalize(languageTag) ?: return
    }

    fun onTranscript(text: String): Outcome {
        val response = text.trim().take(MAX_RESPONSE_LENGTH)
        if (state == State.ENDED) return Outcome.Prompt("")
        if (response.isBlank()) return onUnrecognized()
        if (EmergencyHandlingPolicy.isPossibleEmergency(response)) {
            if (emergencyReported) return Outcome.Prompt("")
            emergencyReported = true
            silentTurns = 0
            purposeResponse = response
            state = State.NOTIFYING
            return Outcome.Emergency(
                emergencyEntry(),
                EmergencyHandlingPolicy.callerPrompt(languageTag)
            )
        }
        if (EmergencyHandlingPolicy.isRegulatedAdviceRequest(response)) {
            if (adviceEscalationReported) return Outcome.Prompt("")
            adviceEscalationReported = true
            purposeResponse = response
            state = State.NOTIFYING
            return Outcome.AdviceEscalation(
                adviceEntry(response),
                EmergencyHandlingPolicy.adviceResponse(languageTag)
            )
        }
        if (state == State.NOTIFYING) return Outcome.Prompt("")
        silentTurns = 0
        if (state == State.TAKING_MESSAGE) {
            followUpResponse = response
            return complete(response)
        }
        state = State.THINKING
        if (asksAssistantIdentity(response)) {
            state = State.SPEAKING
            return Outcome.Prompt(identityReply())
        }
        if (callerName.isBlank()) {
            callerName = response
            state = State.SPEAKING
            return Outcome.Prompt(questionWhy())
        }
        if (purposeResponse.isBlank()) {
            purposeResponse = response
            if (classifyPurpose(response) == CallerIntentClassifier.Purpose.OTHER && !followUpAsked) {
                followUpAsked = true
                state = State.SPEAKING
                return Outcome.Prompt(followUpQuestion())
            }
            return complete(response)
        }
        if (followUpAsked && followUpResponse.isBlank()) {
            followUpResponse = response
            return complete(response)
        }
        state = State.LISTENING
        return Outcome.Prompt("")
    }

    fun onUnrecognized(): Outcome {
        if (state == State.ENDED || state == State.NOTIFYING) return Outcome.Prompt("")
        if (state == State.TAKING_MESSAGE) return complete("")
        silentTurns++
        if (silentTurns <= AICallRecognitionPolicy.MAX_REPROMPTS) {
            state = State.SPEAKING
            return Outcome.Prompt(repeatQuestion())
        }
        state = State.TAKING_MESSAGE
        return Outcome.Prompt(messagePrompt())
    }

    fun markNotifying() {
        if (state != State.ENDED) state = State.NOTIFYING
    }

    fun end() {
        state = State.ENDED
    }

    private fun complete(lastResponse: String): Outcome.Completed {
        state = State.NOTIFYING
        val combinedPurpose = listOf(purposeResponse, followUpResponse)
            .filter(String::isNotBlank)
            .joinToString(" ")
        val purpose = classifyPurpose(combinedPurpose)
        val transcript = listOf(
            callerName.takeIf(String::isNotBlank)?.let { "Name: $it" },
            purposeResponse.takeIf(String::isNotBlank)?.let { "Reason: $it" },
            followUpResponse.takeIf(String::isNotBlank)?.let { "Follow-up: $it" },
            if (callerName.isBlank()) "Name: no response" else null,
            if (purposeResponse.isBlank()) "Reason: no response" else null
        ).filterNotNull().joinToString("\n")
        val entry = AICallHistoryEntry(
            peerId = peerId,
            callerName = callerName.ifBlank { peerId },
            timestamp = clock(),
            purpose = purpose,
            transcript = transcript,
            ownerAction = "Summary saved locally"
        )
        return Outcome.Completed(Completion(entry, lastResponse))
    }

    private fun emergencyEntry(): AICallHistoryEntry =
        AICallHistoryEntry(
            peerId = peerId,
            callerName = callerName.ifBlank { peerId },
            timestamp = clock(),
            purpose = CallerIntentClassifier.Purpose.EMERGENCY,
            transcript = listOfNotNull(
                callerName.takeIf(String::isNotBlank)?.let { "Name: $it" },
                "Emergency statement: ${purposeResponse.take(MAX_RESPONSE_LENGTH)}"
            ).joinToString("\n"),
            ownerAction = "High-priority emergency alert sent"
        )

    private fun adviceEntry(statement: String): AICallHistoryEntry =
        AICallHistoryEntry(
            peerId = peerId,
            callerName = callerName.ifBlank { peerId },
            timestamp = clock(),
            purpose = classifyPurpose(statement),
            transcript = listOfNotNull(
                callerName.takeIf(String::isNotBlank)?.let { "Name: $it" },
                "Advice request: ${statement.take(MAX_RESPONSE_LENGTH)}"
            ).joinToString("\n"),
            ownerAction = "High-priority advice request alert sent"
        )

    private fun questionWho(): String {
        val disclosure = if (discloseAiAssistance) when (language()) {
            "hi" -> "इस कॉल में स्क्रीनिंग के लिए AI सहायक मदद कर सकता है। "
            "te" -> "ఈ కాల్ స్క్రీనింగ్ కోసం AI సహాయకుడు సహాయం చేయవచ్చు. "
            "ta" -> "இந்த அழைப்பைத் திரையிட AI உதவியாளர் உதவலாம். "
            "ml" -> "ഈ കോൾ പരിശോധിക്കാൻ AI സഹായി സഹായിച്ചേക്കാം. "
            "kn" -> "ಈ ಕರೆಯನ್ನು ಪರಿಶೀಲಿಸಲು AI ಸಹಾಯಕ ಸಹಾಯ ಮಾಡಬಹುದು. "
            else -> "This call may be assisted by an AI assistant for screening purposes. "
        } else ""
        return disclosure + when (language()) {
            "hi" -> "नमस्ते, मैं $assistantName, आपका निजी AI सहायक${ownerIntroduction()} हूँ। आप कौन बोल रहे हैं?"
            "te" -> "నమస్కారం, నేను $assistantName, మీ వ్యక్తిగత AI సహాయకుడిని${ownerIntroduction()}। మీరు ఎవరు?"
            "ta" -> "வணக்கம், நான் $assistantName, உங்கள் தனிப்பட்ட AI உதவியாளர்${ownerIntroduction()}. நீங்கள் யார்?"
            "ml" -> "നമസ്കാരം, ഞാൻ $assistantName, നിങ്ങളുടെ സ്വകാര്യ AI സഹായി${ownerIntroduction()}. നിങ്ങൾ ആരാണ്?"
            "kn" -> "ನಮಸ್ಕಾರ, ನಾನು $assistantName, ನಿಮ್ಮ ವೈಯಕ್ತಿಕ AI ಸಹಾಯಕ${ownerIntroduction()}. ನೀವು ಯಾರು?"
            else -> "Hello, I am $assistantName, the personal AI assistant${ownerIntroduction()}. Who are you?"
        }
    }

    private fun questionWhy(): String = when (language()) {
        "hi" -> "धन्यवाद। आप किस कारण से कॉल कर रहे हैं?"
        "te" -> "ధన్యవాదాలు. మీరు ఎందుకు కాల్ చేస్తున్నారు?"
        "ta" -> "நன்றி. நீங்கள் ஏன் அழைக்கிறீர்கள்?"
        "ml" -> "നന്ദി. നിങ്ങൾ എന്തിനാണ് വിളിക്കുന്നത്?"
        "kn" -> "ಧನ್ಯವಾದಗಳು. ನೀವು ಯಾಕೆ ಕರೆ ಮಾಡುತ್ತಿದ್ದೀರಿ?"
        else -> "Thank you. Why are you calling?"
    }

    private fun followUpQuestion(): String = when (language()) {
        "hi" -> "मुझे कारण स्पष्ट नहीं हुआ। कृपया संक्षेप में बताएं कि आप क्यों कॉल कर रहे हैं।"
        "te" -> "కారణం స్పష్టంగా అర్థం కాలేదు. మీరు ఎందుకు కాల్ చేస్తున్నారో క్లుప్తంగా చెప్పగలరా?"
        "ta" -> "அழைப்புக்கான காரணம் தெளிவாகவில்லை. ஏன் அழைக்கிறீர்கள் என்பதைச் சுருக்கமாகச் சொல்ல முடியுமா?"
        "ml" -> "വിളിക്കാനുള്ള കാരണം മനസ്സിലായില്ല. ചുരുക്കത്തിൽ പറയാമോ?"
        "kn" -> "ಕರೆ ಮಾಡುವ ಕಾರಣ ಅರ್ಥವಾಗಲಿಲ್ಲ. ದಯವಿಟ್ಟು ಸಂಕ್ಷಿಪ್ತವಾಗಿ ಹೇಳಬಹುದೇ?"
        else -> "I did not understand the reason. Could you explain briefly why you are calling?"
    }

    private fun repeatQuestion(): String = when {
        callerName.isBlank() -> when (language()) {
            "hi" -> "मुझे सुनाई नहीं दिया। आप कौन बोल रहे हैं?"
            "te" -> "నాకు వినిపించలేదు. మీరు ఎవరు?"
            "ta" -> "எனக்குச் சரியாகக் கேட்கவில்லை. நீங்கள் யார்?"
            "ml" -> "എനിക്ക് മനസ്സിലായില്ല. നിങ്ങൾ ആരാണ്?"
            "kn" -> "ನನಗೆ ಕೇಳಿಸಲಿಲ್ಲ. ನೀವು ಯಾರು?"
            else -> "I did not catch that. Who are you?"
        }
        purposeResponse.isBlank() -> when (language()) {
            "hi" -> "मुझे सुनाई नहीं दिया। आप किस कारण से कॉल कर रहे हैं?"
            "te" -> "నాకు వినిపించలేదు. మీరు ఎందుకు కాల్ చేస్తున్నారు?"
            "ta" -> "எனக்குச் சரியாகக் கேட்கவில்லை. ஏன் அழைக்கிறீர்கள்?"
            "ml" -> "എനിക്ക് കേട്ടില്ല. നിങ്ങൾ എന്തിനാണ് വിളിക്കുന്നത്?"
            "kn" -> "ನನಗೆ ಕೇಳಿಸಲಿಲ್ಲ. ನೀವು ಯಾಕೆ ಕರೆ ಮಾಡುತ್ತಿದ್ದೀರಿ?"
            else -> "I did not catch that. Why are you calling?"
        }
        else -> followUpQuestion()
    }

    private fun messagePrompt(): String = when (language()) {
        "hi" -> "मुझे आपकी बात स्पष्ट सुनाई नहीं दी। कृपया मालिक के लिए एक छोटा संदेश बोलें।"
        "te" -> "మీ మాట స్పష్టంగా వినిపించలేదు. దయచేసి యజమాని కోసం చిన్న సందేశం చెప్పండి."
        "ta" -> "உங்கள் பேச்சு தெளிவாகக் கேட்கவில்லை. உரிமையாளருக்காக ஒரு சுருக்கமான செய்தியைச் சொல்லுங்கள்."
        "ml" -> "നിങ്ങളുടെ വാക്കുകൾ വ്യക്തമായി കേട്ടില്ല. ഉടമയ്ക്കായി ഒരു ചെറിയ സന്ദേശം പറയൂ."
        "kn" -> "ನಿಮ್ಮ ಮಾತು ಸ್ಪಷ್ಟವಾಗಿ ಕೇಳಿಸಲಿಲ್ಲ. ದಯವಿಟ್ಟು ಮಾಲೀಕರಿಗಾಗಿ ಒಂದು ಚಿಕ್ಕ ಸಂದೇಶ ಹೇಳಿ."
        else -> "I am having trouble hearing you. Please say a short message for the owner."
    }

    private fun identityReply(): String {
        val identity = when (language()) {
            "hi" -> "मैं $assistantName हूँ, आपका निजी AI सहायक"
            "te" -> "నేను $assistantName, మీ వ్యక్తిగత AI సహాయకుడిని"
            "ta" -> "நான் $assistantName, உங்கள் தனிப்பட்ட AI உதவியாளர்"
            "ml" -> "ഞാൻ $assistantName, നിങ്ങളുടെ സ്വകാര്യ AI സഹായി"
            "kn" -> "ನಾನು $assistantName, ನಿಮ್ಮ ವೈಯಕ್ತಿಕ AI ಸಹಾಯಕ"
            else -> "I am $assistantName, the personal AI assistant"
        }
        return "$identity${ownerIntroduction()}. ${repeatQuestion()}"
    }

    private fun ownerIntroduction(): String {
        if (!shareOwnerName || ownerName.isBlank()) return ""
        return when (language()) {
            "hi" -> ", ${ownerName} जी के"
            "te" -> ", $ownerName గారి"
            "ta" -> ", $ownerName அவர்களின்"
            "ml" -> ", $ownerName എന്ന വ്യക്തിയുടെ"
            "kn" -> ", $ownerName ಅವರ"
            else -> " for $ownerName"
        }
    }

    private fun asksAssistantIdentity(text: String): Boolean {
        val normalized = text.lowercase(Locale.ROOT)
        return listOf(
            "who are you", "what is your name", "who is this",
            "आप कौन", "आपका नाम", "మీరు ఎవరు", "మీ పేరు",
            "நீங்கள் யார்", "உங்கள் பெயர்", "നിങ്ങൾ ആരാണ്", "നിങ്ങളുടെ പേര്",
            "ನೀವು ಯಾರು", "ನಿಮ್ಮ ಹೆಸರು"
        ).any(normalized::contains)
    }

    private fun language(): String = Locale.forLanguageTag(languageTag).language

    private companion object {
        const val MAX_RESPONSE_LENGTH = 500
    }
}

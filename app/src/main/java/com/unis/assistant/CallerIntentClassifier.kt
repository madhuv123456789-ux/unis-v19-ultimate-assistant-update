package com.unis.assistant

import java.util.Locale

fun interface LocalCallerIntentModel {
    fun classify(transcript: String): String?
}

object CallerIntentClassifier {
    enum class Purpose {
        EMERGENCY,
        FAMILY,
        FRIEND,
        APPOINTMENT,
        DELIVERY,
        WORK,
        SPAM,
        PERSONAL,
        OTHER
    }

    private val rules = listOf(
        Purpose.EMERGENCY to Regex(
            "\\b(emergency|urgent|ambulance|help immediately)\\b|అత్యవసర|అంబులెన్స్|அவசர|அவசரம்|ஆம்புலன்ஸ்|आपातकाल|एम्बுலेंस",
            RegexOption.IGNORE_CASE
        ),
        Purpose.SPAM to Regex(
            "\\b(spam|scam|fraud|telemarketing|sales call|robocall)\\b|మోసం|స్పామ్|ஏமாற்று|ஸ்பேம்|धोखा|स्पैम",
            RegexOption.IGNORE_CASE
        ),
        Purpose.DELIVERY to Regex(
            "\\b(delivery|package|parcel|courier|order)\\b|డెలివరీ|పార్సెల్|కూరియర్|விநியோகம்|பார்சல்|கூரియర్|डिलीवरी|पार्सल|कूरियर",
            RegexOption.IGNORE_CASE
        ),
        Purpose.APPOINTMENT to Regex(
            "\\b(appointment|meeting|booking|schedule|reservation)\\b|అపాయింట్‌మెంట్|సమావేశం|నియామకం|சந்திப்பு|கூட்டம்|नियुक्ति|बैठक",
            RegexOption.IGNORE_CASE
        ),
        Purpose.WORK to Regex(
            "\\b(work|office|business|project|client|job)\\b|పని|కార్యాలయం|వ్యాపారం|வேலை|அலுவலகம்|வணிகம்|काम|कार्यालय|व्यापार",
            RegexOption.IGNORE_CASE
        ),
        Purpose.FAMILY to Regex(
            "\\b(family|mother|father|sister|brother|wife|husband|relative)\\b|కుటుంబం|అమ్మ|నాన్న|సోదరి|సోదరుడు|குடும்பம்|அம்மா|அப்பா|சகோதரி|குடும்ப|परिवार|माँ|पिता|बहन|भाई",
            RegexOption.IGNORE_CASE
        ),
        Purpose.FRIEND to Regex(
            "\\b(friend|buddy|pal)\\b|స్నేహితుడు|స్నేహితురాలు|நண்பர்|நண்பி|दोस्त|मित्र",
            RegexOption.IGNORE_CASE
        ),
        Purpose.PERSONAL to Regex(
            "\\b(personal|relative)\\b|వ్యక్తిగత|தனிப்பட்ட|निजी",
            RegexOption.IGNORE_CASE
        )
    )
    private val malayalamKannadaRules = listOf(
        Purpose.EMERGENCY to Regex("അടിയന്തര|ತುರ್ತು", RegexOption.IGNORE_CASE),
        Purpose.SPAM to Regex("തട്ടിപ്പ്|സ്പാം|ಮೋಸ|ಸ್ಪ್ಯಾಮ್", RegexOption.IGNORE_CASE),
        Purpose.DELIVERY to Regex("വിതരണം|പാഴ്സൽ|കൊറിയർ|ವಿತರಣೆ|ಪಾರ್ಸೆಲ್|ಕೂರಿಯರ್", RegexOption.IGNORE_CASE),
        Purpose.APPOINTMENT to Regex("കൂടിക്കാഴ്ച|യോഗം|ಅಪಾಯಿಂಟ്മೆಂಟ್|ಸಭೆ|ಭೇಟಿ|ನೇಮಕಾತಿ", RegexOption.IGNORE_CASE),
        Purpose.WORK to Regex("ജോലി|ഓഫീസ്|വ്യാപാരം|ಕೆಲಸ|ಕಚೇರಿ|ವ್ಯಾಪಾರ", RegexOption.IGNORE_CASE),
        Purpose.FAMILY to Regex("കുടുംബം|അമ്മ|അച്ഛൻ|സഹോദരി|ಸಹೋದರ|ಕುಟುಂಬ|ತಂದೆ", RegexOption.IGNORE_CASE),
        Purpose.FRIEND to Regex("സുഹൃത്ത്|സുഹൃത്തേ|ಗೆಳೆಯ|ಸ್ನೇಹಿತ|ಗೆಳೆಯ", RegexOption.IGNORE_CASE),
        Purpose.PERSONAL to Regex("വ്യക്തിപരമായ|ವೈಯಕ್ತಿಕ", RegexOption.IGNORE_CASE)
    )

    fun classify(transcript: String, localModel: LocalCallerIntentModel? = null): Purpose {
        val normalized = transcript.lowercase(Locale.ROOT)
            .replace(Regex("[^\\p{L}\\p{M}\\p{N}\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (normalized.isEmpty()) return Purpose.OTHER
        if (EmergencyHandlingPolicy.isPossibleEmergency(normalized)) return Purpose.EMERGENCY
        (rules + malayalamKannadaRules).firstOrNull { (_, pattern) -> pattern.containsMatchIn(normalized) }?.let {
            return it.first
        }
        return localModel?.classify(normalized)
            ?.let { candidate ->
                Purpose.entries.firstOrNull { it.name.equals(candidate, ignoreCase = true) }
            }
            ?: Purpose.OTHER
    }
}

internal object CallScreeningDecisionPolicy {
    enum class Decision { ALLOW, BLOCK }

    fun decide(
        enabled: Boolean,
        screeningRoleHeld: Boolean,
        number: String?,
        allowList: Set<String>,
        blockList: Set<String>
    ): Decision {
        if (!enabled || !screeningRoleHeld) return Decision.ALLOW
        val normalizedNumber = normalizePhoneNumber(number)
        if (normalizedNumber.isEmpty()) return Decision.ALLOW
        val normalizedAllowList = allowList.mapNotNull(::normalizePhoneNumber).toSet()
        val normalizedBlockList = blockList.mapNotNull(::normalizePhoneNumber).toSet()
        if (normalizedNumber in normalizedBlockList) return Decision.BLOCK
        if (normalizedNumber in normalizedAllowList) return Decision.ALLOW
        return Decision.ALLOW
    }

    private fun normalizePhoneNumber(value: String?): String =
        value.orEmpty().filter { it.isDigit() || it == '+' }
}

internal class CallScreeningRespondOnce(
    private val respond: (CallScreeningDecisionPolicy.Decision) -> Unit
) {
    private var responded = false

    @Synchronized
    fun send(decision: CallScreeningDecisionPolicy.Decision): Boolean {
        if (responded) return false
        responded = true
        respond(decision)
        return true
    }
}

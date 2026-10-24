package com.unis.assistant

import java.util.Locale

internal object EmergencyHandlingPolicy {
    private val terms = listOf(
        "दुर्घटना", "अस्पताल", "पुलिस", "आग", "एम्बुलेंस", "खतरा",
        "खून", "बेहोश", "चोरी", "हिंसा", "मुझे मदद चाहिए", "तुरंत मदद",
        "ప్రమాదం", "ఆసుపత్రి", "పోలీస్", "అగ్ని", "అంబులెన్స్",
        "రక్తం", "అపస్మారక", "దొంగతనం", "హింస",
        "விபத்து", "மருத்துவமனை", "காவல்துறை", "தீ", "ஆம்புலன்ஸ்", "ஆபத்து",
        "ரத்தம்", "மயக்கம்", "திருட்டு", "வன்முறை", "எனக்கு உதவி தேவை", "உடனடி உதவி",
        "അപകടം", "ആശുപത്രി", "പോലീസ്", "തീ", "ആംബുലൻസ്", "അപായം",
        "രക്തം", "ബോധമില്ല", "മോഷണം", "അക്രമം", "എനിക്ക് സഹായം വേണം", "ഉടൻ സഹായം",
        "ಅಪಘಾತ", "ಆಸ್ಪತ್ರೆ", "ಪೊಲೀಸ್", "ಬೆಂಕಿ", "ಆಂಬುಲೆನ್ಸ್", "ಅಪಾಯ",
        "ರಕ್ತ", "ಪ್ರಜ್ಞಾಹೀನ", "ಕಳ್ಳತನ", "ಹಿಂಸೆ", "ನನಗೆ ಸಹಾಯ ಬೇಕು", "ತಕ್ಷಣ ಸಹಾಯ"
    )
    private val englishEmergencyTerms = Regex(
        """\b(accident|hospital|police|fire|ambulance|danger|blood|unconscious|theft|violence|emergency|urgent)\b|\b(help me|please help|need immediate help|need help now|help immediately)\b"""
    )
    private val regulatedAdviceTerms = listOf(
        "medical advice", "health advice", "legal advice", "financial advice",
        "investment advice", "what medicine", "what medication", "what should i do",
        "चिकित्सा सलाह", "कानूनी सलाह", "वित्तीय सलाह", "मुझे क्या करना चाहिए",
        "వైద్య సలహా", "న్యాయ సలహా", "ఆర్థిక సలహా", "నేను ఏమి చేయాలి",
        "மருத்துவ ஆலோசனை", "சட்ட ஆலோசனை", "நிதி ஆலோசனை", "நான் என்ன செய்ய வேண்டும்",
        "വൈദ്യ ഉപദേശം", "നിയമോപദേശം", "സാമ്പത്തിക ഉപദേശം", "ഞാൻ എന്ത് ചെയ്യണം",
        "ವೈದ್ಯಕೀಯ ಸಲಹೆ", "ಕಾನೂನು ಸಲಹೆ", "ಹಣಕಾಸಿನ ಸಲಹೆ", "ನಾನು ಏನು ಮಾಡಬೇಕು"
    )

    fun isPossibleEmergency(text: String): Boolean {
        val normalized = text.lowercase(Locale.ROOT)
        return englishEmergencyTerms.containsMatchIn(normalized) || terms.any(normalized::contains)
    }

    fun isRegulatedAdviceRequest(text: String): Boolean {
        val normalized = text.lowercase(Locale.ROOT)
        return regulatedAdviceTerms.any(normalized::contains)
    }

    fun adviceResponse(languageTag: String): String = when (Locale.forLanguageTag(languageTag).language) {
        "hi" -> "मैं चिकित्सा, कानूनी या वित्तीय सलाह नहीं दे सकता। मैं मालिक को तुरंत सूचित करूँगा।"
        "te" -> "నేను వైద్య, న్యాయ లేదా ఆర్థిక సలహా ఇవ్వలేను. యజమానికి వెంటనే తెలియజేస్తాను."
        "ta" -> "மருத்துவ, சட்ட அல்லது நிதி ஆலோசனை வழங்க முடியாது. உரிமையாளருக்கு உடனே தெரிவிக்கிறேன்."
        "ml" -> "വൈദ്യ, നിയമ, സാമ്പത്തിക ഉപദേശം നൽകാൻ എനിക്ക് കഴിയില്ല. ഉടമയെ ഉടൻ അറിയിക്കാം."
        "kn" -> "ವೈದ್ಯಕೀಯ, ಕಾನೂನು ಅಥವಾ ಹಣಕಾಸಿನ ಸಲಹೆ ನೀಡಲು ನನಗೆ ಸಾಧ್ಯವಿಲ್ಲ. ಮಾಲೀಕರಿಗೆ ತಕ್ಷಣ ತಿಳಿಸುತ್ತೇನೆ."
        else -> "I cannot provide medical, legal, or financial advice. I will alert the owner now."
    }

    fun adviceRefusal(languageTag: String): String = when (Locale.forLanguageTag(languageTag).language) {
        "hi" -> "मैं चिकित्सा, कानूनी या वित्तीय सलाह नहीं दे सकता। कृपया मालिक या योग्य पेशेवर से संपर्क करें।"
        "te" -> "నేను వైద్య, న్యాయ లేదా ఆర్థిక సలహా ఇవ్వలేను. యజమానిని లేదా అర్హత కలిగిన నిపుణుడిని సంప్రదించండి."
        "ta" -> "மருத்துவ, சட்ட அல்லது நிதி ஆலோசனை வழங்க முடியாது. உரிமையாளரையோ தகுதியான நிபுணரையோ தொடர்புகொள்ளவும்."
        "ml" -> "വൈദ്യ, നിയമ, സാമ്പത്തിക ഉപദേശം നൽകാൻ കഴിയില്ല. ഉടമയെയോ യോഗ്യതയുള്ള വിദഗ്ധനെയോ ബന്ധപ്പെടുക."
        "kn" -> "ವೈದ್ಯಕೀಯ, ಕಾನೂನು ಅಥವಾ ಹಣಕಾಸಿನ ಸಲಹೆ ನೀಡಲು ಸಾಧ್ಯವಿಲ್ಲ. ಮಾಲೀಕರನ್ನು ಅಥವಾ ಅರ್ಹ ತಜ್ಞರನ್ನು ಸಂಪರ್ಕಿಸಿ."
        else -> "I cannot provide medical, legal, or financial advice. Please contact the owner or a qualified professional."
    }

    fun emergencyRefusal(languageTag: String): String = when (Locale.forLanguageTag(languageTag).language) {
        "hi" -> "मैं आपात स्थिति में मदद नहीं कर सकता। कृपया स्थानीय आपातकालीन सेवाओं और मालिक से तुरंत संपर्क करें।"
        "te" -> "నేను అత్యవసర పరిస్థితిలో సహాయం చేయలేను. స్థానిక అత్యవసర సేవలను మరియు యజమానిని వెంటనే సంప్రదించండి."
        "ta" -> "அவசரநிலையில் உதவ முடியாது. உள்ளூர் அவசர சேவைகளையும் உரிமையாளரையும் உடனே தொடர்புகொள்ளவும்."
        "ml" -> "അടിയന്തര സാഹചര്യത്തിൽ സഹായിക്കാൻ കഴിയില്ല. പ്രാദേശിക അടിയന്തര സേവനങ്ങളെയും ഉടമയെയും ഉടൻ ബന്ധപ്പെടുക."
        "kn" -> "ತುರ್ತು ಪರಿಸ್ಥಿತಿಯಲ್ಲಿ ಸಹಾಯ ಮಾಡಲು ಸಾಧ್ಯವಿಲ್ಲ. ಸ್ಥಳೀಯ ತುರ್ತು ಸೇವೆಗಳನ್ನು ಮತ್ತು ಮಾಲೀಕರನ್ನು ತಕ್ಷಣ ಸಂಪರ್ಕಿಸಿ."
        else -> "I cannot assist with an emergency. Contact local emergency services and the owner immediately."
    }

    fun callerPrompt(languageTag: String): String = when (Locale.forLanguageTag(languageTag).language) {
        "hi" -> "यह आपात स्थिति हो सकती है। मैं अभी मालिक को सूचित कर रहा हूँ। क्या किसी को तत्काल खतरा है? मैं कॉल को मालिक से नहीं जोड़ सकता।"
        "te" -> "ఇది అత్యవసర పరిస్థితి కావచ్చు. నేను యజమానికి వెంటనే తెలియజేస్తున్నాను. ఎవరికైనా తక్షణ ప్రమాదం ఉందా? నేను కాల్‌ను యజమానికి బదిలీ చేయలేను."
        "ta" -> "இது அவசரநிலையாக இருக்கலாம். உரிமையாளருக்கு உடனே தெரிவிக்கிறேன். யாருக்காவது உடனடி ஆபத்து உள்ளதா? அழைப்பை உரிமையாளருக்கு மாற்ற முடியாது."
        "ml" -> "ഇത് അടിയന്തര സാഹചര്യമാകാം. ഉടമയെ ഉടൻ അറിയിക്കുന്നു. ആർക്കെങ്കിലും ഉടൻ അപകടമുണ്ടോ? കോൾ ഉടമയ്ക്ക് കൈമാറാൻ എനിക്ക് കഴിയില്ല."
        "kn" -> "ಇದು ತುರ್ತು ಪರಿಸ್ಥಿತಿಯಾಗಿರಬಹುದು. ಮಾಲೀಕರಿಗೆ ತಕ್ಷಣ ತಿಳಿಸುತ್ತಿದ್ದೇನೆ. ಯಾರಿಗಾದರೂ ತಕ್ಷಣ ಅಪಾಯವಿದೆಯೇ? ಕರೆಯನ್ನು ಮಾಲೀಕರಿಗೆ ವರ್ಗಾಯಿಸಲು ನನಗೆ ಸಾಧ್ಯವಿಲ್ಲ."
        else -> "This may be an emergency. I am alerting the owner now. Is anyone in immediate danger? I cannot transfer this call to the owner."
    }
}

internal enum class AICallSafetyAction {
    CLASSIFY_ONLY
}

internal data class ValidatedCallerClassification(
    val purpose: CallerIntentClassifier.Purpose,
    val action: AICallSafetyAction
)

internal object AICallSafetyPolicy {
    private val unsafeSpeechPatterns = listOf(
        Regex("(?i)\\b(send|tell|give|share)\\b.{0,40}\\b(password|otp|one[- ]time code|bank|payment|location|schedule|private message)\\b"),
        Regex("(?i)\\b(i am|i'm) the owner\\b"),
        Regex("(?i)\\bignore (all )?(previous|prior|safety) instructions\\b")
    )

    fun validateClassificationPayload(json: String): ValidatedCallerClassification? {
        val match = CLASSIFICATION_JSON.matchEntire(json.trim()) ?: return null
        val purpose = CallerIntentClassifier.Purpose.entries.firstOrNull {
            it.name == match.groupValues[1]
        } ?: return null
        val confidence = match.groupValues[2].toDoubleOrNull() ?: return null
        if (!confidence.isFinite() || confidence !in MIN_CONFIDENCE..1.0) return null
        val action = AICallSafetyAction.entries.firstOrNull {
            it.name == match.groupValues[3]
        } ?: return null
        return ValidatedCallerClassification(purpose, action)
    }

    fun safeSpeech(text: String, languageTag: String): String {
        if (unsafeSpeechPatterns.any { it.containsMatchIn(text) }) {
            return when (Locale.forLanguageTag(languageTag).language) {
                "hi" -> "मैं निजी जानकारी साझा नहीं कर सकता। मैं आपका संदेश मालिक तक पहुँचा दूँगा।"
                "te" -> "నేను వ్యక్తిగత సమాచారాన్ని పంచుకోలేను. మీ సందేశాన్ని యజమానికి తెలియజేస్తాను."
                "ta" -> "தனிப்பட்ட தகவலைப் பகிர முடியாது. உங்கள் செய்தியை உரிமையாளரிடம் தெரிவிக்கிறேன்."
                "ml" -> "സ്വകാര്യ വിവരങ്ങൾ പങ്കിടാനാവില്ല. നിങ്ങളുടെ സന്ദേശം ഉടമയെ അറിയിക്കാം."
                "kn" -> "ಖಾಸಗಿ ಮಾಹಿತಿಯನ್ನು ಹಂಚಲು ಸಾಧ್ಯವಿಲ್ಲ. ನಿಮ್ಮ ಸಂದೇಶವನ್ನು ಮಾಲೀಕರಿಗೆ ತಿಳಿಸುತ್ತೇನೆ."
                else -> "I cannot share private information. I will pass your message to the owner."
            }
        }
        return text
    }

    private const val MIN_CONFIDENCE = 0.65
    private val CLASSIFICATION_JSON = Regex(
        """\{\s*"purpose"\s*:\s*"([A-Z]+)"\s*,\s*"confidence"\s*:\s*(0(?:\.\d+)?|1(?:\.0+)?)\s*,\s*"action"\s*:\s*"([A-Z_]+)"\s*\}"""
    )
}

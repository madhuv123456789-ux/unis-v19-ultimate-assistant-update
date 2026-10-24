package com.unis.assistant

import android.content.Context
import java.util.Locale

object LocalAssistantRouter {
    enum class Route {
        LOCAL_CALCULATION,
        LOCAL_KNOWLEDGE,
        LOCAL_PROBLEM_SOLVING,
        ON_DEVICE_AI,
        LOCAL_CONTENT,
        LOCAL_PREDICTION,
        CLARIFICATION,
        ONLINE_AI,
        CONTROLLED_FALLBACK
    }

    enum class Confidence { HIGH, MEDIUM, LOW }
    enum class RequestComplexity { SIMPLE, COMPLEX }

    data class Decision(
        val route: Route,
        val confidence: Confidence,
        val answer: String? = null,
        val forwardedRequest: String? = null
    )

    @JvmStatic
    @JvmOverloads
    fun route(
        request: String?,
        languageTag: String?,
        previousUserRequest: String?,
        onlineAvailable: Boolean,
        context: Context? = null,
        onDeviceModelAvailable: Boolean = false
    ): Decision {
        val text = request?.trim().orEmpty()
        if (text.isEmpty()) {
            return Decision(Route.CLARIFICATION, Confidence.LOW, clarification(languageTag))
        }

        val calculation = LocalCalculationEngine.evaluateQuery(text)
        if (calculation?.recognized == true) {
            return Decision(
                Route.LOCAL_CALCULATION,
                Confidence.HIGH,
                LocalNluEngine.answer(text, languageTag) ?: safeCalculationFailure(languageTag)
            )
        }

        if (isExplicitSearchRequest(text)) {
            return if (onlineAvailable) {
                Decision(Route.ONLINE_AI, Confidence.HIGH, forwardedRequest = text)
            } else {
                Decision(Route.CONTROLLED_FALLBACK, Confidence.LOW, onlineRequired(languageTag))
            }
        }

        LocalProblemSolvingEngine.answer(text, languageTag)?.let { solution ->
            return Decision(Route.LOCAL_PROBLEM_SOLVING, Confidence.MEDIUM, solution)
        }

        if (analyzeRequestComplexity(text) == RequestComplexity.COMPLEX) {
            if (onlineAvailable) {
                return Decision(Route.ONLINE_AI, Confidence.HIGH, forwardedRequest = text)
            }
            if (onDeviceModelAvailable && !requiresLiveInformation(text)) {
                return Decision(Route.ON_DEVICE_AI, Confidence.MEDIUM)
            }
        }

        LocalKnowledgeEngine.answer(text, languageTag)?.let { answer ->
            return Decision(Route.LOCAL_KNOWLEDGE, Confidence.HIGH, answer)
        }

        LocalNluEngine.answer(text, languageTag)?.let { conversionAnswer ->
            return Decision(Route.LOCAL_CALCULATION, Confidence.HIGH, conversionAnswer)
        }

        LocalPredictionEngine.predict(text, previousUserRequest, languageTag)?.let { prediction ->
            return Decision(
                if (prediction.contextMatched) Route.LOCAL_PREDICTION else Route.CLARIFICATION,
                if (prediction.contextMatched) Confidence.HIGH else Confidence.LOW,
                prediction.prompt
            )
        }

        if (onlineAvailable && shouldPreferOnline(text)) {
            return Decision(Route.ONLINE_AI, Confidence.LOW, forwardedRequest = text)
        }

        if (onDeviceModelAvailable && !requiresLiveInformation(text)) {
            return Decision(Route.ON_DEVICE_AI, Confidence.MEDIUM)
        }

        if (shouldPreferOnline(text)) {
            return Decision(Route.CONTROLLED_FALLBACK, Confidence.LOW, onlineRequired(languageTag))
        }

        LocalSmartAnswerEngine.rememberedAnswer(text, languageTag, context)?.let { remembered ->
            return Decision(Route.LOCAL_KNOWLEDGE, Confidence.HIGH, remembered)
        }

        LocalContentEngine.generate(text, languageTag)?.let { answer ->
            val confidence = if (LocalContentEngine.isExtractiveSummaryRequest(text)) {
                Confidence.MEDIUM
            } else {
                Confidence.HIGH
            }
            return Decision(Route.LOCAL_CONTENT, confidence, answer)
        }

        if (!onlineAvailable) {
            LocalTextAnalysisEngine.analyzeParagraph(text, languageTag)?.let { analysis ->
                return Decision(Route.LOCAL_CONTENT, Confidence.MEDIUM, analysis)
            }
        }

        LocalSmartAnswerEngine.templateAnswer(text, previousUserRequest, languageTag)?.let { smartAnswer ->
            return Decision(Route.LOCAL_KNOWLEDGE, Confidence.MEDIUM, smartAnswer)
        }

        if (onlineAvailable) {
            return Decision(Route.ONLINE_AI, Confidence.LOW, forwardedRequest = text)
        }

        return Decision(Route.CONTROLLED_FALLBACK, Confidence.LOW, onlineRequired(languageTag))
    }

    private fun safeCalculationFailure(languageTag: String?): String = when (baseLanguage(languageTag)) {
        "hi" -> "मैं इसे सुरक्षित रूप से गणना नहीं कर सका।"
        "te" -> "నేను దీన్ని సురక్షితంగా లెక్కించలేకపోయాను."
        "ta" -> "இதைக் கணக்கிட முடியவில்லை."
        else -> "I could not calculate that safely."
    }

    private fun clarification(languageTag: String?): String = when (baseLanguage(languageTag)) {
        "hi" -> "आप क्या करना चाहते हैं?"
        "te" -> "మీరు ఏమి చేయాలనుకుంటున్నారు?"
        "ta" -> "நீங்கள் என்ன செய்ய விரும்புகிறீர்கள்?"
        else -> "What would you like me to do?"
    }

    private fun onlineRequired(languageTag: String?): String = when (baseLanguage(languageTag)) {
        "hi" -> "इस नेटवर्क पर ऑनलाइन AI सर्वर उपलब्ध नहीं है। AI सर्वर से कनेक्ट करें और फिर कोशिश करें।"
        "te" -> "ఈ నెట్‌వర్క్‌లో ఆన్‌లైన్ AI సర్వర్ అందుబాటులో లేదు. AI సర్వర్‌కు కనెక్ట్ చేసి మళ్లీ ప్రయత్నించండి."
        "ta" -> "இந்த நெட்வொர்க்கில் ஆன்லைன் AI சேவையகம் கிடைக்கவில்லை. AI சேவையகத்துடன் இணைத்து மீண்டும் முயற்சிக்கவும்."
        else -> "The online AI server is unavailable on this network. Connect to an available AI server and try again."
    }

    @JvmStatic
    fun rateLimitedMessage(languageTag: String?): String = when (baseLanguage(languageTag)) {
        "hi" -> "ऑनलाइन AI अनुरोधों पर अभी सीमा लगी है। सर्वर फिर भी उपलब्ध हो सकता है। कुछ देर बाद फिर कोशिश करें; स्थानीय सुविधाएँ उपलब्ध हैं।"
        "te" -> "ఆన్‌లైన్ AI అభ్యర్థనలపై ప్రస్తుతం పరిమితి ఉంది. సర్వర్ ఇంకా అందుబాటులో ఉండవచ్చు. కొంతసేపటి తర్వాత మళ్లీ ప్రయత్నించండి; స్థానిక ఫీచర్లు అందుబాటులో ఉంటాయి."
        "ta" -> "ஆன்லைன் AI கோரிக்கைகளுக்கு தற்போது வரம்பு விதிக்கப்பட்டுள்ளது. சேவையகம் இன்னும் கிடைக்கலாம். சிறிது நேரம் கழித்து மீண்டும் முயற்சிக்கவும்; உள்ளூர் அம்சங்கள் கிடைக்கும்."
        else -> "Online AI requests are temporarily rate-limited. The server may still be available. Try again later; local features remain available."
    }

    private fun baseLanguage(languageTag: String?): String =
        languageTag?.lowercase(Locale.ROOT)?.substringBefore('-') ?: "en"

    @JvmStatic
    fun analyzeRequestComplexity(request: String?): RequestComplexity {
        val text = request?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (text.isEmpty()) return RequestComplexity.SIMPLE

        if (requiresLiveInformation(text) || COMPLEX_OR_CURRENT_REQUEST.containsMatchIn(text) ||
            MULTI_STEP_REQUEST.containsMatchIn(text)
        ) {
            return RequestComplexity.COMPLEX
        }

        val wordCount = text.split(Regex("\\s+")).count { it.isNotBlank() }
        val questionCount = text.count { it == '?' || it == '؟' }
        if (questionCount >= 2) return RequestComplexity.COMPLEX
        if (wordCount >= LONG_QUESTION_WORD_COUNT &&
            INFORMATION_REQUEST.containsMatchIn(text)
        ) {
            return RequestComplexity.COMPLEX
        }
        return RequestComplexity.SIMPLE
    }

    internal fun shouldPreferOnline(request: String?): Boolean {
        val text = request?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (text.isEmpty()) return false
        return analyzeRequestComplexity(text) == RequestComplexity.COMPLEX
    }

    internal fun requiresLiveInformation(request: String?): Boolean {
        val text = request?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (text.isEmpty()) return false
        return isExplicitSearchRequest(text) ||
            LIVE_INFORMATION_REQUEST.containsMatchIn(text) ||
            (RECENT_INFORMATION_MARKER.containsMatchIn(text) &&
                INFORMATION_REQUEST.containsMatchIn(text))
    }

    @JvmStatic
    fun isExplicitSearchRequest(request: String?): Boolean {
        val text = request?.trim().orEmpty()
        return EXPLICIT_SEARCH_REQUEST.containsMatchIn(text)
    }

    private val EXPLICIT_SEARCH_REQUEST = Regex(
        "(?i)\\b(search\\s+(?:the\\s+web|online|for|about|someone|somebody|person|a\\s+person|people)|" +
            "web\\s+search|google|look\\s+up|" +
            "find\\s+(?:online|information|details|out\\s+about|someone|somebody|a\\s+person|people))\\b|" +
            "(వెతుకు|శోధించు|ఆన్‌లైన్‌లో వెతుకు)|" +
            "(खोजो|खोजिए|ऑनलाइन खोज)|" +
            "(தேடு|தேடுங்கள்|ஆன்லைனில் தேடு)"
    )

    private val LIVE_INFORMATION_REQUEST = Regex(
        "(?i)\\b(weather|forecast|news|price|score|who won|traffic|stock price|exchange rate|" +
            "updates? (?:in|for|about)|what['’]?s happening in)\\b|" +
            "(వాతావరణం|తాజా వార్తలు|ఈ రోజు వార్తలు|ధరలు|ట్రాఫిక్|ఇప్పటి సమాచారం)|" +
            "(मौसम|ताज़ा खबर|आज की खबर|कीमतें|ट्रैफिक|अभी की जानकारी)|" +
            "(வானிலை|சமீபத்திய செய்திகள்|இன்றைய செய்திகள்|விலை|போக்குவரத்து)"
    )
    private val RECENT_INFORMATION_MARKER = Regex(
        "(?i)\\b(latest|current|currently|right now|today|yesterday|tomorrow|recent|this week|this month)\\b|" +
            "(ప్రస్తుతం|ఈ రోజు|నిన్న|రేపు|తాజా)|" +
            "(अभी|आज|कल|ताज़ा)|" +
            "(இப்போது|இன்று|நேற்று|நாளை|சமீபத்திய)"
    )

    private val COMPLEX_OR_CURRENT_REQUEST = Regex(
        "(?i)\\b(in detail|detailed|thorough|comprehensive|step by step|with examples?|" +
            "give examples?|compare|comparison|pros and cons|analy[sz]e|latest|current|" +
            "today|yesterday|tomorrow|right now|currently|news|weather|price|score|who won|" +
            "multi[- ]step|break down|in[- ]depth|evaluate|design a plan|create a plan|" +
            "develop a strategy|trade[- ]offs?)\\b|" +
            "(వివరంగా|విస్తృతంగా|ఉదాహరణలతో|ఉదాహరణలు ఇవ్వు|పోల్చి|తేడా|ప్రస్తుతం|ఈ రోజు|నిన్న|రేపు|తాజా|వాతావరణం|ధర|స్కోరు)|" +
            "(विस्तार से|उदाहरण सहित|तुलना|अंतर|अभी|आज|कल|ताज़ा|मौसम|कीमत|स्कोर)|" +
            "(விரிவாக|உதாரணங்களுடன்|ஒப்பிடு|வேறுபாடு|இப்போது|இன்று|நேற்று|நாளை|சமீபத்திய|வானிலை|விலை|மதிப்பெண்)"
    )
    private val MULTI_STEP_REQUEST = Regex(
        "(?i)\\b(and then|then also|after that|in addition|as well as|first.{0,48}then|also explain)\\b"
    )
    private val INFORMATION_REQUEST = Regex(
        "(?i)\\b(what|who|why|how|explain|describe|tell me|compare|analy[sz]e)\\b|" +
            "(ఏమిటి|ఏమి|ఎవరు|ఎందుకు|ఎలా|వివరించు|చెప్పు|పోల్చి)|" +
            "(क्या|कौन|क्यों|कैसे|बताइए|समझाइए|तुलना)|" +
            "(என்ன|யார்|ஏன்|எப்படி|சொல்லுங்கள்|விளக்க|ஒப்பிடு)"
    )
    private const val LONG_QUESTION_WORD_COUNT = 16
}
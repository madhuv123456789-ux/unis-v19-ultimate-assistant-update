package com.unis.assistant

import android.content.Context
import android.database.sqlite.SQLiteException
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

object LocalSmartAnswerEngine {
    private const val PREFS_NAME = "unis_local_learning"
    private const val PREF_KEY = "learned_answers"
    private const val MAX_MEMORIES = 100
    private const val MAX_DATABASE_MEMORIES = 250

    fun answer(
        request: String?,
        languageTag: String?,
        previousUserRequest: String? = null,
        context: Context? = null
    ): String? {
        val normalized = normalizeText(request) ?: return null
        if (normalized.contains("/") && !Regex("(?i)(?=.*\\d).*(?:/|÷)").containsMatchIn(normalized)) {
            return null
        }
        val previous = normalizeText(previousUserRequest)

        val directKnowledge = LocalKnowledgeEngine.answer(normalized, languageTag)
        if (directKnowledge != null) {
            return directKnowledge
        }

        rememberedAnswer(normalized, languageTag, context)?.let { return it }

        val generic = templateAnswer(normalized, previousUserRequest, languageTag)
        if (generic != null) {
            return generic
        }

        val content = LocalContentEngine.generate(request ?: "", languageTag)
        if (content != null) {
            return content
        }

        return null
    }

    internal fun templateAnswer(
        request: String?,
        previousUserRequest: String?,
        languageTag: String?
    ): String? {
        val normalized = normalizeText(request) ?: return null
        val previous = normalizeText(previousUserRequest)
        return buildSmartTemplateAnswer(normalized, previous, languageTag)
    }

    fun rememberedAnswer(
        request: String?,
        languageTag: String?,
        context: Context?
    ): String? {
        val normalized = normalizeText(request) ?: return null
        val memoryMatch = context?.let { loadLearnedAnswers(it) }
            ?.map { it to matchScore(it.question, normalized) }
            ?.filter { (_, score) -> score >= MIN_MEMORY_MATCH_SCORE }
            ?.maxWithOrNull(compareBy<Pair<LearnedAnswer, Float>> { it.second }.thenBy { it.first.priority })
            ?.first
            ?: return null
        return localize(memoryMatch.answer, languageTag)
    }

    fun record(context: Context, request: String?, answer: String?) {
        val question = normalizeText(request) ?: return
        val response = answer?.trim()?.takeIf { it.isNotEmpty() } ?: return
        if (response.length > 2000) return
        storeAnswer(context, question, response)
    }

    fun recordReusableCloudAnswer(context: Context, request: String?, answer: String?) {
        val question = normalizeText(request) ?: return
        val response = answer?.trim()?.takeIf { it.length in MIN_REUSABLE_ANSWER_LENGTH..MAX_REUSABLE_ANSWER_LENGTH }
            ?: return
        if (!isReusableKnowledgeQuestion(question)) return
        storeAnswer(context, question, response)
    }

    internal fun isReusableKnowledgeQuestion(request: String?): Boolean {
        val question = normalizeText(request) ?: return false
        if (question.length !in MIN_REUSABLE_QUESTION_LENGTH..MAX_QUESTION_LENGTH) return false
        if (TEMPORAL_OR_PERSONAL_MARKERS.containsMatchIn(question)) return false
        return REUSABLE_QUESTION_MARKERS.containsMatchIn(question)
    }

    private fun storeAnswer(context: Context, question: String, response: String) {
        val existing = loadStoredAnswers(context)
        val updated = mutableListOf<LearnedAnswer>()
        val trimmed = question.take(MAX_QUESTION_LENGTH)

        val same = existing.firstOrNull { normalizeText(it.question) == trimmed }
        if (same != null) {
            updated.add(LearnedAnswer(trimmed, response, same.priority + 1))
            existing.filterNot { normalizeText(it.question) == trimmed }.forEach { updated.add(it) }
        } else {
            updated.addAll(existing)
            updated.add(LearnedAnswer(trimmed, response, 1))
        }

        val sorted = updated.sortedByDescending { it.priority }
            .distinctBy { normalizeText(it.question) }
            .take(MAX_MEMORIES)

        val json = JSONArray()
        for (item in sorted) {
            val entry = JSONObject()
            entry.put("q", item.question)
            entry.put("a", item.answer)
            entry.put("p", item.priority)
            json.put(entry)
        }

        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(PREF_KEY, json.toString()).apply()
    }

    private fun loadLearnedAnswers(context: Context): List<LearnedAnswer> {
        val learned = loadStoredAnswers(context).toMutableList()
        val recentTurns = try {
            MainActivity.NotesDb(context)
                .recentSuccessfulAssistantAnswers(MAX_DATABASE_MEMORIES)
        } catch (error: SQLiteException) {
            Log.e("LocalSmartAnswerEngine", "Could not read local assistant answer history", error)
            emptyList()
        }
        recentTurns.asReversed().forEachIndexed { index, turn ->
            val question = turn[0]?.trim().orEmpty()
            val answer = turn[1]?.trim().orEmpty()
            if (answer.isNotEmpty() && answer.length <= MAX_REUSABLE_ANSWER_LENGTH &&
                isReusableKnowledgeQuestion(question)
            ) {
                learned.add(LearnedAnswer(question, answer, MAX_DATABASE_MEMORIES + index))
            }
        }
        return learned
    }

    private fun loadStoredAnswers(context: Context): List<LearnedAnswer> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(PREF_KEY, null)
        val learned = mutableListOf<LearnedAnswer>()
        if (raw != null) {
            try {
                val array = JSONArray(raw)
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    val q = obj.optString("q", "").trim()
                    val a = obj.optString("a", "").trim()
                    val p = obj.optInt("p", 1)
                    if (q.isNotEmpty() && a.isNotEmpty()) {
                        learned.add(LearnedAnswer(q, a, p))
                    }
                }
            } catch (_: Exception) {
                learned.clear()
            }
        }
        return learned
    }

    private fun buildSmartTemplateAnswer(
        normalized: String,
        previous: String?,
        languageTag: String?
    ): String? {
        val language = languageTag?.lowercase(Locale.ROOT)?.substringBefore('-') ?: "en"

        if (normalized.contains("what can you do") || normalized.contains("what are you able to do")
            || normalized.contains("what can you do locally") || normalized.contains("what can you do offline")) {
            return localize(
                "I can do local calculations, quick summaries, reminders, notes, app controls, and general offline Q&A. I also learn from your recent questions to answer faster.",
                languageTag
            )
        }

        if (normalized.contains("who are you") || normalized.contains("what are you")) {
            return localize(
                "I am UNIS, your local-first voice assistant. I can answer questions, handle commands, and keep working even without internet access.",
                languageTag
            )
        }

        if (normalized.contains("what is ai") || normalized.contains("what is artificial intelligence")
            || normalized.contains("explain ai") || normalized.contains("explain artificial intelligence")) {
            return localize(
                "Artificial intelligence is software that learns patterns from data and uses those patterns to understand language, recognize images, make recommendations, and predict outcomes.",
                languageTag
            )
        }

        if (normalized.contains("smart learning") || normalized.contains("learn from me") || normalized.contains("remember my question")) {
            return localize(
                "Smart learning is a local memory loop: the assistant stores useful question-answer patterns, checks for similar topics later, and reuses the most relevant answer to respond faster and more naturally.",
                languageTag
            )
        }

        val knownExplanations = listOf(
            "what is ai",
            "what is artificial intelligence",
            "what is the internet",
            "what is water",
            "what is gravity",
            "what is a computer",
            "explain ai",
            "explain artificial intelligence",
            "explain the internet",
            "explain water",
            "explain gravity",
            "explain a computer",
            "describe ai",
            "describe artificial intelligence",
            "describe the internet",
            "describe water",
            "describe gravity",
            "describe a computer"
        )
        if (knownExplanations.any { normalized == it || normalized.startsWith("$it ") }) {
            val topic = when {
                normalized.startsWith("what is ai") -> "AI"
                normalized.startsWith("what is artificial intelligence") -> "artificial intelligence"
                normalized.startsWith("what is the internet") -> "the internet"
                normalized.startsWith("what is water") -> "water"
                normalized.startsWith("what is gravity") -> "gravity"
                normalized.startsWith("what is a computer") -> "a computer"
                normalized.startsWith("explain ai") -> "AI"
                normalized.startsWith("explain artificial intelligence") -> "artificial intelligence"
                normalized.startsWith("explain the internet") -> "the internet"
                normalized.startsWith("explain water") -> "water"
                normalized.startsWith("explain gravity") -> "gravity"
                normalized.startsWith("explain a computer") -> "a computer"
                normalized.startsWith("describe ai") -> "AI"
                normalized.startsWith("describe artificial intelligence") -> "artificial intelligence"
                normalized.startsWith("describe the internet") -> "the internet"
                normalized.startsWith("describe water") -> "water"
                normalized.startsWith("describe gravity") -> "gravity"
                normalized.startsWith("describe a computer") -> "a computer"
                else -> ""
            }
            if (topic.isNotEmpty()) {
                return localize(
                    "Here is a simple explanation: $topic is a concept that is best understood by its purpose, key parts, and common use cases.",
                    languageTag
                )
            }
        }

        if (normalized.contains("how does") || normalized.contains("how do")) {
            val topic = extractTopic(normalized, listOf("how does", "how do", "the", "a"))
            if (topic.isNotEmpty() && topic.length < 50 && (topic.contains("assistant") || topic.contains("ai") || topic.contains("computer") || topic.contains("system"))) {
                return localize(
                    "A practical way to understand it is to break it into steps, look for patterns, and apply the most relevant rule or action for the current situation.",
                    languageTag
                )
            }
        }

        if (normalized.contains("why") && previous != null) {
            val priorTopic = extractTopic(previous, emptyList())
            val topicText = if (priorTopic.isNotEmpty() && priorTopic.length < 60) " in relation to $priorTopic" else ""
            return localize(
                "The most likely reason is context: the best answer connects the new question to the earlier topic and the current goal.$topicText",
                languageTag
            )
        }

        return null
    }

    internal fun matchScore(questionA: String, questionB: String): Float {
        val aWords = tokenize(questionA)
        val bWords = tokenize(questionB)
        if (aWords.isEmpty() || bWords.isEmpty()) return 0f

        val overlap = aWords.intersect(bWords.toSet()).size
        val total = (aWords.size + bWords.size).coerceAtLeast(1)
        return overlap.toFloat() / total.toFloat() * 2f
    }

    private fun tokenize(value: String): Set<String> {
        return value.lowercase(Locale.ROOT)
            .replace(Regex("[^\\p{L}\\p{N}\\s]"), " ")
            .split(Regex("\\s+"))
            .map { it.trim() }
            .filter {
                it.codePointCount(0, it.length) > 1 &&
                    it !in QUESTION_STOP_WORDS
            }
            .toSet()
    }

    private fun normalizeText(value: String?): String? {
        val text = value?.trim() ?: return null
        if (text.isEmpty()) return null
        val normalized = text.trimEnd('.', '!', '?', ':', ';', '。', '！', '？')
            .replace(Regex("\\s+"), " ")
            .lowercase(Locale.ROOT)
        return normalized.takeIf { it.isNotEmpty() }
    }

    private fun extractTopic(value: String, removals: List<String>): String {
        var result = value
        for (token in removals) {
            result = result.replace(token, " ", ignoreCase = true)
        }
        result = result.replace(Regex("(?i)^(what is|who is|why is|how does|how do|explain|describe|tell me about)\\s+"), "")
        result = result.replace(Regex("[^a-z0-9\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        return result
    }

    private fun localize(value: String, languageTag: String?): String {
        val language = languageTag?.lowercase(Locale.ROOT)?.substringBefore('-') ?: "en"
        return when (language) {
            "hi" -> translateToHindi(value)
            "te" -> translateToTelugu(value)
            "ta" -> translateToTamil(value)
            else -> value
        }
    }

    private fun translateToHindi(value: String): String = when {
        value.contains("Artificial intelligence") -> "कृत्रिम बुद्धिमत्ता वह सॉफ्टवेयर है जो डेटा से पैटर्न सीखता है और भाषा समझने, छवियों को पहचानने, अनुशंसाएँ देने और भविष्यवाणी करने में उपयोग करता है।"
        value.contains("I can do local calculations") -> "मैं लोकल गणना, संक्षेप, रिमाइंडर, नोट्स, ऐप कंट्रोल और ऑफ़लाइन सामान्य प्रश्न-जवाब कर सकता हूँ। मैं आपके हालिया सवालों से भी सीखता हूँ।"
        value.contains("Smart learning") -> "स्मार्ट लर्निंग एक लोकल मेमोरी लूप है: असिस्टेंट उपयोगी प्रश्न-उत्तर पैटर्न को याद रखता है, बाद में समान विषयों की तलाश करता है, और तेज़ और प्राकृतिक जवाब देने के लिए सबसे सही उत्तर दोबारा उपयोग करता है।"
        value.contains("I am UNIS") -> "मैं UNIS हूँ, आपका लोकल-फर्स्ट वॉइस असिस्टेंट। मैं बिना इंटरनेट के भी सवालों के जवाब दे सकता हूँ और कमांड संभाल सकता हूँ।"
        else -> value
    }

    private fun translateToTelugu(value: String): String = when {
        value.contains("Artificial intelligence") -> "కృత్రిమ మేధస్సు అనేది డేటా నుండి నమూనాలను నేర్చుకునే సాఫ్ట్‌వేర్, ఇది భాషను అర్థం చేసుకోవడం, చిత్రాలను గుర్తించడం, సూచనలు ఇవ్వడం మరియు అంచనాలు వేయడం వంటి పనులకు ఉపయోగపడుతుంది."
        value.contains("I can do local calculations") -> "నేను స్థానిక గణనలు, సంక్షిప్త సారాంశాలు, రిమైండర్లు, నోట్స్, యాప్ నియంత్రణలు మరియు ఆఫ్‌లైన్ సాధారణ ప్రశ్నలకు సమాధానాలు ఇవ్వగలను. నేను మీ ఇటీవలి ప్రశ్నల నుంచి కూడా నేర్చుకుంటాను."
        value.contains("Smart learning") -> "స్మార్ట్ లెర్నింగ్ అనేది స్థానిక మెమరీ లూప్: అసిస్టెంట్ ఉపయోగకరమైన ప్రశ్న-సమాధాన నమూనాలను గుర్తించి, తరువాతి సమాన విషయాల్లో తిరిగి ఉపయోగించి వేగంగా మరియు సహజంగా సమాధానం ఇస్తుంది."
        value.contains("I am UNIS") -> "నేను UNIS, మీ స్థానిక-ముందు వాయిస్ అసిస్టెంట్. నేను ఇంటర్నెట్ లేకుండా కూడా ప్రశ్నలకు సమాధానాలు ఇవ్వగను మరియు కమాండ్లను నిర్వహించగను."
        else -> value
    }

    private fun translateToTamil(value: String): String = when {
        value.contains("Artificial intelligence") -> "செயற்கை நுண்ணறிவு என்பது தரவிலிருந்து வடிவங்களை கற்றுக் கொள்ளும் மென்பொருள், மொழியைப் புரிந்துகொள்வது, படங்களை அடையாளம் காண்பது, பரிந்துரைகளை வழங்குவது மற்றும் கணிப்புகளை உருவாக்குவது போன்ற பணிகளுக்கு பயன்படுத்தப்படுகிறது."
        value.contains("I can do local calculations") -> "நான் உள்ளூர் கணக்கீடுகள், சுருக்கம், நினைவூட்டல்கள், குறிப்புகள், செயலி கட்டுப்பாடுகள் மற்றும் இணையமில்லாத பொதுவான கேள்விகளுக்கு பதில்களை வழங்க முடியும். உங்கள் சமீபத்திய கேள்விகளிலிருந்து நான் கற்றுக்கொள்ளவும் முடியும்."
        value.contains("Smart learning") -> "ஸ்மார்ட் லேர்னிங் என்பது உள்ளூர் நினைவக சுழற்சி: உதவியாளர் பயனுள்ள கேள்வி-பதில் முறைகளை நினைவில் வைத்துக் கொண்டு, அதே போன்ற தலைப்புகளுக்கு விரைவாகவும் இயல்பாகவும் பதிலளிக்கப் பயன்படுத்துகிறார்."
        value.contains("I am UNIS") -> "நான் UNIS, உங்கள் உள்ளூர்-முதலான குரல் உதவியாளர். இணையம் இல்லாமலேயே கேள்விகளுக்கு பதிலளிக்கவும் கட்டளைகளை கையாளவும் முடியும்."
        else -> value
    }

    private data class LearnedAnswer(
        val question: String,
        val answer: String,
        val priority: Int
    )

    private val QUESTION_STOP_WORDS = setOf(
        "a", "an", "the", "is", "are", "was", "were", "be", "been", "being",
        "do", "does", "did", "can", "could", "would", "should", "will", "what",
        "which", "who", "whom", "whose", "where", "when", "why", "how", "explain",
        "describe", "define", "tell", "me", "about", "please", "your", "you", "i",
        "we", "they", "he", "she", "it", "my", "our", "their", "this", "that",
        "these", "those", "of", "to", "for", "from", "with", "in", "on", "at",
        "as", "and", "or", "మీరు", "మీ", "మీకు", "ఏమిటి", "ఏమి", "ఏది", "ఎవరు",
        "ఎందుకు", "ఎలా", "గురించి", "చెప్పండి", "వివరించండి", "क्या", "कौन", "कौनसा",
        "क्यों", "कैसे", "बताइए", "समझाइए", "आप", "तुम", "आपका", "आपकी", "के", "की",
        "का", "है", "हैं", "था", "थे", "में", "से", "और", "என்ன", "யார்", "ஏன்",
        "எப்படி", "விளக்க", "சொல்லுங்கள்", "உங்கள்", "நீங்கள்", "இது", "அது", "ஒரு",
        "என்னுடைய", "என்பது", "ஆகும்"
    )

    private const val MIN_MEMORY_MATCH_SCORE = 0.62f
    private const val MIN_REUSABLE_QUESTION_LENGTH = 8
    private const val MAX_QUESTION_LENGTH = 180
    private const val MIN_REUSABLE_ANSWER_LENGTH = 24
    private const val MAX_REUSABLE_ANSWER_LENGTH = 2000
    private val REUSABLE_QUESTION_MARKERS = Regex(
        "(?i)\\b(what|who|why|how|explain|describe|define|meaning|tell me about)\\b|" +
            "(ఏమిటి|ఏమి|ఎవరు|ఎందుకు|ఎలా|వివరించు|అర్థం|గురించి)|" +
            "(क्या|कौन|क्यों|कैसे|समझाइए|बताइए)|" +
            "(என்ன|யார்|ஏன்|எப்படி|விளக்க|பொருள்)"
    )
    private val TEMPORAL_OR_PERSONAL_MARKERS = Regex(
        "(?i)\\b(today|yesterday|tomorrow|now|currently|latest|recent|this week|this month|" +
            "weather|news|score|price|my|mine|me|i am|i have|my account|my phone|my device)\\b|" +
            "(ఈ రోజు|నిన్న|రేపు|ఇప్పుడు|ప్రస్తుతం|తాజా|వాతావరణం|నా|నాకు|నాది)|" +
            "(आज|कल|अभी|वर्तमान|ताज़ा|मौसम|मेरा|मेरी|मुझे)|" +
            "(இன்று|நேற்று|நாளை|இப்போது|தற்போது|சமீபத்திய|வானிலை|என்|எனக்கு)"
    )
}

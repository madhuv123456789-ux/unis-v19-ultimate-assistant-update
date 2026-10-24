package com.unis.assistant

import java.util.Locale

object LocalTextAnalysisEngine {
    private val sentenceBoundary = Regex("(?<=[.!?])\\s+|\\n+")
    private val wordPattern = Regex("[\\p{L}\\p{N}]{3,}")
    private val stopWords = setOf(
        "about", "after", "also", "been", "being", "between", "could", "does", "from", "have",
        "into", "more", "most", "other", "over", "same", "some", "such", "than", "that", "their",
        "there", "these", "they", "this", "those", "through", "under", "very", "were", "what", "when",
        "where", "which", "while", "will", "with", "would", "your"
    )

    @JvmStatic
    fun isAutoAnalysisCandidate(request: String): Boolean {
        val text = request.trim()
        return text.length in MIN_AUTO_ANALYSIS_LENGTH..MAX_DOCUMENT_LENGTH &&
            text.split(Regex("\\s+")).size >= MIN_AUTO_ANALYSIS_WORDS
    }

    @JvmStatic
    fun isAnalysisRequestWithinLimit(request: String): Boolean =
        request.length <= MAX_DOCUMENT_LENGTH

    @JvmStatic
    fun analyzeParagraph(request: String, languageTag: String?): String? {
        val text = request.trim()
        if (!isAutoAnalysisCandidate(text)) return null
        return analyzeDocument(text, null, languageTag)
    }

    @JvmStatic
    fun analyzeDocument(document: String, question: String?, languageTag: String?): String? {
        val text = document.trim().take(MAX_DOCUMENT_LENGTH)
        val sentences = sentenceBoundary.split(text)
            .map { it.trim() }
            .filter { it.length >= 20 }
            .take(MAX_SENTENCES)
        if (sentences.isEmpty()) return null

        val frequencies = wordPattern.findAll(text.lowercase(Locale.ROOT))
            .map { it.value }
            .filterNot { it in stopWords }
            .groupingBy { it }
            .eachCount()
        val ranked = sentences.mapIndexed { index, sentence ->
            val words = wordPattern.findAll(sentence.lowercase(Locale.ROOT))
                .map { it.value }
                .filterNot { it in stopWords }
                .toList()
            val score = words.sumOf { (frequencies[it] ?: 0).toDouble() } /
                kotlin.math.sqrt(words.size.coerceAtLeast(1).toDouble()) + (1.0 / (index + 1))
            sentence to score
        }.sortedByDescending { it.second }

        val summary = ranked.take(MAX_SUMMARY_SENTENCES).sortedBy { sentences.indexOf(it.first) }
            .joinToString(" ") { it.first }
        val keyPoints = ranked.take(MAX_KEY_POINTS).map { it.first }
        val explicitQuestion = question?.trim()?.takeIf { it.isNotEmpty() }
        val answers = if (explicitQuestion != null) {
            listOf(explicitQuestion to findAnswer(explicitQuestion, sentences))
        } else {
            sentences.mapIndexedNotNull { index, sentence ->
                if (sentence.endsWith("?")) {
                    sentence to sentences.getOrNull(index + 1)?.takeUnless { it.endsWith("?") }
                } else {
                    null
                }
            }.take(MAX_EMBEDDED_QUESTIONS)
        }
        val headings = headings(languageTag)
        return buildString {
            append(headings.summary).append(":\n").append(summary)
            append("\n\n").append(headings.keyPoints).append(":")
            keyPoints.forEach { append("\n• ").append(it) }
            if (answers.isNotEmpty()) {
                append("\n\n").append(headings.answers).append(":")
                answers.forEach { (asked, answer) ->
                    append("\n").append(asked).append(" ")
                    append(answer ?: headings.noAnswer)
                }
            }
        }
    }

    private fun findAnswer(question: String, sentences: List<String>): String? {
        val queryWords = wordPattern.findAll(question.lowercase(Locale.ROOT))
            .map { it.value }
            .filterNot { it in stopWords }
            .toSet()
        if (queryWords.isEmpty()) return null
        if (Regex("(?i)^\\s*(who|whose)\\b").containsMatchIn(question) &&
            sentences.none { Regex("\\b[A-Z][a-z]+(?:\\s+[A-Z][a-z]+)+\\b").containsMatchIn(it) }) {
            return null
        }
        return sentences.maxByOrNull { sentence ->
            val sentenceWords = wordPattern.findAll(sentence.lowercase(Locale.ROOT)).map { it.value }.toSet()
            queryWords.intersect(sentenceWords).size
        }?.takeIf { sentence ->
            val sentenceWords = wordPattern.findAll(sentence.lowercase(Locale.ROOT)).map { it.value }.toSet()
            queryWords.intersect(sentenceWords).isNotEmpty()
        }
    }

    private fun headings(languageTag: String?): Headings = when (languageTag?.lowercase(Locale.ROOT)?.substringBefore('-')) {
        "hi" -> Headings("सारांश", "मुख्य बिंदु", "पाठ में प्रश्नों के उत्तर", "दिए गए पाठ में इसका उत्तर नहीं मिला।")
        "te" -> Headings("సారాంశం", "ముఖ్యాంశాలు", "పాఠ్యంలో ప్రశ్నలకు సమాధానాలు", "ఇచ్చిన పాఠ్యంలో సమాధానం దొరకలేదు.")
        "ta" -> Headings("சுருக்கம்", "முக்கிய குறிப்புகள்", "உரையில் உள்ள கேள்விகளுக்கான பதில்கள்", "கொடுக்கப்பட்ட உரையில் பதில் கிடைக்கவில்லை.")
        else -> Headings("Summary", "Key points", "Answers to questions in the text", "I could not find the answer in the supplied text.")
    }

    private data class Headings(
        val summary: String,
        val keyPoints: String,
        val answers: String,
        val noAnswer: String
    )

    private const val MIN_AUTO_ANALYSIS_LENGTH = 120
    private const val MIN_AUTO_ANALYSIS_WORDS = 20
    private const val MAX_DOCUMENT_LENGTH = 12000
    private const val MAX_SENTENCES = 80
    private const val MAX_SUMMARY_SENTENCES = 2
    private const val MAX_KEY_POINTS = 3
    private const val MAX_EMBEDDED_QUESTIONS = 3
}
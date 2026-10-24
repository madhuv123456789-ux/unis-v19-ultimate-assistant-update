package com.unis.assistant

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalTextAnalysisEngineTest {
    @Test
    fun acceptsAnalysisRequestsUpToBackendCharacterLimit() {
        assertTrue(LocalTextAnalysisEngine.isAnalysisRequestWithinLimit("x".repeat(12_000)))
        assertFalse(LocalTextAnalysisEngine.isAnalysisRequestWithinLimit("x".repeat(12_001)))
    }

    @Test
    fun answersQuestionsUsingOnlySuppliedText() {
        val result = LocalTextAnalysisEngine.analyzeDocument(
            "Solar panels convert sunlight into electricity. Wind turbines generate power from moving air.",
            "How do solar panels generate electricity?",
            "en-US"
        )

        assertTrue(result.orEmpty().contains("Solar panels convert sunlight into electricity."))
    }

    @Test
    fun refusesToInventAnAnswerMissingFromText() {
        val result = LocalTextAnalysisEngine.analyzeDocument(
            "Solar panels convert sunlight into electricity. Wind turbines generate power from moving air.",
            "Who invented solar panels?",
            "en-US"
        )

        assertTrue(result.orEmpty().contains("I could not find the answer"))
    }

    @Test
    fun answersQuestionsIncludedInTheUploadedPassage() {
        val result = LocalTextAnalysisEngine.analyzeDocument(
            "Solar panels convert sunlight into electricity. How do solar panels generate power? They use photovoltaic cells to convert light into electrical current.",
            null,
            "en-US"
        )

        assertTrue(result.orEmpty().contains("Answers to questions in the text"))
        assertTrue(result.orEmpty().contains("How do solar panels generate power? They use photovoltaic cells"))
    }
}
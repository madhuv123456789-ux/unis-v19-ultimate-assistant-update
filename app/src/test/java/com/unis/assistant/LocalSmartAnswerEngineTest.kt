package com.unis.assistant

import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class LocalSmartAnswerEngineTest {
    @Test
    fun answerUsesLocalLearningAndContentMatching() {
        val result = LocalSmartAnswerEngine.answer(
            request = "Explain artificial intelligence in simple words",
            languageTag = "en-US",
            previousUserRequest = "What is AI?"
        )

        assertTrue(result != null)
        assertTrue(result!!.contains("artificial intelligence", ignoreCase = true)
            || result.contains("AI", ignoreCase = true)
            || result.contains("learn", ignoreCase = true))
    }

    @Test
    fun answerHandlesGeneralQuestionsWithoutBackend() {
        val result = LocalSmartAnswerEngine.answer(
            request = "What can you do locally?",
            languageTag = "en-US",
            previousUserRequest = null
        )

        assertTrue(result != null)
        assertTrue(result!!.contains("locally", ignoreCase = true)
            || result.contains("offline", ignoreCase = true)
            || result.contains("assistant", ignoreCase = true))
    }

    @Test
    fun answersDeveloperAndServerQuestionsInTheSelectedLanguageOffline() {
        val developerAnswer = LocalAssistantRouter.route(
            request = "who is your developer",
            languageTag = "te-IN",
            previousUserRequest = null,
            onlineAvailable = false
        )
        val serverAnswer = LocalAssistantRouter.route(
            request = "do I need an AI server",
            languageTag = "te-IN",
            previousUserRequest = null,
            onlineAvailable = false
        )

        assertEquals(LocalAssistantRouter.Route.LOCAL_KNOWLEDGE, developerAnswer.route)
        assertEquals("మధు వీరగట్టు.", developerAnswer.answer)
        assertFalse(developerAnswer.answer!!.contains("Anithyogah Tech Solutions"))
        assertEquals(LocalAssistantRouter.Route.LOCAL_KNOWLEDGE, serverAnswer.route)
        assertTrue(serverAnswer.answer!!.contains("సర్వర్ అవసరం లేదు"))
    }

    @Test
    fun reusableCloudAnswerCacheExcludesPersonalAndTimeSensitiveQuestions() {
        assertTrue(LocalSmartAnswerEngine.isReusableKnowledgeQuestion("What is photosynthesis?"))
        assertTrue(LocalSmartAnswerEngine.isReusableKnowledgeQuestion("కృత్రిమ మేధస్సు అంటే ఏమిటి"))
        assertFalse(LocalSmartAnswerEngine.isReusableKnowledgeQuestion("What is the weather today?"))
        assertFalse(LocalSmartAnswerEngine.isReusableKnowledgeQuestion("What is my account status?"))
        assertFalse(LocalSmartAnswerEngine.isReusableKnowledgeQuestion(null))
    }

    @Test
    fun unicodeQuestionSimilarityRecognizesTeluguWords() {
        val score = LocalSmartAnswerEngine.matchScore(
            "కృత్రిమ మేధస్సు అంటే ఏమిటి",
            "కృత్రిమ మేధస్సు అంటే ఏమిటి వివరించండి"
        )

        assertTrue(score >= 0.62f)
    }

    @Test
    fun unrelatedQuestionsDoNotMatchOnGenericQuestionWords() {
        val score = LocalSmartAnswerEngine.matchScore(
            "What is artificial intelligence?",
            "What is photosynthesis?"
        )

        assertEquals(0f, score)
    }

    @Test
    fun questionPhrasingDoesNotOutweighDifferentTopics() {
        val score = LocalSmartAnswerEngine.matchScore(
            "Explain gravity",
            "Tell me about photosynthesis"
        )

        assertEquals(0f, score)
    }

    @Test
    fun equivalentQuestionTopicsStillMatchAcrossDifferentPhrasing() {
        val score = LocalSmartAnswerEngine.matchScore(
            "What is photosynthesis?",
            "Explain photosynthesis"
        )

        assertTrue(score >= 0.62f)
    }

    @Test
    fun answersDeveloperQuestionInHindiAndTamil() {
        val hindi = LocalAssistantRouter.route("तुम्हारा डेवलपर कौन है", "hi-IN", null, false)
        val tamil = LocalAssistantRouter.route("உன் டெவலப்பர் யார்", "ta-IN", null, false)

        assertTrue(hindi.answer!!.contains("मधु वीरगट्टु"))
        assertTrue(tamil.answer!!.contains("மது வீரகட்டு"))
    }

    @Test
    fun answersTeluguDeveloperNameQuestionOffline() {
        val answer = LocalAssistantRouter.route("మీ డెవలపర్ పేరు ఏమిటి", "te-IN", null, false)

        assertEquals(LocalAssistantRouter.Route.LOCAL_KNOWLEDGE, answer.route)
        assertEquals("మధు వీరగట్టు.", answer.answer)
    }

    @Test
    fun answersOriginQuestionInEnglishAndTelugu() {
        val english = LocalAssistantRouter.route("Where are you from?", "en-US", null, true)
        val telugu = LocalAssistantRouter.route("మీరు ఎక్కడి నుండి వచ్చారు", "te-IN", null, true)

        assertEquals(LocalAssistantRouter.Route.LOCAL_KNOWLEDGE, english.route)
        assertTrue(english.answer.orEmpty().contains("Anithyogah Tech Solutions"))
        assertEquals(LocalAssistantRouter.Route.LOCAL_KNOWLEDGE, telugu.route)
        assertTrue(telugu.answer.orEmpty().contains("మధు వీరగట్టు"))
    }
}

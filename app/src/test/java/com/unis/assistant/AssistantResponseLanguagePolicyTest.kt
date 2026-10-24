package com.unis.assistant

import org.junit.Assert.assertEquals
import org.junit.Test

class AssistantResponseLanguagePolicyTest {
    @Test fun TeluguQuestionOverridesEnglishPreference() {
        assertEquals(
            "te-IN",
            AssistantResponseLanguagePolicy.resolve("కృత్రిమ మేధస్సు అంటే ఏమిటి?", "en-US")
        )
    }

    @Test fun HindiAndTamilQuestionsUseTheirInputScripts() {
        assertEquals("hi-IN", AssistantResponseLanguagePolicy.resolve("आप कैसे हैं?", "en-US"))
        assertEquals("ta-IN", AssistantResponseLanguagePolicy.resolve("நீங்கள் எப்படி இருக்கிறீர்கள்?", "en-US"))
    }

    @Test fun RequestsWithoutSupportedScriptsKeepTheSelectedLanguage() {
        assertEquals("te-IN", AssistantResponseLanguagePolicy.resolve("How are you?", "te-IN"))
        assertEquals("en-US", AssistantResponseLanguagePolicy.resolve("How are you?", " "))
    }

    @Test fun detectedLanguageOverridesScriptAndAutomaticFallback() {
        assertEquals("te-IN", AssistantResponseLanguagePolicy.resolve("How are you?", "auto", "te-IN"))
        assertEquals("hi-IN", AssistantResponseLanguagePolicy.resolve("open youtube", "en-US", "hi-IN"))
    }

    @Test fun automaticModeDetectsAllSupportedScriptsAndNeverReturnsAutoAsResponseLocale() {
        assertEquals("te-IN", AssistantResponseLanguagePolicy.resolve("నమస్కారం", "auto"))
        assertEquals("hi-IN", AssistantResponseLanguagePolicy.resolve("नमस्ते", "auto"))
        assertEquals("ta-IN", AssistantResponseLanguagePolicy.resolve("வணக்கம்", "auto"))
        assertEquals("en-US", AssistantResponseLanguagePolicy.resolve("open youtube", "auto"))
    }

    @Test fun ExplicitReplyLanguageOverridesTheSelectedLanguage() {
        assertEquals(
            "te-IN",
            AssistantResponseLanguagePolicy.resolve("Please answer in Telugu.", "en-US", "hi-IN")
        )
        assertEquals("ta-IN", AssistantResponseLanguagePolicy.requestedResponseLanguageTag("Reply in Tamil from now on."))
    }
}
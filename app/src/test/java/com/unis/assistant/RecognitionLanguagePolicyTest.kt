package com.unis.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecognitionLanguagePolicyTest {
    @Test fun recognitionDefaultsToAutomaticIndependentlyOfAssistantLanguage() {
        assertEquals("voice_recognition_language", RecognitionLanguagePolicy.RECOGNITION_LANGUAGE_PREFERENCE)
        assertEquals("auto", RecognitionLanguagePolicy.DEFAULT_RECOGNITION_LANGUAGE_TAG)
        assertEquals("auto", RecognitionLanguagePolicy.resolveLanguageTag(
            RecognitionLanguagePolicy.DEFAULT_RECOGNITION_LANGUAGE_TAG
        ))
        assertTrue(RecognitionLanguagePolicy.shouldUseAutomaticDetection(
            RecognitionLanguagePolicy.DEFAULT_RECOGNITION_LANGUAGE_TAG,
            true
        ))
    }

    @Test fun detectedLanguagesAreNormalizedOnlyWhenConfidentAndSupported() {
        assertEquals("te-IN", RecognitionLanguagePolicy.detectedLanguageTag("te-IN", 2))
        assertEquals("hi-IN", RecognitionLanguagePolicy.detectedLanguageTag("hi", 3))
        assertEquals("ta-IN", RecognitionLanguagePolicy.detectedLanguageTag("ta_IN", 2))
        assertEquals("en-US", RecognitionLanguagePolicy.detectedLanguageTag("en-GB", 2))
        assertEquals(null, RecognitionLanguagePolicy.detectedLanguageTag("te-IN", 1))
        assertEquals(null, RecognitionLanguagePolicy.detectedLanguageTag("fr-FR", 3))
    }

    @Test fun automaticRecognitionDoesNotPinTheSystemLocaleWhenDetectionIsUnavailable() {
        assertEquals("auto", RecognitionLanguagePolicy.resolveLanguageTag("auto"))
        assertEquals("auto", RecognitionLanguagePolicy.resolveLanguageTag(null))
        assertFalse(RecognitionLanguagePolicy.shouldConstrainRecognitionLanguage("auto"))
        assertFalse(RecognitionLanguagePolicy.shouldUseAutomaticDetection("auto", false))
        assertTrue(RecognitionLanguagePolicy.shouldUseAutomaticDetection("auto", true))
    }

    @Test fun explicitLanguageRemainsConstrainedAndAutomaticDetectionIsDisabled() {
        assertEquals("te-IN", RecognitionLanguagePolicy.resolveLanguageTag("te-IN"))
        assertTrue(RecognitionLanguagePolicy.shouldConstrainRecognitionLanguage("te-IN"))
        assertFalse(RecognitionLanguagePolicy.shouldUseAutomaticDetection("te-IN", true))
    }

    @Test fun explicitLanguageIsPreservedInOfflineMode() {
        assertEquals("te-IN", RecognitionLanguagePolicy.resolveLanguageTag("te-IN"))
        assertTrue(RecognitionLanguagePolicy.shouldConstrainRecognitionLanguage("te-IN"))
        assertFalse(RecognitionLanguagePolicy.shouldUseAutomaticDetection("te-IN", false))
    }

    @Test fun supportedNonEnglishLanguagesStaySelectedForRecognition() {
        listOf("hi-IN", "ta-IN", "te-IN").forEach { language ->
            assertEquals(language, RecognitionLanguagePolicy.resolveLanguageTag(language))
            assertTrue(RecognitionLanguagePolicy.shouldConstrainRecognitionLanguage(language))
            assertFalse(RecognitionLanguagePolicy.shouldUseAutomaticDetection(language, true))
        }
    }
}
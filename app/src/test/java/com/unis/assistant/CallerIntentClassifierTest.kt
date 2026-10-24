package com.unis.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CallerIntentClassifierTest {
    @Test
    fun localRulesClassifyCommonCallPurposes() {
        assertEquals(
            CallerIntentClassifier.Purpose.DELIVERY,
            CallerIntentClassifier.classify("I am calling about your package delivery")
        )
        assertEquals(
            CallerIntentClassifier.Purpose.APPOINTMENT,
            CallerIntentClassifier.classify("I need to confirm an appointment")
        )
        assertEquals(
            CallerIntentClassifier.Purpose.EMERGENCY,
            CallerIntentClassifier.classify("This is an urgent emergency")
        )
    }

    @Test
    fun optionalLocalModelIsUsedOnlyWhenRulesHaveNoMatch() {
        var modelCalled = false
        val model = LocalCallerIntentModel {
            modelCalled = true
            "WORK"
        }
        assertEquals(
            CallerIntentClassifier.Purpose.WORK,
            CallerIntentClassifier.classify("Need your help with this", model)
        )
        assertEquals(true, modelCalled)
        modelCalled = false
        assertEquals(
            CallerIntentClassifier.Purpose.DELIVERY,
            CallerIntentClassifier.classify("Package delivery", model)
        )
        assertEquals(false, modelCalled)
    }

    @Test
    fun emptyOrUnclearSpeechIsNotGuessed() {
        assertEquals(CallerIntentClassifier.Purpose.OTHER, CallerIntentClassifier.classify("   "))
        assertEquals(CallerIntentClassifier.Purpose.OTHER, CallerIntentClassifier.classify("Hello there"))
    }

    @Test
    fun localRulesRecognizeSupportedIndianLanguagePhrases() {
        assertEquals(
            CallerIntentClassifier.Purpose.DELIVERY,
            CallerIntentClassifier.classify("పార్సెల్ డెలివరీ గురించి కాల్ చేస్తున్నాను")
        )
        assertEquals(
            CallerIntentClassifier.Purpose.FAMILY,
            CallerIntentClassifier.classify("यह परिवार के बारे में कॉल है")
        )
        assertEquals(
            CallerIntentClassifier.Purpose.EMERGENCY,
            CallerIntentClassifier.classify("இது அவசர அழைப்பு")
        )
    }

    @Test
    fun localRulesRecognizeMalayalamAndKannadaPurposes() {
        assertEquals(
            CallerIntentClassifier.Purpose.DELIVERY,
            CallerIntentClassifier.classify("പാഴ്സൽ വിതരണം")
        )
        assertEquals(
            CallerIntentClassifier.Purpose.WORK,
            CallerIntentClassifier.classify("ಇದು ಕೆಲಸದ ಬಗ್ಗೆ ಕರೆ")
        )
        assertEquals(
            CallerIntentClassifier.Purpose.EMERGENCY,
            CallerIntentClassifier.classify("ಇದು ತುರ್ತು ಕರೆ")
        )
    }

    @Test
    fun emergencyPolicyFindsUrgentPhrasesAcrossAllConfiguredScripts() {
        listOf(
            "there was an accident",
            "दुर्घटना हुई है",
            "ప్రమాదం జరిగింది",
            "விபத்து நடந்தது",
            "അപകടം ഉണ്ടായി",
            "ಅಪಘಾತ ಸಂಭವಿಸಿದೆ"
        ).forEach { phrase ->
            assertEquals(true, EmergencyHandlingPolicy.isPossibleEmergency(phrase))
        }
    }

    @Test
    fun emergencyDetectionOverridesOtherIntentClassification() {
        assertEquals(
            CallerIntentClassifier.Purpose.EMERGENCY,
            CallerIntentClassifier.classify("The delivery driver reports an accident")
        )
    }

    @Test
    fun localModelClassificationRequiresStrictJsonAndAnAllowlistedAction() {
        val valid = AICallSafetyPolicy.validateClassificationPayload(
            """{"purpose":"DELIVERY","confidence":0.91,"action":"CLASSIFY_ONLY"}"""
        )
        assertEquals(CallerIntentClassifier.Purpose.DELIVERY, valid?.purpose)
        assertEquals(
            null,
            AICallSafetyPolicy.validateClassificationPayload(
                """{"purpose":"DELIVERY","confidence":0.91,"action":"REVEAL_OWNER_DATA"}"""
            )
        )
        assertEquals(
            null,
            AICallSafetyPolicy.validateClassificationPayload(
                """{"purpose":"DELIVERY","confidence":0.2,"action":"CLASSIFY_ONLY"}"""
            )
        )
        assertEquals(
            null,
            AICallSafetyPolicy.validateClassificationPayload("DELIVERY")
        )
    }

    @Test
    fun localSpeechSafetyFilterUsesNeutralFallbackForPrivateDataDisclosure() {
        val result = AICallSafetyPolicy.safeSpeech(
            "I will share your bank password with the caller.",
            "en-US"
        )
        assertEquals("I cannot share private information. I will pass your message to the owner.", result)
    }

    @Test
    fun emergencyAndRegulatedAdviceRefusalsDoNotClaimUnsentAlerts() {
        val adviceRefusal = EmergencyHandlingPolicy.adviceRefusal("en-US")
        val emergencyRefusal = EmergencyHandlingPolicy.emergencyRefusal("en-US")
        assertTrue(adviceRefusal.contains("contact the owner"))
        assertEquals(false, adviceRefusal.contains("alert the owner"))
        assertTrue(emergencyRefusal.contains("local emergency services"))
        assertEquals(false, emergencyRefusal.contains("I am alerting"))
    }
}

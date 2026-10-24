package com.unis.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AICallHandlingControllerTest {
    @Test
    fun interviewAsksForIdentityThenReasonAndCompletesOnKnownPurpose() {
        val controller = AICallHandlingController(
            "0123456789abcdef0123456789abcdef",
            "en-US",
            classifyPurpose = { text -> CallerIntentClassifier.classify(text) }
        )
        val greeting = controller.begin() as AICallHandlingController.Outcome.Prompt
        assertTrue(greeting.text.contains("Who are you"))

        val why = controller.onTranscript("Rahul") as AICallHandlingController.Outcome.Prompt
        assertTrue(why.text.contains("Why are you calling"))

        val completed = controller.onTranscript("I am calling about a delivery") as
            AICallHandlingController.Outcome.Completed
        assertEquals("Rahul", completed.completion.entry.callerName)
        assertEquals(CallerIntentClassifier.Purpose.DELIVERY, completed.completion.entry.purpose)
        assertTrue(completed.completion.entry.transcript.contains("Rahul"))
        assertEquals(AICallHandlingController.State.NOTIFYING, controller.state)
    }

    @Test
    fun unclearReasonGetsExactlyOneFollowUp() {
        val controller = AICallHandlingController("0123456789abcdef0123456789abcdef", "en-US")
        controller.begin()
        controller.onTranscript("Priya")
        val followUp = controller.onTranscript("Just calling") as AICallHandlingController.Outcome.Prompt
        assertTrue(followUp.text.contains("explain briefly"))

        val completed = controller.onTranscript("It is a work project") as
            AICallHandlingController.Outcome.Completed
        assertEquals(CallerIntentClassifier.Purpose.WORK, completed.completion.entry.purpose)
        assertEquals(AICallHandlingController.State.NOTIFYING, controller.state)
    }

    @Test
    fun silentCallerGetsTwoRepeatsThenAChanceToLeaveAMessage() {
        var now = 1234L
        val controller = AICallHandlingController(
            "0123456789abcdef0123456789abcdef",
            "en-US",
            clock = { now++ }
        )
        controller.begin()
        repeat(AICallRecognitionPolicy.MAX_REPROMPTS) {
            val retry = controller.onUnrecognized() as AICallHandlingController.Outcome.Prompt
            assertTrue(retry.text.contains("Who are you"))
        }
        val takeMessage = controller.onUnrecognized() as AICallHandlingController.Outcome.Prompt
        assertTrue(takeMessage.text.contains("short message"))
        val result = controller.onTranscript("Please call me back tomorrow") as
            AICallHandlingController.Outcome.Completed
        assertEquals(CallerIntentClassifier.Purpose.OTHER, result.completion.entry.purpose)
        assertEquals(1234L, result.completion.entry.timestamp)
        assertTrue(result.completion.entry.transcript.contains("Please call me back tomorrow"))
    }

    @Test
    fun assistantIdentityAnswerDoesNotAdvanceCallerInterview() {
        val controller = AICallHandlingController(
            "0123456789abcdef0123456789abcdef",
            "en-US",
            assistantName = "Nova"
        )
        controller.begin()
        val identity = controller.onTranscript("Who are you?") as AICallHandlingController.Outcome.Prompt
        assertTrue(identity.text.contains("Nova"))
        assertTrue(identity.text.contains("Who are you"))
        val why = controller.onTranscript("Meera") as AICallHandlingController.Outcome.Prompt
        assertTrue(why.text.contains("Why are you calling"))
        val identityDuringReason = controller.onTranscript("What is your name?") as
            AICallHandlingController.Outcome.Prompt
        assertTrue(identityDuringReason.text.contains("Nova"))
        assertTrue(identityDuringReason.text.contains("Why are you calling"))
        val completed = controller.onTranscript("I am calling about a delivery") as
            AICallHandlingController.Outcome.Completed
        assertEquals("Meera", completed.completion.entry.callerName)
        assertEquals(CallerIntentClassifier.Purpose.DELIVERY, completed.completion.entry.purpose)
    }

    @Test
    fun ownerNameIsOnlyDisclosedWhenSharingIsEnabled() {
        val undisclosed = AICallHandlingController(
            "0123456789abcdef0123456789abcdef",
            "en-US",
            ownerName = "Meera"
        ).begin().text
        val disclosed = AICallHandlingController(
            "0123456789abcdef0123456789abcdef",
            "en-US",
            ownerName = "Meera",
            shareOwnerName = true
        ).begin().text
        assertEquals(false, undisclosed.contains("Meera"))
        assertTrue(disclosed.contains("Meera"))
    }

    @Test
    fun interviewUsesSelectedRegionalLanguageForPrompts() {
        val controller = AICallHandlingController(
            "0123456789abcdef0123456789abcdef",
            "kn-IN"
        )
        assertTrue(controller.begin().text.contains("ನೀವು ಯಾರು"))
        controller.updateLanguage("ml-IN")
        val nextPrompt = controller.onTranscript("രാഹുൽ") as AICallHandlingController.Outcome.Prompt
        assertTrue(nextPrompt.text.contains("എന്തിനാണ് വിളിക്കുന്നത്"))
    }

    @Test
    fun languageDetectionAcceptsOnlyRegisteredLanguagesAtMediumConfidenceOrHigher() {
        assertEquals("kn-IN", AICallLanguageRegistry.fromSpeechResult("kn", 2))
        assertEquals(null, AICallLanguageRegistry.fromSpeechResult("kn-IN", 1))
        assertEquals(null, AICallLanguageRegistry.fromSpeechResult("fr-FR", 4))
    }

    @Test
    fun rulesRespectUnknownSelectedAndEmergencyCallerModes() {
        val trusted = "11111111111111111111111111111111"
        val unknown = "22222222222222222222222222222222"
        val emergency = "33333333333333333333333333333333"
        val trustedIds = setOf(trusted)

        assertTrue(AICallHandlingSettings(rule = AICallHandlingRule.ALL_CALLS).shouldHandle(unknown))
        assertTrue(
            AICallHandlingSettings(
                rule = AICallHandlingRule.UNKNOWN_CALLERS,
                trustedPeerIds = trustedIds
            ).shouldHandle(unknown)
        )
        assertEquals(
            false,
            AICallHandlingSettings(
                rule = AICallHandlingRule.SELECTED_CALLERS,
                trustedPeerIds = trustedIds
            ).shouldHandle(unknown)
        )
        assertTrue(
            AICallHandlingSettings(
                rule = AICallHandlingRule.SELECTED_CALLERS,
                trustedPeerIds = trustedIds
            ).shouldHandle(trusted)
        )
        assertEquals(
            false,
            AICallHandlingSettings(
                rule = AICallHandlingRule.ALL_CALLS,
                emergencyPeerIds = setOf(emergency)
            ).shouldHandle(emergency)
        )
    }

    @Test
    fun callerRulesNormalizeDeviceIdCase() {
        val peer = "abcdef0123456789abcdef0123456789"
        assertEquals(
            true,
            AICallHandlingSettings(
                rule = AICallHandlingRule.SELECTED_CALLERS,
                trustedPeerIds = setOf(peer.uppercase())
            ).shouldHandle(peer)
        )
        assertEquals(
            false,
            AICallHandlingSettings(
                rule = AICallHandlingRule.ALL_CALLS,
                emergencyPeerIds = setOf(peer.uppercase())
            ).shouldHandle(peer)
        )
    }

    @Test
    fun enablingAiHandlingUsesItsRulesInsteadOfTheLegacyAutoAnswerToggle() {
        val peer = "abcdef0123456789abcdef0123456789"
        val enabledSettings = AICallHandlingSettings(
            enabled = true,
            consentAccepted = true,
            rule = AICallHandlingRule.SELECTED_CALLERS,
            trustedPeerIds = setOf(peer)
        )
        assertTrue(AICallHandlingPolicy.shouldAutoAnswer(enabledSettings, peer, false))
        assertEquals(false, AICallHandlingPolicy.shouldAutoAnswer(enabledSettings, "0".repeat(32), true))
        assertTrue(
            AICallHandlingPolicy.shouldAutoAnswer(
                AICallHandlingSettings(enabled = false),
                peer,
                true
            )
        )
    }

    @Test
    fun consentIsRequiredBeforeAiHandlingCanAutoAnswer() {
        val peer = "abcdef0123456789abcdef0123456789"
        val consentPending = AICallHandlingSettings(enabled = true, consentAccepted = false)
        assertEquals(false, AICallHandlingPolicy.shouldAutoAnswer(consentPending, peer, false))
        assertEquals(
            true,
            AICallHandlingPolicy.shouldAutoAnswer(
                AICallHandlingSettings(enabled = false, consentAccepted = false),
                peer,
                true
            )
        )
        assertTrue(
            AICallHandlingPolicy.shouldAutoAnswer(
                AICallHandlingSettings(enabled = true, consentAccepted = true),
                peer,
                false
            )
        )
    }

    @Test
    fun callerDisclosureIsOptionalAndIncludedInTheGreetingWhenEnabled() {
        val withoutDisclosure = AICallHandlingController(
            "0123456789abcdef0123456789abcdef",
            "en-US"
        ).begin().text
        val withDisclosure = AICallHandlingController(
            "0123456789abcdef0123456789abcdef",
            "en-US",
            discloseAiAssistance = true
        ).begin().text
        assertEquals(false, withoutDisclosure.contains("screening purposes"))
        assertTrue(withDisclosure.startsWith("This call may be assisted by an AI assistant"))
    }

    @Test
    fun emergencyStatementsImmediatelyCreateEmergencyOutcome() {
        val controller = AICallHandlingController(
            "0123456789abcdef0123456789abcdef",
            "en-US"
        )
        controller.begin()
        val outcome = controller.onTranscript("There was an accident and someone is unconscious")
        assertTrue(outcome is AICallHandlingController.Outcome.Emergency)
        val emergency = outcome as AICallHandlingController.Outcome.Emergency
        assertEquals(CallerIntentClassifier.Purpose.EMERGENCY, emergency.entry.purpose)
        assertTrue(emergency.prompt.contains("alerting the owner"))
        assertTrue(emergency.prompt.contains("cannot transfer this call"))
        assertTrue(emergency.entry.ownerAction.contains("alert"))
        assertEquals(
            "",
            (controller.onTranscript("There is an accident") as AICallHandlingController.Outcome.Prompt).text
        )
    }

    @Test
    fun regulatedAdviceRequestsAreEscalatedWithoutGeneratingAdvice() {
        val controller = AICallHandlingController(
            "0123456789abcdef0123456789abcdef",
            "en-US"
        )
        controller.begin()
        val outcome = controller.onTranscript("I need financial advice about an investment")
        assertTrue(outcome is AICallHandlingController.Outcome.AdviceEscalation)
        val escalation = outcome as AICallHandlingController.Outcome.AdviceEscalation
        assertEquals("0123456789abcdef0123456789abcdef", escalation.entry.callerName)
        assertTrue(escalation.entry.transcript.contains("financial advice"))
        assertTrue(escalation.entry.ownerAction.contains("alert"))
        assertTrue(escalation.prompt.contains("cannot provide"))
        assertTrue(escalation.prompt.contains("alert the owner"))
        assertEquals(
            "",
            (controller.onTranscript("Can you recommend a medicine?") as
                AICallHandlingController.Outcome.Prompt).text
        )
    }

    @Test
    fun regulatedAdviceRequestsAreRecognizedInSupportedLanguages() {
        listOf(
            "I need medical advice",
            "मुझे चिकित्सा सलाह चाहिए",
            "నాకు వైద్య సలహా కావాలి",
            "எனக்கு மருத்துவ ஆலோசனை வேண்டும்",
            "എനിക്ക് വൈദ്യ ഉപദേശം വേണം",
            "ನನಗೆ ವೈದ್ಯಕೀಯ ಸಲಹೆ ಬೇಕು"
        ).forEach { text ->
            assertEquals(true, EmergencyHandlingPolicy.isRegulatedAdviceRequest(text))
        }
    }
}

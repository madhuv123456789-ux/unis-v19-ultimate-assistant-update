package com.unis.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OverlayConversationPolicyTest {
    @Test
    fun finalRecognitionWinsAndPartialTextIsOnlyFallback() {
        assertEquals("open maps", OverlayConversationPolicy.selectRecognizedCommand(
            listOf(" open maps ", "open"),
            null,
            "partial"
        ))
        assertEquals("open maps", OverlayConversationPolicy.selectRecognizedCommand(
            listOf(""),
            null,
            " open maps "
        ))
        assertEquals("", OverlayConversationPolicy.selectRecognizedCommand(null, null, "  "))
    }

    @Test
    fun selectsHighestConfidenceRecognitionWhenScoresAreAvailable() {
        assertEquals(
            "open settings",
            OverlayConversationPolicy.selectRecognizedCommand(
                listOf("open system", "open settings"),
                floatArrayOf(0.42f, 0.91f),
                "open"
            )
        )
    }

    @Test
    fun ignoresInvalidConfidenceScoresAndKeepsRecognizerOrdering() {
        assertEquals(
            "open maps",
            OverlayConversationPolicy.selectRecognizedCommand(
                listOf("open maps", "open mail"),
                floatArrayOf(-1f, Float.NaN),
                null
            )
        )
    }

    @Test
    fun conversationalQuestionsKeepTheOverlayListening() {
        assertTrue(OverlayConversationPolicy.shouldContinueAfterResponse("How are you?"))
        assertTrue(OverlayConversationPolicy.shouldContinueAfterResponse("Who are you"))
        assertTrue(OverlayConversationPolicy.shouldContinueAfterResponse("హలో"))
        assertTrue(OverlayConversationPolicy.shouldContinueAfterResponse("నువ్వు ఎవరు"))
    }

    @Test
    fun recognizesIdentityQuestionsForOverlayOwnedReplies() {
        assertTrue(OverlayConversationPolicy.isIdentityQuestion("Who are you?"))
        assertTrue(OverlayConversationPolicy.isIdentityQuestion("Who r u"))
        assertTrue(OverlayConversationPolicy.isIdentityQuestion("నువ్వు ఎవరు"))
        assertFalse(OverlayConversationPolicy.isIdentityQuestion("How are you?"))
    }

    @Test
    fun recognizesNaturalAssistantStopCommands() {
        listOf(
            "You can leave now.",
            "You can leave",
            "leave",
            "you can stop it",
            "stop it",
            "stop the live conversation",
            "stop live mode",
            "end the conversation",
            "go back to avatar",
            "return to avatar",
            "stop now!",
            "you can go back",
            "go home",
            "stop listening",
            "hide yourself",
            "please hide the overlay",
            "close the assistant"
        ).forEach { command ->
            assertTrue(command, OverlayConversationPolicy.isAssistantStopCommand(command))
        }
    }

    @Test
    fun doesNotTreatOtherStopActionsAsAssistantExitCommands() {
        listOf(
            "stop the music",
            "stop the timer",
            "go back to settings",
            "hide the notification",
            "I think you can leave now",
            "How do I stop a conversation?"
        ).forEach { command ->
            assertFalse(command, OverlayConversationPolicy.isAssistantStopCommand(command))
        }
    }

    @Test
    fun oneShotActionsCloseAfterTheyComplete() {
        assertFalse(OverlayConversationPolicy.shouldContinueAfterResponse("Open YouTube"))
        assertFalse(OverlayConversationPolicy.shouldContinueAfterResponse("Could you open YouTube?"))
        assertFalse(OverlayConversationPolicy.shouldContinueAfterResponse("Play music"))
        assertFalse(OverlayConversationPolicy.shouldContinueAfterResponse("పాటలు ప్లే చేయి"))
    }

    @Test
    fun liveConversationKeepsOverlayRecognitionFromCompetingForTheMicrophone() {
        assertFalse(OverlayConversationPolicy.shouldStartOverlayRecognition(true))
        assertTrue(OverlayConversationPolicy.shouldStartOverlayRecognition(false))
    }

    @Test
    fun overlayNoInputClosesOnlyAnActiveReadyNonCallSession() {
        assertTrue(
            OverlayConversationPolicy.shouldCloseOverlayAfterNoInput(
                sessionActive = true,
                commandListening = true,
                recognizerReady = true,
                incomingCallActive = false
            )
        )
        assertFalse(
            OverlayConversationPolicy.shouldCloseOverlayAfterNoInput(
                sessionActive = false,
                commandListening = true,
                recognizerReady = true,
                incomingCallActive = false
            )
        )
        assertFalse(
            OverlayConversationPolicy.shouldCloseOverlayAfterNoInput(
                sessionActive = true,
                commandListening = true,
                recognizerReady = true,
                incomingCallActive = true
            )
        )
    }
}

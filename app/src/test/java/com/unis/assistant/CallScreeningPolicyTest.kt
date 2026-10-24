package com.unis.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CallScreeningPolicyTest {
    @Test
    fun roleAndFeatureMustBothBeEnabledBeforeApplyingLocalBlockList() {
        val blocked = setOf("+14155550123")
        assertEquals(
            CallScreeningDecisionPolicy.Decision.ALLOW,
            CallScreeningDecisionPolicy.decide(false, true, "+14155550123", emptySet(), blocked)
        )
        assertEquals(
            CallScreeningDecisionPolicy.Decision.ALLOW,
            CallScreeningDecisionPolicy.decide(true, false, "+14155550123", emptySet(), blocked)
        )
        assertEquals(
            CallScreeningDecisionPolicy.Decision.BLOCK,
            CallScreeningDecisionPolicy.decide(true, true, "+1 (415) 555-0123", emptySet(), blocked)
        )
    }

    @Test
    fun localAllowListAndUnknownNumbersAreAllowed() {
        assertEquals(
            CallScreeningDecisionPolicy.Decision.ALLOW,
            CallScreeningDecisionPolicy.decide(
                true, true, "+14155550123", setOf("+1 415 555 0123"), emptySet()
            )
        )
        assertEquals(
            CallScreeningDecisionPolicy.Decision.ALLOW,
            CallScreeningDecisionPolicy.decide(true, true, null, emptySet(), emptySet())
        )
        assertEquals(
            CallScreeningDecisionPolicy.Decision.ALLOW,
            CallScreeningDecisionPolicy.decide(true, true, "+14155550124", emptySet(), emptySet())
        )
    }

    @Test
    fun blockListTakesPriorityWhenNumberAppearsInBothLists() {
        assertEquals(
            CallScreeningDecisionPolicy.Decision.BLOCK,
            CallScreeningDecisionPolicy.decide(
                true, true, "+14155550123", setOf("+14155550123"), setOf("+14155550123")
            )
        )
    }

    @Test
    fun screeningResponseIsSentAtMostOnce() {
        val responses = mutableListOf<CallScreeningDecisionPolicy.Decision>()
        val responder = CallScreeningRespondOnce(responses::add)
        assertTrue(responder.send(CallScreeningDecisionPolicy.Decision.ALLOW))
        assertFalse(responder.send(CallScreeningDecisionPolicy.Decision.BLOCK))
        assertEquals(listOf(CallScreeningDecisionPolicy.Decision.ALLOW), responses)
    }

    @Test
    fun onlySupportedAnnouncementLanguagesArePersisted() {
        assertEquals("en-US", normalizeCallScreeningLanguage("en-US"))
        assertEquals("hi-IN", normalizeCallScreeningLanguage("hi-IN"))
        assertEquals("te-IN", normalizeCallScreeningLanguage("te-IN"))
        assertEquals("ta-IN", normalizeCallScreeningLanguage("ta-IN"))
        assertEquals("en-US", normalizeCallScreeningLanguage("fr-FR"))
    }
}

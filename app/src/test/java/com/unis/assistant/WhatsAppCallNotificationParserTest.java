package com.unis.assistant;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class WhatsAppCallNotificationParserTest {
    @Test
    public void detectsOngoingIncomingCall() {
        assertTrue(WhatsAppCallNotificationParser.isIncomingCall(
                true, "Incoming voice call"));
        assertTrue(WhatsAppCallNotificationParser.isIncomingCall(
                true, "Incoming video call"));
        assertTrue(WhatsAppCallNotificationParser.isIncomingCall(
                true, "WhatsApp voice call", true));
    }

    @Test
    public void ignoresEndedAndNonIncomingCalls() {
        assertFalse(WhatsAppCallNotificationParser.isIncomingCall(
                false, "Incoming voice call"));
        assertFalse(WhatsAppCallNotificationParser.isIncomingCall(
                true, "Missed voice call"));
        assertFalse(WhatsAppCallNotificationParser.isIncomingCall(
                true, "Calling…"));
        assertFalse(WhatsAppCallNotificationParser.isIncomingCall(
                true, "New message"));
    }

    @Test
    public void usesNotificationTitleAndExtractsPhoneNumber() {
        assertEquals("Maya", WhatsAppCallNotificationParser.callerLabel(
                "Maya", "Incoming voice call"));
        assertEquals("+1 555 123 4567",
                WhatsAppCallNotificationParser.extractPhoneNumber(
                        "Incoming call from +1 555 123 4567"));
        assertEquals("Unknown caller", WhatsAppCallNotificationParser.callerLabel(
                "Incoming voice call", "Incoming voice call"));
        assertTrue(WhatsAppCallNotificationParser.hasIncomingCallActions(
                new String[]{"Answer", "Decline"}));
        assertFalse(WhatsAppCallNotificationParser.hasIncomingCallActions(
                new String[]{"Hang up"}));
        assertEquals(0, WhatsAppCallNotificationParser.findCallActionIndex(
                new String[]{"Answer", "Decline"}, true));
        assertEquals(1, WhatsAppCallNotificationParser.findCallActionIndex(
                new String[]{"Answer", "Decline"}, false));
        assertEquals(0, WhatsAppCallNotificationParser.findCallActionIndex(
                new String[]{"స్వీకరించు", "తిరస్కరించు"}, true));
        assertEquals(1, WhatsAppCallNotificationParser.findCallActionIndex(
                new String[]{"స్వీకరించు", "తిరస్కరించు"}, false));
        assertEquals(-1, WhatsAppCallNotificationParser.findCallActionIndex(
                new String[]{"Open"}, true));
        assertTrue(WhatsAppCallNotificationParser.explicitlyTargetsWhatsAppCall(
                "Answer my WhatsApp call"));
        assertTrue(WhatsAppCallNotificationParser.explicitlyTargetsWhatsAppCall(
                "answer my Whats App call"));
        assertFalse(WhatsAppCallNotificationParser.explicitlyTargetsWhatsAppCall(
                "answer my call"));
    }
}

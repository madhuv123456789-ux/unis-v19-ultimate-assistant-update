package com.unis.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class IncomingCallRetryPolicyTest {

    @Test
    public void boundsConsecutiveCallListenerFailures() {
        assertFalse(IncomingCallRetryPolicy.shouldRetryAfterFailure(0));
        assertTrue(IncomingCallRetryPolicy.shouldRetryAfterFailure(1));
        assertTrue(IncomingCallRetryPolicy.shouldRetryAfterFailure(IncomingCallRetryPolicy.MAX_CONSECUTIVE_FAILURES));
        assertFalse(IncomingCallRetryPolicy.shouldRetryAfterFailure(IncomingCallRetryPolicy.MAX_CONSECUTIVE_FAILURES + 1));
    }

    @Test
    public void failureBackoffGrowsAndCaps() {
        assertEquals(500L, IncomingCallRetryPolicy.failureDelayMillis(1));
        assertEquals(1000L, IncomingCallRetryPolicy.failureDelayMillis(2));
        assertEquals(8000L, IncomingCallRetryPolicy.failureDelayMillis(5));
        assertEquals(8000L, IncomingCallRetryPolicy.failureDelayMillis(10));
    }
}

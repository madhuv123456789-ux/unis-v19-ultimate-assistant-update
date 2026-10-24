package com.unis.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class BackendRetryPolicyTest {
    @Test
    public void allowsTimeForBackendProviderTimeoutAndResponse() {
        assertEquals(75000L, BackendRetryPolicy.ONLINE_RESPONSE_DEADLINE_MS);
    }

    @Test
    public void retriesOnlyRequestTimeoutAndTooEarlyResponses() {
        assertTrue(BackendRetryPolicy.shouldRetryResponse(408));
        assertTrue(BackendRetryPolicy.shouldRetryResponse(425));
        assertFalse(BackendRetryPolicy.shouldRetryResponse(429));
        assertFalse(BackendRetryPolicy.shouldRetryResponse(500));
        assertFalse(BackendRetryPolicy.shouldRetryResponse(502));
        assertFalse(BackendRetryPolicy.shouldRetryResponse(503));
        assertFalse(BackendRetryPolicy.shouldRetryResponse(504));
    }
}

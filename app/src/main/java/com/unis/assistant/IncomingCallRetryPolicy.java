package com.unis.assistant;

public final class IncomingCallRetryPolicy {
    public static final int MAX_CONSECUTIVE_FAILURES = 5;
    public static final long NORMAL_RELISTEN_DELAY_MS = 900L;
    private static final long INITIAL_FAILURE_DELAY_MS = 500L;
    private static final long MAX_FAILURE_DELAY_MS = 8000L;

    private IncomingCallRetryPolicy() {
    }

    public static boolean shouldRetryAfterFailure(int consecutiveFailures) {
        return consecutiveFailures > 0 && consecutiveFailures <= MAX_CONSECUTIVE_FAILURES;
    }

    public static long failureDelayMillis(int consecutiveFailures) {
        int exponent = Math.max(0, Math.min(consecutiveFailures - 1, 4));
        return Math.min(INITIAL_FAILURE_DELAY_MS << exponent, MAX_FAILURE_DELAY_MS);
    }
}

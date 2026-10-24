package com.unis.assistant;

public final class BackendRetryPolicy {
    public static final long ONLINE_RESPONSE_DEADLINE_MS = 75_000L;

    private BackendRetryPolicy() {
    }

    public static boolean shouldRetryResponse(int statusCode) {
        return statusCode == 408 || statusCode == 425;
    }
}

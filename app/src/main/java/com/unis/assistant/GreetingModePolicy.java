package com.unis.assistant;

public final class GreetingModePolicy {
    private GreetingModePolicy() {
    }

    public static boolean shouldTriggerGreeting(boolean avatarModeEnabled, boolean chatModeSilent) {
        return avatarModeEnabled && !chatModeSilent;
    }
}

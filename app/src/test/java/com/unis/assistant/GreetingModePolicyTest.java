package com.unis.assistant;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class GreetingModePolicyTest {
    @Test
    public void avatarModeAllowsGreeting() {
        assertTrue(GreetingModePolicy.shouldTriggerGreeting(true, false));
    }

    @Test
    public void chatModeBlocksGreeting() {
        assertFalse(GreetingModePolicy.shouldTriggerGreeting(false, true));
        assertFalse(GreetingModePolicy.shouldTriggerGreeting(true, true));
    }
}

package com.unis.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class AppLaunchCommandMatcherTest {
    @Test
    public void extractsDirectAndPoliteAppLaunchRequests() {
        assertEquals("YouTube", AppLaunchCommandMatcher.target("open YouTube"));
        assertEquals("YouTube", AppLaunchCommandMatcher.target("Please open YouTube."));
        assertEquals("YouTube", AppLaunchCommandMatcher.target("Can you open YouTube for me?"));
        assertEquals("YouTube", AppLaunchCommandMatcher.target("Hey UNIS, could you open YouTube please?"));
        assertEquals("YouTube", AppLaunchCommandMatcher.target("I am asking you to open YouTube"));
        assertEquals("YouTube", AppLaunchCommandMatcher.target("open YouTube on my phone"));
        assertEquals("YouTube", AppLaunchCommandMatcher.target("open YouTube on this device"));
    }

    @Test
    public void doesNotTreatConversationAsAnAppLaunch() {
        assertNull(AppLaunchCommandMatcher.target("Can you explain how YouTube works?"));
        assertNull(AppLaunchCommandMatcher.target("I like opening YouTube"));
        assertNull(AppLaunchCommandMatcher.target("open"));
        assertNull(AppLaunchCommandMatcher.target(null));
    }
}

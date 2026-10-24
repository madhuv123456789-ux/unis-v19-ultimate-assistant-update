package com.unis.assistant;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class HomeNavigationCommandMatcherTest {
    @Test
    public void recognizesRequestedHomeCommands() {
        assertTrue(HomeNavigationCommandMatcher.matches("go home"));
        assertTrue(HomeNavigationCommandMatcher.matches("go to home screen"));
        assertTrue(HomeNavigationCommandMatcher.matches("Hey Eunice, go home"));
        assertTrue(HomeNavigationCommandMatcher.matches("Hey UNIS go to the home screen"));
        assertTrue(HomeNavigationCommandMatcher.matches("please take me back to my home page"));
    }

    @Test
    public void doesNotMatchGreetingsOrUnrelatedRequests() {
        assertFalse(HomeNavigationCommandMatcher.matches("Hey Eunice"));
        assertFalse(HomeNavigationCommandMatcher.matches("Tell me about the home screen"));
        assertFalse(HomeNavigationCommandMatcher.matches("Open YouTube"));
        assertFalse(HomeNavigationCommandMatcher.matches(null));
    }
}

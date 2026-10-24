package com.unis.assistant;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ImageSearchPolicyTest {
    @Test
    public void searchesForExplicitImageRequestsAndVisualQuestions() {
        assertTrue(ImageSearchPolicy.shouldSearch("Show me photos of Mars"));
        assertTrue(ImageSearchPolicy.shouldSearch("Who is Ada Lovelace?"));
        assertTrue(ImageSearchPolicy.shouldSearch("Tell me about the Eiffel Tower"));
        assertTrue(ImageSearchPolicy.shouldSearch("What does a blue whale look like?"));
        assertTrue(ImageSearchPolicy.shouldSearch("Explain how a volcano forms"));
        assertTrue(ImageSearchPolicy.shouldSearch("How does photosynthesis work?"));
        assertTrue(ImageSearchPolicy.shouldSearch("How do volcanoes form?"));
        assertTrue(ImageSearchPolicy.shouldSearch("What causes the northern lights?"));
        assertTrue(ImageSearchPolicy.shouldSearch("Where does a polar bear live?"));
        assertTrue(ImageSearchPolicy.shouldSearch("ताजमहल की तस्वीरें दिखाओ"));
        assertTrue(ImageSearchPolicy.shouldSearch("తాజ్ మహల్ గురించి చెప్పండి"));
    }

    @Test
    public void skipsRoutineAndNonVisualRequests() {
        assertFalse(ImageSearchPolicy.shouldSearch("What time is it?"));
        assertFalse(ImageSearchPolicy.shouldSearch("Translate good morning into Telugu"));
        assertFalse(ImageSearchPolicy.shouldSearch("Calculate 17 times 24"));
        assertFalse(ImageSearchPolicy.shouldSearch("How do I set an alarm?"));
        assertFalse(ImageSearchPolicy.shouldSearch("Find the weather forecast for Mumbai"));
        assertFalse(ImageSearchPolicy.shouldSearch("What is my current location?"));
        assertFalse(ImageSearchPolicy.shouldSearch("Find the latest score"));
        assertFalse(ImageSearchPolicy.shouldSearch("How do I reset my password?"));
        assertFalse(ImageSearchPolicy.shouldSearch("How can I pay my electricity bill?"));
        assertFalse(ImageSearchPolicy.shouldSearch(""));
        assertFalse(ImageSearchPolicy.shouldSearch(null));
    }

    @Test
    public void searchesForTheSubjectRatherThanTheWholeQuestion() {
        assertEquals("Ada Lovelace", ImageSearchPolicy.getSearchQuery("Who is Ada Lovelace?"));
        assertEquals("Eiffel Tower", ImageSearchPolicy.getSearchQuery("Tell me about the Eiffel Tower"));
        assertEquals("Mars", ImageSearchPolicy.getSearchQuery("Show me photos of Mars"));
        assertEquals("blue whale", ImageSearchPolicy.getSearchQuery("What does a blue whale look like?"));
        assertEquals("photosynthesis", ImageSearchPolicy.getSearchQuery("How does photosynthesis work?"));
        assertEquals("volcanoes", ImageSearchPolicy.getSearchQuery("How do volcanoes form?"));
        assertEquals("northern lights", ImageSearchPolicy.getSearchQuery("What causes the northern lights?"));
        assertEquals("polar bear", ImageSearchPolicy.getSearchQuery("Where does a polar bear live?"));
        assertEquals("", ImageSearchPolicy.getSearchQuery("What time is it?"));
    }

    @Test
    public void automaticContentSearchUsesTheQuestionAndRejectsInvalidLengths() {
        assertEquals("How do I make tea", ImageSearchPolicy.getSearchQueryForContent("How do I make tea?"));
        assertEquals("capital of Japan", ImageSearchPolicy.getSearchQueryForContent("What is the capital of Japan?"));
        assertEquals("", ImageSearchPolicy.getSearchQueryForContent("Create an image of a red fox"));
        assertEquals("", ImageSearchPolicy.getSearchQueryForContent("Generate a video of ocean waves"));
        assertEquals("", ImageSearchPolicy.getSearchQueryForContent("Hi"));
        assertEquals("", ImageSearchPolicy.getSearchQueryForContent("x".repeat(501)));
        assertEquals("", ImageSearchPolicy.getSearchQueryForContent(null));
    }

    @Test
    public void imageRequestsExtractSubjectsAndHandleMissingSubjects() {
        assertEquals("Taj Mahal", ImageSearchPolicy.getSearchQuery("Can you show me some images of the Taj Mahal?"));
        assertEquals("", ImageSearchPolicy.getSearchQuery("Can I show some images?"));
        assertEquals("I'll find relevant images and show them here.", ImageSearchPolicy.responseForImageRequest(
                "Show me images of Mars", "Sorry, I can't show images."));
        assertEquals("Sure. What would you like to see?", ImageSearchPolicy.responseForImageRequest(
                "Can I see some images?", "I cannot display images."));
        assertEquals("That is a normal answer.", ImageSearchPolicy.responseForImageRequest(
                "Show me images of Mars", "That is a normal answer."));
    }
}

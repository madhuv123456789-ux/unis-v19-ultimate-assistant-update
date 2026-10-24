package com.unis.assistant;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class MediaGenerationPolicyTest {
    @Test
    public void recognizesNaturalLanguageImageGenerationRequests() {
        assertEquals(MediaGenerationPolicy.Kind.IMAGE,
                MediaGenerationPolicy.classify("Create an image of a red fox"));
        assertEquals(MediaGenerationPolicy.Kind.IMAGE,
                MediaGenerationPolicy.classify("Generate a picture of my garden"));
        assertEquals(MediaGenerationPolicy.Kind.IMAGE,
                MediaGenerationPolicy.classify("Make an image"));
        assertEquals(MediaGenerationPolicy.Kind.IMAGE,
                MediaGenerationPolicy.classify("తాజ్ మహల్ చిత్రం రూపొందించు"));
    }

    @Test
    public void recognizesNaturalLanguageVideoGenerationRequests() {
        assertEquals(MediaGenerationPolicy.Kind.VIDEO,
                MediaGenerationPolicy.classify("Create a video showing ocean waves"));
        assertEquals(MediaGenerationPolicy.Kind.VIDEO,
                MediaGenerationPolicy.classify("Generate video of a city at night"));
        assertEquals(MediaGenerationPolicy.Kind.VIDEO,
                MediaGenerationPolicy.classify("ஒரு வீடியோ உருவாக்கு"));
    }

    @Test
    public void doesNotClassifyImageSearchOrInformationalRequestsAsGeneration() {
        assertEquals(MediaGenerationPolicy.Kind.NONE,
                MediaGenerationPolicy.classify("Show me images of Mars"));
        assertEquals(MediaGenerationPolicy.Kind.NONE,
                MediaGenerationPolicy.classify("Search for photos of the Taj Mahal"));
        assertEquals(MediaGenerationPolicy.Kind.NONE,
                MediaGenerationPolicy.classify("How do I create an image in an editor?"));
        assertEquals(MediaGenerationPolicy.Kind.NONE,
                MediaGenerationPolicy.classify("What is video generation?"));
        assertEquals(MediaGenerationPolicy.Kind.NONE,
                MediaGenerationPolicy.classify(""));
        assertEquals(MediaGenerationPolicy.Kind.NONE,
                MediaGenerationPolicy.classify(null));
    }
}

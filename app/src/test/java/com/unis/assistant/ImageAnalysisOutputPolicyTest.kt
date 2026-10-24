package com.unis.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageAnalysisOutputPolicyTest {
    @Test
    fun dimensionsAreOnlyIncludedForExplicitDimensionQuestions() {
        assertFalse(ImageAnalysisOutputPolicy.shouldIncludeDimensions(null))
        assertFalse(ImageAnalysisOutputPolicy.shouldIncludeDimensions("Describe what is visible"))
        assertFalse(ImageAnalysisOutputPolicy.shouldIncludeDimensions("What is in this picture?"))
        assertFalse(ImageAnalysisOutputPolicy.shouldIncludeDimensions("Show me pixel art"))
        assertTrue(ImageAnalysisOutputPolicy.shouldIncludeDimensions("What is the image resolution?"))
        assertTrue(ImageAnalysisOutputPolicy.shouldIncludeDimensions("How many pixels wide is this?"))
        assertTrue(ImageAnalysisOutputPolicy.shouldIncludeDimensions("What are the pixel dimensions?"))
        assertTrue(ImageAnalysisOutputPolicy.shouldIncludeDimensions("Is this 1080p?"))
    }

    @Test
    fun dimensionDescriptionUsesTheRequestedLanguage() {
        assertEquals(
            "Image resolution: 640 × 480 pixels.",
            ImageAnalysisOutputPolicy.dimensionsDescription(640, 480, "en-US")
        )
        assertEquals(
            "చిత్ర రిజల్యూషన్: 640 × 480 పిక్సెల్‌లు.",
            ImageAnalysisOutputPolicy.dimensionsDescription(640, 480, "te-IN")
        )
    }

    @Test
    fun liveResolutionContextIsProvidedOnlyForExplicitDimensionQuestions() {
        assertEquals(
            null,
            ImageAnalysisOutputPolicy.requestedDimensionsDescription(
                "Describe what you see",
                640,
                480,
                "en"
            )
        )
        assertEquals(
            "Image resolution: 640 × 480 pixels.",
            ImageAnalysisOutputPolicy.requestedDimensionsDescription(
                "What is the camera resolution?",
                640,
                480,
                "en"
            )
        )
        assertEquals(
            null,
            ImageAnalysisOutputPolicy.requestedDimensionsDescription(
                "What is the camera resolution?",
                0,
                0,
                "en"
            )
        )
    }
}

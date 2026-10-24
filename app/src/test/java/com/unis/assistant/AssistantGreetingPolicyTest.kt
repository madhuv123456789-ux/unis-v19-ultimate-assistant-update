package com.unis.assistant

import org.junit.Assert.assertEquals
import org.junit.Test

class AssistantGreetingPolicyTest {
    @Test
    fun usesTheSamePersonalizedGreetingForEachSupportedLanguage() {
        assertEquals(
            "Hello Veera. Good morning. How can I help you today?",
            AssistantGreetingPolicy.greeting("Veera", "en-US", 8)
        )
        assertEquals(
            "హలో Veera. శుభ మధ్యాహ్నం. నేను మీకు ఎలా సహాయం చేయగలను?",
            AssistantGreetingPolicy.greeting("Veera", "te-IN", 14)
        )
        assertEquals(
            "नमस्ते Veera। शुभ संध्या। मैं आपकी कैसे मदद कर सकता हूँ?",
            AssistantGreetingPolicy.greeting("Veera", "hi-IN", 19)
        )
        assertEquals(
            "வணக்கம் Veera. மதிய வணக்கம். நான் உங்களுக்கு எப்படி உதவ முடியும்?",
            AssistantGreetingPolicy.greeting("Veera", "ta-IN", 13)
        )
    }

    @Test
    fun defaultsMissingNamesAndLanguages() {
        assertEquals(
            "Hello Boss. Good evening. How can I help you today?",
            AssistantGreetingPolicy.greeting("  ", "auto", 18)
        )
    }
}

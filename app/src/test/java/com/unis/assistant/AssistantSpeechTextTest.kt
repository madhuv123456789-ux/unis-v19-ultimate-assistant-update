package com.unis.assistant

import org.junit.Assert.assertEquals
import org.junit.Test

class AssistantSpeechTextTest {
    @Test
    fun removesMarkdownSymbolsAndQuotesFromTeluguSpeech() {
        assertEquals(
            "యస్తరిస్ ఇది సమాధానం",
            AssistantSpeechText.clean("**యస్తరిస్** “ఇది” *సమాధానం*")
        )
    }

    @Test
    fun keepsLinkLabelButRemovesMarkupAndUrl() {
        assertEquals(
            "Open the UNIS website.",
            AssistantSpeechText.clean("Open the [UNIS website](https://example.com).")
        )
    }

    @Test
    fun removesQuoteMarksButPreservesEnglishContractions() {
        assertEquals(
            "I can't say asterisk.",
            AssistantSpeechText.clean("“I can't say *asterisk*.”")
        )
    }

    @Test
    fun removesMarkdownHeadingsListsAndCodeFences() {
        assertEquals(
            "Steps\nFirst item\nSecond item",
            AssistantSpeechText.clean("## Steps\n- First item\n- Second item\n```text\n```")
        )
    }
}

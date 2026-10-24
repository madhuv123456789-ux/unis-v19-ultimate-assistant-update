package com.unis.assistant

import org.junit.Assert.assertTrue
import org.junit.Test

class OnDeviceLanguageModelTest {
    @Test
    fun contentCreationUsesOnlyTheQuestionAndOfflineModelKnowledge() {
        val instruction = OnDeviceLanguageModel.systemInstruction("en-US")

        assertTrue(instruction.contains("current user request"))
        assertTrue(instruction.contains("do not use or claim access to saved notes"))
        assertTrue(instruction.contains("produce the requested content directly"))
        assertTrue(instruction.contains("clear placeholders"))
    }

    @Test
    fun contentCreationUsesTheSelectedResponseLanguage() {
        assertTrue(OnDeviceLanguageModel.systemInstruction("te-IN").contains("Answer in Telugu"))
    }
}

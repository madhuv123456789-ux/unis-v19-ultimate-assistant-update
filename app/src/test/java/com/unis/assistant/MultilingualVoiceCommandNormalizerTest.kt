package com.unis.assistant

import org.junit.Assert.assertEquals
import org.junit.Test

class MultilingualVoiceCommandNormalizerTest {
    @Test
    fun opensCommonAppsFromHindiTeluguAndTamil() {
        assertEquals("open YouTube", MultilingualVoiceCommandNormalizer.normalizeActionCommand("यूट्यूब खोलो"))
        assertEquals("open YouTube", MultilingualVoiceCommandNormalizer.normalizeActionCommand("ओपन करो यूट्यूब"))
        assertEquals("open WhatsApp", MultilingualVoiceCommandNormalizer.normalizeActionCommand("వాట్సాప్ తెరువు"))
        assertEquals("open YouTube", MultilingualVoiceCommandNormalizer.normalizeActionCommand("యూట్యూబ్ తెరవండి"))
        assertEquals("open YouTube", MultilingualVoiceCommandNormalizer.normalizeActionCommand("యూట్యూబ్ ఓపెన్ చేయి"))
        assertEquals("open YouTube", MultilingualVoiceCommandNormalizer.normalizeActionCommand("యూట్యూబ్‌ని ఓపెన్ చేయండి"))
        assertEquals("open YouTube", MultilingualVoiceCommandNormalizer.normalizeActionCommand("యూట్యూబ్ యాప్ ఓపెన్ చెయ్యండి"))
        assertEquals("open YouTube", MultilingualVoiceCommandNormalizer.normalizeActionCommand("ఓపెన్ చేయండి యూట్యూబ్"))
        assertEquals("open Settings", MultilingualVoiceCommandNormalizer.normalizeActionCommand("அமைப்புகள் திறக்கவும்"))
        assertEquals("open YouTube", MultilingualVoiceCommandNormalizer.normalizeActionCommand("யூடியூப் திறக்கவும்"))
        assertEquals("open YouTube", MultilingualVoiceCommandNormalizer.normalizeActionCommand("திறக்கவும் யூடியூப்"))
    }

    @Test
    fun opensAppsWithEnglishNamesAndNativeLanguageAction() {
        assertEquals("open YouTube", MultilingualVoiceCommandNormalizer.normalizeActionCommand("YouTube खोलो"))
        assertEquals("open YouTube", MultilingualVoiceCommandNormalizer.normalizeActionCommand("open chey YouTube"))
        assertEquals("open YouTube", MultilingualVoiceCommandNormalizer.normalizeActionCommand("YouTube app open cheyyandi"))
        assertEquals("open YouTube", MultilingualVoiceCommandNormalizer.normalizeActionCommand("YouTube திற"))
    }

    @Test
    fun normalizesLocalMusicCommandsInTeluguHindiAndTamil() {
        listOf(
            "పాట ప్లే చేయి",
            "మ్యూజిక్ ప్లే చేయండి",
            "गाना चलाओ",
            "संगीत चलाओ",
            "பாட்டு போடு",
            "இசை இயக்கு"
        ).forEach { phrase ->
            assertEquals(phrase, "play music", MultilingualVoiceCommandNormalizer.normalizeActionCommand(phrase))
        }
    }

    @Test
    fun normalizesLocalMixedLanguageMediaControls() {
        mapOf(
            "మ్యూజిక్ పాజ్ చేయి" to "pause music",
            "गाना रोक दो" to "pause music",
            "பாட்டை நிறுத்து" to "pause music",
            "music pause chey" to "pause music",
            "మ్యూజిక్ ఆపు" to "stop music",
            "म्यूजिक बंद करो" to "stop music",
            "அடுத்த பாடல்" to "next song",
            "తర్వాతి పాట" to "next song",
            "next paata" to "next song",
            "पिछला गाना" to "previous song",
            "வால்யூம் அதிகப்படுத்து" to "volume up",
            "volume penchu" to "volume up",
            "సౌండ్ తగ్గించు" to "volume down"
        ).forEach { (phrase, normalized) ->
            assertEquals(normalized, MultilingualVoiceCommandNormalizer.normalizeActionCommand(phrase))
        }
    }

    @Test
    fun translatesSmartHomeActionsAndCommonDeviceTypes() {
        assertEquals("turn on light", MultilingualVoiceCommandNormalizer.normalizeActionCommand("लाइट चालू करो"))
        assertEquals("turn off fan", MultilingualVoiceCommandNormalizer.normalizeActionCommand("ఫ్యాన్ ఆఫ్ చేయి"))
        assertEquals("turn on Kitchen light", MultilingualVoiceCommandNormalizer.normalizeActionCommand("Kitchen light ஆன் பண்ணு"))
    }

    @Test
    fun leavesUnmatchedConversationAndEnglishCommandsUnchanged() {
        assertEquals("How are you?", MultilingualVoiceCommandNormalizer.normalizeActionCommand("How are you?"))
        assertEquals("open YouTube", MultilingualVoiceCommandNormalizer.normalizeActionCommand("open YouTube"))
        assertEquals("turn on kitchen light", MultilingualVoiceCommandNormalizer.normalizeActionCommand("turn on kitchen light"))
    }
}

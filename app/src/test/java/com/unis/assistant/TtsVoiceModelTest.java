package com.unis.assistant;

import static org.junit.Assert.assertEquals;

import com.unis.assistant.tts.TtsVoiceModel;
import java.util.HashMap;
import java.util.Collections;
import java.util.Locale;
import java.util.Map;
import org.junit.Test;

public class TtsVoiceModelTest {
    @Test
    public void usesSavedGenderForSelectedLanguage() {
        Map<String, Integer> savedByLanguage = new HashMap<>();
        savedByLanguage.put("hi-in", 2);

        assertEquals(2, TtsVoiceModel.resolveGenderForLanguage("hi-IN", 1, savedByLanguage));
    }

    @Test
    public void fallsBackToDefaultGenderForUnknownLanguage() {
        assertEquals(1, TtsVoiceModel.resolveGenderForLanguage("fr-FR", 1, new HashMap<>()));
    }

    @Test
    public void detectsSupportedIndicScriptsAndPreservesSelectedLanguageWithoutThem() {
        assertEquals("hi-IN", TtsVoiceModel.detectLanguageTag("नमस्ते", "en-US"));
        assertEquals("te-IN", TtsVoiceModel.detectLanguageTag("నమస్కారం", "en-US"));
        assertEquals("ta-IN", TtsVoiceModel.detectLanguageTag("வணக்கம்", "en-US"));
        assertEquals("en-US", TtsVoiceModel.detectLanguageTag("Hello there", "en-US"));
        assertEquals("ta-IN", TtsVoiceModel.detectLanguageTag("123 !!!", "ta-IN"));
    }

    @Test
    public void dominantIndicScriptWinsAndSelectedLanguageBreaksTies() {
        assertEquals("te-IN", TtsVoiceModel.detectLanguageTag("नमस्ते నమస్కారం", "en-US"));
        assertEquals("hi-IN", TtsVoiceModel.detectLanguageTag("नमस्ते नमస్తే", "hi-IN"));
        assertEquals("ta-IN", TtsVoiceModel.detectLanguageTag("नமस्तே வணக்கம்", "ta-IN"));
    }

    @Test
    public void explicitAutomaticSelectionStaysNeutralAndUnknownValuesStillFallbackToFemale() {
        assertEquals(0, TtsVoiceModel.normalizeGender(0));
        assertEquals(1, TtsVoiceModel.normalizeGender(99));
    }

    @Test
    public void maleAndFemaleProfilesUseDistinctModeratePitchMultipliers() {
        assertEquals(0.85f, TtsVoiceModel.pitchForGender(TtsVoiceModel.Gender.MALE), 0.001f);
        assertEquals(1.15f, TtsVoiceModel.pitchForGender(TtsVoiceModel.Gender.FEMALE), 0.001f);
        assertEquals(1.0f, TtsVoiceModel.pitchForGender(TtsVoiceModel.Gender.DEFAULT), 0.001f);
    }

    @Test
    public void languageSpecificVoiceSelectionOverridesGlobalFallback() {
        Map<String, Integer> savedByLanguage = new HashMap<>();
        savedByLanguage.put("fr-fr", 1);
        savedByLanguage.put(TtsVoiceModel.GLOBAL_GENDER_KEY, 2);

        assertEquals(1, TtsVoiceModel.resolveGenderForLanguage("fr-FR", 1, savedByLanguage));
    }

    @Test
    public void legacyGlobalVoiceSelectionRemainsFallbackForUnconfiguredLanguage() {
        Map<String, Integer> savedByLanguage = new HashMap<>();
        savedByLanguage.put("en-us", 1);
        savedByLanguage.put(TtsVoiceModel.GLOBAL_GENDER_KEY, 2);

        assertEquals(2, TtsVoiceModel.resolveGenderForLanguage("hi-IN", 1, savedByLanguage));
    }

    @Test
    public void supportedLanguagesCanKeepIndependentVoiceProfiles() {
        Map<String, Integer> savedByLanguage = new HashMap<>();
        savedByLanguage.put("en-us", 1);
        savedByLanguage.put("hi-in", 2);
        savedByLanguage.put("ta-in", 1);
        savedByLanguage.put("te-in", 2);

        assertEquals(1, TtsVoiceModel.resolveGenderForLanguage("en-US", 2, savedByLanguage));
        assertEquals(2, TtsVoiceModel.resolveGenderForLanguage("hi-IN", 1, savedByLanguage));
        assertEquals(1, TtsVoiceModel.resolveGenderForLanguage("ta-IN", 2, savedByLanguage));
        assertEquals(2, TtsVoiceModel.resolveGenderForLanguage("te-IN", 1, savedByLanguage));
    }

    @Test
    public void preservesReservedGlobalGenderKeyDuringCanonicalization() {
        assertEquals(TtsVoiceModel.GLOBAL_GENDER_KEY,
            TtsVoiceModel.canonicalLanguageKey(TtsVoiceModel.GLOBAL_GENDER_KEY));
    }

    @Test
    public void respectsExplicitGenderMetadataInVoiceFeatures() {
        assertEquals(true, TtsVoiceModel.matchesGender("en-US-language", "gender=male", TtsVoiceModel.Gender.MALE));
        assertEquals(true, TtsVoiceModel.matchesGender("en-US-language", "gender=female", TtsVoiceModel.Gender.FEMALE));
        assertEquals(false, TtsVoiceModel.matchesGender("en-US-language", "gender=male", TtsVoiceModel.Gender.FEMALE));
        assertEquals(false, TtsVoiceModel.matchesGender("en-US-language", "gender=female", TtsVoiceModel.Gender.MALE));
    }

    @Test
    public void genericVoiceWithoutGenderMetadataRemainsSelectableButNotExact() {
        assertEquals(true, TtsVoiceModel.matchesGender("en-US-language", "", TtsVoiceModel.Gender.MALE));
        assertEquals(true, TtsVoiceModel.matchesGender("en-US-language", "", TtsVoiceModel.Gender.FEMALE));
        assertEquals(false, TtsVoiceModel.isExactGenderMatch("en-US-language", "", TtsVoiceModel.Gender.MALE));
        assertEquals(true, TtsVoiceModel.isExactGenderMatch("en-US-language", "gender=male", TtsVoiceModel.Gender.MALE));
        assertEquals(false, TtsVoiceModel.isExactGenderMatch("en-US-language", "gender=male", TtsVoiceModel.Gender.FEMALE));
    }

    @Test
    public void ranksExactRegionBeforeAnotherRegionOfTheSameLanguage() {
        assertEquals(0, TtsVoiceModel.localeMatchRank("en-US", "en-US"));
        assertEquals(1, TtsVoiceModel.localeMatchRank("en-US", "en-GB"));
        assertEquals(-1, TtsVoiceModel.localeMatchRank("en-US", "fr-FR"));
    }

        @Test
        public void automaticLocaleUsesDeviceLocale() {
        assertEquals(Locale.forLanguageTag("en-IN"),
            TtsVoiceModel.resolveLocale("auto", Locale.forLanguageTag("en-IN")));
        assertEquals(Locale.forLanguageTag("hi-IN"),
            TtsVoiceModel.resolveLocale("", Locale.forLanguageTag("hi-IN")));
        assertEquals(Locale.forLanguageTag("te-IN"),
            TtsVoiceModel.resolveLocale("invalid_locale_tag", Locale.forLanguageTag("te-IN")));
        }

    @Test
    public void genderDetectionDoesNotTreatFemaleAsMale() {
        assertEquals(true, TtsVoiceModel.isExactGenderMatch("en-US-female", "", TtsVoiceModel.Gender.FEMALE));
        assertEquals(false, TtsVoiceModel.isExactGenderMatch("en-US-female", "", TtsVoiceModel.Gender.MALE));
        assertEquals(true, TtsVoiceModel.isExactGenderMatch("en-US-male", "", TtsVoiceModel.Gender.MALE));
        assertEquals(false, TtsVoiceModel.isExactGenderMatch("en-US-male", "", TtsVoiceModel.Gender.FEMALE));
    }

        @Test
        public void recognizesExplicitGenderSuffixAfterGoogleVoiceFamilyId() {
        assertEquals(TtsVoiceModel.Gender.MALE,
            TtsVoiceModel.genderFromVoiceMetadata("en-us-x-sfg#male_1-local", ""));
        assertEquals(TtsVoiceModel.Gender.FEMALE,
            TtsVoiceModel.genderFromVoiceMetadata("en-us-x-sfg#female_1-local", ""));
        assertEquals(true, TtsVoiceModel.isExactGenderMatch(
            "en-us-x-sfg#male_1-local", "", TtsVoiceModel.Gender.MALE));
        assertEquals(false, TtsVoiceModel.isExactGenderMatch(
            "en-us-x-sfg#male_1-local", "", TtsVoiceModel.Gender.FEMALE));
        }

        @Test
        public void recognizesGoogleCompactVoiceVariantsWhenFeaturesOmitGender() {
        assertEquals(TtsVoiceModel.Gender.MALE,
            TtsVoiceModel.genderFromVoiceMetadata("en-in-x-ene-network", "networkTimeoutMs"));
        assertEquals(TtsVoiceModel.Gender.MALE,
            TtsVoiceModel.genderFromVoiceMetadata("en-us-x-iob-local", "networkTimeoutMs"));
        assertEquals(TtsVoiceModel.Gender.MALE,
            TtsVoiceModel.genderFromVoiceMetadata("en-us-x-iol-local", "networkTimeoutMs"));
        assertEquals(TtsVoiceModel.Gender.FEMALE,
            TtsVoiceModel.genderFromVoiceMetadata("en-us-x-tpf-local", "networkTimeoutMs"));
        assertEquals(true, TtsVoiceModel.isExactGenderMatch(
            "en-in-x-ene-network", "networkTimeoutMs", TtsVoiceModel.Gender.MALE));
        assertEquals(false, TtsVoiceModel.isExactGenderMatch(
            "en-in-x-ene-network", "networkTimeoutMs", TtsVoiceModel.Gender.FEMALE));
        }

    @Test
    public void recognizesProviderNeutralMaleAndFemaleVoiceLabels() {
        assertEquals(TtsVoiceModel.Gender.MALE,
            TtsVoiceModel.genderFromVoiceMetadata("English (United States) Male", ""));
        assertEquals(TtsVoiceModel.Gender.FEMALE,
            TtsVoiceModel.genderFromVoiceMetadata("English (United States) Female", ""));
        assertEquals(TtsVoiceModel.Gender.MALE,
            TtsVoiceModel.genderFromVoiceMetadata("voice_male_1", ""));
        assertEquals(TtsVoiceModel.Gender.FEMALE,
            TtsVoiceModel.genderFromVoiceMetadata("voice_female_1", ""));
    }

    @Test
    public void prefersOneStableEnglishAndHindiVoicePerGender() {
        assertEquals(0, TtsVoiceModel.preferredVoiceVariantRank(
            "en-US", "en-us-x-tpd-local", TtsVoiceModel.Gender.MALE));
        assertEquals(1, TtsVoiceModel.preferredVoiceVariantRank(
            "en-US", "en-us-x-iob-local", TtsVoiceModel.Gender.MALE));
        assertEquals(0, TtsVoiceModel.preferredVoiceVariantRank(
            "en-US", "en-us-x-tpf-local", TtsVoiceModel.Gender.FEMALE));
        assertEquals(0, TtsVoiceModel.preferredVoiceVariantRank(
            "hi-IN", "hi-in-x-hid-local", TtsVoiceModel.Gender.MALE));
        assertEquals(0, TtsVoiceModel.preferredVoiceVariantRank(
            "hi-IN", "hi-in-x-hia-local", TtsVoiceModel.Gender.FEMALE));
        assertEquals(1, TtsVoiceModel.preferredVoiceVariantRank(
            "hi-IN", "hi-in-x-hie-local", TtsVoiceModel.Gender.FEMALE));
        assertEquals(TtsVoiceModel.Gender.MALE,
            TtsVoiceModel.genderFromVoiceMetadata("en-us-x-tpd-local", ""));
        assertEquals(TtsVoiceModel.Gender.FEMALE,
            TtsVoiceModel.genderFromVoiceMetadata("hi-in-x-hia-local", ""));
    }

    @Test
    public void recognizesMaleAndFemaleCompactVoicesForTamilAndTelugu() {
        assertEquals(TtsVoiceModel.Gender.MALE,
            TtsVoiceModel.genderFromVoiceMetadata("ta-in-x-tad-local", "networkTimeoutMs"));
        assertEquals(TtsVoiceModel.Gender.FEMALE,
            TtsVoiceModel.genderFromVoiceMetadata("ta-in-x-taf-local", "networkTimeoutMs"));
        assertEquals(TtsVoiceModel.Gender.MALE,
            TtsVoiceModel.genderFromVoiceMetadata("te-in-x-teb-local", "networkTimeoutMs"));
        assertEquals(TtsVoiceModel.Gender.FEMALE,
            TtsVoiceModel.genderFromVoiceMetadata("te-in-x-tef-local", "networkTimeoutMs"));
        assertEquals(TtsVoiceModel.Gender.FEMALE,
            TtsVoiceModel.genderFromVoiceMetadata("te-in-x-tee-local", "networkTimeoutMs"));
        assertEquals(TtsVoiceModel.Gender.MALE,
            TtsVoiceModel.genderFromVoiceMetadata("te-in-x-teg-local", "networkTimeoutMs"));
    }

    @Test
    public void separatesInstalledGenderModelsForEverySupportedLanguage() {
        String[][] models = {
            {"en-us-x-iob-local", "en-us-x-tpf-local"},
            {"hi-in-x-hid-local", "hi-in-x-hie-local"},
            {"ta-in-x-tad-local", "ta-in-x-taf-local"},
            {"te-in-x-teg-local", "te-in-x-tee-local"},
            {"en-in-x-ene-network", "en-in-x-enf-network"}
        };

        for (String[] pair : models) {
            assertEquals(TtsVoiceModel.Gender.MALE,
                TtsVoiceModel.genderFromVoiceMetadata(pair[0], "networkTimeoutMs"));
            assertEquals(TtsVoiceModel.Gender.FEMALE,
                TtsVoiceModel.genderFromVoiceMetadata(pair[1], "networkTimeoutMs"));
            assertEquals(false, TtsVoiceModel.genderFromVoiceMetadata(pair[0], "networkTimeoutMs")
                == TtsVoiceModel.genderFromVoiceMetadata(pair[1], "networkTimeoutMs"));
        }
    }

    @Test
    public void excludesTtsVoicesMarkedNotInstalled() {
        assertEquals(false, TtsVoiceModel.isVoiceInstalled(
            Collections.singleton("notInstalled")));
        assertEquals(true, TtsVoiceModel.isVoiceInstalled(
            Collections.singleton("networkTimeoutMs")));
        assertEquals(true, TtsVoiceModel.isVoiceInstalled(null));
    }

    @Test
    public void identifiesTheInstalledLanguageDefaultVoice() {
        assertEquals(true, TtsVoiceModel.isDefaultLanguageVoice("en-US-language", null));
        assertEquals(true, TtsVoiceModel.isDefaultLanguageVoice("te-in-x-teb-local",
            Collections.singleton("legacySetLanguageVoice")));
        assertEquals(false, TtsVoiceModel.isDefaultLanguageVoice("en-us-x-iob-local",
            Collections.singleton("networkTimeoutMs")));
    }
}

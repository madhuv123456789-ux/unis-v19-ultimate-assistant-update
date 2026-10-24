package com.unis.assistant.tts;

import android.speech.tts.Voice;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

public final class TtsVoiceModel {
    public static final String GLOBAL_GENDER_KEY = "__global_voice_gender__";
    public enum Gender { DEFAULT, FEMALE, MALE }
    public static final class Status {
        public final boolean available;
        public final boolean requestedGenderAvailable;
        public final boolean profileUnavailable;
        public final Voice voice;
        public final String message;
        private Status(boolean available, boolean requestedGenderAvailable, boolean profileUnavailable, Voice voice, String message) {
            this.available = available;
            this.requestedGenderAvailable = requestedGenderAvailable;
            this.profileUnavailable = profileUnavailable;
            this.voice = voice;
            this.message = message;
        }
        public static Status installed(Voice voice) { return new Status(true, true, false, voice, "available"); }
        public static Status neutral(Voice voice) { return new Status(true, false, false, voice, "requested gender voice unavailable; using the default language voice"); }
        public static Status missing(String message) { return new Status(false, false, false, null, message); }
        public static Status profileUnavailable(String message) { return new Status(false, false, true, null, message); }
    }
    public static int normalizeGender(int gender) {
        // Canonical mapping is strict: 0 = auto/default, 1 = female, 2 = male.
        switch (gender) {
            case 0:
                return 0;
            case 2:
                return 2;
            case 1:
            default:
                return 1;
        }
    }

    public static String canonicalLanguageKey(String languageTag) {
        if (languageTag == null || languageTag.trim().isEmpty()) return "en-us";
        String normalized = languageTag.trim().replace('_', '-');
        if (GLOBAL_GENDER_KEY.equalsIgnoreCase(languageTag.trim())) return GLOBAL_GENDER_KEY;
        int dashIndex = normalized.indexOf('-');
        if (dashIndex > 0) {
            String language = normalized.substring(0, dashIndex).toLowerCase(Locale.ROOT);
            String region = normalized.substring(dashIndex + 1).toLowerCase(Locale.ROOT);
            return language + "-" + region;
        }
        return normalized.toLowerCase(Locale.ROOT);
    }

    public static int localeMatchRank(String requestedLanguageTag, String voiceLanguageTag) {
        if (requestedLanguageTag == null || voiceLanguageTag == null) return -1;
        Locale requested = Locale.forLanguageTag(requestedLanguageTag.replace('_', '-'));
        Locale voice = Locale.forLanguageTag(voiceLanguageTag.replace('_', '-'));
        if (requested.getLanguage().isEmpty() || voice.getLanguage().isEmpty()
                || !requested.getLanguage().equalsIgnoreCase(voice.getLanguage())) return -1;
        return canonicalLanguageKey(requestedLanguageTag).equals(canonicalLanguageKey(voiceLanguageTag)) ? 0 : 1;
    }

    public static Locale resolveLocale(String requestedLanguageTag, Locale deviceLocale) {
        Locale fallback = deviceLocale == null || deviceLocale.getLanguage().isEmpty()
                ? Locale.getDefault() : deviceLocale;
        if (requestedLanguageTag == null || requestedLanguageTag.trim().isEmpty()
                || requestedLanguageTag.trim().equalsIgnoreCase("auto")) {
            return fallback;
        }
        Locale requested = Locale.forLanguageTag(requestedLanguageTag.trim().replace('_', '-'));
        String requestedLanguage = requested.getLanguage();
        boolean knownLanguage = false;
        for (String isoLanguage : Locale.getISOLanguages()) {
            if (isoLanguage.equalsIgnoreCase(requestedLanguage)) {
                knownLanguage = true;
                break;
            }
        }
        return !knownLanguage || requestedLanguage.equalsIgnoreCase("auto")
                ? fallback : requested;
    }

    public static String detectLanguageTag(String text, String fallbackLanguageTag) {
        int[] scriptCounts = new int[3];
        if (text != null) {
            text.codePoints().forEach(codePoint -> {
                if (!Character.isLetter(codePoint)) return;
                switch (Character.UnicodeScript.of(codePoint)) {
                    case DEVANAGARI:
                        scriptCounts[0]++;
                        break;
                    case TELUGU:
                        scriptCounts[1]++;
                        break;
                    case TAMIL:
                        scriptCounts[2]++;
                        break;
                    default:
                        break;
                }
            });
        }

        int maximum = Math.max(scriptCounts[0], Math.max(scriptCounts[1], scriptCounts[2]));
        String fallback = fallbackLanguageTag == null || fallbackLanguageTag.trim().isEmpty()
                ? "en-US" : fallbackLanguageTag.trim();
        if (maximum == 0) return fallback;

        String fallbackLanguage = Locale.forLanguageTag(fallback.replace('_', '-')).getLanguage();
        int fallbackIndex = "hi".equalsIgnoreCase(fallbackLanguage) ? 0
                : "te".equalsIgnoreCase(fallbackLanguage) ? 1
                : "ta".equalsIgnoreCase(fallbackLanguage) ? 2 : -1;
        if (fallbackIndex >= 0 && scriptCounts[fallbackIndex] == maximum) return fallback;

        if (scriptCounts[0] == maximum) return "hi-IN";
        if (scriptCounts[1] == maximum) return "te-IN";
        return "ta-IN";
    }

    public static int resolveGenderForLanguage(String languageTag, int fallbackGender, Map<String, Integer> savedByLanguage) {
        int fallback = normalizeGender(fallbackGender);
        if (savedByLanguage == null || savedByLanguage.isEmpty()) return fallback;

        Integer languageGender = savedByLanguage.get(canonicalLanguageKey(languageTag));
        if (languageGender != null) return normalizeGender(languageGender);

        Integer global = savedByLanguage.get(GLOBAL_GENDER_KEY);
        return global == null ? fallback : normalizeGender(global);
    }

    public static Gender fromLegacyGender(int gender) {
        int normalized = normalizeGender(gender);
        if (normalized == 2) return Gender.MALE;
        if (normalized == 0) return Gender.DEFAULT;
        return Gender.FEMALE;
    }

    public static float pitchForGender(Gender gender) {
        if (gender == Gender.MALE) return 0.85f;
        if (gender == Gender.FEMALE) return 1.15f;
        return 1.0f;
    }

    public static boolean isExactGenderMatch(String name, String features, Gender preferred) {
        if (preferred == Gender.DEFAULT) return true;
        return genderFromVoiceMetadata(name, features) == preferred;
    }

    public static int preferredVoiceVariantRank(String languageTag, String name, Gender preferred) {
        if (preferred == Gender.DEFAULT || name == null) return 1;
        Locale locale = Locale.forLanguageTag(languageTag == null ? "" : languageTag.replace('_', '-'));
        String language = locale.getLanguage().toLowerCase(Locale.ROOT);
        String region = locale.getCountry().toLowerCase(Locale.ROOT);
        String voiceName = name.toLowerCase(Locale.ROOT);
        int marker = voiceName.indexOf("-x-");
        if (marker < 0 || marker + 6 > voiceName.length()) return 1;
        String variant = voiceName.substring(marker + 3, marker + 6);

        if ("en".equals(language) && "in".equals(region)) {
            return preferred == Gender.MALE && "ene".equals(variant)
                    || preferred == Gender.FEMALE && "enf".equals(variant) ? 0 : 1;
        }
        switch (language) {
            case "en":
                return preferred == Gender.MALE && "tpd".equals(variant)
                        || preferred == Gender.FEMALE && "tpf".equals(variant) ? 0 : 1;
            case "hi":
                return preferred == Gender.MALE && "hid".equals(variant)
                        || preferred == Gender.FEMALE && "hia".equals(variant) ? 0 : 1;
            case "ta":
                return preferred == Gender.MALE && "tad".equals(variant)
                        || preferred == Gender.FEMALE && "taf".equals(variant) ? 0 : 1;
            case "te":
                return preferred == Gender.MALE && "teg".equals(variant)
                        || preferred == Gender.FEMALE && "tee".equals(variant) ? 0 : 1;
            default:
                return 1;
        }
    }

    public static Gender genderFromVoiceMetadata(String name, String features) {
        String voiceName = name == null ? "" : name.toLowerCase(Locale.ROOT);
        String voiceFeatures = features == null ? "" : features.toLowerCase(Locale.ROOT);

        boolean female = containsGenderLabel(voiceName, "female")
                || containsGenderLabel(voiceName, "woman")
                || containsGenderLabel(voiceName, "feminine")
                || containsGenderLabel(voiceFeatures, "female")
                || voiceFeatures.contains("femalevoice")
                || voiceFeatures.contains("gender=f")
                || containsGenderLabel(voiceFeatures, "feminine");
        boolean male = containsGenderLabel(voiceName, "male")
                || containsGenderLabel(voiceName, "masculine")
                || containsGenderLabel(voiceFeatures, "male")
                || voiceFeatures.contains("malevoice")
                || voiceFeatures.contains("gender=m")
                || containsGenderLabel(voiceFeatures, "masculine");

        if (female != male) return female ? Gender.FEMALE : Gender.MALE;

        return googleCompactVoiceGender(voiceName);
    }

    private static Gender googleCompactVoiceGender(String voiceName) {
        int marker = voiceName.indexOf("-x-");
        if (marker < 0 || marker + 6 > voiceName.length()) return Gender.DEFAULT;
        String variant = voiceName.substring(marker + 3, marker + 6);
        switch (variant) {
            case "tpf":
            case "hie":
            case "hia":
            case "hif":
            case "tef":
            case "taf":
            case "tee":
            case "kne":
            case "enf":
                return Gender.FEMALE;
            case "ene":
            case "end":
            case "enc":
            case "iob":
            case "iol":
            case "iom":
            case "iog":
            case "hid":
            case "teb":
            case "teg":
            case "tad":
            case "knc":
            case "knd":
            case "enm":
            case "tpc":
            case "tpd":
                return Gender.MALE;
            default:
                return Gender.DEFAULT;
        }
    }
    public static boolean matchesGender(String name, String features, Gender preferred) {
        if (preferred == Gender.DEFAULT) return true;
        if (isExactGenderMatch(name, features, preferred)) return true;

        return genderFromVoiceMetadata(name, features) == Gender.DEFAULT;
    }

        private static boolean containsGenderLabel(String value, String label) {
        return Pattern.compile("(^|[^a-z])" + Pattern.quote(label) + "([^a-z]|$)")
            .matcher(value).find();
        }
    public static boolean matchesGender(Voice voice, Gender preferred) {
        if (preferred == Gender.DEFAULT || voice == null) return true;
        String name = voice.getName() == null ? "" : voice.getName();
        String features = voice.getFeatures() == null ? "" : voice.getFeatures().toString();
        return matchesGender(name, features, preferred);
    }
    public static boolean isExactGenderMatch(Voice voice, Gender preferred) {
        if (preferred == Gender.DEFAULT || voice == null) return true;
        String name = voice.getName() == null ? "" : voice.getName();
        String features = voice.getFeatures() == null ? "" : voice.getFeatures().toString();
        return isExactGenderMatch(name, features, preferred);
    }
    public static boolean hasGenderMetadata(Voice voice) {
        if (voice == null) return false;
        String name = voice.getName() == null ? "" : voice.getName();
        String features = voice.getFeatures() == null ? "" : voice.getFeatures().toString();
        return genderFromVoiceMetadata(name, features) != Gender.DEFAULT;
    }

    public static boolean isVoiceInstalled(Set<String> features) {
        return features == null || !features.contains("notInstalled");
    }

    public static boolean isDefaultLanguageVoice(String name, Set<String> features) {
        return (name != null && name.endsWith("-language"))
            || (features != null && features.contains("legacySetLanguageVoice"));
    }
}

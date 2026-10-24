package com.unis.assistant;

import java.util.regex.Pattern;

public final class MediaGenerationPolicy {
    public enum Kind {
        NONE,
        IMAGE,
        VIDEO
    }

    private static final String GENERATION_ACTION =
            "(?:\\b(?:create|generate|make|draw|design|produce|render|craft)\\b"
                    + "|बनाओ|बनाएं|बनाइए|तैयार करो|तैयार करें|"
                    + "తయారు చేయి|తయారు చేయండి|సృష్టించు|రూపొందించు|"
                    + "உருவாக்கு|உருவாக்கவும்|செய்யவும்|"
                    + "ഉണ്ടാക്കൂ|സൃഷ്ടിക്കൂ|"
                    + "ರಚಿಸಿ|ಮಾಡಿ)";
    private static final String VIDEO_MEDIA =
            "(?:\\bvideos?\\b|వీడియో|வீடியோ|വീഡിയോ|ವಿಡಿಯೋ)";
    private static final String IMAGE_MEDIA =
            "(?:\\b(?:images?|pictures?|photos?|illustrations?|artwork)\\b"
                    + "|तस्वीर|फोटो|चित्र|చిత్రం|ఫోటో|படம்|புகைப்படம்|ചിത്രം|ഫോട്ടോ|ಚಿತ್ರ|ಫೋಟೋ)";
    private static final Pattern INFORMATIONAL_PREFIX = Pattern.compile(
            "^(?:how\\s+(?:to|do|can|should)|what\\s+is|can\\s+i\\s+learn)\\b",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern GENERATE_VIDEO = Pattern.compile(
            GENERATION_ACTION + "[\\s\\S]{0,100}" + VIDEO_MEDIA
                    + "|" + VIDEO_MEDIA + "[\\s\\S]{0,60}" + GENERATION_ACTION,
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern GENERATE_IMAGE = Pattern.compile(
            GENERATION_ACTION + "[\\s\\S]{0,100}" + IMAGE_MEDIA
                    + "|" + IMAGE_MEDIA + "[\\s\\S]{0,60}" + GENERATION_ACTION,
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private MediaGenerationPolicy() {
    }

    public static Kind classify(String request) {
        if (request == null) {
            return Kind.NONE;
        }
        String normalized = request.trim().replaceAll("\\s+", " ");
        if (normalized.length() < 3 || normalized.length() > 1000
                || INFORMATIONAL_PREFIX.matcher(normalized).find()) {
            return Kind.NONE;
        }
        if (GENERATE_VIDEO.matcher(normalized).find()) {
            return Kind.VIDEO;
        }
        if (GENERATE_IMAGE.matcher(normalized).find()) {
            return Kind.IMAGE;
        }
        return Kind.NONE;
    }
}

package com.unis.assistant;

import java.util.Locale;

final class AppSearchPolicy {
    private AppSearchPolicy() {
    }

    static String key(String value) {
        return value == null
                ? ""
                : value.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{M}\\p{N}]+", " ").trim();
    }

    static String normalizeQuery(String raw) {
        if (raw == null) {
            return "";
        }
        String normalized = raw.replaceAll(
                "(?i)\\b(the|app|application|please|open|launch)\\b", " ");
        return key(normalized);
    }
}

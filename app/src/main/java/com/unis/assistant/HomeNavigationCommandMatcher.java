package com.unis.assistant;

import java.util.Locale;

public final class HomeNavigationCommandMatcher {
    private HomeNavigationCommandMatcher() {}

    public static boolean matches(String command) {
        if (command == null) return false;
        String normalized = command.trim().toLowerCase(Locale.ROOT)
                .replaceFirst("[.!?,;]+$", "")
                .replaceFirst("^(?:hey|hi)\\s+(?:unis|eunice)\\s*[, ]*", "")
                .replaceFirst("^(?:unis|eunice)\\s*[, ]*", "")
                .trim();

        if (normalized.matches("^(home|home screen|home page|homepage|main screen)$")) {
            return true;
        }
        return normalized.matches(
                "^(?:please\\s+)?(?:(?:can|could|would)\\s+you\\s+)?" +
                        "(?:go|head|take me|bring me|navigate|return)(?:\\s+back)?\\s+" +
                        "(?:to\\s+)?(?:my\\s+|the\\s+)?" +
                        "(?:home(?:\\s+screen|\\s+page)?|homepage|main screen)" +
                        "(?:\\s+please)?$");
    }
}

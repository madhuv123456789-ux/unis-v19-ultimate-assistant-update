package com.unis.assistant;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class AppLaunchCommandMatcher {
    private static final Pattern APP_LAUNCH = Pattern.compile(
            "^(?:(?:hey|hi|hello)\\s+)?" +
                    "(?:(?:unis|eunice|assistant)\\s*[, ]+)?"+
                    "(?:(?:please|can you|could you|would you|will you|" +
                    "i want you to|i am asking you to|i am asking (?:you|the assistant) to)\\s+)*" +
                    "(?:open|launch|reopen|start)\\s+(.+?)" +
                    "(?:\\s+(?:for me|please))?[.!?,;]*$",
            Pattern.CASE_INSENSITIVE
    );
    private static final Pattern PHONE_TARGET = Pattern.compile(
            "\\s+(?:on|in)\\s+(?:(?:my|this|the)\\s+)?(?:phone|mobile|device)$",
            Pattern.CASE_INSENSITIVE
    );

    private AppLaunchCommandMatcher() {}

    public static String target(String command) {
        if (command == null) return null;
        Matcher matcher = APP_LAUNCH.matcher(command.trim());
        if (!matcher.matches()) return null;
        String target = matcher.group(1).trim().replaceFirst("[.!?,;]+$", "").trim();
        target = PHONE_TARGET.matcher(target).replaceFirst("").trim();
        return target.isEmpty() ? null : target;
    }
}

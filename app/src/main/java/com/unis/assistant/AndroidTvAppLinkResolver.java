package com.unis.assistant;

import java.util.Locale;

final class AndroidTvAppLinkResolver {
    private AndroidTvAppLinkResolver() {}

    static String resolve(String spokenRequest) {
        if (spokenRequest == null) return null;
        String target = spokenRequest.toLowerCase(Locale.ROOT)
                .replaceAll("[^\\p{L}\\p{N}._\\s-]", " ")
                .replaceAll("\\s+", " ")
                .trim()
                .replaceFirst("^(?:open|launch|reopen|start)\\s+", "")
                .replaceFirst("\\s+(?:on\\s+(?:the\\s+)?tv|tv\\s+app)$", "")
                .replaceFirst("\\s+app$", "")
                .replaceFirst("^(?:the\\s+|app\\s+)", "")
                .trim();

        switch (target) {
            case "youtube":
            case "youtube tv":
            case "yt":
                return playStoreLaunch("com.google.android.youtube.tv");
            case "netflix":
                return playStoreLaunch("com.netflix.ninja");
            case "prime video":
            case "amazon prime":
            case "amazon prime video":
                return playStoreLaunch("com.amazon.amazonvideo.livingroom");
            case "disney plus":
            case "disney+":
            case "disney":
                return playStoreLaunch("com.disney.disneyplus");
            case "hotstar":
            case "disney hotstar":
                return playStoreLaunch("in.startv.hotstar");
            case "max":
            case "hbo max":
                return playStoreLaunch("com.wbd.stream");
            case "spotify":
                return playStoreLaunch("com.spotify.tv.android");
            case "plex":
                return playStoreLaunch("com.plexapp.android");
            case "apple tv":
                return playStoreLaunch("com.apple.atve.androidtv.appletv");
            default:
                if (target.startsWith("package ")) {
                    String packageName = target.substring("package ".length()).trim();
                    if (packageName.matches("[a-zA-Z][a-zA-Z0-9_]*(?:\\s+[a-zA-Z0-9_]+)+")) {
                        packageName = packageName.replaceAll("\\s+", ".");
                    }
                    if (packageName.matches("[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z0-9_]+)+")) {
                        return playStoreLaunch(packageName);
                    }
                }
                return null;
        }
    }

    private static String playStoreLaunch(String packageName) {
        return "market://launch?id=" + packageName;
    }
}

package com.unis.assistant;

import java.net.URL;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.Set;

public final class SecureServerConfig {
    private SecureServerConfig() {
    }

    public static String trimBackendUrl(String value) {
        if (value == null) return "";
        String trimmed = value.trim();
        while (trimmed.endsWith("/") && trimmed.length() > 8) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed;
    }

    public static boolean isValidHttpsUrl(String value) {
        String trimmed = trimBackendUrl(value);
        if (trimmed.isEmpty()) return false;
        try {
            URL url = new URL(trimmed);
            String protocol = url.getProtocol();
            String host = url.getHost();
            if (host == null || host.isEmpty()) return false;
            if (!"https".equalsIgnoreCase(protocol)) return false;
            if (url.getUserInfo() != null || url.getRef() != null) return false;

            String normalizedHost = host.toLowerCase();
            if (normalizedHost.equals("example.com") || normalizedHost.endsWith(".example.com")) return false;
            if (normalizedHost.equals("api.unis-assistant.in")) return false;
            if (normalizedHost.contains("your-public-backend") || normalizedHost.contains("your-backend")) return false;
            if (normalizedHost.contains("ngrok") || normalizedHost.contains("ngrok-free.app") || normalizedHost.contains("ngrok.io")) return false;
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public static boolean isValidBackendUrl(String value) {
        return isValidHttpsUrl(value) || isValidLocalHttpUrl(value);
    }

    public static boolean isValidLocalHttpUrl(String value) {
        String trimmed = trimBackendUrl(value);
        if (trimmed.isEmpty()) return false;
        try {
            URL url = new URL(trimmed);
            int port = url.getPort();
            if (!"http".equalsIgnoreCase(url.getProtocol()) ||
                    url.getUserInfo() != null ||
                    url.getQuery() != null ||
                    url.getRef() != null ||
                    (port != -1 && (port < 1 || port > 65535)) ||
                    (url.getPath() != null && !url.getPath().isEmpty() && !"/".equals(url.getPath()))) {
                return false;
            }
            String[] octets = url.getHost().split("\\.", -1);
            if (octets.length != 4) return false;
            int[] address = new int[4];
            for (int index = 0; index < octets.length; index++) {
                if (!octets[index].matches("\\d{1,3}")) return false;
                address[index] = Integer.parseInt(octets[index]);
                if (address[index] > 255) return false;
                if (!Integer.toString(address[index]).equals(octets[index])) return false;
            }
            return address[0] == 10 ||
                    (address[0] == 172 && address[1] >= 16 && address[1] <= 31) ||
                    (address[0] == 192 && address[1] == 168);
        } catch (Exception e) {
            return false;
        }
    }

    public static String resolvePrimaryUrl(boolean locked, String defaultUrl, String stagedUrl, String legacyUrl, String... fallbackUrls) {
        LinkedHashSet<String> ordered = new LinkedHashSet<>();
        if (locked) {
            addIfValid(ordered, defaultUrl);
            if (ordered.isEmpty() && fallbackUrls != null) {
                for (String fallbackUrl : fallbackUrls) {
                    addIfValid(ordered, fallbackUrl);
                }
            }
            return ordered.isEmpty() ? "" : new ArrayList<>(ordered).get(0);
        }

        addIfValid(ordered, stagedUrl);
        addIfValid(ordered, legacyUrl);
        addIfValid(ordered, defaultUrl);

        if (fallbackUrls != null) {
            for (String fallbackUrl : fallbackUrls) {
                addIfValid(ordered, fallbackUrl);
            }
        }

        return ordered.isEmpty() ? "" : new ArrayList<>(ordered).get(0);
    }

    private static void addIfValid(Set<String> ordered, String value) {
        String trimmed = trimBackendUrl(value);
        if (isValidBackendUrl(trimmed)) {
            ordered.add(trimmed);
        }
    }
}

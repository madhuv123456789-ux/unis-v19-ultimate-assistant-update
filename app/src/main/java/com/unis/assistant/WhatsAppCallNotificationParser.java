package com.unis.assistant;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class WhatsAppCallNotificationParser {
    private static final Pattern INCOMING_PATTERN = Pattern.compile(
            "\\b(incoming|inbound|entrante|entrant|eingehend|recebida)\\b|in arrivo|आ रहा|आ रही|వస్తున్న|వస్తోంది|అందుతున్న|வருகிறது");
    private static final Pattern CALL_PATTERN = Pattern.compile(
            "\\b(call|voice|video|anruf|appel|llamada|chamada)\\b|कॉल|కాల్|அழைப்பு");
    private static final Pattern PHONE_PATTERN = Pattern.compile(
            "(?<!\\w)\\+?[0-9][0-9\\s().-]{5,}[0-9](?!\\w)");
    private static final Pattern WHATSAPP_PATTERN = Pattern.compile(
            "\\bwhats\\s*app\\b", Pattern.CASE_INSENSITIVE);

    private WhatsAppCallNotificationParser() {
    }

    static boolean isIncomingCall(boolean ongoing, String content) {
        return isIncomingCall(ongoing, content, false);
    }

    static boolean isIncomingCall(boolean ongoing, String content, boolean hasIncomingActions) {
        if (!ongoing || content == null) {
            return false;
        }
        String normalized = content.toLowerCase(Locale.ROOT);
        boolean isCall = CALL_PATTERN.matcher(normalized).find();
        return isCall && (INCOMING_PATTERN.matcher(normalized).find() || hasIncomingActions);
    }

    static String extractPhoneNumber(String content) {
        if (content == null) {
            return "";
        }
        Matcher matcher = PHONE_PATTERN.matcher(content);
        if (!matcher.find()) {
            return "";
        }
        String candidate = matcher.group().trim();
        String digits = candidate.replaceAll("\\D", "");
        return digits.length() >= 7 && digits.length() <= 15 ? candidate : "";
    }

    static String callerLabel(String title, String content) {
        String label = title == null ? "" : title.trim();
        String normalizedLabel = label.toLowerCase(Locale.ROOT);
        boolean genericTitle = label.isEmpty()
                || "whatsapp".equals(normalizedLabel)
                || normalizedLabel.matches("(incoming )?(whatsapp )?(voice |video )?call");
        if (genericTitle) {
            String number = extractPhoneNumber(content);
            return number.isEmpty() ? "Unknown caller" : number;
        }
        return label;
    }

    static boolean hasIncomingCallActions(String[] actionTitles) {
        if (actionTitles == null) {
            return false;
        }
        boolean canAnswer = false;
        boolean canDecline = false;
        for (String title : actionTitles) {
            canAnswer |= isCallAction(title, true);
            canDecline |= isCallAction(title, false);
        }
        return canAnswer && canDecline;
    }

    static int findCallActionIndex(String[] actionTitles, boolean answer) {
        if (actionTitles == null) {
            return -1;
        }
        for (int index = 0; index < actionTitles.length; index++) {
            if (isCallAction(actionTitles[index], answer)) {
                return index;
            }
        }
        return -1;
    }

    static boolean explicitlyTargetsWhatsAppCall(String transcript) {
        return transcript != null && WHATSAPP_PATTERN.matcher(transcript).find();
    }

    private static boolean isCallAction(String title, boolean answer) {
        if (title == null) {
            return false;
        }
        String normalized = title.toLowerCase(Locale.ROOT);
        if (answer) {
            return normalized.contains("answer")
                    || normalized.contains("accept")
                    || normalized.contains("उठाओ")
                    || normalized.contains("उठाइए")
                    || normalized.contains("स्वीकार")
                    || normalized.contains("ఎత్తు")
                    || normalized.contains("తీసుకో")
                    || normalized.contains("స్వీకరించు")
                    || normalized.contains("எடு")
                    || normalized.contains("ஏற்க");
        }
        return normalized.contains("decline")
                || normalized.contains("reject")
                || normalized.contains("अस्वीकार")
                || normalized.contains("काटो")
                || normalized.contains("తిరస్కరించు")
                || normalized.contains("వద్దు")
                || normalized.contains("நிராகரி")
                || normalized.contains("வேண்டாம்");
    }
}

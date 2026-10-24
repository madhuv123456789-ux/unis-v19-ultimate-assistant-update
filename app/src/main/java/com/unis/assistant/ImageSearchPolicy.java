package com.unis.assistant;

import java.util.Locale;
import java.util.regex.Pattern;

public final class ImageSearchPolicy {
    private static final Pattern EXPLICIT_IMAGE_REQUEST = Pattern.compile(
            "\\b(image|images|photo|photos|picture|pictures|photograph|photographs|illustration|illustrations|diagram|diagrams)\\b"
                    + "|तस्वीर|फोटो|चित्र|ఫోటో|చిత్రం|படம்|புகைப்படம்|காட்டு|ಚಿತ್ರ|ಫೋಟೋ|ছবি|চিত্র|ചിത്രം|ഫോട്ടോ");
    private static final Pattern EXPLICIT_VISUAL_QUERY = Pattern.compile(
            "\\b(show me|show|view|see|what does .+ look like|what .+ look like)\\b"
                    + "|दिखाओ|दिखाइए|చూపించు|காட்டு|ತೋರಿಸು|দেখাও|കാണിക്കൂ");
    private static final Pattern VISUAL_INFORMATION_QUERY = Pattern.compile(
            "^(who is|who was|who are|who were|tell me about|what is|what are|where is|where are|describe|explain)\\b"
                    + "|कौन (है|हैं|था|थे)|के बारे में|ఎవరు|ఏమిటి|ఎక్కడ|గురించి|யார்|என்ன|எங்கே|பற்றி|ಯಾರು|ಏನು|ಎಲ್ಲಿ|ಬಗ್ಗೆ|কে|কোথায়|সম্পর্কে|ആരാണ്|എന്ത്|എവിടെ|കുറിച്ച്");
    private static final Pattern VISUAL_PROCESS_QUERY = Pattern.compile(
            "^(how (?:does|do|did|is|are|was|were)|what causes|what caused|what happens to|what happens inside|what happens during|where does|where do)\\b");
    private static final Pattern NON_VISUAL_QUERY = Pattern.compile(
            "^(what is|what are|where is|where are)\\s+(my|your|the time|today|the date|the weather|a good way to|the answer to)\\b"
                    + "|^(?:how to|how do i|how can i|how should i|where can i|where do i)\\b"
                    + "|\\b(translate|calculate|compute|solve|convert|summarize|summary|code|program|weather|forecast|time|alarm|timer|reminder)\\b");
    private static final Pattern IMAGE_REQUEST_PREFIX = Pattern.compile(
            "^(?:(?:please\\s+)?(?:(?:can|could|would)\\s+(?:you|i)\\s+)?(?:show(?:\\s+me)?|see|find|search(?:\\s+for)?|look\\s+up)\\s+)?"
                    + "(?:(?:some|the)\\s+)?"
                    + "(?:(?:images?|photos?|pictures?|photographs?|illustrations?|diagrams?)\\s+(?:of|for)\\s+|(?:of|about)\\s+)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern IMAGE_ONLY_REQUEST = Pattern.compile(
            "^(?:(?:please\\s+)?(?:(?:can|could|would)\\s+(?:you|i)\\s+)?(?:show(?:\\s+me)?|see|find|search(?:\\s+for)?|look\\s+up)\\s+)?"
                    + "(?:(?:some|the)\\s+)?(?:images?|photos?|pictures?|photographs?|illustrations?|diagrams?)[?.!]*$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern IMAGE_DISPLAY_REFUSAL = Pattern.compile(
            "(?is)\\b(?:cannot|can't|can not|unable to|not able to)\\b.{0,120}\\b(?:show|display|provide|send)\\b.{0,80}\\b(?:images?|photos?|pictures?)\\b"
                    + "|\\b(?:images?|photos?|pictures?)\\b.{0,80}\\b(?:cannot|can't|can not|unable to|not able to)\\b.{0,80}\\b(?:show|display|provide|send)\\b");
    private static final Pattern INFORMATION_REQUEST_PREFIX = Pattern.compile(
            "^(?:(?:please\\s+)?(?:who\\s+(?:is|was|are|were)|tell\\s+me\\s+about|what\\s+(?:is|are|does)|where\\s+(?:is|are|does|do)|how\\s+(?:does|do|did|is|are|was|were)|what\\s+(?:causes|caused|happens\\s+(?:to|inside|during))|describe|explain(?:\\s+how)?)\\s+)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern LEADING_ARTICLE = Pattern.compile("^(?:the|a|an)\\s+", Pattern.CASE_INSENSITIVE);
    private static final Pattern VISUAL_QUERY_SUFFIX = Pattern.compile(
            "\\s+(?:please\\s+)?(?:show\\s+me|show|look\\s+like|work|works|form|forms|happen|happens|live|lives|grow|grows|occur|occurs|photos?|pictures?|images?|photographs?)\\s*[?.!]*$",
            Pattern.CASE_INSENSITIVE);

    private ImageSearchPolicy() {
    }

    public static boolean shouldSearch(String message) {
        if (message == null) {
            return false;
        }
        String query = message.trim();
        if (query.length() < 3 || query.length() > 500) {
            return false;
        }
        String normalized = query.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
        boolean explicitVisualRequest = EXPLICIT_IMAGE_REQUEST.matcher(normalized).find()
                || EXPLICIT_VISUAL_QUERY.matcher(normalized).find();
        if (!explicitVisualRequest && NON_VISUAL_QUERY.matcher(normalized).find()) {
            return false;
        }
        return explicitVisualRequest
                || VISUAL_INFORMATION_QUERY.matcher(normalized).find()
                || VISUAL_PROCESS_QUERY.matcher(normalized).find();
    }

    public static String getSearchQuery(String message) {
        if (!shouldSearch(message)) {
            return "";
        }
                if (IMAGE_ONLY_REQUEST.matcher(message.trim()).matches()) {
                        return "";
                }
        String query = message.trim().replaceAll("\\s+", " ");
        query = IMAGE_REQUEST_PREFIX.matcher(query).replaceFirst("");
        query = INFORMATION_REQUEST_PREFIX.matcher(query).replaceFirst("");
        query = LEADING_ARTICLE.matcher(query).replaceFirst("");
        query = VISUAL_QUERY_SUFFIX.matcher(query).replaceFirst("");
        query = query.replaceAll("[?.!]+$", "").trim();
        return query.isEmpty() ? message.trim() : query;
    }

        public static boolean isExplicitImageRequest(String message) {
                return message != null && EXPLICIT_IMAGE_REQUEST.matcher(message.trim()).find();
        }

        public static String responseForImageRequest(String question, String answer) {
                String response = answer == null ? "" : answer.trim();
                if (!isExplicitImageRequest(question) || !IMAGE_DISPLAY_REFUSAL.matcher(response).find()) {
                        return response;
                }
                return getSearchQuery(question).isEmpty()
                                ? "Sure. What would you like to see?"
                                : "I'll find relevant images and show them here.";
        }

        public static String getSearchQueryForContent(String message) {
                if (message == null) {
                        return "";
        }
                String query = message.trim().replaceAll("\\s+", " ");
                if (query.length() < 3 || query.length() > 500) {
                        return "";
                }
                if (MediaGenerationPolicy.classify(query) != MediaGenerationPolicy.Kind.NONE) {
                        return "";
                }
                if (shouldSearch(query)) {
                        return getSearchQuery(query);
                }
                return query.replaceAll("[?.!]+$", "").trim();
        }
}

package com.unis.assistant;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;

public final class IncomingCallCommandMatcher {
    public enum Decision {
        NONE,
        ANSWER,
        REJECT,
        AMBIGUOUS,
        CALLER_INFO,
        REPEAT_PROMPT,
        WAIT
    }

    private static final String[] ANSWER_PHRASES = {
        "answer", "answer it", "answer call", "answer the call", "answer my call", "answer the phone",
        "call \u0c0e\u0c24\u0c4d\u0c24\u0c41", "call \u0c8e\u0c24\u0c4d\u0c24\u0c41",
        "answer this call", "pick up", "pick it up", "pick up the call", "pick up my call", "pick up the phone",
        "pickup", "accept", "accept it", "accept the call", "accept this call", "take the call",
        "take this call", "receive the call", "receive call", "connect the call", "lift the call",
        "call lift chey", "call lift cheyyi", "phone lift chey", "phone lift cheyyi",
        "call pick up chey", "phone pick up chey", "call pickup chey", "phone pickup chey",
        "call answer chey", "phone answer chey", "answer chey", "answer చేయి", "call answer cheyyi",
        "call accept chey", "call receive chey", "call attend chey", "phone attend chey",
        "call etthu", "phone etthu", "call ettu", "phone ettu", "call teesuko", "phone teesuko",
        "call anduko", "phone anduko", "call uthao", "phone uthao", "call utha lo", "phone utha lo",
        "call le lo", "phone le lo", "call jawab do", "call receive karo", "phone receive karo",
        "call answer karo", "answer kar do", "call accept karo", "phone uthaiye",
        "call edu", "phone edu", "call edukko", "phone edukko", "call eduthu", "phone eduthu",
        "call attend pannu", "phone attend pannu", "call answer pannu", "answer pannu",
        "call accept pannu", "phone accept pannu", "call எடு", "phone எடு", "call ஏற்று",
        "phone ஏற்று", "call எடுக்கவும்", "phone எடுக்கவும்", "call ఎత్తు", "phone ఎత్తు",
        "call ఎత్తండి", "phone ఎత్తండి", "call తీసుకో", "phone తీసుకో", "call అందుకో",
        "phone అందుకో", "call उठा लो", "phone उठा लो", "call उठाओ", "phone उठाओ",
        "call जवाब दो", "phone जवाब दो", "call स्वीकार करो", "phone स्वीकार करो",
        "ఎత్తు", "ఎత్తండి", "ఫోన్ ఎత్తు", "ఫోన్ ఎత్తండి", "కాల్ ఎత్తు", "కాల్ ఎత్తండి",
        "ఫోన్ అందుకో", "కాల్ అందుకో", "కాల్ తీసుకో", "ఫోన్ తీసుకో", "తీసుకో", "లిఫ్ట్ చేయి",
        "లిఫ్ట్ చెయ్", "కాల్ లిఫ్ట్ చేయి", "కాల్ స్వీకరించు", "ఫోన్ స్వీకరించు", "అంగీకరించు",
        "మాట్లాడు", "జవాబు చెప్పు",
        "उठाओ", "उठा लो", "उठाइए", "फोन उठाओ", "कॉल उठाओ", "फोन उठा लो", "कॉल उठा लो",
        "फोन उठाइए", "जवाब दो", "कॉल का जवाब दो", "स्वीकार करो", "कॉल स्वीकार करो",
        "कॉल रिसीव करो", "फोन रिसीव करो", "कॉल ले लो", "फोन ले लो",
        "எடு", "எடுக்கவும்", "போனை எடு", "கால் எடு", "காலை எடு", "போனை எடுக்கவும்",
        "ஏற்கவும்", "ஏற்றுக்கொள்", "காலை ஏற்று", "அழைப்பை ஏற்கவும்", "பதில் சொல்லு", "பதிலளி",
        "கால் அட்டெண்ட் பண்ணு"
    };

    private static final String[] REJECT_PHRASES = {
        "reject", "reject it", "reject call", "reject the call", "reject this call",
        "decline", "decline it", "decline call", "decline the call", "decline this call",
        "hang up", "hangup", "hang up the call", "end call", "end the call", "end this call",
        "disconnect", "disconnect call", "drop the call", "cut it", "cut call", "cut the call",
        "stop call", "cancel the call", "don't answer", "dont answer", "do not answer",
        "don't pick up", "dont pick up", "do not pick up", "don't accept", "dont accept", "do not accept",
        "call cut chey", "call cut cheyyi", "phone cut chey", "phone cut cheyyi",
        "call reject chey", "call reject cheyyi", "reject chey", "reject చేయి", "reject cheyyi",
        "phone reject chey", "call disconnect chey", "call disconnect cheyyi",
        "phone disconnect chey", "phone disconnect cheyyi",
        "disconnect chey", "disconnect cheyyi",
        "call vaddu", "phone vaddu", "call etthaku", "phone etthaku", "call teesukovaddu",
        "call kaat do", "phone kaat do", "call kaat dijiye", "phone mat uthao", "call mat uthao",
        "call mat lo", "phone mat lo", "call reject karo", "reject karo", "call decline karo",
        "call cut karo", "phone cut karo", "call band karo",
        "call cut pannu", "call cut pannunga", "phone cut pannu", "call reject pannu",
        "reject pannu", "call disconnect pannu", "call vendaam", "phone vendaam", "call edukkaadhe",
        "phone edukkaadhe",
        "తిరస్కరించు", "తిరస్కరించండి", "కాల్ తిరస్కరించు", "కాల్‌ను తిరస్కరించు",
        "ఫోన్ తిరస్కరించు", "కట్ చేయి", "కట్ చెయ్", "కట్ చేయండి", "కాల్ కట్ చేయి",
        "కాల్ కట్ చెయ్", "కాల్ కట్ చెయ్యి", "ఫోన్ కట్ చేయి", "ఫోన్ కట్ చెయ్", "ఫోన్ పెట్టేయి", "కాల్ పెట్టేయి",
        "కాల్ వద్దు", "ఫోన్ వద్దు", "ఎత్తకు", "ఎత్తవద్దు", "తీసుకోవద్దు", "కాల్ తీసుకోవద్దు",
        "అంగీకరించవద్దు",
        "अस्वीकार करो", "अस्वीकार करें", "कॉल अस्वीकार करो", "कॉल अस्वीकार करें",
        "काटो", "काट दो", "कॉल काटो", "फोन काटो", "कॉल काट दो", "फोन काट दो",
        "कॉल रिजेक्ट करो", "रिजेक्ट करो", "कॉल मत लो", "फोन मत लो", "मत उठाओ",
        "कॉल मत उठाओ", "फोन मत उठाओ", "कॉल मत काटो",
        "நிராகரி", "நிராகரிக்கவும்", "காலை நிராகரி", "கால் நிராகரி", "கால் கட் பண்ணு",
        "கால் கட் பண்ணுங்க", "போனை கட் பண்ணு", "போனை வை", "அழைப்பை துண்டி", "துண்டிக்கவும்",
        "எடுக்காதே", "எடுக்க வேண்டாம்", "கால் எடுக்காதே", "கால் வேண்டாம்", "வேண்டாம்",
        "call కట్ చేయి", "phone కట్ చేయి", "call disconnect చేయి", "ఫోన్ disconnect చేయి",
        "కాల్ disconnect చేయి", "call काटो", "phone काटो", "call கட் பண்ணு",
        "phone கட் பண்ணு", "call நிராகரி", "phone நிராகரி"
    };

    private static final String[] NEGATED_REJECT_PHRASES = {
        "don't reject", "dont reject", "do not reject", "don't decline", "dont decline",
        "do not decline", "don't hang up", "dont hang up", "do not hang up",
        "don't disconnect", "do not disconnect", "don't cut", "do not cut", "not reject", "never reject",
        "reject mat karo", "reject mat karna", "call mat kaato", "कॉल मत काटो",
        "తిరస్కరించవద్దు", "కట్ చేయవద్దు", "நிராகரிக்காதே", "கட் பண்ணாதே"
    };

    private static final String[] AFFIRMATIVE_ONLY = {
        "yes", "yeah", "yep", "ok", "okay", "हाँ", "हां", "जी हाँ", "अवును", "అవును", "ஆம்", "ஆமாம்"
    };

    private static final String[] NEGATIVE_ONLY = {
        "no", "nope", "नहीं", "नहि", "వద్దు", "కాదు", "வேண்டாம்", "இல்லை"
    };

    private static final String[] CALLER_INFO_PHRASES = {
        "who is calling", "who s calling", "who is this", "who called", "who is the caller",
        "tell me who is calling", "tell me the caller name", "what is the caller name", "caller name",
        "caller evaru", "call evaru", "caller peru cheppu", "ఎవరు కాల్ చేస్తున్నారు", "ఎవరు ఫోన్ చేస్తున్నారు",
        "ఎవరి కాల్", "ఎవరు కాల్ చేశారు", "కాల్ ఎవరు చేస్తున్నారు",
        "कौन कॉल कर रहा है", "कौन फोन कर रहा है", "किसका फोन है", "कॉल किसका है", "कॉलर कौन है",
        "யார் அழைக்கிறார்கள்", "யார் கால் செய்கிறார்கள்", "யாருடைய அழைப்பு", "யார் போன் செய்கிறார்",
        "கால் யார்"
    };

    private static final String[] REPEAT_PHRASES = {
        "repeat", "repeat that", "repeat caller", "say again", "say that again", "one more time",
        "tell me again", "మళ్లీ చెప్పు", "మళ్ళీ చెప్పు", "ఇంకోసారి చెప్పు", "మరొకసారి చెప్పు",
        "फिर से बताओ", "दोबारा बताओ", "एक बार फिर बताइए",
        "மீண்டும் சொல்லுங்கள்", "மறுபடியும் சொல்லு", "இன்னொரு முறை சொல்லுங்கள்"
    };

    private static final String[] WAIT_PHRASES = {
        "wait", "wait a bit", "wait a minute", "hold on", "not yet", "not now", "let it ring",
        "keep ringing", "give me a moment", "i am busy", "i m busy", "ఇంకా ఆగు", "కాసేపు ఆగు",
        "ఇప్పుడే వద్దు", "తర్వాత చూద్దాం", "रुको", "थोड़ी देर रुको", "अभी नहीं", "मुझे समय दो",
        "காத்திரு", "கொஞ்சம் இரு", "இப்ப வேண்டாம்", "சிறிது நேரம் காத்திரு"
    };

    private IncomingCallCommandMatcher() {
    }

    public static Decision match(String transcript) {
        String normalized = normalize(transcript);
        if (normalized.isEmpty()) {
            return Decision.NONE;
        }

        if (containsAny(normalized, NEGATED_REJECT_PHRASES)) {
            return Decision.AMBIGUOUS;
        }

        boolean callerInfo = containsIntent(normalized, CALLER_INFO_PHRASES);
        boolean repeatPrompt = containsIntent(normalized, REPEAT_PHRASES);
        boolean wait = containsIntent(normalized, WAIT_PHRASES);
        int contextualIntentCount = (callerInfo ? 1 : 0) + (repeatPrompt ? 1 : 0) + (wait ? 1 : 0);
        if (contextualIntentCount > 1) {
            return Decision.AMBIGUOUS;
        }

        if (containsIntent(normalized, new String[]{"no answer"})) {
            return Decision.REJECT;
        }

        String withoutExplicitNegativeAnswer = removePhrases(normalized, new String[]{
            "don't answer", "dont answer", "do not answer", "don't pick up", "dont pick up",
            "do not pick up", "don't accept", "dont accept", "do not accept",
            "don't take the call", "do not take the call", "मत उठाओ", "कॉल मत उठाओ", "फोन मत उठाओ",
            "कॉल मत लो", "ఫోన్ ఎత్తకు", "కాల్ ఎత్తకు", "ఎత్తవద్దు", "తీసుకోవద్దు",
            "கால் எடுக்காதே", "எடுக்காதே", "கால் வேண்டாம்"
        });
        boolean answer = containsIntent(withoutExplicitNegativeAnswer, ANSWER_PHRASES);
        boolean reject = containsIntent(normalized, REJECT_PHRASES);
        boolean affirmative = matchesStandaloneCommand(normalized, AFFIRMATIVE_ONLY);
        boolean negative = matchesStandaloneCommand(normalized, NEGATIVE_ONLY);
        boolean affirmativeCue = affirmative || containsToken(normalized, AFFIRMATIVE_ONLY);
        boolean negativeCue = negative || containsToken(normalized, NEGATIVE_ONLY);
        boolean answerCue = containsToken(normalized, ANSWER_CUES);
        boolean rejectCue = containsToken(normalized, REJECT_CUES);

        if (((answer || affirmative) && (reject || negative)) ||
            (answerCue && rejectCue) ||
            (answerCue && negativeCue) ||
            (rejectCue && affirmativeCue) ||
            (answer && negativeCue) ||
            (reject && affirmativeCue) ||
            (contextualIntentCount > 0 && (answerCue || rejectCue || answer || reject))
        ) {
            return Decision.AMBIGUOUS;
        }
        if (reject || negative) {
            return Decision.REJECT;
        }
        if (answer || affirmative) {
            return Decision.ANSWER;
        }
        if (callerInfo) {
            return Decision.CALLER_INFO;
        }
        if (repeatPrompt) {
            return Decision.REPEAT_PROMPT;
        }
        if (wait) {
            return Decision.WAIT;
        }
        return Decision.NONE;
    }

    public static String firstDecisionCandidate(List<String> transcripts) {
        if (transcripts == null) {
            return null;
        }
        for (String transcript : transcripts) {
            if (match(transcript) != Decision.NONE) {
                return transcript;
            }
        }
        return null;
    }

    private static String removePhrases(String source, String[] phrases) {
        String result = " " + source + " ";
        for (String phrase : phrases) {
            String normalizedPhrase = normalize(phrase);
            result = result.replace(" " + normalizedPhrase + " ", " ");
        }
        return result.trim().replaceAll("\\s+", " ");
    }

    private static boolean containsAny(String source, String[] phrases) {
        String paddedSource = " " + source + " ";
        for (String phrase : phrases) {
            String normalizedPhrase = normalize(phrase);
            if (!normalizedPhrase.isEmpty() && paddedSource.contains(" " + normalizedPhrase + " ")) {
                return true;
            }
        }
        return false;
    }

    private static boolean containsIntent(String source, String[] phrases) {
        String paddedSource = " " + source + " ";
        for (String phrase : phrases) {
            String normalizedPhrase = normalize(phrase);
            if (normalizedPhrase.contains(" ") && paddedSource.contains(" " + normalizedPhrase + " ")) {
                return true;
            }
        }
        return matchesStandaloneCommand(source, phrases);
    }

    private static boolean matchesStandaloneCommand(String source, String[] phrases) {
        String command = stripCommandFiller(source);
        if (command.isEmpty()) {
            return false;
        }
        for (String phrase : phrases) {
            if (command.equals(normalize(phrase))) {
                return true;
            }
        }
        return false;
    }

    private static boolean containsToken(String source, String[] tokens) {
        String paddedSource = " " + source + " ";
        for (String token : tokens) {
            String normalizedToken = normalize(token);
            if (!normalizedToken.isEmpty() && paddedSource.contains(" " + normalizedToken + " ")) {
                return true;
            }
        }
        return false;
    }

    private static String stripCommandFiller(String source) {
        String command = source;
        for (int attempt = 0; attempt < 5; attempt++) {
            String previous = command;
            command = command.replaceFirst(
                    "^(?:hey|hello|hi|ok|okay|please|kindly|can you|could you|would you|will you)\\s+",
                    ""
            );
            command = command.replaceFirst("^(?:unis|units|younis|eunice)\\b\\s*", "");
            if (command.equals(previous)) {
                break;
            }
        }
        return command.replaceFirst("(?:\\s+(?:please|now|for me|sir|madam))+$", "").trim();
    }

    private static final String[] ANSWER_CUES = {
        "answer", "accept", "pick up", "उठाओ", "उठा लो", "स्वीकार", "जवाब",
        "ఎత్తు", "ఎత్తండి", "తీసుకో", "స్వీకరించు", "అంగీకరించు",
        "எடு", "ஏற்கவும்", "ஏற்றுக்கொள்", "பதில்"
    };

    private static final String[] REJECT_CUES = {
        "reject", "decline", "hang up", "disconnect", "cut the call", "अस्वीकार", "काटो",
        "రద్దు", "తిరస్కరించు", "కట్", "நிராகரி", "துண்டி", "கட்"
    };

    private static String normalize(String source) {
        if (source == null) {
            return "";
        }
        String normalized = Normalizer.normalize(source, Normalizer.Form.NFKC)
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^\\p{L}\\p{N}]+", " ");
        return normalized.trim().replaceAll("\\s+", " ");
    }
}

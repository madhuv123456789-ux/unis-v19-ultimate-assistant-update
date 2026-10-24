package com.unis.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.util.Arrays;
import org.junit.Test;

public class IncomingCallCommandMatcherTest {

    @Test
    public void recognizesEnglishAnswerAndRejectPhrases() {
        assertEquals(IncomingCallCommandMatcher.Decision.ANSWER, IncomingCallCommandMatcher.match("Hey UNIS, pick up the call"));
        assertEquals(IncomingCallCommandMatcher.Decision.ANSWER, IncomingCallCommandMatcher.match("please accept the call"));
        assertEquals(IncomingCallCommandMatcher.Decision.ANSWER, IncomingCallCommandMatcher.match("answer my call"));
        assertEquals(IncomingCallCommandMatcher.Decision.ANSWER, IncomingCallCommandMatcher.match("pick up my call"));
        assertEquals(IncomingCallCommandMatcher.Decision.REJECT, IncomingCallCommandMatcher.match("decline this call"));
        assertEquals(IncomingCallCommandMatcher.Decision.REJECT, IncomingCallCommandMatcher.match("hang up"));
    }

    @Test
    public void selectsFirstRecognizedCallCommandFromRankedTranscripts() {
        assertEquals(
            "accept the call",
            IncomingCallCommandMatcher.firstDecisionCandidate(
                Arrays.asList("call me later", "accept the call", "reject the call")
            )
        );
        assertEquals(
            "answer or reject",
            IncomingCallCommandMatcher.firstDecisionCandidate(
                Arrays.asList("answer or reject", "answer the call")
            )
        );
        assertNull(IncomingCallCommandMatcher.firstDecisionCandidate(Arrays.asList("call me later", "unknown words")));
    }

    @Test
    public void recognizesNativeIndianLanguageCommands() {
        assertEquals(IncomingCallCommandMatcher.Decision.ANSWER, IncomingCallCommandMatcher.match("ఫోన్ ఎత్తు"));
        assertEquals(IncomingCallCommandMatcher.Decision.REJECT, IncomingCallCommandMatcher.match("కాల్ కట్ చేయి"));
        assertEquals(IncomingCallCommandMatcher.Decision.ANSWER, IncomingCallCommandMatcher.match("कॉल उठा लो"));
        assertEquals(IncomingCallCommandMatcher.Decision.REJECT, IncomingCallCommandMatcher.match("कॉल काट दो"));
        assertEquals(IncomingCallCommandMatcher.Decision.ANSWER, IncomingCallCommandMatcher.match("போனை எடு"));
        assertEquals(IncomingCallCommandMatcher.Decision.REJECT, IncomingCallCommandMatcher.match("கால் கட் பண்ணு"));
    }

    @Test
    public void recognizesCrossLanguageMixedPhrases() {
        assertEquals(IncomingCallCommandMatcher.Decision.ANSWER, IncomingCallCommandMatcher.match("answer చేయి"));
        assertEquals(IncomingCallCommandMatcher.Decision.REJECT, IncomingCallCommandMatcher.match("reject చేయి"));
        assertEquals(IncomingCallCommandMatcher.Decision.REJECT, IncomingCallCommandMatcher.match("కాల్ కట్ చెయ్యి"));
        assertEquals(IncomingCallCommandMatcher.Decision.ANSWER, IncomingCallCommandMatcher.match("call lift chey"));
        assertEquals(IncomingCallCommandMatcher.Decision.ANSWER, IncomingCallCommandMatcher.match("phone uthao"));
        assertEquals(IncomingCallCommandMatcher.Decision.ANSWER, IncomingCallCommandMatcher.match("call attend pannu"));
        assertEquals(IncomingCallCommandMatcher.Decision.ANSWER, IncomingCallCommandMatcher.match("call \u0c0e\u0c24\u0c4d\u0c24\u0c41"));
        assertEquals(IncomingCallCommandMatcher.Decision.ANSWER, IncomingCallCommandMatcher.match("call எடு"));
        assertEquals(IncomingCallCommandMatcher.Decision.ANSWER, IncomingCallCommandMatcher.match("phone उठाओ"));
        assertEquals(IncomingCallCommandMatcher.Decision.ANSWER, IncomingCallCommandMatcher.match("call ಎత్తు"));
        assertEquals(IncomingCallCommandMatcher.Decision.REJECT, IncomingCallCommandMatcher.match("call cut cheyyi"));
        assertEquals(IncomingCallCommandMatcher.Decision.REJECT, IncomingCallCommandMatcher.match("call కట్ చేయి"));
        assertEquals(IncomingCallCommandMatcher.Decision.REJECT, IncomingCallCommandMatcher.match("call काटो"));
        assertEquals(IncomingCallCommandMatcher.Decision.REJECT, IncomingCallCommandMatcher.match("call கட் பண்ணு"));
        assertEquals(IncomingCallCommandMatcher.Decision.REJECT, IncomingCallCommandMatcher.match("call reject karo"));
        assertEquals(IncomingCallCommandMatcher.Decision.REJECT, IncomingCallCommandMatcher.match("call reject pannu"));
        assertEquals(IncomingCallCommandMatcher.Decision.REJECT, IncomingCallCommandMatcher.match("phone disconnect chey"));
        assertEquals(IncomingCallCommandMatcher.Decision.REJECT, IncomingCallCommandMatcher.match("కాల్ disconnect చేయి"));
    }

    @Test
    public void doesNotGuessWhenIntentsConflictOrAreUnclear() {
        assertEquals(IncomingCallCommandMatcher.Decision.AMBIGUOUS, IncomingCallCommandMatcher.match("answer or reject"));
        assertEquals(IncomingCallCommandMatcher.Decision.AMBIGUOUS, IncomingCallCommandMatcher.match("don't reject the call"));
        assertEquals(IncomingCallCommandMatcher.Decision.AMBIGUOUS, IncomingCallCommandMatcher.match("answer the call and cut it"));
        assertEquals(IncomingCallCommandMatcher.Decision.AMBIGUOUS, IncomingCallCommandMatcher.match("answer or no"));
        assertEquals(IncomingCallCommandMatcher.Decision.REJECT, IncomingCallCommandMatcher.match("no answer"));
        assertEquals(IncomingCallCommandMatcher.Decision.NONE, IncomingCallCommandMatcher.match("what time is it"));
    }

    @Test
    public void explicitNegativeAnswerMeansReject() {
        assertEquals(IncomingCallCommandMatcher.Decision.REJECT, IncomingCallCommandMatcher.match("do not answer the call"));
        assertEquals(IncomingCallCommandMatcher.Decision.REJECT, IncomingCallCommandMatcher.match("फोन मत उठाओ"));
        assertEquals(IncomingCallCommandMatcher.Decision.REJECT, IncomingCallCommandMatcher.match("కాల్ ఎత్తవద్దు"));
        assertEquals(IncomingCallCommandMatcher.Decision.REJECT, IncomingCallCommandMatcher.match("கால் எடுக்காதே"));
    }

    @Test
    public void recognizesSafeContextualCallIntentsWithoutAnsweringOrRejecting() {
        assertEquals(IncomingCallCommandMatcher.Decision.CALLER_INFO, IncomingCallCommandMatcher.match("who is calling"));
        assertEquals(IncomingCallCommandMatcher.Decision.CALLER_INFO, IncomingCallCommandMatcher.match("కాల్ ఎవరు చేస్తున్నారు"));
        assertEquals(IncomingCallCommandMatcher.Decision.CALLER_INFO, IncomingCallCommandMatcher.match("कॉलर कौन है"));
        assertEquals(IncomingCallCommandMatcher.Decision.CALLER_INFO, IncomingCallCommandMatcher.match("யார் அழைக்கிறார்கள்"));
        assertEquals(IncomingCallCommandMatcher.Decision.REPEAT_PROMPT, IncomingCallCommandMatcher.match("repeat that"));
        assertEquals(IncomingCallCommandMatcher.Decision.WAIT, IncomingCallCommandMatcher.match("let it ring"));
        assertEquals(IncomingCallCommandMatcher.Decision.WAIT, IncomingCallCommandMatcher.match("ఇంకా ఆగు"));
    }
}

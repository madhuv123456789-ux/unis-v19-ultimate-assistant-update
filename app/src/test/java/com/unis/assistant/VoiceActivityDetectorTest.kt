package com.unis.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceActivityDetectorTest {
    @Test
    fun ignoresBackgroundNoiseAndRequiresSustainedSpeech() {
        val detector = VoiceActivityDetector()

        repeat(20) {
            assertEquals(VoiceActivityDetector.Event.NONE, detector.processPcm16Le(frame(140), FRAME_BYTES))
        }
        assertEquals(VoiceActivityDetector.Event.NONE, detector.processPcm16Le(frame(1_500), FRAME_BYTES))
        assertFalse(detector.isSpeechActive)
        assertEquals(VoiceActivityDetector.Event.NONE, detector.processPcm16Le(frame(1_500), FRAME_BYTES))
        assertEquals(
            VoiceActivityDetector.Event.SPEECH_STARTED,
            detector.processPcm16Le(frame(1_500), FRAME_BYTES)
        )
        assertTrue(detector.isSpeechActive)
    }

    @Test
    fun endsSpeechOnlyAfterTheConfiguredSilenceHangover() {
        val detector = VoiceActivityDetector()
        repeat(3) { detector.processPcm16Le(frame(1_500), FRAME_BYTES) }
        assertTrue(detector.isSpeechActive)

        repeat(23) {
            assertEquals(VoiceActivityDetector.Event.NONE, detector.processPcm16Le(frame(0), FRAME_BYTES))
            assertTrue(detector.isSpeechActive)
        }
        assertEquals(
            VoiceActivityDetector.Event.SPEECH_ENDED,
            detector.processPcm16Le(frame(0), FRAME_BYTES)
        )
        assertFalse(detector.isSpeechActive)
    }

    @Test
    fun resetClearsActivityAndAdaptiveState() {
        val detector = VoiceActivityDetector()
        repeat(3) { detector.processPcm16Le(frame(1_500), FRAME_BYTES) }
        detector.reset()

        assertFalse(detector.isSpeechActive)
        assertEquals(VoiceActivityDetector.Event.NONE, detector.processPcm16Le(frame(0), FRAME_BYTES))
    }

    private fun frame(amplitude: Int): ByteArray {
        val frame = ByteArray(FRAME_BYTES)
        for (index in frame.indices step 2) {
            frame[index] = amplitude.toByte()
            frame[index + 1] = (amplitude shr 8).toByte()
        }
        return frame
    }

    private companion object {
        const val FRAME_BYTES = 640
    }
}

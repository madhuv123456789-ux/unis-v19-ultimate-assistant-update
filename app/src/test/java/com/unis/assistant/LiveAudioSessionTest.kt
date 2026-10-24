package com.unis.assistant

import android.media.AudioManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveAudioSessionTest {
    @Test
    fun buildsSecureWebSocketRequestUrlForHttpsBackend() {
        assertEquals(
            "https://example.com/ws/live-audio",
            buildLiveAudioWebSocketUrl("https://example.com")
        )
    }

    @Test
    fun buildsWebSocketRequestUrlForHttpBackend() {
        assertEquals(
            "http://example.com/ws/live-audio",
            buildLiveAudioWebSocketUrl("http://example.com")
        )
    }

    @Test
    fun rejectsInvalidBackendUrl() {
        assertNull(buildLiveAudioWebSocketUrl("not-a-url"))
    }

    @Test
    fun buildsSecureVoipWebSocketUrlForCloudflareBackend() {
        assertEquals(
            "wss://unis.unis-assistant.in/ws/voip",
            buildVoipSignalingUrl("https://unis.unis-assistant.in")
        )
    }

    @Test
    fun buildsLocalVoipWebSocketUrlOnlyForPrivateLanAddresses() {
        assertEquals(
            "ws://192.168.150.101:8080/ws/voip",
            buildVoipSignalingUrl("http://192.168.150.101:8080")
        )
        assertNull(buildVoipSignalingUrl("http://example.com:8080"))
    }

    @Test
    fun explainsServerErrorsForLiveConnectionFailures() {
        assertEquals(
            "Live voice server is unavailable (HTTP 502). Please try again later.",
            liveAudioConnectionFailureMessage(502)
        )
    }

    @Test
    fun explainsAuthenticationErrorsForLiveConnectionFailures() {
        assertEquals(
            "Live voice authentication failed. Reconnect the assistant.",
            liveAudioConnectionFailureMessage(401)
        )
    }

    @Test
    fun livePlaybackUsesNormalAudioModeUnlessTelephonyOwnsAudio() {
        assertEquals(AudioManager.MODE_NORMAL, liveAudioPlaybackMode(AudioManager.MODE_IN_COMMUNICATION))
        assertEquals(AudioManager.MODE_NORMAL, liveAudioPlaybackMode(AudioManager.MODE_RINGTONE))
        assertNull(liveAudioPlaybackMode(AudioManager.MODE_IN_CALL))
    }

    @Test
    fun doesNotStartSecondVoiceRecognizerWhenResumingFullDuplexLiveMode() {
        assertFalse(shouldStartForegroundVoiceRecognition(continuousLiveMode = true, passiveMode = true))
        assertTrue(shouldStartForegroundVoiceRecognition(continuousLiveMode = false, passiveMode = true))
        assertFalse(shouldStartForegroundVoiceRecognition(continuousLiveMode = false, passiveMode = false))
    }

    @Test
    fun livePlaybackBufferKeepsAtLeastFourHundredMillisecondsOfAudio() {
        assertEquals(19_200, liveAudioPlaybackBufferSize(9_600, 24_000))
        assertEquals(24_000, liveAudioPlaybackBufferSize(24_000, 24_000))
    }

    @Test
    fun liveAudioLevelTracksPcmAmplitudeAndIgnoresSilence() {
        val silence = ByteArray(640)
        val softVoice = pcmSamples(320, 500)
        val loudVoice = pcmSamples(320, 8_000)

        assertEquals(0f, liveAudioRmsLevel(silence, silence.size), 0.001f)
        val softLevel = liveAudioRmsLevel(softVoice, softVoice.size)
        val loudLevel = liveAudioRmsLevel(loudVoice, loudVoice.size)
        assertTrue(softLevel > 0f)
        assertTrue(loudLevel > softLevel)
        assertEquals(0f, liveAudioRmsLevel(loudVoice, 0), 0.001f)
    }

    @Test
    fun suppressesMicrophoneUploadWhileAssistantPlaybackIsActive() {
        assertTrue(shouldSuppressLiveMicrophoneUpload(true, 10_000, 9_000))
    }

    @Test
    fun suppressesMicrophoneUploadUntilPlaybackQuietWindowEnds() {
        assertTrue(shouldSuppressLiveMicrophoneUpload(false, 9_999, 10_000))
        assertFalse(shouldSuppressLiveMicrophoneUpload(false, 10_000, 10_000))
    }

    @Test
    fun limitsLiveCameraFramesToOnePerSecond() {
        assertTrue(shouldSendLiveCameraFrame(5_000, 0))
        assertFalse(shouldSendLiveCameraFrame(5_999, 5_000))
        assertTrue(shouldSendLiveCameraFrame(6_000, 5_000))
    }

    private fun pcmSamples(sampleCount: Int, sample: Int): ByteArray =
        ByteArray(sampleCount * 2).also { pcm ->
            for (index in 0 until sampleCount) {
                pcm[index * 2] = sample.toByte()
                pcm[index * 2 + 1] = (sample shr 8).toByte()
            }
        }

    @Test
    fun buildsSecureWebSocketUrlForVoipSignaling() {
        assertEquals(
            "wss://api.unisapp.com/ws/voip",
            buildVoipSignalingUrl("https://api.unisapp.com")
        )
    }

    @Test
    fun rejectsInsecureOrInvalidVoipSignalingUrls() {
        assertNull(buildVoipSignalingUrl("http://example.com"))
        assertNull(buildVoipSignalingUrl("not-a-url"))
    }
}

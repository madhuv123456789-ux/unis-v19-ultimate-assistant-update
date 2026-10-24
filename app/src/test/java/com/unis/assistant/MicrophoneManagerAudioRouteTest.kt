package com.unis.assistant

import android.media.AudioManager
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MicrophoneManagerAudioRouteTest {
    @Test
    fun resetsCommunicationModeAfterLastBluetoothRouteDisconnects() {
        assertTrue(
            shouldResetAudioModeAfterBluetoothDisconnect(
                AudioManager.MODE_IN_COMMUNICATION,
                bluetoothCommunicationRouteActive = false
            )
        )
    }

    @Test
    fun communicationModeIsUsedOnlyForAnActiveBluetoothRoute() {
        assertTrue(
            shouldUseCommunicationAudioMode(
                AudioManager.MODE_NORMAL,
                bluetoothCommunicationRouteActive = true
            )
        )
        assertFalse(
            shouldUseCommunicationAudioMode(
                AudioManager.MODE_NORMAL,
                bluetoothCommunicationRouteActive = false
            )
        )
        assertFalse(
            shouldUseCommunicationAudioMode(
                AudioManager.MODE_IN_CALL,
                bluetoothCommunicationRouteActive = true
            )
        )
    }

    @Test
    fun preservesTelephonyCallMode() {
        assertFalse(
            shouldResetAudioModeAfterBluetoothDisconnect(
                AudioManager.MODE_IN_CALL,
                bluetoothCommunicationRouteActive = false
            )
        )
    }

    @Test
    fun callerAnnouncementUsesNormalModeUnlessTelephonyOwnsAudio() {
        assertTrue(shouldUseNormalAudioModeForCallAnnouncement(AudioManager.MODE_IN_COMMUNICATION))
        assertTrue(shouldUseNormalAudioModeForCallAnnouncement(AudioManager.MODE_RINGTONE))
        assertFalse(shouldUseNormalAudioModeForCallAnnouncement(AudioManager.MODE_IN_CALL))
    }

    @Test
    fun assistantSpeechUsesNormalModeUnlessTelephonyOwnsAudio() {
        assertTrue(shouldUseNormalAudioModeForAssistantSpeech(AudioManager.MODE_IN_COMMUNICATION))
        assertTrue(shouldUseNormalAudioModeForAssistantSpeech(AudioManager.MODE_RINGTONE))
        assertFalse(shouldUseNormalAudioModeForAssistantSpeech(AudioManager.MODE_IN_CALL))
    }

    @Test
    fun keepsCommunicationModeWhileBluetoothRouteRemainsActive() {
        assertFalse(
            shouldResetAudioModeAfterBluetoothDisconnect(
                AudioManager.MODE_IN_COMMUNICATION,
                bluetoothCommunicationRouteActive = true
            )
        )
    }

    @Test
    fun leavesNormalAndOtherAudioModesAlone() {
        assertFalse(
            shouldResetAudioModeAfterBluetoothDisconnect(
                AudioManager.MODE_NORMAL,
                bluetoothCommunicationRouteActive = false
            )
        )
        assertFalse(
            shouldResetAudioModeAfterBluetoothDisconnect(
                AudioManager.MODE_RINGTONE,
                bluetoothCommunicationRouteActive = false
            )
        )
    }
}

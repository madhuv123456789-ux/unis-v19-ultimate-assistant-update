package com.unis.assistant

import kotlin.math.sqrt

internal class VoiceActivityDetector(
    private val minimumSpeechFrames: Int = 3,
    private val silenceFramesToEnd: Int = 24
) {
    enum class Event {
        NONE,
        SPEECH_STARTED,
        SPEECH_ENDED
    }

    private var noiseFloorRms = INITIAL_NOISE_FLOOR_RMS
    private var speechCandidateFrames = 0
    private var silenceFrames = 0
    @Volatile var isSpeechActive: Boolean = false
        private set

    fun processPcm16Le(frame: ByteArray, byteCount: Int): Event {
        val sampleCount = byteCount.coerceIn(0, frame.size) / BYTES_PER_SAMPLE
        if (sampleCount == 0) return Event.NONE
        var energy = 0.0
        var index = 0
        repeat(sampleCount) {
            val sample = ((frame[index + 1].toInt() shl 8) or
                (frame[index].toInt() and 0xFF)).toShort().toInt()
            energy += sample.toDouble() * sample
            index += BYTES_PER_SAMPLE
        }
        val rms = sqrt(energy / sampleCount)

        if (isSpeechActive) {
            val endThreshold = maxOf(MIN_END_RMS, noiseFloorRms * END_NOISE_MULTIPLIER)
            if (rms < endThreshold) {
                silenceFrames++
                if (silenceFrames >= silenceFramesToEnd) {
                    isSpeechActive = false
                    silenceFrames = 0
                    speechCandidateFrames = 0
                    return Event.SPEECH_ENDED
                }
            } else {
                silenceFrames = 0
            }
            return Event.NONE
        }

        val startThreshold = maxOf(MIN_START_RMS, noiseFloorRms * START_NOISE_MULTIPLIER)
        if (rms >= startThreshold) {
            speechCandidateFrames++
            if (speechCandidateFrames >= minimumSpeechFrames) {
                isSpeechActive = true
                silenceFrames = 0
                return Event.SPEECH_STARTED
            }
        } else {
            speechCandidateFrames = 0
            noiseFloorRms += (rms.coerceAtMost(noiseFloorRms * NOISE_SAMPLE_CAP) - noiseFloorRms) *
                NOISE_FLOOR_SMOOTHING
        }
        return Event.NONE
    }

    fun reset() {
        noiseFloorRms = INITIAL_NOISE_FLOOR_RMS
        speechCandidateFrames = 0
        silenceFrames = 0
        isSpeechActive = false
    }

    private companion object {
        const val BYTES_PER_SAMPLE = 2
        const val INITIAL_NOISE_FLOOR_RMS = 180.0
        const val MIN_START_RMS = 460.0
        const val MIN_END_RMS = 260.0
        const val START_NOISE_MULTIPLIER = 2.4
        const val END_NOISE_MULTIPLIER = 1.5
        const val NOISE_SAMPLE_CAP = 1.8
        const val NOISE_FLOOR_SMOOTHING = 0.04
    }
}

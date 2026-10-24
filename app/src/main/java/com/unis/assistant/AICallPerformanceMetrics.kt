package com.unis.assistant

import java.util.concurrent.atomic.AtomicLong

internal object AICallPerformancePolicy {
    fun maxPromptCharacters(batterySaver: Boolean): Int = if (batterySaver) 1_200 else 6_000

    fun maxOutputTokens(batterySaver: Boolean): Int = if (batterySaver) 96 else 320

    fun maxPromptCharacters(profile: AICallQualityProfile): Int = when (profile) {
        AICallQualityProfile.BATTERY_SAVER -> 1_200
        AICallQualityProfile.BALANCED -> 6_000
        AICallQualityProfile.HIGH_QUALITY -> 9_000
    }

    fun maxOutputTokens(profile: AICallQualityProfile): Int = when (profile) {
        AICallQualityProfile.BATTERY_SAVER -> 96
        AICallQualityProfile.BALANCED -> 320
        AICallQualityProfile.HIGH_QUALITY -> 384
    }
}

internal object AICallPerformanceTargets {
    const val ANSWER_TO_GREETING_MS = 1_500L
    const val SPEECH_END_TO_RESPONSE_MS = 2_500L
    const val BARGE_IN_STOP_MS = 500L

    fun greetingWithinTarget(durationMs: Long): Boolean =
        durationMs in 0..ANSWER_TO_GREETING_MS

    fun responseWithinTarget(durationMs: Long): Boolean =
        durationMs in 0..SPEECH_END_TO_RESPONSE_MS

    fun bargeInWithinTarget(durationMs: Long): Boolean =
        durationMs in 0..BARGE_IN_STOP_MS
}

internal class AICallPerformanceMetrics {
    private val recognitionMillis = AtomicLong()
    private val recognitionTurns = AtomicLong()
    private val inferenceMillis = AtomicLong()
    private val inferenceTurns = AtomicLong()
    private val ttsStartMillis = AtomicLong()
    private val ttsTurns = AtomicLong()
    private val synthesisMillis = AtomicLong()
    private val synthesisTurns = AtomicLong()
    private val droppedAudioChunks = AtomicLong()
    private val greetingMillis = AtomicLong()
    private val greetingTurns = AtomicLong()
    private val bargeInStopMillis = AtomicLong()
    private val bargeInTurns = AtomicLong()
    private val totalResponseMillis = AtomicLong()
    private val responseTurns = AtomicLong()

    fun recordRecognition(startedAtNanos: Long) {
        recordDuration(recognitionMillis, recognitionTurns, startedAtNanos)
    }

    fun recordInference(startedAtNanos: Long) {
        recordDuration(inferenceMillis, inferenceTurns, startedAtNanos)
    }

    fun recordTtsStarted(startedAtNanos: Long) {
        recordDuration(ttsStartMillis, ttsTurns, startedAtNanos)
    }

    fun recordSynthesis(startedAtNanos: Long) {
        recordDuration(synthesisMillis, synthesisTurns, startedAtNanos)
    }

    fun recordTotalResponse(startedAtNanos: Long) {
        recordDuration(totalResponseMillis, responseTurns, startedAtNanos)
    }

    fun recordDroppedAudioChunk() {
        droppedAudioChunks.incrementAndGet()
    }

    fun recordGreeting(startedAtNanos: Long) {
        recordDuration(greetingMillis, greetingTurns, startedAtNanos)
    }

    fun recordBargeInStop(startedAtNanos: Long) {
        recordDuration(bargeInStopMillis, bargeInTurns, startedAtNanos)
    }

    fun summary(memoryBytes: Long): String =
        "call_metrics stt_avg_ms=${average(recognitionMillis, recognitionTurns)} " +
            "inference_avg_ms=${average(inferenceMillis, inferenceTurns)} " +
            "answer_to_greeting_avg_ms=${average(greetingMillis, greetingTurns)} " +
            "tts_start_avg_ms=${average(ttsStartMillis, ttsTurns)} " +
            "tts_synthesis_avg_ms=${average(synthesisMillis, synthesisTurns)} " +
            "total_response_avg_ms=${average(totalResponseMillis, responseTurns)} " +
            "barge_in_stop_avg_ms=${average(bargeInStopMillis, bargeInTurns)} " +
            "dropped_audio_chunks=${droppedAudioChunks.get()} heap_used_bytes=$memoryBytes"

    private fun recordDuration(total: AtomicLong, count: AtomicLong, startedAtNanos: Long) {
        total.addAndGet(((System.nanoTime() - startedAtNanos).coerceAtLeast(0L)) / NANOS_PER_MILLI)
        count.incrementAndGet()
    }

    private fun average(total: AtomicLong, count: AtomicLong): Long =
        total.get() / count.get().coerceAtLeast(1L)

    private companion object {
        const val NANOS_PER_MILLI = 1_000_000L
    }
}

package com.unis.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AICallPerformanceMetricsTest {
    @Test
    fun batterySaverUsesShorterBoundedCallModelPromptsAndResponses() {
        assertEquals(1_200, AICallPerformancePolicy.maxPromptCharacters(true))
        assertEquals(96, AICallPerformancePolicy.maxOutputTokens(true))
        assertEquals(6_000, AICallPerformancePolicy.maxPromptCharacters(false))
        assertEquals(320, AICallPerformancePolicy.maxOutputTokens(false))
    }

    @Test
    fun qualityProfilesApplyIncreasingButBoundedModelWork() {
        assertEquals(1_200, AICallPerformancePolicy.maxPromptCharacters(AICallQualityProfile.BATTERY_SAVER))
        assertEquals(6_000, AICallPerformancePolicy.maxPromptCharacters(AICallQualityProfile.BALANCED))
        assertEquals(9_000, AICallPerformancePolicy.maxPromptCharacters(AICallQualityProfile.HIGH_QUALITY))
        assertEquals(96, AICallPerformancePolicy.maxOutputTokens(AICallQualityProfile.BATTERY_SAVER))
        assertEquals(320, AICallPerformancePolicy.maxOutputTokens(AICallQualityProfile.BALANCED))
        assertEquals(384, AICallPerformancePolicy.maxOutputTokens(AICallQualityProfile.HIGH_QUALITY))
    }

    @Test
    fun modelVariantsHaveExplicitExpectedStorageRequirements() {
        assertEquals(347_251_840L, OnDeviceLanguageModel.Variant.COMPACT.fileSize)
        assertEquals(977_184_032L, OnDeviceLanguageModel.Variant.STANDARD.fileSize)
        assertTrue(OnDeviceLanguageModel.Variant.STANDARD.fileSize >
            OnDeviceLanguageModel.Variant.COMPACT.fileSize)
    }

    @Test
    fun metricsSummaryContainsAggregateCountersButNoTranscriptInput() {
        val metrics = AICallPerformanceMetrics()
        val startedAt = System.nanoTime()
        metrics.recordRecognition(startedAt)
        metrics.recordInference(startedAt)
        metrics.recordTtsStarted(startedAt)
        metrics.recordSynthesis(startedAt)
        metrics.recordTotalResponse(startedAt)
        metrics.recordDroppedAudioChunk()
        metrics.recordGreeting(startedAt)
        metrics.recordBargeInStop(startedAt)

        val summary = metrics.summary(memoryBytes = 123L)
        assertTrue(summary.contains("stt_avg_ms="))
        assertTrue(summary.contains("inference_avg_ms="))
        assertTrue(summary.contains("answer_to_greeting_avg_ms="))
        assertTrue(summary.contains("tts_start_avg_ms="))
        assertTrue(summary.contains("tts_synthesis_avg_ms="))
        assertTrue(summary.contains("total_response_avg_ms="))
        assertTrue(summary.contains("barge_in_stop_avg_ms="))
        assertTrue(summary.contains("dropped_audio_chunks=1"))
        assertTrue(summary.contains("heap_used_bytes=123"))
        assertEquals(false, summary.contains("caller transcript"))
    }

    @Test
    fun timingTargetsAreExplicitAndBoundaryInclusive() {
        assertTrue(AICallPerformanceTargets.greetingWithinTarget(1_500))
        assertEquals(false, AICallPerformanceTargets.greetingWithinTarget(1_501))
        assertTrue(AICallPerformanceTargets.responseWithinTarget(2_500))
        assertEquals(false, AICallPerformanceTargets.responseWithinTarget(2_501))
        assertTrue(AICallPerformanceTargets.bargeInWithinTarget(500))
        assertEquals(false, AICallPerformanceTargets.bargeInWithinTarget(501))
    }
}

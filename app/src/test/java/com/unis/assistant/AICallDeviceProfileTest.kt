package com.unis.assistant

import android.os.PowerManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AICallDeviceProfileTest {
    @Test
    fun deviceRecommendationsRespectMemoryCpuBatteryAndThermalLimits() {
        assertEquals(
            AICallQualityProfile.BATTERY_SAVER,
            AICallDeviceProfilePolicy.recommend(
                AICallDeviceCapabilities(
                    availableMemoryBytes = 1_000L * 1024 * 1024,
                    cpuCores = 8,
                    supportedAbis = listOf("arm64-v8a"),
                    batteryPercent = 80,
                    thermalStatus = PowerManager.THERMAL_STATUS_NONE
                )
            )
        )
        assertEquals(
            AICallQualityProfile.BALANCED,
            AICallDeviceProfilePolicy.recommend(
                AICallDeviceCapabilities(
                    availableMemoryBytes = 3L * 1024 * 1024 * 1024,
                    cpuCores = 6,
                    supportedAbis = listOf("arm64-v8a"),
                    batteryPercent = 60,
                    thermalStatus = PowerManager.THERMAL_STATUS_NONE
                )
            )
        )
        assertEquals(
            AICallQualityProfile.HIGH_QUALITY,
            AICallDeviceProfilePolicy.recommend(
                AICallDeviceCapabilities(
                    availableMemoryBytes = 6L * 1024 * 1024 * 1024,
                    cpuCores = 8,
                    supportedAbis = listOf("arm64-v8a"),
                    batteryPercent = 80,
                    thermalStatus = PowerManager.THERMAL_STATUS_NONE
                )
            )
        )
    }

    @Test
    fun thermalStressAndBatterySaverAlwaysCapTheEffectiveProfile() {
        assertEquals(
            AICallQualityProfile.BATTERY_SAVER,
            AICallDeviceProfilePolicy.effective(
                AICallQualityProfile.HIGH_QUALITY,
                batterySaverEnabled = false,
                thermalLimited = true
            )
        )
        assertEquals(
            AICallQualityProfile.BATTERY_SAVER,
            AICallDeviceProfilePolicy.effective(
                AICallQualityProfile.HIGH_QUALITY,
                batterySaverEnabled = true,
                thermalLimited = false
            )
        )
    }

    @Test
    fun severeThermalStatusTriggersSafeAiStopThreshold() {
        assertFalse(AICallDeviceProfilePolicy.shouldStopAi(PowerManager.THERMAL_STATUS_MODERATE))
        assertTrue(AICallDeviceProfilePolicy.shouldStopAi(PowerManager.THERMAL_STATUS_SEVERE))
        assertTrue(AICallDeviceProfilePolicy.shouldStopAi(PowerManager.THERMAL_STATUS_CRITICAL))
    }

    @Test
    fun recognitionPolicyOnlyTreatsValidLowConfidenceAsUnclear() {
        assertTrue(AICallRecognitionPolicy.isLowConfidence(0.2f))
        assertFalse(AICallRecognitionPolicy.isLowConfidence(null))
        assertFalse(AICallRecognitionPolicy.isLowConfidence(-1f))
        assertFalse(AICallRecognitionPolicy.isLowConfidence(0.8f))
        assertFalse(AICallRecognitionPolicy.isLowConfidence(Float.NaN))
    }
}

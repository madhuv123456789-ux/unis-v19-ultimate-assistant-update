package com.unis.assistant

import android.app.ActivityManager
import android.content.Context
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager

enum class AICallQualityProfile {
    BATTERY_SAVER,
    BALANCED,
    HIGH_QUALITY
}

internal data class AICallDeviceCapabilities(
    val availableMemoryBytes: Long,
    val cpuCores: Int,
    val supportedAbis: List<String>,
    val batteryPercent: Int?,
    val thermalStatus: Int
)

internal object AICallRecognitionPolicy {
    const val MAX_REPROMPTS = 2
    private const val LOW_CONFIDENCE_THRESHOLD = 0.35f

    fun isLowConfidence(confidence: Float?): Boolean =
        confidence != null &&
            confidence.isFinite() &&
            confidence in 0f..1f &&
            confidence < LOW_CONFIDENCE_THRESHOLD
}

internal object AICallDeviceProfilePolicy {
    fun recommend(capabilities: AICallDeviceCapabilities): AICallQualityProfile {
        if (capabilities.availableMemoryBytes < LOW_MEMORY_BYTES ||
            capabilities.cpuCores <= LOW_CPU_CORES ||
            capabilities.batteryPercent?.let { it <= LOW_BATTERY_PERCENT } == true ||
            capabilities.thermalStatus >= PowerManager.THERMAL_STATUS_MODERATE
        ) return AICallQualityProfile.BATTERY_SAVER

        if (capabilities.availableMemoryBytes >= HIGH_MEMORY_BYTES &&
            capabilities.cpuCores >= HIGH_CPU_CORES &&
            capabilities.thermalStatus <= PowerManager.THERMAL_STATUS_LIGHT
        ) return AICallQualityProfile.HIGH_QUALITY

        return AICallQualityProfile.BALANCED
    }

    fun effective(
        selected: AICallQualityProfile,
        batterySaverEnabled: Boolean,
        thermalLimited: Boolean
    ): AICallQualityProfile =
        if (batterySaverEnabled || thermalLimited) AICallQualityProfile.BATTERY_SAVER else selected

    fun shouldStopAi(thermalStatus: Int): Boolean =
        thermalStatus >= PowerManager.THERMAL_STATUS_SEVERE

    fun read(context: Context): AICallDeviceCapabilities {
        val appContext = context.applicationContext
        val memory = ActivityManager.MemoryInfo()
        appContext.getSystemService(ActivityManager::class.java)?.getMemoryInfo(memory)
        val batteryManager = appContext.getSystemService(BatteryManager::class.java)
        val battery = batteryManager
            ?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            ?.takeIf { it in 0..100 }
        val powerManager = appContext.getSystemService(PowerManager::class.java)
        val thermal = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            powerManager?.currentThermalStatus ?: PowerManager.THERMAL_STATUS_NONE
        } else {
            PowerManager.THERMAL_STATUS_NONE
        }
        return AICallDeviceCapabilities(
            availableMemoryBytes = memory.availMem,
            cpuCores = Runtime.getRuntime().availableProcessors(),
            supportedAbis = Build.SUPPORTED_ABIS.toList(),
            batteryPercent = battery,
            thermalStatus = thermal
        )
    }

    private const val LOW_MEMORY_BYTES = 1_500L * 1024 * 1024
    private const val HIGH_MEMORY_BYTES = 4L * 1024 * 1024 * 1024
    private const val LOW_CPU_CORES = 4
    private const val HIGH_CPU_CORES = 8
    private const val LOW_BATTERY_PERCENT = 15
}

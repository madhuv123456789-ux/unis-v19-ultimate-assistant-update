package com.unis.assistant

import java.util.Locale
import kotlin.math.abs

object LocalNluEngine {
    private enum class Dimension { LENGTH, MASS, TIME, TEMPERATURE }

    private data class UnitDefinition(
        val dimension: Dimension,
        val factorToBase: Double,
        val displayName: String
    )

    private data class ConversionIntent(
        val value: Double,
        val fromUnit: String,
        val toUnit: String
    )

    private val conversionPattern = Regex(
        "^(?:(?:convert|what(?:\\s+is|['’]s)?|how many)\\s+)?" +
            "(-?\\d+(?:\\.\\d+)?)\\s*([a-z°]+)\\s+(?:to|into|in)\\s+([a-z°]+)\\??$",
        RegexOption.IGNORE_CASE
    )

    private val conversionCues = Regex("(?i)^\\s*(?:convert|how many|what(?:\\s+is|['’]s)?)\\b")

    private val units = mapOf(
        "km" to UnitDefinition(Dimension.LENGTH, 1000.0, "kilometers"),
        "kilometer" to UnitDefinition(Dimension.LENGTH, 1000.0, "kilometers"),
        "kilometers" to UnitDefinition(Dimension.LENGTH, 1000.0, "kilometers"),
        "kilometre" to UnitDefinition(Dimension.LENGTH, 1000.0, "kilometers"),
        "kilometres" to UnitDefinition(Dimension.LENGTH, 1000.0, "kilometers"),
        "m" to UnitDefinition(Dimension.LENGTH, 1.0, "meters"),
        "meter" to UnitDefinition(Dimension.LENGTH, 1.0, "meters"),
        "meters" to UnitDefinition(Dimension.LENGTH, 1.0, "meters"),
        "metre" to UnitDefinition(Dimension.LENGTH, 1.0, "meters"),
        "metres" to UnitDefinition(Dimension.LENGTH, 1.0, "meters"),
        "cm" to UnitDefinition(Dimension.LENGTH, 0.01, "centimeters"),
        "centimeter" to UnitDefinition(Dimension.LENGTH, 0.01, "centimeters"),
        "centimeters" to UnitDefinition(Dimension.LENGTH, 0.01, "centimeters"),
        "mm" to UnitDefinition(Dimension.LENGTH, 0.001, "millimeters"),
        "millimeter" to UnitDefinition(Dimension.LENGTH, 0.001, "millimeters"),
        "millimeters" to UnitDefinition(Dimension.LENGTH, 0.001, "millimeters"),
        "mi" to UnitDefinition(Dimension.LENGTH, 1609.344, "miles"),
        "mile" to UnitDefinition(Dimension.LENGTH, 1609.344, "miles"),
        "miles" to UnitDefinition(Dimension.LENGTH, 1609.344, "miles"),
        "ft" to UnitDefinition(Dimension.LENGTH, 0.3048, "feet"),
        "foot" to UnitDefinition(Dimension.LENGTH, 0.3048, "feet"),
        "feet" to UnitDefinition(Dimension.LENGTH, 0.3048, "feet"),
        "in" to UnitDefinition(Dimension.LENGTH, 0.0254, "inches"),
        "inch" to UnitDefinition(Dimension.LENGTH, 0.0254, "inches"),
        "inches" to UnitDefinition(Dimension.LENGTH, 0.0254, "inches"),
        "kg" to UnitDefinition(Dimension.MASS, 1.0, "kilograms"),
        "kilogram" to UnitDefinition(Dimension.MASS, 1.0, "kilograms"),
        "kilograms" to UnitDefinition(Dimension.MASS, 1.0, "kilograms"),
        "g" to UnitDefinition(Dimension.MASS, 0.001, "grams"),
        "gram" to UnitDefinition(Dimension.MASS, 0.001, "grams"),
        "grams" to UnitDefinition(Dimension.MASS, 0.001, "grams"),
        "lb" to UnitDefinition(Dimension.MASS, 0.45359237, "pounds"),
        "lbs" to UnitDefinition(Dimension.MASS, 0.45359237, "pounds"),
        "pound" to UnitDefinition(Dimension.MASS, 0.45359237, "pounds"),
        "pounds" to UnitDefinition(Dimension.MASS, 0.45359237, "pounds"),
        "oz" to UnitDefinition(Dimension.MASS, 0.028349523125, "ounces"),
        "ounce" to UnitDefinition(Dimension.MASS, 0.028349523125, "ounces"),
        "ounces" to UnitDefinition(Dimension.MASS, 0.028349523125, "ounces"),
        "s" to UnitDefinition(Dimension.TIME, 1.0, "seconds"),
        "sec" to UnitDefinition(Dimension.TIME, 1.0, "seconds"),
        "second" to UnitDefinition(Dimension.TIME, 1.0, "seconds"),
        "seconds" to UnitDefinition(Dimension.TIME, 1.0, "seconds"),
        "min" to UnitDefinition(Dimension.TIME, 60.0, "minutes"),
        "minute" to UnitDefinition(Dimension.TIME, 60.0, "minutes"),
        "minutes" to UnitDefinition(Dimension.TIME, 60.0, "minutes"),
        "h" to UnitDefinition(Dimension.TIME, 3600.0, "hours"),
        "hr" to UnitDefinition(Dimension.TIME, 3600.0, "hours"),
        "hour" to UnitDefinition(Dimension.TIME, 3600.0, "hours"),
        "hours" to UnitDefinition(Dimension.TIME, 3600.0, "hours")
    )

    @JvmStatic
    fun answer(query: String?, languageTag: String?): String? {
        val text = query?.trim().orEmpty()
        if (text.isEmpty()) return null

        val conversion = parseConversion(text)
        if (conversion != null) {
            return answerConversion(conversion, languageTag)
        }

        if (conversionCues.containsMatchIn(text) && Regex("(?i)\\b(?:convert|in|into|to)\\b").containsMatchIn(text)) {
            val words = text.lowercase(Locale.ROOT)
            if (words.contains("celsius") || words.contains("fahrenheit") || words.contains("kelvin") || words.contains("°c") || words.contains("°f")) {
                return localized("I could not safely convert those units.", languageTag)
            }
        }

        val calculation = LocalCalculationEngine.evaluateQuery(text) ?: return null
        val value = calculation.value
            ?: return localized("I could not calculate that safely.", languageTag)
        val formatted = LocalCalculationEngine.format(value)
        return when (languageTag?.lowercase(Locale.ROOT)?.substringBefore('-')) {
            "hi" -> "उत्तर $formatted है।"
            "te" -> "సమాధానం $formatted."
            "ta" -> "பதில் $formatted."
            else -> "The answer is $formatted."
        }
    }

    private fun parseConversion(text: String): ConversionIntent? {
        if (text.length > MAX_QUERY_LENGTH) return null
        val match = conversionPattern.matchEntire(text.trim()) ?: return null
        val value = match.groupValues[1].toDoubleOrNull() ?: return null
        if (!value.isFinite() || abs(value) > MAX_CONVERSION_MAGNITUDE) return null
        return ConversionIntent(value, match.groupValues[2].lowercase(Locale.ROOT), match.groupValues[3].lowercase(Locale.ROOT))
    }

    private fun answerConversion(intent: ConversionIntent, languageTag: String?): String {
        val fromTemperature = temperatureScale(intent.fromUnit)
        val toTemperature = temperatureScale(intent.toUnit)
        val converted = if (fromTemperature != null || toTemperature != null) {
            if (fromTemperature == null || toTemperature == null) {
                return localized("I could not safely convert those units.", languageTag)
            }
            val kelvin = temperatureInKelvin(intent.value, fromTemperature)
            if (kelvin < 0.0) {
                return localized("I could not safely convert those units.", languageTag)
            }
            temperatureFromKelvin(kelvin, toTemperature)
        } else {
            val from = units[intent.fromUnit]
                ?: return localized("I do not support that unit conversion offline.", languageTag)
            val to = units[intent.toUnit]
                ?: return localized("I do not support that unit conversion offline.", languageTag)
            if (from.dimension != to.dimension) {
                return localized("Those units measure different things, so I cannot convert them.", languageTag)
            }
            intent.value * from.factorToBase / to.factorToBase
        }

        if (!converted.isFinite() || abs(converted) > MAX_CONVERSION_MAGNITUDE) {
            return localized("That conversion is outside the safe range.", languageTag)
        }
        val unitName = units[intent.toUnit]?.displayName ?: temperatureName(intent.toUnit)
        val result = LocalCalculationEngine.format(converted)
        return when (languageTag?.lowercase(Locale.ROOT)?.substringBefore('-')) {
            "hi" -> "परिणाम $result $unitName है।"
            "te" -> "ఫలితం $result $unitName."
            "ta" -> "முடிவு $result $unitName."
            else -> "$result $unitName."
        }
    }

    private fun temperatureScale(unit: String): String? = when (unit) {
        "c", "°c", "celsius" -> "c"
        "f", "°f", "fahrenheit" -> "f"
        "k", "°k", "kelvin" -> "k"
        else -> null
    }

    private fun temperatureInKelvin(value: Double, from: String): Double = when (from) {
        "c" -> value + 273.15
        "f" -> (value - 32.0) * 5.0 / 9.0 + 273.15
        else -> value
    }

    private fun temperatureFromKelvin(kelvin: Double, to: String): Double = when (to) {
        "c" -> kelvin - 273.15
        "f" -> (kelvin - 273.15) * 9.0 / 5.0 + 32.0
        else -> kelvin
    }

    private fun temperatureName(unit: String): String = when (temperatureScale(unit)) {
        "c" -> "°C"
        "f" -> "°F"
        else -> "K"
    }

    private fun localized(english: String, languageTag: String?): String = when (
        languageTag?.lowercase(Locale.ROOT)?.substringBefore('-')
    ) {
        "hi" -> "मैं इसे ऑफलाइन सुरक्षित रूप से नहीं कर सकता।"
        "te" -> "దీన్ని ఆఫ్‌లైన్‌లో సురక్షితంగా చేయలేను."
        "ta" -> "இதை ஆஃப்லைனில் பாதுகாப்பாகச் செய்ய முடியவில்லை."
        else -> english
    }

    private const val MAX_QUERY_LENGTH = 180
    private const val MAX_CONVERSION_MAGNITUDE = 1.0e100
}
package com.unis.assistant

import java.util.Locale

object AssistantGreetingPolicy {
    @JvmStatic
    fun greeting(ownerName: String?, languageTag: String?, hourOfDay: Int): String {
        val name = ownerName?.trim()?.takeIf { it.isNotEmpty() } ?: "Boss"
        val language = languageTag
            ?.lowercase(Locale.ROOT)
            ?.substringBefore('-')
            .orEmpty()
        return when (language) {
            "te" -> {
                val timeGreeting = when {
                    hourOfDay < 12 -> "శుభోదయం"
                    hourOfDay < 17 -> "శుభ మధ్యాహ్నం"
                    else -> "శుభ సాయంత్రం"
                }
                "హలో $name. $timeGreeting. నేను మీకు ఎలా సహాయం చేయగలను?"
            }
            "hi" -> {
                val timeGreeting = when {
                    hourOfDay < 12 -> "सुप्रभात"
                    hourOfDay < 17 -> "शुभ दोपहर"
                    else -> "शुभ संध्या"
                }
                "नमस्ते $name। $timeGreeting। मैं आपकी कैसे मदद कर सकता हूँ?"
            }
            "ta" -> {
                val timeGreeting = when {
                    hourOfDay < 12 -> "காலை வணக்கம்"
                    hourOfDay < 17 -> "மதிய வணக்கம்"
                    else -> "மாலை வணக்கம்"
                }
                "வணக்கம் $name. $timeGreeting. நான் உங்களுக்கு எப்படி உதவ முடியும்?"
            }
            else -> {
                val timeGreeting = when {
                    hourOfDay < 12 -> "Good morning"
                    hourOfDay < 17 -> "Good afternoon"
                    else -> "Good evening"
                }
                "Hello $name. $timeGreeting. How can I help you today?"
            }
        }
    }
}

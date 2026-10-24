package com.unis.assistant

import android.graphics.Bitmap
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.Locale

object ImageAnalysisOutputPolicy {
    private val dimensionRequest = Regex(
        "(?:\\bresolution\\b|\\bdimensions?\\b|\\bimage\\s+size\\b|" +
            "\\bphoto\\s+size\\b|\\b\\d{3,4}\\s*p\\b|" +
            "\\b(?:how\\s+many|number\\s+of)\\s+pixels?\\b|" +
            "\\bpixels?\\s+(?:wide|high|tall|across)\\b|\\bpixel\\s+(?:dimensions|resolution)\\b|" +
            "రిజల్యూషన్|పిక్సెల్|" +
            "रिज़ॉल्यूशन|पिक्सेल|தெளிவுத்திறன்|பிக்சல்)",
        RegexOption.IGNORE_CASE
    )

    @JvmStatic
    fun shouldIncludeDimensions(prompt: String?): Boolean =
        !prompt.isNullOrBlank() && dimensionRequest.containsMatchIn(prompt)

    @JvmStatic
    fun requestedDimensionsDescription(
        prompt: String?,
        width: Int,
        height: Int,
        languageTag: String?
    ): String? {
        if (!shouldIncludeDimensions(prompt) || width <= 0 || height <= 0) return null
        return dimensionsDescription(width, height, languageTag)
    }

    @JvmStatic
    fun dimensionsDescription(width: Int, height: Int, languageTag: String?): String {
        val dimensions = "$width × $height"
        return when (languageTag?.lowercase(Locale.ROOT)?.substringBefore('-')) {
            "hi" -> "छवि का रिज़ॉल्यूशन: $dimensions पिक्सेल।"
            "te" -> "చిత్ర రిజల్యూషన్: $dimensions పిక్సెల్‌లు."
            "ta" -> "படத் தெளிவுத்திறன்: $dimensions பிக்சல்கள்."
            else -> "Image resolution: $dimensions pixels."
        }
    }
}

object LocalImageAnalysisEngine {
    @JvmStatic
    fun analyze(bitmap: Bitmap, prompt: String?, languageTag: String?): String {
        return analyze(
            InputImage.fromBitmap(bitmap, 0),
            bitmap.width,
            bitmap.height,
            prompt,
            languageTag
        )
    }

    @JvmStatic
    fun analyze(
        inputImage: InputImage,
        width: Int,
        height: Int,
        prompt: String?,
        languageTag: String?
    ): String {
        val labeler = ImageLabeling.getClient(
            ImageLabelerOptions.Builder().setConfidenceThreshold(0.55f).build()
        )
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            val labels = Tasks.await(labeler.process(inputImage))
                .sortedByDescending { it.confidence }
                .take(MAX_LABELS)
                .map { it.text }
            val detectedText = Tasks.await(recognizer.process(inputImage)).text
                .replace(Regex("\\s+"), " ")
                .trim()
                .take(MAX_OCR_CHARACTERS)
            val language = languageTag?.lowercase(Locale.ROOT)?.substringBefore('-')
            return buildString {
                append(when (language) {
                    "hi" -> "चित्र विवरण"
                    "te" -> "చిత్ర వివరాలు"
                    "ta" -> "பட விவரங்கள்"
                    else -> "Image details"
                })
                if (ImageAnalysisOutputPolicy.shouldIncludeDimensions(prompt)) {
                    append("\n")
                    append(ImageAnalysisOutputPolicy.dimensionsDescription(width, height, languageTag))
                }
                if (labels.isNotEmpty()) {
                    append("\n")
                    append(when (language) {
                        "hi" -> "पहचानी गई चीज़ें: "
                        "te" -> "గుర్తించిన అంశాలు: "
                        "ta" -> "அடையாளம் காணப்பட்டவை: "
                        else -> "Likely subjects: "
                    })
                    append(labels.joinToString(", "))
                    append(".")
                }
                if (detectedText.isNotEmpty()) {
                    append("\n")
                    append(when (language) {
                        "hi" -> "चित्र में पढ़ा गया पाठ: "
                        "te" -> "చిత్రంలో చదివిన వచనం: "
                        "ta" -> "படத்தில் படிக்கப்பட்ட உரை: "
                        else -> "Text found in the image: "
                    })
                    append(detectedText)
                }
                if (labels.isEmpty() && detectedText.isEmpty()) {
                    append("\n")
                    append(when (language) {
                        "hi" -> "स्थानीय मॉडल इस चित्र में विषय या पढ़ने योग्य पाठ को भरोसेमंद ढंग से नहीं पहचान पाया।"
                        "te" -> "స్థానిక మోడల్ ఈ చిత్రంలో అంశాలను లేదా చదవగలిగే వచనాన్ని నమ్మదగిన విధంగా గుర్తించలేకపోయింది."
                        "ta" -> "உள்ளூர் மாதிரியால் இந்தப் படத்தில் உள்ள பொருளையோ படிக்கக்கூடிய உரையையோ நம்பகமாக அடையாளம் காண முடியவில்லை."
                        else -> "The local model could not confidently identify a subject or readable text in this image."
                    })
                }
                val cleanPrompt = prompt?.trim()?.takeIf { it.isNotEmpty() }
                if (cleanPrompt != null && labels.isNotEmpty()) {
                    append("\n")
                    append(when (language) {
                        "hi" -> "आपके सवाल के लिए, सबसे मजबूत मिलान है: "
                        "te" -> "మీ ప్రశ్నకు, అత్యంత బలమైన సరిపోలిక: "
                        "ta" -> "உங்கள் கேள்விக்கான வலுவான பொருத்தம்: "
                        else -> "For your question, the strongest visual match is: "
                    })
                    append(labels.first()).append(".")
                }
            }
        } finally {
            recognizer.close()
            labeler.close()
        }
    }

    private const val MAX_LABELS = 5
    private const val MAX_OCR_CHARACTERS = 700
}
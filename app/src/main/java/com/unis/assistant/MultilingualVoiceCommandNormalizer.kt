package com.unis.assistant

import java.util.Locale

object MultilingualVoiceCommandNormalizer {
    private val appOpenSuffixes = listOf(
        "खोलकर दिखाओ", "खोल दीजिए", "खोल दो", "खोलो", "खोलिए", "ओपन करो",
        "తెరిచి చూపించు", "తెరవండి", "తెరువు", "ఓపెన్ చెయ్యండి", "ఓపెన్ చేయండి", "ఓపెన్ చెయ్యి", "ఓపెన్ చేయి",
        "திறந்து காட்டு", "திறக்கவும்", "திறந்து விடு", "திற", "ஓபன் பண்ணு",
        "khol do", "kholo", "kholiye", "teruvu", "teravandi", "open cheyyandi", "open cheyandi", "open cheyyi", "open chey",
        "thir", "thirakkavum", "open pannu"
    )

    private val appOpenPrefixes = listOf(
        "खोलो", "खोलिए", "ओपन करो",
        "తెరువు", "తెరవండి", "ఓపెన్ చేయండి", "ఓపెన్ చెయ్యండి", "ఓపెన్ చేయి", "ఓపెన్ చెయ్యి",
        "திற", "திறக்கவும்", "ஓபன் பண்ணு",
        "open cheyyandi", "open cheyandi", "open cheyyi", "open chey", "open pannu", "open", "launch"
    )

    private val appAliases = mapOf(
        "यूट्यूब" to "YouTube", "यूट्युब" to "YouTube", "యూట్యూబ్" to "YouTube",
        "யூடியூப்" to "YouTube", "யுடியூப்" to "YouTube",
        "व्हाट्सऐप" to "WhatsApp", "व्हाट्सएप" to "WhatsApp", "వాట్సాప్" to "WhatsApp",
        "வாட்ஸ்அப்" to "WhatsApp", "வாட்ஸாப்" to "WhatsApp",
        "सेटिंग्स" to "Settings", "सेटिंग" to "Settings", "సెట్టింగ్స్" to "Settings",
        "அமைப்புகள்" to "Settings",
        "कैमरा" to "Camera", "కెమెరా" to "Camera", "கேமரா" to "Camera",
        "क्रोम" to "Chrome", "క్రోమ్" to "Chrome", "குரோம்" to "Chrome",
        "फोन" to "Phone", "फ़ोन" to "Phone", "ఫోన్" to "Phone", "தொலைபேசி" to "Phone"
    )

    private val playMusicPhrases = setOf(
        "పాట ప్లే చేయి", "పాటలు ప్లే చేయి", "మ్యూజిక్ ప్లే చేయి", "సంగీతం ప్లే చేయి",
        "పాటలు పెట్టు", "మ్యూజిక్ పెట్టు", "పాట ప్లే చేయండి", "పాటలు ప్లే చేయండి",
        "మ్యూజిక్ ప్లే చేయండి", "సంగీతం ప్లే చేయండి", "పాటలు పెట్టండి", "మ్యూజిక్ పెట్టండి",
        "పాట ప్లే చెయ్", "పాట ప్లే చెయ్యి", "పాట పెట్టు", "మ్యూజిక్ ప్లే చెయ్",
        "పాట ప్లే చేయి please", "పాట ప్లే చేయండి please",
        "गाना चलाओ", "गाने चलाओ", "म्यूजिक चलाओ", "संगीत चलाओ",
        "गाना बजाओ", "म्यूजिक बजाओ", "गाना चला दो",
        "பாட்டு போடு", "பாடல்கள் போடு", "இசை இயக்கு", "பாட்டை போடு", "பாடலை இயக்கு",
        "paata play chey", "paata play cheyyi", "music play chey", "paata pettu"
    )

    private val mediaActionPhrases = mapOf(
        "పాట ఆపు" to "pause music", "పాటను ఆపు" to "pause music",
        "మ్యూజిక్ పాజ్ చేయి" to "pause music", "పాట పాజ్ చేయి" to "pause music",
        "गाना रोक दो" to "pause music",
        "म्यूजिक रोक दो" to "pause music", "பாட்டை நிறுத்து" to "pause music",
        "இசையை நிறுத்து" to "pause music",
        "music pause chey" to "pause music", "paata pause chey" to "pause music",
        "పాట ఆపేయి" to "stop music", "మ్యూజిక్ ఆపేయి" to "stop music",
        "సంగీతం ఆపు" to "stop music", "మ్యూజిక్ ఆపు" to "stop music",
        "music aapu" to "stop music", "paata aapu" to "stop music",
        "म्यूजिक बंद करो" to "stop music", "गाना बंद करो" to "stop music",
        "இசையை நிறுத்தவும்" to "stop music", "பாட்டை நிறுத்தவும்" to "stop music",
        "తర్వాతి పాట" to "next song", "తరువాతి పాట" to "next song",
        "next paata" to "next song",
        "నెక్స్ట్ సాంగ్" to "next song", "अगला गाना" to "next song",
        "அடுத்த பாடல்" to "next song",
        "మునుపటి పాట" to "previous song", "వెనుకటి పాట" to "previous song",
        "previous paata" to "previous song",
        "पिछला गाना" to "previous song", "முந்தைய பாடல்" to "previous song",
        "వాల్యూమ్ పెంచు" to "volume up", "సౌండ్ పెంచు" to "volume up",
        "volume penchu" to "volume up", "sound penchu" to "volume up",
        "आवाज बढ़ाओ" to "volume up", "வால்யூம் அதிகப்படுத்து" to "volume up",
        "వాల్యూమ్ తగ్గించు" to "volume down", "సౌండ్ తగ్గించు" to "volume down",
        "volume tagginchu" to "volume down", "sound tagginchu" to "volume down",
        "आवाज कम करो" to "volume down", "வால்யூம் குறை" to "volume down"
    )

    private val deviceAliases = listOf(
        "लाइट्स" to "lights", "लाइट" to "light", "बत्ती" to "light", "बल्ब" to "light",
        "पंखा" to "fan", "प्लग" to "plug", "स्विच" to "switch", "थर्मोस्टेट" to "thermostat",
        "हीटर" to "heater", "कूलर" to "cooler", "ताला" to "lock", "दरवाज़ा" to "door",
        "దీపాలు" to "lights", "దీపం" to "light", "లైట్లు" to "lights", "లైట్" to "light",
        "వెలుగు" to "light", "బల్బ్" to "light", "ఫ్యాన్" to "fan", "ప్లగ్" to "plug",
        "స్విచ్" to "switch", "థర్మోస్టాట్" to "thermostat", "హీటర్" to "heater",
        "కూలర్" to "cooler", "తాళం" to "lock", "తలుపు" to "door",
        "விளக்குகள்" to "lights", "விளக்கு" to "light", "லைட்" to "light", "பல்பு" to "light",
        "மின்விளக்கு" to "light", "விசிறி" to "fan", "ஃபேன்" to "fan", "பிளக்" to "plug",
        "சுவிட்ச்" to "switch", "தெர்மோஸ்டாட்" to "thermostat", "ஹீட்டர்" to "heater",
        "கூலர்" to "cooler", "பூட்டு" to "lock", "கதவு" to "door"
    )

    private val turnOnPhrases = listOf(
        "चालू कर दीजिए", "चालू कर दो", "चालू करो", "चालू करें", "जला दो", "जला दीजिए",
        "ఆన్ చేయండి", "ఆన్ చెయ్యి", "ఆన్ చేయి", "వెలిగించు", "వేయండి", "వేయి",
        "ஆன் பண்ணு", "ஆன் செய்யவும்", "இயக்கு", "ஏற்று",
        "chalu kar do", "chalu karo", "on cheyyi", "on chey", "on pannu"
    )

    private val turnOffPhrases = listOf(
        "बंद कर दीजिए", "बंद कर दो", "बंद करो", "बंद करें", "बुझा दो", "बुझा दीजिए",
        "ఆఫ్ చేయండి", "ఆఫ్ చెయ్యి", "ఆఫ్ చేయి", "ఆర్పివేయి", "ఆర్పు", "ఆపేయి",
        "ஆஃப் பண்ணு", "ஆப் பண்ணு", "அணைக்கவும்", "அணை", "நிறுத்து",
        "band kar do", "band karo", "off cheyyi", "off chey", "off pannu"
    )

    @JvmStatic
    fun normalizeActionCommand(command: String?): String {
        val text = command?.trim().orEmpty()
        if (text.isEmpty()) return text

        normalizeAppOpen(text)?.let { return it }
        normalizeMediaCommand(text)?.let { return it }
        normalizeSmartHome(text)?.let { return it }
        return text
    }

    private fun normalizeMediaCommand(command: String): String? {
        val text = command.trim().trimEnd('.', '!', '?', '।', '。')
        if (text in playMusicPhrases) return "play music"
        return mediaActionPhrases.entries.firstOrNull { (phrase, _) ->
            text.equals(phrase, ignoreCase = true)
        }?.value
    }

    private fun normalizeAppOpen(command: String): String? {
        val text = command.trim().trimEnd('.', '!', '?', '।', '。')
        for (suffix in appOpenSuffixes.sortedByDescending { it.length }) {
            val marker = " $suffix"
            if (text.endsWith(marker, ignoreCase = true)) {
                val target = text.dropLast(marker.length).trim()
                if (target.isNotEmpty()) return "open ${canonicalAppName(target)}"
            }
        }

        for (prefix in appOpenPrefixes.sortedByDescending { it.length }) {
            val marker = "$prefix "
            if (text.startsWith(marker, ignoreCase = true)) {
                val target = text.drop(marker.length).trim()
                if (target.isNotEmpty()) return "open ${canonicalAppName(target)}"
            }
        }
        return null
    }

    private fun canonicalAppName(target: String): String {
        val appName = target.trim()
            .replace(Regex("(?i)\\s+(?:app|application)$"), "")
            .replace(Regex("\\s+యాప్$"), "")
            .replace(Regex("(?:ని|ను)$"), "")
            .trim()
            .trimEnd('\u200C', '\u200D')
        return appAliases[appName.lowercase(Locale.ROOT)] ?: appName
    }

    private fun normalizeSmartHome(command: String): String? {
        var text = command
        val turnOn = replaceTrailingPhrase(text, turnOnPhrases, "turn on")
        if (turnOn != null) {
            text = turnOn
        } else {
            val turnOff = replaceTrailingPhrase(text, turnOffPhrases, "turn off")
            if (turnOff == null) return null
            text = turnOff
        }

        deviceAliases.sortedByDescending { it.first.length }.forEach { (phrase, canonical) ->
            val pattern = Regex(
                "(?<![\\p{L}\\p{N}])${Regex.escape(phrase)}(?![\\p{L}\\p{N}])",
                RegexOption.IGNORE_CASE
            )
            text = pattern.replace(text, canonical)
        }
        return text
    }

    private fun replaceTrailingPhrase(text: String, phrases: List<String>, replacement: String): String? {
        for (phrase in phrases.sortedByDescending { it.length }) {
            val pattern = Regex(
                "\\s+${Regex.escape(phrase)}[.!?।。]*$",
                RegexOption.IGNORE_CASE
            )
            if (pattern.containsMatchIn(text)) {
                val match = pattern.find(text) ?: continue
                val target = text.substring(0, match.range.first).trim()
                if (target.isNotEmpty()) return "$replacement $target"
            }
        }
        return null
    }
}

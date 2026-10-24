package com.unis.assistant

import java.util.Locale

object LocalProblemSolvingEngine {
    fun answer(request: String?, languageTag: String?): String? {
        val text = request?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (text.isEmpty() || LIVE_INFORMATION_REQUEST.containsMatchIn(text)) return null

        val language = languageTag?.lowercase(Locale.ROOT)?.substringBefore('-')
        return when {
            CRISIS_LANGUAGE.containsMatchIn(text) -> crisisResponse(language)
            TECHNICAL_PROBLEM.containsMatchIn(text) && TECHNICAL_CONTEXT.containsMatchIn(text) ->
                technicalTroubleshooting(language)
            OVERWHELM.containsMatchIn(text) -> overwhelmSupport(language)
            INTERPERSONAL_PROBLEM.containsMatchIn(text) -> interpersonalSupport(language)
            EMOTIONAL_DISTRESS.containsMatchIn(text) -> emotionalSupport(language)
            GENERAL_PROBLEM_REQUEST.containsMatchIn(text) -> generalProblemSupport(language)
            else -> null
        }
    }

    private fun crisisResponse(language: String?): String = when (language) {
        "te" -> "మీరు లేదా మరెవరైనా తక్షణ ప్రమాదంలో ఉంటే, వెంటనే దగ్గరలోని నమ్మకమైన వ్యక్తిని సంప్రదించి స్థానిక అత్యవసర సేవలకు కాల్ చేయండి. మీరు ఇప్పుడు సురక్షితంగా ఉన్నారా?"
        "hi" -> "अगर आपको या किसी और को तुरंत खतरा है, तो अभी किसी भरोसेमंद व्यक्ति से संपर्क करें और स्थानीय आपातकालीन सेवा को कॉल करें। क्या आप इस समय सुरक्षित हैं?"
        "ta" -> "உங்களுக்கோ வேறொருவருக்கோ உடனடி ஆபத்து இருந்தால், இப்போதே நம்பகமான ஒருவரை அணுகி உள்ளூர் அவசர சேவையை அழைக்கவும். நீங்கள் இப்போது பாதுகாப்பாக இருக்கிறீர்களா?"
        else -> "Your safety comes first. If you or someone else may be in immediate danger, contact a trusted person now and call your local emergency service. Are you in immediate danger right now?"
    }

    private fun emotionalSupport(language: String?): String = when (language) {
        "te" -> "ఇది ఎదుర్కోవడం కష్టంగా అనిపిస్తోంది. ముందుగా నెమ్మదిగా ఒక శ్వాస తీసుకుని, ఇప్పుడే మీ నియంత్రణలో ఉన్న ఒక చిన్న విషయాన్ని గుర్తించండి. ఏమి జరిగింది—మీకు వినేవారు కావాలా, ప్రశాంతంగా ఉండటంలో సహాయమా, లేక తదుపరి అడుగు కోసం ప్రణాళికా?"
        "hi" -> "यह स्थिति कठिन लग रही है। पहले धीरे से एक साँस लें और अभी अपने नियंत्रण में मौजूद एक छोटी बात पहचानें। क्या हुआ—आप चाहते हैं कि मैं सुनूँ, शांत होने में मदद करूँ, या अगला कदम सोचने में?"
        "ta" -> "இது உங்களுக்கு கடினமாக இருக்கலாம். முதலில் மெதுவாக ஒரு மூச்சை எடுத்து, இப்போது உங்கள் கட்டுப்பாட்டில் உள்ள ஒரு சிறிய விஷயத்தை நினைத்துப் பாருங்கள். என்ன நடந்தது—நான் கேட்க வேண்டுமா, அமைதியாக உதவ வேண்டுமா, அல்லது அடுத்த படியைத் திட்டமிட வேண்டுமா?"
        else -> "That sounds difficult. Take one slow breath, then name one small thing you can control right now. What happened—and would you like me to listen, help you calm down, or plan a next step?"
    }

    private fun technicalTroubleshooting(language: String?): String = when (language) {
        "te" -> "ముందుగా సురక్షితంగా ఉంటే యాప్ లేదా పరికరాన్ని మళ్లీ ప్రారంభించి, కనెక్షన్‌ను తనిఖీ చేసి, సమస్యను మళ్లీ ఎలా వస్తుందో గమనించండి. డేటాను తొలగించే లేదా రీసెట్ చేసే చర్యలు ఇప్పుడే చేయవద్దు. ఏ పరికరం/యాప్‌లో, ఏ దశలో సమస్య వస్తోంది? కనిపించే ఖచ్చితమైన సందేశం ఏమిటి?"
        "hi" -> "पहले, सुरक्षित हो तो ऐप या डिवाइस फिर से शुरू करें, कनेक्शन जाँचें और देखें कि समस्या किन चरणों में दोबारा आती है। अभी डेटा मिटाने या रीसेट करने वाले कदम न उठाएँ। समस्या किस डिवाइस/ऐप में और किस चरण पर आती है? स्क्रीन पर ठीक क्या संदेश दिखता है?"
        "ta" -> "முதலில், பாதுகாப்பானால் செயலி அல்லது சாதனத்தை மீண்டும் தொடங்கி, இணைப்பைச் சரிபார்த்து, எந்த படிகளில் சிக்கல் மீண்டும் வருகிறது என்று கவனியுங்கள். இப்போது தரவை அழிக்கும் அல்லது மீட்டமைக்கும் செயல்களைச் செய்ய வேண்டாம். எந்த சாதனம்/செயலியில், எந்த கட்டத்தில் இது நடக்கிறது? காட்டப்படும் பிழைச் செய்தி என்ன?"
        else -> "Start with safe checks: restart the app or device, verify the connection, and note the exact steps that reproduce the issue. Avoid deleting data or resetting anything for now. Which device or app is affected, what were you doing, and what exact error appears?"
    }

    private fun overwhelmSupport(language: String?): String = when (language) {
        "te" -> "అన్నింటినీ ఒకేసారి పరిష్కరించాల్సిన అవసరం లేదు. చేయాల్సిన పనులు, గడువులు రాసి, అత్యవసరమైన ఒక పనిని ఎంచుకుని దానిపై 10 నిమిషాలు ప్రారంభించండి. ఏ పని లేదా గడువు మీకు ఎక్కువ ఒత్తిడిగా ఉంది?"
        "hi" -> "सब कुछ एक साथ सुलझाना ज़रूरी नहीं है। काम और समय-सीमाएँ लिखें, सबसे ज़रूरी एक काम चुनें और उस पर 10 मिनट शुरू करें। कौन-सा काम या समय-सीमा आपको सबसे ज़्यादा दबाव दे रही है?"
        "ta" -> "எல்லாவற்றையும் ஒரே நேரத்தில் தீர்க்க வேண்டியதில்லை. செய்யவேண்டியவற்றையும் காலக்கெடுவையும் எழுதுங்கள்; மிக அவசரமான ஒன்றைத் தேர்ந்து 10 நிமிடங்கள் தொடங்குங்கள். எந்த வேலை அல்லது காலக்கெடு உங்களுக்கு அதிக அழுத்தம் தருகிறது?"
        else -> "You do not have to solve everything at once. List the tasks and deadlines, choose the most urgent one, and work on it for 10 minutes. Which task or deadline is putting the most pressure on you?"
    }

    private fun interpersonalSupport(language: String?): String = when (language) {
        "te" -> "ఆవేశంలో స్పందించే ముందు కొద్దిసేపు ఆగండి. ఏమి జరిగిందో, దాని వల్ల మీపై ఏమి ప్రభావం పడిందో, మీకు ఏ మార్పు కావాలో స్పష్టంగా చెప్పి, వారి సమాధానాన్ని వినండి. ఇది సురక్షితంగా మాట్లాడగల పరిస్థితేనా? అసలు ఏమి జరిగింది?"
        "hi" -> "गुस्से में जवाब देने से पहले थोड़ा रुकें। साफ़ बताएँ कि क्या हुआ, उसका आप पर क्या असर पड़ा और आप क्या बदलना चाहते हैं—फिर उनकी बात सुनें। क्या इस बारे में बात करना सुरक्षित है? वास्तव में क्या हुआ?"
        "ta" -> "கோபத்தில் பதிலளிப்பதற்கு முன் சிறிது இடைவெளி எடுத்துக் கொள்ளுங்கள். என்ன நடந்தது, அது உங்களை எப்படி பாதித்தது, என்ன மாற்றம் வேண்டும் என்பதைத் தெளிவாகச் சொல்லி, அவர்களின் பதிலைக் கேளுங்கள். இதைப் பற்றி பேசுவது பாதுகாப்பானதா? என்ன நடந்தது?"
        else -> "Pause before responding in anger. State what happened, how it affected you, and what you would like to change; then hear their response. Is it safe to discuss this with them? What happened?"
    }

    private fun generalProblemSupport(language: String?): String = when (language) {
        "te" -> "దీన్ని చిన్న దశలుగా చూద్దాం: సమస్యను ఒక వాక్యంలో చెప్పండి, మీకు కావలసిన ఫలితాన్ని గుర్తించండి, ఇప్పుడే చేయగల సురక్షితమైన చిన్న అడుగును ఎంచుకోండి. ఏమి జరిగింది, మీరు ఇప్పటికే ఏమి ప్రయత్నించారు?"
        "hi" -> "इसे छोटे चरणों में देखते हैं: समस्या को एक वाक्य में बताएँ, अपना वांछित परिणाम पहचानें और अभी किया जा सकने वाला एक सुरक्षित छोटा कदम चुनें। क्या हुआ और आपने अब तक क्या कोशिश की?"
        "ta" -> "இதைச் சிறு படிகளாகப் பார்ப்போம்: சிக்கலை ஒரு வாக்கியத்தில் சொல்லுங்கள், நீங்கள் விரும்பும் முடிவைத் தீர்மானித்து, இப்போது செய்யக்கூடிய பாதுகாப்பான சிறிய படியைத் தேர்ந்தெடுங்கள். என்ன நடந்தது, இதுவரை என்ன முயற்சி செய்தீர்கள்?"
        else -> "Let’s break it down: describe the problem in one sentence, say what outcome you want, and choose one safe step you can take now. What happened, and what have you already tried?"
    }

    private val CRISIS_LANGUAGE = Regex(
        "(?i)\\b(kill myself|hurt myself|harm myself|self[- ]harm|suicid(?:e|al)|don['’]?t want to live|end my life)\\b|" +
            "(నా ప్రాణం తీసుకోవాలి|నన్ను నేను చంపుకోవాలి|నాకు బ్రతకాలని లేదు|ఆత్మహత్య)|" +
            "(मैं खुद को मार|आत्महत्या|जीना नहीं चाहता|जीना नहीं चाहती)|" +
            "(தற்கொலை|என்னை நானே கொல்ல|வாழ விருப்பமில்லை)"
    )
    private val EMOTIONAL_DISTRESS = Regex(
        "(?i)\\b(i feel|i['’]?m feeling|i am feeling|feeling|i am|i['’]?m)\\s+(sad|anxious|worried|overwhelmed|lonely|angry|afraid|frustrated|stressed|upset|scared|panicked|hopeless)\\b|" +
            "\\b(i feel|i['’]?m feeling|i am feeling)\\s+(?:so\\s+)?(?:down|lost|terrible|awful)\\b|" +
            "(నాకు బాధగా ఉంది|నాకు భయంగా ఉంది|నేను ఒత్తిడిలో ఉన్నాను|నేను ఆందోళనగా ఉన్నాను|నేను ఒంటరిగా ఉన్నాను|నాకు చాలా కష్టంగా ఉంది)|" +
            "(मैं दुखी हूँ|मुझे चिंता हो रही है|मैं तनाव में हूँ|मैं अकेला हूँ|मैं अकेली हूँ|मुझे डर लग रहा है)|" +
            "(நான் கவலையாக இருக்கிறேன்|எனக்கு வருத்தமாக உள்ளது|நான் தனியாக உணர்கிறேன்|எனக்கு பயமாக இருக்கிறது)"
    )
    private val TECHNICAL_PROBLEM = Regex(
        "(?i)\\b(not working|not connecting|no connection|connection problem|won['’]?t (?:work|open|connect|start|load)|cannot (?:open|connect|load)|can['’]?t (?:open|connect|load)|keeps? (?:crashing|freezing|disconnecting)|error|failed to|stopped working|doesn['’]?t work|not responding)\\b"
    )
    private val TECHNICAL_CONTEXT = Regex(
        "(?i)\\b(phone|device|app|application|computer|laptop|internet|wifi|wi-fi|network|website|browser|screen|camera|microphone|bluetooth|printer|file|download|upload|login|sign in)\\b"
    )
    private val OVERWHELM = Regex(
        "(?i)\\b(overwhelmed|too much to do|too many things to do|too much work|my workload|can['’]?t keep up|cannot keep up|behind on everything|procrastinating|can['’]?t focus|cannot focus|stressed about (?:work|school|study|studies|deadlines))\\b|" +
            "\\b(help me|what should i do|how can i)\\b.*\\b(work|study|school|exam|deadline|tasks?)\\b"
    )
    private val INTERPERSONAL_PROBLEM = Regex(
        "(?i)\\b(argument|fight|conflict|disagreement|not talking to me|let me down|hurt me|trouble with|problem with|upset with)\\b.*\\b(friend|family|partner|wife|husband|parent|child|boss|coworker|colleague|someone|person)\\b|" +
            "\\b(friend|family|partner|wife|husband|parent|child|boss|coworker|colleague)\\b.*\\b(argument|fight|conflict|disagreement|problem|upset|angry|hurt)\\b"
    )
    private val GENERAL_PROBLEM_REQUEST = Regex(
        "(?i)\\b(help me (?:solve|figure out|deal with)|what should i do|how do i (?:solve|fix|handle|deal with)|how can i (?:solve|fix|handle|deal with)|i have a problem|i have an issue|i need help with|please help me with)\\b|" +
            "(సమస్యను పరిష్కరించ|నాకు సహాయం కావాలి|నేను ఏమి చేయాలి|ఏం చేయాలి)|" +
            "(समस्या हल करने|मुझे मदद चाहिए|मैं क्या करूँ|क्या करना चाहिए)|" +
            "(சிக்கலைத் தீர்க்க|எனக்கு உதவி வேண்டும்|நான் என்ன செய்ய வேண்டும்)"
    )
    private val LIVE_INFORMATION_REQUEST = Regex(
        "(?i)\\b(weather|forecast|news|price|score|who won|latest|currently|right now|traffic|stock price|exchange rate|today['’]?s weather|updates? (?:in|for|about)|what['’]?s happening in)\\b|" +
            "(వాతావరణం|తాజా వార్తలు|ఈ రోజు వార్తలు|ధరలు|ట్రాఫిక్|ఇప్పటి సమాచారం)|" +
            "(मौसम|ताज़ा खबर|आज की खबर|कीमतें|ट्रैफिक|अभी की जानकारी)|" +
            "(வானிலை|சமீபத்திய செய்திகள்|இன்றைய செய்திகள்|விலை|போக்குவரத்து)"
    )
}

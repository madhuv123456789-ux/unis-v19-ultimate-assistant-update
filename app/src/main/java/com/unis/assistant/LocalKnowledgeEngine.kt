package com.unis.assistant

import java.util.Locale

object LocalKnowledgeEngine {
    private data class Fact(
        val english: String,
        val hindi: String,
        val telugu: String,
        val tamil: String
    )

    private val facts = mapOf(
        "how are you" to Fact(
            "I'm doing well, thanks for asking. How can I help you?",
            "मैं अच्छा हूँ, पूछने के लिए धन्यवाद। मैं आपकी कैसे मदद कर सकता हूँ?",
            "నేను బాగున్నాను, అడిగినందుకు ధన్యవాదాలు. మీకు ఎలా సహాయం చేయగలను?",
            "நான் நன்றாக இருக்கிறேன், கேட்டதற்கு நன்றி. நான் உங்களுக்கு எப்படி உதவலாம்?"
        ),
        "hello" to Fact(
            "Hello! How can I help you?",
            "नमस्ते! मैं आपकी कैसे मदद कर सकता हूँ?",
            "హలో! నేను మీకు ఎలా సహాయం చేయగలను?",
            "வணக்கம்! நான் உங்களுக்கு எப்படி உதவலாம்?"
        ),
        "good morning" to Fact(
            "Good morning! What can I help you with?",
            "सुप्रभात! मैं आपकी किस काम में मदद कर सकता हूँ?",
            "శుభోదయం! మీకు ఏ విషయంలో సహాయం చేయాలి?",
            "காலை வணக்கம்! நான் எதில் உதவ வேண்டும்?"
        ),
        "thank you" to Fact(
            "You're welcome. Happy to help.",
            "आपका स्वागत है। मदद करके खुशी हुई।",
            "స్వాగతం. సహాయం చేయడం ఆనందంగా ఉంది.",
            "நன்றி. உதவுவதில் மகிழ்ச்சி."
        ),
        "i feel sad" to Fact(
            "I'm sorry you're feeling this way. Would you like to tell me what happened?",
            "आप ऐसा महसूस कर रहे हैं, इसका मुझे दुख है। क्या आप बताना चाहेंगे कि क्या हुआ?",
            "మీరు ఇలా అనుభవిస్తున్నందుకు బాధగా ఉంది. ఏమైందో నాతో చెప్పాలనుకుంటున్నారా?",
            "நீங்கள் இவ்வாறு உணர்வது வருத்தமாக உள்ளது. என்ன நடந்தது என்று சொல்ல விரும்புகிறீர்களா?"
        ),
        "who are you" to Fact(
            "I am UNIS, a local-first voice assistant.",
            "मैं UNIS हूँ, एक लोकल-फर्स्ट वॉयस असिस्टेंट।",
            "నేను UNIS, స్థానికంగా ముందుగా పనిచేసే వాయిస్ అసిస్టెంట్‌ను.",
            "நான் UNIS, உள்ளூரில் முதன்மையாக இயங்கும் குரல் உதவியாளர்."
        ),
        "who developed you" to Fact(
            "Madhu Veeragattu.",
            "मधु वीरगट्टु।",
            "మధు వీరగట్టు.",
            "மது வீரகட்டு."
        ),
        "where are you from" to Fact(
            "I was created by Madhu Veeragattu for Anithyogah Tech Solutions.",
            "मुझे Anithyogah Tech Solutions के लिए मधु वीरगट्टु ने बनाया है।",
            "Anithyogah Tech Solutions కోసం మధు వీరగట్టు నన్ను రూపొందించారు.",
            "Anithyogah Tech Solutions-க்காக மதु வீரகட்டு என்னை உருவாக்கினார்."
        ),
        "when were you developed" to Fact(
            "UNIS was developed in 2026.",
            "UNIS को 2026 में विकसित किया गया था।",
            "UNIS 2026లో అభివృద్ధి చేయబడింది.",
            "UNIS 2026-ஆம் ஆண்டில் உருவாக்கப்பட்டது."
        ),
        "do i need a server" to Fact(
            "Built-in commands and offline features do not need a server. Open-ended AI answers need a reachable AI provider, which can run on the phone, on your PC, or online. A PC-based LM Studio or Ollama server must be reachable from the phone.",
            "ऐप के अंतर्निहित कमांड और ऑफ़लाइन सुविधाओं के लिए सर्वर की ज़रूरत नहीं है। खुले AI सवालों के लिए AI सेवा उपलब्ध होनी चाहिए; यह फ़ोन, PC या ऑनलाइन चल सकती है। PC पर चल रहे LM Studio या Ollama को फ़ोन से पहुँचा जा सकना चाहिए।",
            "యాప్‌లోని అంతర్నిర్మిత ఆదేశాలు, ఆఫ్‌లైన్ ఫీచర్లకు సర్వర్ అవసరం లేదు. స్వేచ్ఛగా అడిగే AI ప్రశ్నలకు అందుబాటులో ఉన్న AI సేవ అవసరం; అది ఫోన్‌లో, PCలో లేదా ఆన్‌లైన్‌లో నడవవచ్చు. PCలోని LM Studio లేదా Ollama సర్వర్‌ను ఫోన్ చేరుకోగలగాలి.",
            "செயலியின் உள்ளமைந்த கட்டளைகளுக்கும் இணையமில்லா அம்சங்களுக்கும் சேவையகம் தேவையில்லை. திறந்த AI கேள்விகளுக்கு அணுகக்கூடிய AI சேவை தேவை; அது தொலைபேசி, PC அல்லது இணையத்தில் இயங்கலாம். PC-யிலுள்ள LM Studio அல்லது Ollama சேவையகத்தைத் தொலைபேசி அணுகக்கூடியதாக இருக்க வேண்டும்."
        ),
        "what can you do" to Fact(
            "I can calculate, answer built-in questions, manage reminders and notes, and control supported device features offline. A configured server can add online answers.",
            "मैं गणना, सामान्य सवालों के जवाब, रिमाइंडर और नोट्स तथा समर्थित डिवाइस सुविधाएँ ऑफलाइन संभाल सकता हूँ। कॉन्फ़िगर किया गया सर्वर ऑनलाइन जवाब जोड़ सकता है।",
            "నేను లెక్కలు, సాధారణ ప్రశ్నలకు సమాధానాలు, రిమైండర్లు, నోట్స్ మరియు మద్దతు ఉన్న పరికర ఫీచర్లను ఆఫ్‌లైన్‌లో నిర్వహించగలను. కాన్ఫిగర్ చేసిన సర్వర్ ఆన్‌లైన్ సమాధానాలను జోడించగలదు.",
            "கணக்குகள், பொதுவான கேள்விகள், நினைவூட்டல்கள், குறிப்புகள் மற்றும் ஆதரிக்கப்படும் சாதன அம்சங்களை இணையமின்றி கையாள முடியும். கட்டமைக்கப்பட்ட சேவையகம் ஆன்லைன் பதில்களைச் சேர்க்கும்."
        ),
        "what is ai" to Fact(
            "Artificial intelligence is software that learns patterns from data to perform tasks such as understanding language, recognizing images, or making predictions.",
            "कृत्रिम बुद्धिमत्ता ऐसा सॉफ्टवेयर है जो डेटा से पैटर्न सीखकर भाषा समझने, चित्र पहचानने और अनुमान लगाने जैसे काम करता है।",
            "కృత్రిమ మేధస్సు అనేది డేటా నుంచి నమూనాలను నేర్చుకుని భాషను అర్థం చేసుకోవడం, చిత్రాలను గుర్తించడం లేదా అంచనాలు వేయడం వంటి పనులు చేసే సాఫ్ట్‌వేర్.",
            "செயற்கை நுண்ணறிவு என்பது தரவிலிருந்து வடிவங்களை கற்று மொழியைப் புரிந்துகொள்வது, படங்களை அடையாளம் காண்பது அல்லது கணிப்பது போன்ற பணிகளைச் செய்யும் மென்பொருள்."
        ),
        "what is artificial intelligence" to Fact(
            "Artificial intelligence is software that learns patterns from data to perform tasks such as understanding language, recognizing images, or making predictions.",
            "कृत्रिम बुद्धिमत्ता ऐसा सॉफ्टवेयर है जो डेटा से पैटर्न सीखकर भाषा समझने, चित्र पहचानने और अनुमान लगाने जैसे काम करता है।",
            "కృత్రిమ మేధస్సు అనేది డేటా నుంచి నమూనాలను నేర్చుకుని భాషను అర్థం చేసుకోవడం, చిత్రాలను గుర్తించడం లేదా అంచనాలు వేయడం వంటి పనులు చేసే సాఫ్ట్‌వేర్.",
            "செயற்கை நுண்ணறிவு என்பது தரவிலிருந்து வடிவங்களை கற்று மொழியைப் புரிந்துகொள்வது, படங்களை அடையாளம் காண்பது அல்லது கணிப்பது போன்ற பணிகளைச் செய்யும் மென்பொருள்."
        ),
        "what is the internet" to Fact(
            "The Internet is a global network that lets connected devices exchange data and services.",
            "इंटरनेट एक वैश्विक नेटवर्क है जो जुड़े हुए उपकरणों को डेटा और सेवाओं का आदान-प्रदान करने देता है।",
            "ఇంటర్నెట్ అనేది అనుసంధానమైన పరికరాలు డేటా మరియు సేవలను పంచుకునే ప్రపంచవ్యాప్త నెట్‌వర్క్.",
            "இணையம் என்பது இணைக்கப்பட்ட சாதனங்கள் தரவையும் சேவைகளையும் பரிமாறிக்கொள்ளும் உலகளாவிய வலைப்பின்னல்."
        ),
        "what is water" to Fact(
            "Water is a chemical compound made of two hydrogen atoms and one oxygen atom, written as H2O.",
            "पानी दो हाइड्रोजन परमाणुओं और एक ऑक्सीजन परमाणु से बना यौगिक है, जिसे H2O लिखा जाता है।",
            "నీరు రెండు హైడ్రోజన్ పరమాణువులు మరియు ఒక ఆక్సిజన్ పరమాణువుతో ఏర్పడిన H2O అనే రసాయన సమ్మేళనం.",
            "நீர் இரண்டு ஹைட்ரஜன் அணுக்களும் ஒரு ஆக்சிஜன் அணுவும் சேர்ந்த H2O என்ற வேதிச் சேர்மம்."
        ),
        "what is gravity" to Fact(
            "Gravity is the attraction between masses; on Earth it pulls objects toward the ground.",
            "गुरुत्वाकर्षण द्रव्यमानों के बीच आकर्षण है; पृथ्वी पर यह वस्तुओं को जमीन की ओर खींचता है।",
            "గురుత్వాకర్షణ అనేది ద్రవ్యరాశుల మధ్య ఆకర్షణ; భూమిపై అది వస్తువులను నేల వైపు లాగుతుంది.",
            "ஈர்ப்பு விசை என்பது நிறைகளுக்கிடையேயான ஈர்ப்பு; பூமியில் அது பொருட்களை தரையை நோக்கி இழுக்கிறது."
        ),
        "what is a computer" to Fact(
            "A computer is an electronic device that processes, stores, and communicates information.",
            "कंप्यूटर एक इलेक्ट्रॉनिक उपकरण है जो जानकारी को संसाधित, संग्रहीत और साझा करता है।",
            "కంప్యూటర్ అనేది సమాచారాన్ని ప్రాసెస్ చేయడం, నిల్వ చేయడం మరియు పంచుకోవడం చేసే ఎలక్ట్రానిక్ పరికరం.",
            "கணினி என்பது தகவலை செயலாக்கி, சேமித்து, பரிமாறும் மின்னணு சாதனம்."
        ),
        "what is the capital of india" to Fact(
            "New Delhi is the capital of India.",
            "नई दिल्ली भारत की राजधानी है।",
            "న్యూఢిల్లీ భారతదేశ రాజధాని.",
            "புது தில்லி இந்தியாவின் தலைநகரம்."
        ),
        "what is python" to Fact(
            "Python is a general-purpose programming language known for readable syntax. It is used for automation, web development, data analysis, and many other tasks.",
            "पायथन एक सामान्य-उद्देश्य वाली प्रोग्रामिंग भाषा है, जिसकी वाक्य रचना पढ़ने में आसान है। इसका उपयोग स्वचालन, वेब विकास और डेटा विश्लेषण सहित कई कामों में होता है।",
            "పైథన్ చదవడానికి సులభమైన నిర్మాణం కలిగిన సాధారణ ప్రయోజన ప్రోగ్రామింగ్ భాష. ఆటోమేషన్, వెబ్ అభివృద్ధి, డేటా విశ్లేషణ వంటి అనేక పనులకు దీనిని ఉపయోగిస్తారు.",
            "பைதான் என்பது எளிதாகப் படிக்கக்கூடிய தொடரமைப்பைக் கொண்ட பொதுப் பயன்பாட்டு நிரலாக்க மொழி. தானியக்கம், இணைய உருவாக்கம், தரவு பகுப்பாய்வு உள்ளிட்ட பல பணிகளுக்கு இது பயன்படுகிறது."
        ),
        "what is php" to Fact(
            "PHP is a server-side scripting language commonly used to build dynamic websites and web applications.",
            "PHP एक सर्वर-साइड स्क्रिप्टिंग भाषा है, जिसका उपयोग आमतौर पर गतिशील वेबसाइट और वेब ऐप बनाने के लिए किया जाता है।",
            "PHP అనేది డైనమిక్ వెబ్‌సైట్‌లు మరియు వెబ్ అప్లికేషన్‌లను రూపొందించడానికి సాధారణంగా ఉపయోగించే సర్వర్-సైడ్ స్క్రిప్టింగ్ భాష.",
            "PHP என்பது மாறும் இணையதளங்களையும் இணையச் செயலிகளையும் உருவாக்கப் பொதுவாகப் பயன்படுத்தப்படும் சேவையகப் பக்க ஸ்கிரிப்டிங் மொழி."
        )
    )

    private val aliases = mapOf(
        "how are you doing" to "how are you",
        "how are you today" to "how are you",
        "how are you boss" to "how are you",
        "how are you doing today" to "how are you",
        "మీరు ఎలా ఉన్నారు" to "how are you",
        "నువ్వు ఎలా ఉన్నావు" to "how are you",
        "మీరు బాగున్నారా" to "how are you",
        "आप कैसे हैं" to "how are you",
        "तुम कैसे हो" to "how are you",
        "நீங்கள் எப்படி இருக்கிறீர்கள்" to "how are you",
        "நீ எப்படி இருக்கிறாய்" to "how are you",
        "హలో" to "hello",
        "నమస్కారం" to "hello",
        "வணக்கம்" to "hello",
        "नमस्ते" to "hello",
        "శుభోదయం" to "good morning",
        "காலை வணக்கம்" to "good morning",
        "सुप्रभात" to "good morning",
        "ధన్యవాదాలు" to "thank you",
        "நன்றி" to "thank you",
        "धन्यवाद" to "thank you",
        "నాకు బాధగా ఉంది" to "i feel sad",
        "நான் சோகமாக இருக்கிறேன்" to "i feel sad",
        "मुझे दुख हो रहा है" to "i feel sad",
        "where are you from" to "where are you from",
        "where were you made" to "where are you from",
        "where were you created" to "where are you from",
        "where are you based" to "where are you from",
        "మీరు ఎక్కడి నుండి వచ్చారు" to "where are you from",
        "నువ్వు ఎక్కడి నుండి వచ్చావు" to "where are you from",
        "तुम कहाँ से हो" to "where are you from",
        "आप कहाँ से हैं" to "where are you from",
        "நீங்கள் எங்கிருந்து வந்தீர்கள்" to "where are you from",
        "நீ எங்கிருந்து வந்தாய்" to "where are you from",
        "మీరు ఎవరు" to "who are you",
        "మీ డెవలపర్ ఎవరు" to "who developed you",
        "మీ డెవలపర్ పేరు ఏమిటి" to "who developed you",
        "what is your developer name" to "who developed you",
        "developer name" to "who developed you",
        "your developer" to "who developed you",
        "మిమ్మల్ని ఎవరు అభివృద్ధి చేశారు" to "who developed you",
        "మిమ్మల్ని ఎవరు తయారు చేశారు" to "who developed you",
        "మీ సృష్టికర్త ఎవరు" to "who developed you",
        "నిన్ను ఎవరు అభివృద్ధి చేశారు" to "who developed you",
        "నిన్ను ఎవరు తయారు చేశారు" to "who developed you",
        "నిన్ను ఎవరు సృష్టించారు" to "who developed you",
        "నీ డెవలపర్ ఎవరు" to "who developed you",
        "నీ సృష్టికర్త ఎవరు" to "who developed you",
        "तुम्हें किसने बनाया" to "who developed you",
        "आपको किसने बनाया" to "who developed you",
        "तुम्हारा डेवलपर कौन है" to "who developed you",
        "आपका डेवलपर कौन है" to "who developed you",
        "आपका डेवलपर नाम क्या है" to "who developed you",
        "आपको किसने विकसित किया" to "who developed you",
        "உங்கள் டெவலப்பர் யார்" to "who developed you",
        "உங்கள் டெவலப்பர் பெயர் என்ன" to "who developed you",
        "உங்களை உருவாக்கியது யார்" to "who developed you",
        "உன்னை உருவாக்கியது யார்" to "who developed you",
        "உன் டெவலப்பர் யார்" to "who developed you",
        "உன்னை உருவாக்கியவர் யார்" to "who developed you",
        "who built you" to "who developed you",
        "who created you" to "who developed you",
        "who made you" to "who developed you",
        "who is your developer" to "who developed you",
        "who is your creator" to "who developed you",
        "what year were you developed" to "when were you developed",
        "which year were you developed" to "when were you developed",
        "which year are you developed" to "when were you developed",
        "when was you developed" to "when were you developed",
        "tell me development year" to "when were you developed",
        "tell me the development year" to "when were you developed",
        "when was the assistant developed" to "when were you developed",
        "when was this assistant developed" to "when were you developed",
        "what year was the assistant developed" to "when were you developed",
        "what year was unis developed" to "when were you developed",
        "when was unis developed" to "when were you developed",
        "in which year were you developed" to "when were you developed",
        "in what year were you developed" to "when were you developed",
        "assistant development year" to "when were you developed",
        "development year" to "when were you developed",
        "what is your development year" to "when were you developed",
        "capital of india" to "what is the capital of india",
        "what is india's capital" to "what is the capital of india",
        "what is the capital city of india" to "what is the capital of india",
        "tell me the capital of india" to "what is the capital of india",
        "explain python" to "what is python",
        "what is the python programming language" to "what is python",
        "explain php" to "what is php",
        "what is the php programming language" to "what is php",
        "உங்கள் மேம்பாட்டு ஆண்டு என்ன" to "when were you developed",
        "நீங்கள் எந்த ஆண்டில் உருவாக்கப்பட்டீர்கள்" to "when were you developed",
        "आपको किस वर्ष विकसित किया गया" to "when were you developed",
        "आपका विकास वर्ष क्या है" to "when were you developed",
        "మీ అభివృద్ధి సంవత్సరం ఏమిటి" to "when were you developed",
        "మీరు ఏ సంవత్సరంలో అభివృద్ధి చేయబడ్డారు" to "when were you developed",
        "మీరు ఏ ఏడాది రూపొందించబడ్డారు" to "when were you developed",
        "do you need a server" to "do i need a server",
        "do i need an ai server" to "do i need a server",
        "do you need an ai server" to "do i need a server",
        "do i need a server connection" to "do i need a server",
        "నాకు సర్వర్ అవసరమా" to "do i need a server",
        "నీకు సర్వర్ అవసరమా" to "do i need a server",
        "ఏఐ సర్వర్ అవసరమా" to "do i need a server",
        "क्या मुझे सर्वर चाहिए" to "do i need a server",
        "क्या तुम्हें सर्वर चाहिए" to "do i need a server",
        "क्या एआई सर्वर जरूरी है" to "do i need a server",
        "எனக்கு சேவையகம் தேவையா" to "do i need a server",
        "உனக்கு சேவையகம் தேவையா" to "do i need a server",
        "எனக்கு சர்வர் தேவையா" to "do i need a server",
        "మీరు ఏమి చేయగలరు" to "what can you do",
        "కృత్రిమ మేధస్సు అంటే ఏమిటి" to "what is ai",
        "ఇంటర్నెట్ అంటే ఏమిటి" to "what is the internet",
        "నీరు అంటే ఏమిటి" to "what is water",
        "గురుత్వాకర్షణ అంటే ఏమిటి" to "what is gravity",
        "భారతదేశ రాజధాని ఏది" to "what is the capital of india",
        "భారతదేశ రాజధాని ఏమిటి" to "what is the capital of india",
        "భారతదేశ రాజధాని" to "what is the capital of india",
        "भारत की राजधानी क्या है" to "what is the capital of india",
        "இந்தியாவின் தலைநகரம் எது" to "what is the capital of india",
        "இந்தியாவின் தலைநகரம் என்ன" to "what is the capital of india",
        "పాయిథన్ అంటే ఏమిటి" to "what is python",
        "పైథన్ అంటే ఏమిటి" to "what is python",
        "पायथन क्या है" to "what is python",
        "பைத்தான் என்றால் என்ன" to "what is python",
        "php అంటే ఏమిటి" to "what is php",
        "php क्या है" to "what is php",
        "php என்றால் என்ன" to "what is php"
    )

    fun answer(query: String?, languageTag: String?): String? {
        val questions = splitQuestions(query)
        if (questions.size > 1) {
            val answers = questions.map { answerSingle(it, languageTag) }
            if (answers.any { it == null }) return null
            return answers.mapIndexed { index, answer -> "${index + 1}. ${answer.orEmpty()}" }
                .joinToString("\n")
        }
        return answerSingle(query, languageTag)
    }

    private fun answerSingle(query: String?, languageTag: String?): String? {
        val normalized = normalize(query) ?: return null
        val key = aliases[normalized] ?: normalized
        val fact = facts[key] ?: return null
        return when (languageTag?.lowercase(Locale.ROOT)?.substringBefore('-')) {
            "hi" -> fact.hindi
            "te" -> fact.telugu
            "ta" -> fact.tamil
            else -> fact.english
        }
    }

    private fun splitQuestions(query: String?): List<String> {
        val questionStarters = "what|who|where|when|why|how|do|does|did|can|is|are|మీరు|ఏమి|ఏది|ఎలా|யார்|என்ன|எப்படி|நீங்கள்"
        val separator = Regex(
            "(?i)(?:[?？!！;；\\n]+|,\\s*(?=(?:$questionStarters))|\\s+(?:and|also|మరియు|மேலும்)\\s+(?=(?:$questionStarters)))"
        )
        return query.orEmpty().split(separator).map { part ->
            part.trim().replace(Regex("(?i)^(?:and|also)\\s+"), "")
        }.filter { it.isNotBlank() }
    }

    private fun normalize(query: String?): String? = query?.trim()
        ?.trimEnd('.', '!', '?', '。', '！', '？')
        ?.replace(Regex("\\s+"), " ")
        ?.lowercase(Locale.ROOT)
        ?.takeIf { it.isNotEmpty() }
}

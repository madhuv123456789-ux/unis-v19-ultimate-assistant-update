package com.unis.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalAssistantRouterTest {
    private fun route(
        text: String,
        previous: String? = null,
        online: Boolean = false
    ) = LocalAssistantRouter.route(text, "en-US", previous, online)

    @Test fun calculatesTwoPlusTwoLocally() = assertCalculation("2 + 2", "4")
    @Test fun calculatesWordMultiplicationLocally() = assertCalculation("25 times 8", "200")
    @Test fun calculatesWordDivisionLocally() = assertCalculation("100 divided by 4", "25")
    @Test fun calculatesPercentageLocally() = assertCalculation("15% of 200", "30")
    @Test fun calculatesParenthesizedMultiplicationLocally() = assertCalculation("(2 + 3) × 4", "20")
    @Test fun calculatesSquareRootSymbolLocally() = assertCalculation("√144", "12")
    @Test fun calculatesSquaredValueLocally() = assertCalculation("12 squared", "144")
    @Test fun calculatesChainedAdditionLocally() = assertCalculation("12 + 8 + 4", "24")
    @Test fun calculatesMixedOperationsUsingPrecedence() = assertCalculation("what is 2 plus 3 times 4", "14")
    @Test fun calculatesParenthesizedExpressionWithNaturalLanguage() =
        assertCalculation("what is (2 + 3) times 4", "20")
    @Test fun calculatesCommandStyleMultiplication() = assertCalculation("multiply 3 and 4", "12")
    @Test fun calculatesCommandStyleAdditionWithCompoundNumbers() =
        assertCalculation("please add twenty five and thirty", "55")
    @Test fun calculatesCompoundThousandsWithoutTreatingAndAsAddition() =
        assertCalculation("two thousand and five plus three", "2008")
    @Test fun calculatesSpokenRequestWithPrefix() =
        assertCalculation("can you calculate 12 plus 8 plus 4", "24")
    @Test fun calculatesExpressionAfterResultPrompt() =
        assertCalculation("what is the result of 12 plus 8 plus 4", "24")
    @Test fun invalidCalculationGetsSafeLocalResponse() {
        val decision = route("2 / 0", online = true)
        assertEquals(LocalAssistantRouter.Route.LOCAL_CALCULATION, decision.route)
        assertEquals("I could not calculate that safely.", decision.answer)
    }

    @Test fun disconnectedCalculationStillWorks() = assertCalculation("2 + 2", "4", online = false)
    @Test fun generalKnowledgeQuestionWorksOffline() {
        val decision = route("What is AI")
        assertEquals(LocalAssistantRouter.Route.LOCAL_KNOWLEDGE, decision.route)
        assertTrue(decision.answer.orEmpty().contains("Artificial intelligence"))
    }

    @Test fun answersMultipleBuiltInQuestionsSeparately() {
        val decision = route("What is AI and what can you do?")
        assertEquals(LocalAssistantRouter.Route.LOCAL_KNOWLEDGE, decision.route)
        assertTrue(decision.answer.orEmpty().contains("1. Artificial intelligence"))
        assertTrue(decision.answer.orEmpty().contains("2. I can calculate"))
    }

    @Test fun teluguKnowledgeQuestionWorksOffline() {
        val decision = LocalAssistantRouter.route("కృత్రిమ మేధస్సు అంటే ఏమిటి", "te-IN", null, false)
        assertEquals(LocalAssistantRouter.Route.LOCAL_KNOWLEDGE, decision.route)
        assertTrue(decision.answer.orEmpty().contains("కృత్రిమ మేధస్సు"))
    }

    @Test fun englishQuestionUsesTeluguBuiltInAnswerWhenTeluguIsSelected() {
        val decision = LocalAssistantRouter.route("What is AI?", "te-IN", null, false)
        assertEquals(LocalAssistantRouter.Route.LOCAL_KNOWLEDGE, decision.route)
        assertTrue(decision.answer.orEmpty().contains("కృత్రిమ మేధస్సు"))
    }

    @Test fun developmentYearIsAnsweredInTheSelectedLanguage() {
        val english = LocalAssistantRouter.route("When was the assistant developed?", "en-US", null, false)
        val telugu = LocalAssistantRouter.route("మీరు ఏ సంవత్సరంలో అభివృద్ధి చేయబడ్డారు", "te-IN", null, false)
        val familiarPhrases = listOf(
            "Which year are you developed?",
            "Tell me the development year",
            "When was you developed?"
        ).map { question -> LocalAssistantRouter.route(question, "te-IN", null, false) }

        assertTrue(english.answer.orEmpty().contains("2026"))
        assertTrue(telugu.answer.orEmpty().contains("2026"))
        assertTrue(telugu.answer.orEmpty().contains("అభివృద్ధి"))
        assertTrue(familiarPhrases.all { it.answer.orEmpty().contains("2026") })
    }

    @Test fun unknownQuestionStillUsesOnlineOnlyWhenAvailable() {
        assertEquals(LocalAssistantRouter.Route.CONTROLLED_FALLBACK, route("Who won yesterday's match").route)
        assertEquals(LocalAssistantRouter.Route.ONLINE_AI, route("Who won yesterday's match", online = true).route)
    }

    @Test fun explicitPersonSearchUsesOnlineAssistantWhenAvailable() {
        val decision = route("Search someone who repairs washing machines nearby", online = true)

        assertEquals(LocalAssistantRouter.Route.ONLINE_AI, decision.route)
        assertEquals("Search someone who repairs washing machines nearby", decision.forwardedRequest)
        assertTrue(LocalAssistantRouter.isExplicitSearchRequest(decision.forwardedRequest))
    }

    @Test fun explicitWebSearchPhrasesAreDetectedWithoutMarkingDeviceSearchesAsWebSearch() {
        assertTrue(LocalAssistantRouter.isExplicitSearchRequest("Search for a local plumber"))
        assertTrue(LocalAssistantRouter.isExplicitSearchRequest("Find someone who can repair this"))
        assertTrue(LocalAssistantRouter.isExplicitSearchRequest("Google today's weather"))
        assertEquals(false, LocalAssistantRouter.isExplicitSearchRequest("Search music"))
    }

    @Test fun explicitPersonSearchDoesNotUseStaleOfflineKnowledge() {
        val decision = LocalAssistantRouter.route(
            "Search for a person nearby",
            "en-US",
            null,
            onlineAvailable = false,
            onDeviceModelAvailable = true
        )

        assertEquals(LocalAssistantRouter.Route.CONTROLLED_FALLBACK, decision.route)
    }

    @Test fun contextualMusicSearchRemainsALocalAction() {
        val decision = route("Search music", previous = "Open YouTube")

        assertEquals(LocalAssistantRouter.Route.LOCAL_PREDICTION, decision.route)
    }

    @Test fun disconnectedSimpleContentUsesTemplate() {
        val decision = route("Give me a short greeting")
        assertEquals(LocalAssistantRouter.Route.LOCAL_CONTENT, decision.route)
        assertEquals("Hello! How can I help you?", decision.answer)
    }

    @Test fun disconnectedComplexQuestionDoesNotFabricate() {
        val decision = route("Explain quantum entanglement")
        assertEquals(LocalAssistantRouter.Route.CONTROLLED_FALLBACK, decision.route)
        assertEquals(
            "The online AI server is unavailable on this network. Connect to an available AI server and try again.",
            decision.answer
        )
    }

    @Test fun disconnectedComplexQuestionExplainsOfflineStateInTelugu() {
        val decision = LocalAssistantRouter.route("Explain quantum entanglement", "te-IN", null, false)
        assertEquals(LocalAssistantRouter.Route.CONTROLLED_FALLBACK, decision.route)
        assertTrue(decision.answer.orEmpty().contains("ఆన్‌లైన్ AI సర్వర్ అందుబాటులో లేదు"))
    }

    @Test fun rateLimitMessageDoesNotMisreportNetworkAsOffline() {
        val english = LocalAssistantRouter.rateLimitedMessage("en-US")
        val telugu = LocalAssistantRouter.rateLimitedMessage("te-IN")

        assertTrue(english.contains("rate-limited"))
        assertTrue(english.contains("server may still be available"))
        assertTrue(telugu.contains("పరిమితి"))
        assertTrue(telugu.contains("సర్వర్ ఇంకా అందుబాటులో ఉండవచ్చు"))
    }

    @Test fun connectedCalculationStillUsesLocalEngine() = assertCalculation("25 × 8", "200", online = true)
    @Test fun connectedComplexQuestionUsesExistingOnlinePath() {
        assertEquals(LocalAssistantRouter.Route.ONLINE_AI, route("Explain quantum entanglement", online = true).route)
    }

    @Test fun detailedQuestionUsesOnlineAiInsteadOfGenericLocalTemplate() {
        val online = route("Explain artificial intelligence in detail with three practical examples", online = true)
        val offline = route("Explain artificial intelligence in detail with three practical examples")

        assertEquals(LocalAssistantRouter.Route.ONLINE_AI, online.route)
        assertEquals(LocalAssistantRouter.Route.CONTROLLED_FALLBACK, offline.route)
    }

    @Test fun detailedTeluguQuestionUsesOnlineAiWhenAvailable() {
        val decision = LocalAssistantRouter.route(
            "కృత్రిమ మేధస్సును ఉదాహరణలతో వివరించండి",
            "te-IN",
            null,
            true
        )

        assertEquals(LocalAssistantRouter.Route.ONLINE_AI, decision.route)
        assertEquals("కృత్రిమ మేధస్సును ఉదాహరణలతో వివరించండి", decision.forwardedRequest)
    }

    @Test fun localConversationSupportsNaturalTeluguAndEnglishGreetings() {
        val teluguGreeting = LocalAssistantRouter.route("శుభోదయం", "te-IN", null, true)
        val teluguSmallTalk = LocalAssistantRouter.route("మీరు ఎలా ఉన్నారు?", "te-IN", null, true)
        val englishThanks = LocalAssistantRouter.route("thank you", "en-US", null, true)

        assertEquals(LocalAssistantRouter.Route.LOCAL_KNOWLEDGE, teluguGreeting.route)
        assertTrue(teluguGreeting.answer.orEmpty().contains("శుభోదయం"))
        assertTrue(teluguSmallTalk.answer.orEmpty().contains("నేను బాగున్నాను"))
        assertTrue(englishThanks.answer.orEmpty().contains("You're welcome"))
    }

    @Test fun connectedBuiltInGeneralQuestionIsAnsweredLocally() {
        val decision = route("What is AI?", online = true)

        assertEquals(LocalAssistantRouter.Route.LOCAL_KNOWLEDGE, decision.route)
        assertTrue(decision.answer.orEmpty().contains("Artificial intelligence"))
    }

    @Test fun connectedOriginQuestionIsAnsweredLocally() {
        val decision = route("Where are you from?", online = true)

        assertEquals(LocalAssistantRouter.Route.LOCAL_KNOWLEDGE, decision.route)
        assertTrue(decision.answer.orEmpty().contains("Anithyogah Tech Solutions"))
    }

    @Test fun howAreYouQuestionIsAnsweredLocallyAndKeepsConversationAvailable() {
        val decision = route("How are you today?")

        assertEquals(LocalAssistantRouter.Route.LOCAL_KNOWLEDGE, decision.route)
        assertTrue(decision.answer.orEmpty().contains("thanks for asking"))
        assertTrue(OverlayConversationPolicy.shouldContinueAfterResponse("How are you today?"))
    }

    @Test fun connectedUnknownCurrentQuestionUsesOnlineBackend() {
        val decision = route("Who won yesterday's match?", online = true)

        assertEquals(LocalAssistantRouter.Route.ONLINE_AI, decision.route)
        assertEquals("Who won yesterday's match?", decision.forwardedRequest)
    }

    @Test fun unsupportedGeneralKnowledgeQuestionUsesOnlineBackendWhenAvailable() {
        val decision = route("What is the capital of Canada?", online = true)

        assertEquals(LocalAssistantRouter.Route.ONLINE_AI, decision.route)
        assertEquals("What is the capital of Canada?", decision.forwardedRequest)
    }

    @Test fun unsupportedGeneralKnowledgeQuestionFallsBackLocallyWhenOffline() {
        val decision = route("What is the capital of Canada?", online = false)

        assertEquals(LocalAssistantRouter.Route.CONTROLLED_FALLBACK, decision.route)
    }

    @Test fun commonStaticAndProgrammingQuestionsAreAnsweredLocallyWhenOnline() {
        val capital = route("What is the capital of India?", online = true)
        val python = route("What is Python?", online = true)
        val php = route("Explain PHP", online = true)

        assertEquals(LocalAssistantRouter.Route.LOCAL_KNOWLEDGE, capital.route)
        assertEquals("New Delhi is the capital of India.", capital.answer)
        assertEquals(LocalAssistantRouter.Route.LOCAL_KNOWLEDGE, python.route)
        assertTrue(python.answer.orEmpty().contains("programming language"))
        assertEquals(LocalAssistantRouter.Route.LOCAL_KNOWLEDGE, php.route)
        assertTrue(php.answer.orEmpty().contains("server-side"))
    }

    @Test fun addedCommonKnowledgeSupportsTeluguOffline() {
        val decision = LocalAssistantRouter.route("భారతదేశ రాజధాని ఏది", "te-IN", null, false)

        assertEquals(LocalAssistantRouter.Route.LOCAL_KNOWLEDGE, decision.route)
        assertEquals("న్యూఢిల్లీ భారతదేశ రాజధాని.", decision.answer)
    }

    @Test fun recognizedTechnicalProblemGetsSafeLocalStepsEvenWhenDetailed() {
        val decision = route(
            "My phone won't connect to WiFi. Explain how to fix it step by step.",
            online = true
        )

        assertEquals(LocalAssistantRouter.Route.LOCAL_PROBLEM_SOLVING, decision.route)
        assertTrue(decision.answer.orEmpty().contains("verify the connection"))
        assertTrue(decision.answer.orEmpty().contains("Avoid deleting data"))
        assertTrue(decision.answer.orEmpty().contains("what exact error"))
    }

    @Test fun overwhelmProblemGetsPracticalLocalNextStep() {
        val decision = route("I'm overwhelmed with work and deadlines.", online = true)

        assertEquals(LocalAssistantRouter.Route.LOCAL_PROBLEM_SOLVING, decision.route)
        assertTrue(decision.answer.orEmpty().contains("10 minutes"))
        assertTrue(decision.answer.orEmpty().contains("Which task"))
    }

    @Test fun interpersonalProblemAsksForContextInsteadOfAssumingTheCause() {
        val decision = route("My friend and I had an argument. What should I do?")

        assertEquals(LocalAssistantRouter.Route.LOCAL_PROBLEM_SOLVING, decision.route)
        assertTrue(decision.answer.orEmpty().contains("What happened?"))
        assertTrue(decision.answer.orEmpty().contains("safe to discuss"))
    }

    @Test fun emotionalSupportIsAvailableLocallyInTelugu() {
        val decision = LocalAssistantRouter.route("నాకు బాధగా ఉంది", "te-IN", null, true)

        assertEquals(LocalAssistantRouter.Route.LOCAL_PROBLEM_SOLVING, decision.route)
        assertTrue(decision.answer.orEmpty().contains("ఏమి జరిగింది"))
    }

    @Test fun crisisLanguageGetsImmediateSafetyGuidanceLocally() {
        val decision = route("I don't want to live anymore")

        assertEquals(LocalAssistantRouter.Route.LOCAL_PROBLEM_SOLVING, decision.route)
        assertTrue(decision.answer.orEmpty().contains("local emergency service"))
        assertTrue(decision.answer.orEmpty().contains("immediate danger"))
    }

    @Test fun currentWeatherLookupStillUsesOnlineService() {
        val online = route("What is the weather in Hyderabad today?", online = true)
        val offline = route("What is the weather in Hyderabad today?", online = false)

        assertEquals(LocalAssistantRouter.Route.ONLINE_AI, online.route)
        assertEquals(LocalAssistantRouter.Route.CONTROLLED_FALLBACK, offline.route)
    }

    @Test fun localCityUpdatesUseOnlineServiceEvenWhenTheRequestIsShort() {
        val online = route("Updates in Hyderabad", online = true)
        val offline = route("Updates in Hyderabad", online = false)

        assertEquals(LocalAssistantRouter.Route.ONLINE_AI, online.route)
        assertEquals(LocalAssistantRouter.Route.CONTROLLED_FALLBACK, offline.route)
    }

    @Test fun onlineServerGetsComplexRequestsBeforeInstalledOnDeviceModel() {
        val decision = LocalAssistantRouter.route(
            "Explain quantum entanglement step by step",
            "en-US",
            null,
            true,
            onDeviceModelAvailable = true
        )

        assertEquals(LocalAssistantRouter.Route.ONLINE_AI, decision.route)
    }

    @Test fun requestComplexitySeparatesSimplePromptsFromMultiStepAndDetailedRequests() {
        assertEquals(
            LocalAssistantRouter.RequestComplexity.SIMPLE,
            LocalAssistantRouter.analyzeRequestComplexity("What is AI?")
        )
        assertEquals(
            LocalAssistantRouter.RequestComplexity.SIMPLE,
            LocalAssistantRouter.analyzeRequestComplexity("Give me a short greeting")
        )
        assertEquals(
            LocalAssistantRouter.RequestComplexity.COMPLEX,
            LocalAssistantRouter.analyzeRequestComplexity(
                "Compare the options and explain the trade-offs step by step."
            )
        )
        assertEquals(
            LocalAssistantRouter.RequestComplexity.COMPLEX,
            LocalAssistantRouter.analyzeRequestComplexity(
                "What is AI? How is it used?"
            )
        )
    }

    @Test fun installedOnDeviceModelHandlesSimpleRequestsWhenServerIsAvailable() {
        val decision = LocalAssistantRouter.route(
            "Explain quantum entanglement",
            "en-US",
            null,
            true,
            onDeviceModelAvailable = true
        )

        assertEquals(LocalAssistantRouter.Route.ON_DEVICE_AI, decision.route)
    }

    @Test fun complexRequestUsesCloudBeforeGenericLocalKnowledge() {
        val decision = LocalAssistantRouter.route(
            "What is artificial intelligence in detail, and compare its benefits and risks with examples?",
            "en-US",
            null,
            onlineAvailable = true,
            onDeviceModelAvailable = true
        )

        assertEquals(LocalAssistantRouter.RequestComplexity.COMPLEX,
            LocalAssistantRouter.analyzeRequestComplexity(decision.forwardedRequest))
        assertEquals(LocalAssistantRouter.Route.ONLINE_AI, decision.route)
    }

    @Test fun installedOnDeviceModelHandlesComplexRequestsWhenServerIsUnavailable() {
        val decision = LocalAssistantRouter.route(
            "Explain quantum entanglement step by step",
            "en-US",
            null,
            false,
            onDeviceModelAvailable = true
        )

        assertEquals(LocalAssistantRouter.Route.ON_DEVICE_AI, decision.route)
    }

    @Test fun installedOnDeviceModelDoesNotAnswerLiveWeatherFromMemory() {
        val decision = LocalAssistantRouter.route(
            "What is the weather in Hyderabad today?",
            "en-US",
            null,
            true,
            onDeviceModelAvailable = true
        )

        assertEquals(LocalAssistantRouter.Route.ONLINE_AI, decision.route)
    }

    @Test fun learnedGeneralAnswerIsUsedBeforeOnlineBackend() {
        val decision = route("What can you do locally?", online = true)

        assertEquals(LocalAssistantRouter.Route.LOCAL_KNOWLEDGE, decision.route)
        assertTrue(decision.answer.orEmpty().contains("locally", ignoreCase = true) ||
            decision.answer.orEmpty().contains("offline", ignoreCase = true))
    }

    @Test fun voiceAndChatEntryUseTheSameLocalCalculationDecision() {
        val voiceDecision = route("125 + 375", online = true)
        val chatDecision = route("125 + 375", online = true)
        assertEquals(LocalAssistantRouter.Route.LOCAL_CALCULATION, voiceDecision.route)
        assertEquals(voiceDecision, chatDecision)
        assertEquals("The answer is 500.", chatDecision.answer)
    }

    @Test fun deterministicReminderTemplateWorksOffline() {
        assertEquals(
            "Reminder: Please complete your task today.",
            route("Write a short reminder").answer
        )
    }

    @Test fun deterministicThankYouReplyWorksOffline() {
        assertEquals(
            "Thank you, I really appreciate it.",
            route("Give me a short reply to thank someone").answer
        )
    }

    @Test fun simpleTextTransformationWorksOffline() {
        assertEquals("HELLO UNIS", route("uppercase: hello unis").answer)
    }

    @Test fun shortExtractiveSummaryIsMediumConfidenceAndLocal() {
        val decision = route("Summarize this short text: First sentence. Second sentence. Third sentence.", online = true)
        assertEquals(LocalAssistantRouter.Route.LOCAL_CONTENT, decision.route)
        assertEquals(LocalAssistantRouter.Confidence.MEDIUM, decision.confidence)
        assertEquals("First sentence. Second sentence.", decision.answer)
    }

    @Test fun contextualPredictionAsksBeforeTakingAction() {
        val decision = route("Search music", previous = "Open YouTube")
        assertEquals(LocalAssistantRouter.Route.LOCAL_PREDICTION, decision.route)
        assertEquals("Do you want to search YouTube for music?", decision.answer)
    }

    @Test fun reminderContinuationAsksForConfirmation() {
        val decision = route("Tomorrow", previous = "Set a reminder for 6 PM")
        assertEquals(LocalAssistantRouter.Route.LOCAL_PREDICTION, decision.route)
        assertEquals("Do you want to set the same reminder for tomorrow at 6 PM?", decision.answer)
    }

    @Test fun ambiguousOpenItAsksInsteadOfGuessing() {
        val decision = route("Open it", online = true)
        assertEquals(LocalAssistantRouter.Route.CLARIFICATION, decision.route)
        assertEquals("Which app should I open?", decision.answer)
    }

    @Test fun existingUnitConversionRemainsLocal() {
        val decision = route("10 km to miles", online = true)
        assertEquals(LocalAssistantRouter.Route.LOCAL_CALCULATION, decision.route)
        assertTrue(decision.answer.orEmpty().contains("miles"))
    }

    @Test fun convertsTemperaturesThroughCelsiusAndFahrenheit() {
        val fahrenheit = route("32 fahrenheit to celsius")
        val celsius = route("0 celsius to fahrenheit")

        assertEquals(LocalAssistantRouter.Route.LOCAL_CALCULATION, fahrenheit.route)
        assertEquals("0 °C.", fahrenheit.answer)
        assertEquals("32 °F.", celsius.answer)
    }

    @Test fun acceptsAbsoluteZeroButRejectsTemperaturesBelowIt() {
        val atAbsoluteZero = route("-273.15 celsius to kelvin")
        val belowAbsoluteZero = route("-273.16 celsius to kelvin")

        assertEquals("0 K.", atAbsoluteZero.answer)
        assertEquals(
            "I could not safely convert those units.",
            belowAbsoluteZero.answer
        )
    }

    @Test fun unitConversionRejectsIncompatibleAndUnsupportedUnits() {
        val incompatible = route("10 km to kg")
        val unsupported = route("10 lightyears to miles")

        assertEquals("Those units measure different things, so I cannot convert them.", incompatible.answer)
        assertEquals("I do not support that unit conversion offline.", unsupported.answer)
    }

    @Test fun slashInOrdinaryTextDoesNotTriggerCalculator() {
        assertEquals(LocalAssistantRouter.Route.ONLINE_AI, route("Explain A/B testing with 2 examples", online = true).route)
    }

    @Test fun longParagraphGetsOfflineSummaryAndKeyPoints() {
        val paragraph = "Renewable energy comes from sources that naturally replenish over time. Solar panels convert sunlight into electricity, while wind turbines use moving air to generate power. These systems can reduce greenhouse gas emissions and dependence on fossil fuels. Energy storage helps provide electricity when sunlight or wind is unavailable. Expanding renewable infrastructure can also create jobs and improve long-term energy security."
        val decision = route(paragraph)

        assertEquals(LocalAssistantRouter.Route.LOCAL_CONTENT, decision.route)
        assertTrue(decision.answer.orEmpty().contains("Summary:"))
        assertTrue(decision.answer.orEmpty().contains("Key points:"))
    }

    @Test fun longParagraphUsesOnlineAiWhenAvailable() {
        val paragraph = "Renewable energy comes from sources that naturally replenish over time. Solar panels convert sunlight into electricity, while wind turbines use moving air to generate power. These systems can reduce greenhouse gas emissions and dependence on fossil fuels. Energy storage helps provide electricity when sunlight or wind is unavailable. Expanding renewable infrastructure can also create jobs and improve long-term energy security."

        assertEquals(LocalAssistantRouter.Route.ONLINE_AI, route(paragraph, online = true).route)
    }

    @Test fun shortParagraphGetsOfflineSummary() {
        val paragraph = "Solar energy uses sunlight to produce electricity. Panels collect light during the day. Batteries store extra power for evening use. This can lower emissions and household energy costs."
        val decision = route(paragraph)

        assertEquals(LocalAssistantRouter.Route.LOCAL_CONTENT, decision.route)
        assertTrue(decision.answer.orEmpty().contains("Summary:"))
    }

    private fun assertCalculation(text: String, expected: String, online: Boolean = false) {
        val decision = route(text, online = online)
        assertEquals(LocalAssistantRouter.Route.LOCAL_CALCULATION, decision.route)
        assertEquals("The answer is $expected.", decision.answer)
    }
}
package com.unis.assistant

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.HttpURLConnection
import java.net.URL
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

class AssistantManager(
    private val context: Context,
    private val onMessage: (String) -> Unit
) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("unis_prefs", Context.MODE_PRIVATE)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val connectionLock = Any()
    private val activeConnections = mutableSetOf<HttpURLConnection>()
    @Volatile private var stopped = false
    @Volatile private var previousRequest: String? = null

    fun sendMessageToBackend(message: String, detectedLanguageTag: String? = null) {
        sendMessageToBackendInternal(message, detectedLanguageTag, allowOnDeviceModel = true)
    }

    private fun sendMessageToBackendInternal(
        message: String,
        detectedLanguageTag: String?,
        allowOnDeviceModel: Boolean
    ) {
        if (message.isBlank() || stopped) return

        val backendUrl = BackendConfigurationStore.getBackendUrl(appContext).trim()
        val preferredLanguage = prefs.getString("language", "en-US") ?: "en-US"
        val language = AssistantResponseLanguagePolicy.resolve(
            message,
            preferredLanguage,
            detectedLanguageTag
        )
        val token = BackendConfigurationStore.getBackendToken(appContext).trim()
        val backendConfigured = SecureServerConfig.isValidBackendUrl(backendUrl) && token.isNotEmpty()
        val onlineAvailable = SmartSwitchPolicy.canAttemptBackendRequest(
            backendConfigured,
            prefs.getBoolean("smart_switch_online", false),
            SmartSwitchConnectivity.hasValidatedInternet(appContext),
            false
        )
        val previous = previousRequest
        val decision = LocalAssistantRouter.route(
            message,
            language,
            previous,
            onlineAvailable,
            appContext,
            allowOnDeviceModel && OnDeviceLanguageModel.isAvailable(appContext)
        )
        previousRequest = message
        if (decision.route == LocalAssistantRouter.Route.ON_DEVICE_AI) {
            answerWithOnDeviceModel(message, language, onlineAvailable)
            return
        }
        if (decision.route != LocalAssistantRouter.Route.ONLINE_AI) {
            val localAnswer = decision.answer.orEmpty()
            if (decision.route == LocalAssistantRouter.Route.LOCAL_KNOWLEDGE && localAnswer.isNotBlank()) {
                LocalSmartAnswerEngine.record(appContext, message, localAnswer)
            }
            mainHandler.post {
                if (!stopped) onMessage(localAnswer)
            }
            return
        }

        if (backendUrl.isEmpty()) {
            mainHandler.post { if (!stopped) onMessage("The backend URL is not configured.") }
            return
        }

        Thread {
            var result = "The assistant could not reach the backend right now."
            val requestId = UUID.randomUUID().toString()
            val requestStartedNanos = System.nanoTime()
            val conversationDb = MainActivity.NotesDb(appContext)
            var persistedRequest = false
            var outcome = "ERROR"
            val responseClaimed = AtomicBoolean(false)
            val activeConnection = AtomicReference<HttpURLConnection?>()
            val responseDeadlineReference = AtomicReference<Runnable?>()
            var shouldDeliverResult = false
            try {
                if (stopped) return@Thread
                val preparationStartedNanos = System.nanoTime()
                val sessionId = prefs.getString("chat_session_id", "") ?: ""
                val persistedMessage = conversationDb.beginAssistantTurn(
                    requestId,
                    sessionId,
                    message,
                    language
                )
                persistedRequest = true
                val payload = JSONObject().apply {
                    put("requestId", requestId)
                    put("sessionId", sessionId)
                    put("message", persistedMessage)
                    put("language", language)
                    put("history", conversationDb.recentAssistantHistory(requestId))
                    put("voiceGender", prefs.getInt("gender", 1))
                    put(
                        "webSearch",
                        WebSearchPolicy.shouldEnableSearch(
                            LocalAssistantRouter.isExplicitSearchRequest(message),
                            false,
                            prefs.getBoolean("web_search", true)
                        )
                    )
                    put("liveMode", false)
                }
                val requestPreparedNanos = System.nanoTime()
                val connection = URL("${backendUrl.trimEnd('/')}/api/chat/stream").openConnection() as HttpURLConnection
                activeConnection.set(connection)
                if (responseClaimed.get()) {
                    activeConnection.compareAndSet(connection, null)
                    connection.disconnect()
                    return@Thread
                }
                connection.requestMethod = "POST"
                connection.doOutput = true
                connection.connectTimeout = BackendRetryPolicy.ONLINE_RESPONSE_DEADLINE_MS.toInt()
                connection.readTimeout = BackendRetryPolicy.ONLINE_RESPONSE_DEADLINE_MS.toInt()
                connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                connection.setRequestProperty("Accept", "text/event-stream")
                val responseDeadline = Runnable {
                    if (stopped || !responseClaimed.compareAndSet(false, true)) return@Runnable
                    activeConnection.getAndSet(null)?.disconnect()
                    Log.w(
                        "AssistantManager",
                        "[UNIS_TRACE][$requestId] online response deadline reached after " +
                            "${BackendRetryPolicy.ONLINE_RESPONSE_DEADLINE_MS}ms"
                    )
                    Thread {
                        prefs.edit()
                            .putBoolean("smart_switch_online", false)
                            .putString("smart_switch_message", "Online AI timed out; local features remain active")
                            .apply()
                        val fallback = LocalAssistantRouter.route(message, language, previous, false, appContext)
                        val fallbackAnswer = fallback.answer
                            ?: "The online assistant is taking too long. Local commands and built-in features remain available."
                        val timeoutResult = try {
                            conversationDb.completeAssistantTurnAndRead(
                                requestId,
                                fallbackAnswer,
                                "TIMEOUT"
                            )
                        } catch (databaseError: RuntimeException) {
                            Log.e(
                                "AssistantManager",
                                "[UNIS_TRACE][$requestId] could not persist timeout fallback",
                                databaseError
                            )
                            "I couldn't save the assistant response locally."
                        }
                        mainHandler.post {
                            if (!stopped) onMessage(timeoutResult)
                        }
                    }.start()
                }
                responseDeadlineReference.set(responseDeadline)
                mainHandler.postDelayed(responseDeadline, BackendRetryPolicy.ONLINE_RESPONSE_DEADLINE_MS)
                var responseBodyConsumed = false
                try {
                    synchronized(connectionLock) {
                        if (stopped) throw IOException("Assistant manager stopped")
                        activeConnections.add(connection)
                    }
                    Log.i(
                        "AssistantManager",
                        "[UNIS_TRACE][$requestId] backend request started https=${backendUrl.startsWith("https://", true)} " +
                            "tokenPresent=${token.isNotEmpty()} tokenLength=${token.length} authorizationAttached=${token.isNotEmpty()}"
                    )
                    if (token.isNotEmpty()) {
                        connection.setRequestProperty("Authorization", "Be" + "arer " + token)
                    }
                    val body: ByteArray = payload.toString().toByteArray(Charsets.UTF_8)
                    connection.outputStream.use { output ->
                        output.write(body)
                        output.flush()
                    }

                    val status = connection.responseCode
                    val headersReceivedNanos = System.nanoTime()
                    Log.i(
                        "AssistantManager",
                        "[UNIS_TRACE][$requestId] backend response headers received status=$status " +
                            "elapsedMs=${(headersReceivedNanos - requestStartedNanos) / 1_000_000L} " +
                            "prepareMs=${(requestPreparedNanos - preparationStartedNanos) / 1_000_000L} " +
                            "uploadAndWaitMs=${(headersReceivedNanos - requestPreparedNanos) / 1_000_000L}"
                    )
                    if (status in 200..299) {
                        val answer = AssistantStreamingResponseReader.read(
                            connection.inputStream.reader(Charsets.UTF_8)
                        ) { data ->
                            try {
                                val payload = JSONObject(data)
                                AssistantStreamingResponseReader.StreamPayload(
                                    type = payload.optString("type"),
                                    text = payload.optString("text"),
                                    error = payload.optString("error"),
                                    message = payload.optString("message")
                                )
                            } catch (error: Exception) {
                                throw IOException("Invalid assistant stream event", error)
                            }
                        }
                        responseBodyConsumed = true
                        if (!responseClaimed.compareAndSet(false, true)) return@Thread
                        mainHandler.removeCallbacks(responseDeadline)
                        try {
                            result = conversationDb.completeAssistantTurnAndRead(requestId, answer, "SUCCESS")
                            outcome = "SUCCESS"
                        } catch (databaseError: RuntimeException) {
                            Log.e(
                                "AssistantManager",
                                "[UNIS_TRACE][$requestId] could not persist server response locally",
                                databaseError
                            )
                            result = "The server replied, but I couldn't save its answer locally."
                            outcome = "ERROR"
                        }
                        if (outcome == "SUCCESS") {
                            try {
                                LocalSmartAnswerEngine.recordReusableCloudAnswer(appContext, message, answer)
                            } catch (memoryError: RuntimeException) {
                                Log.e(
                                    "AssistantManager",
                                    "[UNIS_TRACE][$requestId] could not cache reusable server answer locally",
                                    memoryError
                                )
                            }
                        }
                        shouldDeliverResult = true
                        Log.i(
                            "AssistantManager",
                            "[UNIS_TRACE][$requestId] response parsed answerLength=${result.length} " +
                                "endToEndMs=${(System.nanoTime() - requestStartedNanos) / 1_000_000L}"
                        )
                    } else {
                        connection.errorStream?.bufferedReader()?.use { it.readText() }
                        responseBodyConsumed = true
                        outcome = when (status) {
                            401, 403 -> "AUTH_ERROR"
                            429 -> "RATE_LIMITED"
                            504 -> "TIMEOUT"
                            else -> "ERROR"
                        }
                        throw IOException("Backend chat request returned HTTP $status")
                    }
                } finally {
                    synchronized(connectionLock) {
                        activeConnections.remove(connection)
                    }
                    activeConnection.compareAndSet(connection, null)
                    if (!responseBodyConsumed) connection.disconnect()
                }
            } catch (error: Exception) {
                Log.w(
                    "AssistantManager",
                    "[UNIS_TRACE][$requestId] backend request failed " +
                        "elapsedMs=${(System.nanoTime() - requestStartedNanos) / 1_000_000L}",
                    error
                )
                if (!responseClaimed.compareAndSet(false, true)) return@Thread
                responseDeadlineReference.get()?.let(mainHandler::removeCallbacks)
                if (error is SocketTimeoutException ||
                    error.message?.contains("timed out", ignoreCase = true) == true) {
                    outcome = "TIMEOUT"
                }
                val signalLost = isNetworkFailure(error)
                val statusMessage = when {
                    outcome == "RATE_LIMITED" ->
                        "Online AI is rate-limited; local features remain active"
                    signalLost ->
                        "Internet signal lost; local features remain active"
                    else ->
                        "Online service unavailable; local features remain active"
                }
                val editor = prefs.edit()
                    .putBoolean("smart_switch_online", false)
                    .putString("smart_switch_message", statusMessage)
                if (signalLost && prefs.getBoolean("smart_switch_online", false)) {
                    editor.putLong("smart_switch_last_signal_loss", System.currentTimeMillis())
                }
                editor.apply()
                val fallback = LocalAssistantRouter.route(message, language, previous, false, appContext)
                val fallbackAnswer = if (
                    outcome == "RATE_LIMITED" &&
                    fallback.route == LocalAssistantRouter.Route.CONTROLLED_FALLBACK
                ) {
                    LocalAssistantRouter.rateLimitedMessage(language)
                } else {
                    fallback.answer
                        ?: "Internet signal lost. I can still help with local commands and built-in features."
                }
                result = if (!persistedRequest) {
                    "I couldn't save your request locally, so I did not send it to the assistant server."
                } else {
                    try {
                        conversationDb.completeAssistantTurnAndRead(requestId, fallbackAnswer, outcome)
                    } catch (databaseError: RuntimeException) {
                        Log.e(
                            "AssistantManager",
                            "[UNIS_TRACE][$requestId] could not persist local fallback response",
                            databaseError
                        )
                        "I couldn't save the assistant response locally."
                    }
                }
                shouldDeliverResult = true
            }

            if (shouldDeliverResult) {
                mainHandler.post {
                    if (!stopped) {
                        Log.i("AssistantManager", "[UNIS_TRACE][$requestId] response callback delivered")
                        onMessage(result)
                    }
                }
            }
        }.start()
    }

    private fun answerWithOnDeviceModel(
        message: String,
        language: String,
        onlineAvailable: Boolean
    ) {
        Thread({
            val requestId = UUID.randomUUID().toString()
            try {
                if (stopped) return@Thread
                val conversationDb = MainActivity.NotesDb(appContext)
                val answer = OnDeviceLanguageModel.generate(
                    appContext,
                    message,
                    language,
                    JSONArray()
                )
                if (stopped) return@Thread

                try {
                    val sessionId = prefs.getString("chat_session_id", "") ?: ""
                    conversationDb.beginAssistantTurn(
                        requestId,
                        sessionId,
                        message,
                        language
                    )
                    conversationDb.completeAssistantTurnAndRead(
                        requestId,
                        answer,
                        "SUCCESS"
                    )
                } catch (databaseError: RuntimeException) {
                    Log.e(
                        "AssistantManager",
                        "[UNIS_TRACE][$requestId] could not save on-device AI conversation locally",
                        databaseError
                    )
                }
                mainHandler.post { if (!stopped) onMessage(answer) }
            } catch (modelError: Exception) {
                Log.e(
                    "AssistantManager",
                    "[UNIS_TRACE][$requestId] on-device language model failed",
                    modelError
                )
                if (onlineAvailable && !stopped) {
                    sendMessageToBackendInternal(
                        message,
                        language,
                        allowOnDeviceModel = false
                    )
                } else {
                    mainHandler.post {
                        if (!stopped) {
                            onMessage(
                                "The downloaded on-device AI model could not answer. " +
                                    "Check device memory or reinstall the model in Settings."
                            )
                        }
                    }
                }
            }
        }, "unis-on-device-ai").start()
    }

    private fun isNetworkFailure(error: Throwable): Boolean {
        var cause: Throwable? = error
        while (cause != null) {
            if (cause is UnknownHostException || cause is ConnectException ||
                cause is NoRouteToHostException || cause is SocketException ||
                cause is SocketTimeoutException
            ) return true
            cause = cause.cause
        }
        return false
    }

    fun stop() {
        val connections = synchronized(connectionLock) {
            if (stopped) return
            stopped = true
            activeConnections.toList().also { activeConnections.clear() }
        }
        connections.forEach(HttpURLConnection::disconnect)
        mainHandler.removeCallbacksAndMessages(null)
    }

}

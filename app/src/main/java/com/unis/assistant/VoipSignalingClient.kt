package com.unis.assistant

import android.content.Context
import android.util.Log
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.io.Closeable
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

internal fun buildVoipSignalingUrl(backendUrl: String): String? {
    val baseUrl = backendUrl.toHttpUrlOrNull() ?: return null
    if (!SecureServerConfig.isValidBackendUrl(backendUrl)) return null
    val httpUrl = baseUrl.newBuilder()
        .addPathSegments("ws/voip")
        .build()
        .toString()
    return if (baseUrl.isHttps) {
        httpUrl.replaceFirst("https://", "wss://")
    } else {
        httpUrl.replaceFirst("http://", "ws://")
    }
}

internal data class VoipIceServer(
    val url: String,
    val username: String,
    val credential: String
)

internal class VoipSignalingClient(
    context: Context,
    private val listener: Listener
) : Closeable {
    interface Listener {
        fun onRegistered(deviceId: String, iceServers: List<VoipIceServer>)
        fun onMessage(message: JSONObject)
        fun onDisconnected(message: String)
    }

    private val appContext = context.applicationContext
    private val identity = VoipDeviceIdentityStore.getOrCreate(appContext)
    private val httpClient = OkHttpClient.Builder()
        .pingInterval(30, TimeUnit.SECONDS)
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()
    private val running = AtomicBoolean(false)
    private val registered = AtomicBoolean(false)
    @Volatile private var socket: WebSocket? = null

    fun connect() {
        if (!running.compareAndSet(false, true)) return
        val url = buildVoipSignalingUrl(BackendConfigurationStore.getVoipBackendUrl(appContext))
        val token = BackendConfigurationStore.getBackendToken(appContext).trim()
        if (url == null || token.isEmpty()) {
            running.set(false)
            listener.onDisconnected("Secure UNIS backend URL and authentication are required for VoIP.")
            return
        }

        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .build()
        socket = httpClient.newWebSocket(request, signalingListener)
    }

    fun invite(targetDeviceId: String, offerSdp: String): Boolean {
        if (!DEVICE_ID_PATTERN.matches(targetDeviceId) || offerSdp.isBlank() || offerSdp.length > MAX_SDP_LENGTH) {
            return false
        }
        return send(
            JSONObject()
                .put("type", "invite")
                .put("to", targetDeviceId)
                .put("offer", JSONObject().put("type", "offer").put("sdp", offerSdp))
        )
    }

    fun accept(callId: String): Boolean = sendCallAction("accept", callId)

    fun reject(callId: String): Boolean = sendCallAction("reject", callId)

    fun end(callId: String): Boolean = sendCallAction("end", callId)

    fun answer(callId: String, answerSdp: String): Boolean {
        if (!CALL_ID_PATTERN.matches(callId) || answerSdp.isBlank() || answerSdp.length > MAX_SDP_LENGTH) {
            return false
        }
        return send(
            JSONObject()
                .put("type", "answer")
                .put("callId", callId)
                .put("answer", JSONObject().put("type", "answer").put("sdp", answerSdp))
        )
    }

    fun renegotiationOffer(callId: String, offerSdp: String): Boolean =
        sendRenegotiationDescription("renegotiation_offer", callId, "offer", offerSdp)

    fun renegotiationAnswer(callId: String, answerSdp: String): Boolean =
        sendRenegotiationDescription("renegotiation_answer", callId, "answer", answerSdp)

    fun addCandidate(callId: String, candidate: String, sdpMid: String?, sdpMLineIndex: Int?): Boolean {
        if (!CALL_ID_PATTERN.matches(callId) || candidate.isBlank() ||
            candidate.length > MAX_CANDIDATE_LENGTH || (sdpMid?.length ?: 0) > 64 ||
            (sdpMLineIndex != null && sdpMLineIndex < 0)
        ) {
            return false
        }
        val iceCandidate = JSONObject()
            .put("candidate", candidate)
            .put("sdpMid", sdpMid)
            .put("sdpMLineIndex", sdpMLineIndex)
        return send(
            JSONObject()
                .put("type", "candidate")
                .put("callId", callId)
                .put("candidate", iceCandidate)
        )
    }

    override fun close() {
        if (!running.getAndSet(false)) return
        registered.set(false)
        socket?.close(1000, "VoIP availability stopped")
        socket = null
        httpClient.dispatcher.cancelAll()
        httpClient.connectionPool.evictAll()
    }

    private fun sendCallAction(type: String, callId: String): Boolean {
        if (!CALL_ID_PATTERN.matches(callId)) return false
        return send(JSONObject().put("type", type).put("callId", callId))
    }

    private fun sendRenegotiationDescription(
        messageType: String,
        callId: String,
        descriptionType: String,
        sdp: String
    ): Boolean {
        if (!CALL_ID_PATTERN.matches(callId) || sdp.isBlank() || sdp.length > MAX_SDP_LENGTH) return false
        return send(
            JSONObject()
                .put("type", messageType)
                .put("callId", callId)
                .put(descriptionType, JSONObject().put("type", descriptionType).put("sdp", sdp))
        )
    }

    private fun send(payload: JSONObject): Boolean {
        if (!running.get() || !registered.get()) return false
        return socket?.send(payload.toString()) == true
    }

    private val signalingListener = object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            if (!running.get()) {
                webSocket.close(1000, "VoIP availability stopped")
                return
            }
            val register = JSONObject()
                .put("type", "register")
                .put("deviceId", identity.deviceId)
                .put("deviceSecret", identity.deviceSecret)
            if (!webSocket.send(register.toString())) {
                fail("Could not register this UNIS device for VoIP.")
            }
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            if (!running.get()) return
            val message = try {
                JSONObject(text)
            } catch (error: Exception) {
                Log.e(TAG, "VoIP signaling returned malformed JSON", error)
                fail("The UNIS VoIP signaling response was invalid.")
                return
            }
            when (message.optString("type")) {
                "registered" -> {
                    if (message.optString("deviceId") != identity.deviceId) {
                        fail("The UNIS backend registered a different VoIP device.")
                        return
                    }
                    val iceServers = parseIceServers(message.optJSONArray("iceServers"))
                    if (iceServers == null) {
                        fail("The UNIS backend returned invalid VoIP ICE configuration.")
                        return
                    }
                    registered.set(true)
                    listener.onRegistered(identity.deviceId, iceServers)
                }
                "error" -> {
                    listener.onMessage(message)
                    if (message.optString("code") == "REGISTRATION_FAILED") {
                        fail("This UNIS VoIP device could not be authenticated.")
                    }
                }
                else -> listener.onMessage(message)
            }
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            registered.set(false)
            if (running.getAndSet(false)) listener.onDisconnected(
                reason.ifBlank { "The UNIS VoIP signaling connection closed (code $code)." }
            )
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            registered.set(false)
            if (running.getAndSet(false)) {
                Log.e(TAG, "UNIS VoIP signaling connection failed", t)
                listener.onDisconnected(
                    when (response?.code) {
                        401 -> "UNIS VoIP authentication failed. Reconnect the assistant."
                        else -> if (response?.code?.let { it in 500..599 } == true) {
                            "The UNIS VoIP signaling server is unavailable."
                        } else {
                            "Could not connect to the UNIS VoIP signaling server."
                        }
                    }
                )
            }
        }
    }

    private fun fail(message: String) {
        registered.set(false)
        if (running.getAndSet(false)) {
            socket?.close(1011, message)
            listener.onDisconnected(message)
        }
    }

    private fun parseIceServers(payload: org.json.JSONArray?): List<VoipIceServer>? {
        if (payload == null) return emptyList()
        val iceServers = ArrayList<VoipIceServer>(payload.length())
        for (index in 0 until payload.length()) {
            val item = payload.optJSONObject(index) ?: return null
            val url = item.optString("urls")
            val username = item.optString("username")
            val credential = item.optString("credential")
            val isTurnServer = url.matches(TURN_URL_PATTERN)
            val isStunServer = url.matches(STUN_URL_PATTERN)
            if ((!isTurnServer && !isStunServer) ||
                (isTurnServer && (username.isBlank() || credential.isBlank())) ||
                (isStunServer && (username.isNotBlank() || credential.isNotBlank()))
            ) return null
            iceServers += VoipIceServer(url, username, credential)
        }
        return iceServers
    }

    private companion object {
        const val TAG = "UNIS-VoIP"
        const val MAX_SDP_LENGTH = 12 * 1024
        const val MAX_CANDIDATE_LENGTH = 4 * 1024
        val DEVICE_ID_PATTERN = Regex("^[a-f0-9]{32}$")
        val CALL_ID_PATTERN = Regex("^[0-9a-f-]{36}$", RegexOption.IGNORE_CASE)
        val TURN_URL_PATTERN = Regex("^turns?:[^\\s,]+$", RegexOption.IGNORE_CASE)
        val STUN_URL_PATTERN = Regex("^stuns?:[^\\s,]+$", RegexOption.IGNORE_CASE)
    }
}

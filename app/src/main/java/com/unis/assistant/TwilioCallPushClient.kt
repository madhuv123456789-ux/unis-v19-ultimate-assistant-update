package com.unis.assistant

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.google.firebase.messaging.FirebaseMessaging
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import java.util.concurrent.Executors

object TwilioCallPushClient {
    private const val TAG = "UNIS-CallPush"
    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    fun refreshRegistration(
        context: Context,
        callback: (Boolean, String) -> Unit = { success, detail ->
            if (!success) Log.e(TAG, "Owner call notification registration failed: $detail")
        }
    ) {
        if (BackendConfigurationStore.getOwnerAppToken(context).isBlank()) {
            callback(false, "Owner enrollment is not configured")
            return
        }
        FirebaseMessaging.getInstance().token
            .addOnSuccessListener { registerDevice(context, it, callback) }
            .addOnFailureListener { error ->
                Log.e(TAG, "Could not obtain an FCM device token", error)
                callback(false, error.message ?: "Could not obtain an FCM device token")
            }
    }

    fun registerDevice(
        context: Context,
        token: String,
        callback: (Boolean, String) -> Unit = { success, detail ->
            if (success) {
                Log.i(TAG, "Owner call notification device registered")
            } else {
                Log.e(TAG, "Owner call notification device registration failed: $detail")
            }
        }
    ) {
        if (BackendConfigurationStore.getOwnerAppToken(context).isBlank()) {
            callback(false, "Owner enrollment is not configured")
            return
        }
        post(context, "/api/twilio/voice/app/register", JSONObject().put("token", token)) { success, detail ->
            callback(success, detail)
        }
    }

    fun unregisterDevice(context: Context, callback: (Boolean, String) -> Unit) {
        val appContext = context.applicationContext
        if (BackendConfigurationStore.getOwnerAppToken(appContext).isBlank()) {
            callback(false, "Owner enrollment is not configured")
            return
        }
        FirebaseMessaging.getInstance().token
            .addOnSuccessListener { token ->
                post(
                    appContext,
                    "/api/twilio/voice/app/unregister",
                    JSONObject().put("token", token),
                    callback
                )
            }
            .addOnFailureListener { error ->
                Log.e(TAG, "Could not obtain an FCM device token for removal", error)
                callback(false, "Could not obtain this device's notification token")
            }
    }

    fun submitDecision(
        context: Context,
        approvalId: String,
        decision: String,
        callback: (Boolean, String) -> Unit
    ) {
        post(
            context,
            "/api/twilio/voice/app/decision",
            JSONObject().put("approvalId", approvalId).put("decision", decision),
            callback
        )
    }

    fun fetchPendingMessages(context: Context) {
        if (BackendConfigurationStore.getOwnerAppToken(context).isBlank()) return
        val appContext = context.applicationContext
        executor.execute {
            var connection: HttpURLConnection? = null
            try {
                val backendUrl = BackendConfigurationStore.getBackendUrl(appContext).trimEnd('/')
                val token = BackendConfigurationStore.getOwnerAppToken(appContext).trim()
                if (!backendUrl.startsWith("https://") || token.isEmpty()) {
                    throw IllegalStateException("Secure backend URL or owner enrollment is not configured")
                }
                connection = URL("$backendUrl/api/twilio/voice/app/messages")
                    .openConnection() as HttpURLConnection
                connection.requestMethod = "GET"
                connection.connectTimeout = 8_000
                connection.readTimeout = 8_000
                connection.setRequestProperty("Authorization", "Bearer $token")
                val status = connection.responseCode
                if (status !in 200..299) throw IllegalStateException("Message sync returned HTTP $status")
                val response = connection.inputStream.bufferedReader().use { it.readText() }
                val records = JSONObject(response).optJSONArray("messages") ?: JSONArray()
                val messages = (0 until records.length()).mapNotNull { index ->
                    records.optJSONObject(index)
                }
                mainHandler.post {
                    val deliveredIds = JSONArray()
                    messages.forEach { message ->
                        val id = message.optString("id")
                        val shown = TwilioCallNotifications.showMessage(
                            appContext,
                            message.optString("callerNumber"),
                            message.optString("callerName"),
                            message.optString("purpose"),
                            message.optString("message"),
                            id
                        )
                        if (shown && id.isNotBlank()) deliveredIds.put(id)
                    }
                    if (deliveredIds.length() > 0) {
                        post(
                            appContext,
                            "/api/twilio/voice/app/messages/ack",
                            JSONObject().put("messageIds", deliveredIds)
                        ) { success, detail ->
                            if (!success) Log.e(TAG, "Caller-message acknowledgement failed: $detail")
                        }
                    }
                }
            } catch (error: Exception) {
                Log.e(TAG, "Could not sync caller messages", error)
            } finally {
                connection?.disconnect()
            }
        }
    }

    fun acknowledgeMessage(context: Context, messageId: String) {
        if (messageId.isBlank()) return
        post(
            context,
            "/api/twilio/voice/app/messages/ack",
            JSONObject().put("messageIds", JSONArray().put(messageId))
        ) { success, detail ->
            if (!success) Log.e(TAG, "Caller-message acknowledgement failed: $detail")
        }
    }

    private fun post(
        context: Context,
        path: String,
        payload: JSONObject,
        callback: (Boolean, String) -> Unit
    ) {
        val appContext = context.applicationContext
        executor.execute {
            var connection: HttpURLConnection? = null
            var success = false
            var detail = "request failed"
            try {
                val backendUrl = BackendConfigurationStore.getBackendUrl(appContext).trimEnd('/')
                val token = BackendConfigurationStore.getOwnerAppToken(appContext).trim()
                if (!backendUrl.startsWith("https://") || token.isEmpty()) {
                    throw IllegalStateException("Secure backend URL or owner enrollment is not configured")
                }
                connection = URL(backendUrl + path).openConnection() as HttpURLConnection
                connection.requestMethod = "POST"
                connection.connectTimeout = 8_000
                connection.readTimeout = 8_000
                connection.doOutput = true
                connection.setRequestProperty("Authorization", "Bearer $token")
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                val body = payload.toString().toByteArray(StandardCharsets.UTF_8)
                connection.setFixedLengthStreamingMode(body.size)
                connection.outputStream.use { it.write(body) }
                val status = connection.responseCode
                success = status in 200..299
                detail = "HTTP $status"
            } catch (error: Exception) {
                detail = error.message ?: error.javaClass.simpleName
                Log.e(TAG, "Owner call push request failed", error)
            } finally {
                connection?.disconnect()
            }
            val result = success
            val resultDetail = detail
            mainHandler.post { callback(result, resultDetail) }
        }
    }
}

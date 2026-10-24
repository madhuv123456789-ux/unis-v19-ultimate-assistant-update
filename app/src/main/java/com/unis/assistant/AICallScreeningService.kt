package com.unis.assistant

import android.net.Uri
import android.telecom.Call
import android.telecom.CallScreeningService
import android.util.Log
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

class AICallScreeningService : CallScreeningService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())
    private lateinit var settingsRepository: CallScreeningSettingsRepository
    private var announcementManager: CallAnnouncementManager? = null

    override fun onCreate() {
        super.onCreate()
        settingsRepository = CallScreeningSettingsRepository(this)
        announcementManager = CallAnnouncementManager(this) { status ->
            Log.i(TAG, "UNIS/CALL_SCREENING: $status")
            serviceScope.launch { settingsRepository.setLastStatus(status) }
        }
    }

    override fun onScreenCall(details: Call.Details) {
        val responder = ScreeningResponder(details)
        val number = details.handle?.let(Uri::getSchemeSpecificPart).orEmpty()
        val direction = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            details.callDirection
        } else {
            Call.Details.DIRECTION_INCOMING
        }
        if (direction != Call.Details.DIRECTION_INCOMING) {
            responder.respond(CallScreeningDecisionPolicy.Decision.ALLOW, null)
            return
        }

        responder.scheduleTimeout()

        serviceScope.launch {
            try {
                val settings = withTimeout(SETTINGS_READ_TIMEOUT_MS - 500L) {
                    settingsRepository.read()
                }
                val roleHeld = CallScreeningSettingsRepository.isScreeningRoleHeld(this@AICallScreeningService)
                val decision = CallScreeningDecisionPolicy.decide(
                    enabled = settings.enabled,
                    screeningRoleHeld = roleHeld,
                    number = number,
                    allowList = settings.allowList,
                    blockList = settings.blockList
                )
                if (!roleHeld) {
                    Log.e(TAG, "UNIS/CALL_SCREENING: screening role is not held; allowing the call")
                    responder.respond(
                        CallScreeningDecisionPolicy.Decision.ALLOW,
                        "Call-screening role is not selected; call was allowed."
                    )
                    return@launch
                }
                val caller = details.callerDisplayName
                    ?.takeIf(String::isNotBlank)
                    ?: number.takeIf(String::isNotBlank)
                    ?: "Unknown number"
                responder.respond(decision, null) {
                    if (settings.enabled && decision == CallScreeningDecisionPolicy.Decision.ALLOW) {
                        announcementManager?.announceIncomingCall(caller, settings.languageTag)
                    }
                }
            } catch (error: Exception) {
                Log.e(TAG, "UNIS/CALL_SCREENING: failed to read local call settings; allowing call", error)
                responder.respond(
                    CallScreeningDecisionPolicy.Decision.ALLOW,
                    "Call screening could not read local settings; call was allowed."
                )
            }
        }
    }

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        serviceScope.cancel()
        announcementManager?.close()
        announcementManager = null
        super.onDestroy()
    }

    private inner class ScreeningResponder(
        private val details: Call.Details
    ) {
        private val responseGate = CallScreeningRespondOnce { decision ->
            val blocked = decision == CallScreeningDecisionPolicy.Decision.BLOCK
            respondToCall(
                details,
                CallResponse.Builder()
                    .setDisallowCall(blocked)
                    .setRejectCall(blocked)
                    .setSkipCallLog(false)
                    .setSkipNotification(blocked)
                    .build()
            )
        }
        private val timeout = Runnable {
            respond(
                CallScreeningDecisionPolicy.Decision.ALLOW,
                "Local call settings timed out; call was allowed."
            )
        }

        fun scheduleTimeout() {
            mainHandler.postDelayed(timeout, SETTINGS_READ_TIMEOUT_MS)
        }

        fun respond(
            decision: CallScreeningDecisionPolicy.Decision,
            status: String?,
            afterResponse: (() -> Unit)? = null
        ) {
            val sent = try {
                responseGate.send(decision)
            } catch (error: RuntimeException) {
                Log.e(TAG, "UNIS/CALL_SCREENING: Android rejected the screening response", error)
                serviceScope.launch {
                    settingsRepository.setLastStatus(
                        "Android rejected the screening response. Check the call-screening role."
                    )
                }
                mainHandler.removeCallbacks(timeout)
                return
            }
            if (!sent) {
                Log.w(TAG, "UNIS/CALL_SCREENING: duplicate response prevented")
                return
            }
            mainHandler.removeCallbacks(timeout)
            try {
                Log.i(TAG, "UNIS/CALL_SCREENING: responded once decision=$decision")
                if (status != null) {
                    serviceScope.launch { settingsRepository.setLastStatus(status) }
                }
                afterResponse?.invoke()
            } catch (error: RuntimeException) {
                Log.e(TAG, "UNIS/CALL_SCREENING: post-response handling failed", error)
                serviceScope.launch {
                    settingsRepository.setLastStatus("Call screening responded, but follow-up handling failed.")
                }
            }
        }
    }

    private companion object {
        const val TAG = "UNIS-AICallScreening"
        const val SETTINGS_READ_TIMEOUT_MS = 3_000L
    }
}

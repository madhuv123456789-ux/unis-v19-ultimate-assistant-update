package com.unis.assistant

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.telecom.Connection
import android.telecom.ConnectionRequest
import android.telecom.ConnectionService
import android.telecom.DisconnectCause
import android.telecom.PhoneAccount
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager

internal object UnisVoipTelecom {
    private const val ACCOUNT_ID = "unis_managed_voip"
    const val PRESENTATION_ALLOWED = 1
    const val EXTRA_CALL_ID = "com.unis.assistant.voip.CALL_ID"
    const val EXTRA_PEER_ID = "com.unis.assistant.voip.PEER_ID"
    const val EXTRA_OFFER_SDP = "com.unis.assistant.voip.OFFER_SDP"

    fun accountHandle(context: Context): PhoneAccountHandle = PhoneAccountHandle(
        ComponentName(context, UnisVoipConnectionService::class.java),
        ACCOUNT_ID
    )

    fun registerAccount(context: Context) {
        val telecom = context.getSystemService(TelecomManager::class.java)
            ?: throw IllegalStateException("Android Telecom is unavailable.")
        val handle = accountHandle(context)
        if (telecom.getPhoneAccount(handle) != null) return

        val account = PhoneAccount.builder(handle, "UNIS Internet calls")
            .setCapabilities(PhoneAccount.CAPABILITY_SELF_MANAGED)
            .setShortDescription("Calls between UNIS devices")
            .build()
        telecom.registerPhoneAccount(account)
    }

    fun addIncomingCall(context: Context, callId: String, peerId: String, offerSdp: String) {
        registerAccount(context)
        val telecom = context.getSystemService(TelecomManager::class.java)
            ?: throw IllegalStateException("Android Telecom is unavailable.")
        val extras = Bundle().apply {
            putParcelable(
                TelecomManager.EXTRA_INCOMING_CALL_ADDRESS,
                callAddress(peerId)
            )
            putString(EXTRA_CALL_ID, callId)
            putString(EXTRA_PEER_ID, peerId)
            putString(EXTRA_OFFER_SDP, offerSdp)
        }
        telecom.addNewIncomingCall(accountHandle(context), extras)
    }

    fun placeCall(context: Context, peerId: String) {
        require(DEVICE_ID_PATTERN.matches(peerId)) { "The UNIS call address is invalid." }
        registerAccount(context)
        val telecom = context.getSystemService(TelecomManager::class.java)
            ?: throw IllegalStateException("Android Telecom is unavailable.")
        val extras = Bundle().apply {
            putParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, accountHandle(context))
            putString(EXTRA_PEER_ID, peerId)
        }
        telecom.placeCall(callAddress(peerId), extras)
    }

    private fun callAddress(peerId: String): Uri =
        Uri.fromParts("sip", "$peerId@unis.local", null)

    private val DEVICE_ID_PATTERN = Regex("^[a-f0-9]{32}$")
}

internal interface UnisVoipConnectionEvents {
    fun onIncomingConnection(connection: UnisVoipConnection, offerSdp: String)
    fun onOutgoingConnection(connection: UnisVoipConnection)
    fun onAnswerRequested(connection: UnisVoipConnection)
    fun onRejectRequested(connection: UnisVoipConnection)
    fun onDisconnectRequested(connection: UnisVoipConnection)
}

internal object UnisVoipConnectionEventsHolder {
    @Volatile
    var listener: UnisVoipConnectionEvents? = null
}

class UnisVoipConnectionService : ConnectionService() {
    override fun onCreateIncomingConnection(
        connectionManagerPhoneAccount: PhoneAccountHandle?,
        request: ConnectionRequest
    ): Connection {
        val extras = request.extras
        val callId = extras.getString(UnisVoipTelecom.EXTRA_CALL_ID).orEmpty()
        val peerId = extras.getString(UnisVoipTelecom.EXTRA_PEER_ID).orEmpty()
        val offerSdp = extras.getString(UnisVoipTelecom.EXTRA_OFFER_SDP).orEmpty()
        if (!CALL_ID_PATTERN.matches(callId) || !DEVICE_ID_PATTERN.matches(peerId) ||
            offerSdp.isBlank() || offerSdp.length > MAX_SDP_LENGTH
        ) {
            return Connection.createFailedConnection(
                DisconnectCause(DisconnectCause.ERROR, "Invalid UNIS VoIP call request.")
            )
        }

        val events = UnisVoipConnectionEventsHolder.listener
            ?: return Connection.createFailedConnection(
                DisconnectCause(DisconnectCause.ERROR, "UNIS VoIP availability is not active.")
            )
        val connection = UnisVoipConnection(callId, peerId, incoming = true)
        connection.setAddress(
            request.address ?: Uri.fromParts("sip", "$peerId@unis.local", null),
            UnisVoipTelecom.PRESENTATION_ALLOWED
        )
        connection.setCallerDisplayName(
            "UNIS caller ${peerId.take(8)}",
            UnisVoipTelecom.PRESENTATION_ALLOWED
        )
        connection.setRinging()
        events.onIncomingConnection(connection, offerSdp)
        return connection
    }

    override fun onCreateOutgoingConnection(
        connectionManagerPhoneAccount: PhoneAccountHandle?,
        request: ConnectionRequest
    ): Connection {
        val peerId = request.extras.getString(UnisVoipTelecom.EXTRA_PEER_ID).orEmpty()
        val events = UnisVoipConnectionEventsHolder.listener
        if (!DEVICE_ID_PATTERN.matches(peerId) || events == null) {
            return Connection.createFailedConnection(
                DisconnectCause(DisconnectCause.ERROR, "UNIS VoIP is unavailable.")
            )
        }
        val connection = UnisVoipConnection("", peerId, incoming = false)
        connection.setAddress(
            request.address ?: Uri.fromParts("sip", "$peerId@unis.local", null),
            UnisVoipTelecom.PRESENTATION_ALLOWED
        )
        connection.setDialing()
        events.onOutgoingConnection(connection)
        return connection
    }

    private companion object {
        const val MAX_SDP_LENGTH = 12 * 1024
        val CALL_ID_PATTERN = Regex("^[0-9a-f-]{36}$", RegexOption.IGNORE_CASE)
        val DEVICE_ID_PATTERN = Regex("^[a-f0-9]{32}$")
    }
}

class UnisVoipConnection(
    callId: String,
    val peerId: String,
    val incoming: Boolean
) : Connection() {
    @Volatile
    var callId: String = callId
        private set
    @Volatile private var ended = false

    init {
        setConnectionProperties(PROPERTY_SELF_MANAGED)
        setAudioModeIsVoip(true)
        setConnectionCapabilities(CAPABILITY_MUTE)
    }

    override fun onAnswer() {
        UnisVoipConnectionEventsHolder.listener?.onAnswerRequested(this)
            ?: fail("UNIS VoIP service is no longer available.")
    }

    override fun onReject() {
        UnisVoipConnectionEventsHolder.listener?.onRejectRequested(this)
            ?: fail("UNIS VoIP service is no longer available.")
    }

    override fun onDisconnect() {
        UnisVoipConnectionEventsHolder.listener?.onDisconnectRequested(this)
        markDisconnected("Call ended", DisconnectCause.LOCAL)
    }

    override fun onAbort() {
        UnisVoipConnectionEventsHolder.listener?.onDisconnectRequested(this)
        markDisconnected("Call canceled", DisconnectCause.CANCELED)
    }

    fun markActive() {
        if (!ended) setActive()
    }

    fun updateCallerDisplayName(value: String) {
        if (!ended && value.isNotBlank()) {
            setCallerDisplayName(value.take(MAX_CALLER_DISPLAY_NAME_LENGTH), UnisVoipTelecom.PRESENTATION_ALLOWED)
        }
    }

    fun updateCallId(value: String) {
        if (!ended && !incoming) callId = value
    }

    fun markDisconnected(label: String, cause: Int = DisconnectCause.REMOTE) {
        if (ended) return
        ended = true
        setDisconnected(DisconnectCause(cause, label))
        destroy()
    }

    private fun fail(message: String) {
        markDisconnected(message, DisconnectCause.ERROR)
    }

    private companion object {
        const val MAX_CALLER_DISPLAY_NAME_LENGTH = 80
    }
}

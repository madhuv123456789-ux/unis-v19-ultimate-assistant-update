package com.unis.assistant

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import org.json.JSONObject
import org.webrtc.AudioTrack
import org.webrtc.DataChannel
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStreamTrack
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpTransceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.audio.JavaAudioDeviceModule
import java.io.Closeable
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

internal class VoipCallCoordinator(
    context: Context,
    private val signaling: () -> VoipSignalingClient?,
    private val listener: Listener
) : UnisVoipConnectionEvents, Closeable {
    interface Listener {
        fun onIncomingCall(connection: UnisVoipConnection)
        fun onCallState(message: String)
        fun onCallMediaState(active: Boolean, usesMicrophone: Boolean): Boolean
        fun onAiInterviewCompleted(entry: AICallHistoryEntry)
        fun onFailure(message: String, error: Throwable? = null)
    }

    private fun handleRenegotiationOffer(message: JSONObject) {
        val call = currentCall ?: return
        if (call.connection.incoming || message.optString("callId") != call.connection.callId) return
        val offer = message.optJSONObject("offer")
        val sdp = offer?.optString("sdp").orEmpty()
        if (offer?.optString("type") != "offer" || sdp.isBlank() || sdp.length > MAX_SDP_LENGTH) {
            failCall(call, "The call handoff offer was invalid.")
            return
        }
        setRemoteDescription(
            call,
            SessionDescription(SessionDescription.Type.OFFER, sdp)
        ) {
            val peerConnection = call.peerConnection ?: return@setRemoteDescription
            peerConnection.createAnswer(
                sdpObserver(
                    onCreate = { answer ->
                        setLocalDescription(call, answer) {
                            if (signaling()?.renegotiationAnswer(
                                    call.connection.callId,
                                    answer.description
                                ) != true
                            ) {
                                failCall(call, "Could not send the call handoff answer.")
                            }
                        }
                    },
                    onError = { error -> failCall(call, "Could not answer the call handoff: $error") }
                ),
                MediaConstraints()
            ) ?: failCall(call, "WebRTC could not create the call handoff answer.")
        }
    }

    private fun handleRenegotiationAnswer(message: JSONObject) {
        val call = currentCall ?: return
        if (!call.connection.incoming || !call.handoffNegotiating ||
            message.optString("callId") != call.connection.callId
        ) return
        val answer = message.optJSONObject("answer")
        val sdp = answer?.optString("sdp").orEmpty()
        if (answer?.optString("type") != "answer" || sdp.isBlank() || sdp.length > MAX_SDP_LENGTH) {
            failCall(call, "The call handoff answer was invalid.")
            return
        }
        setRemoteDescription(call, SessionDescription(SessionDescription.Type.ANSWER, sdp)) {
            val localTrack = call.localAudioTrack
            if (localTrack == null) {
                failCall(call, "The call handoff did not prepare owner audio.")
                return@setRemoteDescription
            }
            call.audioSession?.let { session ->
                call.remoteAudioTrack?.removeSink(session)
                session.close()
            }
            call.audioSession = null
            call.remoteAudioTrack?.setVolume(1.0)
            localTrack.setEnabled(true)
            call.handoffNegotiating = false
            call.handoffAvailable = false
            call.handedOffToOwner = true
            call.connection.updateCallerDisplayName(
                "${call.handoffEntry?.callerName ?: call.connection.peerId} • " +
                    (call.handoffEntry?.purpose?.name ?: "Screened call")
            )
            listener.onCallState("You joined the call with ${call.connection.peerId.take(8)}.")
        }
    }

    fun joinAiHandledCall() {
        mainHandler.post {
            val call = currentCall
            if (call == null || !call.handoffAvailable || !call.accepted) {
                listener.onFailure("The screened UNIS call is no longer available to join.")
                return@post
            }
            if (call.handoffNegotiating || call.handedOffToOwner) {
                listener.onFailure("The UNIS call handoff is already in progress.")
                return@post
            }
            call.handoffAvailable = false
            listener.onCallState("Connecting your audio to the screened UNIS call…")
            if (!listener.onCallMediaState(active = true, usesMicrophone = true)) {
                failCall(call, "Android denied microphone access for the UNIS call.")
                return@post
            }
            if (currentCall !== call) return@post
            try {
                prepareHumanAudioTrack(call)
                call.handoffNegotiating = true
                call.handoffOfferSignaled = false
                call.remoteDescriptionSet = false
                val peerConnection = call.peerConnection
                    ?: throw IllegalStateException("UNIS call connection is unavailable.")
                peerConnection.createOffer(
                    sdpObserver(
                        onCreate = { offer ->
                            setLocalDescription(call, offer) {
                                if (signaling()?.renegotiationOffer(
                                        call.connection.callId,
                                        offer.description
                                    ) != true
                                ) {
                                    failCall(call, "Could not request the owner call handoff.")
                                } else {
                                    call.handoffOfferSignaled = true
                                    flushLocalCandidates(call)
                                }
                            }
                        },
                        onError = { error -> failCall(call, "Could not prepare the call handoff: $error") }
                    ),
                    MediaConstraints()
                ) ?: failCall(call, "WebRTC could not create the call handoff offer.")
            } catch (error: RuntimeException) {
                failCall(call, "Could not start the call handoff.", error)
            }
        }
    }

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val settingsScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val callSettingsRepository = AICallHandlingSettingsRepository(appContext)
    private var factory: PeerConnectionFactory? = null
    private var audioDeviceModule: JavaAudioDeviceModule? = null
    private var currentCall: ActiveCall? = null
    private var pendingIncomingCallId: String? = null
    private val earlyIncomingCandidates = HashMap<String, ArrayList<IceCandidate>>()
    private val closed = AtomicBoolean(false)

    override fun onIncomingConnection(connection: UnisVoipConnection, offerSdp: String) {
        if (pendingIncomingCallId != connection.callId) {
            earlyIncomingCandidates.remove(connection.callId)
            signaling()?.reject(connection.callId)
            connection.markDisconnected("This UNIS call is no longer available.")
            return
        }
        pendingIncomingCallId = null
        if (closed.get()) {
            earlyIncomingCandidates.remove(connection.callId)
            connection.markDisconnected("UNIS VoIP is shutting down.", android.telecom.DisconnectCause.ERROR)
            return
        }
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.TIRAMISU) {
            earlyIncomingCandidates.remove(connection.callId)
            signaling()?.reject(connection.callId)
            connection.markDisconnected(
                "On-device UNIS call answering requires Android 13 or later.",
                android.telecom.DisconnectCause.ERROR
            )
            listener.onFailure("On-device UNIS call answering requires Android 13 or later.")
            return
        }
        if (currentCall != null) {
            earlyIncomingCandidates.remove(connection.callId)
            signaling()?.reject(connection.callId)
            connection.markDisconnected("This UNIS device is already on a call.")
            return
        }
        val call = ActiveCall(connection, assistantEndpoint = true)
        earlyIncomingCandidates.remove(connection.callId)?.let(call.pendingRemoteCandidates::addAll)
        currentCall = call
        listener.onIncomingCall(connection)
        listener.onCallState("Incoming UNIS call")
        try {
            val remote = SessionDescription(SessionDescription.Type.OFFER, offerSdp)
            createPeerConnection(call, remote)
            loadIncomingSettingsAndApplyAnswerPolicy(call)
        } catch (error: RuntimeException) {
            failCall(call, "Could not prepare the incoming UNIS call.", error)
        }
    }

    private fun prepareHumanAudioTrack(call: ActiveCall) {
        val peerConnection = call.peerConnection ?: throw IllegalStateException("UNIS call is not ready.")
        val source = factory?.createAudioSource(MediaConstraints())
            ?: throw IllegalStateException("WebRTC could not prepare the owner microphone.")
        val track = factory?.createAudioTrack("unis-owner-microphone", source)
            ?: run {
                source.dispose()
                throw IllegalStateException("WebRTC could not prepare the owner microphone track.")
            }
        track.setEnabled(false)
        val sender = peerConnection.addTrack(track, listOf("unis-call-audio"))
        if (sender == null) {
            track.dispose()
            source.dispose()
            throw IllegalStateException("WebRTC could not prepare owner audio for the call handoff.")
        }
        call.audioSource = source
        call.localAudioTrack = track
    }

    override fun onOutgoingConnection(connection: UnisVoipConnection) {
        if (closed.get()) {
            connection.markDisconnected("UNIS VoIP is shutting down.", android.telecom.DisconnectCause.ERROR)
            return
        }
        if (appContext.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            connection.markDisconnected("Allow microphone access to place UNIS calls.", android.telecom.DisconnectCause.ERROR)
            listener.onFailure("Allow microphone access to place UNIS calls.")
            return
        }
        if (currentCall != null) {
            connection.markDisconnected("This UNIS device is already on a call.")
            listener.onFailure("Only one UNIS call can be active at a time.")
            return
        }
        val call = ActiveCall(connection, assistantEndpoint = false)
        currentCall = call
        if (!listener.onCallMediaState(true, usesMicrophone = true)) {
            failCall(call, "Android denied microphone access for the UNIS call.")
            return
        }
        listener.onCallState("Calling ${connection.peerId.take(8)}…")
        try {
            createPeerConnection(call, null)
            createDataChannel(call)
            addCallerAudioTrack(call)
            call.peerConnection?.createOffer(
                sdpObserver(
                    onCreate = { description ->
                        setLocalDescription(call, description) {
                            if (call.connection.callId.isNotEmpty()) return@setLocalDescription
                            if (signaling()?.invite(call.connection.peerId, description.description) != true) {
                                failCall(call, "Could not send the UNIS call invitation.")
                            }
                        }
                    },
                    onError = { error -> failCall(call, "Could not create a UNIS call offer: $error") }
                ),
                MediaConstraints()
            ) ?: failCall(call, "Could not create the UNIS call offer.")
        } catch (error: RuntimeException) {
            failCall(call, "Could not start the UNIS call.", error)
        }
    }

    override fun onAnswerRequested(connection: UnisVoipConnection) {
        val call = currentCall?.takeIf { it.connection === connection }
        if (call == null || !call.assistantEndpoint) {
            connection.markDisconnected("The incoming UNIS call is no longer available.")
            return
        }
        answerCall(call)
    }

    fun answerPendingIncomingCall() {
        mainHandler.post {
            currentCall?.takeIf { it.assistantEndpoint }?.let(::answerCall)
        }
    }

    fun declinePendingIncomingCall() {
        mainHandler.post {
            val call = currentCall?.takeIf { it.assistantEndpoint } ?: return@post
            signaling()?.reject(call.connection.callId)
            closeCall(
                call,
                "Call declined",
                android.telecom.DisconnectCause.REJECTED,
                notifyPeer = false
            )
        }
    }

    private fun answerCall(call: ActiveCall) {
        val connection = call.connection
        if (call.accepted) return
        if (signaling()?.accept(connection.callId) != true) {
            failCall(call, "Could not accept the UNIS call invitation.")
            return
        }
        call.acceptedAtNanos = System.nanoTime()
        call.accepted = true
        listener.onCallMediaState(true, usesMicrophone = false)
        connection.markActive()
        listener.onCallState("Local assistant answering UNIS call…")
        attachPendingIncomingAudioSession(call)
        createAnswerIfReady(call)
    }

    override fun onRejectRequested(connection: UnisVoipConnection) {
        val call = currentCall?.takeIf { it.connection === connection }
        if (call != null) {
            signaling()?.reject(connection.callId)
            closeCall(call, "Call declined", android.telecom.DisconnectCause.REJECTED, notifyPeer = false)
        } else {
            connection.markDisconnected("Call declined", android.telecom.DisconnectCause.REJECTED)
        }
    }

    override fun onDisconnectRequested(connection: UnisVoipConnection) {
        val call = currentCall?.takeIf { it.connection === connection }
        if (call != null) {
            closeCall(call, "Call ended", android.telecom.DisconnectCause.LOCAL, notifyPeer = true)
        }
    }

    fun onSignalingMessage(message: JSONObject) {
        mainHandler.post {
            if (!closed.get()) handleSignalingMessage(message)
        }
    }

    fun onSignalingDisconnected(message: String) {
        mainHandler.post {
            currentCall?.let {
                closeCall(it, "Signaling disconnected", android.telecom.DisconnectCause.ERROR, notifyPeer = false)
            }
            pendingIncomingCallId?.let(earlyIncomingCandidates::remove)
            pendingIncomingCallId = null
            listener.onCallState(message)
        }
    }

    fun placeCall(peerId: String) {
        mainHandler.post {
            if (closed.get()) {
                listener.onFailure("UNIS VoIP is not available.")
                return@post
            }
            if (currentCall != null) {
                listener.onFailure("Finish the current UNIS call before placing another.")
                return@post
            }
            if (!DEVICE_ID_PATTERN.matches(peerId) ||
                peerId == VoipDeviceIdentityStore.getOrCreate(appContext).deviceId
            ) {
                listener.onFailure("Enter a different valid UNIS device address.")
                return@post
            }
            try {
                UnisVoipTelecom.placeCall(appContext, peerId)
            } catch (error: SecurityException) {
                listener.onFailure("Android Telecom could not place the UNIS call.", error)
            } catch (error: IllegalArgumentException) {
                listener.onFailure("The UNIS device address is invalid.", error)
            }
        }
    }

    fun endCurrentCall() {
        mainHandler.post {
            currentCall?.let {
                closeCall(it, "Call ended", android.telecom.DisconnectCause.LOCAL, notifyPeer = true)
            }
        }
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        settingsScope.cancel()
        mainHandler.post {
            currentCall?.let {
                closeCall(it, "VoIP availability stopped", android.telecom.DisconnectCause.LOCAL, notifyPeer = true)
            }
            factory?.dispose()
            factory = null
            audioDeviceModule?.release()
            audioDeviceModule = null
        }
    }

    private fun handleSignalingMessage(message: JSONObject) {
        when (message.optString("type")) {
            "incoming" -> {
                val callId = message.optString("callId")
                val peerId = message.optString("peer")
                val offer = message.optJSONObject("offer")
                val sdp = offer?.optString("sdp").orEmpty()
                if (!CALL_ID_PATTERN.matches(callId) || !DEVICE_ID_PATTERN.matches(peerId) ||
                    offer?.optString("type") != "offer" || sdp.isBlank() || sdp.length > MAX_SDP_LENGTH
                ) {
                    listener.onFailure("The UNIS backend sent an invalid incoming call.")
                    if (CALL_ID_PATTERN.matches(callId)) signaling()?.reject(callId)
                    return
                }
                if (currentCall != null || pendingIncomingCallId != null) {
                    signaling()?.reject(callId)
                    return
                }
                pendingIncomingCallId = callId
                try {
                    UnisVoipTelecom.addIncomingCall(appContext, callId, peerId, sdp)
                } catch (error: SecurityException) {
                    pendingIncomingCallId = null
                    earlyIncomingCandidates.remove(callId)
                    signaling()?.reject(callId)
                    listener.onFailure("Android could not display the incoming UNIS call.", error)
                } catch (error: IllegalArgumentException) {
                    pendingIncomingCallId = null
                    earlyIncomingCandidates.remove(callId)
                    signaling()?.reject(callId)
                    listener.onFailure("The incoming UNIS call could not be opened.", error)
                }
            }
            "calling" -> {
                val call = currentCall ?: return
                val callId = message.optString("callId")
                if (!CALL_ID_PATTERN.matches(callId) || call.connection.incoming) return
                call.connection.updateCallId(callId)
                listener.onCallState("Calling ${call.connection.peerId.take(8)}…")
                flushLocalCandidates(call)
            }
            "accepted" -> listener.onCallState("UNIS call accepted; connecting…")
            "answer" -> {
                val call = currentCall ?: return
                if (!call.connection.incoming || message.optString("callId") != call.connection.callId) return
                val answer = message.optJSONObject("answer")
                val sdp = answer?.optString("sdp").orEmpty()
                if (answer?.optString("type") != "answer" || sdp.isBlank() || sdp.length > MAX_SDP_LENGTH) {
                    failCall(call, "The UNIS call answer was invalid.")
                    return
                }
                setRemoteDescription(call, SessionDescription(SessionDescription.Type.ANSWER, sdp))
            }
            "renegotiation_offer" -> handleRenegotiationOffer(message)
            "renegotiation_answer" -> handleRenegotiationAnswer(message)
            "candidate" -> {
                val callId = message.optString("callId")
                val call = currentCall
                if (call != null && callId != call.connection.callId) return
                if (call == null && callId != pendingIncomingCallId) return
                val candidate = message.optJSONObject("candidate") ?: return
                val candidateText = candidate.optString("candidate")
                val sdpMid = candidate.optString("sdpMid").takeUnless { it == "null" || it.isBlank() }
                val line = candidate.optInt("sdpMLineIndex", -1)
                if (candidateText.isBlank() || candidateText.length > MAX_CANDIDATE_LENGTH || line < 0 ||
                    (call?.pendingRemoteCandidates?.size
                        ?: earlyIncomingCandidates[callId]?.size
                        ?: 0) >= MAX_PENDING_CANDIDATES
                ) return
                val remote = IceCandidate(sdpMid, line, candidateText)
                if (call == null) {
                    earlyIncomingCandidates.getOrPut(callId) { ArrayList() }.add(remote)
                } else if (call.remoteDescriptionSet) {
                    addRemoteCandidate(call, remote)
                } else {
                    call.pendingRemoteCandidates += remote
                }
            }
            "ended" -> {
                val callId = message.optString("callId")
                val call = currentCall
                if (call == null) {
                    if (callId == pendingIncomingCallId) {
                        pendingIncomingCallId = null
                        earlyIncomingCandidates.remove(callId)
                    }
                    return
                }
                if (callId == call.connection.callId) {
                    closeCall(call, message.optString("reason").ifBlank { "Call ended" },
                        android.telecom.DisconnectCause.REMOTE, notifyPeer = false)
                }
            }
            "error" -> {
                val detail = message.optString("message").ifBlank { "UNIS call signaling failed." }
                val call = currentCall
                if (call != null) {
                    failCall(call, detail)
                } else {
                    pendingIncomingCallId?.let(earlyIncomingCandidates::remove)
                    pendingIncomingCallId = null
                    listener.onFailure(detail)
                }
            }
        }
    }

    private fun createPeerConnection(call: ActiveCall, remoteOffer: SessionDescription?) {
        val peerFactory = factory ?: initializeFactory().also { factory = it }
        val iceServers = call.iceServers.map {
            PeerConnection.IceServer.builder(it.url)
                .setUsername(it.username)
                .setPassword(it.credential)
                .createIceServer()
        }
        val configuration = PeerConnection.RTCConfiguration(iceServers).apply {
            iceTransportsType = PeerConnection.IceTransportsType.ALL
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
        }
        val peerConnection = peerFactory.createPeerConnection(configuration, peerObserver(call))
            ?: throw IllegalStateException("WebRTC could not create a peer connection.")
        call.peerConnection = peerConnection
        if (remoteOffer != null) setRemoteDescription(call, remoteOffer)
    }

    private fun initializeFactory(): PeerConnectionFactory {
        WebRtcRuntime.initialize(appContext)
        val aecSupported = JavaAudioDeviceModule.isBuiltInAcousticEchoCancelerSupported()
        val noiseSuppressorSupported = JavaAudioDeviceModule.isBuiltInNoiseSuppressorSupported()
        val module = JavaAudioDeviceModule.builder(appContext)
            .setAudioSource(android.media.MediaRecorder.AudioSource.VOICE_COMMUNICATION)
            .setUseHardwareAcousticEchoCanceler(aecSupported)
            .setUseHardwareNoiseSuppressor(noiseSuppressorSupported)
            .createAudioDeviceModule()
        return try {
            val peerFactory = PeerConnectionFactory.builder()
                .setAudioDeviceModule(module)
                .createPeerConnectionFactory()
                ?: throw IllegalStateException("WebRTC could not initialize the audio engine.")
            audioDeviceModule = module
            Log.i(
                TAG,
                "WebRTC VOICE_COMMUNICATION audio source configured; hardware AEC=$aecSupported NS=$noiseSuppressorSupported"
            )
            peerFactory
        } catch (error: RuntimeException) {
            module.release()
            throw error
        }
    }

    private fun createDataChannel(call: ActiveCall) {
        val channel = call.peerConnection?.createDataChannel("unis-call-audio", DataChannel.Init())
            ?: throw IllegalStateException("WebRTC could not create the UNIS call audio channel.")
        call.dataChannel = channel
        attachAudioSession(call, channel)
    }

    private fun addCallerAudioTrack(call: ActiveCall) {
        val peerConnection = call.peerConnection ?: throw IllegalStateException("UNIS call is not ready.")
        val source = factory?.createAudioSource(MediaConstraints())
            ?: throw IllegalStateException("WebRTC could not start the call microphone.")
        val track = factory?.createAudioTrack("unis-call-microphone", source)
            ?: throw IllegalStateException("WebRTC could not create the call microphone track.")
        track.setEnabled(true)
        peerConnection.addTransceiver(
            track,
            RtpTransceiver.RtpTransceiverInit(
                RtpTransceiver.RtpTransceiverDirection.SEND_ONLY,
                listOf("unis-call-audio")
            )
        ) ?: throw IllegalStateException("WebRTC could not send caller audio.")
        call.audioSource = source
        call.localAudioTrack = track
    }

    private fun peerObserver(call: ActiveCall) = object : PeerConnection.Observer {
        override fun onSignalingChange(state: PeerConnection.SignalingState) = Unit
        override fun onIceConnectionReceivingChange(receiving: Boolean) = Unit
        override fun onIceGatheringChange(state: PeerConnection.IceGatheringState) = Unit
        override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>) = Unit
        override fun onRenegotiationNeeded() = Unit
        override fun onAddStream(stream: org.webrtc.MediaStream) = Unit
        override fun onRemoveStream(stream: org.webrtc.MediaStream) = Unit

        override fun onIceCandidate(candidate: IceCandidate) {
            mainHandler.post {
                if (currentCall !== call || closed.get()) return@post
                if (call.connection.callId.isBlank() ||
                    (call.handoffNegotiating && !call.handoffOfferSignaled)
                ) {
                    if (call.pendingLocalCandidates.size < MAX_PENDING_CANDIDATES) {
                        call.pendingLocalCandidates += candidate
                    }
                } else {
                    sendLocalCandidate(call, candidate)
                }
            }
        }

        override fun onIceConnectionChange(state: PeerConnection.IceConnectionState) {
            mainHandler.post {
                if (currentCall !== call) return@post
                when (state) {
                    PeerConnection.IceConnectionState.CONNECTED,
                    PeerConnection.IceConnectionState.COMPLETED -> {
                        call.connection.markActive()
                        listener.onCallState("UNIS call connected")
                    }
                    PeerConnection.IceConnectionState.FAILED -> failCall(call, "The UNIS call could not connect.")
                    PeerConnection.IceConnectionState.DISCONNECTED -> listener.onCallState("UNIS call reconnecting…")
                    else -> Unit
                }
            }
        }

        override fun onDataChannel(channel: DataChannel) {
            mainHandler.post {
                if (currentCall !== call) {
                    channel.dispose()
                    return@post
                }
                if (call.assistantEndpoint) {
                    call.pendingDataChannel?.dispose()
                    call.pendingDataChannel = channel
                    attachPendingIncomingAudioSession(call)
                } else {
                    attachAudioSession(call, channel)
                }
            }
        }

        override fun onAddTrack(receiver: org.webrtc.RtpReceiver, streams: Array<out org.webrtc.MediaStream>) {
            attachRemoteAudio(call, receiver.track())
        }

        override fun onTrack(transceiver: RtpTransceiver) {
            attachRemoteAudio(call, transceiver.receiver.track())
        }
    }

    private fun attachRemoteAudio(call: ActiveCall, mediaTrack: MediaStreamTrack?) {
        val track = mediaTrack as? AudioTrack ?: return
        mainHandler.post {
            if (currentCall !== call || call.remoteAudioTrack === track) return@post
            call.remoteAudioTrack?.let { previous ->
                call.audioSession?.let(previous::removeSink)
            }
            if (call.assistantEndpoint) track.setVolume(0.0)
            call.remoteAudioTrack = track
            call.audioSession?.let(track::addSink)
        }
    }

    private fun attachAudioSession(call: ActiveCall, channel: DataChannel) {
        if (call.audioSession != null) {
            channel.dispose()
            return
        }
        call.dataChannel = channel
        try {
            val session = VoipCallAudioSession(
                appContext,
                channel,
                call.assistantEndpoint,
                call.aiSettings.languageTag,
                call.connection.peerId,
                call.aiSettings.enabled && call.aiSettings.shouldHandle(call.connection.peerId),
                call.aiSettings.detectCallerLanguage,
                call.aiSettings.assistantName,
                call.aiSettings.ownerName,
                call.aiSettings.shareOwnerNameWithCaller,
                call.aiSettings.discloseAiAssistance,
                call.aiSettings.batterySaver,
                call.aiSettings.audioQualityProfile,
                call.aiSettings.performanceDiagnostics,
                call.acceptedAtNanos,
                object : VoipCallAudioSession.Listener {
                    override fun onFailure(message: String, error: Throwable?) {
                        mainHandler.post {
                            if (currentCall === call) failCall(call, message, error)
                        }
                    }

                    override fun onInterviewCompleted(entry: AICallHistoryEntry) {
                        mainHandler.post {
                            if (currentCall !== call || call.handedOffToOwner) return@post
                            call.handoffEntry = entry
                            call.handoffAvailable = call.aiSettings.enabled &&
                                call.aiSettings.consentAccepted &&
                                call.aiSettings.shouldHandle(call.connection.peerId)
                            if (!call.handoffAvailable) return@post
                            val displayName = "${entry.callerName} • ${entry.purpose.name}"
                            call.connection.updateCallerDisplayName(displayName)
                            listener.onAiInterviewCompleted(entry)
                        }
                    }
                }
            )
            call.audioSession = session
            call.remoteAudioTrack?.addSink(session)
            if (call.assistantEndpoint) session.speakGreeting()
        } catch (error: RuntimeException) {
            channel.dispose()
            failCall(call, "Could not start local UNIS call audio.", error)
        }
    }

    private fun attachPendingIncomingAudioSession(call: ActiveCall) {
        if (!call.accepted || !call.settingsLoaded || call.audioSession != null) return
        val channel = call.pendingDataChannel ?: return
        call.pendingDataChannel = null
        attachAudioSession(call, channel)
    }

    private fun loadIncomingSettingsAndApplyAnswerPolicy(call: ActiveCall) {
        settingsScope.launch {
            val settings = try {
                callSettingsRepository.read()
            } catch (error: Exception) {
                Log.e(TAG, "Could not load local AI call settings", error)
                mainHandler.post {
                    if (currentCall === call) listener.onFailure(
                        "Could not load local AI call settings; using the existing call-answer setting.",
                        error
                    )
                }
                AICallHandlingSettings(
                    languageTag = AICallHandlingSettingsRepository.normalizeLanguage(
                        appContext.getSharedPreferences("unis_prefs", Context.MODE_PRIVATE)
                            .getString("language", Locale.getDefault().toLanguageTag()).orEmpty(),
                        appContext
                    )
                )
            }
            mainHandler.post {
                if (closed.get() || currentCall !== call) return@post
                call.aiSettings = settings
                call.settingsLoaded = true
                attachPendingIncomingAudioSession(call)
                val shouldAnswer = AICallHandlingPolicy.shouldAutoAnswer(
                    settings,
                    call.connection.peerId,
                    VoipAvailabilityService.isAutoAnswerEnabled(appContext)
                )
                if (shouldAnswer) {
                    onAnswerRequested(call.connection)
                } else {
                    listener.onCallState(
                        if (settings.enabled) {
                            "Incoming UNIS call — excluded by local AI call rules; waiting for your answer"
                        } else {
                            "Incoming UNIS call — waiting for your answer"
                        }
                    )
                }
            }
        }
    }

    private fun setRemoteDescription(call: ActiveCall, description: SessionDescription) {
        setRemoteDescription(call, description) {
            createAnswerIfReady(call)
        }
    }

    private fun setRemoteDescription(
        call: ActiveCall,
        description: SessionDescription,
        onRemoteDescriptionSet: () -> Unit
    ) {
        val peerConnection = call.peerConnection ?: return
        call.remoteDescriptionSet = false
        peerConnection.setRemoteDescription(
            sdpObserver(
                onSet = {
                    call.remoteDescriptionSet = true
                    val pending = call.pendingRemoteCandidates.toList()
                    call.pendingRemoteCandidates.clear()
                    pending.forEach { addRemoteCandidate(call, it) }
                    onRemoteDescriptionSet()
                },
                onError = { error -> failCall(call, "Could not apply the UNIS call description: $error") }
            ),
            description
        )
    }

    private fun createAnswerIfReady(call: ActiveCall) {
        if (!call.assistantEndpoint || !call.accepted || !call.remoteDescriptionSet) return
        val peerConnection = call.peerConnection ?: return
        peerConnection.createAnswer(
            sdpObserver(
                onCreate = { description ->
                    setLocalDescription(call, description) {
                        if (signaling()?.answer(call.connection.callId, description.description) != true) {
                            failCall(call, "Could not send the UNIS call answer.")
                        }
                    }
                },
                onError = { error -> failCall(call, "Could not create a UNIS call answer: $error") }
            ),
            MediaConstraints()
        )
    }

    private fun setLocalDescription(
        call: ActiveCall,
        description: SessionDescription,
        onReady: () -> Unit
    ) {
        call.peerConnection?.setLocalDescription(
            sdpObserver(
                onSet = onReady,
                onError = { error -> failCall(call, "Could not prepare the UNIS call media: $error") }
            ),
            description
        ) ?: failCall(call, "The UNIS call connection is no longer available.")
    }

    private fun addRemoteCandidate(call: ActiveCall, candidate: IceCandidate) {
        if (call.peerConnection?.addIceCandidate(candidate) != true) {
            Log.w(TAG, "WebRTC rejected a remote ICE candidate")
        }
    }

    private fun flushLocalCandidates(call: ActiveCall) {
        val pending = call.pendingLocalCandidates.toList()
        call.pendingLocalCandidates.clear()
        pending.forEach { sendLocalCandidate(call, it) }
    }

    private fun sendLocalCandidate(call: ActiveCall, candidate: IceCandidate) {
        val sent = signaling()?.addCandidate(
            call.connection.callId,
            candidate.sdp,
            candidate.sdpMid,
            candidate.sdpMLineIndex
        ) == true
        if (!sent) Log.w(TAG, "Could not send a local UNIS call ICE candidate")
    }

    private fun failCall(call: ActiveCall, message: String, error: Throwable? = null) {
        if (currentCall !== call) return
        if (error != null) Log.e(TAG, message, error)
        listener.onFailure(message, error)
        closeCall(call, message, android.telecom.DisconnectCause.ERROR, notifyPeer = true)
    }

    private fun closeCall(
        call: ActiveCall,
        reason: String,
        disconnectCause: Int,
        notifyPeer: Boolean
    ) {
        if (currentCall !== call) return
        currentCall = null
        if (pendingIncomingCallId == call.connection.callId) {
            pendingIncomingCallId = null
            earlyIncomingCandidates.remove(call.connection.callId)
        }
        listener.onCallMediaState(false, usesMicrophone = false)
        if (notifyPeer && call.connection.callId.isNotBlank()) signaling()?.end(call.connection.callId)
        call.audioSession?.close()
        call.remoteAudioTrack?.let { track -> call.audioSession?.let(track::removeSink) }
        call.pendingDataChannel?.dispose()
        call.dataChannel?.dispose()
        call.localAudioTrack?.dispose()
        call.audioSource?.dispose()
        call.peerConnection?.close()
        call.peerConnection?.dispose()
        call.connection.markDisconnected(reason, disconnectCause)
        listener.onCallState(reason)
    }

    private fun sdpObserver(
        onCreate: (SessionDescription) -> Unit = {},
        onSet: () -> Unit = {},
        onError: (String) -> Unit
    ) = object : SdpObserver {
        override fun onCreateSuccess(description: SessionDescription) = mainHandler.post {
            if (!closed.get()) onCreate(description)
        }.let { }

        override fun onSetSuccess() = mainHandler.post {
            if (!closed.get()) onSet()
        }.let { }

        override fun onCreateFailure(error: String) = mainHandler.post {
            if (!closed.get()) onError(error)
        }.let { }

        override fun onSetFailure(error: String) = mainHandler.post {
            if (!closed.get()) onError(error)
        }.let { }
    }

    private inner class ActiveCall(
        val connection: UnisVoipConnection,
        val assistantEndpoint: Boolean
    ) {
        @Volatile
        var aiSettings = AICallHandlingSettings(
            languageTag = AICallHandlingSettingsRepository.normalizeLanguage(
                appContext.getSharedPreferences("unis_prefs", Context.MODE_PRIVATE)
                    .getString("language", Locale.getDefault().toLanguageTag()).orEmpty(),
                appContext
            )
        )
        val iceServers = registeredIceServers
        var peerConnection: PeerConnection? = null
        var dataChannel: DataChannel? = null
        var audioSession: VoipCallAudioSession? = null
        var pendingDataChannel: DataChannel? = null
        var localAudioTrack: AudioTrack? = null
        var audioSource: org.webrtc.AudioSource? = null
        var remoteAudioTrack: AudioTrack? = null
        var remoteDescriptionSet = false
        var accepted = false
        var acceptedAtNanos = 0L
        var handoffAvailable = false
        var handoffNegotiating = false
        var handoffOfferSignaled = false
        var handedOffToOwner = false
        var handoffEntry: AICallHistoryEntry? = null
        var settingsLoaded = !connection.incoming
        val pendingLocalCandidates = ArrayList<IceCandidate>()
        val pendingRemoteCandidates = ArrayList<IceCandidate>()
    }

    private var registeredIceServers: List<VoipIceServer> = emptyList()

    fun setIceServers(servers: List<VoipIceServer>) {
        mainHandler.post { registeredIceServers = servers.toList() }
    }

    companion object {
        private const val TAG = "UNIS-VoIP-Call"
        private const val MAX_SDP_LENGTH = 12 * 1024
        private const val MAX_CANDIDATE_LENGTH = 4 * 1024
        private const val MAX_PENDING_CANDIDATES = 64
        private val CALL_ID_PATTERN = Regex("^[0-9a-f-]{36}$", RegexOption.IGNORE_CASE)
        private val DEVICE_ID_PATTERN = Regex("^[a-f0-9]{32}$")
    }
}

private object WebRtcRuntime {
    private var initialized = false

    @Synchronized
    fun initialize(context: Context) {
        if (initialized) return
        PeerConnectionFactory.initialize(
            PeerConnectionFactory.InitializationOptions.builder(context)
                .setEnableInternalTracer(false)
                .createInitializationOptions()
        )
        initialized = true
    }
}

package com.unis.assistant

object SmartSwitchPolicy {
    enum class State {
        CHECKING,
        LOCAL,
        LOCAL_FALLBACK,
        SERVER_CONNECTED,
        ONLINE
    }

    @JvmStatic
    fun resolveState(
        configured: Boolean,
        checking: Boolean,
        online: Boolean,
        backendReachable: Boolean = false
    ): State = when {
        !configured -> State.LOCAL
        checking -> State.CHECKING
        online -> State.ONLINE
        backendReachable -> State.SERVER_CONNECTED
        else -> State.LOCAL_FALLBACK
    }

    @JvmStatic
    fun shouldUseOnDeviceRecognition(onDeviceAvailable: Boolean, online: Boolean): Boolean =
        onDeviceAvailable && !online

    @JvmStatic
    fun canAttemptBackendRequest(
        backendConfigured: Boolean,
        onlineReady: Boolean,
        internetValidated: Boolean,
        localLanBackend: Boolean = false
    ): Boolean = backendConfigured && (onlineReady || internetValidated || localLanBackend)

    @JvmStatic
    fun isSelectedProviderReady(providerConfigured: Boolean?, onlineAvailable: Boolean?): Boolean =
        providerConfigured ?: onlineAvailable ?: false

    @JvmStatic
    fun hasLostOnlineSignal(wasOnline: Boolean, isOnline: Boolean): Boolean =
        wasOnline && !isOnline
}
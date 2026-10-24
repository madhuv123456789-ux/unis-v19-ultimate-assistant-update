package com.unis.assistant

object WebSearchPolicy {
    @JvmStatic
    fun shouldEnableSearch(requested: Boolean, liveMode: Boolean, enabled: Boolean): Boolean =
        enabled && (requested || liveMode)
}

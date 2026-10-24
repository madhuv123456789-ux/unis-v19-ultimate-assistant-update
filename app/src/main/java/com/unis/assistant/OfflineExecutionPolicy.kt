package com.unis.assistant

import android.content.SharedPreferences

object OfflineExecutionPolicy {
    @JvmStatic
    fun isEnabled(preferences: SharedPreferences?): Boolean =
        preferences?.getBoolean("smart_switch_online", false)?.not() ?: true
}
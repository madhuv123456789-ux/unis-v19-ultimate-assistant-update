package com.unis.assistant

import android.app.role.RoleManager
import android.content.Context
import android.os.Build
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first

private val Context.callScreeningDataStore by preferencesDataStore(
    name = "call_screening_settings"
)

data class CallScreeningSettings(
    val enabled: Boolean = false,
    val languageTag: String = "en-US",
    val allowList: Set<String> = emptySet(),
    val blockList: Set<String> = emptySet(),
    val lastStatus: String = "Not checked yet."
)

class CallScreeningSettingsRepository(context: Context) {
    private val appContext = context.applicationContext

    suspend fun read(): CallScreeningSettings {
        val values = appContext.callScreeningDataStore.data.first()
        return CallScreeningSettings(
            enabled = values[ENABLED] ?: false,
            languageTag = values[LANGUAGE_TAG] ?: "en-US",
            allowList = decodeNumbers(values[ALLOW_LIST]),
            blockList = decodeNumbers(values[BLOCK_LIST]),
            lastStatus = values[LAST_STATUS] ?: "Not checked yet."
        )
    }

    suspend fun setEnabled(enabled: Boolean) {
        appContext.callScreeningDataStore.edit { it[ENABLED] = enabled }
    }

    suspend fun setLanguageTag(languageTag: String) {
        val supported = normalizeCallScreeningLanguage(languageTag)
        appContext.callScreeningDataStore.edit { it[LANGUAGE_TAG] = supported }
    }

    suspend fun setAllowList(numbers: Set<String>) {
        appContext.callScreeningDataStore.edit {
            it[ALLOW_LIST] = encodeNumbers(numbers)
        }
    }

    suspend fun setBlockList(numbers: Set<String>) {
        appContext.callScreeningDataStore.edit {
            it[BLOCK_LIST] = encodeNumbers(numbers)
        }
    }

    suspend fun setLastStatus(status: String) {
        appContext.callScreeningDataStore.edit {
            it[LAST_STATUS] = status.take(MAX_STATUS_LENGTH)
        }
    }

    companion object {
        private val ENABLED = booleanPreferencesKey("enabled")
        private val LANGUAGE_TAG = stringPreferencesKey("language_tag")
        private val ALLOW_LIST = stringPreferencesKey("allow_list")
        private val BLOCK_LIST = stringPreferencesKey("block_list")
        private val LAST_STATUS = stringPreferencesKey("last_status")

        val SUPPORTED_LANGUAGES = listOf("en-US", "hi-IN", "te-IN", "ta-IN")
        private const val MAX_STATUS_LENGTH = 240

        fun isScreeningRoleHeld(context: Context): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
            val roleManager = context.getSystemService(RoleManager::class.java) ?: return false
            return roleManager.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING) &&
                roleManager.isRoleHeld(RoleManager.ROLE_CALL_SCREENING)
        }

        private fun decodeNumbers(value: String?): Set<String> =
            value.orEmpty()
                .lineSequence()
                .map(String::trim)
                .filter(String::isNotEmpty)
                .toSet()

        private fun encodeNumbers(numbers: Set<String>): String =
            numbers.map(String::trim)
                .filter(String::isNotEmpty)
                .distinct()
                .joinToString("\n")
    }
}

internal fun normalizeCallScreeningLanguage(languageTag: String): String =
    CallScreeningSettingsRepository.SUPPORTED_LANGUAGES
        .firstOrNull { it == languageTag }
        ?: "en-US"

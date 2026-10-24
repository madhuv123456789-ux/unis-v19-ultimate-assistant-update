package com.unis.assistant

import android.content.Context
import android.util.Log
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

private val Context.aiCallHandlingDataStore by preferencesDataStore(name = "ai_call_handling")

enum class AICallHandlingRule {
    ALL_CALLS,
    UNKNOWN_CALLERS,
    SELECTED_CALLERS
}

internal object AICallHandlingPolicy {
    fun shouldAutoAnswer(
        settings: AICallHandlingSettings,
        peerId: String,
        legacyAutoAnswerEnabled: Boolean
    ): Boolean =
        if (settings.enabled && settings.consentAccepted) settings.shouldHandle(peerId)
        else if (settings.enabled) false
        else legacyAutoAnswerEnabled
}

data class AICallHandlingSettings(
    val enabled: Boolean = false,
    val rule: AICallHandlingRule = AICallHandlingRule.UNKNOWN_CALLERS,
    val languageTag: String = "en-US",
    val detectCallerLanguage: Boolean = true,
    val assistantName: String = "UNIS",
    val ownerName: String = "",
    val shareOwnerNameWithCaller: Boolean = false,
    val discloseAiAssistance: Boolean = false,
    val consentAccepted: Boolean = false,
    val batterySaver: Boolean = false,
    val audioQualityProfile: AICallQualityProfile = AICallQualityProfile.BALANCED,
    val performanceDiagnostics: Boolean = false,
    val trustedPeerIds: Set<String> = emptySet(),
    val emergencyPeerIds: Set<String> = emptySet()
) {
    fun shouldHandle(peerId: String): Boolean {
        val normalizedPeerId = peerId.lowercase(Locale.ROOT)
        if (emergencyPeerIds.any { it.equals(normalizedPeerId, ignoreCase = true) }) return false
        return when (rule) {
            AICallHandlingRule.ALL_CALLS -> true
            AICallHandlingRule.UNKNOWN_CALLERS ->
                trustedPeerIds.none { it.equals(normalizedPeerId, ignoreCase = true) }
            AICallHandlingRule.SELECTED_CALLERS ->
                trustedPeerIds.any { it.equals(normalizedPeerId, ignoreCase = true) }
        }
    }
}

data class AICallHistoryEntry(
    val peerId: String,
    val callerName: String,
    val timestamp: Long,
    val purpose: CallerIntentClassifier.Purpose,
    val transcript: String,
    val ownerAction: String
)

class AICallHandlingSettingsRepository(context: Context) {
    private val appContext = context.applicationContext

    suspend fun read(): AICallHandlingSettings {
        val values = appContext.aiCallHandlingDataStore.data.first()
        return decodeSettings(values)
    }

    fun observe() = appContext.aiCallHandlingDataStore.data.map(::decodeSettings)

    private fun decodeSettings(values: androidx.datastore.preferences.core.Preferences): AICallHandlingSettings =
        AICallHandlingSettings(
            enabled = values[ENABLED] == "true" &&
                values[CONSENT_VERSION] == CURRENT_CONSENT_VERSION,
            rule = AICallHandlingRule.entries.firstOrNull { it.name == values[RULE] }
                ?: AICallHandlingRule.UNKNOWN_CALLERS,
            languageTag = normalizeLanguage(values[LANGUAGE_TAG].orEmpty(), appContext),
            detectCallerLanguage = values[DETECT_CALLER_LANGUAGE] != "false",
            assistantName = values[ASSISTANT_NAME]?.takeIf(String::isNotBlank) ?: defaultAssistantName(appContext),
            ownerName = values[OWNER_NAME]?.takeIf(String::isNotBlank) ?: defaultOwnerName(appContext),
            shareOwnerNameWithCaller = values[SHARE_OWNER_NAME] == "true",
            discloseAiAssistance = values[DISCLOSE_AI_ASSISTANCE] == "true",
            consentAccepted = values[CONSENT_VERSION] == CURRENT_CONSENT_VERSION,
            batterySaver = values[BATTERY_SAVER] == "true",
            audioQualityProfile = AICallQualityProfile.entries.firstOrNull {
                it.name == values[AUDIO_QUALITY_PROFILE]
            } ?: AICallQualityProfile.BALANCED,
            performanceDiagnostics = values[PERFORMANCE_DIAGNOSTICS] == "true",
            trustedPeerIds = decodePeerIds(values[TRUSTED_PEERS]),
            emergencyPeerIds = decodePeerIds(values[EMERGENCY_PEERS])
        )

    suspend fun save(settings: AICallHandlingSettings) {
        appContext.aiCallHandlingDataStore.edit { values ->
            values[ENABLED] = (settings.enabled && settings.consentAccepted).toString()
            values[RULE] = settings.rule.name
            values[LANGUAGE_TAG] = normalizeLanguage(settings.languageTag, appContext)
            values[DETECT_CALLER_LANGUAGE] = settings.detectCallerLanguage.toString()
            values[ASSISTANT_NAME] = cleanDisplayName(settings.assistantName, defaultAssistantName(appContext))
            values[OWNER_NAME] = cleanDisplayName(settings.ownerName, "")
            values[SHARE_OWNER_NAME] = settings.shareOwnerNameWithCaller.toString()
            values[DISCLOSE_AI_ASSISTANCE] = settings.discloseAiAssistance.toString()
            if (settings.consentAccepted) {
                values[CONSENT_VERSION] = CURRENT_CONSENT_VERSION
            } else {
                values.remove(CONSENT_VERSION)
            }
            values[BATTERY_SAVER] = settings.batterySaver.toString()
            values[AUDIO_QUALITY_PROFILE] = settings.audioQualityProfile.name
            values[PERFORMANCE_DIAGNOSTICS] = settings.performanceDiagnostics.toString()
            values[TRUSTED_PEERS] = encodePeerIds(settings.trustedPeerIds)
            values[EMERGENCY_PEERS] = encodePeerIds(settings.emergencyPeerIds)
        }
    }

    suspend fun record(entry: AICallHistoryEntry) {
        appContext.aiCallHandlingDataStore.edit { values ->
            val records = runCatching { JSONArray(values[HISTORY].orEmpty()) }
                .getOrElse { error ->
                    Log.e(TAG, "Could not parse local AI call history; starting a new history list", error)
                    JSONArray()
                }
            val updated = JSONArray().put(entry.toJson())
            for (index in 0 until minOf(records.length(), MAX_HISTORY_ENTRIES - 1)) {
                updated.put(records.getJSONObject(index))
            }
            values[HISTORY] = updated.toString()
        }
    }

    suspend fun history(): List<AICallHistoryEntry> {
        val raw = appContext.aiCallHandlingDataStore.data.first()[HISTORY].orEmpty()
        val records = runCatching { JSONArray(raw) }.getOrElse { error ->
            Log.e(TAG, "Could not read local AI call history", error)
            return emptyList()
        }
        return buildList {
            for (index in 0 until records.length()) {
                val item = records.optJSONObject(index) ?: continue
                val purpose = CallerIntentClassifier.Purpose.entries.firstOrNull {
                    it.name == item.optString("purpose")
                } ?: CallerIntentClassifier.Purpose.OTHER
                add(
                    AICallHistoryEntry(
                        peerId = item.optString("peerId"),
                        callerName = item.optString("callerName"),
                        timestamp = item.optLong("timestamp"),
                        purpose = purpose,
                        transcript = item.optString("transcript"),
                        ownerAction = item.optString("ownerAction")
                    )
                )
            }
        }
    }

    suspend fun clearHistory() {
        appContext.aiCallHandlingDataStore.edit { it.remove(HISTORY) }
    }

    suspend fun isSetupComplete(): Boolean =
        appContext.aiCallHandlingDataStore.data.first()[SETUP_COMPLETE] == "true"

    suspend fun setSetupComplete(complete: Boolean) {
        appContext.aiCallHandlingDataStore.edit { it[SETUP_COMPLETE] = complete.toString() }
    }

    private fun AICallHistoryEntry.toJson() = JSONObject()
        .put("peerId", peerId)
        .put("callerName", callerName)
        .put("timestamp", timestamp)
        .put("purpose", purpose.name)
        .put("transcript", transcript.take(MAX_TRANSCRIPT_LENGTH))
        .put("ownerAction", ownerAction)

    companion object {
        val SUPPORTED_LANGUAGES = AICallLanguageRegistry.tags
        private val ENABLED = stringPreferencesKey("enabled")
        private val RULE = stringPreferencesKey("rule")
        private val LANGUAGE_TAG = stringPreferencesKey("language_tag")
        private val DETECT_CALLER_LANGUAGE = stringPreferencesKey("detect_caller_language")
        private val ASSISTANT_NAME = stringPreferencesKey("assistant_name")
        private val OWNER_NAME = stringPreferencesKey("owner_name")
        private val SHARE_OWNER_NAME = stringPreferencesKey("share_owner_name")
        private val DISCLOSE_AI_ASSISTANCE = stringPreferencesKey("disclose_ai_assistance")
        private val CONSENT_VERSION = stringPreferencesKey("ai_call_consent_version")
        private val BATTERY_SAVER = stringPreferencesKey("battery_saver")
        private val AUDIO_QUALITY_PROFILE = stringPreferencesKey("audio_quality_profile")
        private val PERFORMANCE_DIAGNOSTICS = stringPreferencesKey("performance_diagnostics")
        private val TRUSTED_PEERS = stringPreferencesKey("trusted_peers")
        private val EMERGENCY_PEERS = stringPreferencesKey("emergency_peers")
        private val HISTORY = stringPreferencesKey("history")
        private val SETUP_COMPLETE = stringPreferencesKey("setup_complete")
        private const val MAX_HISTORY_ENTRIES = 50
        private const val MAX_TRANSCRIPT_LENGTH = 1_200
        private const val TAG = "UNIS-AICallHandling"
        private const val CURRENT_CONSENT_VERSION = "1"

        fun normalizeLanguage(languageTag: String, context: Context): String {
            val chosen = languageTag.takeIf { it in SUPPORTED_LANGUAGES }
                ?: context.getSharedPreferences("unis_prefs", Context.MODE_PRIVATE)
                    .getString("language", "en-US")
                    ?.takeIf { it in SUPPORTED_LANGUAGES }
                ?: Locale.getDefault().toLanguageTag()
            return AICallLanguageRegistry.normalize(chosen) ?: "en-US"
        }

        fun defaultAssistantName(context: Context): String =
            context.getSharedPreferences("unis_prefs", Context.MODE_PRIVATE)
                .getString("assistant_display_name", "UNIS")
                ?.trim()
                ?.takeIf(String::isNotEmpty)
                ?: "UNIS"

        fun defaultOwnerName(context: Context): String =
            context.getSharedPreferences("unis_prefs", Context.MODE_PRIVATE)
                .getString("owner_name", "")
                ?.trim()
                .orEmpty()

        private fun cleanDisplayName(value: String, fallback: String): String =
            value.trim().replace(Regex("\\s+"), " ").take(30).ifBlank { fallback }

        private fun decodePeerIds(value: String?): Set<String> =
            value.orEmpty().lineSequence()
                .map(String::trim)
                .filter { PEER_ID_PATTERN.matches(it) }
                .toSet()

        private fun encodePeerIds(values: Set<String>): String =
            values.map(String::trim)
                .filter(PEER_ID_PATTERN::matches)
                .distinct()
                .joinToString("\n")

        private val PEER_ID_PATTERN = Regex("^[a-f0-9]{32}$", RegexOption.IGNORE_CASE)
    }
}

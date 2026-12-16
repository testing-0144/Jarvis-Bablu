package com.example.data.local

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.AssistantMode
import com.example.model.LanguagePref
import com.example.model.LauncherAliasPreset
import com.example.model.LocationMode
import com.example.model.OrbColorOption
import com.example.model.ProviderType
import com.example.model.SpeakerRole
import com.example.model.ToolName
import com.example.model.ToolPermissionMode
import com.example.model.TtsEngine
import com.example.model.VoicePersona
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.assistantPrefsStore: DataStore<Preferences> by preferencesDataStore(name = "bablu_assistant_prefs")

data class AssistantPreferences(
    val firstRunCompleted: Boolean = false,
    val assistantName: String = "Bablu",
    val ownerName: String = "Boss",
    val wakeWordEnabled: Boolean = false,
    val wakeWordPhrase: String = "Hey Bablu",
    val orbColor: OrbColorOption = OrbColorOption.CYAN,
    val launcherAlias: LauncherAliasPreset = LauncherAliasPreset.BABLU,
    val activeMode: AssistantMode = AssistantMode.FRIENDLY,
    val speakerRole: SpeakerRole = SpeakerRole.OWNER,
    val speakerName: String = "Boss",
    val locationMode: LocationMode = LocationMode.HOME,
    val languagePref: LanguagePref = LanguagePref.AUTO,
    val activeProvider: ProviderType = ProviderType.GEMINI,
    val fallbackProvider: ProviderType = ProviderType.OPENAI,
    val geminiModel: String = ProviderType.GEMINI.defaultModel,
    val openAiModel: String = ProviderType.OPENAI.defaultModel,
    val claudeModel: String = ProviderType.CLAUDE.defaultModel,
    val customModel: String = ProviderType.CUSTOM.defaultModel,
    val ttsEngine: TtsEngine = TtsEngine.AUTO_REALISTIC,
    val voicePersona: VoicePersona = VoicePersona.AOEDE,
    val ttsRate: Float = 1.0f,
    val realtimeVoiceStreaming: Boolean = true,
    val monthlyTokenLimit: Long = 500_000L,
    val autoOfflineAtLimit: Boolean = true,
    val killSwitchActive: Boolean = false,
    val darkTheme: Boolean = true,
    val frankModeUnlocked: Boolean = false,
    val alerted70: Boolean = false,
    val alerted90: Boolean = false,
    val alerted100: Boolean = false,
    val lastResetMonthKey: String = "",
    val briefingEnabled: Boolean = true,
    val briefingHour: Int = 7,
    val briefingMinute: Int = 30,
    val safFolderUri: String = "",
    val whatsappAutoSend: Boolean = false,
    val offlineSttPreferred: Boolean = false,
    val toolPermissions: Map<ToolName, ToolPermissionMode> = ToolName.entries.associateWith { it.defaultPermission }
)

class AssistantNameStore(private val context: Context) {

    companion object {
        private val FIRST_RUN_DONE = booleanPreferencesKey("first_run_done")
        private val ASSISTANT_NAME = stringPreferencesKey("assistant_name")
        private val OWNER_NAME = stringPreferencesKey("owner_name")
        private val WAKE_WORD_ENABLED = booleanPreferencesKey("wake_word_enabled")
        private val WAKE_WORD_PHRASE = stringPreferencesKey("wake_word_phrase")
        private val ORB_COLOR = stringPreferencesKey("orb_color")
        private val LAUNCHER_ALIAS = stringPreferencesKey("launcher_alias")
        private val ACTIVE_MODE = stringPreferencesKey("active_mode")
        private val SPEAKER_ROLE = stringPreferencesKey("speaker_role")
        private val SPEAKER_NAME = stringPreferencesKey("speaker_name")
        private val LOCATION_MODE = stringPreferencesKey("location_mode")
        private val LANGUAGE_PREF = stringPreferencesKey("language_pref")
        private val ACTIVE_PROVIDER = stringPreferencesKey("active_provider")
        private val FALLBACK_PROVIDER = stringPreferencesKey("fallback_provider")
        private val GEMINI_MODEL = stringPreferencesKey("gemini_model")
        private val OPENAI_MODEL = stringPreferencesKey("openai_model")
        private val CLAUDE_MODEL = stringPreferencesKey("claude_model")
        private val CUSTOM_MODEL = stringPreferencesKey("custom_model")
        private val TTS_ENGINE = stringPreferencesKey("tts_engine")
        private val VOICE_PERSONA = stringPreferencesKey("voice_persona")
        private val TTS_RATE = floatPreferencesKey("tts_rate")
        private val REALTIME_VOICE_STREAM = booleanPreferencesKey("realtime_voice_stream")
        private val MONTHLY_TOKEN_LIMIT = longPreferencesKey("monthly_token_limit")
        private val AUTO_OFFLINE_AT_LIMIT = booleanPreferencesKey("auto_offline_at_limit")
        private val KILL_SWITCH_ACTIVE = booleanPreferencesKey("kill_switch_active")
        private val DARK_THEME = booleanPreferencesKey("dark_theme")
        private val FRANK_MODE_UNLOCKED = booleanPreferencesKey("frank_mode_unlocked")
        private val ALERTED_70 = booleanPreferencesKey("alerted_70")
        private val ALERTED_90 = booleanPreferencesKey("alerted_90")
        private val ALERTED_100 = booleanPreferencesKey("alerted_100")
        private val LAST_RESET_MONTH = stringPreferencesKey("last_reset_month")
        private val BRIEFING_ENABLED = booleanPreferencesKey("briefing_enabled")
        private val BRIEFING_HOUR = intPreferencesKey("briefing_hour")
        private val BRIEFING_MINUTE = intPreferencesKey("briefing_minute")
        private val SAF_FOLDER_URI = stringPreferencesKey("saf_folder_uri")
        private val WHATSAPP_AUTO_SEND = booleanPreferencesKey("whatsapp_auto_send")
        private val OFFLINE_STT_PREFERRED = booleanPreferencesKey("offline_stt_preferred")
    }

    private fun toolKey(tool: ToolName) = stringPreferencesKey("tool_perm_${tool.key}")

    val preferencesFlow: Flow<AssistantPreferences> = context.assistantPrefsStore.data.map { p ->
        val name = p[ASSISTANT_NAME]?.takeIf { it.isNotBlank() } ?: "Bablu"
        val owner = p[OWNER_NAME]?.takeIf { it.isNotBlank() } ?: "Boss"
        AssistantPreferences(
            firstRunCompleted = p[FIRST_RUN_DONE] ?: false,
            assistantName = name,
            ownerName = owner,
            wakeWordEnabled = p[WAKE_WORD_ENABLED] ?: false,
            wakeWordPhrase = p[WAKE_WORD_PHRASE]?.takeIf { it.isNotBlank() } ?: "Hey $name",
            orbColor = OrbColorOption.entries.firstOrNull { it.key == p[ORB_COLOR] } ?: OrbColorOption.CYAN,
            launcherAlias = LauncherAliasPreset.entries.firstOrNull { it.key == p[LAUNCHER_ALIAS] } ?: LauncherAliasPreset.BABLU,
            activeMode = AssistantMode.entries.firstOrNull { it.key == p[ACTIVE_MODE] } ?: AssistantMode.FRIENDLY,
            speakerRole = SpeakerRole.entries.firstOrNull { it.key == p[SPEAKER_ROLE] } ?: SpeakerRole.OWNER,
            speakerName = p[SPEAKER_NAME]?.takeIf { it.isNotBlank() } ?: owner,
            locationMode = LocationMode.entries.firstOrNull { it.key == p[LOCATION_MODE] } ?: LocationMode.HOME,
            languagePref = LanguagePref.entries.firstOrNull { it.key == p[LANGUAGE_PREF] } ?: LanguagePref.AUTO,
            activeProvider = ProviderType.entries.firstOrNull { it.key == p[ACTIVE_PROVIDER] } ?: ProviderType.GEMINI,
            fallbackProvider = ProviderType.entries.firstOrNull { it.key == p[FALLBACK_PROVIDER] } ?: ProviderType.OPENAI,
            geminiModel = normalizeGeminiModel(p[GEMINI_MODEL]),
            openAiModel = p[OPENAI_MODEL]?.takeIf { it.isNotBlank() } ?: ProviderType.OPENAI.defaultModel,
            claudeModel = normalizeClaudeModel(p[CLAUDE_MODEL]),
            customModel = p[CUSTOM_MODEL]?.takeIf { it.isNotBlank() } ?: ProviderType.CUSTOM.defaultModel,
            ttsEngine = TtsEngine.entries.firstOrNull { it.key == p[TTS_ENGINE] } ?: TtsEngine.AUTO_REALISTIC,
            voicePersona = VoicePersona.entries.firstOrNull { it.key == p[VOICE_PERSONA] } ?: VoicePersona.AOEDE,
            ttsRate = p[TTS_RATE] ?: 1.0f,
            realtimeVoiceStreaming = p[REALTIME_VOICE_STREAM] ?: true,
            monthlyTokenLimit = p[MONTHLY_TOKEN_LIMIT] ?: 500_000L,
            autoOfflineAtLimit = p[AUTO_OFFLINE_AT_LIMIT] ?: true,
            killSwitchActive = p[KILL_SWITCH_ACTIVE] ?: false,
            darkTheme = p[DARK_THEME] ?: true,
            frankModeUnlocked = p[FRANK_MODE_UNLOCKED] ?: false,
            alerted70 = p[ALERTED_70] ?: false,
            alerted90 = p[ALERTED_90] ?: false,
            alerted100 = p[ALERTED_100] ?: false,
            lastResetMonthKey = p[LAST_RESET_MONTH] ?: "",
            briefingEnabled = p[BRIEFING_ENABLED] ?: true,
            briefingHour = p[BRIEFING_HOUR] ?: 7,
            briefingMinute = p[BRIEFING_MINUTE] ?: 30,
            safFolderUri = p[SAF_FOLDER_URI] ?: "",
            whatsappAutoSend = p[WHATSAPP_AUTO_SEND] ?: false,
            offlineSttPreferred = p[OFFLINE_STT_PREFERRED] ?: false,
            toolPermissions = ToolName.entries.associateWith { tool ->
                val raw = p[toolKey(tool)]
                if (tool == ToolName.RUN_TERMINAL) {
                    ToolPermissionMode.ASK // Always ASK per safety policy
                } else {
                    ToolPermissionMode.entries.firstOrNull { it.key == raw } ?: tool.defaultPermission
                }
            }
        )
    }

    suspend fun getSnapshot(): AssistantPreferences = preferencesFlow.first()

    suspend fun completeFirstRun(
        assistantName: String,
        ownerName: String,
        orbColor: OrbColorOption,
        mode: AssistantMode
    ) {
        val cleanName = assistantName.trim().ifBlank { "Bablu" }
        val cleanOwner = ownerName.trim().ifBlank { "Boss" }
        context.assistantPrefsStore.edit { p ->
            p[FIRST_RUN_DONE] = true
            p[ASSISTANT_NAME] = cleanName
            p[OWNER_NAME] = cleanOwner
            p[SPEAKER_NAME] = cleanOwner
            p[WAKE_WORD_PHRASE] = "Hey $cleanName"
            p[ORB_COLOR] = orbColor.key
            p[ACTIVE_MODE] = mode.key
            if (mode == AssistantMode.FRANK) p[FRANK_MODE_UNLOCKED] = true
        }
    }

    suspend fun updatePersonalization(
        assistantName: String,
        ownerName: String,
        wakeWordPhrase: String,
        orbColor: OrbColorOption
    ) {
        val cleanName = assistantName.trim().ifBlank { "Bablu" }
        val cleanOwner = ownerName.trim().ifBlank { "Boss" }
        val cleanWake = wakeWordPhrase.trim().ifBlank { "Hey $cleanName" }
        context.assistantPrefsStore.edit { p ->
            p[ASSISTANT_NAME] = cleanName
            p[OWNER_NAME] = cleanOwner
            p[WAKE_WORD_PHRASE] = cleanWake
            p[ORB_COLOR] = orbColor.key
        }
    }

    suspend fun setWakeWordEnabled(enabled: Boolean) {
        context.assistantPrefsStore.edit { it[WAKE_WORD_ENABLED] = enabled }
    }

    suspend fun setMode(mode: AssistantMode) {
        context.assistantPrefsStore.edit { p ->
            p[ACTIVE_MODE] = mode.key
            if (mode == AssistantMode.FRANK) p[FRANK_MODE_UNLOCKED] = true
        }
    }

    suspend fun setFrankUnlocked(unlocked: Boolean) {
        context.assistantPrefsStore.edit { p ->
            p[FRANK_MODE_UNLOCKED] = unlocked
            if (!unlocked && p[ACTIVE_MODE] == AssistantMode.FRANK.key) {
                p[ACTIVE_MODE] = AssistantMode.FRIENDLY.key
            }
        }
    }

    suspend fun setSpeaker(role: SpeakerRole, name: String) {
        context.assistantPrefsStore.edit { p ->
            p[SPEAKER_ROLE] = role.key
            p[SPEAKER_NAME] = name
        }
    }

    suspend fun setLocationMode(mode: LocationMode) {
        context.assistantPrefsStore.edit { it[LOCATION_MODE] = mode.key }
    }

    suspend fun setLanguagePref(lang: LanguagePref) {
        context.assistantPrefsStore.edit { it[LANGUAGE_PREF] = lang.key }
    }

    private fun normalizeGeminiModel(raw: String?): String {
        val clean = raw?.trim().orEmpty()
        if (clean.isBlank()) return ProviderType.GEMINI.defaultModel
        val retired = setOf(
            "gemini-2.5-flash",
            "gemini-2.0-flash",
            "gemini-2.0-flash-exp",
            "gemini-1.5-flash",
            "gemini-2.5-flash-preview-tts"
        )
        return if (clean.lowercase() in retired) ProviderType.GEMINI.defaultModel else clean
    }

    private fun normalizeClaudeModel(raw: String?): String {
        val clean = raw?.trim().orEmpty()
        if (clean.isBlank()) return ProviderType.CLAUDE.defaultModel
        return if (clean.equals("claude-3-5-haiku-latest", ignoreCase = true)) {
            ProviderType.CLAUDE.defaultModel
        } else {
            clean
        }
    }

    suspend fun setProviders(
        active: ProviderType,
        fallback: ProviderType,
        geminiModel: String,
        openAiModel: String,
        claudeModel: String,
        customModel: String
    ) {
        context.assistantPrefsStore.edit { p ->
            p[ACTIVE_PROVIDER] = active.key
            p[FALLBACK_PROVIDER] = fallback.key
            p[GEMINI_MODEL] = normalizeGeminiModel(geminiModel)
            p[OPENAI_MODEL] = openAiModel.ifBlank { ProviderType.OPENAI.defaultModel }
            p[CLAUDE_MODEL] = normalizeClaudeModel(claudeModel)
            p[CUSTOM_MODEL] = customModel.ifBlank { ProviderType.CUSTOM.defaultModel }
        }
    }

    suspend fun setTtsConfig(
        engine: TtsEngine,
        rate: Float,
        persona: VoicePersona? = null,
        realtimeStreaming: Boolean? = null
    ) {
        context.assistantPrefsStore.edit { p ->
            p[TTS_ENGINE] = engine.key
            p[TTS_RATE] = rate.coerceIn(0.6f, 1.6f)
            if (persona != null) p[VOICE_PERSONA] = persona.key
            if (realtimeStreaming != null) p[REALTIME_VOICE_STREAM] = realtimeStreaming
        }
    }

    suspend fun setTokenBudget(limit: Long, autoOffline: Boolean) {
        context.assistantPrefsStore.edit { p ->
            p[MONTHLY_TOKEN_LIMIT] = limit.coerceAtLeast(1_000L)
            p[AUTO_OFFLINE_AT_LIMIT] = autoOffline
        }
    }

    suspend fun setKillSwitch(active: Boolean) {
        context.assistantPrefsStore.edit { p ->
            p[KILL_SWITCH_ACTIVE] = active
            if (active) p[WAKE_WORD_ENABLED] = false
        }
    }

    suspend fun setDarkTheme(dark: Boolean) {
        context.assistantPrefsStore.edit { it[DARK_THEME] = dark }
    }

    suspend fun setToolPermission(tool: ToolName, mode: ToolPermissionMode) {
        if (tool == ToolName.RUN_TERMINAL) return // Always ASK
        context.assistantPrefsStore.edit { it[toolKey(tool)] = mode.key }
    }

    suspend fun markThresholdAlerted(monthKey: String, pct: Int) {
        context.assistantPrefsStore.edit { p ->
            if (p[LAST_RESET_MONTH] != monthKey) {
                p[LAST_RESET_MONTH] = monthKey
                p[ALERTED_70] = false
                p[ALERTED_90] = false
                p[ALERTED_100] = false
            }
            when {
                pct >= 100 -> p[ALERTED_100] = true
                pct >= 90 -> p[ALERTED_90] = true
                pct >= 70 -> p[ALERTED_70] = true
            }
        }
    }

    suspend fun setLauncherAlias(preset: LauncherAliasPreset) {
        context.assistantPrefsStore.edit { it[LAUNCHER_ALIAS] = preset.key }
        val pm = context.packageManager
        LauncherAliasPreset.entries.forEach { option ->
            val state = if (option == preset) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            } else {
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            }
            runCatching {
                pm.setComponentEnabledSetting(
                    ComponentName(context, option.aliasClassName),
                    state,
                    PackageManager.DONT_KILL_APP
                )
            }
        }
    }

    suspend fun setBriefingSchedule(enabled: Boolean, hour: Int, minute: Int) {
        context.assistantPrefsStore.edit { p ->
            p[BRIEFING_ENABLED] = enabled
            p[BRIEFING_HOUR] = hour.coerceIn(0, 23)
            p[BRIEFING_MINUTE] = minute.coerceIn(0, 59)
        }
    }

    suspend fun setSafFolderUri(uri: String) {
        context.assistantPrefsStore.edit { it[SAF_FOLDER_URI] = uri }
    }

    suspend fun setWhatsappAutoSend(enabled: Boolean) {
        context.assistantPrefsStore.edit { it[WHATSAPP_AUTO_SEND] = enabled }
    }

    suspend fun setOfflineSttPreferred(preferred: Boolean) {
        context.assistantPrefsStore.edit { it[OFFLINE_STT_PREFERRED] = preferred }
    }
}

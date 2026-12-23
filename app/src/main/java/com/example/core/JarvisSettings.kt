package com.example.core

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.jarvisDataStore by preferencesDataStore(name = "jarvis_settings")

enum class SirFrequency(val label: String, val instruction: String) {
    FREQUENT("Frequent", "Address the user as 'Sir' naturally in most responses."),
    OCCASIONAL("Occasional", "Address the user as 'Sir' occasionally where courteous and fitting."),
    RARE("Rare", "Use 'Sir' sparingly, mainly for formal confirmations or greetings."),
    NEVER("Never", "Do not address the user as 'Sir'.")
}

enum class TtsEnginePreference(val label: String) {
    AUTO("Auto (Live → ElevenLabs → UK TTS)"),
    ELEVENLABS("ElevenLabs British Studio"),
    ANDROID("Android Local UK TTS")
}

enum class ProactivityLevel(val label: String) {
    MINIMAL("Minimal"),
    BALANCED("Balanced"),
    PROACTIVE("Proactive")
}

data class JarvisSettings(
    val onboardingComplete: Boolean = false,
    val preferredTextModelId: String = "",
    val preferredLiveModelId: String = "",
    val webSearchGroundingEnabled: Boolean = true,
    val witLevel: Float = 0.55f,
    val sirFrequency: SirFrequency = SirFrequency.OCCASIONAL,
    val ttsEngine: TtsEnginePreference = TtsEnginePreference.AUTO,
    val elevenLabsVoiceId: String = DEFAULT_ELEVENLABS_VOICE_ID,
    val ttsPitch: Float = 0.96f,
    val ttsRate: Float = 1.02f,
    val confirmSettingsChanges: Boolean = true,
    val confirmSensitiveHomeAssistant: Boolean = true,
    val maxAutonomousSteps: Int = 8,
    val homeAssistantUrl: String = "",
    val fallbackWeatherCity: String = "London",
    val quietHoursEnabled: Boolean = false,
    val quietHoursStartHour: Int = 22,
    val quietHoursEndHour: Int = 7,
    val proactivityLevel: ProactivityLevel = ProactivityLevel.BALANCED,
    val wakeWordEnabled: Boolean = false,
    val floatingOrbEnabled: Boolean = false,
    val bezelGlowEnabled: Boolean = true,
    val soundEffectsEnabled: Boolean = true,
    val extraExcludedPackages: String = "",
    val protocolsJson: String = "",
    val requireBiometricForSensitive: Boolean = true,
    val morningBriefEnabled: Boolean = false,
    val morningBriefHour: Int = 7,
    val morningBriefMinute: Int = 30,
    val eveningBriefEnabled: Boolean = false,
    val eveningBriefHour: Int = 21,
    val eveningBriefMinute: Int = 30,
    val autoDriveBluetoothName: String = "",
    val autoDriveProtocolName: String = "Driving",
    val autoDeskHudOnCharge: Boolean = false,
    val calendarAutoDndEnabled: Boolean = false,
    val streamingEnabled: Boolean = true,
    val cachedTextModelsCsv: String = "",
    val backupAiBaseUrl: String = DEFAULT_BACKUP_AI_BASE_URL,
    val backupAiModelId: String = "",
    val lastBatteryRemarkMs: Long = 0L,
    val lastLateNightRemarkMs: Long = 0L
) {
    companion object {
        const val DEFAULT_ELEVENLABS_VOICE_ID = "JBFqnCBsd6RMkjVDRZzb"
        const val DEFAULT_ELEVENLABS_MODEL = "eleven_turbo_v2_5"
        const val DEFAULT_BACKUP_AI_BASE_URL = "https://api.groq.com/openai/v1"
    }
}

class JarvisSettingsStore(private val context: Context) {

    val settingsFlow: Flow<JarvisSettings> = context.jarvisDataStore.data.map { p ->
        JarvisSettings(
            onboardingComplete = p[Keys.ONBOARDING_COMPLETE] ?: false,
            preferredTextModelId = p[Keys.PREFERRED_TEXT_MODEL] ?: "",
            preferredLiveModelId = p[Keys.PREFERRED_LIVE_MODEL] ?: "",
            webSearchGroundingEnabled = p[Keys.WEB_SEARCH_ENABLED] ?: true,
            witLevel = p[Keys.WIT_LEVEL] ?: 0.55f,
            sirFrequency = runCatching {
                SirFrequency.valueOf(p[Keys.SIR_FREQUENCY] ?: SirFrequency.OCCASIONAL.name)
            }.getOrDefault(SirFrequency.OCCASIONAL),
            ttsEngine = runCatching {
                TtsEnginePreference.valueOf(p[Keys.TTS_ENGINE] ?: TtsEnginePreference.AUTO.name)
            }.getOrDefault(TtsEnginePreference.AUTO),
            elevenLabsVoiceId = p[Keys.ELEVENLABS_VOICE_ID]
                ?.ifBlank { JarvisSettings.DEFAULT_ELEVENLABS_VOICE_ID }
                ?: JarvisSettings.DEFAULT_ELEVENLABS_VOICE_ID,
            ttsPitch = p[Keys.TTS_PITCH] ?: 0.96f,
            ttsRate = p[Keys.TTS_RATE] ?: 1.02f,
            confirmSettingsChanges = p[Keys.CONFIRM_SETTINGS] ?: true,
            confirmSensitiveHomeAssistant = p[Keys.CONFIRM_SENSITIVE_HA] ?: true,
            maxAutonomousSteps = p[Keys.MAX_STEPS] ?: 8,
            homeAssistantUrl = p[Keys.HA_URL] ?: "",
            fallbackWeatherCity = p[Keys.WEATHER_CITY] ?: "London",
            quietHoursEnabled = p[Keys.QUIET_HOURS_ENABLED] ?: false,
            quietHoursStartHour = p[Keys.QUIET_HOURS_START] ?: 22,
            quietHoursEndHour = p[Keys.QUIET_HOURS_END] ?: 7,
            proactivityLevel = runCatching {
                ProactivityLevel.valueOf(p[Keys.PROACTIVITY] ?: ProactivityLevel.BALANCED.name)
            }.getOrDefault(ProactivityLevel.BALANCED),
            wakeWordEnabled = p[Keys.WAKE_WORD_ENABLED] ?: false,
            floatingOrbEnabled = p[Keys.FLOATING_ORB_ENABLED] ?: false,
            bezelGlowEnabled = p[Keys.BEZEL_GLOW_ENABLED] ?: true,
            soundEffectsEnabled = p[Keys.SFX_ENABLED] ?: true,
            extraExcludedPackages = p[Keys.EXTRA_EXCLUDED_PACKAGES] ?: "",
            protocolsJson = p[Keys.PROTOCOLS_JSON] ?: "",
            requireBiometricForSensitive = p[Keys.BIOMETRIC_SENSITIVE] ?: true,
            morningBriefEnabled = p[Keys.MORNING_BRIEF_ENABLED] ?: false,
            morningBriefHour = p[Keys.MORNING_BRIEF_HOUR] ?: 7,
            morningBriefMinute = p[Keys.MORNING_BRIEF_MIN] ?: 30,
            eveningBriefEnabled = p[Keys.EVENING_BRIEF_ENABLED] ?: false,
            eveningBriefHour = p[Keys.EVENING_BRIEF_HOUR] ?: 21,
            eveningBriefMinute = p[Keys.EVENING_BRIEF_MIN] ?: 30,
            autoDriveBluetoothName = p[Keys.AUTO_DRIVE_BT] ?: "",
            autoDriveProtocolName = p[Keys.AUTO_DRIVE_PROTO] ?: "Driving",
            autoDeskHudOnCharge = p[Keys.AUTO_DESK_ON_CHARGE] ?: false,
            calendarAutoDndEnabled = p[Keys.CALENDAR_AUTO_DND] ?: false,
            streamingEnabled = p[Keys.STREAMING_ENABLED] ?: true,
            cachedTextModelsCsv = p[Keys.CACHED_TEXT_MODELS] ?: "",
            backupAiBaseUrl = p[Keys.BACKUP_AI_BASE_URL] ?: JarvisSettings.DEFAULT_BACKUP_AI_BASE_URL,
            backupAiModelId = p[Keys.BACKUP_AI_MODEL_ID] ?: ""
        )
    }

    suspend fun update(transform: (JarvisSettings) -> JarvisSettings) {
        context.jarvisDataStore.edit { p ->
            val current = JarvisSettings(
                onboardingComplete = p[Keys.ONBOARDING_COMPLETE] ?: false,
                preferredTextModelId = p[Keys.PREFERRED_TEXT_MODEL] ?: "",
                preferredLiveModelId = p[Keys.PREFERRED_LIVE_MODEL] ?: "",
                webSearchGroundingEnabled = p[Keys.WEB_SEARCH_ENABLED] ?: true,
                witLevel = p[Keys.WIT_LEVEL] ?: 0.55f,
                sirFrequency = runCatching {
                    SirFrequency.valueOf(p[Keys.SIR_FREQUENCY] ?: SirFrequency.OCCASIONAL.name)
                }.getOrDefault(SirFrequency.OCCASIONAL),
                ttsEngine = runCatching {
                    TtsEnginePreference.valueOf(p[Keys.TTS_ENGINE] ?: TtsEnginePreference.AUTO.name)
                }.getOrDefault(TtsEnginePreference.AUTO),
                elevenLabsVoiceId = p[Keys.ELEVENLABS_VOICE_ID]
                    ?.ifBlank { JarvisSettings.DEFAULT_ELEVENLABS_VOICE_ID }
                    ?: JarvisSettings.DEFAULT_ELEVENLABS_VOICE_ID,
                ttsPitch = p[Keys.TTS_PITCH] ?: 0.96f,
                ttsRate = p[Keys.TTS_RATE] ?: 1.02f,
                confirmSettingsChanges = p[Keys.CONFIRM_SETTINGS] ?: true,
                confirmSensitiveHomeAssistant = p[Keys.CONFIRM_SENSITIVE_HA] ?: true,
                maxAutonomousSteps = p[Keys.MAX_STEPS] ?: 8,
                homeAssistantUrl = p[Keys.HA_URL] ?: "",
                fallbackWeatherCity = p[Keys.WEATHER_CITY] ?: "London",
                quietHoursEnabled = p[Keys.QUIET_HOURS_ENABLED] ?: false,
                quietHoursStartHour = p[Keys.QUIET_HOURS_START] ?: 22,
                quietHoursEndHour = p[Keys.QUIET_HOURS_END] ?: 7,
                proactivityLevel = runCatching {
                    ProactivityLevel.valueOf(p[Keys.PROACTIVITY] ?: ProactivityLevel.BALANCED.name)
                }.getOrDefault(ProactivityLevel.BALANCED),
                wakeWordEnabled = p[Keys.WAKE_WORD_ENABLED] ?: false,
                floatingOrbEnabled = p[Keys.FLOATING_ORB_ENABLED] ?: false,
                bezelGlowEnabled = p[Keys.BEZEL_GLOW_ENABLED] ?: true,
                soundEffectsEnabled = p[Keys.SFX_ENABLED] ?: true,
                extraExcludedPackages = p[Keys.EXTRA_EXCLUDED_PACKAGES] ?: "",
                protocolsJson = p[Keys.PROTOCOLS_JSON] ?: "",
                requireBiometricForSensitive = p[Keys.BIOMETRIC_SENSITIVE] ?: true,
                morningBriefEnabled = p[Keys.MORNING_BRIEF_ENABLED] ?: false,
                morningBriefHour = p[Keys.MORNING_BRIEF_HOUR] ?: 7,
                morningBriefMinute = p[Keys.MORNING_BRIEF_MIN] ?: 30,
                eveningBriefEnabled = p[Keys.EVENING_BRIEF_ENABLED] ?: false,
                eveningBriefHour = p[Keys.EVENING_BRIEF_HOUR] ?: 21,
                eveningBriefMinute = p[Keys.EVENING_BRIEF_MIN] ?: 30,
                autoDriveBluetoothName = p[Keys.AUTO_DRIVE_BT] ?: "",
                autoDriveProtocolName = p[Keys.AUTO_DRIVE_PROTO] ?: "Driving",
                autoDeskHudOnCharge = p[Keys.AUTO_DESK_ON_CHARGE] ?: false,
                calendarAutoDndEnabled = p[Keys.CALENDAR_AUTO_DND] ?: false,
                streamingEnabled = p[Keys.STREAMING_ENABLED] ?: true,
                cachedTextModelsCsv = p[Keys.CACHED_TEXT_MODELS] ?: "",
                backupAiBaseUrl = p[Keys.BACKUP_AI_BASE_URL] ?: JarvisSettings.DEFAULT_BACKUP_AI_BASE_URL,
                backupAiModelId = p[Keys.BACKUP_AI_MODEL_ID] ?: ""
            )
            val next = transform(current)
            p[Keys.ONBOARDING_COMPLETE] = next.onboardingComplete
            p[Keys.PREFERRED_TEXT_MODEL] = next.preferredTextModelId
            p[Keys.PREFERRED_LIVE_MODEL] = next.preferredLiveModelId
            p[Keys.WEB_SEARCH_ENABLED] = next.webSearchGroundingEnabled
            p[Keys.WIT_LEVEL] = next.witLevel.coerceIn(0f, 1f)
            p[Keys.SIR_FREQUENCY] = next.sirFrequency.name
            p[Keys.TTS_ENGINE] = next.ttsEngine.name
            p[Keys.ELEVENLABS_VOICE_ID] = next.elevenLabsVoiceId.trim()
            p[Keys.TTS_PITCH] = next.ttsPitch.coerceIn(0.6f, 1.4f)
            p[Keys.TTS_RATE] = next.ttsRate.coerceIn(0.7f, 1.5f)
            p[Keys.CONFIRM_SETTINGS] = next.confirmSettingsChanges
            p[Keys.CONFIRM_SENSITIVE_HA] = next.confirmSensitiveHomeAssistant
            p[Keys.MAX_STEPS] = next.maxAutonomousSteps.coerceIn(1, 20)
            p[Keys.HA_URL] = next.homeAssistantUrl.trim().trimEnd('/')
            p[Keys.WEATHER_CITY] = next.fallbackWeatherCity.trim()
            p[Keys.QUIET_HOURS_ENABLED] = next.quietHoursEnabled
            p[Keys.QUIET_HOURS_START] = next.quietHoursStartHour.coerceIn(0, 23)
            p[Keys.QUIET_HOURS_END] = next.quietHoursEndHour.coerceIn(0, 23)
            p[Keys.PROACTIVITY] = next.proactivityLevel.name
            p[Keys.WAKE_WORD_ENABLED] = next.wakeWordEnabled
            p[Keys.FLOATING_ORB_ENABLED] = next.floatingOrbEnabled
            p[Keys.BEZEL_GLOW_ENABLED] = next.bezelGlowEnabled
            p[Keys.SFX_ENABLED] = next.soundEffectsEnabled
            p[Keys.EXTRA_EXCLUDED_PACKAGES] = next.extraExcludedPackages.trim()
            p[Keys.PROTOCOLS_JSON] = next.protocolsJson
            p[Keys.BIOMETRIC_SENSITIVE] = next.requireBiometricForSensitive
            p[Keys.MORNING_BRIEF_ENABLED] = next.morningBriefEnabled
            p[Keys.MORNING_BRIEF_HOUR] = next.morningBriefHour.coerceIn(0, 23)
            p[Keys.MORNING_BRIEF_MIN] = next.morningBriefMinute.coerceIn(0, 59)
            p[Keys.EVENING_BRIEF_ENABLED] = next.eveningBriefEnabled
            p[Keys.EVENING_BRIEF_HOUR] = next.eveningBriefHour.coerceIn(0, 23)
            p[Keys.EVENING_BRIEF_MIN] = next.eveningBriefMinute.coerceIn(0, 59)
            p[Keys.AUTO_DRIVE_BT] = next.autoDriveBluetoothName.trim()
            p[Keys.AUTO_DRIVE_PROTO] = next.autoDriveProtocolName.trim().ifBlank { "Driving" }
            p[Keys.AUTO_DESK_ON_CHARGE] = next.autoDeskHudOnCharge
            p[Keys.CALENDAR_AUTO_DND] = next.calendarAutoDndEnabled
            p[Keys.STREAMING_ENABLED] = next.streamingEnabled
            p[Keys.CACHED_TEXT_MODELS] = next.cachedTextModelsCsv.trim()
            p[Keys.BACKUP_AI_BASE_URL] = next.backupAiBaseUrl.trim().trimEnd('/')
            p[Keys.BACKUP_AI_MODEL_ID] = next.backupAiModelId.trim()
        }
    }

    private object Keys {
        val ONBOARDING_COMPLETE = booleanPreferencesKey("onboarding_complete")
        val PREFERRED_TEXT_MODEL = stringPreferencesKey("preferred_text_model")
        val PREFERRED_LIVE_MODEL = stringPreferencesKey("preferred_live_model")
        val WEB_SEARCH_ENABLED = booleanPreferencesKey("web_search_enabled")
        val WIT_LEVEL = floatPreferencesKey("wit_level")
        val SIR_FREQUENCY = stringPreferencesKey("sir_frequency")
        val TTS_ENGINE = stringPreferencesKey("tts_engine")
        val ELEVENLABS_VOICE_ID = stringPreferencesKey("elevenlabs_voice_id")
        val TTS_PITCH = floatPreferencesKey("tts_pitch")
        val TTS_RATE = floatPreferencesKey("tts_rate")
        val CONFIRM_SETTINGS = booleanPreferencesKey("confirm_settings")
        val CONFIRM_SENSITIVE_HA = booleanPreferencesKey("confirm_sensitive_ha")
        val MAX_STEPS = intPreferencesKey("max_steps")
        val HA_URL = stringPreferencesKey("ha_url")
        val WEATHER_CITY = stringPreferencesKey("weather_city")
        val QUIET_HOURS_ENABLED = booleanPreferencesKey("quiet_hours_enabled")
        val QUIET_HOURS_START = intPreferencesKey("quiet_hours_start")
        val QUIET_HOURS_END = intPreferencesKey("quiet_hours_end")
        val PROACTIVITY = stringPreferencesKey("proactivity")
        val WAKE_WORD_ENABLED = booleanPreferencesKey("wake_word_enabled")
        val FLOATING_ORB_ENABLED = booleanPreferencesKey("floating_orb_enabled")
        val BEZEL_GLOW_ENABLED = booleanPreferencesKey("bezel_glow_enabled")
        val SFX_ENABLED = booleanPreferencesKey("sfx_enabled")
        val EXTRA_EXCLUDED_PACKAGES = stringPreferencesKey("extra_excluded_packages")
        val PROTOCOLS_JSON = stringPreferencesKey("protocols_json")
        val BIOMETRIC_SENSITIVE = booleanPreferencesKey("biometric_sensitive")
        val MORNING_BRIEF_ENABLED = booleanPreferencesKey("morning_brief_enabled")
        val MORNING_BRIEF_HOUR = intPreferencesKey("morning_brief_hour")
        val MORNING_BRIEF_MIN = intPreferencesKey("morning_brief_min")
        val EVENING_BRIEF_ENABLED = booleanPreferencesKey("evening_brief_enabled")
        val EVENING_BRIEF_HOUR = intPreferencesKey("evening_brief_hour")
        val EVENING_BRIEF_MIN = intPreferencesKey("evening_brief_min")
        val AUTO_DRIVE_BT = stringPreferencesKey("auto_drive_bt")
        val AUTO_DRIVE_PROTO = stringPreferencesKey("auto_drive_proto")
        val AUTO_DESK_ON_CHARGE = booleanPreferencesKey("auto_desk_on_charge")
        val CALENDAR_AUTO_DND = booleanPreferencesKey("calendar_auto_dnd")
        val STREAMING_ENABLED = booleanPreferencesKey("streaming_enabled")
        val CACHED_TEXT_MODELS = stringPreferencesKey("cached_text_models")
        val BACKUP_AI_BASE_URL = stringPreferencesKey("backup_ai_base_url")
        val BACKUP_AI_MODEL_ID = stringPreferencesKey("backup_ai_model_id")
    }
}

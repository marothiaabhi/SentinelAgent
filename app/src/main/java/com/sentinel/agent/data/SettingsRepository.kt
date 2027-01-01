package com.sentinel.agent.data

import android.content.Context
import android.content.SharedPreferences
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.sentinel.agent.core.AgentSettings
import com.sentinel.agent.core.PlannerMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map

private val Context.agentDataStore: DataStore<Preferences> by preferencesDataStore(name = "sentinel_settings")

/**
 * Manages non-secret preferences via Jetpack DataStore and stores the Gemini API key
 * inside EncryptedSharedPreferences backed by the Android Keystore.
 */
class SettingsRepository(private val context: Context) {

    private object Keys {
        val MONITORING_ENABLED = booleanPreferencesKey("monitoring_enabled")
        val PLANNER_MODE = stringPreferencesKey("planner_mode")
        val GEMINI_MODEL = stringPreferencesKey("gemini_model")
        val OVERLAY_ENABLED = booleanPreferencesKey("overlay_enabled")
        val VISUAL_GESTURE_FEEDBACK = booleanPreferencesKey("visual_gesture_feedback")
        val CONFIRM_SENSITIVE = booleanPreferencesKey("confirm_sensitive")
        val PRIVACY_REDACTION = booleanPreferencesKey("privacy_redaction")
        val EVENT_DEBOUNCE_MS = longPreferencesKey("event_debounce_ms")
        val STEP_DELAY_MS = longPreferencesKey("step_delay_ms")
        val MAX_STEPS = intPreferencesKey("max_steps")
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val OFFLINE_ONLY_MODE = booleanPreferencesKey("offline_only_mode")
        val AUTO_SPEAK_VOICE = booleanPreferencesKey("auto_speak_voice")
        val BLOCKED_PACKAGES = stringSetPreferencesKey("blocked_packages")
    }

    private val encryptedPrefs: SharedPreferences by lazy {
        createEncryptedPrefs(context.applicationContext)
    }

    private val _apiKeyPresent = MutableStateFlow(getGeminiApiKey().isNotBlank())
    val apiKeyPresent: StateFlow<Boolean> = _apiKeyPresent.asStateFlow()

    val settingsFlow: Flow<AgentSettings> = context.agentDataStore.data.map { prefs ->
        val modeName = prefs[Keys.PLANNER_MODE] ?: PlannerMode.AUTO.name
        AgentSettings(
            monitoringEnabled = prefs[Keys.MONITORING_ENABLED] ?: true,
            plannerMode = runCatching { PlannerMode.valueOf(modeName) }.getOrDefault(PlannerMode.AUTO),
            geminiModel = prefs[Keys.GEMINI_MODEL] ?: AgentSettings.DEFAULT_GEMINI_MODEL,
            overlayEnabled = prefs[Keys.OVERLAY_ENABLED] ?: true,
            visualGestureFeedback = prefs[Keys.VISUAL_GESTURE_FEEDBACK] ?: true,
            confirmSensitiveActions = prefs[Keys.CONFIRM_SENSITIVE] ?: true,
            privacyRedactionEnabled = prefs[Keys.PRIVACY_REDACTION] ?: true,
            eventDebounceMs = (prefs[Keys.EVENT_DEBOUNCE_MS] ?: 180L).coerceIn(60L, 1500L),
            stepDelayMs = (prefs[Keys.STEP_DELAY_MS] ?: 450L).coerceIn(150L, 3000L),
            maxAutonomousSteps = (prefs[Keys.MAX_STEPS] ?: 12).coerceIn(3, 30),
            onboardingCompleted = prefs[Keys.ONBOARDING_COMPLETED] ?: false,
            offlineOnlyMode = prefs[Keys.OFFLINE_ONLY_MODE] ?: false,
            autoSpeakVoice = prefs[Keys.AUTO_SPEAK_VOICE] ?: true,
            blockedPackages = prefs[Keys.BLOCKED_PACKAGES] ?: AgentSettings.DEFAULT_BLOCKED_PACKAGES
        )
    }

    suspend fun updateMonitoringEnabled(enabled: Boolean) {
        context.agentDataStore.edit { it[Keys.MONITORING_ENABLED] = enabled }
    }

    suspend fun updatePlannerMode(mode: PlannerMode) {
        context.agentDataStore.edit { it[Keys.PLANNER_MODE] = mode.name }
    }

    suspend fun updateGeminiModel(model: String) {
        context.agentDataStore.edit { it[Keys.GEMINI_MODEL] = model.trim() }
    }

    suspend fun updateOverlayEnabled(enabled: Boolean) {
        context.agentDataStore.edit { it[Keys.OVERLAY_ENABLED] = enabled }
    }

    suspend fun updateVisualGestureFeedback(enabled: Boolean) {
        context.agentDataStore.edit { it[Keys.VISUAL_GESTURE_FEEDBACK] = enabled }
    }

    suspend fun updateConfirmSensitive(enabled: Boolean) {
        context.agentDataStore.edit { it[Keys.CONFIRM_SENSITIVE] = enabled }
    }

    suspend fun updatePrivacyRedaction(enabled: Boolean) {
        context.agentDataStore.edit { it[Keys.PRIVACY_REDACTION] = enabled }
    }

    suspend fun updateEventDebounceMs(value: Long) {
        context.agentDataStore.edit { it[Keys.EVENT_DEBOUNCE_MS] = value.coerceIn(60L, 1500L) }
    }

    suspend fun updateStepDelayMs(value: Long) {
        context.agentDataStore.edit { it[Keys.STEP_DELAY_MS] = value.coerceIn(150L, 3000L) }
    }

    suspend fun updateMaxSteps(value: Int) {
        context.agentDataStore.edit { it[Keys.MAX_STEPS] = value.coerceIn(3, 30) }
    }

    suspend fun updateOnboardingCompleted(completed: Boolean) {
        context.agentDataStore.edit { it[Keys.ONBOARDING_COMPLETED] = completed }
    }

    suspend fun updateOfflineOnlyMode(enabled: Boolean) {
        context.agentDataStore.edit { it[Keys.OFFLINE_ONLY_MODE] = enabled }
    }

    suspend fun updateAutoSpeakVoice(enabled: Boolean) {
        context.agentDataStore.edit { it[Keys.AUTO_SPEAK_VOICE] = enabled }
    }

    suspend fun addBlockedPackage(pkg: String) {
        val cleaned = pkg.trim()
        if (cleaned.isEmpty()) return
        context.agentDataStore.edit { prefs ->
            val current = prefs[Keys.BLOCKED_PACKAGES] ?: AgentSettings.DEFAULT_BLOCKED_PACKAGES
            prefs[Keys.BLOCKED_PACKAGES] = current + cleaned
        }
    }

    suspend fun removeBlockedPackage(pkg: String) {
        context.agentDataStore.edit { prefs ->
            val current = prefs[Keys.BLOCKED_PACKAGES] ?: AgentSettings.DEFAULT_BLOCKED_PACKAGES
            prefs[Keys.BLOCKED_PACKAGES] = current - pkg
        }
    }

    fun getGeminiApiKey(): String =
        runCatching { encryptedPrefs.getString(KEY_GEMINI_API, "").orEmpty() }.getOrDefault("")

    fun setGeminiApiKey(apiKey: String) {
        val cleaned = apiKey.trim()
        encryptedPrefs.edit().putString(KEY_GEMINI_API, cleaned).apply()
        _apiKeyPresent.value = cleaned.isNotBlank()
    }

    private fun createEncryptedPrefs(appContext: Context): SharedPreferences {
        return try {
            val masterKey = MasterKey.Builder(appContext)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                appContext,
                "sentinel_secure_prefs",
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (_: Throwable) {
            // Fallback for devices/emulators with unavailable hardware keystore.
            appContext.getSharedPreferences("sentinel_secure_fallback", Context.MODE_PRIVATE)
        }
    }

    companion object {
        private const val KEY_GEMINI_API = "gemini_api_key"
    }
}

package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.ai.GeminiChatService
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.aazarDataStore: DataStore<Preferences> by preferencesDataStore(name = "aazar_settings")

data class AaZarSettings(
    val saveCommandHistory: Boolean = true,
    val allowScreenContextAnalysis: Boolean = true,
    val ttsResponsesEnabled: Boolean = true,
    val wakeWordEnabled: Boolean = false,
    val floatingDotEnabled: Boolean = false,
    val floatingDotSizeDp: Int = 54,
    val requireSensitiveConfirmation: Boolean = true,
    val preferredGeminiModel: String = GeminiChatService.PRIMARY_MODEL
)

class PrivacyPreferencesRepository(private val context: Context) {

    private object Keys {
        val SAVE_HISTORY = booleanPreferencesKey("save_command_history")
        val ALLOW_SCREEN_ANALYSIS = booleanPreferencesKey("allow_screen_context_analysis")
        val TTS_ENABLED = booleanPreferencesKey("tts_responses_enabled")
        val WAKE_WORD_ENABLED = booleanPreferencesKey("wake_word_enabled")
        val FLOATING_DOT_ENABLED = booleanPreferencesKey("floating_dot_enabled")
        val FLOATING_DOT_SIZE_DP = intPreferencesKey("floating_dot_size_dp")
        val PREFERRED_GEMINI_MODEL = stringPreferencesKey("preferred_gemini_model")
    }

    val settings: Flow<AaZarSettings> = context.aazarDataStore.data.map { prefs ->
        val storedModel = prefs[Keys.PREFERRED_GEMINI_MODEL]
        AaZarSettings(
            saveCommandHistory = prefs[Keys.SAVE_HISTORY] ?: true,
            allowScreenContextAnalysis = prefs[Keys.ALLOW_SCREEN_ANALYSIS] ?: true,
            ttsResponsesEnabled = prefs[Keys.TTS_ENABLED] ?: true,
            wakeWordEnabled = prefs[Keys.WAKE_WORD_ENABLED] ?: false,
            floatingDotEnabled = prefs[Keys.FLOATING_DOT_ENABLED] ?: false,
            floatingDotSizeDp = prefs[Keys.FLOATING_DOT_SIZE_DP] ?: 54,
            requireSensitiveConfirmation = true,
            preferredGeminiModel = if (storedModel in GeminiChatService.SUPPORTED_FREE_MODELS) {
                storedModel!!
            } else {
                GeminiChatService.PRIMARY_MODEL
            }
        )
    }

    suspend fun setSaveCommandHistory(enabled: Boolean) {
        context.aazarDataStore.edit { it[Keys.SAVE_HISTORY] = enabled }
    }

    suspend fun setAllowScreenContextAnalysis(enabled: Boolean) {
        context.aazarDataStore.edit { it[Keys.ALLOW_SCREEN_ANALYSIS] = enabled }
    }

    suspend fun setTtsEnabled(enabled: Boolean) {
        context.aazarDataStore.edit { it[Keys.TTS_ENABLED] = enabled }
    }

    suspend fun setWakeWordEnabled(enabled: Boolean) {
        context.aazarDataStore.edit { it[Keys.WAKE_WORD_ENABLED] = enabled }
    }

    suspend fun setFloatingDotEnabled(enabled: Boolean) {
        context.aazarDataStore.edit { it[Keys.FLOATING_DOT_ENABLED] = enabled }
    }

    suspend fun setFloatingDotSizeDp(sizeDp: Int) {
        context.aazarDataStore.edit { it[Keys.FLOATING_DOT_SIZE_DP] = sizeDp.coerceIn(44, 72) }
    }

    suspend fun setPreferredGeminiModel(modelName: String) {
        val valid = if (modelName in GeminiChatService.SUPPORTED_FREE_MODELS) {
            modelName
        } else {
            GeminiChatService.PRIMARY_MODEL
        }
        context.aazarDataStore.edit { it[Keys.PREFERRED_GEMINI_MODEL] = valid }
    }

    suspend fun resetNonSecurityToggles() {
        context.aazarDataStore.edit {
            it[Keys.WAKE_WORD_ENABLED] = false
            it[Keys.FLOATING_DOT_ENABLED] = false
        }
    }
}

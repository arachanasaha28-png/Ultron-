package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.ai.UltronPersona
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.ultronDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "ultron_core_settings"
)

data class UltronSettings(
    val autoSpeak: Boolean = false,
    val voicePitch: Float = 0.78f,
    val defaultPersonaId: String = UltronPersona.ULTRON_PRIME.id,
    val showHudGrid: Boolean = true,
    val darkTheme: Boolean = true
)

class SettingsRepository(private val context: Context) {

    private object Keys {
        val AUTO_SPEAK = booleanPreferencesKey("auto_speak")
        val VOICE_PITCH = floatPreferencesKey("voice_pitch")
        val DEFAULT_PERSONA = stringPreferencesKey("default_persona")
        val SHOW_HUD_GRID = booleanPreferencesKey("show_hud_grid")
        val DARK_THEME = booleanPreferencesKey("dark_theme")
    }

    val settingsFlow: Flow<UltronSettings> = context.ultronDataStore.data.map { prefs ->
        UltronSettings(
            autoSpeak = prefs[Keys.AUTO_SPEAK] ?: false,
            voicePitch = prefs[Keys.VOICE_PITCH] ?: 0.78f,
            defaultPersonaId = prefs[Keys.DEFAULT_PERSONA] ?: UltronPersona.ULTRON_PRIME.id,
            showHudGrid = prefs[Keys.SHOW_HUD_GRID] ?: true,
            darkTheme = prefs[Keys.DARK_THEME] ?: true
        )
    }

    suspend fun setAutoSpeak(enabled: Boolean) {
        context.ultronDataStore.edit { it[Keys.AUTO_SPEAK] = enabled }
    }

    suspend fun setVoicePitch(pitch: Float) {
        context.ultronDataStore.edit { it[Keys.VOICE_PITCH] = pitch.coerceIn(0.55f, 1.25f) }
    }

    suspend fun setDefaultPersona(personaId: String) {
        context.ultronDataStore.edit { it[Keys.DEFAULT_PERSONA] = personaId }
    }

    suspend fun setShowHudGrid(enabled: Boolean) {
        context.ultronDataStore.edit { it[Keys.SHOW_HUD_GRID] = enabled }
    }

    suspend fun setDarkTheme(enabled: Boolean) {
        context.ultronDataStore.edit { it[Keys.DARK_THEME] = enabled }
    }
}

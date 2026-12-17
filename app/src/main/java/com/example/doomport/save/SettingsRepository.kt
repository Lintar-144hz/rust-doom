package com.example.doomport.save

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.doomport.render.GraphicsBackendPreference
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

private val Context.doomDataStore by preferencesDataStore(name = "doom_port_prefs")

@Serializable
data class TouchButtonPlacement(
    val id: String,
    val label: String,
    val xFraction: Float,
    val yFraction: Float,
    val enabled: Boolean = true
)

@Serializable
data class TouchControlConfig(
    val joystickX: Float = 0.14f,
    val joystickY: Float = 0.68f,
    val buttonScale: Float = 1.0f,
    val transparencyAlpha: Float = 0.68f,
    val joystickSensitivity: Float = 1.15f,
    val buttons: List<TouchButtonPlacement> = defaultButtons()
) {
    companion object {
        fun defaultButtons(): List<TouchButtonPlacement> = listOf(
            TouchButtonPlacement("fire", "FIRE", 0.87f, 0.72f, true),
            TouchButtonPlacement("use", "USE", 0.74f, 0.79f, true),
            TouchButtonPlacement("run", "RUN", 0.76f, 0.56f, true),
            TouchButtonPlacement("weap_next", "WPN+", 0.89f, 0.48f, true),
            TouchButtonPlacement("weap_prev", "WPN-", 0.89f, 0.28f, true),
            TouchButtonPlacement("automap", "MAP", 0.12f, 0.22f, true)
        )
    }
}

@Serializable
data class AppSettings(
    val backendPreference: GraphicsBackendPreference = GraphicsBackendPreference.AUTO,
    val preserveAspectRatio: Boolean = true,
    val enableScanlines: Boolean = false,
    val crispNearestFilter: Boolean = true,
    val sfxVolume: Float = 0.8f,
    val musicVolume: Float = 0.45f,
    val muted: Boolean = false,
    val touchConfig: TouchControlConfig = TouchControlConfig()
)

class SettingsRepository(private val context: Context) {

    private val json = Json { ignoreUnknownKeys = true }
    private val keySettings = stringPreferencesKey("app_settings_json")

    val settingsFlow: Flow<AppSettings> = context.doomDataStore.data.map { prefs ->
        val raw = prefs[keySettings]
        if (raw == null) AppSettings()
        else runCatching { json.decodeFromString<AppSettings>(raw) }.getOrDefault(AppSettings())
    }

    suspend fun updateSettings(transform: (AppSettings) -> AppSettings) {
        context.doomDataStore.edit { prefs ->
            val current = prefs[keySettings]?.let {
                runCatching { json.decodeFromString<AppSettings>(it) }.getOrNull()
            } ?: AppSettings()
            prefs[keySettings] = json.encodeToString(transform(current))
        }
    }
}

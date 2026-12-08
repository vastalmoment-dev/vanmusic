package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.ui.theme.AccentPreset
import com.example.ui.theme.VanThemeConfig
import com.example.ui.theme.VanThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.vanDataStore: DataStore<Preferences> by preferencesDataStore(name = "van_music_prefs")

data class AudioFxSettings(
    val eqPresetName: String = "Balanced",
    val bandLevelsDb: List<Float> = List(10) { 0f }, // -12f..+12f
    val slowedReverbEnabled: Boolean = false,
    val nightcoreEnabled: Boolean = false,
    val crossfadeSeconds: Int = 4, // 0..12
    val bassBoostStrength: Float = 0.25f, // 0f..1f
    val spatialReverbEnabled: Boolean = false
)

class ThemePreferencesRepository(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val ACCENT_PRESET = stringPreferencesKey("accent_preset")
        val CUSTOM_PRIMARY_HEX = stringPreferencesKey("custom_primary_hex")
        val CUSTOM_SECONDARY_HEX = stringPreferencesKey("custom_secondary_hex")
        val GLASS_BLUR = floatPreferencesKey("glass_blur")
        val CARD_OPACITY = floatPreferencesKey("card_opacity")
        val CORNER_RADIUS = floatPreferencesKey("corner_radius")
        val WALLPAPER_URI = stringPreferencesKey("wallpaper_uri")

        val EQ_PRESET = stringPreferencesKey("eq_preset")
        val EQ_BANDS = stringPreferencesKey("eq_bands")
        val SLOWED_REVERB = booleanPreferencesKey("slowed_reverb")
        val NIGHTCORE = booleanPreferencesKey("nightcore")
        val CROSSFADE_SEC = intPreferencesKey("crossfade_sec")
        val BASS_BOOST = floatPreferencesKey("bass_boost")
        val SPATIAL_REVERB = booleanPreferencesKey("spatial_reverb")
    }

    val themeConfigFlow: Flow<VanThemeConfig> = context.vanDataStore.data.map { prefs ->
        val mode = prefs[Keys.THEME_MODE]?.let { name ->
            VanThemeMode.entries.firstOrNull { it.name == name }
        } ?: VanThemeMode.LIQUID_GLASS

        val accent = prefs[Keys.ACCENT_PRESET]?.let { name ->
            AccentPreset.entries.firstOrNull { it.name == name }
        } ?: AccentPreset.ELECTRIC_EMERALD

        VanThemeConfig(
            mode = mode,
            accentPreset = accent,
            customPrimaryHex = prefs[Keys.CUSTOM_PRIMARY_HEX] ?: "#00F5A0",
            customSecondaryHex = prefs[Keys.CUSTOM_SECONDARY_HEX] ?: "#9D4EDD",
            glassBlurIntensity = prefs[Keys.GLASS_BLUR] ?: 0.72f,
            cardOpacity = prefs[Keys.CARD_OPACITY] ?: 0.16f,
            cornerRadiusDp = prefs[Keys.CORNER_RADIUS] ?: 22f,
            wallpaperUri = prefs[Keys.WALLPAPER_URI]?.takeIf { it.isNotBlank() }
        )
    }

    val audioFxFlow: Flow<AudioFxSettings> = context.vanDataStore.data.map { prefs ->
        val bands = prefs[Keys.EQ_BANDS]
            ?.split(",")
            ?.mapNotNull { it.toFloatOrNull() }
            ?.takeIf { it.size == 10 }
            ?: List(10) { 0f }

        AudioFxSettings(
            eqPresetName = prefs[Keys.EQ_PRESET] ?: "Balanced",
            bandLevelsDb = bands,
            slowedReverbEnabled = prefs[Keys.SLOWED_REVERB] ?: false,
            nightcoreEnabled = prefs[Keys.NIGHTCORE] ?: false,
            crossfadeSeconds = prefs[Keys.CROSSFADE_SEC] ?: 4,
            bassBoostStrength = prefs[Keys.BASS_BOOST] ?: 0.25f,
            spatialReverbEnabled = prefs[Keys.SPATIAL_REVERB] ?: false
        )
    }

    suspend fun updateThemeConfig(config: VanThemeConfig) {
        context.vanDataStore.edit { prefs ->
            prefs[Keys.THEME_MODE] = config.mode.name
            prefs[Keys.ACCENT_PRESET] = config.accentPreset.name
            prefs[Keys.CUSTOM_PRIMARY_HEX] = config.customPrimaryHex
            prefs[Keys.CUSTOM_SECONDARY_HEX] = config.customSecondaryHex
            prefs[Keys.GLASS_BLUR] = config.glassBlurIntensity
            prefs[Keys.CARD_OPACITY] = config.cardOpacity
            prefs[Keys.CORNER_RADIUS] = config.cornerRadiusDp
            prefs[Keys.WALLPAPER_URI] = config.wallpaperUri.orEmpty()
        }
    }

    suspend fun updateAudioFx(settings: AudioFxSettings) {
        context.vanDataStore.edit { prefs ->
            prefs[Keys.EQ_PRESET] = settings.eqPresetName
            prefs[Keys.EQ_BANDS] = settings.bandLevelsDb.joinToString(",")
            prefs[Keys.SLOWED_REVERB] = settings.slowedReverbEnabled
            prefs[Keys.NIGHTCORE] = settings.nightcoreEnabled
            prefs[Keys.CROSSFADE_SEC] = settings.crossfadeSeconds
            prefs[Keys.BASS_BOOST] = settings.bassBoostStrength
            prefs[Keys.SPATIAL_REVERB] = settings.spatialReverbEnabled
        }
    }
}

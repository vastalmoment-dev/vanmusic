package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

enum class VanThemeMode(val displayName: String, val subtitle: String) {
    LIQUID_GLASS("Liquid Glass", "Frosted depth & reactive album orbs"),
    OBSIDIAN_DARK("Obsidian Dark", "Pitch-black OLED Spotify classic"),
    CUSTOM("Custom Studio", "Personal wallpaper, blur & hex accents")
}

enum class AccentPreset(
    val displayName: String,
    val primaryHex: String,
    val secondaryHex: String
) {
    ELECTRIC_EMERALD("Electric Emerald", "#00F5A0", "#00D9F5"),
    NEON_VIOLET("Neon Violet", "#9D4EDD", "#FF2E93"),
    CRIMSON("Crimson", "#FF2E63", "#FF7E5F"),
    CYBER_GOLD("Cyber Gold", "#FFB800", "#FF6B00")
}

@Immutable
data class VanThemeConfig(
    val mode: VanThemeMode = VanThemeMode.LIQUID_GLASS,
    val accentPreset: AccentPreset = AccentPreset.ELECTRIC_EMERALD,
    val customPrimaryHex: String = "#00F5A0",
    val customSecondaryHex: String = "#9D4EDD",
    val glassBlurIntensity: Float = 0.72f, // 0f..1f (maps to 0..100%)
    val cardOpacity: Float = 0.16f,        // 0.06f..0.48f
    val cornerRadiusDp: Float = 22f,       // 8f..32f
    val wallpaperUri: String? = null
) {
    val activePrimaryColor: Color
        get() = when (mode) {
            VanThemeMode.CUSTOM -> parseHexColorOrDefault(customPrimaryHex, ElectricEmerald)
            else -> parseHexColorOrDefault(accentPreset.primaryHex, ElectricEmerald)
        }

    val activeSecondaryColor: Color
        get() = when (mode) {
            VanThemeMode.CUSTOM -> parseHexColorOrDefault(customSecondaryHex, NeonViolet)
            else -> parseHexColorOrDefault(accentPreset.secondaryHex, ElectricCyan)
        }
}

fun parseHexColorOrDefault(hex: String, fallback: Color): Color {
    return try {
        val clean = hex.trim().removePrefix("#")
        when (clean.length) {
            6 -> Color(("FF$clean").toLong(16))
            8 -> Color(clean.toLong(16))
            else -> fallback
        }
    } catch (_: Exception) {
        fallback
    }
}

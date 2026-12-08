package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class VanExtendedColors(
    val config: VanThemeConfig,
    val albumGlowPrimary: Color,
    val albumGlowSecondary: Color,
    val glassSurface: Color,
    val glassBorder: Color,
    val isObsidian: Boolean
)

val LocalVanTheme = staticCompositionLocalOf {
    VanExtendedColors(
        config = VanThemeConfig(),
        albumGlowPrimary = ElectricEmerald,
        albumGlowSecondary = ElectricCyan,
        glassSurface = LiquidGlassTint,
        glassBorder = LiquidSpecularBorder,
        isObsidian = false
    )
}

@Composable
fun VanMusicTheme(
    themeConfig: VanThemeConfig = VanThemeConfig(),
    albumDominantColor: Color = themeConfig.activePrimaryColor,
    albumAccentColor: Color = themeConfig.activeSecondaryColor,
    content: @Composable () -> Unit
) {
    val isObsidian = themeConfig.mode == VanThemeMode.OBSIDIAN_DARK
    val primary = themeConfig.activePrimaryColor
    val secondary = themeConfig.activeSecondaryColor

    val backgroundColor = if (isObsidian) ObsidianBlack else LiquidBase
    val surfaceColor = if (isObsidian) ObsidianSurface else LiquidDeepNavy
    val surfaceVariantColor = if (isObsidian) ObsidianElevated else Color(0xFF161E31)

    val glassSurface = if (isObsidian) {
        ObsidianSurface.copy(alpha = 0.94f)
    } else {
        Color.White.copy(alpha = themeConfig.cardOpacity.coerceIn(0.06f, 0.50f))
    }

    val glassBorder = if (isObsidian) {
        Color.White.copy(alpha = 0.08f)
    } else {
        Color.White.copy(alpha = (themeConfig.cardOpacity * 1.6f).coerceIn(0.14f, 0.45f))
    }

    val colorScheme = darkColorScheme(
        primary = primary,
        onPrimary = ObsidianBlack,
        primaryContainer = primary.copy(alpha = 0.22f),
        onPrimaryContainer = TextPrimary,
        secondary = secondary,
        onSecondary = ObsidianBlack,
        secondaryContainer = secondary.copy(alpha = 0.20f),
        onSecondaryContainer = TextPrimary,
        tertiary = albumDominantColor,
        background = backgroundColor,
        onBackground = TextPrimary,
        surface = surfaceColor,
        onSurface = TextPrimary,
        surfaceVariant = surfaceVariantColor,
        onSurfaceVariant = TextSecondary,
        outline = glassBorder,
        error = ErrorRose,
        onError = ObsidianBlack
    )

    val radius = themeConfig.cornerRadiusDp.dp
    val shapes = Shapes(
        small = RoundedCornerShape((radius * 0.55f).coerceAtLeast(6.dp)),
        medium = RoundedCornerShape(radius),
        large = RoundedCornerShape((radius * 1.25f).coerceAtMost(36.dp))
    )

    val extended = VanExtendedColors(
        config = themeConfig,
        albumGlowPrimary = albumDominantColor,
        albumGlowSecondary = albumAccentColor,
        glassSurface = glassSurface,
        glassBorder = glassBorder,
        isObsidian = isObsidian
    )

    CompositionLocalProvider(LocalVanTheme provides extended) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = VanTypography,
            shapes = shapes,
            content = content
        )
    }
}

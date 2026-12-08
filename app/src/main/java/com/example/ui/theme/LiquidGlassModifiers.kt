package com.example.ui.theme

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage

/**
 * Renders the Liquid Glass / Obsidian Dark / Custom Studio ambient backdrop.
 * Includes reactive ambient light orbs driven by current track artwork colors
 * and optional user-selected wallpaper with configurable blur intensity.
 */
@Composable
fun VanAmbientBackdrop(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val vanTheme = LocalVanTheme.current
    val config = vanTheme.config

    val primaryOrb by animateColorAsState(
        targetValue = vanTheme.albumGlowPrimary,
        animationSpec = tween(900),
        label = "primaryOrb"
    )
    val secondaryOrb by animateColorAsState(
        targetValue = vanTheme.albumGlowSecondary,
        animationSpec = tween(900),
        label = "secondaryOrb"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "ambientOrbs")
    val drift by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 12000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "orbDrift"
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(if (vanTheme.isObsidian) ObsidianBlack else LiquidBase)
    ) {
        // Optional Custom Studio wallpaper
        if (config.mode == VanThemeMode.CUSTOM && !config.wallpaperUri.isNullOrBlank()) {
            val blurDp = (config.glassBlurIntensity * 28f).dp
            val imageModifier = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && blurDp > 0.dp) {
                Modifier
                    .fillMaxSize()
                    .blur(blurDp)
            } else {
                Modifier.fillMaxSize()
            }
            AsyncImage(
                model = config.wallpaperUri,
                contentDescription = "Custom Studio Wallpaper",
                contentScale = ContentScale.Crop,
                modifier = imageModifier
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.52f))
            )
        }

        // Ambient reactive orbs (hidden in pure OLED Obsidian mode for crisp pitch-black look)
        if (!vanTheme.isObsidian) {
            val orbAlpha = (0.28f + config.glassBlurIntensity * 0.24f).coerceIn(0.15f, 0.55f)
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height

                val orb1Center = Offset(
                    x = w * (0.18f + 0.14f * drift),
                    y = h * (0.12f + 0.08f * (1f - drift))
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            primaryOrb.copy(alpha = orbAlpha),
                            primaryOrb.copy(alpha = orbAlpha * 0.35f),
                            Color.Transparent
                        ),
                        center = orb1Center,
                        radius = w * 0.72f
                    ),
                    center = orb1Center,
                    radius = w * 0.72f
                )

                val orb2Center = Offset(
                    x = w * (0.85f - 0.16f * drift),
                    y = h * (0.48f + 0.10f * drift)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            secondaryOrb.copy(alpha = orbAlpha * 0.85f),
                            secondaryOrb.copy(alpha = orbAlpha * 0.25f),
                            Color.Transparent
                        ),
                        center = orb2Center,
                        radius = w * 0.65f
                    ),
                    center = orb2Center,
                    radius = w * 0.65f
                )

                val orb3Center = Offset(
                    x = w * 0.45f,
                    y = h * (0.88f - 0.08f * drift)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            primaryOrb.copy(alpha = orbAlpha * 0.45f),
                            Color.Transparent
                        ),
                        center = orb3Center,
                        radius = w * 0.58f
                    ),
                    center = orb3Center,
                    radius = w * 0.58f
                )
            }
        }

        content()
    }
}

/**
 * Translucent glassmorphic surface with specular edge highlight that adapts
 * seamlessly between Liquid Glass, Obsidian Dark, and Custom Studio settings.
 */
fun Modifier.vanGlassCard(
    cornerRadius: Dp? = null,
    elevated: Boolean = false,
    accentGlow: Color? = null
): Modifier = composed {
    val vanTheme = LocalVanTheme.current
    val radius = cornerRadius ?: vanTheme.config.cornerRadiusDp.dp
    val shape: Shape = RoundedCornerShape(radius)

    val fillBrush = if (vanTheme.isObsidian) {
        val base = if (elevated) ObsidianElevated else ObsidianSurface
        Brush.linearGradient(listOf(base, base))
    } else {
        val alpha = (vanTheme.config.cardOpacity + if (elevated) 0.08f else 0f).coerceIn(0.08f, 0.58f)
        val topTint = accentGlow?.copy(alpha = alpha * 0.45f) ?: Color.White.copy(alpha = alpha * 1.15f)
        val bottomTint = Color(0xFF0E1424).copy(alpha = (0.48f + alpha * 0.5f).coerceAtMost(0.86f))
        Brush.linearGradient(colors = listOf(topTint, bottomTint))
    }

    val borderBrush = if (vanTheme.isObsidian) {
        Brush.linearGradient(
            listOf(
                accentGlow?.copy(alpha = 0.30f) ?: Color.White.copy(alpha = 0.09f),
                Color.White.copy(alpha = 0.04f)
            )
        )
    } else {
        Brush.linearGradient(
            listOf(
                Color.White.copy(alpha = 0.38f),
                Color.White.copy(alpha = 0.08f),
                (accentGlow ?: vanTheme.albumGlowPrimary).copy(alpha = 0.24f)
            )
        )
    }

    this
        .clip(shape)
        .background(brush = fillBrush, shape = shape)
        .border(width = 1.dp, brush = borderBrush, shape = shape)
}

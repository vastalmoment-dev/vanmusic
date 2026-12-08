package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

val VanBrandObsidian = Color(0xFF090A0F)
val VanBrandEmerald = Color(0xFF10B981)
val VanBrandCyan = Color(0xFF06B6D4)
val VanBrandViolet = Color(0xFF8B5CF6)

/**
 * Signature Van Music SVG-style vector emblem drawn cleanly on Canvas:
 * Deep obsidian rounded backdrop (#090A0F), glassmorphic specular edge,
 * geometric "V" formed by glowing liquid-glass equalizer bars (#10B981 -> #06B6D4 -> #8B5CF6),
 * and a luminous play-triangle core.
 */
@Composable
fun VanMusicLogo(
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    morphProgress: Float = 1f,
    ripplePhase: Float = 0f,
    showContainer: Boolean = true
) {
    val morph = morphProgress.coerceIn(0f, 1f)

    Canvas(
        modifier = modifier
            .size(size)
            .testTag("van_music_logo")
    ) {
        val w = this.size.width
        val h = this.size.height
        val corner = w * 0.28f

        val brandGradient = Brush.linearGradient(
            colors = listOf(VanBrandEmerald, VanBrandCyan, VanBrandViolet),
            start = Offset(0f, 0f),
            end = Offset(w, h)
        )

        if (showContainer) {
            // Deep obsidian (#090A0F) badge
            drawRoundRect(
                color = VanBrandObsidian,
                topLeft = Offset.Zero,
                size = Size(w, h),
                cornerRadius = CornerRadius(corner, corner)
            )

            // Soft inner ambient glow
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        VanBrandCyan.copy(alpha = 0.22f * morph + 0.08f),
                        VanBrandViolet.copy(alpha = 0.10f),
                        Color.Transparent
                    ),
                    center = Offset(w * 0.5f, h * 0.52f),
                    radius = w * 0.52f
                ),
                center = Offset(w * 0.5f, h * 0.52f),
                radius = w * 0.52f
            )

            // Upper glassmorphic specular reflection wash
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.14f),
                        Color.Transparent
                    ),
                    startY = 0f,
                    endY = h * 0.48f
                ),
                topLeft = Offset(w * 0.03f, h * 0.03f),
                size = Size(w * 0.94f, h * 0.45f),
                cornerRadius = CornerRadius(corner * 0.9f, corner * 0.9f)
            )

            // Crisp glassmorphic highlight edge
            drawRoundRect(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.48f),
                        VanBrandCyan.copy(alpha = 0.35f),
                        VanBrandViolet.copy(alpha = 0.42f)
                    ),
                    start = Offset(0f, 0f),
                    end = Offset(w, h)
                ),
                topLeft = Offset(1f, 1f),
                size = Size(w - 2f, h - 2f),
                cornerRadius = CornerRadius(corner, corner),
                style = Stroke(width = (w * 0.032f).coerceAtLeast(1.4f))
            )
        }

        // Stylized geometric "V" formed by 6 glowing equalizer bars (morphs from center-outward wave)
        val barWidth = w * 0.078f
        val barCorner = barWidth * 0.5f

        // Left & right symmetric equalizer bar targets forming the "V"
        val barConfigs = listOf(
            // xFrac, waveHeightFrac, vCenterYFrac, vHeightFrac
            BarSpec(0.22f, 0.22f, 0.36f, 0.32f),
            BarSpec(0.32f, 0.38f, 0.52f, 0.36f),
            BarSpec(0.42f, 0.54f, 0.68f, 0.28f),
            BarSpec(0.58f, 0.54f, 0.68f, 0.28f),
            BarSpec(0.68f, 0.38f, 0.52f, 0.36f),
            BarSpec(0.78f, 0.22f, 0.36f, 0.32f)
        )

        barConfigs.forEachIndexed { idx, spec ->
            val centerDist = abs(spec.xFrac - 0.5f)
            val rippleBoost = abs(sin((ripplePhase * 2f * PI.toFloat()) - centerDist * 8f)) * 0.24f
            val waveH = (spec.waveHeightFrac + rippleBoost).coerceIn(0.14f, 0.66f) * h
            val vH = spec.vHeightFrac * h
            val barH = waveH + (vH - waveH) * morph

            val waveCenterY = h * 0.50f
            val vCenterY = h * spec.vCenterYFrac
            val centerY = waveCenterY + (vCenterY - waveCenterY) * morph

            val x = w * spec.xFrac - barWidth / 2f
            val y = centerY - barH / 2f

            // Subtle outer glow per bar
            drawRoundRect(
                brush = brandGradient,
                topLeft = Offset(x - barWidth * 0.18f, y - barWidth * 0.12f),
                size = Size(barWidth * 1.36f, barH + barWidth * 0.24f),
                cornerRadius = CornerRadius(barCorner * 1.3f, barCorner * 1.3f),
                alpha = 0.24f
            )

            // Main glowing liquid-glass bar
            drawRoundRect(
                brush = brandGradient,
                topLeft = Offset(x, y),
                size = Size(barWidth, barH),
                cornerRadius = CornerRadius(barCorner, barCorner),
                alpha = 0.96f
            )

            // Specular highlight filament inside each bar
            drawRoundRect(
                color = Color.White.copy(alpha = 0.38f),
                topLeft = Offset(x + barWidth * 0.18f, y + barWidth * 0.25f),
                size = Size(barWidth * 0.25f, (barH - barWidth * 0.5f).coerceAtLeast(2f)),
                cornerRadius = CornerRadius(barCorner, barCorner)
            )
        }

        // Subtle Play-Triangle Core nestled inside the top center of the V
        if (morph > 0.15f) {
            val triAlpha = ((morph - 0.15f) / 0.85f).coerceIn(0f, 1f)
            val triRadius = w * 0.125f * (0.75f + 0.25f * triAlpha)
            val cx = w * 0.515f
            val cy = h * 0.38f

            val playPath = Path().apply {
                moveTo(cx - triRadius * 0.55f, cy - triRadius * 0.78f)
                lineTo(cx + triRadius * 0.95f, cy)
                lineTo(cx - triRadius * 0.55f, cy + triRadius * 0.78f)
                close()
            }

            drawPath(
                path = playPath,
                brush = brandGradient,
                alpha = 0.95f * triAlpha
            )
            drawPath(
                path = playPath,
                color = Color.White.copy(alpha = 0.55f * triAlpha),
                style = Stroke(width = (w * 0.018f).coerceAtLeast(1f))
            )
        }
    }
}

private data class BarSpec(
    val xFrac: Float,
    val waveHeightFrac: Float,
    val vCenterYFrac: Float,
    val vHeightFrac: Float
)

/**
 * Cinematic 1.8-second Liquid-Glass Opening Splash Animation:
 * - Skips immediately if offline so offline users enter their local vault right away.
 * - 0.0s - 0.6s: Equalizer bars ripple from center and morph into the glowing "V" emblem.
 * - 0.6s - 1.2s: Shockwave ring pulses outward while "VAN MUSIC" fades in with a shimmer sweep.
 * - 1.2s - 1.8s: Scales up slightly and dissolves smoothly over the pre-loaded Home screen.
 */
@Composable
fun VanSplashOverlay(
    isOnline: Boolean,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    val progress = remember { Animatable(0f) }

    LaunchedEffect(isOnline) {
        if (!isOnline) {
            onFinished()
            return@LaunchedEffect
        }
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 1800, easing = LinearEasing)
        )
        onFinished()
    }

    if (!isOnline) return

    val t = progress.value

    // Phase 1: 0.0s - 0.6s (0f..0.333f)
    val phase1Raw = (t / 0.333f).coerceIn(0f, 1f)
    val morph = FastOutSlowInEasing.transform(phase1Raw)
    val ripplePhase = (t * 2.8f)

    // Phase 2: 0.6s - 1.2s (0.333f..0.667f)
    val phase2 = ((t - 0.333f) / 0.334f).coerceIn(0f, 1f)
    val shockwaveRadiusFactor = 0.68f + 1.55f * FastOutSlowInEasing.transform(phase2)
    val shockwaveAlpha = if (t in 0.30f..0.72f) {
        (1f - ((t - 0.30f) / 0.42f)).coerceIn(0f, 1f) * 0.72f
    } else {
        0f
    }
    val wordmarkAlpha = ((t - 0.333f) / 0.25f).coerceIn(0f, 1f)
    val shimmerFraction = ((t - 0.38f) / 0.34f).coerceIn(-0.3f, 1.3f)

    // Phase 3: 1.2s - 1.8s (0.667f..1.0f)
    val phase3 = ((t - 0.667f) / 0.333f).coerceIn(0f, 1f)
    val dissolveEase = FastOutSlowInEasing.transform(phase3)
    val containerScale = 1f + 0.09f * dissolveEase
    val containerAlpha = 1f - dissolveEase

    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                alpha = containerAlpha
                scaleX = containerScale
                scaleY = containerScale
            }
            .background(VanBrandObsidian)
            .testTag("van_splash_overlay"),
        contentAlignment = Alignment.Center
    ) {
        // Soft ambient glowing liquid-glass orbs
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(VanBrandEmerald.copy(alpha = 0.24f), Color.Transparent),
                    center = Offset(w * 0.22f, h * 0.26f),
                    radius = w * 0.68f
                ),
                center = Offset(w * 0.22f, h * 0.26f),
                radius = w * 0.68f
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(VanBrandCyan.copy(alpha = 0.22f), Color.Transparent),
                    center = Offset(w * 0.80f, h * 0.38f),
                    radius = w * 0.62f
                ),
                center = Offset(w * 0.80f, h * 0.38f),
                radius = w * 0.62f
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(VanBrandViolet.copy(alpha = 0.24f), Color.Transparent),
                    center = Offset(w * 0.50f, h * 0.78f),
                    radius = w * 0.72f
                ),
                center = Offset(w * 0.50f, h * 0.78f),
                radius = w * 0.72f
            )
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier.size(180.dp),
                contentAlignment = Alignment.Center
            ) {
                // Phase 2 subtle shockwave ring pulsing outward
                if (shockwaveAlpha > 0.01f) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val ringRadius = (size.minDimension * 0.32f) * shockwaveRadiusFactor
                        drawCircle(
                            brush = Brush.linearGradient(
                                listOf(VanBrandEmerald, VanBrandCyan, VanBrandViolet)
                            ),
                            radius = ringRadius,
                            alpha = shockwaveAlpha,
                            style = Stroke(width = 3.dp.toPx() * (1f - phase2 * 0.55f))
                        )
                    }
                }

                VanMusicLogo(
                    size = 112.dp,
                    morphProgress = morph,
                    ripplePhase = ripplePhase,
                    showContainer = true
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Wordmark "VAN MUSIC" with crisp letter-spacing and shimmer sweep
            val shimmerBrush = Brush.linearGradient(
                colorStops = arrayOf(
                    0.0f to Color.White.copy(alpha = 0.82f),
                    (shimmerFraction - 0.16f).coerceIn(0f, 1f) to VanBrandEmerald,
                    shimmerFraction.coerceIn(0f, 1f) to Color.White,
                    (shimmerFraction + 0.16f).coerceIn(0f, 1f) to VanBrandViolet,
                    1.0f to Color.White.copy(alpha = 0.85f)
                ),
                start = Offset(0f, 0f),
                end = Offset(520f, 0f)
            )

            Text(
                text = "VAN MUSIC",
                style = TextStyle(
                    fontFamily = MaterialTheme.typography.headlineMedium.fontFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 26.sp,
                    letterSpacing = 7.sp,
                    brush = shimmerBrush
                ),
                modifier = Modifier.graphicsLayer { alpha = wordmarkAlpha }
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = "LIQUID AUDIO ENGINE",
                style = MaterialTheme.typography.labelSmall.copy(
                    letterSpacing = 3.5.sp,
                    color = VanBrandCyan.copy(alpha = 0.85f)
                ),
                modifier = Modifier.graphicsLayer { alpha = wordmarkAlpha * 0.9f }
            )
        }
    }
}

package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.SlowMotionVideo
import androidx.compose.material.icons.filled.SurroundSound
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.audio.EqPresetCatalog
import com.example.data.local.AudioFxSettings
import com.example.ui.components.SourcePlatformPill
import com.example.ui.components.VanMusicLogo
import com.example.ui.theme.AccentPreset
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VanThemeConfig
import com.example.ui.theme.VanThemeMode
import com.example.ui.theme.parseHexColorOrDefault
import com.example.ui.theme.vanGlassCard

@Composable
fun StudioScreen(
    themeConfig: VanThemeConfig,
    audioFx: AudioFxSettings,
    spectrumBands: List<Float>,
    onSelectThemeMode: (VanThemeMode) -> Unit,
    onSelectAccentPreset: (AccentPreset) -> Unit,
    onUpdateCustomTheme: (
        primaryHex: String,
        secondaryHex: String,
        glassBlur: Float,
        cardOpacity: Float,
        cornerRadius: Float,
        wallpaperUri: String?
    ) -> Unit,
    onSelectEqPreset: (String) -> Unit,
    onUpdateEqBand: (Int, Float) -> Unit,
    onToggleSlowedReverb: () -> Unit,
    onToggleNightcore: () -> Unit,
    onSetCrossfadeSeconds: (Int) -> Unit,
    onSetBassBoost: (Float) -> Unit,
    onToggleSpatialReverb: () -> Unit
) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary

    val wallpaperPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onUpdateCustomTheme(
                themeConfig.customPrimaryHex,
                themeConfig.customSecondaryHex,
                themeConfig.glassBlurIntensity,
                themeConfig.cardOpacity,
                themeConfig.cornerRadiusDp,
                uri.toString()
            )
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 176.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                VanMusicLogo(size = 44.dp)
                Column {
                    Text("VAN STUDIO", style = MaterialTheme.typography.labelMedium, color = primary)
                    Spacer(modifier = Modifier.height(2.dp))
                    Text("Themes & Pro Audio FX", style = MaterialTheme.typography.headlineMedium, color = TextPrimary)
                }
            }
        }

        // Live FFT Frequency Spectrum Visualizer
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .vanGlassCard(cornerRadius = 22.dp, elevated = true, accentGlow = primary)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.GraphicEq, contentDescription = null, tint = primary)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Live Spectrum Analyzer", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    }
                    SourcePlatformPill(audioFx.eqPresetName, primary)
                }

                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(78.dp)
                ) {
                    val count = spectrumBands.size.coerceAtLeast(1)
                    val gap = size.width / count
                    val barW = (gap * 0.56f).coerceAtLeast(4f)
                    for (i in 0 until count) {
                        val h = (size.height * spectrumBands[i]).coerceAtLeast(6f)
                        val barColor = if (i < count / 2) primary else secondary
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                listOf(barColor, barColor.copy(alpha = 0.28f))
                            ),
                            topLeft = Offset(x = i * gap, y = size.height - h),
                            size = Size(width = barW, height = h),
                            cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                        )
                    }
                }
            }
        }

        // Dynamic Theme Engine
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .vanGlassCard(cornerRadius = 24.dp, accentGlow = secondary)
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Palette, contentDescription = null, tint = secondary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Dynamic Theme Engine", style = MaterialTheme.typography.titleLarge, color = TextPrimary)
                }

                // 3 Theme Modes: Liquid Glass, Obsidian Dark, Custom Studio
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    VanThemeMode.entries.forEach { mode ->
                        val selected = themeConfig.mode == mode
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (selected) primary.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.05f))
                                .border(
                                    width = 1.dp,
                                    color = if (selected) primary else Color.White.copy(alpha = 0.10f),
                                    shape = RoundedCornerShape(16.dp)
                                )
                                .clickable { onSelectThemeMode(mode) }
                                .padding(horizontal = 14.dp, vertical = 12.dp)
                                .testTag("theme_mode_${mode.name}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(mode.displayName, style = MaterialTheme.typography.titleSmall, color = TextPrimary, fontWeight = FontWeight.Bold)
                                Text(mode.subtitle, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                            }
                            if (selected) {
                                SourcePlatformPill("Active", primary)
                            }
                        }
                    }
                }

                // Accent Presets (Electric Emerald, Neon Violet, Crimson, Cyber Gold)
                Text("Accent Color", style = MaterialTheme.typography.titleSmall, color = TextSecondary)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(AccentPreset.entries) { preset ->
                        val pColor = parseHexColorOrDefault(preset.primaryHex, primary)
                        val isSelected = themeConfig.accentPreset == preset && themeConfig.mode != VanThemeMode.CUSTOM
                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (isSelected) pColor.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.06f))
                                .border(
                                    1.dp,
                                    if (isSelected) pColor else Color.White.copy(alpha = 0.12f),
                                    CircleShape
                                )
                                .clickable { onSelectAccentPreset(preset) }
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                                .testTag("accent_preset_${preset.name}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(14.dp)
                                    .clip(CircleShape)
                                    .background(pColor)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(preset.displayName, style = MaterialTheme.typography.labelLarge, color = TextPrimary)
                        }
                    }
                }

                // Custom Theme Builder Controls
                if (themeConfig.mode == VanThemeMode.CUSTOM) {
                    var hexInput by remember(themeConfig.customPrimaryHex) { mutableStateOf(themeConfig.customPrimaryHex) }

                    OutlinedButton(
                        onClick = {
                            wallpaperPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Filled.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(if (themeConfig.wallpaperUri == null) "Upload Custom Wallpaper" else "Change Custom Wallpaper")
                    }

                    Text("Glass Blur Intensity: ${(themeConfig.glassBlurIntensity * 100).toInt()}%", style = MaterialTheme.typography.labelLarge, color = TextPrimary)
                    Slider(
                        value = themeConfig.glassBlurIntensity,
                        onValueChange = {
                            onUpdateCustomTheme(
                                themeConfig.customPrimaryHex,
                                themeConfig.customSecondaryHex,
                                it,
                                themeConfig.cardOpacity,
                                themeConfig.cornerRadiusDp,
                                themeConfig.wallpaperUri
                            )
                        }
                    )

                    Text("Card Opacity: ${(themeConfig.cardOpacity * 100).toInt()}%", style = MaterialTheme.typography.labelLarge, color = TextPrimary)
                    Slider(
                        value = themeConfig.cardOpacity,
                        valueRange = 0.06f..0.48f,
                        onValueChange = {
                            onUpdateCustomTheme(
                                themeConfig.customPrimaryHex,
                                themeConfig.customSecondaryHex,
                                themeConfig.glassBlurIntensity,
                                it,
                                themeConfig.cornerRadiusDp,
                                themeConfig.wallpaperUri
                            )
                        }
                    )

                    Text("Corner Radius: ${themeConfig.cornerRadiusDp.toInt()} dp", style = MaterialTheme.typography.labelLarge, color = TextPrimary)
                    Slider(
                        value = themeConfig.cornerRadiusDp,
                        valueRange = 8f..32f,
                        onValueChange = {
                            onUpdateCustomTheme(
                                themeConfig.customPrimaryHex,
                                themeConfig.customSecondaryHex,
                                themeConfig.glassBlurIntensity,
                                themeConfig.cardOpacity,
                                it,
                                themeConfig.wallpaperUri
                            )
                        }
                    )

                    OutlinedTextField(
                        value = hexInput,
                        onValueChange = { next ->
                            hexInput = next
                            if (next.matches(Regex("^#[0-9A-Fa-f]{6}$"))) {
                                onUpdateCustomTheme(
                                    next,
                                    themeConfig.customSecondaryHex,
                                    themeConfig.glassBlurIntensity,
                                    themeConfig.cardOpacity,
                                    themeConfig.cornerRadiusDp,
                                    themeConfig.wallpaperUri
                                )
                            }
                        },
                        label = { Text("Primary Accent Hex (e.g. #00F5A0)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        // Speed, Pitch & Smart DJ Crossfade DSP Controls
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .vanGlassCard(cornerRadius = 24.dp, accentGlow = primary)
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Real-Time Audio FX & AI DJ", style = MaterialTheme.typography.titleLarge, color = TextPrimary)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Filled.SlowMotionVideo, contentDescription = null, tint = secondary)
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text("Slowed + Reverb", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                            Text("0.82x dreamy speed & concert hall tail", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                        }
                    }
                    Switch(
                        checked = audioFx.slowedReverbEnabled,
                        onCheckedChange = { onToggleSlowedReverb() },
                        modifier = Modifier.testTag("switch_slowed_reverb")
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Filled.Bolt, contentDescription = null, tint = primary)
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text("Nightcore (Speed / Pitch)", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                            Text("1.24x upbeat tempo & bright pitch", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                        }
                    }
                    Switch(
                        checked = audioFx.nightcoreEnabled,
                        onCheckedChange = { onToggleNightcore() },
                        modifier = Modifier.testTag("switch_nightcore")
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Filled.SurroundSound, contentDescription = null, tint = secondary)
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text("Spatial Concert Hall", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                            Text("Wide stereo reverberation stage", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                        }
                    }
                    Switch(
                        checked = audioFx.spatialReverbEnabled,
                        onCheckedChange = { onToggleSpatialReverb() }
                    )
                }

                Text("Smart Crossfade: ${audioFx.crossfadeSeconds}s", style = MaterialTheme.typography.labelLarge, color = TextPrimary)
                Slider(
                    value = audioFx.crossfadeSeconds.toFloat(),
                    valueRange = 0f..12f,
                    steps = 11,
                    onValueChange = { onSetCrossfadeSeconds(it.toInt()) }
                )

                Text("Analog Bass Boost: ${(audioFx.bassBoostStrength * 100).toInt()}%", style = MaterialTheme.typography.labelLarge, color = TextPrimary)
                Slider(
                    value = audioFx.bassBoostStrength,
                    onValueChange = onSetBassBoost
                )
            }
        }

        // Pro 10-Band Equalizer
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .vanGlassCard(cornerRadius = 24.dp, accentGlow = primary)
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Equalizer, contentDescription = null, tint = primary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Pro 10-Band Equalizer", style = MaterialTheme.typography.titleLarge, color = TextPrimary)
                }

                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(EqPresetCatalog.presets.keys.toList()) { presetName ->
                        val selected = audioFx.eqPresetName == presetName
                        FilterChip(
                            selected = selected,
                            onClick = { onSelectEqPreset(presetName) },
                            label = { Text(presetName) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = primary,
                                selectedLabelColor = ObsidianBlack
                            ),
                            modifier = Modifier.testTag("eq_preset_$presetName")
                        )
                    }
                }

                EqPresetCatalog.bandFrequencies.forEachIndexed { idx, freq ->
                    val db = audioFx.bandLevelsDb.getOrElse(idx) { 0f }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = freq,
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary,
                            modifier = Modifier.width(36.dp)
                        )
                        Slider(
                            value = db,
                            valueRange = -12f..12f,
                            onValueChange = { onUpdateEqBand(idx, it) },
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "${if (db >= 0) "+" else ""}${db.toInt()}dB",
                            style = MaterialTheme.typography.labelSmall,
                            color = primary,
                            modifier = Modifier.width(42.dp)
                        )
                    }
                }
            }
        }

        // About Van Music & Resilient Audio Engine Card
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .vanGlassCard(cornerRadius = 24.dp, accentGlow = secondary)
                    .padding(18.dp)
                    .testTag("studio_about_van_music"),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    VanMusicLogo(size = 54.dp)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "VAN MUSIC",
                            style = MaterialTheme.typography.titleLarge,
                            color = TextPrimary,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = "Version 2.0 · 3-Tier Resilient Audio Engine",
                            style = MaterialTheme.typography.bodyMedium,
                            color = primary
                        )
                    }
                }
                Text(
                    text = "Streaming full-length tracks, remixes, slowed+reverb edits, and offline vaults via Media3 ExoPlayer, multi-source audio resolution, and adaptive YouTube fallback.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            }
        }
    }
}

package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.audio.PlayerUiState
import com.example.data.local.AudioFxSettings
import com.example.data.local.TrackEntity
import com.example.ui.components.SourcePlatformPill
import com.example.ui.components.TrackArtwork
import com.example.ui.components.formatDuration
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.parseHexColorOrDefault
import com.example.ui.theme.vanGlassCard
import kotlin.math.abs
import kotlin.math.sin

data class LrcLine(val timeMs: Long, val text: String)

fun parseLrcLyrics(lrc: String): List<LrcLine> {
    val regex = Regex("""\[(\d+):(\d+(?:\.\d+)?)\]\s*(.*)""")
    return lrc.lines().mapNotNull { line ->
        val match = regex.matchEntire(line.trim()) ?: return@mapNotNull null
        val min = match.groupValues[1].toLongOrNull() ?: 0L
        val sec = match.groupValues[2].toDoubleOrNull() ?: 0.0
        val text = match.groupValues[3]
        if (text.isBlank()) null else LrcLine(((min * 60.0 + sec) * 1000.0).toLong(), text)
    }
}

@Composable
fun NowPlayingSheet(
    playerState: PlayerUiState,
    audioFx: AudioFxSettings,
    onDismiss: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    onToggleShuffle: () -> Unit,
    onToggleRepeat: () -> Unit,
    onToggleLike: (TrackEntity) -> Unit,
    onSetSleepTimer: (Int?) -> Unit,
    onShareCardAction: (String) -> Unit
) {
    BackHandler { onDismiss() }

    val track = playerState.currentTrack ?: return
    val domColor by animateColorAsState(
        targetValue = parseHexColorOrDefault(track.dominantHex, MaterialTheme.colorScheme.primary),
        animationSpec = tween(600),
        label = "npDom"
    )
    val secColor by animateColorAsState(
        targetValue = parseHexColorOrDefault(track.secondaryHex, MaterialTheme.colorScheme.secondary),
        animationSpec = tween(600),
        label = "npSec"
    )

    var showLyrics by remember { mutableStateOf(false) }
    var showVisualizer by remember { mutableStateOf(false) }
    var showSleepDialog by remember { mutableStateOf(false) }
    var showShareCardDialog by remember { mutableStateOf(false) }

    val parsedLyrics = remember(track.lrcLyrics) { parseLrcLyrics(track.lrcLyrics) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        domColor.copy(alpha = 0.45f),
                        Color(0xFF0A0E1A),
                        secColor.copy(alpha = 0.25f),
                        ObsidianBlack
                    )
                )
            )
            .pointerInput(Unit) {
                detectVerticalDragGestures { _, dragAmount ->
                    if (dragAmount > 38f) onDismiss()
                }
            }
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 22.dp, vertical = 12.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("now_playing_collapse")
                ) {
                    Icon(
                        imageVector = Icons.Filled.KeyboardArrowDown,
                        contentDescription = "Minimize player",
                        tint = TextPrimary,
                        modifier = Modifier.size(30.dp)
                    )
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "PLAYING FROM ${track.sourcePlatform.uppercase()}",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )
                    Text(
                        text = track.album,
                        style = MaterialTheme.typography.labelLarge,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                IconButton(
                    onClick = { showShareCardDialog = true },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("now_playing_share_card")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Share,
                        contentDescription = "Share track card",
                        tint = TextPrimary
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Center Artwork OR Live Visualizer OR Synced Lyrics
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                if (showLyrics) {
                    val activeIdx = parsedLyrics.indexOfLast { it.timeMs <= playerState.positionMs }
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .vanGlassCard(cornerRadius = 24.dp, accentGlow = domColor)
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        item {
                            Text(
                                text = "SYNCED KARAOKE LYRICS · TAP LINE TO SEEK",
                                style = MaterialTheme.typography.labelSmall,
                                color = domColor
                            )
                        }
                        itemsIndexed(parsedLyrics) { idx, line ->
                            val isActive = idx == activeIdx
                            Text(
                                text = line.text,
                                style = if (isActive) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleMedium,
                                color = if (isActive) TextPrimary else TextMuted,
                                fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onSeekTo(line.timeMs) }
                                    .padding(vertical = 4.dp)
                            )
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.88f)
                            .aspectRatio(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        if (showVisualizer) {
                            CircularNeonVisualizer(
                                bands = playerState.spectrumBands,
                                primary = domColor,
                                secondary = secColor,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        TrackArtwork(
                            artworkResName = track.artworkResName,
                            artworkUri = track.artworkUri,
                            contentDescription = "${track.title} artwork",
                            modifier = Modifier
                                .fillMaxSize(if (showVisualizer) 0.72f else 1f)
                                .clip(RoundedCornerShape(if (showVisualizer) 180.dp else 28.dp)),
                            cornerRadius = if (showVisualizer) 180.dp else 28.dp
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Track Info + Like + Active DSP Badges
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.headlineMedium,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = track.artist,
                        style = MaterialTheme.typography.titleMedium,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                IconButton(
                    onClick = { onToggleLike(track) },
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(
                        imageVector = if (track.isLiked) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                        contentDescription = "Like track",
                        tint = if (track.isLiked) domColor else TextPrimary,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SourcePlatformPill("${track.bpm} BPM", domColor)
                if (audioFx.slowedReverbEnabled) {
                    SourcePlatformPill("Slowed + Reverb", secColor)
                } else if (audioFx.nightcoreEnabled) {
                    SourcePlatformPill("Nightcore 1.24x", secColor)
                }
                if (audioFx.eqPresetName != "Balanced") {
                    SourcePlatformPill("EQ: ${audioFx.eqPresetName}", domColor)
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Interactive Waveform Scrub Bar
            val progress = (playerState.positionMs.toFloat() / playerState.durationMs.coerceAtLeast(1L).toFloat())
                .coerceIn(0f, 1f)
            WaveformScrubBar(
                progress = progress,
                activeColor = domColor,
                onSeekFraction = { frac ->
                    onSeekTo((frac * playerState.durationMs).toLong())
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = formatDuration(playerState.positionMs),
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary
                )
                Text(
                    text = formatDuration(playerState.durationMs),
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Transport Controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onToggleShuffle,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(
                        imageVector = Icons.Filled.Shuffle,
                        contentDescription = "Shuffle",
                        tint = if (playerState.isShuffleEnabled) domColor else TextMuted
                    )
                }

                IconButton(
                    onClick = onSkipPrevious,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(
                        imageVector = Icons.Filled.SkipPrevious,
                        contentDescription = "Previous track",
                        tint = TextPrimary,
                        modifier = Modifier.size(36.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .size(68.dp)
                        .clip(CircleShape)
                        .background(domColor)
                        .clickable(onClick = onTogglePlayPause)
                        .testTag("now_playing_play_pause"),
                    contentAlignment = Alignment.Center
                ) {
                    if (playerState.isBuffering) {
                        androidx.compose.material3.CircularProgressIndicator(
                            modifier = Modifier.size(30.dp),
                            strokeWidth = 3.dp,
                            color = ObsidianBlack
                        )
                    } else {
                        Icon(
                            imageVector = if (playerState.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = if (playerState.isPlaying) "Pause" else "Play",
                            tint = ObsidianBlack,
                            modifier = Modifier.size(36.dp)
                        )
                    }
                }

                IconButton(
                    onClick = onSkipNext,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(
                        imageVector = Icons.Filled.SkipNext,
                        contentDescription = "Next track",
                        tint = TextPrimary,
                        modifier = Modifier.size(36.dp)
                    )
                }

                IconButton(
                    onClick = onToggleRepeat,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(
                        imageVector = Icons.Filled.RepeatOne,
                        contentDescription = "Repeat one",
                        tint = if (playerState.isRepeatOne) domColor else TextMuted
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Bottom utility pills: Lyrics, Circular Visualizer, Sleep Timer
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                Surface(
                    shape = CircleShape,
                    color = if (showLyrics) domColor.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.08f),
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable { showLyrics = !showLyrics }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Lyrics,
                            contentDescription = "Synced Lyrics",
                            tint = if (showLyrics) domColor else TextSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Lyrics", style = MaterialTheme.typography.labelLarge, color = TextPrimary)
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = if (showVisualizer) secColor.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.08f),
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable {
                            showLyrics = false
                            showVisualizer = !showVisualizer
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.GraphicEq,
                            contentDescription = "Visualizer",
                            tint = if (showVisualizer) secColor else TextSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Pulse", style = MaterialTheme.typography.labelLarge, color = TextPrimary)
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = if (playerState.sleepTimerMinutesRemaining != null) domColor.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.08f),
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable { showSleepDialog = true }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Bedtime,
                            contentDescription = "Sleep Timer",
                            tint = if (playerState.sleepTimerMinutesRemaining != null) domColor else TextSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = playerState.sleepTimerMinutesRemaining?.let { "${it}m" } ?: "Sleep",
                            style = MaterialTheme.typography.labelLarge,
                            color = TextPrimary
                        )
                    }
                }
            }
        }
    }

    if (showSleepDialog) {
        AlertDialog(
            onDismissRequest = { showSleepDialog = false },
            title = { Text("Sleep Timer") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(10, 20, 30, 45, 60).forEach { mins ->
                        TextButton(
                            onClick = {
                                onSetSleepTimer(mins)
                                showSleepDialog = false
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Pause playback in $mins minutes")
                        }
                    }
                    if (playerState.sleepTimerMinutesRemaining != null) {
                        TextButton(
                            onClick = {
                                onSetSleepTimer(null)
                                showSleepDialog = false
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Turn off sleep timer", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSleepDialog = false }) { Text("Close") }
            }
        )
    }

    if (showShareCardDialog) {
        val quote = parsedLyrics.firstOrNull()?.text ?: "${track.title} — ${track.artist}"
        AlertDialog(
            onDismissRequest = { showShareCardDialog = false },
            title = { Text("Share Lyric Card") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(Brush.linearGradient(listOf(domColor.copy(alpha = 0.7f), secColor.copy(alpha = 0.6f))))
                        .padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    TrackArtwork(
                        artworkResName = track.artworkResName,
                        artworkUri = track.artworkUri,
                        contentDescription = track.title,
                        modifier = Modifier.size(92.dp),
                        cornerRadius = 16.dp
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "\"$quote\"",
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "${track.title} · ${track.artist} · VAN MUSIC",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.85f)
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    onShareCardAction("${track.title} by ${track.artist} — \"$quote\" #VanMusic")
                    showShareCardDialog = false
                }) {
                    Text("Share")
                }
            },
            dismissButton = {
                TextButton(onClick = { showShareCardDialog = false }) { Text("Close") }
            }
        )
    }
}

@Composable
private fun WaveformScrubBar(
    progress: Float,
    activeColor: Color,
    onSeekFraction: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    Canvas(
        modifier = modifier
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val frac = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                    onSeekFraction(frac)
                }
            }
    ) {
        val barCount = 46
        val gap = size.width / barCount
        val barW = (gap * 0.54f).coerceAtLeast(3f)
        for (i in 0 until barCount) {
            val frac = i.toFloat() / barCount.toFloat()
            val hNorm = 0.28f + 0.68f * abs(sin(i * 0.62f))
            val barH = size.height * hNorm
            val top = (size.height - barH) / 2f
            val color = if (frac <= progress) activeColor else Color.White.copy(alpha = 0.24f)
            drawRoundRect(
                color = color,
                topLeft = Offset(x = i * gap, y = top),
                size = Size(width = barW, height = barH),
                cornerRadius = CornerRadius(barW / 2f, barW / 2f)
            )
        }
    }
}

@Composable
private fun CircularNeonVisualizer(
    bands: List<Float>,
    primary: Color,
    secondary: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val baseRadius = size.minDimension * 0.37f
        val count = bands.size.coerceAtLeast(1)
        for (i in 0 until count) {
            val angleRad = (i.toFloat() / count.toFloat()) * (2.0 * Math.PI)
            val amp = bands[i] * (size.minDimension * 0.13f)
            val startX = center.x + (kotlin.math.cos(angleRad) * baseRadius).toFloat()
            val startY = center.y + (kotlin.math.sin(angleRad) * baseRadius).toFloat()
            val endX = center.x + (kotlin.math.cos(angleRad) * (baseRadius + amp)).toFloat()
            val endY = center.y + (kotlin.math.sin(angleRad) * (baseRadius + amp)).toFloat()
            val strokeColor = if (i % 2 == 0) primary else secondary
            drawLine(
                color = strokeColor.copy(alpha = 0.85f),
                start = Offset(startX, startY),
                end = Offset(endX, endY),
                strokeWidth = 6f,
                cap = androidx.compose.ui.graphics.StrokeCap.Round
            )
        }
    }
}

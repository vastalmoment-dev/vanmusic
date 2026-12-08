package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Equalizer
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.audio.PlayerUiState
import com.example.data.local.TrackEntity
import com.example.ui.theme.LocalVanTheme
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.parseHexColorOrDefault

enum class VanTab(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    HOME("home", "Home", Icons.Filled.Home, Icons.Outlined.Home),
    RADAR("radar", "Search", Icons.Filled.Search, Icons.Outlined.Search),
    LIBRARY("library", "Library", Icons.Filled.LibraryMusic, Icons.Outlined.LibraryMusic),
    STUDIO("studio", "Van Studio", Icons.Filled.Equalizer, Icons.Outlined.Equalizer)
}

/**
 * Persistent floating Mini-Player pill sitting gracefully above the translucent bottom navigation bar.
 * Features spinning/pulsing album art, dynamic color-extracted glow, play/pause, and quick-like.
 */
@Composable
fun PersistentMiniPlayer(
    playerState: PlayerUiState,
    onExpandNowPlaying: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onToggleLike: (TrackEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val track = playerState.currentTrack ?: return
    val vanTheme = LocalVanTheme.current

    val glowPrimary by animateColorAsState(
        targetValue = parseHexColorOrDefault(track.dominantHex, MaterialTheme.colorScheme.primary),
        animationSpec = tween(600),
        label = "miniGlow1"
    )
    val glowSecondary by animateColorAsState(
        targetValue = parseHexColorOrDefault(track.secondaryHex, MaterialTheme.colorScheme.secondary),
        animationSpec = tween(600),
        label = "miniGlow2"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "miniSpin")
    val spinAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 9000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "spin"
    )
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.05f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    val shape = RoundedCornerShape(28.dp)
    val bgBrush = if (vanTheme.isObsidian) {
        Brush.horizontalGradient(
            listOf(
                glowPrimary.copy(alpha = 0.24f),
                Color(0xFF16161C),
                glowSecondary.copy(alpha = 0.16f)
            )
        )
    } else {
        Brush.horizontalGradient(
            listOf(
                glowPrimary.copy(alpha = 0.34f),
                Color(0xD6121828),
                glowSecondary.copy(alpha = 0.26f)
            )
        )
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .clip(shape)
            .background(bgBrush)
            .border(
                width = 1.dp,
                brush = Brush.horizontalGradient(
                    listOf(
                        glowPrimary.copy(alpha = 0.55f),
                        Color.White.copy(alpha = 0.20f),
                        glowSecondary.copy(alpha = 0.45f)
                    )
                ),
                shape = shape
            )
            .clickable(onClick = onExpandNowPlaying)
            .testTag("persistent_mini_player")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .scale(if (playerState.isPlaying) pulseScale else 1f)
                    .rotate(if (playerState.isPlaying) spinAngle else 0f)
            ) {
                TrackArtwork(
                    artworkResName = track.artworkResName,
                    artworkUri = track.artworkUri,
                    contentDescription = "${track.title} spinning disc",
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape),
                    cornerRadius = 22.dp
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${track.artist} · ${track.sourcePlatform}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            IconButton(
                onClick = { onToggleLike(track) },
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("mini_player_like_button")
            ) {
                Icon(
                    imageVector = if (track.isLiked) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                    contentDescription = if (track.isLiked) "Remove from likes" else "Like track",
                    tint = if (track.isLiked) glowPrimary else TextPrimary
                )
            }

            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(glowPrimary)
                    .clickable(onClick = onTogglePlayPause)
                    .testTag("mini_player_play_pause"),
                contentAlignment = Alignment.Center
            ) {
                if (playerState.isBuffering) {
                    androidx.compose.material3.CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.2.dp,
                        color = ObsidianBlack
                    )
                } else {
                    Icon(
                        imageVector = if (playerState.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = if (playerState.isPlaying) "Pause" else "Play",
                        tint = ObsidianBlack,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        }

        val progress = (playerState.positionMs.toFloat() / playerState.durationMs.coerceAtLeast(1L).toFloat())
            .coerceIn(0f, 1f)
        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .height(2.5.dp)
                .clip(CircleShape),
            color = glowPrimary,
            trackColor = Color.White.copy(alpha = 0.14f)
        )
        Spacer(modifier = Modifier.height(3.dp))
    }
}

/**
 * Translucent Spotify-inspired bottom navigation bar respecting system navigation bar insets.
 */
@Composable
fun VanBottomNavigationBar(
    selectedTab: VanTab,
    onSelectTab: (VanTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val vanTheme = LocalVanTheme.current
    val primary = MaterialTheme.colorScheme.primary

    val barBackground = if (vanTheme.isObsidian) {
        Color(0xF208080A)
    } else {
        Color(0xCC0B101E)
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(
                brush = Brush.verticalGradient(
                    listOf(
                        barBackground.copy(alpha = 0.88f),
                        barBackground.copy(alpha = 0.98f)
                    )
                )
            )
            .border(
                width = 0.75.dp,
                color = Color.White.copy(alpha = if (vanTheme.isObsidian) 0.08f else 0.18f)
            )
            .navigationBarsPadding()
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceAround,
        verticalAlignment = Alignment.CenterVertically
    ) {
        VanTab.entries.forEach { tab ->
            val selected = tab == selectedTab
            Column(
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { onSelectTab(tab) }
                    .padding(vertical = 6.dp)
                    .testTag("nav_tab_${tab.route}"),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (selected) primary.copy(alpha = 0.18f) else Color.Transparent)
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                        contentDescription = tab.label,
                        tint = if (selected) primary else TextMuted,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = tab.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (selected) TextPrimary else TextMuted,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                    maxLines = 1
                )
            }
        }
    }
}

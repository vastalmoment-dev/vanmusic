package com.example.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.audio.DetectedSocialLink
import com.example.data.audio.HomeCategoryCatalog
import com.example.data.local.FollowedArtistEntity
import com.example.data.local.PlaylistWithTracks
import com.example.data.local.TrackEntity
import com.example.ui.components.SourcePlatformPill
import com.example.ui.components.TrackArtwork
import com.example.ui.components.VanMusicLogo
import com.example.ui.components.formatDuration
import com.example.ui.theme.LocalVanTheme
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.parseHexColorOrDefault
import com.example.ui.theme.vanGlassCard
import java.util.Calendar

@Composable
fun HomeScreen(
    allTracks: List<TrackEntity>,
    playlists: List<PlaylistWithTracks>,
    followedArtists: List<FollowedArtistEntity>,
    selectedCategory: String,
    isOnline: Boolean,
    isSyncingCatalog: Boolean,
    downloadingTrackIds: Set<String>,
    currentTrackId: String?,
    detectedClipboardLink: DetectedSocialLink?,
    onSelectCategory: (String) -> Unit,
    onSyncCatalog: () -> Unit,
    onPlayTrack: (TrackEntity, List<TrackEntity>?) -> Unit,
    onDownloadOrSaveToPlaylist: (TrackEntity, String?) -> Unit,
    onToggleFollowArtist: (String) -> Unit,
    onExtractClipboardLink: (String) -> Unit,
    onDismissClipboardLink: () -> Unit,
    onOpenStudio: () -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenRadar: () -> Unit
) {
    val vanTheme = LocalVanTheme.current
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary

    var trackForSaveSheet by remember { mutableStateOf<TrackEntity?>(null) }

    val greeting = remember {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        when (hour) {
            in 5..11 -> "Good morning"
            in 12..16 -> "Good afternoon"
            in 17..21 -> "Good evening"
            else -> "Late night waves"
        }
    }

    // In Offline Mode, immediately prioritize & show only downloaded/local offline tracks
    val visibleTracks = remember(allTracks, isOnline) {
        if (isOnline) allTracks else allTracks.filter { it.isOfflineSaved }
    }

    val categoryFilteredTracks = remember(visibleTracks, selectedCategory) {
        if (selectedCategory == "All") visibleTracks
        else visibleTracks.filter {
            it.categoryTag.equals(selectedCategory, ignoreCase = true) ||
                it.moodTag.equals(selectedCategory, ignoreCase = true)
        }
    }

    val jumpBackTracks = remember(categoryFilteredTracks, visibleTracks) {
        (categoryFilteredTracks.ifEmpty { visibleTracks }).take(6)
    }

    val categoriesToShow = remember(selectedCategory) {
        if (selectedCategory == "All") {
            HomeCategoryCatalog.categories.filter { it != "All" }
        } else {
            listOf(selectedCategory)
        }
    }

    val followedSet = remember(followedArtists) {
        followedArtists.map { it.artistName.lowercase() }.toSet()
    }

    val radarTracks = remember(visibleTracks) {
        visibleTracks.filter { it.isRecentlyIdentified || it.sourcePlatform == "Van Radar" }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 176.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // Header with VanMusicLogo, Greeting, Live Sync button, and Theme Mode Pill
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    VanMusicLogo(size = 42.dp)
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isOnline) "VAN MUSIC" else "VAN MUSIC · OFFLINE",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isOnline) primary else secondary
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = greeting,
                            style = MaterialTheme.typography.headlineSmall,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IconButton(
                        onClick = onSyncCatalog,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("home_sync_feed_button")
                    ) {
                        if (isSyncingCatalog) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = primary
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = "Sync Live Catalog",
                                tint = TextPrimary
                            )
                        }
                    }

                    Surface(
                        shape = CircleShape,
                        color = primary.copy(alpha = 0.16f),
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable(onClick = onOpenStudio)
                            .testTag("home_theme_pill")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AutoAwesome,
                                contentDescription = "Van Studio Theme",
                                tint = primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = vanTheme.config.mode.displayName,
                                style = MaterialTheme.typography.labelLarge,
                                color = TextPrimary
                            )
                        }
                    }
                }
            }
        }

        // Quick Search Bar Pill (1-tap jump to Fast Live Search)
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .vanGlassCard(cornerRadius = 18.dp, elevated = false, accentGlow = primary)
                    .clickable(onClick = onOpenRadar)
                    .padding(horizontal = 14.dp, vertical = 12.dp)
                    .testTag("home_quick_search_bar"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Filled.Search,
                    contentDescription = "Search & Van Radar",
                    tint = primary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "Search any song, remix, Slowed + Reverb, or artist...",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Offline Mode Status Card
        if (!isOnline) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .vanGlassCard(cornerRadius = 18.dp, elevated = true, accentGlow = secondary)
                        .clickable(onClick = onOpenLibrary)
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.CloudOff, contentDescription = null, tint = secondary)
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Offline Mode Active",
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Showing ${visibleTracks.size} downloaded songs & saved playlists.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                    }
                    OutlinedButton(onClick = onOpenLibrary) {
                        Text("Library")
                    }
                }
            }
        }

        // Browsable Category Chips
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(HomeCategoryCatalog.categories) { category ->
                    val selected = category == selectedCategory
                    FilterChip(
                        selected = selected,
                        onClick = { onSelectCategory(category) },
                        label = { Text(category) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = primary,
                            selectedLabelColor = ObsidianBlack,
                            containerColor = Color.White.copy(alpha = 0.07f),
                            labelColor = TextPrimary
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = selected,
                            borderColor = Color.White.copy(alpha = 0.14f),
                            selectedBorderColor = primary
                        ),
                        modifier = Modifier.testTag("category_chip_$category")
                    )
                }
            }
        }

        // Smart Clipboard Detection Toast Banner
        if (detectedClipboardLink != null) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .vanGlassCard(cornerRadius = 18.dp, elevated = true, accentGlow = primary)
                        .padding(14.dp)
                        .testTag("clipboard_detected_banner"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(primary.copy(alpha = 0.20f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Filled.Link, contentDescription = null, tint = primary)
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = detectedClipboardLink.displayHint,
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary
                        )
                        Text(
                            text = detectedClipboardLink.rawUrl,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = { onExtractClipboardLink(detectedClipboardLink.rawUrl) },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Grab")
                    }
                    IconButton(
                        onClick = onDismissClipboardLink,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(Icons.Filled.Close, contentDescription = "Dismiss link", tint = TextSecondary)
                    }
                }
            }
        }

        // Empty / Loading State when first syncing live catalog
        if (visibleTracks.isEmpty()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .vanGlassCard(cornerRadius = 22.dp, accentGlow = primary)
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (isSyncingCatalog) {
                        CircularProgressIndicator(color = primary)
                        Text(
                            text = "Fetching live Afrobeats, K-Pop, Phonk, Hip-Hop & Trending tracks...",
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.CloudOff,
                            contentDescription = null,
                            tint = secondary,
                            modifier = Modifier.size(36.dp)
                        )
                        Text(
                            text = if (isOnline) "Tap Refresh to load live tracks" else "No offline tracks downloaded yet",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        Button(onClick = onSyncCatalog) {
                            Text("Sync Live Catalog")
                        }
                    }
                }
            }
        }

        // Release Radar / Followed Artists Drop Alert Bar
        if (followedArtists.isNotEmpty()) {
            item {
                val latestFollow = followedArtists.first()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .vanGlassCard(cornerRadius = 18.dp, accentGlow = secondary)
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(secondary.copy(alpha = 0.20f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.NotificationsActive,
                            contentDescription = "Release Radar Alert",
                            tint = secondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Release Radar · ${followedArtists.size} Followed",
                            style = MaterialTheme.typography.labelLarge,
                            color = TextPrimary
                        )
                        Text(
                            text = "${latestFollow.artistName}: ${latestFollow.latestDropTitle ?: "Tracking new drops"}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    SourcePlatformPill("Auto-Sync", secondary)
                }
            }
        }

        // Jump Back In (2x3 Compact Grid)
        if (jumpBackTracks.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Jump Back In",
                        style = MaterialTheme.typography.titleLarge,
                        color = TextPrimary
                    )
                    val rows = jumpBackTracks.chunked(2)
                    rows.forEach { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            pair.forEach { track ->
                                val isCurrent = track.id == currentTrackId
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .vanGlassCard(
                                            cornerRadius = 14.dp,
                                            elevated = isCurrent,
                                            accentGlow = if (isCurrent) primary else null
                                        )
                                        .clickable { onPlayTrack(track, jumpBackTracks) }
                                        .padding(6.dp)
                                        .testTag("jump_back_card_${track.id}"),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    TrackArtwork(
                                        artworkResName = track.artworkResName,
                                        artworkUri = track.artworkUri,
                                        contentDescription = track.title,
                                        modifier = Modifier.size(48.dp),
                                        cornerRadius = 10.dp
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = track.title,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = if (isCurrent) primary else TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = formatDuration(track.durationMs),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = TextSecondary
                                        )
                                    }
                                }
                            }
                            if (pair.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }

        // Categorized Carousels (Full-Length Durations + One-Tap + Save/Download + Artist Follow)
        items(categoriesToShow, key = { "cat_$it" }) { catName ->
            val catTracks = remember(visibleTracks, catName) {
                visibleTracks.filter {
                    it.categoryTag.equals(catName, ignoreCase = true) ||
                        it.moodTag.equals(catName, ignoreCase = true)
                }
            }
            if (catTracks.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = catName,
                            style = MaterialTheme.typography.titleLarge,
                            color = TextPrimary
                        )
                        Text(
                            text = "${catTracks.size} tracks",
                            style = MaterialTheme.typography.labelMedium,
                            color = primary
                        )
                    }

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(catTracks, key = { "${catName}_${it.id}" }) { track ->
                            val glow = parseHexColorOrDefault(track.dominantHex, primary)
                            val isFollowed = followedSet.contains(track.artist.lowercase())
                            val isDownloading = downloadingTrackIds.contains(track.id)

                            Column(
                                modifier = Modifier
                                    .width(178.dp)
                                    .vanGlassCard(cornerRadius = 20.dp, accentGlow = glow)
                                    .clickable { onPlayTrack(track, catTracks) }
                                    .padding(10.dp)
                                    .testTag("carousel_card_${track.id}")
                            ) {
                                Box(modifier = Modifier.size(158.dp)) {
                                    TrackArtwork(
                                        artworkResName = track.artworkResName,
                                        artworkUri = track.artworkUri,
                                        contentDescription = track.title,
                                        modifier = Modifier.fillMaxSize(),
                                        cornerRadius = 15.dp
                                    )
                                    // Duration pill at top-start
                                    Surface(
                                        shape = CircleShape,
                                        color = Color.Black.copy(alpha = 0.72f),
                                        modifier = Modifier
                                            .align(Alignment.TopStart)
                                            .padding(6.dp)
                                    ) {
                                        Text(
                                            text = formatDuration(track.durationMs),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = TextPrimary,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }

                                    // One-tap Save to Playlist / Download Offline button
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(6.dp)
                                            .size(32.dp)
                                            .clip(CircleShape)
                                            .background(Color.Black.copy(alpha = 0.72f))
                                            .clickable { trackForSaveSheet = track }
                                            .testTag("one_tap_save_${track.id}"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (isDownloading) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(16.dp),
                                                strokeWidth = 2.dp,
                                                color = glow
                                            )
                                        } else {
                                            Icon(
                                                imageVector = if (track.isOfflineSaved) Icons.Filled.DownloadDone else Icons.Filled.Add,
                                                contentDescription = if (track.isOfflineSaved) "Saved offline" else "Save to playlist or download",
                                                tint = if (track.isOfflineSaved) glow else TextPrimary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }

                                    // Play pill
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .padding(8.dp)
                                            .size(36.dp)
                                            .clip(CircleShape)
                                            .background(glow),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.PlayArrow,
                                            contentDescription = "Stream ${track.title}",
                                            tint = ObsidianBlack,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(8.dp))
                                SourcePlatformPill(label = track.sourcePlatform, accent = glow)
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = track.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = TextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = track.artist,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Icon(
                                        imageVector = if (isFollowed) Icons.Filled.Check else Icons.Filled.PersonAdd,
                                        contentDescription = if (isFollowed) "Following ${track.artist}" else "Follow ${track.artist}",
                                        tint = if (isFollowed) primary else TextSecondary,
                                        modifier = Modifier
                                            .size(18.dp)
                                            .clip(CircleShape)
                                            .clickable { onToggleFollowArtist(track.artist) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Recently Identified via Van Radar
        if (radarTracks.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Recently Identified",
                            style = MaterialTheme.typography.titleLarge,
                            color = TextPrimary
                        )
                        Surface(
                            shape = CircleShape,
                            color = secondary.copy(alpha = 0.16f),
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable(onClick = onOpenRadar)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Radar,
                                    contentDescription = "Open Van Radar",
                                    tint = secondary,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Van Radar", style = MaterialTheme.typography.labelSmall, color = secondary)
                            }
                        }
                    }

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(radarTracks, key = { "rad_${it.id}" }) { track ->
                            Column(
                                modifier = Modifier
                                    .width(138.dp)
                                    .vanGlassCard(cornerRadius = 18.dp)
                                    .clickable { onPlayTrack(track, radarTracks) }
                                    .padding(10.dp)
                            ) {
                                TrackArtwork(
                                    artworkResName = track.artworkResName,
                                    artworkUri = track.artworkUri,
                                    contentDescription = track.title,
                                    modifier = Modifier.size(118.dp),
                                    cornerRadius = 14.dp
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = track.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = track.artist,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // One-Tap Save to Playlist & Download Offline Dialog
    trackForSaveSheet?.let { track ->
        AlertDialog(
            onDismissRequest = { trackForSaveSheet = null },
            title = { Text("Save \"${track.title}\"", maxLines = 1, overflow = TextOverflow.Ellipsis) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = {
                            onDownloadOrSaveToPlaylist(track, null)
                            trackForSaveSheet = null
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(if (track.isOfflineSaved) "Already Saved Offline" else "Download Full Track Offline")
                    }

                    Text("Or save directly to a playlist:", style = MaterialTheme.typography.labelLarge, color = TextSecondary)
                    playlists.forEach { pl ->
                        FilterChip(
                            selected = false,
                            onClick = {
                                onDownloadOrSaveToPlaylist(track, pl.playlist.id)
                                trackForSaveSheet = null
                            },
                            label = { Text(pl.playlist.name) },
                            leadingIcon = { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = null, modifier = Modifier.size(18.dp)) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { trackForSaveSheet = null }) { Text("Close") }
            }
        )
    }
}

package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.local.PlaylistWithTracks
import com.example.data.local.RadarQueueEntity
import com.example.data.local.TrackEntity
import com.example.ui.ExtractionUiState
import com.example.ui.RadarUiState
import com.example.ui.components.SourcePlatformPill
import com.example.ui.components.TrackArtwork
import com.example.ui.components.formatDuration
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.vanGlassCard

@Composable
fun SearchRadarScreen(
    allTracks: List<TrackEntity>,
    playlists: List<PlaylistWithTracks>,
    searchQuery: String,
    liveSearchResults: List<TrackEntity>,
    isSearching: Boolean,
    isOnline: Boolean,
    recentSearches: List<String>,
    downloadingTrackIds: Set<String>,
    currentTrackId: String?,
    isPlaying: Boolean,
    extractionState: ExtractionUiState,
    radarState: RadarUiState,
    radarOfflineQueue: List<RadarQueueEntity>,
    onSearchQueryChange: (String) -> Unit,
    onSubmitSearch: (String) -> Unit,
    onClearSearch: () -> Unit,
    onPlayTrack: (TrackEntity, List<TrackEntity>?) -> Unit,
    onDownloadOrSaveToPlaylist: (TrackEntity, String?) -> Unit,
    onExtractUrl: (String) -> Unit,
    onStartRadar: () -> Unit,
    onSaveRadarOffline: (TrackEntity) -> Unit,
    onRetryQueuedSnippet: (RadarQueueEntity) -> Unit,
    onResetRadar: () -> Unit
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary

    var linkInput by remember { mutableStateOf("") }
    var micPermissionDenied by remember { mutableStateOf(false) }
    var trackForSaveSheet by remember { mutableStateOf<TrackEntity?>(null) }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            micPermissionDenied = false
            onStartRadar()
        } else {
            micPermissionDenied = true
        }
    }

    val localMatches = remember(allTracks, searchQuery, isOnline) {
        val q = searchQuery.trim()
        if (q.isBlank()) emptyList()
        else {
            val pool = if (isOnline) allTracks else allTracks.filter { it.isOfflineSaved }
            pool.filter {
                it.title.contains(q, ignoreCase = true) ||
                    it.artist.contains(q, ignoreCase = true) ||
                    it.album.contains(q, ignoreCase = true) ||
                    it.categoryTag.contains(q, ignoreCase = true)
            }
        }
    }

    val combinedSearchResults = remember(localMatches, liveSearchResults, allTracks) {
        val offlinePathMap = allTracks.associateBy { it.id }
        (localMatches + liveSearchResults)
            .distinctBy { "${it.artist.lowercase()}_${it.title.lowercase()}" }
            .map { item -> offlinePathMap[item.id] ?: item }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "radarPulse")
    val idleBreath by infiniteTransition.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(1600),
            repeatMode = RepeatMode.Reverse
        ),
        label = "breath"
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 176.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        item {
            Column {
                Text("FAST MUSIC SEARCH & RADAR", style = MaterialTheme.typography.labelMedium, color = primary)
                Spacer(modifier = Modifier.height(2.dp))
                Text("Search Any Track", style = MaterialTheme.typography.headlineMedium, color = TextPrimary)
            }
        }

        // Fast Live Search Field
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchQueryChange,
                    placeholder = { Text("Song, remix, Slowed + Reverb, artist, Phonk...") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = "Search", tint = primary) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(
                                onClick = onClearSearch,
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(Icons.Filled.Close, contentDescription = "Clear search", tint = TextSecondary)
                            }
                        }
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(
                        onSearch = {
                            keyboardController?.hide()
                            onSubmitSearch(searchQuery)
                        }
                    ),
                    shape = RoundedCornerShape(18.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = primary,
                        unfocusedBorderColor = Color.White.copy(alpha = 0.22f),
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("search_tracks_input")
                )

                if (isSearching) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(CircleShape),
                        color = primary,
                        trackColor = Color.White.copy(alpha = 0.12f)
                    )
                }

                // Quick-Search Chips (Recent + Instant Genres)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(recentSearches) { chip ->
                        FilterChip(
                            selected = searchQuery.equals(chip, ignoreCase = true),
                            onClick = {
                                keyboardController?.hide()
                                onSubmitSearch(chip)
                            },
                            label = { Text(chip) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = primary,
                                selectedLabelColor = ObsidianBlack,
                                containerColor = Color.White.copy(alpha = 0.08f),
                                labelColor = TextPrimary
                            ),
                            modifier = Modifier.testTag("quick_search_chip_$chip")
                        )
                    }
                }
            }
        }

        // Live & Offline Search Results
        if (searchQuery.isNotBlank()) {
            if (combinedSearchResults.isNotEmpty()) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${combinedSearchResults.size} Results",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        if (!isOnline) {
                            SourcePlatformPill("Offline Mode", secondary)
                        }
                    }
                }

                items(combinedSearchResults, key = { "sr_${it.id}" }) { track ->
                    val isCurrent = track.id == currentTrackId
                    val isDownloading = downloadingTrackIds.contains(track.id)

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .vanGlassCard(
                                cornerRadius = 16.dp,
                                elevated = isCurrent,
                                accentGlow = if (isCurrent) primary else null
                            )
                            .clickable { onPlayTrack(track, combinedSearchResults) }
                            .padding(horizontal = 10.dp, vertical = 10.dp)
                            .testTag("search_result_${track.id}"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(modifier = Modifier.size(54.dp)) {
                            TrackArtwork(
                                artworkResName = track.artworkResName,
                                artworkUri = track.artworkUri,
                                contentDescription = track.title,
                                modifier = Modifier.fillMaxSize(),
                                cornerRadius = 12.dp
                            )
                            if (isCurrent && isPlaying) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Color.Black.copy(alpha = 0.45f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Filled.GraphicEq, contentDescription = "Playing", tint = primary)
                                }
                            }
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = track.title,
                                style = MaterialTheme.typography.titleSmall,
                                color = if (isCurrent) primary else TextPrimary,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "${track.artist} · ${formatDuration(track.durationMs)}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            SourcePlatformPill(
                                label = if (track.isOfflineSaved) "Offline Ready" else track.sourcePlatform,
                                accent = if (track.isOfflineSaved) primary else secondary
                            )
                        }

                        IconButton(
                            onClick = { trackForSaveSheet = track },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("search_save_${track.id}")
                        ) {
                            if (isDownloading) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = primary)
                            } else {
                                Icon(
                                    imageVector = if (track.isOfflineSaved) Icons.Filled.DownloadDone else Icons.Filled.Add,
                                    contentDescription = "Save to playlist or download offline",
                                    tint = if (track.isOfflineSaved) primary else TextPrimary
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(primary)
                                .clickable { onPlayTrack(track, combinedSearchResults) },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PlayArrow,
                                contentDescription = "Play ${track.title}",
                                tint = ObsidianBlack,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            } else if (!isSearching) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .vanGlassCard(cornerRadius = 18.dp)
                            .padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = if (isOnline) "No tracks found for \"$searchQuery\"" else "Offline Mode · No downloaded tracks match \"$searchQuery\"",
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Try another artist/song name, use Van Radar below, or paste a social/media link.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }

        // Van Radar Centerpiece (Shazam-style audio recognition)
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .vanGlassCard(cornerRadius = 26.dp, elevated = true, accentGlow = secondary)
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Radar, contentDescription = null, tint = secondary)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Van Radar", style = MaterialTheme.typography.titleLarge, color = TextPrimary)
                    }
                    SourcePlatformPill("AudD + Offline Queue", secondary)
                }

                Spacer(modifier = Modifier.height(18.dp))

                val listeningAmp = (radarState as? RadarUiState.Listening)?.amplitude ?: 0f
                val ringScale = if (radarState is RadarUiState.Listening) 1f + listeningAmp * 0.35f else idleBreath

                Box(
                    modifier = Modifier
                        .size(164.dp)
                        .scale(ringScale),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(156.dp)
                            .clip(CircleShape)
                            .background(secondary.copy(alpha = 0.10f))
                            .border(1.dp, secondary.copy(alpha = 0.30f), CircleShape)
                    )
                    Box(
                        modifier = Modifier
                            .size(124.dp)
                            .clip(CircleShape)
                            .background(primary.copy(alpha = 0.16f))
                            .border(1.5.dp, primary.copy(alpha = 0.45f), CircleShape)
                    )
                    Box(
                        modifier = Modifier
                            .size(92.dp)
                            .clip(CircleShape)
                            .background(Brush.linearGradient(listOf(primary, secondary)))
                            .clickable {
                                val hasMic = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.RECORD_AUDIO
                                ) == PackageManager.PERMISSION_GRANTED
                                if (hasMic) {
                                    micPermissionDenied = false
                                    onStartRadar()
                                } else {
                                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            }
                            .testTag("van_radar_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (radarState is RadarUiState.Listening) Icons.Filled.GraphicEq else Icons.Filled.Mic,
                            contentDescription = "Tap to identify music with Van Radar",
                            tint = ObsidianBlack,
                            modifier = Modifier.size(40.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                when (radarState) {
                    RadarUiState.Idle -> {
                        Text(
                            text = "Tap to identify music around you",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = "Offline? Van Radar records a WAV snippet & queues it for identification.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                            textAlign = TextAlign.Center
                        )
                    }
                    is RadarUiState.Listening -> {
                        Text(
                            text = "Listening for acoustic fingerprint...",
                            style = MaterialTheme.typography.titleMedium,
                            color = primary
                        )
                        Text(
                            text = "Mic signal level: ${(radarState.amplitude * 100).toInt()}%",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary
                        )
                    }
                    is RadarUiState.Matched -> {
                        val match = radarState.result
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .vanGlassCard(cornerRadius = 18.dp, accentGlow = primary)
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TrackArtwork(
                                    artworkResName = match.track.artworkResName,
                                    artworkUri = match.track.artworkUri,
                                    contentDescription = match.track.title,
                                    modifier = Modifier.size(58.dp),
                                    cornerRadius = 12.dp
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    SourcePlatformPill("${match.confidencePercent}% Match · ${match.peakFrequencyHz.toInt()} Hz", primary)
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(match.track.title, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                                    Text(match.track.artist, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Button(
                                    onClick = { onSaveRadarOffline(match.track) },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Play & Save")
                                }
                                OutlinedButton(onClick = onResetRadar) {
                                    Text("Scan Again")
                                }
                            }
                        }
                    }
                    is RadarUiState.QueuedOffline -> {
                        Text(
                            text = "Offline Snippet Queued",
                            style = MaterialTheme.typography.titleMedium,
                            color = secondary
                        )
                        Text(
                            text = "Recorded ${radarState.snippet.durationSeconds}s WAV (${radarState.snippet.peakFrequencyHz.toInt()} Hz). Will identify when online.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                            textAlign = TextAlign.Center
                        )
                    }
                    is RadarUiState.MissingConfig -> {
                        Text(
                            text = "Setup Required for Live Recognition",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = radarState.setupMessage,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        OutlinedButton(onClick = onResetRadar) {
                            Text("Dismiss")
                        }
                    }
                    is RadarUiState.NoMatch -> {
                        Text(
                            text = "No Match Found",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        Text(
                            text = radarState.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        OutlinedButton(onClick = onResetRadar) {
                            Text("Try Again")
                        }
                    }
                }

                if (micPermissionDenied) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Microphone permission is required for live audio recognition. Tap the radar button to grant permission.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }

        // Universal Social Link-to-Audio Extractor ("Paste & Grab")
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .vanGlassCard(cornerRadius = 24.dp, accentGlow = primary)
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Link, contentDescription = null, tint = primary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Paste & Grab", style = MaterialTheme.typography.titleLarge, color = TextPrimary)
                }
                Text(
                    text = "Extract audio from YouTube, direct MP3/M4A/WAV links, or TikTok/Instagram/SoundCloud via your configured extractor backend.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )

                OutlinedTextField(
                    value = linkInput,
                    onValueChange = { linkInput = it },
                    placeholder = { Text("https://youtu.be/... or direct .mp3 URL") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    trailingIcon = {
                        IconButton(
                            onClick = {
                                linkInput = clipboardManager.getText()?.text.orEmpty()
                            },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.Filled.ContentPaste, contentDescription = "Paste from clipboard", tint = primary)
                        }
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = primary,
                        unfocusedBorderColor = Color.White.copy(alpha = 0.22f),
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("paste_grab_url_input")
                )

                Button(
                    onClick = { onExtractUrl(linkInput) },
                    enabled = linkInput.isNotBlank() && extractionState !is ExtractionUiState.Extracting,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("paste_grab_extract_button")
                ) {
                    if (extractionState is ExtractionUiState.Extracting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = ObsidianBlack
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Extracting ${extractionState.platform}...")
                    } else {
                        Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Extract & Save Offline")
                    }
                }

                if (extractionState is ExtractionUiState.Error) {
                    Text(
                        text = extractionState.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        }

        // Offline Radar Queue section
        if (radarOfflineQueue.isNotEmpty()) {
            item {
                Text(
                    text = "Offline Radar Queue (${radarOfflineQueue.size})",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary
                )
            }
            items(radarOfflineQueue, key = { "oq_${it.id}" }) { snippet ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .vanGlassCard(cornerRadius = 16.dp)
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.CloudOff, contentDescription = null, tint = secondary)
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Recorded ${snippet.durationSeconds}s Audio Snippet",
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary
                        )
                        Text(
                            text = "Peak ${snippet.peakFrequencyHz.toInt()} Hz · ${snippet.status}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    OutlinedButton(onClick = { onRetryQueuedSnippet(snippet) }) {
                        Text("Identify")
                    }
                }
            }
        }
    }

    // One-Tap Save to Playlist & Download Offline Dialog for Search Results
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

package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.PlaylistWithTracks
import com.example.data.local.TrackEntity
import com.example.ui.components.SourcePlatformPill
import com.example.ui.components.TrackArtwork
import com.example.ui.components.TrackRowItem
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.vanGlassCard

@Composable
fun LibraryScreen(
    allTracks: List<TrackEntity>,
    playlists: List<PlaylistWithTracks>,
    currentTrackId: String?,
    isPlaying: Boolean,
    onPlayTrack: (TrackEntity, List<TrackEntity>?) -> Unit,
    onToggleLike: (TrackEntity) -> Unit,
    onCreatePlaylist: (String, String, String?) -> Unit,
    onAddTrackToPlaylist: (String, TrackEntity) -> Unit,
    onReorderPlaylistTracks: (String, List<String>) -> Unit,
    onDownloadTrackOffline: (TrackEntity) -> Unit,
    onImportLocalUris: (List<Uri>) -> Unit,
    onExportRingtone: (TrackEntity, Int, Int) -> Unit
) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary

    var selectedPlaylistId by remember { mutableStateOf<String?>(null) }
    var showCreatePlaylistDialog by remember { mutableStateOf(false) }
    var trackForOptions by remember { mutableStateOf<TrackEntity?>(null) }
    var trackForRingtone by remember { mutableStateOf<TrackEntity?>(null) }

    // SAF zero-broad-permission audio file importer
    val audioPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) onImportLocalUris(uris)
    }

    val activePlaylist = remember(playlists, selectedPlaylistId) {
        playlists.firstOrNull { it.playlist.id == selectedPlaylistId }
    }
    val displayedTracks = remember(allTracks, activePlaylist) {
        activePlaylist?.tracks?.ifEmpty { allTracks } ?: allTracks
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 176.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("YOUR LIBRARY", style = MaterialTheme.typography.labelMedium, color = primary)
                    Spacer(modifier = Modifier.height(2.dp))
                    Text("Offline Vault", style = MaterialTheme.typography.headlineMedium, color = TextPrimary)
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { audioPickerLauncher.launch(arrayOf("audio/*")) },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier.testTag("import_local_audio_button")
                    ) {
                        Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Import")
                    }

                    Button(
                        onClick = { showCreatePlaylistDialog = true },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier.testTag("create_playlist_button")
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Playlist")
                    }
                }
            }
        }

        // Playlists & Smart Folders Carousel
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Playlists & Smart Folders", style = MaterialTheme.typography.titleLarge, color = TextPrimary)
                    if (selectedPlaylistId != null) {
                        TextButton(onClick = { selectedPlaylistId = null }) {
                            Text("Show All")
                        }
                    }
                }

                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(playlists, key = { it.playlist.id }) { plWithTracks ->
                        val pl = plWithTracks.playlist
                        val isSelected = pl.id == selectedPlaylistId
                        Column(
                            modifier = Modifier
                                .width(164.dp)
                                .vanGlassCard(
                                    cornerRadius = 20.dp,
                                    elevated = isSelected,
                                    accentGlow = if (isSelected) primary else null
                                )
                                .clickable {
                                    selectedPlaylistId = if (isSelected) null else pl.id
                                }
                                .padding(12.dp)
                                .testTag("playlist_card_${pl.id}")
                        ) {
                            TrackArtwork(
                                artworkResName = pl.coverResName,
                                artworkUri = pl.coverArtUri,
                                contentDescription = pl.name,
                                modifier = Modifier.size(140.dp),
                                cornerRadius = 14.dp
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            if (pl.isSmartPlaylist) {
                                SourcePlatformPill("Smart Auto", secondary)
                                Spacer(modifier = Modifier.height(4.dp))
                            }
                            Text(
                                text = pl.name,
                                style = MaterialTheme.typography.titleSmall,
                                color = if (isSelected) primary else TextPrimary,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${plWithTracks.tracks.size} offline tracks",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = activePlaylist?.playlist?.name ?: "All Offline Tracks (${displayedTracks.size})",
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary
                )
            }
        }

        if (displayedTracks.isEmpty()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .vanGlassCard(cornerRadius = 20.dp)
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(Icons.Filled.AudioFile, contentDescription = null, tint = primary, modifier = Modifier.size(40.dp))
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("No tracks yet", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    Text(
                        text = "Import local MP3/FLAC files or grab a social link to build your offline vault.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                }
            }
        } else {
            items(displayedTracks, key = { "lib_${it.id}" }) { track ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TrackRowItem(
                        track = track,
                        isCurrent = track.id == currentTrackId,
                        isPlaying = isPlaying,
                        onPlayClick = { onPlayTrack(track, displayedTracks) },
                        onLikeClick = { onToggleLike(track) },
                        onMoreClick = { trackForOptions = track },
                        modifier = Modifier.weight(1f)
                    )
                    if (activePlaylist != null && displayedTracks.size > 1) {
                        val idx = displayedTracks.indexOfFirst { it.id == track.id }
                        Column {
                            IconButton(
                                enabled = idx > 0,
                                onClick = {
                                    val ids = displayedTracks.map { it.id }.toMutableList()
                                    val item = ids.removeAt(idx)
                                    ids.add(idx - 1, item)
                                    onReorderPlaylistTracks(activePlaylist.playlist.id, ids)
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.ArrowUpward,
                                    contentDescription = "Move ${track.title} up",
                                    tint = if (idx > 0) primary else TextSecondary.copy(alpha = 0.3f),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            IconButton(
                                enabled = idx in 0 until displayedTracks.lastIndex,
                                onClick = {
                                    val ids = displayedTracks.map { it.id }.toMutableList()
                                    val item = ids.removeAt(idx)
                                    ids.add(idx + 1, item)
                                    onReorderPlaylistTracks(activePlaylist.playlist.id, ids)
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.ArrowDownward,
                                    contentDescription = "Move ${track.title} down",
                                    tint = if (idx < displayedTracks.lastIndex) primary else TextSecondary.copy(alpha = 0.3f),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Create Custom Playlist Dialog with Photo Picker cover art
    if (showCreatePlaylistDialog) {
        var name by remember { mutableStateOf("") }
        var desc by remember { mutableStateOf("") }
        var coverUri by remember { mutableStateOf<String?>(null) }

        val coverPicker = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.PickVisualMedia()
        ) { uri ->
            uri?.let { coverUri = it.toString() }
        }

        AlertDialog(
            onDismissRequest = { showCreatePlaylistDialog = false },
            title = { Text("New Offline Playlist") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Playlist name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = desc,
                        onValueChange = { desc = it },
                        label = { Text("Vibe / description") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedButton(
                        onClick = {
                            coverPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Filled.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(if (coverUri == null) "Pick Custom Cover Art" else "Cover Art Selected")
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    onCreatePlaylist(name, desc, coverUri)
                    showCreatePlaylistDialog = false
                }) {
                    Text("Create")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreatePlaylistDialog = false }) { Text("Cancel") }
            }
        )
    }

    // Track Options Dialog (Add to Playlist or Trim 30s Ringtone)
    trackForOptions?.let { track ->
        AlertDialog(
            onDismissRequest = { trackForOptions = null },
            title = { Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (!track.isOfflineSaved) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = secondary.copy(alpha = 0.16f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    onDownloadTrackOffline(track)
                                    trackForOptions = null
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Filled.Download, contentDescription = null, tint = secondary)
                                Spacer(modifier = Modifier.width(10.dp))
                                Text("Download for Offline Playback", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                            }
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = primary.copy(alpha = 0.16f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                trackForRingtone = track
                                trackForOptions = null
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Filled.ContentCut, contentDescription = null, tint = primary)
                            Spacer(modifier = Modifier.width(10.dp))
                            Text("Ringtone Maker (Trim 30s Clip)", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                        }
                    }

                    Text("Add to Playlist:", style = MaterialTheme.typography.labelLarge, color = TextSecondary)
                    playlists.forEach { pl ->
                        FilterChip(
                            selected = false,
                            onClick = {
                                onAddTrackToPlaylist(pl.playlist.id, track)
                                trackForOptions = null
                            },
                            label = { Text(pl.playlist.name) },
                            leadingIcon = { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = null, modifier = Modifier.size(18.dp)) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { trackForOptions = null }) { Text("Close") }
            }
        )
    }

    // Ringtone Trimmer Dialog
    trackForRingtone?.let { track ->
        val maxStartSec = ((track.durationMs / 1000L).toInt() - 10).coerceAtLeast(1)
        var startSec by remember { mutableFloatStateOf(0f) }

        AlertDialog(
            onDismissRequest = { trackForRingtone = null },
            title = { Text("Ringtone Maker · ${track.title}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Select start point (${startSec.toInt()}s) for your trimmed ringtone export.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                    Slider(
                        value = startSec,
                        onValueChange = { startSec = it },
                        valueRange = 0f..maxStartSec.toFloat()
                    )
                    Text(
                        text = "Segment: ${startSec.toInt()}s → ${(startSec.toInt() + 30).coerceAtMost((track.durationMs / 1000L).toInt().coerceAtLeast(15))}s",
                        style = MaterialTheme.typography.labelMedium,
                        color = primary
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    onExportRingtone(track, startSec.toInt(), 30)
                    trackForRingtone = null
                }) {
                    Text("Export Ringtone")
                }
            },
            dismissButton = {
                TextButton(onClick = { trackForRingtone = null }) { Text("Cancel") }
            }
        )
    }
}

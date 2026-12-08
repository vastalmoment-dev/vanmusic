package com.example.data.local

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.example.data.audio.CatalogSyncService
import com.example.data.audio.StreamResolverService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.util.UUID

class VanMusicRepository(
    private val context: Context,
    private val database: VanDatabase,
    val streamResolver: StreamResolverService = StreamResolverService(context),
    private val catalogSyncService: CatalogSyncService = CatalogSyncService(streamResolver)
) {
    private val trackDao = database.trackDao()
    private val playlistDao = database.playlistDao()
    private val followedArtistDao = database.followedArtistDao()
    private val radarQueueDao = database.radarQueueDao()

    val allTracks: Flow<List<TrackEntity>> = trackDao.observeAllTracks()
    val likedTracks: Flow<List<TrackEntity>> = trackDao.observeLikedTracks()
    val radarTracks: Flow<List<TrackEntity>> = trackDao.observeRadarTracks()
    val playlistsWithTracks: Flow<List<PlaylistWithTracks>> = playlistDao.observePlaylistsWithTracks()
    val followedArtists: Flow<List<FollowedArtistEntity>> = followedArtistDao.observeFollowedArtists()
    val radarOfflineQueue: Flow<List<RadarQueueEntity>> = radarQueueDao.observeQueue()

    suspend fun ensureDefaultPlaylistsCreated() = withContext(Dispatchers.IO) {
        val existing = playlistDao.observePlaylistsWithTracks().first()
        if (existing.isNotEmpty()) return@withContext

        val playlists = listOf(
            PlaylistEntity(
                id = "pl_release_radar",
                name = "Release Radar",
                description = "Auto-updated drops from artists you follow",
                coverResName = "img_cover_neon_pulse",
                isSmartPlaylist = true,
                smartRule = "RELEASE_RADAR"
            ),
            PlaylistEntity(
                id = "pl_social_finds",
                name = "Social Finds",
                description = "Extracted audio from links & direct media",
                coverResName = "img_cover_afro_sunset",
                isSmartPlaylist = true,
                smartRule = "SOCIAL_FINDS"
            ),
            PlaylistEntity(
                id = "pl_downloaded_offline",
                name = "Downloaded Offline",
                description = "Full-length songs cached locally for offline playback",
                coverResName = "img_cover_lofi_rain",
                isSmartPlaylist = true,
                smartRule = "OFFLINE_CACHE"
            )
        )
        playlists.forEach { playlistDao.insertPlaylist(it) }
    }

    /**
     * Fetches real live multi-genre tracks (New Releases, Trending, Afrobeats, K-Pop, Phonk,
     * Hip-Hop/Rap, Pop, R&B, Viral Sounds) and updates Release Radar for followed artists.
     */
    suspend fun syncLiveCatalog(): Int = withContext(Dispatchers.IO) {
        ensureDefaultPlaylistsCreated()
        val liveTracks = catalogSyncService.fetchLiveCategorizedCatalog()
        if (liveTracks.isEmpty()) return@withContext 0

        // Preserve offline-saved status and local file paths if user already downloaded any track
        val existingById = trackDao.observeAllTracks().first().associateBy { it.id }
        val merged = liveTracks.map { fresh ->
            val old = existingById[fresh.id]
            if (old != null && old.isOfflineSaved) {
                fresh.copy(
                    audioPath = old.audioPath,
                    isOfflineSaved = true,
                    isLiked = old.isLiked
                )
            } else if (old != null) {
                fresh.copy(isLiked = old.isLiked)
            } else {
                fresh
            }
        }

        trackDao.insertTracks(merged)

        val followedNames = followedArtistDao.observeFollowedArtists().first()
            .map { it.artistName.lowercase() }
            .toSet()

        merged.forEach { track ->
            if (followedNames.any { track.artist.lowercase().contains(it) }) {
                playlistDao.insertCrossRef(PlaylistTrackCrossRef("pl_release_radar", track.id, 0))
                followedArtistDao.followArtist(
                    FollowedArtistEntity(artistName = track.artist, latestDropTitle = track.title)
                )
            }
        }
        merged.size
    }

    suspend fun downloadTrackOffline(track: TrackEntity): Result<String> = withContext(Dispatchers.IO) {
        val result = streamResolver.downloadFullTrackOffline(track)
        result.onSuccess { localPath ->
            trackDao.markOfflineDownloaded(track.id, saved = true, localPath = localPath)
            playlistDao.insertCrossRef(PlaylistTrackCrossRef("pl_downloaded_offline", track.id, 0))
        }
        result
    }

    suspend fun toggleFollowArtist(artistName: String, currentlyFollowed: Boolean) = withContext(Dispatchers.IO) {
        if (currentlyFollowed) {
            followedArtistDao.unfollowArtist(artistName)
        } else {
            val all = trackDao.observeAllTracks().first()
            val matching = all.filter { it.artist.equals(artistName, ignoreCase = true) }
            followedArtistDao.followArtist(
                FollowedArtistEntity(
                    artistName = artistName,
                    latestDropTitle = matching.firstOrNull()?.title
                )
            )
            matching.forEachIndexed { idx, t ->
                playlistDao.insertCrossRef(PlaylistTrackCrossRef("pl_release_radar", t.id, idx))
            }
        }
    }

    suspend fun searchLiveTracks(query: String): List<TrackEntity> = withContext(Dispatchers.IO) {
        catalogSyncService.searchLiveTracks(query)
    }

    suspend fun ensureTrackSaved(track: TrackEntity) = withContext(Dispatchers.IO) {
        ensureDefaultPlaylistsCreated()
        trackDao.insertTrack(track)
    }

    suspend fun saveTrackAndAutoSort(track: TrackEntity) = withContext(Dispatchers.IO) {
        ensureDefaultPlaylistsCreated()
        trackDao.insertTrack(track)
        if (track.sourcePlatform in listOf("TikTok", "Instagram Reels", "YouTube", "Facebook", "Snapchat", "SoundCloud", "Direct Media")) {
            playlistDao.insertCrossRef(PlaylistTrackCrossRef("pl_social_finds", track.id, 0))
        }
        if (track.isOfflineSaved) {
            playlistDao.insertCrossRef(PlaylistTrackCrossRef("pl_downloaded_offline", track.id, 0))
        }
    }

    suspend fun toggleLike(trackId: String, currentlyLiked: Boolean) {
        trackDao.setLiked(trackId, !currentlyLiked)
    }

    suspend fun createCustomPlaylist(name: String, description: String, coverUri: String?) {
        val id = "pl_${UUID.randomUUID().toString().take(8)}"
        playlistDao.insertPlaylist(
            PlaylistEntity(
                id = id,
                name = name.trim().ifBlank { "My Van Mix" },
                description = description.trim().ifBlank { "Custom offline playlist" },
                coverArtUri = coverUri,
                coverResName = "img_cover_neon_pulse",
                isSmartPlaylist = false
            )
        )
    }

    suspend fun addTrackToPlaylist(playlistId: String, trackId: String) {
        playlistDao.insertCrossRef(PlaylistTrackCrossRef(playlistId, trackId, 0))
    }

    suspend fun reorderPlaylistTrack(playlistId: String, orderedTrackIds: List<String>) = withContext(Dispatchers.IO) {
        val refs = orderedTrackIds.mapIndexed { index, trackId ->
            PlaylistTrackCrossRef(playlistId = playlistId, trackId = trackId, sortOrder = index)
        }
        playlistDao.insertCrossRefs(refs)
    }

    suspend fun importLocalAudioUris(uris: List<Uri>): List<TrackEntity> = withContext(Dispatchers.IO) {
        ensureDefaultPlaylistsCreated()
        val imported = mutableListOf<TrackEntity>()
        uris.forEach { uri ->
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            val retriever = MediaMetadataRetriever()
            var title = uri.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.') ?: "Local Track"
            var artist = "Local Device Audio"
            var album = "Imported Files"
            var durationMs = 0L

            runCatching {
                retriever.setDataSource(context, uri)
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.takeIf { it.isNotBlank() }?.let { title = it }
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)?.takeIf { it.isNotBlank() }?.let { artist = it }
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)?.takeIf { it.isNotBlank() }?.let { album = it }
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.let { durationMs = it }
            }
            runCatching { retriever.release() }

            val entity = TrackEntity(
                id = "local_${UUID.randomUUID().toString().take(8)}",
                title = title,
                artist = artist,
                album = album,
                durationMs = durationMs.coerceAtLeast(1000L),
                audioPath = uri.toString(),
                artworkResName = "img_cover_obsidian_echo",
                dominantHex = "#00F5A0",
                secondaryHex = "#9D4EDD",
                bpm = 118,
                categoryTag = "New Releases",
                moodTag = "Local",
                sourcePlatform = "Local File",
                isOfflineSaved = true
            )
            trackDao.insertTrack(entity)
            playlistDao.insertCrossRef(PlaylistTrackCrossRef("pl_downloaded_offline", entity.id, 0))
            imported.add(entity)
        }
        imported
    }

    suspend fun queueOfflineRadarSnippet(snippet: RadarQueueEntity) {
        radarQueueDao.insertSnippet(snippet)
    }

    suspend fun removeOfflineRadarSnippet(id: Long) {
        radarQueueDao.deleteSnippet(id)
    }
}

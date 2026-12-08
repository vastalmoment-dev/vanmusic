package com.example.data.local

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Junction
import androidx.room.PrimaryKey
import androidx.room.Relation

@Entity(tableName = "tracks")
data class TrackEntity(
    @PrimaryKey val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val audioPath: String,        // local file path, content:// URI, or remote stream URL
    val artworkResName: String?,  // drawable name for bundled art
    val artworkUri: String? = null,
    val dominantHex: String = "#00F5A0",
    val secondaryHex: String = "#00D9F5",
    val bpm: Int = 118,
    val categoryTag: String = "Trending Now", // Trending Now, New Drops, Phonk & Drift, Viral Sounds, Afrobeats & Amapiano, Hip-Hop/Rap, R&B, Electronic/EDM, Lo-Fi/Chill
    val moodTag: String = "Late Night",
    val sourcePlatform: String = "Van Originals",
    val sourceUrl: String? = null,
    val isOfflineSaved: Boolean = true,
    val isLiked: Boolean = false,
    val isRecentlyIdentified: Boolean = false,
    val lufsNormalized: Float = -14.0f,
    val lrcLyrics: String = "",
    val addedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String,
    val coverArtUri: String? = null,
    val coverResName: String? = null,
    val isSmartPlaylist: Boolean = false,
    val smartRule: String? = null,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "playlist_track_cross_ref",
    primaryKeys = ["playlistId", "trackId"],
    indices = [Index(value = ["trackId"])]
)
data class PlaylistTrackCrossRef(
    val playlistId: String,
    val trackId: String,
    val sortOrder: Int = 0
)

data class PlaylistWithTracks(
    @Embedded val playlist: PlaylistEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "id",
        associateBy = Junction(
            value = PlaylistTrackCrossRef::class,
            parentColumn = "playlistId",
            entityColumn = "trackId"
        )
    )
    val tracks: List<TrackEntity>
)

@Entity(tableName = "followed_artists")
data class FollowedArtistEntity(
    @PrimaryKey val artistName: String,
    val followedAt: Long = System.currentTimeMillis(),
    val latestDropTitle: String? = null
)

@Entity(tableName = "radar_offline_queue")
data class RadarQueueEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val snippetFilePath: String,
    val durationSeconds: Int,
    val peakFrequencyHz: Float,
    val rmsEnergy: Float,
    val capturedAt: Long = System.currentTimeMillis(),
    val status: String = "QUEUED_OFFLINE"
)

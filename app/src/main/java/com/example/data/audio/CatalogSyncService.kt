package com.example.data.audio

import com.example.data.local.TrackEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

object HomeCategoryCatalog {
    val categories = listOf(
        "All",
        "New Releases",
        "Trending",
        "Afrobeats",
        "K-Pop",
        "Phonk",
        "Hip-Hop/Rap",
        "Pop",
        "R&B",
        "Viral Sounds"
    )
}

/**
 * Live Multi-Genre Catalog Aggregator:
 * Dynamically fetches current tracks across all 9 categories using Deezer /chart & /search,
 * iTunes Search API, and Audius Discovery full-length tracks.
 * Filters out short clips (< 60s) in standard categories; allows short clips strictly in Viral Sounds.
 */
class CatalogSyncService(
    private val streamResolver: StreamResolverService
) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private data class CategorySpec(
        val category: String,
        val deezerEndpoint: String,
        val audiusQuery: String,
        val primaryHex: String,
        val secondaryHex: String
    )

    private val specs = listOf(
        CategorySpec(
            category = "Trending",
            deezerEndpoint = "https://api.deezer.com/chart/0/tracks?limit=15",
            audiusQuery = "",
            primaryHex = "#00F5A0",
            secondaryHex = "#00D9F5"
        ),
        CategorySpec(
            category = "New Releases",
            deezerEndpoint = "https://api.deezer.com/search?q=new+release+official&limit=15",
            audiusQuery = "new release",
            primaryHex = "#00D9F5",
            secondaryHex = "#9D4EDD"
        ),
        CategorySpec(
            category = "Afrobeats",
            deezerEndpoint = "https://api.deezer.com/search?q=afrobeats+official&limit=15",
            audiusQuery = "afrobeats",
            primaryHex = "#FFB800",
            secondaryHex = "#FF2E63"
        ),
        CategorySpec(
            category = "K-Pop",
            deezerEndpoint = "https://api.deezer.com/search?q=kpop&limit=15",
            audiusQuery = "kpop",
            primaryHex = "#9D4EDD",
            secondaryHex = "#00D9F5"
        ),
        CategorySpec(
            category = "Phonk",
            deezerEndpoint = "https://api.deezer.com/search?q=brazilian+phonk&limit=15",
            audiusQuery = "phonk drift",
            primaryHex = "#FF2E63",
            secondaryHex = "#9D4EDD"
        ),
        CategorySpec(
            category = "Hip-Hop/Rap",
            deezerEndpoint = "https://api.deezer.com/search?q=hip+hop&limit=15",
            audiusQuery = "hip hop rap",
            primaryHex = "#9D4EDD",
            secondaryHex = "#FFB800"
        ),
        CategorySpec(
            category = "Pop",
            deezerEndpoint = "https://api.deezer.com/search?q=pop+hits&limit=15",
            audiusQuery = "pop",
            primaryHex = "#00F5A0",
            secondaryHex = "#FFB800"
        ),
        CategorySpec(
            category = "R&B",
            deezerEndpoint = "https://api.deezer.com/search?q=rnb+soul&limit=15",
            audiusQuery = "rnb soul",
            primaryHex = "#FF2E63",
            secondaryHex = "#00D9F5"
        ),
        CategorySpec(
            category = "Viral Sounds",
            deezerEndpoint = "https://api.deezer.com/search?q=viral+sound+tiktok&limit=15",
            audiusQuery = "viral remix sped up",
            primaryHex = "#00D9F5",
            secondaryHex = "#00F5A0"
        )
    )

    suspend fun fetchLiveCategorizedCatalog(): List<TrackEntity> = withContext(Dispatchers.IO) {
        val audiusNode = streamResolver.getAudiusNode()

        val allBatches = coroutineScope {
            specs.map { spec ->
                async {
                    val allowShortClips = spec.category == "Viral Sounds"
                    val deezerList = fetchFromDeezer(spec, allowShortClips)
                    val audiusList = if (audiusNode != null) {
                        fetchFromAudius(audiusNode, spec, allowShortClips)
                    } else {
                        emptyList()
                    }
                    val itunesList = if (deezerList.size < 4) {
                        fetchFromItunesMetadata(spec, allowShortClips)
                    } else {
                        emptyList()
                    }
                    (audiusList.take(4) + deezerList + itunesList).distinctBy {
                        "${it.artist.lowercase()}_${it.title.lowercase()}"
                    }.take(12)
                }
            }.awaitAll()
        }

        allBatches.flatten()
    }

    /**
     * Tier 1 Universal Search Aggregator:
     * Queries Audius (direct full-length streams), Piped/Invidious/YouTube (remixes, slowed+reverb edits,
     * Phonk, viral sounds), Deezer, and iTunes in parallel so every query returns real playable tracks.
     */
    suspend fun searchLiveTracks(rawQuery: String): List<TrackEntity> = withContext(Dispatchers.IO) {
        val query = rawQuery.trim()
        if (query.length < 2) return@withContext emptyList()

        val lower = query.lowercase()
        val allowShortClips = lower.contains("tiktok") ||
            lower.contains("viral") ||
            lower.contains("sped up") ||
            lower.contains("sound") ||
            lower.contains("slowed") ||
            lower.contains("reverb") ||
            lower.contains("remix")

        val isRemixOrEditQuery = lower.contains("remix") ||
            lower.contains("slowed") ||
            lower.contains("reverb") ||
            lower.contains("sped up") ||
            lower.contains("nightcore") ||
            lower.contains("edit") ||
            lower.contains("phonk") ||
            lower.contains("cover") ||
            lower.contains("mashup")

        val dynamicSpec = CategorySpec(
            category = "Search",
            deezerEndpoint = "https://api.deezer.com/search?q=${URLEncoder.encode(query, "UTF-8")}&limit=16",
            audiusQuery = query,
            primaryHex = "#10B981",
            secondaryHex = "#06B6D4"
        )

        val audiusNode = streamResolver.getAudiusNode()
        coroutineScope {
            val universalDeferred = async {
                streamResolver.searchUniversalCandidates(query, allowShortClips).map { cand ->
                    TrackEntity(
                        id = "yt_${cand.videoId}",
                        title = cand.title,
                        artist = cand.artist,
                        album = if (isRemixOrEditQuery) "Remix & Edit Audio" else "Van Music Stream",
                        durationMs = cand.durationMs.coerceAtLeast(15_000L),
                        audioPath = "", // Resolved Tier 2 DirectAudio -> Tier 3 YouTubeEmbed on play
                        artworkResName = fallbackArtForCategory("Trending"),
                        artworkUri = cand.artworkUrl,
                        dominantHex = "#10B981",
                        secondaryHex = "#8B5CF6",
                        bpm = estimateBpm(if (lower.contains("phonk")) "Phonk" else "Pop"),
                        categoryTag = if (isRemixOrEditQuery) "Remix" else "Search",
                        moodTag = "Live Search",
                        sourcePlatform = cand.sourcePlatform,
                        sourceUrl = "https://www.youtube.com/watch?v=${cand.videoId}",
                        isOfflineSaved = false,
                        lrcLyrics = ""
                    )
                }
            }
            val deezerDeferred = async { fetchFromDeezer(dynamicSpec, allowShortClips) }
            val audiusDeferred = async {
                if (audiusNode != null) fetchFromAudius(audiusNode, dynamicSpec, allowShortClips)
                else emptyList()
            }
            val itunesDeferred = async { fetchFromItunesMetadata(dynamicSpec, allowShortClips) }

            val ytTracks = universalDeferred.await()
            val audiusTracks = audiusDeferred.await().take(6)
            val deezerTracks = deezerDeferred.await()
            val itunesTracks = itunesDeferred.await()

            val combined = if (isRemixOrEditQuery) {
                ytTracks + audiusTracks + deezerTracks + itunesTracks
            } else {
                audiusTracks + deezerTracks.take(8) + ytTracks + deezerTracks.drop(8) + itunesTracks
            }

            combined.distinctBy {
                val normTitle = it.title.lowercase().replace(Regex("\\s+"), " ").trim()
                val normArtist = it.artist.lowercase().replace(Regex("\\s+"), " ").trim()
                "${normArtist}_${normTitle}"
            }.take(30)
        }
    }

    private fun fetchFromDeezer(spec: CategorySpec, allowShortClips: Boolean): List<TrackEntity> {
        return runCatching {
            val req = Request.Builder().url(spec.deezerEndpoint).build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyList()
                val body = resp.body?.string() ?: return@use emptyList()
                val arr = JSONObject(body).optJSONArray("data") ?: return@use emptyList()
                val list = mutableListOf<TrackEntity>()
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optLong("id", 0L)
                    val title = obj.optString("title").takeIf { it.isNotBlank() } ?: continue
                    val durationSec = obj.optInt("duration", 0)
                    // Filter out short clips (< 60s) in standard categories!
                    if (!allowShortClips && durationSec < 60) continue

                    val artistObj = obj.optJSONObject("artist")
                    val artist = artistObj?.optString("name")?.takeIf { it.isNotBlank() } ?: continue
                    val albumObj = obj.optJSONObject("album")
                    val album = albumObj?.optString("title")?.ifBlank { spec.category } ?: spec.category
                    val coverArt = albumObj?.optString("cover_xl")
                        ?.takeIf { it.startsWith("http") }
                        ?: albumObj?.optString("cover_big")?.takeIf { it.startsWith("http") }
                        ?: artistObj.optString("picture_xl").takeIf { it.startsWith("http") }

                    list.add(
                        TrackEntity(
                            id = "dz_${id}_${spec.category.hashCode()}",
                            title = title,
                            artist = artist,
                            album = album,
                            durationMs = durationSec.coerceAtLeast(15) * 1000L,
                            audioPath = "", // Resolved to full-length stream on play or offline download
                            artworkResName = fallbackArtForCategory(spec.category),
                            artworkUri = coverArt,
                            dominantHex = spec.primaryHex,
                            secondaryHex = spec.secondaryHex,
                            bpm = estimateBpm(spec.category),
                            categoryTag = spec.category,
                            moodTag = spec.category,
                            sourcePlatform = "Deezer Live",
                            sourceUrl = obj.optString("link").takeIf { it.isNotBlank() },
                            isOfflineSaved = false,
                            lrcLyrics = ""
                        )
                    )
                }
                list
            }
        }.getOrDefault(emptyList())
    }

    private fun fetchFromAudius(
        node: String,
        spec: CategorySpec,
        allowShortClips: Boolean
    ): List<TrackEntity> {
        return runCatching {
            val url = if (spec.audiusQuery.isBlank()) {
                "$node/v1/tracks/trending?app_name=VanMusic&limit=10"
            } else {
                val q = URLEncoder.encode(spec.audiusQuery, "UTF-8")
                "$node/v1/tracks/search?query=$q&app_name=VanMusic&limit=10"
            }
            val req = Request.Builder().url(url).build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyList()
                val body = resp.body?.string() ?: return@use emptyList()
                val data = JSONObject(body).optJSONArray("data") ?: return@use emptyList()
                val list = mutableListOf<TrackEntity>()
                for (i in 0 until data.length()) {
                    val obj = data.optJSONObject(i) ?: continue
                    val id = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
                    val title = obj.optString("title").takeIf { it.isNotBlank() } ?: continue
                    val durationSec = obj.optInt("duration", 0)
                    if (!allowShortClips && durationSec < 60) continue

                    val userObj = obj.optJSONObject("user")
                    val artist = userObj?.optString("name")?.takeIf { it.isNotBlank() } ?: "Audius Artist"
                    val artworkObj = obj.optJSONObject("artwork")
                    val coverArt = artworkObj?.optString("1000x1000")?.takeIf { it.startsWith("http") }
                        ?: artworkObj?.optString("480x480")?.takeIf { it.startsWith("http") }

                    list.add(
                        TrackEntity(
                            id = "aud_${id}_${spec.category.hashCode()}",
                            title = title,
                            artist = artist,
                            album = obj.optString("genre").ifBlank { spec.category },
                            durationMs = durationSec.coerceAtLeast(15) * 1000L,
                            audioPath = "$node/v1/tracks/$id/stream?app_name=VanMusic", // Full-length direct MP3 stream!
                            artworkResName = fallbackArtForCategory(spec.category),
                            artworkUri = coverArt,
                            dominantHex = spec.primaryHex,
                            secondaryHex = spec.secondaryHex,
                            bpm = estimateBpm(spec.category),
                            categoryTag = spec.category,
                            moodTag = obj.optString("mood").ifBlank { spec.category },
                            sourcePlatform = "Audius Full Stream",
                            sourceUrl = "https://audius.co${obj.optString("permalink")}",
                            isOfflineSaved = false,
                            lrcLyrics = ""
                        )
                    )
                }
                list
            }
        }.getOrDefault(emptyList())
    }

    private fun fetchFromItunesMetadata(spec: CategorySpec, allowShortClips: Boolean): List<TrackEntity> {
        return runCatching {
            val q = URLEncoder.encode(spec.audiusQuery.ifBlank { spec.category }, "UTF-8")
            val url = "https://itunes.apple.com/search?term=$q&media=music&entity=song&limit=10"
            val req = Request.Builder().url(url).build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyList()
                val body = resp.body?.string() ?: return@use emptyList()
                val arr = JSONObject(body).optJSONArray("results") ?: return@use emptyList()
                val list = mutableListOf<TrackEntity>()
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val trackId = obj.optLong("trackId", 0L)
                    val title = obj.optString("trackName").takeIf { it.isNotBlank() } ?: continue
                    val artist = obj.optString("artistName").takeIf { it.isNotBlank() } ?: continue
                    val durationMs = obj.optLong("trackTimeMillis", 0L)
                    if (!allowShortClips && durationMs < 60_000L) continue

                    val art600 = obj.optString("artworkUrl100").replace("100x100bb", "600x600bb")
                    list.add(
                        TrackEntity(
                            id = "it_${trackId}_${spec.category.hashCode()}",
                            title = title,
                            artist = artist,
                            album = obj.optString("collectionName").ifBlank { spec.category },
                            durationMs = durationMs.coerceAtLeast(15_000L),
                            audioPath = "", // Never use 30s previewUrl; resolved full-length on tap
                            artworkResName = fallbackArtForCategory(spec.category),
                            artworkUri = art600.takeIf { it.startsWith("http") },
                            dominantHex = spec.primaryHex,
                            secondaryHex = spec.secondaryHex,
                            bpm = estimateBpm(spec.category),
                            categoryTag = spec.category,
                            moodTag = obj.optString("primaryGenreName").ifBlank { spec.category },
                            sourcePlatform = "iTunes Live",
                            isOfflineSaved = false,
                            lrcLyrics = ""
                        )
                    )
                }
                list
            }
        }.getOrDefault(emptyList())
    }

    private fun fallbackArtForCategory(category: String): String = when (category) {
        "Phonk", "Hip-Hop/Rap" -> "img_cover_obsidian_echo"
        "Afrobeats" -> "img_cover_afro_sunset"
        "R&B", "K-Pop" -> "img_cover_lofi_rain"
        else -> "img_cover_neon_pulse"
    }

    private fun estimateBpm(category: String): Int = when (category) {
        "Phonk" -> 142
        "Viral Sounds" -> 132
        "K-Pop" -> 124
        "Pop" -> 120
        "Afrobeats" -> 114
        "Hip-Hop/Rap" -> 118
        "R&B" -> 94
        else -> 118
    }
}

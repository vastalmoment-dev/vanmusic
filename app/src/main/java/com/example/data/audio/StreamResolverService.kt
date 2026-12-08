package com.example.data.audio

import android.content.Context
import com.example.data.local.TrackEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class UniversalSearchCandidate(
    val videoId: String,
    val title: String,
    val artist: String,
    val durationMs: Long,
    val artworkUrl: String?,
    val sourcePlatform: String
)

sealed interface ResolvedPlaybackSource {
    data class DirectAudio(
        val uri: String,
        val fallbackVideoIds: List<String> = emptyList()
    ) : ResolvedPlaybackSource

    data class YouTubeEmbed(
        val candidateVideoIds: List<String>
    ) : ResolvedPlaybackSource
}

/**
 * 3-Tier Resilient Playback & Search Resolver:
 * Tier 1: Universal Search Aggregator (Piped, Invidious, YouTube ytInitialData, Audius, Deezer, iTunes)
 * Tier 2: Direct Full-Length Audio Streamer (Local -> YouTube Innertube IOS/ANDROID_VR -> Piped -> Invidious -> Audius)
 * Tier 3: Seamless YouTube IFrame Audio Fallback (zero dead-ends if all direct streams fail)
 */
class StreamResolverService(private val context: Context) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private val pipedInstances = listOf(
        "https://pipedapi.kavin.rocks",
        "https://pipedapi.adminforge.de",
        "https://api.piped.private.coffee",
        "https://pipedapi.leptons.xyz",
        "https://pipedapi-libre.kavin.rocks"
    )

    private val invidiousInstances = listOf(
        "https://inv.nadeko.net",
        "https://invidious.nerdvpn.de",
        "https://yt.artemislena.eu",
        "https://invidious.jing.rocks",
        "https://iv.datura.network"
    )

    @Volatile
    private var cachedAudiusNode: String? = null

    suspend fun getAudiusNode(): String? = withContext(Dispatchers.IO) {
        cachedAudiusNode?.let { return@withContext it }
        runCatching {
            val req = Request.Builder().url("https://api.audius.co").build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body?.string() ?: return@use null
                val data = JSONObject(body).optJSONArray("data") ?: return@use null
                val node = data.optString(0).takeIf { it.startsWith("http") }
                if (node != null) cachedAudiusNode = node
                node
            }
        }.getOrNull()
    }

    /**
     * Tier 1 Search: Queries Piped, Invidious, and YouTube public search in parallel so remixes,
     * slowed+reverb edits, Phonk, and viral sounds always return full-length playable tracks.
     */
    suspend fun searchUniversalCandidates(
        query: String,
        allowShortClips: Boolean
    ): List<UniversalSearchCandidate> = withContext(Dispatchers.IO) {
        val minSec = if (allowShortClips) 10 else 50
        val lower = query.lowercase()
        val isRemixOrEdit = lower.contains("remix") ||
            lower.contains("slowed") ||
            lower.contains("reverb") ||
            lower.contains("sped up") ||
            lower.contains("nightcore") ||
            lower.contains("edit") ||
            lower.contains("phonk") ||
            lower.contains("mashup") ||
            lower.contains("cover") ||
            lower.contains("live")

        coroutineScope {
            val ytHtmlDeferred = async {
                searchYouTubeHtmlCandidates(query = query, minDurationSec = minSec)
            }
            val pipedDeferred = async {
                searchPipedCandidates(
                    query = query,
                    filter = if (isRemixOrEdit) "videos" else "music_songs",
                    minDurationSec = minSec
                ).ifEmpty {
                    searchPipedCandidates(
                        query = query,
                        filter = if (isRemixOrEdit) "music_songs" else "videos",
                        minDurationSec = minSec
                    )
                }
            }
            val invidiousDeferred = async {
                searchInvidiousCandidates(query = query, minDurationSec = minSec)
            }

            val combined = (pipedDeferred.await() + ytHtmlDeferred.await() + invidiousDeferred.await())
                .filter { it.videoId.length >= 6 }
                .distinctBy { it.videoId }
                .take(16)
            combined
        }
    }

    /**
     * Tier 2 + Tier 3 Resolver:
     * Attempts local file -> existing non-preview direct stream -> YouTube Innertube direct audio ->
     * Piped direct stream -> Invidious direct stream -> Audius direct stream ->
     * Tier 3 YouTubeEmbed fallback only if all direct streams fail.
     */
    suspend fun resolvePlaybackSource(track: TrackEntity): Result<ResolvedPlaybackSource> = withContext(Dispatchers.IO) {
        if (track.audioPath.startsWith("/") && File(track.audioPath).exists()) {
            return@withContext Result.success(ResolvedPlaybackSource.DirectAudio(track.audioPath))
        }
        if (track.audioPath.startsWith("content://")) {
            return@withContext Result.success(ResolvedPlaybackSource.DirectAudio(track.audioPath))
        }

        val knownVideoId = extractYouTubeVideoId(track)
        val allowShort = track.categoryTag.equals("Viral Sounds", ignoreCase = true) ||
            track.title.contains("sped up", ignoreCase = true) ||
            track.title.contains("tiktok", ignoreCase = true)
        val minDurationSec = if (allowShort) 10 else 50
        val query = buildSearchQuery(track)

        if (track.audioPath.startsWith("http") && !isShortPreviewUrl(track.audioPath)) {
            return@withContext Result.success(
                ResolvedPlaybackSource.DirectAudio(
                    uri = track.audioPath,
                    fallbackVideoIds = listOfNotNull(knownVideoId)
                )
            )
        }

        val candidateVideoIds = LinkedHashSet<String>()
        if (knownVideoId != null) {
            candidateVideoIds.add(knownVideoId)
        } else {
            // Fast direct YouTube search to find exact videoIds first
            searchYouTubeHtmlCandidates(query, minDurationSec).forEach { candidateVideoIds.add(it.videoId) }
        }

        // Try Tier 2A: Direct YouTube Innertube audio stream for candidate videoIds (plays natively in Media3 ExoPlayer!)
        for (vid in candidateVideoIds.take(3)) {
            val directUrl = fetchInnertubeAudioStream(vid)
            if (directUrl != null) {
                return@withContext Result.success(
                    ResolvedPlaybackSource.DirectAudio(
                        uri = directUrl,
                        fallbackVideoIds = candidateVideoIds.toList()
                    )
                )
            }
        }

        // Try Tier 2B: Piped direct audio streams
        for (vid in candidateVideoIds.take(2)) {
            for (baseUrl in pipedInstances.take(3)) {
                val streamUrl = fetchPipedAudioStream(baseUrl, vid, minDurationSec)
                if (streamUrl != null) {
                    return@withContext Result.success(
                        ResolvedPlaybackSource.DirectAudio(
                            uri = streamUrl,
                            fallbackVideoIds = candidateVideoIds.toList()
                        )
                    )
                }
            }
        }

        // Try Tier 2C: Invidious direct audio streams
        for (vid in candidateVideoIds.take(2)) {
            for (baseUrl in invidiousInstances.take(2)) {
                val streamUrl = fetchInvidiousAudioStream(baseUrl, vid)
                if (streamUrl != null) {
                    return@withContext Result.success(
                        ResolvedPlaybackSource.DirectAudio(
                            uri = streamUrl,
                            fallbackVideoIds = candidateVideoIds.toList()
                        )
                    )
                }
            }
        }

        // Try Tier 2D: Piped/Invidious search if no videoIds were found yet
        if (candidateVideoIds.isEmpty()) {
            val lowerQuery = query.lowercase()
            val preferVideosFilter = lowerQuery.contains("slowed") ||
                lowerQuery.contains("reverb") ||
                lowerQuery.contains("remix") ||
                lowerQuery.contains("sped up") ||
                lowerQuery.contains("nightcore") ||
                lowerQuery.contains("edit")

            for (baseUrl in pipedInstances) {
                val candidates = searchPipedCandidates(
                    query = query,
                    filter = if (preferVideosFilter) "videos" else "music_songs",
                    minDurationSec = minDurationSec,
                    singleInstance = baseUrl
                )
                candidates.forEach { candidateVideoIds.add(it.videoId) }
                val topId = candidates.firstOrNull()?.videoId
                if (topId != null) {
                    val direct = fetchInnertubeAudioStream(topId)
                        ?: fetchPipedAudioStream(baseUrl, topId, minDurationSec)
                    if (direct != null) {
                        return@withContext Result.success(
                            ResolvedPlaybackSource.DirectAudio(
                                uri = direct,
                                fallbackVideoIds = candidateVideoIds.toList()
                            )
                        )
                    }
                }
            }

            for (baseUrl in invidiousInstances) {
                val candidates = searchInvidiousCandidates(
                    query = query,
                    minDurationSec = minDurationSec,
                    singleInstance = baseUrl
                )
                candidates.forEach { candidateVideoIds.add(it.videoId) }
                val topId = candidates.firstOrNull()?.videoId
                if (topId != null) {
                    val direct = fetchInnertubeAudioStream(topId)
                        ?: fetchInvidiousAudioStream(baseUrl, topId)
                    if (direct != null) {
                        return@withContext Result.success(
                            ResolvedPlaybackSource.DirectAudio(
                                uri = direct,
                                fallbackVideoIds = candidateVideoIds.toList()
                            )
                        )
                    }
                }
            }
        }

        // Try Tier 2E: Audius full-length stream
        val audiusResolved = resolveViaAudius(query, minDurationSec)
        if (audiusResolved != null) {
            return@withContext Result.success(
                ResolvedPlaybackSource.DirectAudio(
                    uri = audiusResolved,
                    fallbackVideoIds = candidateVideoIds.toList()
                )
            )
        }

        // Tier 3: Seamless YouTube IFrame Audio Fallback (only if all direct streams fail)
        if (candidateVideoIds.isNotEmpty()) {
            return@withContext Result.success(
                ResolvedPlaybackSource.YouTubeEmbed(candidateVideoIds.toList().take(5))
            )
        }

        Result.failure(
            IllegalStateException("Network connection required to load \"${track.title}\".")
        )
    }

    /**
     * Resolves a list of fallback YouTube videoIds for a track if an existing DirectAudio stream fails mid-playback.
     */
    suspend fun resolveFallbackVideoIds(track: TrackEntity): List<String> = withContext(Dispatchers.IO) {
        val ids = LinkedHashSet<String>()
        extractYouTubeVideoId(track)?.let { ids.add(it) }
        val query = buildSearchQuery(track)
        searchYouTubeHtmlCandidates(query, minDurationSec = 15).forEach { ids.add(it.videoId) }
        if (ids.isEmpty()) {
            searchPipedCandidates(query, "videos", 15).forEach { ids.add(it.videoId) }
        }
        ids.toList().take(5)
    }

    suspend fun resolveFullLengthStream(track: TrackEntity): Result<String> = withContext(Dispatchers.IO) {
        when (val source = resolvePlaybackSource(track).getOrNull()) {
            is ResolvedPlaybackSource.DirectAudio -> Result.success(source.uri)
            is ResolvedPlaybackSource.YouTubeEmbed -> Result.failure(
                IllegalStateException("Streaming \"${track.title}\" via adaptive YouTube audio; direct file download unavailable from host.")
            )
            null -> Result.failure(
                IllegalStateException("Offline download unavailable right now for \"${track.title}\".")
            )
        }
    }

    suspend fun downloadFullTrackOffline(track: TrackEntity): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val streamUrl = resolveFullLengthStream(track).getOrThrow()
            if (streamUrl.startsWith("/") && File(streamUrl).exists()) {
                return@runCatching streamUrl
            }

            val dir = File(context.filesDir, "van_offline_audio").apply { mkdirs() }
            val safeId = track.id.replace(Regex("[^A-Za-z0-9_\\-]"), "_")
            val outFile = File(dir, "$safeId.m4a")
            val request = Request.Builder()
                .url(streamUrl)
                .header("User-Agent", "VanMusic/2.0")
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) error("HTTP ${response.code} downloading offline audio")
                val body = response.body ?: error("Empty audio stream")
                FileOutputStream(outFile).use { fos -> body.byteStream().copyTo(fos) }
            }
            if (outFile.length() < 16_384L) {
                outFile.delete()
                error("Downloaded audio stream was incomplete")
            }
            outFile.absolutePath
        }
    }

    /**
     * Fetches a direct cleartext audio stream URL via YouTube Innertube (/youtubei/v1/player)
     * using IOS and ANDROID_VR client contexts so ExoPlayer plays directly without WebView.
     */
    private fun fetchInnertubeAudioStream(videoId: String): String? {
        val clients = listOf(
            Triple(
                "com.google.android.apps.youtube.vr.oculus/1.57.29 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip",
                JSONObject().apply {
                    put("videoId", videoId)
                    put(
                        "context",
                        JSONObject().put(
                            "client",
                            JSONObject().apply {
                                put("clientName", "ANDROID_VR")
                                put("clientVersion", "1.57.29")
                                put("androidSdkVersion", 32)
                                put("hl", "en")
                                put("gl", "US")
                            }
                        )
                    )
                },
                "28"
            ),
            Triple(
                "com.google.ios.youtube/19.29.1 (iPhone16,2; U; CPU iOS 17_5_1 like Mac OS X)",
                JSONObject().apply {
                    put("videoId", videoId)
                    put(
                        "context",
                        JSONObject().put(
                            "client",
                            JSONObject().apply {
                                put("clientName", "IOS")
                                put("clientVersion", "19.29.1")
                                put("deviceMake", "Apple")
                                put("deviceModel", "iPhone16,2")
                                put("osName", "iPhone")
                                put("osVersion", "17.5.1.21F90")
                                put("hl", "en")
                                put("gl", "US")
                            }
                        )
                    )
                },
                "29"
            )
        )

        for ((userAgent, payload, clientId) in clients) {
            val resolved = runCatching {
                val req = Request.Builder()
                    .url("https://www.youtube.com/youtubei/v1/player?prettyPrint=false")
                    .header("Content-Type", "application/json")
                    .header("User-Agent", userAgent)
                    .header("X-YouTube-Client-Name", clientId)
                    .post(payload.toString().toRequestBody(jsonMediaType))
                    .build()

                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val body = resp.body?.string() ?: return@use null
                    val json = JSONObject(body)
                    val streamingData = json.optJSONObject("streamingData") ?: return@use null
                    val adaptive = streamingData.optJSONArray("adaptiveFormats")
                    var bestUrl: String? = null
                    var bestScore = -1

                    if (adaptive != null) {
                        for (i in 0 until adaptive.length()) {
                            val fmt = adaptive.optJSONObject(i) ?: continue
                            val mime = fmt.optString("mimeType").lowercase()
                            if (!mime.startsWith("audio/")) continue
                            val url = fmt.optString("url")
                            if (!url.startsWith("http")) continue
                            val bitrate = fmt.optInt("bitrate", 0)
                            val score = bitrate + if (mime.contains("mp4")) 400_000 else 0
                            if (score > bestScore) {
                                bestScore = score
                                bestUrl = url
                            }
                        }
                    }

                    if (bestUrl != null) return@use bestUrl

                    // Fallback to HLS manifest or muxed format if adaptive audio URL isn't directly exposed
                    val hls = streamingData.optString("hlsManifestUrl")
                    if (hls.startsWith("http")) return@use hls

                    val formats = streamingData.optJSONArray("formats")
                    if (formats != null) {
                        for (i in 0 until formats.length()) {
                            val fmt = formats.optJSONObject(i) ?: continue
                            val url = fmt.optString("url")
                            if (url.startsWith("http")) return@use url
                        }
                    }
                    null
                }
            }.getOrNull()

            if (resolved != null) return resolved
        }
        return null
    }

    private fun buildSearchQuery(track: TrackEntity): String {
        val title = track.title.trim()
        val artist = track.artist.trim()
        return if (artist.isBlank() || title.contains(artist, ignoreCase = true) || artist.equals("YouTube", ignoreCase = true)) {
            title
        } else {
            "$artist $title"
        }
    }

    fun extractYouTubeVideoId(track: TrackEntity): String? {
        if (track.id.startsWith("yt_")) {
            val raw = track.id.removePrefix("yt_").substringBefore("_")
            if (raw.length in 8..16) return raw
        }
        val url = track.sourceUrl ?: return null
        if (url.contains("youtube.com") || url.contains("youtu.be")) {
            val vParam = url.substringAfter("v=", "").substringBefore("&").trim()
            if (vParam.length in 8..16) return vParam
            val short = url.substringAfter("youtu.be/", "").substringBefore("?").substringBefore("&").trim()
            if (short.length in 8..16) return short
        }
        return null
    }

    private fun searchPipedCandidates(
        query: String,
        filter: String,
        minDurationSec: Int,
        singleInstance: String? = null
    ): List<UniversalSearchCandidate> {
        val targets = if (singleInstance != null) listOf(singleInstance) else pipedInstances
        val q = URLEncoder.encode(query, "UTF-8")
        for (baseUrl in targets) {
            val list = runCatching {
                val req = Request.Builder()
                    .url("$baseUrl/search?q=$q&filter=$filter")
                    .header("User-Agent", "VanMusic/2.0")
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use emptyList()
                    val body = resp.body?.string() ?: return@use emptyList()
                    val items = JSONObject(body).optJSONArray("items") ?: return@use emptyList()
                    val out = mutableListOf<UniversalSearchCandidate>()
                    for (i in 0 until items.length()) {
                        val obj = items.optJSONObject(i) ?: continue
                        val urlPath = obj.optString("url")
                        if (!urlPath.contains("v=")) continue
                        val vid = urlPath.substringAfter("v=").substringBefore("&").trim()
                        if (vid.isBlank()) continue
                        val duration = obj.optInt("duration", 0)
                        if (duration in 1 until minDurationSec) continue
                        if (duration > 1200) continue
                        val title = obj.optString("title").takeIf { it.isNotBlank() } ?: continue
                        val artist = obj.optString("uploaderName").ifBlank { "Van Music" }
                        val thumb = obj.optString("thumbnail").takeIf { it.startsWith("http") }
                            ?: "https://i.ytimg.com/vi/$vid/hqdefault.jpg"
                        out.add(
                            UniversalSearchCandidate(
                                videoId = vid,
                                title = title,
                                artist = artist,
                                durationMs = (if (duration > 0) duration else 180) * 1000L,
                                artworkUrl = thumb,
                                sourcePlatform = "YouTube Audio"
                            )
                        )
                    }
                    out
                }
            }.getOrDefault(emptyList())
            if (list.isNotEmpty()) return list
        }
        return emptyList()
    }

    private fun fetchPipedAudioStream(baseUrl: String, videoId: String, minDurationSec: Int): String? {
        return runCatching {
            val streamReq = Request.Builder()
                .url("$baseUrl/streams/$videoId")
                .header("User-Agent", "VanMusic/2.0")
                .build()

            client.newCall(streamReq).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body?.string() ?: return@use null
                val json = JSONObject(body)
                val duration = json.optInt("duration", 0)
                if (duration in 1 until minDurationSec) return@use null
                val audioStreams = json.optJSONArray("audioStreams") ?: return@use null

                var bestUrl: String? = null
                var bestScore = -1
                for (i in 0 until audioStreams.length()) {
                    val stream = audioStreams.optJSONObject(i) ?: continue
                    val url = stream.optString("url")
                    if (!url.startsWith("http")) continue
                    val mime = stream.optString("mimeType").lowercase()
                    val bitrate = stream.optInt("bitrate", 0)
                    val score = bitrate + if (mime.contains("mp4") || mime.contains("m4a")) 500_000 else 0
                    if (score > bestScore) {
                        bestScore = score
                        bestUrl = url
                    }
                }
                bestUrl
            }
        }.getOrNull()
    }

    private fun searchInvidiousCandidates(
        query: String,
        minDurationSec: Int,
        singleInstance: String? = null
    ): List<UniversalSearchCandidate> {
        val targets = if (singleInstance != null) listOf(singleInstance) else invidiousInstances
        val q = URLEncoder.encode(query, "UTF-8")
        for (baseUrl in targets) {
            val list = runCatching {
                val req = Request.Builder()
                    .url("$baseUrl/api/v1/search?q=$q&type=video")
                    .header("User-Agent", "VanMusic/2.0")
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use emptyList()
                    val body = resp.body?.string() ?: return@use emptyList()
                    val arr = JSONArray(body)
                    val out = mutableListOf<UniversalSearchCandidate>()
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val vid = obj.optString("videoId").trim()
                        if (vid.isBlank()) continue
                        val len = obj.optInt("lengthSeconds", 0)
                        if (len in 1 until minDurationSec || len > 1200) continue
                        val title = obj.optString("title").takeIf { it.isNotBlank() } ?: continue
                        val artist = obj.optString("author").ifBlank { "Van Music" }
                        val thumbs = obj.optJSONArray("videoThumbnails")
                        val thumb = thumbs?.optJSONObject(0)?.optString("url")?.takeIf { it.startsWith("http") }
                            ?: "https://i.ytimg.com/vi/$vid/hqdefault.jpg"
                        out.add(
                            UniversalSearchCandidate(
                                videoId = vid,
                                title = title,
                                artist = artist,
                                durationMs = (if (len > 0) len else 180) * 1000L,
                                artworkUrl = thumb,
                                sourcePlatform = "YouTube Audio"
                            )
                        )
                    }
                    out
                }
            }.getOrDefault(emptyList())
            if (list.isNotEmpty()) return list
        }
        return emptyList()
    }

    private fun fetchInvidiousAudioStream(baseUrl: String, videoId: String): String? {
        return runCatching {
            val videoReq = Request.Builder()
                .url("$baseUrl/api/v1/videos/$videoId")
                .header("User-Agent", "VanMusic/2.0")
                .build()

            client.newCall(videoReq).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body?.string() ?: return@use null
                val formats = JSONObject(body).optJSONArray("adaptiveFormats") ?: return@use null
                var bestUrl: String? = null
                var bestBitrate = -1
                for (i in 0 until formats.length()) {
                    val fmt = formats.optJSONObject(i) ?: continue
                    val type = fmt.optString("type").lowercase()
                    if (!type.startsWith("audio/")) continue
                    val url = fmt.optString("url")
                    if (!url.startsWith("http")) continue
                    val bitrate = fmt.optInt("bitrate", 0)
                    val score = bitrate + if (type.contains("mp4")) 300_000 else 0
                    if (score > bestBitrate) {
                        bestBitrate = score
                        bestUrl = url
                    }
                }
                bestUrl
            }
        }.getOrNull()
    }

    private fun searchYouTubeHtmlCandidates(
        query: String,
        minDurationSec: Int
    ): List<UniversalSearchCandidate> {
        return runCatching {
            val q = URLEncoder.encode(query, "UTF-8")
            val req = Request.Builder()
                .url("https://www.youtube.com/results?search_query=$q")
                .header(
                    "User-Agent",
                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
                )
                .header("Accept-Language", "en-US,en;q=0.9")
                .build()

            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyList()
                val html = resp.body?.string() ?: return@use emptyList()
                val marker = "var ytInitialData = "
                val start = html.indexOf(marker)
                if (start < 0) return@use emptyList()
                val jsonStart = start + marker.length
                val end = html.indexOf(";</script>", jsonStart)
                if (end <= jsonStart) return@use emptyList()
                val root = JSONObject(html.substring(jsonStart, end))

                val out = mutableListOf<UniversalSearchCandidate>()
                collectVideoRenderers(root, out, minDurationSec)
                out.distinctBy { it.videoId }.take(12)
            }
        }.getOrDefault(emptyList())
    }

    private fun collectVideoRenderers(
        node: Any?,
        out: MutableList<UniversalSearchCandidate>,
        minDurationSec: Int
    ) {
        if (out.size >= 15) return
        when (node) {
            is JSONObject -> {
                val renderer = node.optJSONObject("videoRenderer")
                if (renderer != null) {
                    val vid = renderer.optString("videoId").trim()
                    if (vid.length in 8..16) {
                        val title = renderer.optJSONObject("title")
                            ?.optJSONArray("runs")
                            ?.optJSONObject(0)
                            ?.optString("text")
                            ?.takeIf { it.isNotBlank() }
                        val artist = renderer.optJSONObject("ownerText")
                            ?.optJSONArray("runs")
                            ?.optJSONObject(0)
                            ?.optString("text")
                            ?.ifBlank { "YouTube Music" } ?: "YouTube Music"
                        val lenText = renderer.optJSONObject("lengthText")?.optString("simpleText").orEmpty()
                        val durationSec = parseDurationTextToSec(lenText)
                        if (title != null && (durationSec == 0 || (durationSec >= minDurationSec && durationSec <= 1200))) {
                            out.add(
                                UniversalSearchCandidate(
                                    videoId = vid,
                                    title = title,
                                    artist = artist,
                                    durationMs = (if (durationSec > 0) durationSec else 185) * 1000L,
                                    artworkUrl = "https://i.ytimg.com/vi/$vid/hqdefault.jpg",
                                    sourcePlatform = "YouTube Audio"
                                )
                            )
                        }
                    }
                    return
                }
                val keys = node.keys()
                while (keys.hasNext()) {
                    collectVideoRenderers(node.opt(keys.next()), out, minDurationSec)
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    collectVideoRenderers(node.opt(i), out, minDurationSec)
                }
            }
        }
    }

    private fun parseDurationTextToSec(text: String): Int {
        if (text.isBlank()) return 0
        val parts = text.trim().split(":").mapNotNull { it.toIntOrNull() }
        return when (parts.size) {
            2 -> parts[0] * 60 + parts[1]
            3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
            else -> 0
        }
    }

    private suspend fun resolveViaAudius(query: String, minDurationSec: Int): String? {
        val node = getAudiusNode() ?: return null
        return runCatching {
            val q = URLEncoder.encode(query, "UTF-8")
            val req = Request.Builder()
                .url("$node/v1/tracks/search?query=$q&app_name=VanMusic")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body?.string() ?: return@use null
                val data = JSONObject(body).optJSONArray("data") ?: return@use null
                for (i in 0 until data.length()) {
                    val item = data.optJSONObject(i) ?: continue
                    val dur = item.optInt("duration", 0)
                    val id = item.optString("id")
                    if (id.isNotBlank() && dur >= minDurationSec) {
                        return@use "$node/v1/tracks/$id/stream?app_name=VanMusic"
                    }
                }
                null
            }
        }.getOrNull()
    }

    private fun isShortPreviewUrl(url: String): Boolean {
        val lower = url.lowercase()
        return lower.contains("cdnt-preview.dzcdn.net") ||
            lower.contains("audio-ssl.itunes.apple.com")
    }
}

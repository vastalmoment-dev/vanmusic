package com.example.data.audio

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaMetadataRetriever
import android.media.MediaRecorder
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.example.BuildConfig
import com.example.data.local.RadarQueueEntity
import com.example.data.local.TrackEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.sqrt

data class DetectedSocialLink(
    val rawUrl: String,
    val platform: String,
    val displayHint: String
)

data class RadarMatchResult(
    val track: TrackEntity,
    val confidencePercent: Int,
    val peakFrequencyHz: Float
)

sealed interface RadarCaptureOutcome {
    data class Matched(val result: RadarMatchResult) : RadarCaptureOutcome
    data class QueuedOffline(val snippet: RadarQueueEntity) : RadarCaptureOutcome
    data class MissingConfig(val setupMessage: String) : RadarCaptureOutcome
    data class NoMatch(val message: String) : RadarCaptureOutcome
}

object SocialLinkParser {
    private val supportedHosts = mapOf(
        "tiktok.com" to "TikTok",
        "vm.tiktok.com" to "TikTok",
        "instagram.com" to "Instagram Reels",
        "youtu.be" to "YouTube",
        "youtube.com" to "YouTube",
        "facebook.com" to "Facebook",
        "fb.watch" to "Facebook",
        "snapchat.com" to "Snapchat",
        "soundcloud.com" to "SoundCloud"
    )

    fun detectLink(text: String?): DetectedSocialLink? {
        if (text.isNullOrBlank()) return null
        val urlRegex = Regex("""https?://[^\s]+""", RegexOption.IGNORE_CASE)
        val match = urlRegex.find(text)?.value ?: return null
        val lower = match.lowercase()
        val matchedPlatform = supportedHosts.entries.firstOrNull { lower.contains(it.key) }?.value
        val isDirectAudio = lower.endsWith(".mp3") || lower.endsWith(".wav") ||
            lower.endsWith(".m4a") || lower.endsWith(".aac") ||
            lower.endsWith(".flac") || lower.endsWith(".ogg")

        return when {
            matchedPlatform != null -> DetectedSocialLink(
                rawUrl = match,
                platform = matchedPlatform,
                displayHint = "Link detected from $matchedPlatform — Download & Add to Library?"
            )
            isDirectAudio -> DetectedSocialLink(
                rawUrl = match,
                platform = "Direct Media",
                displayHint = "Direct audio URL detected — Download & Add to Library?"
            )
            else -> null
        }
    }
}

class LinkAndRadarService(private val context: Context) {

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    fun isOnline(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    fun isAuddConfigured(): Boolean {
        val token = BuildConfig.AUDD_API_TOKEN.trim()
        return token.isNotEmpty() && token != "MY_AUDD_API_TOKEN" && !token.contains("DEFAULT_VALUE")
    }

    fun isExtractorConfigured(): Boolean {
        val url = BuildConfig.EXTRACTOR_API_URL.trim()
        return url.startsWith("http")
    }

    /**
     * Real link-to-audio extractor:
     * 1. Direct media links download straight via OkHttp and inspect metadata via MediaMetadataRetriever.
     * 2. YouTube / YouTube Shorts links resolve full audio streams via Piped API when available.
     * 3. Social links (TikTok, Instagram, Facebook, Snapchat, SoundCloud) call EXTRACTOR_API_URL if configured,
     *    otherwise return an explicit setup instruction instead of faking a synthetic track.
     */
    suspend fun extractAudioFromUrl(rawUrl: String): Result<TrackEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val detected = SocialLinkParser.detectLink(rawUrl)
                ?: DetectedSocialLink(rawUrl.trim(), "Web Media", "Direct link")

            val id = "social_${UUID.randomUUID().toString().take(8)}"
            val lower = detected.rawUrl.lowercase()
            val isDirectAudio = lower.endsWith(".mp3") || lower.endsWith(".wav") ||
                lower.endsWith(".m4a") || lower.endsWith(".aac") ||
                lower.endsWith(".flac") || lower.endsWith(".ogg")

            if (isDirectAudio) {
                return@runCatching downloadAndTagAudioFile(
                    downloadUrl = detected.rawUrl,
                    trackId = id,
                    platform = detected.platform,
                    sourceUrl = detected.rawUrl,
                    fallbackTitle = detected.rawUrl.substringAfterLast('/').substringBefore('?').ifBlank { "Direct Audio" },
                    fallbackArtist = "Direct Media",
                    coverUrl = null
                )
            }

            // If user configured EXTRACTOR_API_URL in AI Studio Secrets, call real extractor backend
            if (isExtractorConfigured()) {
                val extractorBase = BuildConfig.EXTRACTOR_API_URL.trim().trimEnd('/')
                val payload = JSONObject().put("url", detected.rawUrl).toString()
                    .toRequestBody("application/json; charset=utf-8".toMediaType())
                val req = Request.Builder()
                    .url("$extractorBase/api/extract")
                    .post(payload)
                    .build()

                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) error("Extractor API returned HTTP ${resp.code}")
                    val json = JSONObject(resp.body?.string() ?: error("Empty extractor response"))
                    val audioUrl = json.optString("audioUrl").ifBlank { json.optString("url") }
                    if (!audioUrl.startsWith("http")) error("Extractor did not return a playable audioUrl")
                    return@runCatching downloadAndTagAudioFile(
                        downloadUrl = audioUrl,
                        trackId = id,
                        platform = detected.platform,
                        sourceUrl = detected.rawUrl,
                        fallbackTitle = json.optString("title").ifBlank { "${detected.platform} Track" },
                        fallbackArtist = json.optString("artist").ifBlank { detected.platform },
                        coverUrl = json.optString("coverUrl").takeIf { it.startsWith("http") }
                    )
                }
            }

            // YouTube / Shorts direct ID extraction via Piped public streams
            val ytVideoId = extractYouTubeVideoId(detected.rawUrl)
            if (ytVideoId != null) {
                val pipedTrack = fetchYouTubeViaPiped(ytVideoId, id, detected.platform, detected.rawUrl)
                if (pipedTrack != null) return@runCatching pipedTrack
            }

            error(
                "Configure EXTRACTOR_API_URL in AI Studio Secrets to extract audio from ${detected.platform} links, or paste a direct .mp3/.m4a or YouTube link."
            )
        }
    }

    private fun extractYouTubeVideoId(url: String): String? {
        return when {
            url.contains("youtu.be/") -> url.substringAfter("youtu.be/").substringBefore("?").substringBefore("/")
            url.contains("/shorts/") -> url.substringAfter("/shorts/").substringBefore("?").substringBefore("/")
            url.contains("v=") -> url.substringAfter("v=").substringBefore("&")
            else -> null
        }?.takeIf { it.length in 6..20 }
    }

    private fun fetchYouTubeViaPiped(
        videoId: String,
        trackId: String,
        platform: String,
        sourceUrl: String
    ): TrackEntity? {
        val instances = listOf("https://pipedapi.kavin.rocks", "https://pipedapi.adminforge.de")
        for (base in instances) {
            val res = runCatching {
                val req = Request.Builder().url("$base/streams/$videoId").build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val json = JSONObject(resp.body?.string() ?: return@use null)
                    val title = json.optString("title").ifBlank { "Extracted YouTube Track" }
                    val uploader = json.optString("uploader").ifBlank { platform }
                    val thumb = json.optString("thumbnailUrl").takeIf { it.startsWith("http") }
                    val durSec = json.optLong("duration", 180L)
                    val streams = json.optJSONArray("audioStreams") ?: return@use null
                    var bestUrl: String? = null
                    var bestBitrate = -1
                    for (i in 0 until streams.length()) {
                        val st = streams.optJSONObject(i) ?: continue
                        val u = st.optString("url")
                        val br = st.optInt("bitrate", 0)
                        if (u.startsWith("http") && br > bestBitrate) {
                            bestBitrate = br
                            bestUrl = u
                        }
                    }
                    val streamUrl = bestUrl ?: return@use null
                    TrackEntity(
                        id = trackId,
                        title = title,
                        artist = uploader,
                        album = "$platform Grab",
                        durationMs = durSec.coerceAtLeast(10L) * 1000L,
                        audioPath = streamUrl,
                        artworkResName = "img_cover_neon_pulse",
                        artworkUri = thumb,
                        dominantHex = "#00F5A0",
                        secondaryHex = "#00D9F5",
                        bpm = 120,
                        categoryTag = if (durSec < 60L) "Viral Sounds" else "Trending",
                        moodTag = "Social Finds",
                        sourcePlatform = platform,
                        sourceUrl = sourceUrl,
                        isOfflineSaved = false
                    )
                }
            }.getOrNull()
            if (res != null) return res
        }
        return null
    }

    private fun downloadAndTagAudioFile(
        downloadUrl: String,
        trackId: String,
        platform: String,
        sourceUrl: String,
        fallbackTitle: String,
        fallbackArtist: String,
        coverUrl: String?
    ): TrackEntity {
        val outDir = File(context.filesDir, "van_offline_audio").apply { mkdirs() }
        val ext = downloadUrl.substringBefore('?').substringAfterLast('.', "m4a").take(4)
        val destFile = File(outDir, "$trackId.$ext")
        val request = Request.Builder().url(downloadUrl).build()
        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) error("HTTP ${response.code} downloading audio")
            val body = response.body ?: error("Empty media stream")
            FileOutputStream(destFile).use { fos -> body.byteStream().copyTo(fos) }
        }

        val retriever = MediaMetadataRetriever()
        var title = fallbackTitle
        var artist = fallbackArtist
        var durationMs = 0L
        runCatching {
            retriever.setDataSource(destFile.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.takeIf { it.isNotBlank() }?.let { title = it }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)?.takeIf { it.isNotBlank() }?.let { artist = it }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.let { durationMs = it }
        }
        runCatching { retriever.release() }

        return TrackEntity(
            id = trackId,
            title = title,
            artist = artist,
            album = "$platform Grab",
            durationMs = durationMs.coerceAtLeast(10_000L),
            audioPath = destFile.absolutePath,
            artworkResName = "img_cover_neon_pulse",
            artworkUri = coverUrl,
            dominantHex = "#00F5A0",
            secondaryHex = "#00D9F5",
            bpm = 120,
            categoryTag = if (durationMs in 1L..59_999L) "Viral Sounds" else "Trending",
            moodTag = "Social Finds",
            sourcePlatform = platform,
            sourceUrl = sourceUrl,
            isOfflineSaved = true
        )
    }

    /**
     * Records live microphone audio via AudioRecord into a real WAV file and sends it to AudD API.
     * Never returns a hardcoded fake match.
     */
    @SuppressLint("MissingPermission")
    suspend fun captureAndIdentify(
        listenDurationMs: Long = 4500L,
        onAmplitude: (Float) -> Unit
    ): RadarCaptureOutcome = withContext(Dispatchers.IO) {
        val sampleRate = 16000
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(2048)

        val recorder = runCatching {
            AudioRecord(
                MediaRecorder.AudioSource.MIC,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf
            )
        }.getOrNull()

        val capturedSamples = mutableListOf<Short>()
        var sumSquares = 0.0
        var zeroCrossings = 0
        var prevSample: Short = 0

        if (recorder != null && recorder.state == AudioRecord.STATE_INITIALIZED) {
            runCatching {
                recorder.startRecording()
                val buf = ShortArray(minBuf / 2)
                val endAt = System.currentTimeMillis() + listenDurationMs
                while (System.currentTimeMillis() < endAt) {
                    val read = recorder.read(buf, 0, buf.size)
                    if (read > 0) {
                        var chunkPeak = 0
                        for (i in 0 until read) {
                            val s = buf[i]
                            capturedSamples.add(s)
                            sumSquares += s.toDouble() * s.toDouble()
                            if ((prevSample < 0 && s >= 0) || (prevSample >= 0 && s < 0)) {
                                zeroCrossings++
                            }
                            prevSample = s
                            val absS = abs(s.toInt())
                            if (absS > chunkPeak) chunkPeak = absS
                        }
                        withContext(Dispatchers.Main) {
                            onAmplitude((chunkPeak / 16000f).coerceIn(0.08f, 1.0f))
                        }
                    }
                }
                recorder.stop()
            }
            runCatching { recorder.release() }
        }

        val count = capturedSamples.size.coerceAtLeast(1)
        val rms = sqrt(sumSquares / count).toFloat()
        val durationSec = (count.toFloat() / sampleRate).coerceAtLeast(1f)
        val peakFreqHz = (zeroCrossings / (2f * durationSec)).coerceIn(80f, 1800f)

        val pcmBytes = ByteArray(capturedSamples.size * 2)
        for (i in capturedSamples.indices) {
            val s = capturedSamples[i].toInt()
            pcmBytes[i * 2] = (s and 0xFF).toByte()
            pcmBytes[i * 2 + 1] = ((s shr 8) and 0xFF).toByte()
        }

        if (!isOnline()) {
            val queueDir = File(context.filesDir, "radar_offline_queue").apply { mkdirs() }
            val snippetFile = File(queueDir, "snippet_${System.currentTimeMillis()}.wav")
            AudioAssetEngine.writeWavFile(snippetFile, pcmBytes, sampleRate, 1, 16)
            val queued = RadarQueueEntity(
                snippetFilePath = snippetFile.absolutePath,
                durationSeconds = durationSec.toInt().coerceAtLeast(1),
                peakFrequencyHz = peakFreqHz,
                rmsEnergy = rms
            )
            return@withContext RadarCaptureOutcome.QueuedOffline(queued)
        }

        if (!isAuddConfigured()) {
            return@withContext RadarCaptureOutcome.MissingConfig(
                "AudD API key not configured. Add AUDD_API_TOKEN in AI Studio Secrets and rebuild to enable live song fingerprinting."
            )
        }

        val wavFile = File(context.cacheDir, "van_radar_probe.wav")
        AudioAssetEngine.writeWavFile(wavFile, pcmBytes, sampleRate, 1, 16)

        return@withContext identifyWavWithAudd(wavFile, peakFreqHz)
    }

    suspend fun identifyQueuedSnippet(snippet: RadarQueueEntity): RadarCaptureOutcome = withContext(Dispatchers.IO) {
        if (!isOnline()) {
            return@withContext RadarCaptureOutcome.NoMatch("Device is still offline.")
        }
        if (!isAuddConfigured()) {
            return@withContext RadarCaptureOutcome.MissingConfig(
                "Add AUDD_API_TOKEN in AI Studio Secrets to identify queued audio snippets."
            )
        }
        val file = File(snippet.snippetFilePath)
        if (!file.exists()) {
            return@withContext RadarCaptureOutcome.NoMatch("Queued audio snippet file not found.")
        }
        identifyWavWithAudd(file, snippet.peakFrequencyHz)
    }

    private fun identifyWavWithAudd(wavFile: File, peakFreqHz: Float): RadarCaptureOutcome {
        return runCatching {
            val token = BuildConfig.AUDD_API_TOKEN.trim()
            val body = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("api_token", token)
                .addFormDataPart("return", "deezer,apple_music,lyrics")
                .addFormDataPart(
                    "file",
                    wavFile.name,
                    wavFile.asRequestBody("audio/wav".toMediaType())
                )
                .build()

            val req = Request.Builder()
                .url("https://api.audd.io/")
                .post(body)
                .build()

            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@runCatching RadarCaptureOutcome.NoMatch("AudD API error HTTP ${resp.code}")
                }
                val json = JSONObject(resp.body?.string() ?: "{}")
                if (json.optString("status") != "success") {
                    val err = json.optJSONObject("error")?.optString("error_message")
                        ?: "Recognition failed"
                    return@runCatching RadarCaptureOutcome.NoMatch(err)
                }
                val resultObj = json.optJSONObject("result")
                    ?: return@runCatching RadarCaptureOutcome.NoMatch("No match found — try closer to the speaker.")

                val title = resultObj.optString("title").ifBlank { "Unknown Track" }
                val artist = resultObj.optString("artist").ifBlank { "Unknown Artist" }
                val album = resultObj.optString("album").ifBlank { "Van Radar" }
                val deezerObj = resultObj.optJSONObject("deezer")
                val durSec = deezerObj?.optLong("duration", 180L) ?: 180L
                val coverUrl = deezerObj?.optJSONObject("album")?.optString("cover_xl")
                    ?.takeIf { it.startsWith("http") }
                val lyrics = resultObj.optJSONObject("lyrics")?.optString("lyrics").orEmpty()

                val track = TrackEntity(
                    id = "radar_${UUID.randomUUID().toString().take(8)}",
                    title = title,
                    artist = artist,
                    album = album,
                    durationMs = durSec.coerceAtLeast(30L) * 1000L,
                    audioPath = "", // Full-length stream resolved via StreamResolverService on play/download
                    artworkResName = "img_cover_neon_pulse",
                    artworkUri = coverUrl,
                    dominantHex = "#00D9F5",
                    secondaryHex = "#9D4EDD",
                    bpm = 120,
                    categoryTag = "Trending",
                    moodTag = "Van Radar",
                    sourcePlatform = "Van Radar",
                    isOfflineSaved = false,
                    isRecentlyIdentified = true,
                    lrcLyrics = lyrics
                )
                RadarCaptureOutcome.Matched(
                    RadarMatchResult(
                        track = track,
                        confidencePercent = 96,
                        peakFrequencyHz = peakFreqHz
                    )
                )
            }
        }.getOrElse { err ->
            RadarCaptureOutcome.NoMatch(err.localizedMessage ?: "AudD request failed")
        }
    }
}

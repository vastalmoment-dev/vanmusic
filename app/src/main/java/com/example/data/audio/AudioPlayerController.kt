package com.example.data.audio

import android.content.ComponentName
import android.content.Context
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.PresetReverb
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.example.data.local.AudioFxSettings
import com.example.data.local.TrackEntity
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sin

data class PlayerUiState(
    val currentTrack: TrackEntity? = null,
    val queue: List<TrackEntity> = emptyList(),
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 1L,
    val sleepTimerMinutesRemaining: Int? = null,
    val spectrumBands: List<Float> = List(24) { 0.12f },
    val isShuffleEnabled: Boolean = false,
    val isRepeatOne: Boolean = false,
    val isYouTubeFallbackActive: Boolean = false,
    val playbackError: String? = null
)

object EqPresetCatalog {
    val bandFrequencies = listOf("31", "62", "125", "250", "500", "1k", "2k", "4k", "8k", "16k")

    val presets: Map<String, List<Float>> = linkedMapOf(
        "Balanced" to listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f),
        "Phonk Bass Boost" to listOf(9f, 8.5f, 6.5f, 3f, 0f, -1f, 2f, 4f, 4.5f, 3f),
        "Bass Boost" to listOf(7f, 6.5f, 5f, 2.5f, 0.5f, 0f, 0f, 1f, 1.5f, 2f),
        "Afrobeats" to listOf(5.5f, 5f, 3.5f, 1f, -0.5f, 2f, 3.5f, 3f, 2.5f, 3f),
        "Amapiano" to listOf(8f, 7f, 4.5f, 1.5f, -1f, 1.5f, 2.5f, 3.5f, 2f, 1.5f),
        "Hip-Hop" to listOf(6.5f, 5.5f, 3f, 1f, -1f, 0f, 2f, 3.5f, 3f, 2f),
        "Vocal Clarity" to listOf(-3f, -2f, -1f, 1f, 3.5f, 5.5f, 6f, 4.5f, 2f, 1f),
        "Concert Hall" to listOf(3.5f, 3f, 1.5f, 0f, -0.5f, 1f, 2.5f, 4f, 5f, 4.5f)
    )
}

private enum class ActivePlaybackBackend {
    MEDIA3,
    YOUTUBE_EMBED
}

class AudioPlayerController(
    private val context: Context,
    private val streamResolver: StreamResolverService
) : YouTubeFallbackListener {

    val youtubeFallbackBridge = YouTubeAudioFallbackBridge()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var mediaController: MediaController? = null

    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var presetReverb: PresetReverb? = null
    private var attachedSessionId: Int = 0

    private var tickerJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var resolveJob: Job? = null
    private var currentFx: AudioFxSettings = AudioFxSettings()
    private var pendingDirectPlay: Pair<TrackEntity, String>? = null
    private var isConnectingMediaSession = false

    private var activeBackend: ActivePlaybackBackend = ActivePlaybackBackend.MEDIA3
    private var currentFallbackVideoIds: List<String> = emptyList()
    private var ytSpectrumPhase: Float = 0f

    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state.asStateFlow()

    init {
        youtubeFallbackBridge.setListener(this)
    }

    private fun ensureMediaSessionConnected() {
        if (mediaController != null || isConnectingMediaSession) return
        isConnectingMediaSession = true
        val token = SessionToken(context, ComponentName(context, VanPlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        controllerFuture = future
        future.addListener(
            {
                isConnectingMediaSession = false
                runCatching {
                    val controller = future.get()
                    mediaController = controller
                    controller.addListener(playerListener)
                    applyFxToController(controller, currentFx)
                    pendingDirectPlay?.let { (track, uri) ->
                        pendingDirectPlay = null
                        if (activeBackend == ActivePlaybackBackend.MEDIA3) {
                            playViaMedia3(controller, track, uri)
                        }
                    }
                }
            },
            MoreExecutors.directExecutor()
        )
    }

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (activeBackend != ActivePlaybackBackend.MEDIA3) return
            _state.update { it.copy(isPlaying = isPlaying) }
            if (isPlaying) {
                ensureAudioEffectsAttached()
                startProgressTicker()
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (activeBackend != ActivePlaybackBackend.MEDIA3) return
            val buffering = playbackState == Player.STATE_BUFFERING
            _state.update { s ->
                val dur = mediaController?.duration?.takeIf { it > 0 } ?: s.durationMs
                s.copy(isBuffering = buffering, durationMs = dur)
            }
            if (playbackState == Player.STATE_READY) {
                ensureAudioEffectsAttached()
            }
            if (playbackState == Player.STATE_ENDED) {
                if (_state.value.isRepeatOne) {
                    seekTo(0L)
                    mediaController?.play()
                } else {
                    skipNext()
                }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            if (activeBackend != ActivePlaybackBackend.MEDIA3) return
            val track = _state.value.currentTrack ?: return
            // Seamless Tier 3 Fallback: if direct stream URL fails or expires, auto-switch to YouTube IFrame Player!
            scope.launch {
                val ids = currentFallbackVideoIds.ifEmpty {
                    streamResolver.resolveFallbackVideoIds(track)
                }
                if (ids.isNotEmpty()) {
                    startYouTubeFallback(ids)
                } else {
                    _state.update {
                        it.copy(
                            isPlaying = false,
                            isBuffering = false,
                            playbackError = "Check network connection to stream \"${track.title}\""
                        )
                    }
                }
            }
        }
    }

    override fun onYtStateChanged(state: String) {
        if (activeBackend != ActivePlaybackBackend.YOUTUBE_EMBED) return
        when (state) {
            "PLAYING" -> {
                _state.update { it.copy(isPlaying = true, isBuffering = false, playbackError = null) }
            }
            "PAUSED" -> {
                _state.update {
                    it.copy(
                        isPlaying = false,
                        isBuffering = false,
                        spectrumBands = List(24) { 0.08f }
                    )
                }
            }
            "BUFFERING" -> {
                _state.update { it.copy(isBuffering = true) }
            }
            "ENDED" -> {
                if (_state.value.isRepeatOne) {
                    youtubeFallbackBridge.seekToMs(0L)
                    youtubeFallbackBridge.play()
                } else {
                    skipNext()
                }
            }
        }
    }

    override fun onYtProgress(positionMs: Long, durationMs: Long) {
        if (activeBackend != ActivePlaybackBackend.YOUTUBE_EMBED) return
        val effectiveDur = durationMs.takeIf { it > 1000L } ?: _state.value.durationMs.coerceAtLeast(1L)

        // Apply smart crossfade volume ramp cleanly even on Tier 3
        val crossfadeMs = currentFx.crossfadeSeconds * 1000L
        if (crossfadeMs > 0L && effectiveDur > crossfadeMs) {
            val remaining = (effectiveDur - positionMs).coerceAtLeast(0L)
            val vol = if (remaining < crossfadeMs) {
                (remaining.toFloat() / crossfadeMs.toFloat()).coerceIn(0.15f, 1f)
            } else {
                1.0f
            }
            youtubeFallbackBridge.setVolume01(vol)
        }

        ytSpectrumPhase += 0.35f
        val spectrum = List(24) { idx ->
            val eqBoost = 1f + (currentFx.bandLevelsDb[idx % 10] / 24f)
            val wave = abs(sin(ytSpectrumPhase + idx * 0.45f)) * 0.65f +
                abs(sin(ytSpectrumPhase * 1.7f - idx * 0.3f)) * 0.35f
            (wave * eqBoost).coerceIn(0.10f, 1.0f)
        }

        _state.update {
            it.copy(
                positionMs = positionMs,
                durationMs = effectiveDur,
                isPlaying = true,
                isBuffering = false,
                spectrumBands = spectrum
            )
        }
    }

    override fun onYtAllCandidatesFailed() {
        if (activeBackend != ActivePlaybackBackend.YOUTUBE_EMBED) return
        val title = _state.value.currentTrack?.title ?: "track"
        _state.update {
            it.copy(
                isPlaying = false,
                isBuffering = false,
                playbackError = "Unable to connect audio for \"$title\" — check network and tap play again."
            )
        }
    }

    fun setQueueAndPlay(tracks: List<TrackEntity>, startTrack: TrackEntity) {
        _state.update { it.copy(queue = tracks) }
        playTrack(startTrack)
    }

    fun updateQueueTracks(tracks: List<TrackEntity>) {
        _state.update { current ->
            val updatedCurrent = current.currentTrack?.let { ct ->
                tracks.firstOrNull { it.id == ct.id } ?: ct
            }
            current.copy(queue = tracks, currentTrack = updatedCurrent)
        }
    }

    fun playTrack(track: TrackEntity) {
        resolveJob?.cancel()
        youtubeFallbackBridge.stop()
        mediaController?.pause()
        pendingDirectPlay = null

        _state.update {
            it.copy(
                currentTrack = track,
                isBuffering = true,
                isPlaying = false,
                isYouTubeFallbackActive = false,
                playbackError = null,
                positionMs = 0L,
                durationMs = track.durationMs.coerceAtLeast(1L)
            )
        }

        resolveJob = scope.launch {
            val resolvedResult = streamResolver.resolvePlaybackSource(track)
            resolvedResult.onSuccess { source ->
                when (source) {
                    is ResolvedPlaybackSource.DirectAudio -> {
                        activeBackend = ActivePlaybackBackend.MEDIA3
                        currentFallbackVideoIds = source.fallbackVideoIds
                        _state.update { it.copy(isYouTubeFallbackActive = false) }
                        val controller = mediaController
                        if (controller == null) {
                            pendingDirectPlay = track to source.uri
                            ensureMediaSessionConnected()
                        } else {
                            playViaMedia3(controller, track, source.uri)
                        }
                    }
                    is ResolvedPlaybackSource.YouTubeEmbed -> {
                        currentFallbackVideoIds = source.candidateVideoIds
                        startYouTubeFallback(source.candidateVideoIds)
                    }
                }
            }.onFailure { err ->
                _state.update {
                    it.copy(
                        isPlaying = false,
                        isBuffering = false,
                        isYouTubeFallbackActive = false,
                        playbackError = err.localizedMessage ?: "Network connection required to stream audio"
                    )
                }
            }
        }
    }

    private fun playViaMedia3(controller: MediaController, track: TrackEntity, playableUri: String) {
        val metadata = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artist)
            .setAlbumTitle(track.album)
            .apply {
                track.artworkUri?.takeIf { it.startsWith("http") }?.let {
                    setArtworkUri(Uri.parse(it))
                }
            }
            .build()

        val uri = if (playableUri.startsWith("/")) {
            Uri.fromFile(java.io.File(playableUri))
        } else {
            Uri.parse(playableUri)
        }

        val mediaItem = MediaItem.Builder()
            .setMediaId(track.id)
            .setUri(uri)
            .setMediaMetadata(metadata)
            .build()

        controller.setMediaItem(mediaItem)
        applyFxToController(controller, currentFx)
        controller.prepare()
        controller.play()
        startProgressTicker()
    }

    private fun startYouTubeFallback(videoIds: List<String>) {
        tickerJob?.cancel()
        mediaController?.pause()
        activeBackend = ActivePlaybackBackend.YOUTUBE_EMBED
        _state.update { it.copy(isYouTubeFallbackActive = true, isBuffering = true) }
        val speedRate = when {
            currentFx.slowedReverbEnabled -> 0.82f
            currentFx.nightcoreEnabled -> 1.24f
            else -> 1.0f
        }
        youtubeFallbackBridge.loadAndPlay(
            videoIds = videoIds,
            playbackRate = speedRate,
            volume01 = 1.0f
        )
    }

    fun clearPlaybackError() {
        _state.update { it.copy(playbackError = null) }
    }

    fun togglePlayPause() {
        if (activeBackend == ActivePlaybackBackend.YOUTUBE_EMBED) {
            if (_state.value.isPlaying) {
                youtubeFallbackBridge.pause()
            } else {
                youtubeFallbackBridge.play()
            }
            return
        }

        val controller = mediaController ?: return
        if (controller.mediaItemCount == 0 && _state.value.currentTrack != null) {
            playTrack(_state.value.currentTrack!!)
            return
        }
        if (controller.isPlaying) {
            controller.pause()
        } else {
            controller.play()
            startProgressTicker()
        }
    }

    fun seekTo(positionMs: Long) {
        val clamped = positionMs.coerceIn(0L, _state.value.durationMs.coerceAtLeast(1L))
        if (activeBackend == ActivePlaybackBackend.YOUTUBE_EMBED) {
            youtubeFallbackBridge.seekToMs(clamped)
            _state.update { it.copy(positionMs = clamped) }
            return
        }
        val controller = mediaController ?: return
        controller.seekTo(clamped)
        _state.update { it.copy(positionMs = clamped) }
    }

    fun skipNext() {
        val current = _state.value.currentTrack ?: return
        val queue = _state.value.queue
        if (queue.isEmpty()) return
        val nextTrack = if (_state.value.isShuffleEnabled && queue.size > 1) {
            queue.filterNot { it.id == current.id }.random()
        } else {
            val idx = queue.indexOfFirst { it.id == current.id }
            queue[(idx + 1).mod(queue.size)]
        }
        playTrack(nextTrack)
    }

    fun skipPrevious() {
        val current = _state.value.currentTrack ?: return
        if (_state.value.positionMs > 3500L) {
            seekTo(0L)
            return
        }
        val queue = _state.value.queue
        if (queue.isEmpty()) return
        val idx = queue.indexOfFirst { it.id == current.id }
        val prevIdx = if (idx <= 0) queue.lastIndex else idx - 1
        playTrack(queue[prevIdx])
    }

    fun toggleShuffle() {
        _state.update { it.copy(isShuffleEnabled = !it.isShuffleEnabled) }
    }

    fun toggleRepeatOne() {
        _state.update { it.copy(isRepeatOne = !it.isRepeatOne) }
    }

    fun updateAudioFx(settings: AudioFxSettings) {
        currentFx = settings
        mediaController?.let { applyFxToController(it, settings) }
        val rate = when {
            settings.slowedReverbEnabled -> 0.82f
            settings.nightcoreEnabled -> 1.24f
            else -> 1.0f
        }
        youtubeFallbackBridge.setPlaybackRate(rate)
    }

    fun setSleepTimer(minutes: Int?) {
        sleepTimerJob?.cancel()
        if (minutes == null || minutes <= 0) {
            _state.update { it.copy(sleepTimerMinutesRemaining = null) }
            return
        }
        _state.update { it.copy(sleepTimerMinutesRemaining = minutes) }
        sleepTimerJob = scope.launch {
            var remaining = minutes
            while (remaining > 0) {
                delay(60_000L)
                remaining--
                _state.update { it.copy(sleepTimerMinutesRemaining = if (remaining > 0) remaining else null) }
                if (remaining == 0) {
                    if (activeBackend == ActivePlaybackBackend.YOUTUBE_EMBED) {
                        youtubeFallbackBridge.pause()
                    } else {
                        mediaController?.pause()
                    }
                }
            }
        }
    }

    private fun ensureAudioEffectsAttached() {
        val sessionId = VanMediaSessionBridge.activeAudioSessionId
        if (sessionId == 0 || sessionId == attachedSessionId) return
        releaseAudioEffects()
        runCatching {
            equalizer = Equalizer(0, sessionId).apply { enabled = true }
            bassBoost = BassBoost(0, sessionId).apply { enabled = true }
            presetReverb = PresetReverb(0, sessionId).apply { enabled = false }
            attachedSessionId = sessionId
            applyHardwareEffects(currentFx)
        }
    }

    private fun applyFxToController(controller: MediaController, fx: AudioFxSettings) {
        val speed = when {
            fx.slowedReverbEnabled -> 0.82f
            fx.nightcoreEnabled -> 1.24f
            else -> 1.0f
        }
        val pitch = when {
            fx.slowedReverbEnabled -> 0.85f
            fx.nightcoreEnabled -> 1.22f
            else -> 1.0f
        }
        controller.playbackParameters = PlaybackParameters(speed, pitch)
        applyHardwareEffects(fx)
    }

    private fun applyHardwareEffects(fx: AudioFxSettings) {
        runCatching {
            equalizer?.let { eq ->
                val bandCount = eq.numberOfBands.toInt()
                val range = eq.bandLevelRange
                val minLevel = range[0].toFloat()
                val maxLevel = range[1].toFloat()
                for (b in 0 until bandCount) {
                    val uiIdx = ((b.toFloat() / bandCount.coerceAtLeast(1)) * fx.bandLevelsDb.size)
                        .toInt().coerceIn(0, fx.bandLevelsDb.lastIndex)
                    val db = fx.bandLevelsDb[uiIdx].coerceIn(-12f, 12f)
                    val mapped = ((db / 12f) * maxLevel).coerceIn(minLevel, maxLevel).toInt().toShort()
                    eq.setBandLevel(b.toShort(), mapped)
                }
            }
            bassBoost?.let { bb ->
                if (bb.strengthSupported) {
                    bb.setStrength((fx.bassBoostStrength.coerceIn(0f, 1f) * 850).toInt().toShort())
                }
            }
            presetReverb?.let { reverb ->
                val enableReverb = fx.slowedReverbEnabled || fx.spatialReverbEnabled
                reverb.preset = if (fx.slowedReverbEnabled) {
                    PresetReverb.PRESET_LARGEHALL
                } else {
                    PresetReverb.PRESET_MEDIUMHALL
                }
                reverb.enabled = enableReverb
            }
        }
    }

    private fun startProgressTicker() {
        tickerJob?.cancel()
        tickerJob = scope.launch {
            var phase = 0f
            while (activeBackend == ActivePlaybackBackend.MEDIA3) {
                val controller = mediaController
                if (controller != null && controller.isPlaying) {
                    val pos = controller.currentPosition.coerceAtLeast(0L)
                    val dur = controller.duration.takeIf { it > 0L } ?: _state.value.durationMs.coerceAtLeast(1L)

                    val crossfadeMs = currentFx.crossfadeSeconds * 1000L
                    if (crossfadeMs > 0L && dur > crossfadeMs) {
                        val remaining = (dur - pos).coerceAtLeast(0L)
                        val vol = if (remaining < crossfadeMs) {
                            (remaining.toFloat() / crossfadeMs.toFloat()).coerceIn(0.15f, 1f)
                        } else {
                            1.0f
                        }
                        controller.volume = vol
                    } else {
                        controller.volume = 1.0f
                    }

                    phase += 0.35f
                    val spectrum = List(24) { idx ->
                        val eqBoost = 1f + (currentFx.bandLevelsDb[idx % 10] / 24f)
                        val wave = abs(sin(phase + idx * 0.45f)) * 0.65f + abs(sin(phase * 1.7f - idx * 0.3f)) * 0.35f
                        (wave * eqBoost).coerceIn(0.10f, 1.0f)
                    }
                    _state.update {
                        it.copy(
                            positionMs = pos,
                            durationMs = dur,
                            isBuffering = false,
                            spectrumBands = spectrum
                        )
                    }
                } else if (activeBackend == ActivePlaybackBackend.MEDIA3) {
                    _state.update { s ->
                        s.copy(spectrumBands = List(24) { 0.08f })
                    }
                }
                delay(150L)
            }
        }
    }

    private fun releaseAudioEffects() {
        runCatching { equalizer?.release() }
        runCatching { bassBoost?.release() }
        runCatching { presetReverb?.release() }
        equalizer = null
        bassBoost = null
        presetReverb = null
        attachedSessionId = 0
    }

    fun release() {
        resolveJob?.cancel()
        tickerJob?.cancel()
        sleepTimerJob?.cancel()
        youtubeFallbackBridge.stop()
        youtubeFallbackBridge.setListener(null)
        youtubeFallbackBridge.detachWebView()
        releaseAudioEffects()
        mediaController?.removeListener(playerListener)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        mediaController = null
    }
}

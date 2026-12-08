package com.example.ui

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.audio.AudioAssetEngine
import com.example.data.audio.AudioPlayerController
import com.example.data.audio.DetectedSocialLink
import com.example.data.audio.EqPresetCatalog
import com.example.data.audio.LinkAndRadarService
import com.example.data.audio.PlayerUiState
import com.example.data.audio.RadarCaptureOutcome
import com.example.data.audio.RadarMatchResult
import com.example.data.audio.SocialLinkParser
import com.example.data.local.AudioFxSettings
import com.example.data.local.FollowedArtistEntity
import com.example.data.local.PlaylistWithTracks
import com.example.data.local.RadarQueueEntity
import com.example.data.local.ThemePreferencesRepository
import com.example.data.local.TrackEntity
import com.example.data.local.VanDatabase
import com.example.data.local.VanMusicRepository
import com.example.ui.theme.AccentPreset
import com.example.ui.theme.VanThemeConfig
import com.example.ui.theme.VanThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface ExtractionUiState {
    data object Idle : ExtractionUiState
    data class Extracting(val platform: String) : ExtractionUiState
    data class Success(val track: TrackEntity) : ExtractionUiState
    data class Error(val message: String) : ExtractionUiState
}

sealed interface RadarUiState {
    data object Idle : RadarUiState
    data class Listening(val amplitude: Float) : RadarUiState
    data class Matched(val result: RadarMatchResult) : RadarUiState
    data class QueuedOffline(val snippet: RadarQueueEntity) : RadarUiState
    data class MissingConfig(val setupMessage: String) : RadarUiState
    data class NoMatch(val message: String) : RadarUiState
}

class VanMusicViewModel(application: Application) : AndroidViewModel(application) {

    private val database = VanDatabase.getInstance(application)
    private val repository = VanMusicRepository(application, database)
    private val prefsRepository = ThemePreferencesRepository(application)
    private val playerController = AudioPlayerController(application, repository.streamResolver)
    val youtubeFallbackBridge = playerController.youtubeFallbackBridge
    private val linkAndRadarService = LinkAndRadarService(application)

    private val connectivityManager =
        application.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    private val _isOnline = MutableStateFlow(linkAndRadarService.isOnline())
    val isOnline: StateFlow<Boolean> = _isOnline.asStateFlow()

    val themeConfig: StateFlow<VanThemeConfig> = prefsRepository.themeConfigFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, VanThemeConfig())

    val audioFx: StateFlow<AudioFxSettings> = prefsRepository.audioFxFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, AudioFxSettings())

    val allTracks: StateFlow<List<TrackEntity>> = repository.allTracks
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val playlists: StateFlow<List<PlaylistWithTracks>> = repository.playlistsWithTracks
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val followedArtists: StateFlow<List<FollowedArtistEntity>> = repository.followedArtists
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val radarOfflineQueue: StateFlow<List<RadarQueueEntity>> = repository.radarOfflineQueue
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val playerState: StateFlow<PlayerUiState> = playerController.state

    private val _selectedHomeCategory = MutableStateFlow("All")
    val selectedHomeCategory: StateFlow<String> = _selectedHomeCategory.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _liveSearchResults = MutableStateFlow<List<TrackEntity>>(emptyList())
    val liveSearchResults: StateFlow<List<TrackEntity>> = _liveSearchResults.asStateFlow()

    private val _isSearching = MutableStateFlow(false)
    val isSearching: StateFlow<Boolean> = _isSearching.asStateFlow()

    private val _recentSearches = MutableStateFlow(
        listOf("Slowed + Reverb", "Afrobeats", "K-Pop", "Brazilian Phonk", "Hip-Hop", "R&B")
    )
    val recentSearches: StateFlow<List<String>> = _recentSearches.asStateFlow()

    private var searchJob: Job? = null

    private val _isSyncingCatalog = MutableStateFlow(false)
    val isSyncingCatalog: StateFlow<Boolean> = _isSyncingCatalog.asStateFlow()

    private val _downloadingTrackIds = MutableStateFlow<Set<String>>(emptySet())
    val downloadingTrackIds: StateFlow<Set<String>> = _downloadingTrackIds.asStateFlow()

    private val _detectedClipboardLink = MutableStateFlow<DetectedSocialLink?>(null)
    val detectedClipboardLink: StateFlow<DetectedSocialLink?> = _detectedClipboardLink.asStateFlow()

    private val _extractionState = MutableStateFlow<ExtractionUiState>(ExtractionUiState.Idle)
    val extractionState: StateFlow<ExtractionUiState> = _extractionState.asStateFlow()

    private val _radarState = MutableStateFlow<RadarUiState>(RadarUiState.Idle)
    val radarState: StateFlow<RadarUiState> = _radarState.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private var lastCheckedClipboardUrl: String? = null

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            _isOnline.value = true
            if (allTracks.value.isEmpty()) {
                syncLiveCatalog(showBanner = false)
            }
        }

        override fun onLost(network: Network) {
            _isOnline.value = linkAndRadarService.isOnline()
        }
    }

    init {
        registerNetworkMonitor()
        viewModelScope.launch {
            repository.ensureDefaultPlaylistsCreated()
            if (_isOnline.value) {
                syncLiveCatalog(showBanner = false)
            }
        }
        viewModelScope.launch {
            audioFx.collect { fx ->
                playerController.updateAudioFx(fx)
            }
        }
        viewModelScope.launch {
            allTracks.collect { tracks ->
                if (tracks.isNotEmpty()) {
                    playerController.updateQueueTracks(tracks)
                }
            }
        }
        viewModelScope.launch {
            playerState.collect { ps ->
                val err = ps.playbackError
                if (err != null) {
                    _statusBanner.value = err
                    playerController.clearPlaybackError()
                }
            }
        }
    }

    private fun registerNetworkMonitor() {
        runCatching {
            val req = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            connectivityManager?.registerNetworkCallback(req, networkCallback)
        }
    }

    fun selectHomeCategory(category: String) {
        _selectedHomeCategory.value = category
    }

    fun syncLiveCatalog(showBanner: Boolean = true) {
        if (_isSyncingCatalog.value) return
        if (!linkAndRadarService.isOnline()) {
            _isOnline.value = false
            if (showBanner) {
                _statusBanner.value = "Offline Mode active · Showing downloaded tracks & playlists"
            }
            return
        }
        viewModelScope.launch {
            _isSyncingCatalog.value = true
            val count = runCatching { repository.syncLiveCatalog() }.getOrDefault(0)
            _isSyncingCatalog.value = false
            if (showBanner) {
                _statusBanner.value = if (count > 0) {
                    "Synced $count full-length tracks across all genres"
                } else {
                    "Catalog sync returned no new tracks — check network connection"
                }
            }
        }
    }

    // Fast Live Search
    fun onSearchQueryChanged(query: String) {
        _searchQuery.value = query
        searchJob?.cancel()
        val trimmed = query.trim()
        if (trimmed.length < 2) {
            _liveSearchResults.value = emptyList()
            _isSearching.value = false
            return
        }
        if (!_isOnline.value) {
            _liveSearchResults.value = emptyList()
            _isSearching.value = false
            return
        }
        searchJob = viewModelScope.launch {
            delay(320L)
            executeLiveSearch(trimmed)
        }
    }

    fun submitSearch(query: String = _searchQuery.value) {
        val trimmed = query.trim()
        _searchQuery.value = query
        searchJob?.cancel()
        if (trimmed.length < 2) return

        _recentSearches.value = (listOf(trimmed) + _recentSearches.value.filterNot {
            it.equals(trimmed, ignoreCase = true)
        }).take(8)

        if (!_isOnline.value) {
            _isSearching.value = false
            return
        }
        searchJob = viewModelScope.launch {
            executeLiveSearch(trimmed)
        }
    }

    fun clearSearch() {
        searchJob?.cancel()
        _searchQuery.value = ""
        _liveSearchResults.value = emptyList()
        _isSearching.value = false
    }

    private suspend fun executeLiveSearch(query: String) {
        _isSearching.value = true
        val results = runCatching { repository.searchLiveTracks(query) }.getOrDefault(emptyList())
        _liveSearchResults.value = results
        _isSearching.value = false
    }

    // Playback Controls
    fun playTrack(track: TrackEntity, queueOverride: List<TrackEntity>? = null) {
        if (!_isOnline.value && !track.isOfflineSaved) {
            _statusBanner.value = "Offline Mode · Download \"${track.title}\" first to play without internet"
            return
        }
        viewModelScope.launch {
            repository.ensureTrackSaved(track)
        }
        val queue = queueOverride ?: allTracks.value
        playerController.setQueueAndPlay(queue, track)
    }

    fun togglePlayPause() = playerController.togglePlayPause()
    fun seekTo(positionMs: Long) = playerController.seekTo(positionMs)
    fun skipNext() = playerController.skipNext()
    fun skipPrevious() = playerController.skipPrevious()
    fun toggleShuffle() = playerController.toggleShuffle()
    fun toggleRepeatOne() = playerController.toggleRepeatOne()
    fun setSleepTimer(minutes: Int?) = playerController.setSleepTimer(minutes)

    fun toggleLike(track: TrackEntity) {
        viewModelScope.launch {
            repository.toggleLike(track.id, track.isLiked)
        }
    }

    fun downloadTrackOffline(track: TrackEntity, playlistId: String? = null) {
        if (track.isOfflineSaved) {
            if (playlistId != null) {
                addTrackToPlaylist(playlistId, track)
            } else {
                _statusBanner.value = "\"${track.title}\" is already saved offline"
            }
            return
        }
        viewModelScope.launch {
            repository.ensureTrackSaved(track)
            _downloadingTrackIds.value = _downloadingTrackIds.value + track.id
            val res = repository.downloadTrackOffline(track)
            _downloadingTrackIds.value = _downloadingTrackIds.value - track.id
            res.onSuccess {
                if (playlistId != null) repository.addTrackToPlaylist(playlistId, track.id)
                _statusBanner.value = "Downloaded full track \"${track.title}\" for offline playback"
            }.onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: "Offline download failed"
            }
        }
    }

    fun toggleFollowArtist(artistName: String) {
        val currentlyFollowed = followedArtists.value.any { it.artistName.equals(artistName, ignoreCase = true) }
        viewModelScope.launch {
            repository.toggleFollowArtist(artistName, currentlyFollowed)
            _statusBanner.value = if (!currentlyFollowed) {
                "Following $artistName · Drops auto-added to Release Radar"
            } else {
                "Unfollowed $artistName"
            }
        }
    }

    // Theme Engine Actions
    fun setThemeMode(mode: VanThemeMode) {
        viewModelScope.launch {
            prefsRepository.updateThemeConfig(themeConfig.value.copy(mode = mode))
        }
    }

    fun setAccentPreset(preset: AccentPreset) {
        viewModelScope.launch {
            prefsRepository.updateThemeConfig(themeConfig.value.copy(accentPreset = preset))
        }
    }

    fun updateCustomTheme(
        primaryHex: String = themeConfig.value.customPrimaryHex,
        secondaryHex: String = themeConfig.value.customSecondaryHex,
        glassBlur: Float = themeConfig.value.glassBlurIntensity,
        cardOpacity: Float = themeConfig.value.cardOpacity,
        cornerRadius: Float = themeConfig.value.cornerRadiusDp,
        wallpaperUri: String? = themeConfig.value.wallpaperUri
    ) {
        viewModelScope.launch {
            prefsRepository.updateThemeConfig(
                themeConfig.value.copy(
                    customPrimaryHex = primaryHex,
                    customSecondaryHex = secondaryHex,
                    glassBlurIntensity = glassBlur.coerceIn(0f, 1f),
                    cardOpacity = cardOpacity.coerceIn(0.06f, 0.48f),
                    cornerRadiusDp = cornerRadius.coerceIn(8f, 32f),
                    wallpaperUri = wallpaperUri
                )
            )
        }
    }

    // Van Studio DSP & EQ Actions
    fun selectEqPreset(presetName: String) {
        val curve = EqPresetCatalog.presets[presetName] ?: return
        viewModelScope.launch {
            prefsRepository.updateAudioFx(
                audioFx.value.copy(eqPresetName = presetName, bandLevelsDb = curve)
            )
        }
    }

    fun updateEqBand(index: Int, db: Float) {
        val current = audioFx.value.bandLevelsDb.toMutableList()
        if (index in current.indices) {
            current[index] = db.coerceIn(-12f, 12f)
            viewModelScope.launch {
                prefsRepository.updateAudioFx(
                    audioFx.value.copy(eqPresetName = "Custom", bandLevelsDb = current)
                )
            }
        }
    }

    fun toggleSlowedReverb() {
        val nextSlowed = !audioFx.value.slowedReverbEnabled
        viewModelScope.launch {
            prefsRepository.updateAudioFx(
                audioFx.value.copy(
                    slowedReverbEnabled = nextSlowed,
                    nightcoreEnabled = if (nextSlowed) false else audioFx.value.nightcoreEnabled
                )
            )
        }
    }

    fun toggleNightcore() {
        val nextNightcore = !audioFx.value.nightcoreEnabled
        viewModelScope.launch {
            prefsRepository.updateAudioFx(
                audioFx.value.copy(
                    nightcoreEnabled = nextNightcore,
                    slowedReverbEnabled = if (nextNightcore) false else audioFx.value.slowedReverbEnabled
                )
            )
        }
    }

    fun setCrossfadeSeconds(seconds: Int) {
        viewModelScope.launch {
            prefsRepository.updateAudioFx(audioFx.value.copy(crossfadeSeconds = seconds.coerceIn(0, 12)))
        }
    }

    fun setBassBoost(strength: Float) {
        viewModelScope.launch {
            prefsRepository.updateAudioFx(audioFx.value.copy(bassBoostStrength = strength.coerceIn(0f, 1f)))
        }
    }

    fun toggleSpatialReverb() {
        viewModelScope.launch {
            prefsRepository.updateAudioFx(
                audioFx.value.copy(spatialReverbEnabled = !audioFx.value.spatialReverbEnabled)
            )
        }
    }

    // Clipboard & Share Sheet Link Extraction
    fun checkClipboardText(clipboardText: String?) {
        val detected = SocialLinkParser.detectLink(clipboardText) ?: return
        if (detected.rawUrl != lastCheckedClipboardUrl) {
            lastCheckedClipboardUrl = detected.rawUrl
            _detectedClipboardLink.value = detected
        }
    }

    fun dismissClipboardBanner() {
        _detectedClipboardLink.value = null
    }

    fun onIncomingSharedText(sharedText: String) {
        val detected = SocialLinkParser.detectLink(sharedText)
        if (detected != null) {
            _detectedClipboardLink.value = detected
            extractSocialLink(detected.rawUrl)
        }
    }

    fun extractSocialLink(url: String) {
        val trimmed = url.trim()
        if (trimmed.isBlank()) return
        val platform = SocialLinkParser.detectLink(trimmed)?.platform ?: "Media Link"
        _detectedClipboardLink.value = null
        viewModelScope.launch {
            _extractionState.value = ExtractionUiState.Extracting(platform)
            val result = linkAndRadarService.extractAudioFromUrl(trimmed)
            result.onSuccess { track ->
                repository.saveTrackAndAutoSort(track)
                _extractionState.value = ExtractionUiState.Success(track)
                _statusBanner.value = "Saved \"${track.title}\" to Social Finds"
                playTrack(track)
            }.onFailure { err ->
                _extractionState.value = ExtractionUiState.Error(
                    err.localizedMessage ?: "Could not extract audio from link"
                )
            }
        }
    }

    // Van Radar Recognition (Real AudD API + Offline Queue)
    fun startVanRadarRecognition() {
        if (_radarState.value is RadarUiState.Listening) return
        viewModelScope.launch {
            _radarState.value = RadarUiState.Listening(0.15f)
            when (
                val outcome = linkAndRadarService.captureAndIdentify(
                    listenDurationMs = 4500L,
                    onAmplitude = { amp -> _radarState.value = RadarUiState.Listening(amp) }
                )
            ) {
                is RadarCaptureOutcome.Matched -> {
                    _radarState.value = RadarUiState.Matched(outcome.result)
                }
                is RadarCaptureOutcome.QueuedOffline -> {
                    repository.queueOfflineRadarSnippet(outcome.snippet)
                    _radarState.value = RadarUiState.QueuedOffline(outcome.snippet)
                    _statusBanner.value = "Offline — recorded audio snippet queued for AudD identification"
                }
                is RadarCaptureOutcome.MissingConfig -> {
                    _radarState.value = RadarUiState.MissingConfig(outcome.setupMessage)
                }
                is RadarCaptureOutcome.NoMatch -> {
                    _radarState.value = RadarUiState.NoMatch(outcome.message)
                }
            }
        }
    }

    fun saveRadarMatchOffline(track: TrackEntity) {
        viewModelScope.launch {
            repository.saveTrackAndAutoSort(track)
            downloadTrackOffline(track)
            playTrack(track)
        }
    }

    fun retryQueuedRadarSnippet(snippet: RadarQueueEntity) {
        viewModelScope.launch {
            when (val outcome = linkAndRadarService.identifyQueuedSnippet(snippet)) {
                is RadarCaptureOutcome.Matched -> {
                    repository.removeOfflineRadarSnippet(snippet.id)
                    _radarState.value = RadarUiState.Matched(outcome.result)
                }
                is RadarCaptureOutcome.MissingConfig -> {
                    _radarState.value = RadarUiState.MissingConfig(outcome.setupMessage)
                }
                is RadarCaptureOutcome.NoMatch -> {
                    _statusBanner.value = outcome.message
                }
                is RadarCaptureOutcome.QueuedOffline -> Unit
            }
        }
    }

    fun resetRadarState() {
        _radarState.value = RadarUiState.Idle
    }

    // Library, Playlists, Reordering, Local Scanner & Ringtone Maker
    fun createPlaylist(name: String, description: String, coverUri: String?) {
        viewModelScope.launch {
            repository.createCustomPlaylist(name, description, coverUri)
            _statusBanner.value = "Created playlist \"$name\""
        }
    }

    fun addTrackToPlaylist(playlistId: String, track: TrackEntity) {
        viewModelScope.launch {
            repository.addTrackToPlaylist(playlistId, track.id)
            _statusBanner.value = "Added \"${track.title}\" to playlist"
        }
    }

    fun reorderPlaylistTracks(playlistId: String, orderedIds: List<String>) {
        viewModelScope.launch {
            repository.reorderPlaylistTrack(playlistId, orderedIds)
        }
    }

    fun importLocalFiles(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val imported = repository.importLocalAudioUris(uris)
            _statusBanner.value = "Imported ${imported.size} local audio file(s) into Van Music"
            imported.firstOrNull()?.let { playTrack(it) }
        }
    }

    fun exportRingtone(track: TrackEntity, startSec: Int, lengthSec: Int = 30) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                AudioAssetEngine.exportRingtoneSegment(
                    context = getApplication(),
                    sourcePath = track.audioPath,
                    outputName = track.title,
                    startSec = startSec,
                    lengthSec = lengthSec
                )
            }
            result.onSuccess { outFile ->
                _statusBanner.value = "Exported ringtone: ${outFile.name}"
            }.onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: "Ringtone export failed"
            }
        }
    }

    fun clearStatusBanner() {
        _statusBanner.value = null
    }

    override fun onCleared() {
        super.onCleared()
        runCatching { connectivityManager?.unregisterNetworkCallback(networkCallback) }
        playerController.release()
    }
}

package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.data.audio.YouTubeHiddenAudioHost
import com.example.ui.VanMusicViewModel
import com.example.ui.components.PersistentMiniPlayer
import com.example.ui.components.VanBottomNavigationBar
import com.example.ui.components.VanSplashOverlay
import com.example.ui.components.VanTab
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.NowPlayingSheet
import com.example.ui.screens.SearchRadarScreen
import com.example.ui.screens.StudioScreen
import com.example.ui.theme.VanAmbientBackdrop
import com.example.ui.theme.VanMusicTheme
import com.example.ui.theme.parseHexColorOrDefault

class MainActivity : ComponentActivity() {

    private val viewModel: VanMusicViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleShareIntent(intent)

        setContent {
            VanMusicApp(viewModel = viewModel)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleShareIntent(intent)
    }

    private fun handleShareIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            intent.getStringExtra(Intent.EXTRA_TEXT)?.let { sharedText ->
                viewModel.onIncomingSharedText(sharedText)
            }
        }
    }
}

@Composable
fun VanMusicApp(viewModel: VanMusicViewModel) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current

    val themeConfig by viewModel.themeConfig.collectAsStateWithLifecycle()
    val audioFx by viewModel.audioFx.collectAsStateWithLifecycle()
    val allTracks by viewModel.allTracks.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val followedArtists by viewModel.followedArtists.collectAsStateWithLifecycle()
    val selectedHomeCategory by viewModel.selectedHomeCategory.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val liveSearchResults by viewModel.liveSearchResults.collectAsStateWithLifecycle()
    val isSearching by viewModel.isSearching.collectAsStateWithLifecycle()
    val recentSearches by viewModel.recentSearches.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val isSyncingCatalog by viewModel.isSyncingCatalog.collectAsStateWithLifecycle()
    val downloadingTrackIds by viewModel.downloadingTrackIds.collectAsStateWithLifecycle()
    val radarOfflineQueue by viewModel.radarOfflineQueue.collectAsStateWithLifecycle()
    val playerState by viewModel.playerState.collectAsStateWithLifecycle()
    val detectedClipboardLink by viewModel.detectedClipboardLink.collectAsStateWithLifecycle()
    val extractionState by viewModel.extractionState.collectAsStateWithLifecycle()
    val radarState by viewModel.radarState.collectAsStateWithLifecycle()
    val statusBanner by viewModel.statusBanner.collectAsStateWithLifecycle()

    val currentTrack = playerState.currentTrack
    val albumDominantColor = parseHexColorOrDefault(
        currentTrack?.dominantHex ?: themeConfig.customPrimaryHex,
        themeConfig.activePrimaryColor
    )
    val albumAccentColor = parseHexColorOrDefault(
        currentTrack?.secondaryHex ?: themeConfig.customSecondaryHex,
        themeConfig.activeSecondaryColor
    )

    // Smart Clipboard detection whenever app comes to foreground
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        val clipText = clipboardManager.getText()?.text
        viewModel.checkClipboardText(clipText)
    }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(statusBanner) {
        val msg = statusBanner ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearStatusBanner()
    }

    var isNowPlayingExpanded by rememberSaveable { mutableStateOf(false) }
    var showSplash by rememberSaveable { mutableStateOf(isOnline) }
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: VanTab.HOME.route
    val selectedTab = VanTab.entries.firstOrNull { it.route == currentRoute } ?: VanTab.HOME

    fun navigateToTab(tab: VanTab) {
        navController.navigate(tab.route) {
            popUpTo(VanTab.HOME.route) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    VanMusicTheme(
        themeConfig = themeConfig,
        albumDominantColor = albumDominantColor,
        albumAccentColor = albumAccentColor
    ) {
        VanAmbientBackdrop {
            // Tier 3 Zero-Dead-End YouTube Audio Fallback Host (mounted lazily only when needed)
            if (playerState.isYouTubeFallbackActive) {
                YouTubeHiddenAudioHost(bridge = viewModel.youtubeFallbackBridge)
            }

            Scaffold(
                containerColor = Color.Transparent,
                snackbarHost = {
                    SnackbarHost(
                        hostState = snackbarHostState,
                        modifier = Modifier.padding(bottom = 148.dp)
                    )
                },
                bottomBar = {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        PersistentMiniPlayer(
                            playerState = playerState,
                            onExpandNowPlaying = { isNowPlayingExpanded = true },
                            onTogglePlayPause = viewModel::togglePlayPause,
                            onToggleLike = viewModel::toggleLike,
                            modifier = Modifier.padding(bottom = 8.dp)
                        )
                        VanBottomNavigationBar(
                            selectedTab = selectedTab,
                            onSelectTab = ::navigateToTab
                        )
                    }
                }
            ) { _ ->
                Box(modifier = Modifier.fillMaxSize()) {
                    NavHost(
                        navController = navController,
                        startDestination = VanTab.HOME.route,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        composable(VanTab.HOME.route) {
                            HomeScreen(
                                allTracks = allTracks,
                                playlists = playlists,
                                followedArtists = followedArtists,
                                selectedCategory = selectedHomeCategory,
                                isOnline = isOnline,
                                isSyncingCatalog = isSyncingCatalog,
                                downloadingTrackIds = downloadingTrackIds,
                                currentTrackId = currentTrack?.id,
                                detectedClipboardLink = detectedClipboardLink,
                                onSelectCategory = viewModel::selectHomeCategory,
                                onSyncCatalog = { viewModel.syncLiveCatalog(showBanner = true) },
                                onPlayTrack = viewModel::playTrack,
                                onDownloadOrSaveToPlaylist = viewModel::downloadTrackOffline,
                                onToggleFollowArtist = viewModel::toggleFollowArtist,
                                onExtractClipboardLink = viewModel::extractSocialLink,
                                onDismissClipboardLink = viewModel::dismissClipboardBanner,
                                onOpenStudio = { navigateToTab(VanTab.STUDIO) },
                                onOpenLibrary = { navigateToTab(VanTab.LIBRARY) },
                                onOpenRadar = { navigateToTab(VanTab.RADAR) }
                            )
                        }

                        composable(VanTab.RADAR.route) {
                            SearchRadarScreen(
                                allTracks = allTracks,
                                playlists = playlists,
                                searchQuery = searchQuery,
                                liveSearchResults = liveSearchResults,
                                isSearching = isSearching,
                                isOnline = isOnline,
                                recentSearches = recentSearches,
                                downloadingTrackIds = downloadingTrackIds,
                                currentTrackId = currentTrack?.id,
                                isPlaying = playerState.isPlaying,
                                extractionState = extractionState,
                                radarState = radarState,
                                radarOfflineQueue = radarOfflineQueue,
                                onSearchQueryChange = viewModel::onSearchQueryChanged,
                                onSubmitSearch = viewModel::submitSearch,
                                onClearSearch = viewModel::clearSearch,
                                onPlayTrack = viewModel::playTrack,
                                onDownloadOrSaveToPlaylist = viewModel::downloadTrackOffline,
                                onExtractUrl = viewModel::extractSocialLink,
                                onStartRadar = viewModel::startVanRadarRecognition,
                                onSaveRadarOffline = viewModel::saveRadarMatchOffline,
                                onRetryQueuedSnippet = viewModel::retryQueuedRadarSnippet,
                                onResetRadar = viewModel::resetRadarState
                            )
                        }

                        composable(VanTab.LIBRARY.route) {
                            LibraryScreen(
                                allTracks = allTracks,
                                playlists = playlists,
                                currentTrackId = currentTrack?.id,
                                isPlaying = playerState.isPlaying,
                                onPlayTrack = viewModel::playTrack,
                                onToggleLike = viewModel::toggleLike,
                                onCreatePlaylist = viewModel::createPlaylist,
                                onAddTrackToPlaylist = viewModel::addTrackToPlaylist,
                                onReorderPlaylistTracks = viewModel::reorderPlaylistTracks,
                                onDownloadTrackOffline = { viewModel.downloadTrackOffline(it) },
                                onImportLocalUris = viewModel::importLocalFiles,
                                onExportRingtone = viewModel::exportRingtone
                            )
                        }

                        composable(VanTab.STUDIO.route) {
                            StudioScreen(
                                themeConfig = themeConfig,
                                audioFx = audioFx,
                                spectrumBands = playerState.spectrumBands,
                                onSelectThemeMode = viewModel::setThemeMode,
                                onSelectAccentPreset = viewModel::setAccentPreset,
                                onUpdateCustomTheme = viewModel::updateCustomTheme,
                                onSelectEqPreset = viewModel::selectEqPreset,
                                onUpdateEqBand = viewModel::updateEqBand,
                                onToggleSlowedReverb = viewModel::toggleSlowedReverb,
                                onToggleNightcore = viewModel::toggleNightcore,
                                onSetCrossfadeSeconds = viewModel::setCrossfadeSeconds,
                                onSetBassBoost = viewModel::setBassBoost,
                                onToggleSpatialReverb = viewModel::toggleSpatialReverb
                            )
                        }
                    }
                }
            }

            // Full-Screen Now Playing Sheet
            AnimatedVisibility(
                visible = isNowPlayingExpanded && currentTrack != null,
                enter = slideInVertically(initialOffsetY = { it }),
                exit = slideOutVertically(targetOffsetY = { it })
            ) {
                NowPlayingSheet(
                    playerState = playerState,
                    audioFx = audioFx,
                    onDismiss = { isNowPlayingExpanded = false },
                    onTogglePlayPause = viewModel::togglePlayPause,
                    onSeekTo = viewModel::seekTo,
                    onSkipNext = viewModel::skipNext,
                    onSkipPrevious = viewModel::skipPrevious,
                    onToggleShuffle = viewModel::toggleShuffle,
                    onToggleRepeat = viewModel::toggleRepeatOne,
                    onToggleLike = viewModel::toggleLike,
                    onSetSleepTimer = viewModel::setSleepTimer,
                    onShareCardAction = { shareText ->
                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, shareText)
                        }
                        context.startActivity(Intent.createChooser(sendIntent, "Share Lyric Card"))
                    }
                )
            }

            // Cinematic 1.8s Liquid-Glass Opening Splash (skips immediately when offline)
            if (showSplash) {
                VanSplashOverlay(
                    isOnline = isOnline,
                    onFinished = { showSplash = false }
                )
            }
        }
    }
}

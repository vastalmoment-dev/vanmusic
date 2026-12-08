package com.example.data.audio

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView

interface YouTubeFallbackListener {
    fun onYtStateChanged(state: String)
    fun onYtProgress(positionMs: Long, durationMs: Long)
    fun onYtAllCandidatesFailed()
}

/**
 * Tier 3 Zero-Dead-End YouTube IFrame Player API Controller.
 * Lazily attached only when Tier 3 YouTube audio fallback is active, avoiding startup WebView/GPU overhead.
 */
class YouTubeAudioFallbackBridge {

    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var webView: WebView? = null

    @Volatile
    private var isPlayerReady = false

    @Volatile
    private var isActive = false

    @Volatile
    private var listener: YouTubeFallbackListener? = null

    private var candidateQueue: List<String> = emptyList()
    private var candidateIndex: Int = 0
    private var pendingRate: Float = 1.0f
    private var pendingVolume01: Float = 1.0f

    fun setListener(l: YouTubeFallbackListener?) {
        listener = l
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun attachWebView(wv: WebView) {
        if (webView === wv) return
        webView = wv
        // Avoid probing DRM hardware rendernodes on headless/software-rendered devices for a 1dp audio-only host
        wv.setLayerType(View.LAYER_TYPE_SOFTWARE, null)
        wv.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            cacheMode = WebSettings.LOAD_DEFAULT
            userAgentString =
                "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"
        }
        wv.webChromeClient = WebChromeClient()
        wv.webViewClient = WebViewClient()
        wv.addJavascriptInterface(JsInterface(), "VanYtBridge")
        wv.loadDataWithBaseURL(
            "https://www.youtube.com",
            buildIframeHtml(),
            "text/html",
            "utf-8",
            null
        )
    }

    fun detachWebView() {
        val wv = webView
        webView = null
        isPlayerReady = false
        if (wv != null) {
            mainHandler.post {
                runCatching {
                    wv.stopLoading()
                    wv.removeJavascriptInterface("VanYtBridge")
                    wv.destroy()
                }
            }
        }
    }

    fun loadAndPlay(
        videoIds: List<String>,
        playbackRate: Float = 1.0f,
        volume01: Float = 1.0f
    ) {
        val cleaned = videoIds.map { it.trim() }.filter { it.isNotBlank() }.distinct()
        if (cleaned.isEmpty()) {
            listener?.onYtAllCandidatesFailed()
            return
        }
        candidateQueue = cleaned
        candidateIndex = 0
        pendingRate = playbackRate
        pendingVolume01 = volume01
        isActive = true

        val firstId = candidateQueue[0]
        if (isPlayerReady) {
            evalJs("window.vanLoad('$firstId', $pendingRate, ${(pendingVolume01 * 100).toInt()});")
        }
    }

    fun play() {
        if (!isActive) return
        evalJs("window.vanPlay();")
    }

    fun pause() {
        evalJs("window.vanPause();")
    }

    fun stop() {
        isActive = false
        candidateQueue = emptyList()
        candidateIndex = 0
        evalJs("window.vanStop();")
    }

    fun seekToMs(ms: Long) {
        if (!isActive) return
        val sec = (ms / 1000.0).coerceAtLeast(0.0)
        evalJs("window.vanSeek($sec);")
    }

    fun setPlaybackRate(rate: Float) {
        pendingRate = rate
        if (isActive && isPlayerReady) {
            evalJs("window.vanSetRate($rate);")
        }
    }

    fun setVolume01(vol: Float) {
        pendingVolume01 = vol.coerceIn(0f, 1f)
        if (isActive && isPlayerReady) {
            evalJs("window.vanSetVolume(${(pendingVolume01 * 100).toInt()});")
        }
    }

    private fun tryNextCandidate() {
        if (!isActive) return
        val nextIdx = candidateIndex + 1
        if (nextIdx < candidateQueue.size) {
            candidateIndex = nextIdx
            val nextId = candidateQueue[nextIdx]
            evalJs("window.vanLoad('$nextId', $pendingRate, ${(pendingVolume01 * 100).toInt()});")
        } else {
            isActive = false
            listener?.onYtAllCandidatesFailed()
        }
    }

    private fun evalJs(script: String) {
        mainHandler.post {
            webView?.evaluateJavascript(script, null)
        }
    }

    inner class JsInterface {
        @JavascriptInterface
        fun onApiReady() {
            mainHandler.post {
                isPlayerReady = true
                if (isActive && candidateIndex in candidateQueue.indices) {
                    val vid = candidateQueue[candidateIndex]
                    evalJs("window.vanLoad('$vid', $pendingRate, ${(pendingVolume01 * 100).toInt()});")
                }
            }
        }

        @JavascriptInterface
        fun onStateChange(stateName: String) {
            if (!isActive) return
            mainHandler.post {
                listener?.onYtStateChanged(stateName)
            }
        }

        @JavascriptInterface
        fun onProgress(currentTimeSec: Double, durationSec: Double) {
            if (!isActive) return
            mainHandler.post {
                val posMs = (currentTimeSec * 1000.0).toLong().coerceAtLeast(0L)
                val durMs = (durationSec * 1000.0).toLong().coerceAtLeast(1L)
                listener?.onYtProgress(posMs, durMs)
            }
        }

        @JavascriptInterface
        fun onEmbedError(code: Int) {
            if (!isActive) return
            mainHandler.post {
                tryNextCandidate()
            }
        }
    }

    private fun buildIframeHtml(): String = """
        <!DOCTYPE html>
        <html>
        <head>
            <meta name="viewport" content="width=device-width, initial-scale=1.0">
            <style>html, body { margin: 0; padding: 0; background: #000; overflow: hidden; }</style>
        </head>
        <body>
            <div id="player"></div>
            <script src="https://www.youtube.com/iframe_api"></script>
            <script>
                var player = null;
                var progressTimer = null;
                var pendingLoad = null;

                function onYouTubeIframeAPIReady() {
                    player = new YT.Player('player', {
                        height: '10',
                        width: '10',
                        playerVars: {
                            autoplay: 1,
                            controls: 0,
                            disablekb: 1,
                            fs: 0,
                            modestbranding: 1,
                            playsinline: 1,
                            rel: 0,
                            origin: 'https://www.youtube.com'
                        },
                        events: {
                            'onReady': function() {
                                if (window.VanYtBridge) VanYtBridge.onApiReady();
                                if (pendingLoad) {
                                    window.vanLoad(pendingLoad.id, pendingLoad.rate, pendingLoad.vol);
                                    pendingLoad = null;
                                }
                            },
                            'onStateChange': function(event) {
                                if (!window.VanYtBridge) return;
                                if (event.data === YT.PlayerState.PLAYING) {
                                    VanYtBridge.onStateChange('PLAYING');
                                    startTicker();
                                } else if (event.data === YT.PlayerState.PAUSED) {
                                    VanYtBridge.onStateChange('PAUSED');
                                    stopTicker();
                                } else if (event.data === YT.PlayerState.BUFFERING) {
                                    VanYtBridge.onStateChange('BUFFERING');
                                } else if (event.data === YT.PlayerState.ENDED) {
                                    stopTicker();
                                    VanYtBridge.onStateChange('ENDED');
                                }
                            },
                            'onError': function(event) {
                                stopTicker();
                                if (window.VanYtBridge) VanYtBridge.onEmbedError(event.data || -1);
                            }
                        }
                    });
                }

                function startTicker() {
                    stopTicker();
                    progressTimer = setInterval(function() {
                        if (player && typeof player.getCurrentTime === 'function' && window.VanYtBridge) {
                            var cur = player.getCurrentTime() || 0;
                            var dur = player.getDuration() || 0;
                            VanYtBridge.onProgress(cur, dur);
                        }
                    }, 220);
                }

                function stopTicker() {
                    if (progressTimer) {
                        clearInterval(progressTimer);
                        progressTimer = null;
                    }
                }

                window.vanLoad = function(videoId, rate, vol) {
                    if (!player || typeof player.loadVideoById !== 'function') {
                        pendingLoad = { id: videoId, rate: rate, vol: vol };
                        return;
                    }
                    try {
                        player.setVolume(vol);
                        player.loadVideoById({ videoId: videoId, startSeconds: 0 });
                        if (rate && typeof player.setPlaybackRate === 'function') {
                            player.setPlaybackRate(rate);
                        }
                        player.playVideo();
                    } catch (e) {}
                };

                window.vanPlay = function() {
                    if (player && typeof player.playVideo === 'function') player.playVideo();
                };

                window.vanPause = function() {
                    if (player && typeof player.pauseVideo === 'function') player.pauseVideo();
                };

                window.vanStop = function() {
                    stopTicker();
                    if (player && typeof player.stopVideo === 'function') {
                        try { player.stopVideo(); } catch (e) {}
                    }
                };

                window.vanSeek = function(sec) {
                    if (player && typeof player.seekTo === 'function') player.seekTo(sec, true);
                };

                window.vanSetRate = function(rate) {
                    if (player && typeof player.setPlaybackRate === 'function') {
                        try { player.setPlaybackRate(rate); } catch (e) {}
                    }
                };

                window.vanSetVolume = function(vol) {
                    if (player && typeof player.setVolume === 'function') {
                        try { player.setVolume(vol); } catch (e) {}
                    }
                };
            </script>
        </body>
        </html>
    """.trimIndent()
}

/**
 * Integrated 1dp WebView host mounted lazily only while Tier 3 YouTube IFrame Audio Fallback is active.
 */
@Composable
fun YouTubeHiddenAudioHost(
    bridge: YouTubeAudioFallbackBridge,
    modifier: Modifier = Modifier
) {
    DisposableEffect(bridge) {
        onDispose {
            bridge.detachWebView()
        }
    }

    AndroidView(
        factory = { ctx ->
            WebView(ctx).also { bridge.attachWebView(it) }
        },
        update = { wv ->
            bridge.attachWebView(wv)
        },
        modifier = modifier
            .size(1.dp)
            .alpha(0.01f)
    )
}

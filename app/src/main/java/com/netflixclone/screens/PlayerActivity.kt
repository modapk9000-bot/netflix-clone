package com.netflixclone.screens

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.media.AudioManager
import android.os.*
import android.view.KeyEvent
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.appcompat.app.AppCompatActivity
import androidx.media3.common.*
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import com.netflixclone.databinding.ActivityPlayerBinding
import com.netflixclone.plugins.DownloadStore
import com.netflixclone.plugins.PluginRepository
import com.netflixclone.plugins.WatchHistoryStore
import kotlinx.coroutines.*

@OptIn(UnstableApi::class)
class PlayerActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPlayerBinding
    private lateinit var audio: AudioManager
    private val ui = PlayerUiState()
    private val handler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private var player: ExoPlayer? = null
    private var switchJob: Job? = null; private var queueJob: Job? = null; private var retryJob: Job? = null
    private var streamUrl = ""; private var dataUrl: String? = null
    private var playPos = 0L; private var playReady = true; private var triedHls = false
    private var audioDone = false; private var subDone = false; private var retryAttempt = 0
    private var mediaId = 0; private var baseTitle = "Netflix"
    private var epLabel: String? = null; private var posterUrl: String? = null; private var isSeries = false
    private var epQueue: List<PlayerEpItem> = emptyList(); private var nextEp: PlayerEpItem? = null
    private var switching = false; private var nextDismissed = false; private var cdRunning = false
    private var speed = 1.0f; private var resizeIdx = 0; private var manualQ: String? = null
    private var vidW = 16; private var vidH = 9; private var pipBound = false

    private val modes = intArrayOf(AspectRatioFrameLayout.RESIZE_MODE_FIT, AspectRatioFrameLayout.RESIZE_MODE_ZOOM, AspectRatioFrameLayout.RESIZE_MODE_FILL)
    private val modeNames = arrayOf("Fit", "Zoom", "Fill")
    private val isOffline get() = streamUrl.startsWith("file://", true) || streamUrl.startsWith("content://", true)
    private val retryRun = Runnable { retryPlayback(false) }

    private val pipRx = PlayerPipHelper.createReceiver(
        { player?.let { it.seekTo((it.currentPosition - 10_000L).coerceAtLeast(0L)) } },
        { player?.let { if (it.isPlaying) it.pause() else it.play() } },
        { player?.let { it.seekTo((it.currentPosition + 10_000L).coerceAtMost(it.duration.takeIf { d -> d > 0L } ?: Long.MAX_VALUE)) } }
    )

    private val poller = object : Runnable {
        override fun run() {
            player?.let { p ->
                val dur = p.duration.takeIf { it > 0L } ?: 0L; val pos = p.currentPosition.coerceAtLeast(0L)
                ui.positionMs = pos; ui.bufferedMs = p.bufferedPosition.coerceAtLeast(pos); ui.durationMs = dur
                if (nextEp != null && !ui.isLocked && !ui.inPipMode && ui.errorMessage == null && !nextDismissed && !cdRunning && dur > 60_000L && pos > 0L) {
                    val left = dur - pos; if (left in 1L..20_000L) ui.showNextCard = true else if (left > 22_000L) ui.showNextCard = false
                }
            }
            handler.postDelayed(this, 400L)
        }
    }

    private val cdTick = object : Runnable {
        override fun run() {
            if (!cdRunning || nextEp == null) return
            if (ui.nextCountdown <= 0) { cancelCd(false); nextEp?.let(::switchEp); return }
            ui.nextCountdown--; handler.postDelayed(this, 1000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        PlayerPipHelper.configurePlayerWindow(this)
        audio = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        binding = ActivityPlayerBinding.inflate(layoutInflater)
        setContentView(binding.root); PlayerTrackPrefs.hideSystemBars(this)
        PlayerPipHelper.styleSubtitles(binding.playerView)
        ui.canPip = PlayerPipHelper.isSupported(this)
        binding.playerOverlayCompose.setContent {
            NetflixPlayerOverlay(
                ui, { finish() },
                { player?.let { if (it.isPlaying) it.pause() else it.play() } },
                { d -> player?.let { p -> p.seekTo((p.currentPosition + d).coerceIn(0L, p.duration.takeIf { it > 0L } ?: Long.MAX_VALUE)); ui.positionMs = p.currentPosition } },
                { ms -> player?.seekTo(ms); ui.positionMs = ms },
                { enterPip() },
                { PlayerTrackDialogs.showQuality(this, player) { l, m -> manualQ = if (l == "Auto") null else l; ui.qualityLabel = l; ui.showHud(m) } },
                { resizeIdx = (resizeIdx + 1) % modes.size; binding.playerView.resizeMode = modes[resizeIdx]; ui.resizeLabel = modeNames[resizeIdx]; ui.showHud("Screen: ${modeNames[resizeIdx]}") },
                { sp, lbl -> speed = sp; ui.speedValue = sp; ui.speedLabel = lbl; player?.setPlaybackSpeed(sp); ui.showHud("Speed $lbl") },
                { PlayerTrackDialogs.showEpisodes(this, epQueue, epLabel, ::switchEp) },
                { PlayerTrackDialogs.showAudioAndSubtitles(this, player) { t, m -> if (t == C.TRACK_TYPE_AUDIO) audioDone = true else if (t == C.TRACK_TYPE_TEXT) subDone = true; ui.showHud(m) } },
                { cancelCd(false); nextEp?.let(::switchEp) },
                { cancelCd(true) },
                { retryAttempt = 0; retryPlayback(true) },
                { vis -> binding.playerView.subtitleView?.setBottomPaddingFraction(if (vis) 0.26f else 0.08f) },
                { PlayerPipHelper.setBrightness(this, it) },
                { PlayerPipHelper.setVolume(audio, it) },
                { PlayerPipHelper.getBrightness(this) },
                { PlayerPipHelper.getVolume(audio) }
            )
        }
        applyIntent(intent, false)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent); setIntent(intent); cancelJobs(); releasePlayer(); applyIntent(intent, true); initPlayer()
    }

    private fun cancelJobs() {
        handler.removeCallbacks(retryRun); switchJob?.cancel(); switchJob = null; switching = false
        queueJob?.cancel(); queueJob = null; retryJob?.cancel(); retryJob = null
    }

    private fun applyIntent(src: Intent, isNew: Boolean) {
        cancelJobs()
        val id = src.getIntExtra(EXTRA_MEDIA_ID, 0)
        if (isNew || id != mediaId) {
            speed = 1.0f; resizeIdx = 0; manualQ = null; vidW = 16; vidH = 9
            ui.speedValue = 1.0f; ui.speedLabel = "1.0x"; ui.resizeLabel = "Fit"; ui.qualityLabel = "HD"
        }
        streamUrl = src.getStringExtra(EXTRA_STREAM_URL).orEmpty().trim(); dataUrl = null; mediaId = id
        val raw = src.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { "Netflix" }
        baseTitle = raw.replace(EP_SUFFIX_RX, "").trim().ifBlank { raw }
        epLabel = src.getStringExtra(EXTRA_EPISODE_LABEL)?.takeIf { it.isNotBlank() }
        posterUrl = src.getStringExtra(EXTRA_POSTER_URL)?.takeIf { it.isNotBlank() }
        isSeries = src.getBooleanExtra(EXTRA_IS_SERIES, false)
        triedHls = false; playReady = true; retryAttempt = 0; epQueue = emptyList(); nextEp = null
        ui.hasEpisodes = false; ui.nextEpLabel = null; ui.isLocked = false; ui.showSpeedStrip = false
        ui.showUnlockPill = false; ui.showNextCard = false; ui.errorMessage = null; ui.isRetrying = false
        ui.title = baseTitle; ui.subtitle = epLabel
        val exp = src.getLongExtra(EXTRA_RESUME_MS, -1L)
        val saved = if (exp >= 0L) exp else WatchHistoryStore.getResumePosition(this, mediaId, epLabel)
        playPos = if (saved > 5_000L) saved.also { ui.showHud("Resuming ${WatchHistoryStore.formatTime(it)}") } else 0L
        if (isSeries && mediaId != 0 && !isOffline) loadQueue()
    }

    private fun enterPip() {
        if (PlayerPipHelper.enterPip(this, player?.isPlaying == true, vidW, vidH)) { ui.inPipMode = true; ui.controlsVisible = false; ui.showSpeedStrip = false }
    }

    override fun onUserLeaveHint() { super.onUserLeaveHint(); if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S && player?.isPlaying == true) enterPip() }

    override fun onPictureInPictureModeChanged(inPip: Boolean, cfg: Configuration) {
        super.onPictureInPictureModeChanged(inPip, cfg); ui.inPipMode = inPip
        if (inPip) {
            ui.controlsVisible = false; ui.showSpeedStrip = false; ui.showNextCard = false
            binding.playerView.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
            binding.playerView.subtitleView?.setBottomPaddingFraction(0.06f)
            if (!pipBound) { PlayerPipHelper.registerReceiver(this, pipRx); pipBound = true }
        } else {
            if (pipBound) { runCatching { unregisterReceiver(pipRx) }; pipBound = false }
            binding.playerView.resizeMode = modes[resizeIdx]; PlayerTrackPrefs.hideSystemBars(this); ui.pingControls(true)
        }
    }

    private fun loadQueue() {
        val cached = PluginRepository.getCachedDetails(mediaId)?.episodes.orEmpty()
        if (cached.isNotEmpty()) { applyQueue(cached); return }
        queueJob = scope.launch { PluginRepository.loadMediaDetails(this@PlayerActivity, mediaId, false).onSuccess { if (it.episodes.isNotEmpty()) applyQueue(it.episodes) } }
    }

    private fun applyQueue(raw: List<com.lagradost.cloudstream3.Episode>) {
        epQueue = PlayerTrackPrefs.toEpisodeItems(raw); ui.hasEpisodes = epQueue.size > 1
        nextEp = if (isOffline) null else PlayerTrackPrefs.findNextEpisode(epQueue, epLabel)
        ui.nextEpLabel = nextEp?.label; nextDismissed = false; cancelCd(false)
    }

    private fun cancelCd(dismiss: Boolean) { cdRunning = false; handler.removeCallbacks(cdTick); ui.showNextCard = false; ui.nextCountdown = 0; if (dismiss) nextDismissed = true }

    private fun switchEp(target: PlayerEpItem) {
        if (mediaId == 0 || target.dataUrl.isBlank()) return
        if (!PluginRepository.isDeviceOnline(this)) { ui.showHud("You're offline"); toast("Connect to internet to load ${target.tag}"); return }
        handler.removeCallbacks(retryRun); retryJob?.cancel(); switchJob?.cancel()
        switching = true; cancelCd(false); ui.errorMessage = null; ui.isRetrying = false
        ui.isBuffering = true; ui.showHud("Loading ${target.tag}...", true); player?.pause()
        val job = scope.launch {
            val ref = currentCoroutineContext()[Job]
            try {
                PluginRepository.extractPlayableLinks(this@PlayerActivity, mediaId, target.dataUrl).onSuccess { links ->
                    currentCoroutineContext().ensureActive(); releasePlayer()
                    streamUrl = links.first().url; dataUrl = target.dataUrl; epLabel = target.tag; ui.subtitle = target.label
                    triedHls = false; playReady = true; retryAttempt = 0; manualQ = null; ui.qualityLabel = "HD"
                    playPos = WatchHistoryStore.getResumePosition(this@PlayerActivity, mediaId, target.tag).takeIf { it > 5_000L } ?: 0L
                    nextEp = PlayerTrackPrefs.findNextEpisode(epQueue, epLabel); ui.nextEpLabel = nextEp?.label; nextDismissed = false
                    ui.showHud("Playing ${target.tag}"); initPlayer()
                }.onFailure { err -> ui.isBuffering = false; ui.showHud("Failed to load ${target.tag}"); toast(err.message ?: "No stream found") }
            } finally { if (switchJob === ref) switching = false }
        }
        switchJob = job
    }

    private fun retryPlayback(refresh: Boolean) {
        handler.removeCallbacks(retryRun); retryJob?.cancel()
        if (!isOffline && !PluginRepository.isDeviceOnline(this)) { ui.isBuffering = false; ui.isRetrying = false; ui.errorMessage = "You're offline. Reconnect and tap Retry."; return }
        if (refresh && !isOffline && mediaId != 0) {
            ui.isRetrying = true; ui.isBuffering = true
            retryJob = scope.launch {
                val du = dataUrl ?: withContext(Dispatchers.IO) { PlayerPipHelper.resolveDataUrlForRetry(this@PlayerActivity, mediaId, isSeries, epLabel, epQueue) }
                if (!du.isNullOrBlank()) PluginRepository.extractPlayableLinks(this@PlayerActivity, mediaId, du).getOrNull()?.firstOrNull()?.let { streamUrl = it.url; dataUrl = du; triedHls = false }
                ui.isRetrying = false; ui.errorMessage = null; ui.isBuffering = true; playReady = true; releasePlayer(); initPlayer()
            }
            return
        }
        ui.isRetrying = false; ui.errorMessage = null; ui.isBuffering = true; playReady = true; releasePlayer(); initPlayer()
    }

    override fun onStart() { super.onStart(); initPlayer(); handler.post(poller) }
    override fun onResume() { super.onResume(); if (!ui.inPipMode) PlayerTrackPrefs.hideSystemBars(this); PlayerPipHelper.styleSubtitles(binding.playerView) }
    override fun onWindowFocusChanged(hasFocus: Boolean) { super.onWindowFocusChanged(hasFocus); if (hasFocus && !ui.inPipMode) PlayerTrackPrefs.hideSystemBars(this) }
    override fun onPause() { player?.let { saveProgress(it) }; super.onPause() }
    override fun finish() { player?.let { saveProgress(it) }; super.finish() }
    override fun onStop() { handler.removeCallbacks(poller); handler.removeCallbacks(retryRun); super.onStop(); releasePlayer() }
    override fun onDestroy() {
        cancelJobs(); if (pipBound) { runCatching { unregisterReceiver(pipRx) }; pipBound = false }
        handler.removeCallbacksAndMessages(null); scope.cancel(); releasePlayer()
        if (isFinishing) { PluginRepository.lastStreamHeaders = emptyMap(); PluginRepository.lastSubtitles = emptyList(); PluginRepository.lastVideoInterceptor = null }
        super.onDestroy()
    }

    private fun saveProgress(p: ExoPlayer, fin: Boolean = false) = PlayerPipHelper.persistWatch(this, mediaId, baseTitle, epLabel, p.currentPosition, p.duration, fin, posterUrl, isSeries)
    private fun refreshQ() { ui.qualityLabel = manualQ ?: PlayerTrackDialogs.activeVideoHeight(player).let { if (it > 0) "${it}p" else "HD" } }
    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    private fun initPlayer() {
        if (player != null) return
        val url = streamUrl
        if (url.isEmpty()) { toast("No stream URL"); finish(); return }
        audioDone = false; subDone = false

        val p = PlayerTrackPrefs.createExoPlayer(this, intent.getStringExtra(EXTRA_USER_AGENT), intent.getStringExtra(EXTRA_REFERER), isOffline)
        PlayerTrackPrefs.applyInitialHints(this, p)
        val hls = url.contains(".m3u8", true) || (!isOffline && url.contains("m3u8", true))
        p.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(st: Int) {
                if (st == Player.STATE_READY) { retryAttempt = 0; PlayerPipHelper.onStateReady(ui) }
                ui.isBuffering = st == Player.STATE_BUFFERING || switching
                if (st == Player.STATE_ENDED) {
                    saveProgress(p, true); PlayerPipHelper.updateParams(this@PlayerActivity, false, vidW, vidH)
                    if (nextEp != null && !ui.inPipMode) { ui.isLocked = false; nextDismissed = false; ui.showNextCard = true; cdRunning = true; ui.nextCountdown = 5; handler.removeCallbacks(cdTick); handler.postDelayed(cdTick, 1000L) }
                }
            }
            override fun onIsPlayingChanged(playing: Boolean) {
                ui.isPlaying = playing; PlayerPipHelper.updateParams(this@PlayerActivity, playing, vidW, vidH)
                if (!playing && p.playbackState == Player.STATE_READY) saveProgress(p)
                if (playing) refreshQ()
            }
            override fun onTracksChanged(tracks: Tracks) {
                refreshQ(); if (!audioDone || !subDone) PlayerTrackPrefs.applyOnTracksReady(this@PlayerActivity, p, tracks, audioDone, subDone).let { (a, s) -> audioDone = a; subDone = s }
            }
            override fun onVideoSizeChanged(sz: VideoSize) {
                if (sz.width > 0 && sz.height > 0) { vidW = sz.width; vidH = sz.height; PlayerPipHelper.updateParams(this@PlayerActivity, ui.isPlaying, vidW, vidH) }
                refreshQ(); if (isOffline && sz.height > 0 && mediaId != 0) DownloadStore.updateQualityLabel(this@PlayerActivity, mediaId, epLabel, sz.height)
            }
            override fun onPlayerError(err: PlaybackException) {
                playPos = p.currentPosition.coerceAtLeast(playPos)
                when (val act = PlayerPipHelper.decideErrorAction(err, isOffline, hls, triedHls, retryAttempt, mediaId)) {
                    PlayerPipHelper.ErrorAction.TryHls -> { triedHls = true; p.setMediaItem(PlayerTrackPrefs.buildMediaItem(this@PlayerActivity, url, true, isOffline)); p.prepare(); p.play() }
                    is PlayerPipHelper.ErrorAction.AutoRetry -> {
                        retryAttempt = act.attempt; ui.isBuffering = true; ui.showHud("Connection dropped — retrying (${act.attempt}/3)...", true)
                        handler.removeCallbacks(retryRun); handler.postDelayed(retryRun, act.delayMs)
                    }
                    is PlayerPipHelper.ErrorAction.RefreshLink -> { retryAttempt = act.attempt; retryPlayback(true) }
                    is PlayerPipHelper.ErrorAction.ShowError -> { ui.isBuffering = false; ui.isRetrying = false; ui.hudSticky = false; ui.errorMessage = act.message }
                }
            }
        })
        p.setMediaItem(PlayerTrackPrefs.buildMediaItem(this, url, hls, isOffline))
        p.setPlaybackSpeed(speed); binding.playerView.resizeMode = if (ui.inPipMode) AspectRatioFrameLayout.RESIZE_MODE_FIT else modes[resizeIdx]
        p.playWhenReady = playReady; p.seekTo(playPos); p.prepare()
        binding.playerView.player = p; player = p
    }

    private fun releasePlayer() {
        handler.removeCallbacks(retryRun)
        player?.let { p -> saveProgress(p); playPos = p.currentPosition; playReady = p.playWhenReady; binding.playerView.player = null; p.release() }
        player = null
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN && PlayerPipHelper.handleKeyDown(
                event.keyCode, player, ui, nextEp != null, { cancelCd(false); nextEp?.let(::switchEp) }, { cancelCd(true) }, { finish() }
            )
        ) return true
        return super.dispatchKeyEvent(event)
    }

    companion object {
        const val EXTRA_TITLE = "extra_title"; const val EXTRA_STREAM_URL = "extra_stream_url"
        const val EXTRA_USER_AGENT = "extra_user_agent"; const val EXTRA_REFERER = "extra_referer"
        const val EXTRA_MEDIA_ID = "extra_media_id"; const val EXTRA_EPISODE_LABEL = "extra_episode_label"
        const val EXTRA_POSTER_URL = "extra_poster_url"; const val EXTRA_IS_SERIES = "extra_is_series"
        const val EXTRA_RESUME_MS = "extra_resume_ms"
        private val EP_SUFFIX_RX = Regex("\\s*S\\d+\\s*E\\d+.*$", RegexOption.IGNORE_CASE)

        fun start(
            context: Context, title: String, streamUrl: String, userAgent: String? = null, referer: String? = null,
            mediaId: Int = 0, episodeLabel: String? = null, posterUrl: String? = null, isSeries: Boolean = false, resumePositionMs: Long = -1L
        ) = context.startActivity(PlayerPipHelper.buildStartIntent(context, title, streamUrl, userAgent, referer, mediaId, episodeLabel, posterUrl, isSeries, resumePositionMs))
    }
}

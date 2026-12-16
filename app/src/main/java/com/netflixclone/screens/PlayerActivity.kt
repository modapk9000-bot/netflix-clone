package com.netflixclone.screens

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.*
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.CaptionStyleCompat
import com.lagradost.cloudstream3.Episode
import com.netflixclone.databinding.ActivityPlayerBinding
import com.netflixclone.plugins.DownloadStore
import com.netflixclone.plugins.PluginRepository
import com.netflixclone.plugins.WatchHistoryStore
import kotlinx.coroutines.*
import kotlin.math.roundToInt

@OptIn(UnstableApi::class)
class PlayerActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPlayerBinding
    private lateinit var audio: AudioManager
    private val ui = PlayerUiState()
    private val handler = Handler(Looper.getMainLooper())
    private val playerScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private var exoPlayer: ExoPlayer? = null
    private var streamUrl = ""; private var playPos = 0L; private var playReady = true
    private var triedHls = false; private var resumeInit = false
    private var mediaId = 0; private var baseTitle = "Netflix"
    private var epLabel: String? = null; private var posterUrl: String? = null; private var isSeries = false
    private var epQueue: List<PlayerEpItem> = emptyList(); private var nextEp: PlayerEpItem? = null
    private var switching = false; private var nextDismissed = false; private var cdRunning = false
    private var currentSpeed = 1.0f; private var resizeIdx = 0; private var manualQuality: String? = null

    private val resizeModes = intArrayOf(AspectRatioFrameLayout.RESIZE_MODE_FIT, AspectRatioFrameLayout.RESIZE_MODE_ZOOM, AspectRatioFrameLayout.RESIZE_MODE_FILL)
    private val resizeNames = arrayOf("Fit", "Zoom", "Fill")
    private val isOffline get() = streamUrl.startsWith("file://", true) || streamUrl.startsWith("content://", true)

    private val poller = object : Runnable {
        override fun run() {
            exoPlayer?.let { p ->
                val dur = p.duration.takeIf { it > 0L } ?: 0L
                val pos = p.currentPosition.coerceAtLeast(0L)
                ui.positionMs = pos; ui.bufferedMs = p.bufferedPosition.coerceAtLeast(pos); ui.durationMs = dur
                if (nextEp != null && !ui.isLocked && !nextDismissed && !cdRunning && dur > 60_000L && pos > 0L) {
                    val left = dur - pos
                    if (left in 1L..20_000L) ui.showNextCard = true else if (left > 22_000L) ui.showNextCard = false
                }
            }
            handler.postDelayed(this, 400L)
        }
    }

    private val cdTick = object : Runnable {
        override fun run() {
            if (!cdRunning || nextEp == null) return
            if (ui.nextCountdown <= 0) { cancelCountdown(false); nextEp?.let(::switchToEpisode); return }
            ui.nextCountdown--; handler.postDelayed(this, 1000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) window.attributes = window.attributes.apply { layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        audio = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        binding = ActivityPlayerBinding.inflate(layoutInflater)
        setContentView(binding.root); hideSystemUi()

        binding.playerView.subtitleView?.apply {
            setApplyEmbeddedStyles(false); setApplyEmbeddedFontSizes(false); setBottomPaddingFraction(0.10f)
            setStyle(CaptionStyleCompat(android.graphics.Color.WHITE, android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT, CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW, android.graphics.Color.BLACK, android.graphics.Typeface.DEFAULT_BOLD))
        }

        streamUrl = intent.getStringExtra(EXTRA_STREAM_URL).orEmpty().trim()
        val rawTitle = intent.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { "Netflix" }
        baseTitle = rawTitle.replace(EP_SUFFIX_REGEX, "").trim().ifBlank { rawTitle }
        mediaId = intent.getIntExtra(EXTRA_MEDIA_ID, 0)
        epLabel = intent.getStringExtra(EXTRA_EPISODE_LABEL)?.takeIf { it.isNotBlank() }
        posterUrl = intent.getStringExtra(EXTRA_POSTER_URL)?.takeIf { it.isNotBlank() }
        isSeries = intent.getBooleanExtra(EXTRA_IS_SERIES, false)
        ui.title = baseTitle; ui.subtitle = epLabel

        binding.playerOverlayCompose.setContent {
            NetflixPlayerOverlay(
                st = ui, onBack = { finish() },
                onTogglePlay = { exoPlayer?.let { p -> if (p.isPlaying) p.pause() else p.play() } },
                onSeekBy = { d -> exoPlayer?.let { p -> p.seekTo((p.currentPosition + d).coerceIn(0L, p.duration.takeIf { it > 0L } ?: Long.MAX_VALUE)); ui.positionMs = p.currentPosition } },
                onSeekTo = { ms -> exoPlayer?.seekTo(ms); ui.positionMs = ms },
                onOpenQuality = { PlayerTrackDialogs.showQuality(this, exoPlayer) { l, m -> manualQuality = if (l == "Auto") null else l; ui.qualityLabel = l; ui.showHud(m) } },
                onCycleResize = { resizeIdx = (resizeIdx + 1) % resizeModes.size; binding.playerView.resizeMode = resizeModes[resizeIdx]; ui.resizeLabel = resizeNames[resizeIdx]; ui.showHud("Screen: ${resizeNames[resizeIdx]}") },
                onOpenSpeed = { PlayerTrackDialogs.showSpeed(this, exoPlayer, currentSpeed) { s, l -> currentSpeed = s; ui.speedLabel = l; ui.showHud("Speed $l") } },
                onOpenEpisodes = { PlayerTrackDialogs.showEpisodes(this, epQueue, epLabel) { switchToEpisode(it) } },
                onOpenAudioSubs = { PlayerTrackDialogs.showAudioAndSubtitles(this, exoPlayer) { ui.showHud(it) } },
                onNextEpisode = { cancelCountdown(false); nextEp?.let(::switchToEpisode) },
                onCancelNext = { cancelCountdown(true) },
                onAdjustBrightness = { f -> val nb = f.coerceIn(0.02f, 1f); window.attributes = window.attributes.apply { screenBrightness = nb }; nb },
                onAdjustVolume = { f -> val m = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1); val v = (f * m).roundToInt().coerceIn(0, m); audio.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0); v.toFloat() / m },
                getStartBrightness = { window.attributes.screenBrightness.let { if (it in 0f..1f) it else 0.5f } },
                getStartVolume = { audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }
            )
        }

        if (!resumeInit) {
            resumeInit = true
            val exp = intent.getLongExtra(EXTRA_RESUME_MS, -1L)
            val saved = if (exp >= 0L) exp else WatchHistoryStore.getResumePosition(this, mediaId, epLabel)
            if (saved > 5_000L) { playPos = saved; ui.showHud("Resuming ${WatchHistoryStore.formatTime(saved)}") }
        }
        if (isSeries && mediaId != 0 && !isOffline) loadEpisodeQueue()
    }

    private fun loadEpisodeQueue() {
        val cached = PluginRepository.getCachedDetails(mediaId)?.episodes.orEmpty()
        if (cached.isNotEmpty()) { applyQueue(cached); return }
        playerScope.launch { PluginRepository.loadMediaDetails(this@PlayerActivity, mediaId, false).onSuccess { if (it.episodes.isNotEmpty()) applyQueue(it.episodes) } }
    }

    private fun applyQueue(raw: List<Episode>) {
        epQueue = raw.groupBy { it.season ?: 1 }.toSortedMap().flatMap { (s, list) ->
            list.mapIndexed { i, ep -> val n = ep.episode ?: (i + 1); PlayerEpItem(s, n, "S$s E$n", ep.name?.ifBlank { null }, ep.data) }
        }
        ui.hasEpisodes = epQueue.size > 1; refreshNextEpisode()
    }

    private fun refreshNextEpisode() {
        val tag = epLabel
        if (isOffline || epQueue.isEmpty() || tag.isNullOrBlank()) { nextEp = null; ui.nextEpLabel = null; return }
        val m = EP_TAG_REGEX.find(tag)
        val idx = if (m != null) epQueue.indexOfFirst { it.s == m.groupValues[1].toIntOrNull() && it.e == m.groupValues[2].toIntOrNull() }
        else epQueue.indexOfFirst { it.tag.equals(tag, true) }
        nextEp = if (idx >= 0) epQueue.getOrNull(idx + 1) else null
        ui.nextEpLabel = nextEp?.label; nextDismissed = false; cancelCountdown(false)
    }

    private fun cancelCountdown(dismiss: Boolean) {
        cdRunning = false; handler.removeCallbacks(cdTick); ui.showNextCard = false; ui.nextCountdown = 0
        if (dismiss) nextDismissed = true
    }

    private fun switchToEpisode(target: PlayerEpItem) {
        if (switching || mediaId == 0 || target.dataUrl.isBlank()) return
        switching = true; cancelCountdown(false); ui.isBuffering = true; ui.showHud("Loading ${target.tag}...", true)
        exoPlayer?.pause()
        playerScope.launch {
            PluginRepository.extractPlayableLinks(this@PlayerActivity, mediaId, target.dataUrl).onSuccess { links ->
                val b = links.first()
                PluginRepository.lastStreamHeaders = buildMap { putAll(b.headers); if (b.referer.isNotBlank() && !containsKey("Referer")) put("Referer", b.referer) }
                releasePlayer()
                streamUrl = b.url; epLabel = target.tag; ui.subtitle = target.label; triedHls = false; playReady = true
                playPos = WatchHistoryStore.getResumePosition(this@PlayerActivity, mediaId, target.tag).takeIf { it > 5_000L } ?: 0L
                refreshNextEpisode(); switching = false; ui.showHud("Playing ${target.tag}"); initializePlayer()
            }.onFailure { err ->
                switching = false; ui.isBuffering = false; ui.showHud("Failed to load ${target.tag}")
                Toast.makeText(this@PlayerActivity, err.message ?: "No stream found", Toast.LENGTH_LONG).show()
            }
        }
    }

    override fun onStart() { super.onStart(); initializePlayer(); handler.post(poller) }
    override fun onPause() { exoPlayer?.let { saveProgress(it, false) }; super.onPause() }
    override fun finish() { exoPlayer?.let { saveProgress(it, false) }; super.finish() }
    override fun onStop() { handler.removeCallbacks(poller); super.onStop(); releasePlayer() }
    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null); playerScope.cancel(); releasePlayer()
        if (isFinishing) { PluginRepository.lastStreamHeaders = emptyMap(); PluginRepository.lastSubtitles = emptyList() }
        super.onDestroy()
    }

    private fun saveProgress(p: ExoPlayer, finished: Boolean = false) {
        if (mediaId == 0) return
        val dur = p.duration.takeIf { it > 0L } ?: 0L
        val pos = if (finished && dur > 0L) dur else p.currentPosition.coerceAtLeast(0L)
        val c = PluginRepository.getCachedItem(mediaId)
        val t = c?.title?.takeIf { it.isNotBlank() && !it.equals(c.apiName, true) } ?: baseTitle
        WatchHistoryStore.saveProgress(this, mediaId, t, epLabel, pos, dur, c?.url.orEmpty(), c?.apiName.orEmpty(), posterUrl ?: c?.posterUrl, isSeries)
    }

    private fun refreshQualityChip() {
        val h = PlayerTrackDialogs.activeVideoHeight(exoPlayer)
        ui.qualityLabel = manualQuality ?: if (h > 0) "${h}p" else "HD"
    }

    private fun initializePlayer() {
        if (exoPlayer != null) return
        val url = streamUrl
        if (url.isEmpty()) { Toast.makeText(this, "No stream URL", Toast.LENGTH_SHORT).show(); finish(); return }

        val player = PlayerTrackDialogs.createExoPlayer(this, intent.getStringExtra(EXTRA_USER_AGENT), intent.getStringExtra(EXTRA_REFERER))
        val hls = url.contains(".m3u8", true) || (!isOffline && url.contains("m3u8", true))
        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(st: Int) {
                ui.isBuffering = st == Player.STATE_BUFFERING || switching
                if (st == Player.STATE_ENDED) {
                    saveProgress(player, true)
                    if (nextEp != null) { ui.isLocked = false; nextDismissed = false; ui.showNextCard = true; cdRunning = true; ui.nextCountdown = 5; handler.removeCallbacks(cdTick); handler.postDelayed(cdTick, 1000L) }
                }
            }
            override fun onIsPlayingChanged(playing: Boolean) {
                ui.isPlaying = playing
                if (!playing && player.playbackState == Player.STATE_READY) saveProgress(player, false)
                if (playing) refreshQualityChip()
            }
            override fun onTracksChanged(tracks: Tracks) { refreshQualityChip() }
            override fun onVideoSizeChanged(sz: VideoSize) {
                refreshQualityChip()
                if (isOffline && sz.height > 0 && mediaId != 0) DownloadStore.updateQualityLabel(this@PlayerActivity, mediaId, epLabel, sz.height)
            }
            override fun onPlayerError(err: PlaybackException) {
                val cErr = err.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED || err.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED
                if (!isOffline && !hls && !triedHls && cErr) { triedHls = true; player.setMediaItem(PlayerTrackDialogs.buildMediaItem(this@PlayerActivity, url, true, isOffline)); player.prepare(); player.play(); return }
                ui.isBuffering = false
                Toast.makeText(this@PlayerActivity, "Playback error: ${err.errorCodeName}", Toast.LENGTH_LONG).show()
            }
        })

        player.setMediaItem(PlayerTrackDialogs.buildMediaItem(this, url, hls, isOffline))
        player.setPlaybackSpeed(currentSpeed); binding.playerView.resizeMode = resizeModes[resizeIdx]
        player.playWhenReady = playReady; player.seekTo(playPos); player.prepare()
        binding.playerView.player = player; exoPlayer = player
    }

    private fun releasePlayer() {
        exoPlayer?.let { p -> saveProgress(p, false); playPos = p.currentPosition; playReady = p.playWhenReady; binding.playerView.player = null; p.release() }
        exoPlayer = null
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            val p = exoPlayer
            when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                    if (p?.playbackState == Player.STATE_ENDED && nextEp != null) { cancelCountdown(false); nextEp?.let(::switchToEpisode); return true }
                    if (p != null) { if (p.isPlaying) p.pause() else p.play(); ui.pingControls(true); return true }
                }
                KeyEvent.KEYCODE_DPAD_LEFT -> if (p != null) { p.seekTo((p.currentPosition - SEEK_MS).coerceAtLeast(0L)); ui.pingControls(true); return true }
                KeyEvent.KEYCODE_DPAD_RIGHT -> if (p != null) { p.seekTo((p.currentPosition + SEEK_MS).coerceAtMost(p.duration.takeIf { it > 0L } ?: Long.MAX_VALUE)); ui.pingControls(true); return true }
                KeyEvent.KEYCODE_MEDIA_NEXT -> if (nextEp != null) { cancelCountdown(false); nextEp?.let(::switchToEpisode); return true }
                KeyEvent.KEYCODE_BACK -> {
                    if (ui.isLocked) { ui.showUnlockPill = true; return true }
                    if (ui.showNextCard) { cancelCountdown(true); return true }
                    finish(); return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun hideSystemUi() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply { hide(WindowInsetsCompat.Type.systemBars()); systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE }
    }

    companion object {
        const val EXTRA_TITLE = "extra_title"; const val EXTRA_STREAM_URL = "extra_stream_url"
        const val EXTRA_USER_AGENT = "extra_user_agent"; const val EXTRA_REFERER = "extra_referer"
        const val EXTRA_MEDIA_ID = "extra_media_id"; const val EXTRA_EPISODE_LABEL = "extra_episode_label"
        const val EXTRA_POSTER_URL = "extra_poster_url"; const val EXTRA_IS_SERIES = "extra_is_series"
        const val EXTRA_RESUME_MS = "extra_resume_ms"
        private val EP_TAG_REGEX = Regex("S(\\d+)\\s*E(\\d+)", RegexOption.IGNORE_CASE)
        private val EP_SUFFIX_REGEX = Regex("\\s*S\\d+\\s*E\\d+.*$", RegexOption.IGNORE_CASE)
        private const val SEEK_MS = 10_000L

        fun start(
            context: Context, title: String, streamUrl: String, userAgent: String? = null, referer: String? = null,
            mediaId: Int = 0, episodeLabel: String? = null, posterUrl: String? = null, isSeries: Boolean = false, resumePositionMs: Long = -1L
        ) {
            context.startActivity(Intent(context, PlayerActivity::class.java).apply {
                putExtra(EXTRA_TITLE, title); putExtra(EXTRA_STREAM_URL, streamUrl)
                if (!userAgent.isNullOrBlank()) putExtra(EXTRA_USER_AGENT, userAgent)
                if (!referer.isNullOrBlank()) putExtra(EXTRA_REFERER, referer)
                if (mediaId != 0) putExtra(EXTRA_MEDIA_ID, mediaId)
                if (!episodeLabel.isNullOrBlank()) putExtra(EXTRA_EPISODE_LABEL, episodeLabel)
                if (!posterUrl.isNullOrBlank()) putExtra(EXTRA_POSTER_URL, posterUrl)
                putExtra(EXTRA_IS_SERIES, isSeries)
                if (resumePositionMs >= 0L) putExtra(EXTRA_RESUME_MS, resumePositionMs)
            })
        }
    }
}


package com.netflixclone.screens

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.*
import android.widget.FrameLayout
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.*
import androidx.media3.common.*
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.lagradost.cloudstream3.Episode
import com.netflixclone.databinding.ActivityPlayerBinding
import com.netflixclone.plugins.DownloadStore
import com.netflixclone.plugins.PluginRepository
import com.netflixclone.plugins.WatchHistoryStore
import kotlinx.coroutines.*

@OptIn(UnstableApi::class)
class PlayerActivity : AppCompatActivity() {

    private data class EpSlot(val s: Int, val e: Int, val tag: String, val name: String?, val dataUrl: String) {
        val label get() = if (!name.isNullOrBlank() && !name.equals("Episode $e", true)) "$tag  •  $name" else tag
    }

    private lateinit var binding: ActivityPlayerBinding
    private lateinit var proControls: PlayerProControls
    private val playerScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private var exoPlayer: ExoPlayer? = null
    private var streamUrl = ""; private var playPos = 0L; private var playReady = true
    private var triedHls = false; private var resumeInit = false
    private var mediaId = 0; private var mediaTitle = "Netflix"; private var baseTitle = "Netflix"
    private var epLabel: String? = null; private var posterUrl: String? = null; private var isSeries = false
    private var epQueue: List<EpSlot> = emptyList(); private var nextEp: EpSlot? = null; private var switching = false

    private val isOffline get() = streamUrl.startsWith("file://", true) || streamUrl.startsWith("content://", true)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) window.attributes = window.attributes.apply { layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        binding = ActivityPlayerBinding.inflate(layoutInflater)
        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK); addView(binding.root, FrameLayout.LayoutParams(-1, -1)) }
        setContentView(root); hideSystemUi()

        streamUrl = intent.getStringExtra(EXTRA_STREAM_URL).orEmpty().trim()
        mediaTitle = intent.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { "Netflix" }
        baseTitle = mediaTitle.replace(EP_SUFFIX_REGEX, "").trim().ifBlank { mediaTitle }
        mediaId = intent.getIntExtra(EXTRA_MEDIA_ID, 0)
        epLabel = intent.getStringExtra(EXTRA_EPISODE_LABEL)?.takeIf { it.isNotBlank() }
        posterUrl = intent.getStringExtra(EXTRA_POSTER_URL)?.takeIf { it.isNotBlank() }
        isSeries = intent.getBooleanExtra(EXTRA_IS_SERIES, false)

        binding.playerTitleText.text = mediaTitle
        binding.backButton.setOnClickListener { finish() }
        binding.playerView.setShowNextButton(false); binding.playerView.setShowPreviousButton(false)

        proControls = PlayerProControls(this, binding.playerView, binding.playerTitleBar, { exoPlayer }, { switchToNextEpisode() })
        proControls.attach(root)

        if (!resumeInit) {
            resumeInit = true
            val exp = intent.getLongExtra(EXTRA_RESUME_MS, -1L)
            val saved = if (exp >= 0L) exp else WatchHistoryStore.getResumePosition(this, mediaId, epLabel)
            if (saved > 5_000L) { playPos = saved; proControls.showHud("Resuming ${WatchHistoryStore.formatTime(saved)}", 1600L) }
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
            list.mapIndexed { i, ep -> val n = ep.episode ?: (i + 1); EpSlot(s, n, "S$s E$n", ep.name?.ifBlank { null }, ep.data) }
        }
        refreshNextEpisode()
    }

    private fun refreshNextEpisode() {
        val tag = epLabel
        if (isOffline || epQueue.isEmpty() || tag.isNullOrBlank()) { nextEp = null; proControls.setNextEpisodeLabel(null); return }
        val m = EP_TAG_REGEX.find(tag)
        val idx = if (m != null) epQueue.indexOfFirst { it.s == m.groupValues[1].toIntOrNull() && it.e == m.groupValues[2].toIntOrNull() }
        else epQueue.indexOfFirst { it.tag.equals(tag, true) }
        nextEp = if (idx >= 0) epQueue.getOrNull(idx + 1) else null
        proControls.setNextEpisodeLabel(nextEp?.label)
    }

    private fun switchToNextEpisode() {
        val target = nextEp ?: return
        if (switching || mediaId == 0 || target.dataUrl.isBlank()) return
        switching = true; proControls.cancelNextCountdown(false); proControls.showHud("Loading ${target.tag}...", 0L)
        binding.loadingSpinner.visibility = View.VISIBLE; exoPlayer?.pause()

        playerScope.launch {
            PluginRepository.extractPlayableLinks(this@PlayerActivity, mediaId, target.dataUrl).onSuccess { links ->
                val best = links.first()
                PluginRepository.lastStreamHeaders = buildMap { putAll(best.headers); if (best.referer.isNotBlank() && !containsKey("Referer")) put("Referer", best.referer) }
                releasePlayer()
                streamUrl = best.url; epLabel = target.tag; mediaTitle = "$baseTitle ${target.tag}"
                binding.playerTitleText.text = mediaTitle; triedHls = false; playReady = true
                val saved = WatchHistoryStore.getResumePosition(this@PlayerActivity, mediaId, target.tag)
                playPos = if (saved > 5_000L) saved else 0L
                refreshNextEpisode(); switching = false; proControls.showHud("Playing ${target.tag}", 1300L); initializePlayer()
            }.onFailure { err ->
                switching = false; binding.loadingSpinner.visibility = View.GONE
                proControls.showHud("Failed to load ${target.tag}", 1500L)
                Toast.makeText(this@PlayerActivity, err.message ?: "No stream found", Toast.LENGTH_LONG).show()
            }
        }
    }

    override fun onStart() { super.onStart(); initializePlayer() }
    override fun onPause() { exoPlayer?.let { saveProgress(it, false) }; super.onPause() }
    override fun finish() { exoPlayer?.let { saveProgress(it, false) }; super.finish() }
    override fun onStop() { super.onStop(); releasePlayer() }

    override fun onDestroy() {
        playerScope.cancel(); proControls.destroy(); releasePlayer()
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

    private fun initializePlayer() {
        if (exoPlayer != null) return
        val url = streamUrl
        if (url.isEmpty()) { Toast.makeText(this, "No stream URL", Toast.LENGTH_SHORT).show(); finish(); return }

        val hdrs = mutableMapOf<String, String>()
        PluginRepository.lastStreamHeaders.forEach { (k, v) -> if (k.isNotBlank() && v.isNotBlank() && !k.equals("Host", true)) hdrs[k] = v }
        val uaKey = hdrs.keys.firstOrNull { it.equals("User-Agent", true) }
        val ua = intent.getStringExtra(EXTRA_USER_AGENT)?.takeIf { it.isNotBlank() } ?: uaKey?.let { hdrs.remove(it) }?.takeIf { it.isNotBlank() } ?: DEFAULT_UA
        intent.getStringExtra(EXTRA_REFERER)?.takeIf { it.isNotBlank() }?.let { hdrs["Referer"] = it }

        val http = DefaultHttpDataSource.Factory().setUserAgent(ua).setAllowCrossProtocolRedirects(true).setConnectTimeoutMs(15000).setReadTimeoutMs(20000)
        if (hdrs.isNotEmpty()) http.setDefaultRequestProperties(hdrs)
        val dsFactory = DefaultDataSource.Factory(this, http)

        val player = ExoPlayer.Builder(this).setMediaSourceFactory(DefaultMediaSourceFactory(dsFactory))
            .setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(15000, 30000, 2500, 5000).build()).build()

        val hls = url.contains(".m3u8", true) || (!isOffline && url.contains("m3u8", true))
        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(st: Int) {
                binding.loadingSpinner.visibility = if (st == Player.STATE_BUFFERING || switching) View.VISIBLE else View.GONE
                if (st == Player.STATE_ENDED) { saveProgress(player, true); proControls.onPlaybackEnded() }
            }
            override fun onIsPlayingChanged(playing: Boolean) {
                if (!playing && player.playbackState == Player.STATE_READY) saveProgress(player, false)
                if (playing) proControls.refreshQualityLabel()
            }
            override fun onTracksChanged(tracks: Tracks) { proControls.refreshQualityLabel() }
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                proControls.refreshQualityLabel()
                if (isOffline && videoSize.height > 0 && mediaId != 0) DownloadStore.updateQualityLabel(this@PlayerActivity, mediaId, epLabel, videoSize.height)
            }
            override fun onPlayerError(err: PlaybackException) {
                val cErr = err.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED || err.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED
                if (!isOffline && !hls && !triedHls && cErr) { triedHls = true; player.setMediaItem(buildMediaItem(url, true)); player.prepare(); player.play(); return }
                binding.loadingSpinner.visibility = View.GONE
                val d = err.cause?.message?.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
                Toast.makeText(this@PlayerActivity, "Playback error: ${err.errorCodeName}$d", Toast.LENGTH_LONG).show()
            }
        })

        player.setMediaItem(buildMediaItem(url, hls))
        proControls.applyToPlayer(player); player.playWhenReady = playReady; player.seekTo(playPos); player.prepare()
        binding.playerView.player = player; exoPlayer = player
    }

    private fun buildMediaItem(url: String, hls: Boolean): MediaItem {
        val b = MediaItem.Builder().setUri(url)
        if (hls) b.setMimeType(MimeTypes.APPLICATION_M3U8)
        var def = false
        val subPairs = if (isOffline) DownloadStore.getLocalSubtitles(this, url)
        else PluginRepository.lastSubtitles.filter { it.url.startsWith("http", true) }.map { it.lang to it.url }
        val subs = subPairs.map { (lang, subUri) ->
            val d = !def && lang.contains("en", true); if (d) def = true
            MediaItem.SubtitleConfiguration.Builder(Uri.parse(subUri)).setMimeType(guessMime(subUri))
                .setLanguage(lang).setLabel(lang).setSelectionFlags(if (d) C.SELECTION_FLAG_DEFAULT else 0).build()
        }
        if (subs.isNotEmpty()) b.setSubtitleConfigurations(subs)
        return b.build()
    }

    private fun guessMime(url: String) = when {
        url.substringBefore('?').endsWith(".srt", true) -> MimeTypes.APPLICATION_SUBRIP
        url.substringBefore('?').endsWith(".ass", true) || url.substringBefore('?').endsWith(".ssa", true) -> MimeTypes.TEXT_SSA
        url.substringBefore('?').endsWith(".ttml", true) || url.substringBefore('?').endsWith(".xml", true) -> MimeTypes.APPLICATION_TTML
        else -> MimeTypes.TEXT_VTT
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
                    if (p?.playbackState == Player.STATE_ENDED && nextEp != null) { switchToNextEpisode(); return true }
                    if (p != null) { if (p.isPlaying) p.pause() else p.play(); binding.playerView.showController(); return true }
                }
                KeyEvent.KEYCODE_DPAD_LEFT -> if (p != null) { p.seekTo((p.currentPosition - SEEK_MS).coerceAtLeast(0L)); binding.playerView.showController(); return true }
                KeyEvent.KEYCODE_DPAD_RIGHT -> if (p != null) { val d = p.duration.takeIf { it > 0L } ?: Long.MAX_VALUE; p.seekTo((p.currentPosition + SEEK_MS).coerceAtMost(d)); binding.playerView.showController(); return true }
                KeyEvent.KEYCODE_MEDIA_NEXT -> if (nextEp != null) { switchToNextEpisode(); return true }
                KeyEvent.KEYCODE_BACK -> {
                    if (proControls.isLocked) { proControls.showUnlockPill(); return true }
                    if (proControls.isNextCardVisible()) { proControls.cancelNextCountdown(true); return true }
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
        private const val DEFAULT_UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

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

package com.netflixclone.screens

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.netflixclone.databinding.ActivityPlayerBinding
import com.netflixclone.plugins.PluginRepository
import com.netflixclone.plugins.WatchHistoryStore

@OptIn(UnstableApi::class)
class PlayerActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPlayerBinding
    private lateinit var proControls: PlayerProControls
    private var exoPlayer: ExoPlayer? = null
    private var playbackPosition = 0L
    private var playWhenReadyState = true
    private var triedHlsFallback = false
    private var resumeInitialized = false

    private var mediaId = 0
    private var mediaTitle = "Nightflix"
    private var episodeLabel: String? = null
    private var posterUrl: String? = null
    private var isSeries = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        binding = ActivityPlayerBinding.inflate(layoutInflater)
        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            addView(binding.root, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            ))
        }
        setContentView(root)
        hideSystemUi()

        mediaTitle = intent.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { "Nightflix" }
        mediaId = intent.getIntExtra(EXTRA_MEDIA_ID, 0)
        episodeLabel = intent.getStringExtra(EXTRA_EPISODE_LABEL)?.takeIf { it.isNotBlank() }
        posterUrl = intent.getStringExtra(EXTRA_POSTER_URL)?.takeIf { it.isNotBlank() }
        isSeries = intent.getBooleanExtra(EXTRA_IS_SERIES, false)

        binding.playerTitleText.text = mediaTitle
        binding.backButton.setOnClickListener { finish() }

        proControls = PlayerProControls(this, binding.playerView, binding.playerTitleBar) { exoPlayer }
        proControls.attach(root)

        if (!resumeInitialized) {
            resumeInitialized = true
            val explicit = intent.getLongExtra(EXTRA_RESUME_MS, -1L)
            val saved = if (explicit >= 0L) explicit else WatchHistoryStore.getResumePosition(this, mediaId, episodeLabel)
            if (saved > 5_000L) {
                playbackPosition = saved
                proControls.showHud("Resuming ${WatchHistoryStore.formatTime(saved)}", 1600L)
            }
        }
    }

    override fun onStart() { super.onStart(); initializePlayer() }
    override fun onStop() { super.onStop(); releasePlayer() }

    override fun onDestroy() {
        proControls.destroy()
        releasePlayer()
        if (isFinishing) {
            PluginRepository.lastStreamHeaders = emptyMap()
            PluginRepository.lastSubtitles = emptyList()
        }
        super.onDestroy()
    }

    private fun saveWatchProgress(player: ExoPlayer, finished: Boolean = false) {
        if (mediaId == 0) return
        val dur = player.duration.takeIf { it > 0L } ?: 0L
        val pos = if (finished && dur > 0L) dur else player.currentPosition.coerceAtLeast(0L)
        val cached = PluginRepository.getCachedItem(mediaId)
        val baseTitle = cached?.title?.takeIf { it.isNotBlank() && !it.equals(cached.apiName, true) } ?: mediaTitle
        WatchHistoryStore.saveProgress(
            this, mediaId, baseTitle, episodeLabel, pos, dur,
            cached?.url.orEmpty(), cached?.apiName.orEmpty(), posterUrl ?: cached?.posterUrl, isSeries
        )
    }

    private fun initializePlayer() {
        if (exoPlayer != null) return
        val streamUrl = intent.getStringExtra(EXTRA_STREAM_URL).orEmpty().trim()
        if (streamUrl.isEmpty()) {
            Toast.makeText(this, "No stream URL available", Toast.LENGTH_SHORT).show(); finish(); return
        }

        val headers = mutableMapOf<String, String>()
        PluginRepository.lastStreamHeaders.forEach { (k, v) ->
            if (k.isNotBlank() && v.isNotBlank() && !k.equals("Host", true)) headers[k] = v
        }
        val uaKey = headers.keys.firstOrNull { it.equals("User-Agent", true) }
        val userAgent = intent.getStringExtra(EXTRA_USER_AGENT)?.takeIf { it.isNotBlank() }
            ?: uaKey?.let { headers.remove(it) }?.takeIf { it.isNotBlank() } ?: DEFAULT_USER_AGENT
        intent.getStringExtra(EXTRA_REFERER)?.takeIf { it.isNotBlank() }?.let { headers["Referer"] = it }

        val httpFactory = DefaultHttpDataSource.Factory().setUserAgent(userAgent)
            .setAllowCrossProtocolRedirects(true).setConnectTimeoutMs(15000).setReadTimeoutMs(20000)
        if (headers.isNotEmpty()) httpFactory.setDefaultRequestProperties(headers)

        val loadControl = DefaultLoadControl.Builder().setBufferDurationsMs(15000, 30000, 2500, 5000).build()
        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(httpFactory))
            .setLoadControl(loadControl).build()

        val forceHls = streamUrl.contains("m3u8", ignoreCase = true)
        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                binding.loadingSpinner.visibility = if (state == Player.STATE_BUFFERING) View.VISIBLE else View.GONE
                if (state == Player.STATE_ENDED) saveWatchProgress(player, finished = true)
            }
            override fun onIsPlayingChanged(playing: Boolean) {
                if (!playing && player.playbackState == Player.STATE_READY) saveWatchProgress(player, false)
            }
            override fun onPlayerError(error: PlaybackException) {
                val containerErr = error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED ||
                    error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED
                if (!forceHls && !triedHlsFallback && containerErr) {
                    triedHlsFallback = true
                    player.setMediaItem(buildMediaItem(streamUrl, true)); player.prepare(); player.play(); return
                }
                binding.loadingSpinner.visibility = View.GONE
                val detail = error.cause?.message?.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
                Toast.makeText(this@PlayerActivity, "Playback error: ${error.errorCodeName}$detail", Toast.LENGTH_LONG).show()
            }
        })

        player.setMediaItem(buildMediaItem(streamUrl, forceHls))
        proControls.applyToPlayer(player)
        player.playWhenReady = playWhenReadyState
        player.seekTo(playbackPosition)
        player.prepare()
        binding.playerView.player = player
        exoPlayer = player
    }

    private fun buildMediaItem(streamUrl: String, forceHls: Boolean): MediaItem {
        val builder = MediaItem.Builder().setUri(streamUrl)
        if (forceHls) builder.setMimeType(MimeTypes.APPLICATION_M3U8)
        var defaultMarked = false
        val subs = PluginRepository.lastSubtitles.filter { it.url.startsWith("http", true) }.map { sub ->
            val isDef = !defaultMarked && sub.lang.contains("en", true)
            if (isDef) defaultMarked = true
            MediaItem.SubtitleConfiguration.Builder(Uri.parse(sub.url))
                .setMimeType(guessSubMime(sub.url)).setLanguage(sub.lang).setLabel(sub.lang)
                .setSelectionFlags(if (isDef) C.SELECTION_FLAG_DEFAULT else 0).build()
        }
        if (subs.isNotEmpty()) builder.setSubtitleConfigurations(subs)
        return builder.build()
    }

    private fun guessSubMime(url: String): String = when {
        url.substringBefore('?').endsWith(".srt", true) -> MimeTypes.APPLICATION_SUBRIP
        url.substringBefore('?').endsWith(".ass", true) || url.substringBefore('?').endsWith(".ssa", true) -> MimeTypes.TEXT_SSA
        url.substringBefore('?').endsWith(".ttml", true) || url.substringBefore('?').endsWith(".xml", true) -> MimeTypes.APPLICATION_TTML
        else -> MimeTypes.TEXT_VTT
    }

    private fun releasePlayer() {
        exoPlayer?.let { p ->
            saveWatchProgress(p, false)
            playbackPosition = p.currentPosition
            playWhenReadyState = p.playWhenReady
            binding.playerView.player = null
            p.release()
        }
        exoPlayer = null
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            val p = exoPlayer
            when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE ->
                    if (p != null) { if (p.isPlaying) p.pause() else p.play(); binding.playerView.showController(); return true }
                KeyEvent.KEYCODE_DPAD_LEFT ->
                    if (p != null) { p.seekTo((p.currentPosition - SEEK_INCREMENT_MS).coerceAtLeast(0L)); binding.playerView.showController(); return true }
                KeyEvent.KEYCODE_DPAD_RIGHT ->
                    if (p != null) { val d = p.duration.takeIf { it > 0L } ?: Long.MAX_VALUE; p.seekTo((p.currentPosition + SEEK_INCREMENT_MS).coerceAtMost(d)); binding.playerView.showController(); return true }
                KeyEvent.KEYCODE_BACK -> {
                    if (proControls.isLocked) { proControls.showUnlockPill(); return true }
                    finish(); return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun hideSystemUi() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    companion object {
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_STREAM_URL = "extra_stream_url"
        const val EXTRA_USER_AGENT = "extra_user_agent"
        const val EXTRA_REFERER = "extra_referer"
        const val EXTRA_MEDIA_ID = "extra_media_id"
        const val EXTRA_EPISODE_LABEL = "extra_episode_label"
        const val EXTRA_POSTER_URL = "extra_poster_url"
        const val EXTRA_IS_SERIES = "extra_is_series"
        const val EXTRA_RESUME_MS = "extra_resume_ms"

        private const val SEEK_INCREMENT_MS = 10_000L
        private const val DEFAULT_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

        fun start(
            context: Context,
            title: String,
            streamUrl: String,
            userAgent: String? = null,
            referer: String? = null,
            mediaId: Int = 0,
            episodeLabel: String? = null,
            posterUrl: String? = null,
            isSeries: Boolean = false,
            resumePositionMs: Long = -1L,
        ) {
            context.startActivity(Intent(context, PlayerActivity::class.java).apply {
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_STREAM_URL, streamUrl)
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

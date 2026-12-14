package com.netflixclone.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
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
import androidx.media3.ui.PlayerView
import com.netflixclone.databinding.ActivityPlayerBinding
import com.netflixclone.plugins.PluginRepository
import com.netflixclone.plugins.WatchHistoryStore

@OptIn(UnstableApi::class)
class PlayerActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPlayerBinding
    private var exoPlayer: ExoPlayer? = null
    private var playbackPosition: Long = 0L
    private var playWhenReadyState: Boolean = true
    private var triedHlsFallback: Boolean = false
    private var resumeInitialized: Boolean = false

    private var mediaId: Int = 0
    private var mediaTitle: String = "Nightflix"
    private var episodeLabel: String? = null
    private var posterUrl: String? = null
    private var isSeries: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityPlayerBinding.inflate(layoutInflater)
        setContentView(binding.root)

        hideSystemUi()

        mediaTitle = intent.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { "Nightflix" }
        mediaId = intent.getIntExtra(EXTRA_MEDIA_ID, 0)
        episodeLabel = intent.getStringExtra(EXTRA_EPISODE_LABEL)?.takeIf { it.isNotBlank() }
        posterUrl = intent.getStringExtra(EXTRA_POSTER_URL)?.takeIf { it.isNotBlank() }
        isSeries = intent.getBooleanExtra(EXTRA_IS_SERIES, false)

        if (!resumeInitialized) {
            resumeInitialized = true
            val explicitResume = intent.getLongExtra(EXTRA_RESUME_MS, -1L)
            val saved = if (explicitResume >= 0L) explicitResume
            else WatchHistoryStore.getResumePosition(this, mediaId, episodeLabel)
            if (saved > 5_000L) {
                playbackPosition = saved
                Toast.makeText(this, "Resuming from ${WatchHistoryStore.formatTime(saved)}", Toast.LENGTH_SHORT).show()
            }
        }

        binding.playerTitleText.text = mediaTitle
        binding.backButton.setOnClickListener { finish() }

        binding.playerView.setShowSubtitleButton(true)
        binding.playerView.setControllerVisibilityListener(
            PlayerView.ControllerVisibilityListener { visibility ->
                binding.playerTitleBar.visibility = visibility
            }
        )
    }

    override fun onStart() {
        super.onStart()
        initializePlayer()
    }

    override fun onStop() {
        super.onStop()
        releasePlayer()
    }

    override fun onDestroy() {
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
        val baseTitle = cached?.title?.takeIf { it.isNotBlank() && !it.equals(cached.apiName, true) }
            ?: mediaTitle
        WatchHistoryStore.saveProgress(
            ctx = this,
            mediaId = mediaId,
            title = baseTitle,
            episodeLabel = episodeLabel,
            positionMs = pos,
            durationMs = dur,
            url = cached?.url.orEmpty(),
            apiName = cached?.apiName.orEmpty(),
            posterUrl = posterUrl ?: cached?.posterUrl,
            isSeries = isSeries
        )
    }

    private fun initializePlayer() {
        if (exoPlayer != null) return

        val streamUrl = intent.getStringExtra(EXTRA_STREAM_URL).orEmpty().trim()
        if (streamUrl.isEmpty()) {
            Toast.makeText(this, "No stream URL available", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        val mergedHeaders = mutableMapOf<String, String>()
        PluginRepository.lastStreamHeaders.forEach { (k, v) ->
            if (k.isNotBlank() && v.isNotBlank() && !k.equals("Host", ignoreCase = true)) {
                mergedHeaders[k] = v
            }
        }

        val headerUaKey = mergedHeaders.keys.firstOrNull { it.equals("User-Agent", ignoreCase = true) }
        val pluginUa = headerUaKey?.let { mergedHeaders.remove(it) }
        val userAgent = intent.getStringExtra(EXTRA_USER_AGENT)?.takeIf { it.isNotBlank() }
            ?: pluginUa?.takeIf { it.isNotBlank() }
            ?: DEFAULT_USER_AGENT

        val intentReferer = intent.getStringExtra(EXTRA_REFERER)?.takeIf { it.isNotBlank() }
        if (intentReferer != null) {
            mergedHeaders["Referer"] = intentReferer
        }

        val httpDataSourceFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(userAgent)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15000)
            .setReadTimeoutMs(20000)

        if (mergedHeaders.isNotEmpty()) {
            httpDataSourceFactory.setDefaultRequestProperties(mergedHeaders)
        }

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(15000, 30000, 2500, 5000)
            .build()

        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(httpDataSourceFactory))
            .setLoadControl(loadControl)
            .build()

        val forceHls = streamUrl.contains(".m3u8", ignoreCase = true) ||
            streamUrl.contains("m3u8", ignoreCase = true)

        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                binding.loadingSpinner.visibility = when (playbackState) {
                    Player.STATE_BUFFERING -> View.VISIBLE
                    else -> View.GONE
                }
                if (playbackState == Player.STATE_ENDED) {
                    saveWatchProgress(player, finished = true)
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (!isPlaying && player.playbackState == Player.STATE_READY) {
                    saveWatchProgress(player, finished = false)
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                val isContainerError =
                    error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED ||
                        error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED

                if (!forceHls && !triedHlsFallback && isContainerError) {
                    triedHlsFallback = true
                    player.setMediaItem(buildMediaItem(streamUrl, forceHls = true))
                    player.prepare()
                    player.play()
                    return
                }

                binding.loadingSpinner.visibility = View.GONE
                val detail = error.cause?.message?.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
                Toast.makeText(
                    this@PlayerActivity,
                    "Playback error: ${error.errorCodeName}$detail",
                    Toast.LENGTH_LONG
                ).show()
            }
        })

        player.setMediaItem(buildMediaItem(streamUrl, forceHls = forceHls))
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
        val subtitleConfigs = PluginRepository.lastSubtitles
            .filter { it.url.startsWith("http", ignoreCase = true) }
            .map { sub ->
                val isDefault = !defaultMarked && sub.lang.contains("en", ignoreCase = true)
                if (isDefault) defaultMarked = true
                MediaItem.SubtitleConfiguration.Builder(Uri.parse(sub.url))
                    .setMimeType(guessSubtitleMimeType(sub.url))
                    .setLanguage(sub.lang)
                    .setLabel(sub.lang)
                    .setSelectionFlags(if (isDefault) C.SELECTION_FLAG_DEFAULT else 0)
                    .build()
            }

        if (subtitleConfigs.isNotEmpty()) builder.setSubtitleConfigurations(subtitleConfigs)
        return builder.build()
    }

    private fun guessSubtitleMimeType(url: String): String {
        val clean = url.substringBefore('?').lowercase()
        return when {
            clean.endsWith(".vtt") -> MimeTypes.TEXT_VTT
            clean.endsWith(".srt") -> MimeTypes.APPLICATION_SUBRIP
            clean.endsWith(".ass") || clean.endsWith(".ssa") -> MimeTypes.TEXT_SSA
            clean.endsWith(".ttml") || clean.endsWith(".xml") -> MimeTypes.APPLICATION_TTML
            else -> MimeTypes.TEXT_VTT
        }
    }

    private fun releasePlayer() {
        exoPlayer?.let { player ->
            saveWatchProgress(player, finished = false)
            playbackPosition = player.currentPosition
            playWhenReadyState = player.playWhenReady
            binding.playerView.player = null
            player.release()
        }
        exoPlayer = null
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            val player = exoPlayer
            when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_CENTER,
                KeyEvent.KEYCODE_ENTER,
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                    if (player != null) {
                        if (player.isPlaying) player.pause() else player.play()
                        binding.playerView.showController()
                        return true
                    }
                }
                KeyEvent.KEYCODE_DPAD_LEFT -> {
                    if (player != null) {
                        player.seekTo((player.currentPosition - SEEK_INCREMENT_MS).coerceAtLeast(0L))
                        binding.playerView.showController()
                        return true
                    }
                }
                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    if (player != null) {
                        val dur = player.duration.takeIf { it > 0L } ?: Long.MAX_VALUE
                        player.seekTo((player.currentPosition + SEEK_INCREMENT_MS).coerceAtMost(dur))
                        binding.playerView.showController()
                        return true
                    }
                }
                KeyEvent.KEYCODE_BACK -> {
                    finish()
                    return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun hideSystemUi() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, binding.root)
        controller.hide(WindowInsetsCompat.Type.systemBars())
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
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
            val intent = Intent(context, PlayerActivity::class.java).apply {
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_STREAM_URL, streamUrl)
                if (!userAgent.isNullOrBlank()) putExtra(EXTRA_USER_AGENT, userAgent)
                if (!referer.isNullOrBlank()) putExtra(EXTRA_REFERER, referer)
                if (mediaId != 0) putExtra(EXTRA_MEDIA_ID, mediaId)
                if (!episodeLabel.isNullOrBlank()) putExtra(EXTRA_EPISODE_LABEL, episodeLabel)
                if (!posterUrl.isNullOrBlank()) putExtra(EXTRA_POSTER_URL, posterUrl)
                putExtra(EXTRA_IS_SERIES, isSeries)
                if (resumePositionMs >= 0L) putExtra(EXTRA_RESUME_MS, resumePositionMs)
            }
            context.startActivity(intent)
        }
    }
}

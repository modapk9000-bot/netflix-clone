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

@OptIn(UnstableApi::class)
class PlayerActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPlayerBinding
    private var exoPlayer: ExoPlayer? = null
    private var playbackPosition: Long = 0L
    private var playWhenReadyState: Boolean = true
    private var triedHlsFallback: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityPlayerBinding.inflate(layoutInflater)
        setContentView(binding.root)

        hideSystemUi()

        val title = intent.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { "Nightflix" }
        binding.playerTitleText.text = title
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

        // Memory-safe buffer configuration for 1GB RAM Fire TV Stick HD (1st Gen)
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
        if (forceHls) {
            builder.setMimeType(MimeTypes.APPLICATION_M3U8)
        }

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

        if (subtitleConfigs.isNotEmpty()) {
            builder.setSubtitleConfigurations(subtitleConfigs)
        }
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
                        val target = (player.currentPosition - SEEK_INCREMENT_MS).coerceAtLeast(0L)
                        player.seekTo(target)
                        binding.playerView.showController()
                        return true
                    }
                }
                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    if (player != null) {
                        val duration = player.duration.takeIf { it > 0L } ?: Long.MAX_VALUE
                        val target = (player.currentPosition + SEEK_INCREMENT_MS).coerceAtMost(duration)
                        player.seekTo(target)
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

        private const val SEEK_INCREMENT_MS = 10_000L
        private const val DEFAULT_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

        fun start(
            context: Context,
            title: String,
            streamUrl: String,
            userAgent: String? = null,
            referer: String? = null,
        ) {
            val intent = Intent(context, PlayerActivity::class.java).apply {
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_STREAM_URL, streamUrl)
                if (!userAgent.isNullOrBlank()) putExtra(EXTRA_USER_AGENT, userAgent)
                if (!referer.isNullOrBlank()) putExtra(EXTRA_REFERER, referer)
            }
            context.startActivity(intent)
        }
    }
}

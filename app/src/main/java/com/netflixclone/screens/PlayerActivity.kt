package com.netflixclone.screens

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import com.netflixclone.databinding.ActivityPlayerBinding

@OptIn(UnstableApi::class)
class PlayerActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPlayerBinding
    private var exoPlayer: ExoPlayer? = null
    private var playbackPosition: Long = 0L
    private var playWhenReadyState: Boolean = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityPlayerBinding.inflate(layoutInflater)
        setContentView(binding.root)

        hideSystemUi()

        val title = intent.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { "Nightflix" }
        binding.playerTitleText.text = title
        binding.backButton.setOnClickListener { finish() }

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

        val userAgent = intent.getStringExtra(EXTRA_USER_AGENT)
            ?.takeIf { it.isNotBlank() }
            ?: DEFAULT_USER_AGENT
        val referer = intent.getStringExtra(EXTRA_REFERER)?.takeIf { it.isNotBlank() }

        val httpDataSourceFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(userAgent)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15000)
            .setReadTimeoutMs(15000)

        if (referer != null) {
            httpDataSourceFactory.setDefaultRequestProperties(mapOf("Referer" to referer))
        }

        // Memory-safe buffer configuration for 1GB RAM Fire TV Stick HD (1st Gen)
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                15000,
                30000,
                2500,
                5000
            )
            .build()

        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(httpDataSourceFactory))
            .setLoadControl(loadControl)
            .build()

        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                binding.loadingSpinner.visibility = when (playbackState) {
                    Player.STATE_BUFFERING -> View.VISIBLE
                    else -> View.GONE
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                binding.loadingSpinner.visibility = View.GONE
                Toast.makeText(
                    this@PlayerActivity,
                    "Playback error: ${error.errorCodeName}",
                    Toast.LENGTH_SHORT
                ).show()
            }
        })

        player.setMediaItem(MediaItem.fromUri(streamUrl))
        player.playWhenReady = playWhenReadyState
        player.seekTo(playbackPosition)
        player.prepare()

        binding.playerView.player = player
        exoPlayer = player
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
                        if (player.isPlaying) {
                            player.pause()
                        } else {
                            player.play()
                        }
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

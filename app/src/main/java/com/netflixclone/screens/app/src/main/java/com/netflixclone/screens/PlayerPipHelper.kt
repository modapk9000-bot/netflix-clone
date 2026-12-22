package com.netflixclone.screens

import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.media.AudioManager
import android.os.Build
import android.util.Rational
import android.content.pm.ActivityInfo
import android.view.KeyEvent
import android.view.WindowManager
import androidx.annotation.OptIn
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.HttpDataSource
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import kotlin.math.roundToInt
import com.netflixclone.plugins.PluginRepository
import com.netflixclone.plugins.SubtitleStyleStore
import com.netflixclone.plugins.WatchHistoryStore

@OptIn(UnstableApi::class)
internal object PlayerPipHelper {
    const val ACTION_PIP = "com.nightflix.app.ACTION_PIP_CONTROL"
    const val EXTRA_CMD = "cmd"
    const val CMD_REWIND = 1
    const val CMD_PLAY_PAUSE = 2
    const val CMD_FORWARD = 3

    fun isSupported(act: AppCompatActivity): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            act.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)

    fun configurePlayerWindow(act: AppCompatActivity) {
        act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            act.window.attributes = act.window.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        act.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    fun resolveDataUrlForRetry(
        ctx: Context, mediaId: Int, isSeries: Boolean, epLabel: String?, queue: List<PlayerEpItem>
    ): String? {
        if (mediaId == 0) return null
        val det = PluginRepository.getCachedDetailsOrDisk(ctx, mediaId)
        return if (isSeries) {
            queue.firstOrNull { it.tag.equals(epLabel, true) }?.dataUrl
                ?: det?.episodes?.let { PlayerTrackPrefs.toEpisodeItems(it) }?.firstOrNull { it.tag.equals(epLabel, true) }?.dataUrl
        } else det?.movieDataUrl
    }

    fun setBrightness(act: AppCompatActivity, f: Float): Float =
        f.coerceIn(0.02f, 1f).also { act.window.attributes = act.window.attributes.apply { screenBrightness = it } }

    fun getBrightness(act: AppCompatActivity): Float =
        act.window.attributes.screenBrightness.takeIf { it in 0f..1f } ?: 0.5f

    fun setVolume(audio: AudioManager, f: Float): Float {
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        return (f * max).roundToInt().coerceIn(0, max).also { audio.setStreamVolume(AudioManager.STREAM_MUSIC, it, 0) }.toFloat() / max
    }

    fun getVolume(audio: AudioManager): Float =
        audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)

    fun onStateReady(ui: PlayerUiState) {
        ui.errorMessage = null; ui.isRetrying = false
        val h = ui.hudText
        if (h != null && (h.startsWith("Connection dropped") || h.startsWith("Loading "))) {
            ui.hudSticky = false; ui.hudText = null
        }
    }

    fun styleSubtitles(playerView: PlayerView) {
        SubtitleStyleStore.applyTo(playerView.context, playerView.subtitleView)
    }

    fun buildParams(act: AppCompatActivity, isPlaying: Boolean, videoW: Int, videoH: Int): PictureInPictureParams? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return null
        val ratio = if (videoW > 0 && videoH > 0) {
            val r = videoW.toFloat() / videoH.toFloat()
            when {
                r > 2.35f -> Rational(235, 100)
                r < 0.45f -> Rational(45, 100)
                else -> Rational(videoW, videoH)
            }
        } else Rational(16, 9)

        val actions = listOf(
            makeAction(act, CMD_REWIND, android.R.drawable.ic_media_rew, "Rewind 10s"),
            makeAction(act, CMD_PLAY_PAUSE, if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play, if (isPlaying) "Pause" else "Play"),
            makeAction(act, CMD_FORWARD, android.R.drawable.ic_media_ff, "Forward 10s")
        )

        val b = PictureInPictureParams.Builder().setAspectRatio(ratio).setActions(actions)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            b.setAutoEnterEnabled(isPlaying)
            b.setSeamlessResizeEnabled(true)
        }
        return b.build()
    }

    fun updateParams(act: AppCompatActivity, isPlaying: Boolean, videoW: Int, videoH: Int) {
        if (!isSupported(act) || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        runCatching { buildParams(act, isPlaying, videoW, videoH)?.let { act.setPictureInPictureParams(it) } }
    }

    fun enterPip(act: AppCompatActivity, isPlaying: Boolean, videoW: Int, videoH: Int): Boolean {
        if (!isSupported(act) || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        val params = buildParams(act, isPlaying, videoW, videoH) ?: return false
        return runCatching { act.enterPictureInPictureMode(params) }.getOrDefault(false)
    }

    fun createReceiver(onRewind: () -> Unit, onPlayPause: () -> Unit, onForward: () -> Unit): BroadcastReceiver =
        object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.action != ACTION_PIP) return
                when (intent.getIntExtra(EXTRA_CMD, 0)) {
                    CMD_REWIND -> onRewind()
                    CMD_PLAY_PAUSE -> onPlayPause()
                    CMD_FORWARD -> onForward()
                }
            }
        }

    fun registerReceiver(act: AppCompatActivity, receiver: BroadcastReceiver) {
        val filter = IntentFilter(ACTION_PIP)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            act.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            act.registerReceiver(receiver, filter)
        }
    }

    fun persistWatch(
        ctx: Context, mediaId: Int, baseTitle: String, epLabel: String?,
        posMs: Long, durMs: Long, finished: Boolean, posterUrl: String?, isSeries: Boolean
    ) {
        if (mediaId == 0) return
        val dur = durMs.takeIf { it > 0L } ?: 0L
        val pos = if (finished && dur > 0L) dur else posMs.coerceAtLeast(0L)
        val c = PluginRepository.getCachedItem(mediaId)
        val t = c?.title?.takeIf { it.isNotBlank() && !it.equals(c.apiName, true) } ?: baseTitle
        WatchHistoryStore.saveProgress(ctx, mediaId, t, epLabel, pos, dur, c?.url.orEmpty(), c?.apiName.orEmpty(), posterUrl ?: c?.posterUrl, isSeries)
    }

    fun handleKeyDown(
        keyCode: Int, p: ExoPlayer?, ui: PlayerUiState, hasNext: Boolean,
        onNext: () -> Unit, onCancelNext: () -> Unit, onFinish: () -> Unit
    ): Boolean = when (keyCode) {
        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
            if (p?.playbackState == Player.STATE_ENDED && hasNext) { onNext(); true }
            else if (p != null) { if (p.isPlaying) p.pause() else p.play(); ui.pingControls(true); true }
            else false
        }
        KeyEvent.KEYCODE_DPAD_LEFT -> if (p != null) { p.seekTo((p.currentPosition - 10_000L).coerceAtLeast(0L)); ui.pingControls(true); true } else false
        KeyEvent.KEYCODE_DPAD_RIGHT -> if (p != null) { p.seekTo((p.currentPosition + 10_000L).coerceAtMost(p.duration.takeIf { it > 0L } ?: Long.MAX_VALUE)); ui.pingControls(true); true } else false
        KeyEvent.KEYCODE_MEDIA_NEXT -> if (hasNext) { onNext(); true } else false
        KeyEvent.KEYCODE_BACK -> when {
            ui.errorMessage != null -> { onFinish(); true }
            ui.isLocked -> { ui.showUnlockPill = true; true }
            ui.showSpeedStrip -> { ui.showSpeedStrip = false; ui.pingControls(true); true }
            ui.showNextCard -> { onCancelNext(); true }
            else -> { onFinish(); true }
        }
        else -> false
    }

    private fun httpStatusCode(err: PlaybackException): Int? {
        var cur: Throwable? = err
        while (cur != null) {
            if (cur is HttpDataSource.InvalidResponseCodeException) return cur.responseCode
            cur = cur.cause
        }
        return null
    }

    fun isAuthOrExpiredError(err: PlaybackException): Boolean {
        val code = httpStatusCode(err) ?: return false
        return code == 403 || code == 404 || code == 410
    }

    fun isRecoverableNetworkError(err: PlaybackException): Boolean {
        val http = httpStatusCode(err)
        if (http != null) return http == 429 || http in 500..599
        return when (err.errorCode) {
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
            PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
            PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE,
            PlaybackException.ERROR_CODE_TIMEOUT -> true
            else -> false
        }
    }

    sealed class ErrorAction {
        object TryHls : ErrorAction()
        data class AutoRetry(val delayMs: Long, val attempt: Int) : ErrorAction()
        data class RefreshLink(val attempt: Int) : ErrorAction()
        data class ShowError(val message: String) : ErrorAction()
    }

    fun decideErrorAction(
        err: PlaybackException, isOffline: Boolean, isHls: Boolean, triedHls: Boolean, retryAttempt: Int, mediaId: Int
    ): ErrorAction {
        val cErr = err.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED ||
            err.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED
        if (!isOffline && !isHls && !triedHls && cErr) return ErrorAction.TryHls
        if (!isOffline && isRecoverableNetworkError(err) && retryAttempt < 3) {
            val next = retryAttempt + 1
            val wait = when (next) { 1 -> 1500L; 2 -> 3000L; else -> 5000L }
            return ErrorAction.AutoRetry(wait, next)
        }
        if (!isOffline && isAuthOrExpiredError(err) && retryAttempt < 1 && mediaId != 0) {
            return ErrorAction.RefreshLink(retryAttempt + 1)
        }
        return ErrorAction.ShowError(formatPlaybackError(err, isOffline))
    }

    fun formatPlaybackError(err: PlaybackException, isOffline: Boolean): String {
        val http = httpStatusCode(err)
        return when {
            isOffline -> "Offline file couldn't be played. Try removing and downloading it again."
            http == 403 || http == 410 -> "Stream link expired (HTTP $http). Tap Retry to refresh."
            http == 404 -> "Stream not found (HTTP 404). Tap Retry to try refreshing."
            http != null && http >= 500 -> "Server error (HTTP $http). Tap Retry in a moment."
            err.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
                err.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ||
                err.errorCode == PlaybackException.ERROR_CODE_TIMEOUT ->
                "Connection interrupted. Check your network and tap Retry."
            err.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED ||
                err.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED ->
                "Unsupported or corrupted stream format."
            else -> "Playback error (${err.errorCodeName}). Tap Retry to reconnect."
        }
    }

    fun buildStartIntent(
        context: Context, title: String, streamUrl: String, userAgent: String?, referer: String?,
        mediaId: Int, episodeLabel: String?, posterUrl: String?, isSeries: Boolean, resumePositionMs: Long
    ): Intent = Intent(context, PlayerActivity::class.java).apply {
        putExtra(PlayerActivity.EXTRA_TITLE, title)
        putExtra(PlayerActivity.EXTRA_STREAM_URL, streamUrl)
        if (!userAgent.isNullOrBlank()) putExtra(PlayerActivity.EXTRA_USER_AGENT, userAgent)
        if (!referer.isNullOrBlank()) putExtra(PlayerActivity.EXTRA_REFERER, referer)
        if (mediaId != 0) putExtra(PlayerActivity.EXTRA_MEDIA_ID, mediaId)
        if (!episodeLabel.isNullOrBlank()) putExtra(PlayerActivity.EXTRA_EPISODE_LABEL, episodeLabel)
        if (!posterUrl.isNullOrBlank()) putExtra(PlayerActivity.EXTRA_POSTER_URL, posterUrl)
        putExtra(PlayerActivity.EXTRA_IS_SERIES, isSeries)
        if (resumePositionMs >= 0L) putExtra(PlayerActivity.EXTRA_RESUME_MS, resumePositionMs)
    }

    private fun makeAction(act: AppCompatActivity, cmd: Int, iconRes: Int, title: String): RemoteAction {
        val intent = Intent(ACTION_PIP).setPackage(act.packageName).putExtra(EXTRA_CMD, cmd)
        val pi = PendingIntent.getBroadcast(act, cmd, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return RemoteAction(Icon.createWithResource(act, iconRes), title, title, pi)
    }
}

@Composable
internal fun PlayerPipPill(onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(6.dp)).background(Color(0x55000000))
            .border(0.8.dp, Color(0x55FFFFFF), RoundedCornerShape(6.dp))
            .clickable(onClick = onClick).padding(horizontal = 9.dp, vertical = 5.dp),
        Alignment.Center
    ) {
        Canvas(Modifier.size(18.dp, 15.dp)) {
            val sw = 1.5.dp.toPx()
            drawRoundRect(Color.White, Offset(1f, 1f), Size(size.width - 2f, size.height - 2f), CornerRadius(3f), style = Stroke(sw))
            drawRoundRect(Color.White, Offset(size.width * 0.48f, size.height * 0.44f), Size(size.width * 0.38f, size.height * 0.38f), CornerRadius(2f))
        }
    }
}

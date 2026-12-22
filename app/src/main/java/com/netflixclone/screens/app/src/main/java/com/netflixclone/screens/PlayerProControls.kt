package com.netflixclone.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Lock
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netflixclone.plugins.WatchHistoryStore
import kotlinx.coroutines.delay
import kotlin.math.abs

internal data class PlayerEpItem(
    val s: Int, val e: Int, val tag: String, val name: String?, val dataUrl: String
) {
    val label get() = if (!name.isNullOrBlank() && !name.equals("Episode $e", true)) "$tag  •  $name" else tag
}

internal class PlayerUiState {
    var title by mutableStateOf("Nightflix")
    var errorMessage by mutableStateOf<String?>(null)
    var isRetrying by mutableStateOf(false)
    var subtitle by mutableStateOf<String?>(null)
    var isPlaying by mutableStateOf(false)
    var isBuffering by mutableStateOf(true)
    var positionMs by mutableStateOf(0L)
    var bufferedMs by mutableStateOf(0L)
    var durationMs by mutableStateOf(0L)
    var controlsVisible by mutableStateOf(true)
    var interactionTick by mutableStateOf(0)
    var isLocked by mutableStateOf(false)
    var showUnlockPill by mutableStateOf(false)
    var showSpeedStrip by mutableStateOf(false)
    var inPipMode by mutableStateOf(false)
    var canPip by mutableStateOf(false)
    var qualityLabel by mutableStateOf("HD")
    var speedValue by mutableStateOf(1.0f)
    var speedLabel by mutableStateOf("1.0x")
    var resizeLabel by mutableStateOf("Fit")
    var hasEpisodes by mutableStateOf(false)
    var nextEpLabel by mutableStateOf<String?>(null)
    var showNextCard by mutableStateOf(false)
    var nextCountdown by mutableStateOf(0)
    var hudText by mutableStateOf<String?>(null)
    var hudTick by mutableStateOf(0)
    var hudSticky by mutableStateOf(false)
    var sideMeterType by mutableStateOf(0)
    var sideMeterValue by mutableStateOf(0.5f)
    var doubleTapSide by mutableStateOf(0)
    var doubleTapSec by mutableStateOf(0)

    fun pingControls(show: Boolean = true) { controlsVisible = show && !isLocked && !inPipMode && errorMessage == null; interactionTick++ }
    fun showHud(msg: String, sticky: Boolean = false) { hudText = msg; hudSticky = sticky; hudTick++ }
}

@Composable
internal fun NetflixPlayerOverlay(
    st: PlayerUiState,
    onBack: () -> Unit,
    onTogglePlay: () -> Unit,
    onSeekBy: (Long) -> Unit,
    onSeekTo: (Long) -> Unit,
    onEnterPip: () -> Unit,
    onOpenQuality: () -> Unit,
    onCycleResize: () -> Unit,
    onSelectSpeed: (Float, String) -> Unit,
    onOpenEpisodes: () -> Unit,
    onOpenAudioSubs: () -> Unit,
    onNextEpisode: () -> Unit,
    onCancelNext: () -> Unit,
    onRetryPlayback: () -> Unit,
    onControlsVisibleChanged: (Boolean) -> Unit,
    onAdjustBrightness: (Float) -> Float,
    onAdjustVolume: (Float) -> Float,
    getStartBrightness: () -> Float,
    getStartVolume: () -> Float
) {
    LaunchedEffect(st.controlsVisible, st.isLocked, st.inPipMode, st.showSpeedStrip, st.errorMessage) {
        onControlsVisibleChanged((st.controlsVisible || st.showSpeedStrip) && !st.isLocked && !st.inPipMode && st.errorMessage == null)
    }

    if (st.inPipMode) return
    st.errorMessage?.let { err ->
        PlayerErrorOverlay(err, st.isRetrying, onRetryPlayback, onBack)
        return
    }

    var boxW by remember { mutableStateOf(1f) }
    var boxH by remember { mutableStateOf(1f) }
    var scrubbing by remember { mutableStateOf(false) }
    var scrubMs by remember { mutableStateOf(0L) }

    LaunchedEffect(st.controlsVisible, st.interactionTick, st.isPlaying, st.isLocked, scrubbing, st.showSpeedStrip) {
        if (st.controlsVisible && st.isPlaying && !st.isLocked && !scrubbing && !st.showSpeedStrip) {
            delay(3600L)
            st.controlsVisible = false
        }
    }
    LaunchedEffect(st.hudTick, st.hudSticky) {
        if (st.hudText != null && !st.hudSticky) { delay(1200L); st.hudText = null }
    }
    LaunchedEffect(st.showUnlockPill) {
        if (st.showUnlockPill) { delay(3000L); st.showUnlockPill = false }
    }
    LaunchedEffect(st.doubleTapSide, st.doubleTapSec) {
        if (st.doubleTapSide != 0) { delay(750L); st.doubleTapSide = 0; st.doubleTapSec = 0 }
    }

    Box(
        Modifier.fillMaxSize()
            .onSizeChanged { boxW = it.width.coerceAtLeast(1).toFloat(); boxH = it.height.coerceAtLeast(1).toFloat() }
            .pointerInput(st.isLocked) {
                detectTapGestures(
                    onTap = { if (st.isLocked) st.showUnlockPill = true else st.pingControls(!st.controlsVisible) },
                    onDoubleTap = { off ->
                        if (st.isLocked) return@detectTapGestures
                        val fwd = off.x >= boxW / 2f
                        onSeekBy(if (fwd) 10_000L else -10_000L)
                        val side = if (fwd) 1 else -1
                        st.doubleTapSec = if (st.doubleTapSide == side) st.doubleTapSec + 10 else 10
                        st.doubleTapSide = side
                    }
                )
            }
            .pointerInput(st.isLocked, st.durationMs) {
                var mode = 0
                var startX = 0f; var dxSum = 0f; var dySum = 0f
                var startVal = 0.5f; var basePos = 0L; var targetPos = 0L
                detectDragGestures(
                    onDragStart = { off -> mode = 0; startX = off.x; dxSum = 0f; dySum = 0f; basePos = st.positionMs; targetPos = basePos },
                    onDrag = { _, drag ->
                        if (st.isLocked) return@detectDragGestures
                        dxSum += drag.x; dySum += drag.y
                        if (mode == 0 && (abs(dxSum) > 16f || abs(dySum) > 16f)) {
                            mode = when {
                                abs(dxSum) > abs(dySum) * 1.2f && st.durationMs > 0L -> 3
                                startX < boxW / 2f -> { startVal = getStartBrightness(); 1 }
                                else -> { startVal = getStartVolume(); 2 }
                            }
                            if (mode == 1 || mode == 2) { st.sideMeterType = mode; st.sideMeterValue = startVal }
                        }
                        when (mode) {
                            1 -> st.sideMeterValue = onAdjustBrightness((startVal - dySum / (boxH * 0.65f)).coerceIn(0f, 1f))
                            2 -> st.sideMeterValue = onAdjustVolume((startVal - dySum / (boxH * 0.65f)).coerceIn(0f, 1f))
                            3 -> {
                                val delta = ((dxSum / boxW) * 90_000f).toLong()
                                targetPos = (basePos + delta).coerceIn(0L, st.durationMs)
                                val sign = if (delta >= 0L) "+" else "-"
                                st.showHud("$sign${WatchHistoryStore.formatTime(abs(delta))}  •  ${WatchHistoryStore.formatTime(targetPos)}", true)
                            }
                        }
                    },
                    onDragEnd = {
                        if (mode == 3 && !st.isLocked) onSeekTo(targetPos)
                        st.sideMeterType = 0; st.hudSticky = false; st.hudTick++; mode = 0
                    },
                    onDragCancel = { st.sideMeterType = 0; st.hudSticky = false; st.hudTick++; mode = 0 }
                )
            }
    ) {
        AnimatedVisibility(
            visible = st.controlsVisible && !st.isLocked && !st.showSpeedStrip,
            enter = fadeIn(tween(180)), exit = fadeOut(tween(180)),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(Modifier.fillMaxSize().background(Color(0x4D000000))) {
                Row(
                    Modifier.fillMaxWidth().align(Alignment.TopCenter)
                        .background(Brush.verticalGradient(listOf(Color(0xCC000000), Color.Transparent)))
                        .displayCutoutPadding()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    Arrangement.SpaceBetween, Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Box(Modifier.size(40.dp).clip(CircleShape).clickable(onClick = onBack), Alignment.Center) {
                            Icon(Icons.Filled.ArrowBack, "Back", tint = Color.White, modifier = Modifier.size(24.dp))
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(st.title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            st.subtitle?.let { Text(it, color = Color(0xFFD0D0DC), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (st.canPip) PlayerPipPill { onEnterPip() }
                        PlayerTopPill(st.qualityLabel) { st.pingControls(); onOpenQuality() }
                        PlayerTopPill(st.resizeLabel) { st.pingControls(); onCycleResize() }
                    }
                }

                Row(Modifier.align(Alignment.Center), horizontalArrangement = Arrangement.spacedBy(52.dp), verticalAlignment = Alignment.CenterVertically) {
                    SkipTenButton(forward = false) { st.pingControls(); onSeekBy(-10_000L) }
                    Box(Modifier.size(66.dp).clip(CircleShape).clickable { st.pingControls(); onTogglePlay() }, Alignment.Center) {
                        if (st.isBuffering) CircularProgressIndicator(color = Color(0xFFE50914), strokeWidth = 3.5.dp, modifier = Modifier.size(48.dp))
                        else PauseOrPlayGlyph(isPlaying = st.isPlaying)
                    }
                    SkipTenButton(forward = true) { st.pingControls(); onSeekBy(10_000L) }
                }

                Column(
                    Modifier.fillMaxWidth().align(Alignment.BottomCenter)
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xDC000000))))
                        .displayCutoutPadding()
                        .padding(horizontal = 24.dp, vertical = 12.dp)
                ) {
                    val activePos = if (scrubbing) scrubMs else st.positionMs
                    val remaining = (st.durationMs - activePos).coerceAtLeast(0L)
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        NetflixScrubBar(
                            positionMs = activePos, bufferedMs = st.bufferedMs, durationMs = st.durationMs,
                            isScrubbing = scrubbing,
                            onScrubChange = { ms -> scrubbing = true; scrubMs = ms; st.pingControls() },
                            onScrubEnd = { ms -> scrubbing = false; onSeekTo(ms); st.pingControls() },
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            if (scrubbing) WatchHistoryStore.formatTime(activePos)
                            else if (st.durationMs > 0L) "-${WatchHistoryStore.formatTime(remaining)}"
                            else WatchHistoryStore.formatTime(activePos),
                            color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
                        PlayerBottomBtn("Speed (${st.speedLabel})", { st.showSpeedStrip = true }) { SpeedDialGlyph() }
                        PlayerBottomBtn("Lock", { st.isLocked = true; st.controlsVisible = false; st.showUnlockPill = true }) {
                            Icon(Icons.Filled.Lock, "Lock", tint = Color.White, modifier = Modifier.size(18.dp))
                        }
                        if (st.hasEpisodes) PlayerBottomBtn("Episodes", { st.pingControls(); onOpenEpisodes() }) { EpisodesStackGlyph() }
                        PlayerBottomBtn("Audio & Subtitles", { st.pingControls(); onOpenAudioSubs() }) { SubtitlesBoxGlyph() }
                        if (st.nextEpLabel != null) PlayerBottomBtn("Next Ep.", { st.pingControls(); onNextEpisode() }) { NextEpisodeGlyph() }
                    }
                }
            }
        }

        if (st.showSpeedStrip && !st.isLocked) {
            NetflixSpeedStrip(st.speedValue, onSelectSpeed) { st.showSpeedStrip = false; st.pingControls(true) }
        }

        if (st.isBuffering && (!st.controlsVisible || st.isLocked)) {
            CircularProgressIndicator(color = Color(0xFFE50914), strokeWidth = 3.5.dp, modifier = Modifier.align(Alignment.Center).size(48.dp))
        }

        if (st.sideMeterType != 0) {
            val isBright = st.sideMeterType == 1
            VerticalMeterBar(isBright, st.sideMeterValue, Modifier.align(if (isBright) Alignment.CenterStart else Alignment.CenterEnd).displayCutoutPadding().padding(horizontal = 24.dp))
        }

        if (st.doubleTapSide != 0) {
            val fwd = st.doubleTapSide > 0
            Box(
                Modifier.align(if (fwd) Alignment.CenterEnd else Alignment.CenterStart).displayCutoutPadding().padding(horizontal = 46.dp)
                    .clip(RoundedCornerShape(24.dp)).background(Color(0x99000000)).padding(horizontal = 18.dp, vertical = 10.dp)
            ) { Text(if (fwd) "+${st.doubleTapSec}s »" else "« -${st.doubleTapSec}s", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold) }
        }

        st.hudText?.let { msg ->
            Box(
                Modifier.align(Alignment.TopCenter).padding(top = 64.dp).clip(RoundedCornerShape(20.dp))
                    .background(Color(0xCC0D0D14)).border(0.8.dp, Color(0x38FFFFFF), RoundedCornerShape(20.dp))
                    .padding(horizontal = 16.dp, vertical = 7.dp)
            ) { Text(msg, color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.Bold) }
        }

        AnimatedVisibility(visible = st.isLocked && st.showUnlockPill, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 26.dp)) {
            Row(
                Modifier.clip(RoundedCornerShape(24.dp)).background(Color.White)
                    .clickable { st.isLocked = false; st.showUnlockPill = false; st.pingControls(true); st.showHud("Unlocked") }
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Filled.Lock, null, tint = Color.Black, modifier = Modifier.size(16.dp))
                Text("Screen Locked  •  Tap to Unlock", color = Color.Black, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
            }
        }

        if (st.showNextCard && !st.isLocked && !st.showSpeedStrip && st.nextEpLabel != null) {
            UpNextOverlayCard(
                label = st.nextEpLabel.orEmpty(), countdown = st.nextCountdown,
                bottomPaddingDp = if (st.controlsVisible) 92 else 26,
                modifier = Modifier.align(Alignment.BottomEnd),
                onNext = onNextEpisode, onCancel = onCancelNext
            )
        }
    }
}


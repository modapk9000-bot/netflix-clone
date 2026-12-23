package com.netflixclone.screens

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.tanh

private fun createTvCinemaChime(ctx: Context): AudioTrack? = runCatching {
    val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    if (am.getStreamVolume(AudioManager.STREAM_MUSIC) <= 0) return null

    val sr = 22050
    val total = (sr * 1.45).toInt()
    val pcm = ShortArray(total)
    val twoPi = 2.0 * PI

    // Iconic cinema double-pulse bass ("ta-dum") + warm harmonic shimmer for TV
    for (i in 0 until total) {
        val t = i.toDouble() / sr
        val hit1 = exp(-t * 14.0) * (0.65 * sin(twoPi * 65.41 * t) + 0.35 * sin(twoPi * 130.81 * t))
        val t2 = (t - 0.24).coerceAtLeast(0.0)
        val hit2 = if (t >= 0.24) {
            val env2 = (1.0 - exp(-t2 * 38.0)) * exp(-t2 * 2.55)
            env2 * (
                0.52 * sin(twoPi * 73.42 * t2) +
                0.34 * sin(twoPi * 146.83 * t2) +
                0.22 * sin(twoPi * 220.00 * t2) +
                0.15 * sin(twoPi * 293.66 * t2) +
                0.09 * sin(twoPi * 440.00 * t2)
            )
        } else 0.0
        val tail = if (i > total - 1800) (total - i) / 1800.0 else 1.0
        pcm[i] = (tanh((hit1 + hit2) * 0.92) * tail * 23500.0).toInt().coerceIn(-32767, 32767).toShort()
    }

    val attrs = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
        .build()
    val fmt = AudioFormat.Builder()
        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
        .setSampleRate(sr)
        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
        .build()

    AudioTrack.Builder()
        .setAudioAttributes(attrs)
        .setAudioFormat(fmt)
        .setBufferSizeInBytes(pcm.size * 2)
        .setTransferMode(AudioTrack.MODE_STATIC)
        .build().apply {
            write(pcm, 0, pcm.size)
            play()
        }
}.getOrNull()

@Composable
internal fun NetflixIntroSplash(onFinished: () -> Unit) {
    val isTv = rememberIsTv()
    if (isTv) TvCinemaIntroSplash(onFinished) else MobileRibbonIntroSplash(onFinished)
}

/**
 * Clean, fast, silent Netflix Mobile intro: crisp N-ribbon pop on pure black.
 */
@Composable
private fun MobileRibbonIntroSplash(onFinished: () -> Unit) {
    val drawP = remember { Animatable(0f) }
    val scale = remember { Animatable(0.88f) }
    val fadeAlpha = remember { Animatable(1f) }
    var done by remember { mutableStateOf(false) }

    fun finishOnce() { if (!done) { done = true; onFinished() } }

    LaunchedEffect(Unit) {
        coroutineScope {
            launch { drawP.animateTo(1f, tween(420, easing = FastOutSlowInEasing)) }
            launch { scale.animateTo(1.0f, tween(440, easing = FastOutSlowInEasing)) }
        }
        delay(180L)
        coroutineScope {
            launch { scale.animateTo(1.18f, tween(240, easing = FastOutLinearInEasing)) }
            launch { fadeAlpha.animateTo(0f, tween(220, easing = FastOutSlowInEasing)) }
        }
        finishOnce()
    }

    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .clickable(remember { MutableInteractionSource() }, null) { finishOnce() },
        Alignment.Center
    ) {
        Canvas(
            Modifier.size(116.dp).graphicsLayer {
                scaleX = scale.value; scaleY = scale.value; alpha = fadeAlpha.value
            }
        ) {
            drawNightflixRibbonMark(drawP.value, glowAlpha = 0f)
        }
    }
}

/**
 * Full widescreen Netflix TV intro (Fire TV Stick HD / Android TV):
 * N-ribbon reveal -> cinema spectrum light rays -> NIGHTFLIX wordmark + deep "ta-dum" audio chime.
 */
@Composable
private fun TvCinemaIntroSplash(onFinished: () -> Unit) {
    val ctx = LocalContext.current
    val markReveal = remember { Animatable(0f) }
    val raysProgress = remember { Animatable(0f) }
    val wordAlpha = remember { Animatable(0f) }
    val glowAlpha = remember { Animatable(0f) }
    val zoom = remember { Animatable(0.90f) }
    val contentFade = remember { Animatable(1f) }
    val skipFocus = remember { FocusRequester() }
    var done by remember { mutableStateOf(false) }
    var audioTrack by remember { mutableStateOf<AudioTrack?>(null) }

    fun finishOnce() { if (!done) { done = true; onFinished() } }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { audioTrack?.stop() }
            runCatching { audioTrack?.release() }
            audioTrack = null
        }
    }

    LaunchedEffect(Unit) {
        runCatching { skipFocus.requestFocus() }
        launch { audioTrack = withContext(Dispatchers.Default) { createTvCinemaChime(ctx) } }
        coroutineScope {
            launch { markReveal.animateTo(1f, tween(520, easing = FastOutSlowInEasing)) }
            launch { zoom.animateTo(1.0f, tween(560, easing = FastOutSlowInEasing)) }
            launch { delay(220L); glowAlpha.animateTo(1f, tween(420, easing = FastOutSlowInEasing)) }
            launch { delay(340L); raysProgress.animateTo(1f, tween(680, easing = FastOutSlowInEasing)) }
            launch { delay(420L); wordAlpha.animateTo(1f, tween(420, easing = FastOutSlowInEasing)) }
        }
        delay(420L)
        coroutineScope {
            launch { zoom.animateTo(1.12f, tween(320, easing = FastOutLinearInEasing)) }
            launch { contentFade.animateTo(0f, tween(300, easing = FastOutSlowInEasing)) }
        }
        finishOnce()
    }

    val rayColors = remember {
        listOf(
            Color(0xFFE50914), Color(0xFFFF3B30), Color(0xFFFF9500),
            Color(0xFFB80710), Color(0xFFE50914), Color(0xFF7B1FA2),
            Color(0xFF1E88E5), Color(0xFFE50914), Color(0xFFFF2432)
        )
    }

    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .focusRequester(skipFocus)
            .focusable()
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && (
                        ev.key == Key.DirectionCenter || ev.key == Key.Enter ||
                        ev.key == Key.NumPadEnter || ev.key == Key.Back || ev.key == Key.Escape
                    )
                ) {
                    finishOnce(); true
                } else false
            }
            .clickable(remember { MutableInteractionSource() }, null) { finishOnce() },
        Alignment.Center
    ) {
        // Widescreen crimson cinema halo + TV spectrum light beams
        Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = contentFade.value }) {
            val g = glowAlpha.value
            if (g > 0.01f) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0x4AE50914), Color(0x1AA80710), Color.Transparent),
                        center = center,
                        radius = size.maxDimension * 0.48f
                    ),
                    radius = size.maxDimension * 0.48f,
                    center = center
                )
            }
            val rp = raysProgress.value
            if (rp > 0.01f) {
                val beamAlpha = (sin(rp * PI).toFloat()).coerceIn(0f, 1f) * 0.42f
                val count = rayColors.size
                val spread = size.width * (0.12f + rp * 0.88f)
                val startX = center.x - spread / 2f
                val step = spread / count
                for (i in 0 until count) {
                    val bx = startX + i * step
                    val bw = step * (0.42f + (i % 3) * 0.14f)
                    drawRect(
                        brush = Brush.verticalGradient(
                            listOf(Color.Transparent, rayColors[i].copy(alpha = beamAlpha), Color.Transparent)
                        ),
                        topLeft = Offset(bx, 0f),
                        size = Size(bw, size.height)
                    )
                }
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.graphicsLayer {
                scaleX = zoom.value; scaleY = zoom.value; alpha = contentFade.value
            }
        ) {
            Canvas(Modifier.size(132.dp)) {
                drawNightflixRibbonMark(markReveal.value, glowAlpha = glowAlpha.value)
            }
            Spacer(Modifier.height(18.dp))
            Row(Modifier.graphicsLayer { alpha = wordAlpha.value }) {
                Text("NIGHT", color = NightflixColors.Accent, fontSize = 34.sp, fontWeight = FontWeight.Black, letterSpacing = 7.sp)
                Text("FLIX", color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Black, letterSpacing = 7.sp)
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawNightflixRibbonMark(p: Float, glowAlpha: Float) {
    val w = size.width; val h = size.height
    val colW = w * 0.21f
    val xL = w * 0.16f
    val xR = w - xL - colW
    val topY = h * 0.12f
    val botY = h * 0.88f
    val barH = (botY - topY) * p

    if (p > 0.01f) {
        drawRect(
            Brush.verticalGradient(listOf(Color(0xFFBA0812), Color(0xFF7D040B))),
            Offset(xL, botY - barH), Size(colW, barH)
        )
        drawRect(
            Brush.verticalGradient(listOf(Color(0xFFBA0812), Color(0xFF7D040B))),
            Offset(xR, topY), Size(colW, barH)
        )
        val endX1 = xL + (xR - xL) * p
        val endX2 = (xL + colW) + (xR - xL) * p
        val endY = topY + (botY - topY) * p
        val diag = Path().apply {
            moveTo(xL, topY); lineTo(xL + colW, topY)
            lineTo(endX2, endY); lineTo(endX1, endY); close()
        }
        drawPath(diag, Brush.linearGradient(listOf(Color(0xFFFF2432), Color(0xFFE50914), Color(0xFFC40711))))
    }

    if (glowAlpha > 0.05f) {
        val cr = w * 0.072f
        val cx = w * 0.86f; val cy = h * 0.14f
        drawCircle(Color.White.copy(alpha = glowAlpha * 0.92f), cr, Offset(cx, cy))
        drawCircle(Color.Black, cr * 0.78f, Offset(cx + cr * 0.36f, cy - cr * 0.22f))
    }
}


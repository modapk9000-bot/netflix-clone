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
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.tanh

private val SPECTRUM_RIBBONS = listOf(
    Color(0xFFE50914), Color(0xFFB1060F), Color(0xFFFF3B30), Color(0xFF00C2FF),
    Color(0xFFE50914), Color(0xFFFF9500), Color(0xFF9B51E0), Color(0xFFE50914),
    Color(0xFF2F80ED), Color(0xFFFF2D55), Color(0xFFB1060F), Color(0xFF56CCF2)
)

private fun createIntroChimeTrack(ctx: Context): AudioTrack? = runCatching {
    val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    if (am.ringerMode != AudioManager.RINGER_MODE_NORMAL) return null
    if (am.getStreamVolume(AudioManager.STREAM_MUSIC) <= 0) return null

    val sr = 22050
    val total = (sr * 1.15).toInt()
    val pcm = ShortArray(total)
    val twoPi = 2.0 * PI

    for (i in 0 until total) {
        val t = i.toDouble() / sr
        var v = 0.0

        // Hit 1: warm low "Ta"
        if (t < 0.36) {
            val env1 = (1.0 - exp(-t * 140.0)) * exp(-t * 10.5)
            val f1 = 73.42 * (1.0 + 0.08 * exp(-t * 40.0))
            v += env1 * (0.62 * sin(twoPi * f1 * t) + 0.28 * sin(twoPi * 110.0 * t) + 0.14 * sin(twoPi * 146.83 * t)) * 0.55
        }

        // Hit 2: resonant cinema "dum" + soft harmonic bloom
        val t2 = t - 0.24
        if (t2 >= 0.0) {
            val envBass = (1.0 - exp(-t2 * 110.0)) * exp(-t2 * 3.1)
            val envPad = (1.0 - exp(-t2 * 22.0)) * exp(-t2 * 2.4)
            val f2 = 55.0 * (1.0 + 0.06 * exp(-t2 * 35.0))
            val bass = 0.55 * sin(twoPi * f2 * t2) + 0.36 * sin(twoPi * 73.42 * t2) + 0.22 * sin(twoPi * 110.0 * t2)
            val pad = 0.12 * sin(twoPi * 220.0 * t2) + 0.08 * sin(twoPi * 293.66 * t2) + 0.05 * sin(twoPi * 440.0 * t2)
            v += (envBass * bass + envPad * pad) * 0.72
        }

        val tailFade = if (i > total - 1200) (total - i) / 1200.0 else 1.0
        pcm[i] = (tanh(v * 1.15) * tailFade * 26000.0).toInt().coerceIn(-32767, 32767).toShort()
    }

    val attrs = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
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
    val ctx = LocalContext.current
    val leftBar = remember { Animatable(0f) }
    val diagBar = remember { Animatable(0f) }
    val rightBar = remember { Animatable(0f) }
    val zoom = remember { Animatable(1f) }
    val spectrum = remember { Animatable(0f) }
    val contentFade = remember { Animatable(1f) }
    var done by remember { mutableStateOf(false) }
    var audioTrack by remember { mutableStateOf<AudioTrack?>(null) }

    fun finishOnce() {
        if (!done) { done = true; onFinished() }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { audioTrack?.stop() }
            runCatching { audioTrack?.release() }
            audioTrack = null
        }
    }

    LaunchedEffect(Unit) {
        launch {
            val tr = withContext(Dispatchers.Default) { createIntroChimeTrack(ctx) }
            audioTrack = tr
        }
        coroutineScope {
            launch { leftBar.animateTo(1f, tween(270, easing = FastOutSlowInEasing)) }
            launch { delay(180L); diagBar.animateTo(1f, tween(300, easing = FastOutSlowInEasing)) }
            launch { delay(390L); rightBar.animateTo(1f, tween(250, easing = FastOutSlowInEasing)) }
        }
        delay(110L)
        coroutineScope {
            launch { zoom.animateTo(2.4f, tween(420, easing = FastOutLinearInEasing)) }
            launch { spectrum.animateTo(1f, tween(350, easing = LinearEasing)) }
            launch { delay(170L); contentFade.animateTo(0f, tween(250, easing = FastOutSlowInEasing)) }
        }
        finishOnce()
    }

    // Keep solid pure black backdrop so Home/nav bar NEVER flashes before Who's Watching?
    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .clickable(remember { MutableInteractionSource() }, null) { finishOnce() },
        Alignment.Center
    ) {
        if (spectrum.value > 0.01f && contentFade.value > 0.01f) {
            Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = (1f - spectrum.value * 0.52f) * contentFade.value }) {
                val count = SPECTRUM_RIBBONS.size
                val spread = size.width * (0.12f + 0.95f * spectrum.value)
                val startX = (size.width - spread) / 2f
                val step = spread / count
                SPECTRUM_RIBBONS.forEachIndexed { idx, col ->
                    val rw = step * (0.35f + 0.55f * spectrum.value)
                    val rx = startX + idx * step
                    drawRect(
                        brush = Brush.verticalGradient(listOf(Color.Transparent, col.copy(alpha = 0.78f), col, col.copy(alpha = 0.78f), Color.Transparent)),
                        topLeft = Offset(rx, 0f),
                        size = Size(rw, size.height)
                    )
                }
            }
        }

        Canvas(
            Modifier.size(164.dp).graphicsLayer {
                scaleX = zoom.value; scaleY = zoom.value
                alpha = (1f - spectrum.value * 0.85f).coerceIn(0f, 1f) * contentFade.value
            }
        ) {
            val w = size.width; val h = size.height
            val colW = w * 0.23f
            val xL = w * 0.16f
            val xR = w - xL - colW

            if (leftBar.value > 0f) {
                val lh = h * leftBar.value
                drawRect(
                    brush = Brush.verticalGradient(listOf(Color(0xFFC20812), Color(0xFF9C050D))),
                    topLeft = Offset(xL, h - lh),
                    size = Size(colW, lh)
                )
            }

            if (rightBar.value > 0f) {
                val rh = h * rightBar.value
                drawRect(
                    brush = Brush.verticalGradient(listOf(Color(0xFFC20812), Color(0xFF9C050D))),
                    topLeft = Offset(xR, h - rh),
                    size = Size(colW, rh)
                )
            }

            if (diagBar.value > 0f) {
                val p = diagBar.value
                val endXLeft = xL + (xR - xL) * p
                val endXRight = (xL + colW) + (xR - xL) * p
                val endY = h * p
                val shadow = Path().apply {
                    moveTo(xL + 4f, 0f); lineTo(xL + colW + 8f, 0f)
                    lineTo(endXRight + 8f, endY); lineTo(endXLeft - 6f, endY); close()
                }
                drawPath(shadow, Color(0x55000000))
                val ribbon = Path().apply {
                    moveTo(xL, 0f); lineTo(xL + colW, 0f)
                    lineTo(endXRight, endY); lineTo(endXLeft, endY); close()
                }
                drawPath(ribbon, Brush.linearGradient(listOf(Color(0xFFF6121D), Color(0xFFE50914), Color(0xFFD00711))))
            }
        }
    }
}

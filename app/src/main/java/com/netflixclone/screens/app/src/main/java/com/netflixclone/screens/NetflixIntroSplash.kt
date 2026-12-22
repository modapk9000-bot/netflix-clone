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
import androidx.compose.foundation.layout.*
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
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

private fun createNightflixChime(ctx: Context): AudioTrack? = runCatching {
    val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    if (am.ringerMode != AudioManager.RINGER_MODE_NORMAL) return null
    if (am.getStreamVolume(AudioManager.STREAM_MUSIC) <= 0) return null

    val sr = 22050
    val total = (sr * 0.90).toInt()
    val pcm = ShortArray(total)
    val twoPi = 2.0 * PI

    // Restrained warm cinema harmonic swell (original Nightflix identity)
    for (i in 0 until total) {
        val t = i.toDouble() / sr
        val env = (1.0 - exp(-t * 28.0)) * exp(-t * 3.4)
        val swell = 0.48 * sin(twoPi * 130.81 * t) +
            0.28 * sin(twoPi * 196.00 * t) +
            0.16 * sin(twoPi * 261.63 * t) +
            0.09 * sin(twoPi * 392.00 * t)
        val tail = if (i > total - 1100) (total - i) / 1100.0 else 1.0
        pcm[i] = (tanh(env * swell * 0.85) * tail * 21000.0).toInt().coerceIn(-32767, 32767).toShort()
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
    val markReveal = remember { Animatable(0f) }
    val wordAlpha = remember { Animatable(0f) }
    val glowAlpha = remember { Animatable(0f) }
    val zoom = remember { Animatable(0.92f) }
    val contentFade = remember { Animatable(1f) }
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
        launch { audioTrack = withContext(Dispatchers.Default) { createNightflixChime(ctx) } }
        coroutineScope {
            launch { markReveal.animateTo(1f, tween(480, easing = FastOutSlowInEasing)) }
            launch { zoom.animateTo(1.0f, tween(520, easing = FastOutSlowInEasing)) }
            launch { delay(180L); glowAlpha.animateTo(1f, tween(340, easing = FastOutSlowInEasing)) }
            launch { delay(240L); wordAlpha.animateTo(1f, tween(320, easing = FastOutSlowInEasing)) }
        }
        delay(240L)
        coroutineScope {
            launch { zoom.animateTo(1.14f, tween(280, easing = FastOutLinearInEasing)) }
            launch { contentFade.animateTo(0f, tween(260, easing = FastOutSlowInEasing)) }
        }
        finishOnce()
    }

    // Solid black backdrop prevents Home/bottom bar flash before Who's Watching?
    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .clickable(remember { MutableInteractionSource() }, null) { finishOnce() },
        Alignment.Center
    ) {
        Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = glowAlpha.value * contentFade.value }) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0x36E50914), Color(0x12A80710), Color.Transparent),
                    center = center,
                    radius = size.minDimension * 0.55f
                ),
                radius = size.minDimension * 0.55f,
                center = center
            )
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.graphicsLayer {
                scaleX = zoom.value; scaleY = zoom.value; alpha = contentFade.value
            }
        ) {
            Canvas(Modifier.size(112.dp)) {
                val p = markReveal.value
                val w = size.width; val h = size.height
                val colW = w * 0.21f
                val xL = w * 0.16f
                val xR = w - xL - colW
                val topY = h * 0.14f
                val botY = h * 0.86f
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

                // Subtle moonlit crescent accent (Nightflix signature)
                if (glowAlpha.value > 0.05f) {
                    val cr = w * 0.075f
                    val cx = w * 0.86f; val cy = h * 0.15f
                    drawCircle(Color.White.copy(alpha = glowAlpha.value * 0.92f), cr, Offset(cx, cy))
                    drawCircle(Color.Black, cr * 0.78f, Offset(cx + cr * 0.36f, cy - cr * 0.22f))
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(Modifier.graphicsLayer { alpha = wordAlpha.value }) {
                Text("NIGHT", color = NightflixColors.Accent, fontSize = 24.sp, fontWeight = FontWeight.Black, letterSpacing = 4.sp)
                Text("FLIX", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Black, letterSpacing = 4.sp)
            }
        }
    }
}

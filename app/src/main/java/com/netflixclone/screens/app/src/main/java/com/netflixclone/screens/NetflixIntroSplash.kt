package com.netflixclone.screens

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
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val SPECTRUM_RIBBONS = listOf(
    Color(0xFFE50914), Color(0xFFB1060F), Color(0xFFFF3B30), Color(0xFF00C2FF),
    Color(0xFFE50914), Color(0xFFFF9500), Color(0xFF9B51E0), Color(0xFFE50914),
    Color(0xFF2F80ED), Color(0xFFFF2D55), Color(0xFFB1060F), Color(0xFF56CCF2)
)

@Composable
internal fun NetflixIntroSplash(onFinished: () -> Unit) {
    val leftBar = remember { Animatable(0f) }
    val diagBar = remember { Animatable(0f) }
    val rightBar = remember { Animatable(0f) }
    val zoom = remember { Animatable(1f) }
    val spectrum = remember { Animatable(0f) }
    val fadeOut = remember { Animatable(1f) }
    var done by remember { mutableStateOf(false) }

    fun finishOnce() {
        if (!done) { done = true; onFinished() }
    }

    LaunchedEffect(Unit) {
        coroutineScope {
            launch { leftBar.animateTo(1f, tween(270, easing = FastOutSlowInEasing)) }
            launch { delay(180L); diagBar.animateTo(1f, tween(300, easing = FastOutSlowInEasing)) }
            launch { delay(390L); rightBar.animateTo(1f, tween(250, easing = FastOutSlowInEasing)) }
        }
        delay(110L)
        coroutineScope {
            launch { zoom.animateTo(2.4f, tween(430, easing = FastOutLinearInEasing)) }
            launch { spectrum.animateTo(1f, tween(360, easing = LinearEasing)) }
            launch { delay(180L); fadeOut.animateTo(0f, tween(260, easing = FastOutSlowInEasing)) }
        }
        finishOnce()
    }

    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = fadeOut.value))
            .clickable(remember { MutableInteractionSource() }, null) { finishOnce() },
        Alignment.Center
    ) {
        if (spectrum.value > 0.01f) {
            Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = (1f - spectrum.value * 0.55f) * fadeOut.value }) {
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
                alpha = (1f - spectrum.value * 0.85f).coerceIn(0f, 1f) * fadeOut.value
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

package com.netflixclone.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

private val NETFLIX_SPEEDS = listOf(
    0.5f to "0.5x",
    0.75f to "0.75x",
    1.0f to "1x",
    1.25f to "1.25x",
    1.5f to "1.5x",
    2.0f to "2x"
)

@Composable
internal fun NetflixSpeedStrip(
    currentSpeed: Float,
    onPick: (Float, String) -> Unit,
    onDismiss: () -> Unit
) {
    Box(
        Modifier.fillMaxSize().background(Color(0x99000000))
            .clickable(remember { MutableInteractionSource() }, null, onClick = onDismiss),
        Alignment.BottomCenter
    ) {
        Column(
            Modifier.fillMaxWidth().displayCutoutPadding().padding(horizontal = 24.dp, vertical = 22.dp)
                .clip(RoundedCornerShape(16.dp)).background(Color(0xF214141C))
                .border(0.8.dp, Color(0x30FFFFFF), RoundedCornerShape(16.dp))
                .clickable(remember { MutableInteractionSource() }, null) {}
                .padding(horizontal = 20.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Playback Speed", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Box(Modifier.fillMaxWidth().height(54.dp), Alignment.Center) {
                Box(Modifier.fillMaxWidth().padding(horizontal = 28.dp).height(2.dp).background(Color(0x3DFFFFFF)))
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    NETFLIX_SPEEDS.forEach { (sp, lbl) ->
                        val sel = abs(sp - currentSpeed) < 0.01f
                        Column(
                            Modifier.clip(RoundedCornerShape(10.dp))
                                .clickable { onPick(sp, if (sp == 1.0f) "1.0x" else lbl); onDismiss() }
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                Modifier.size(if (sel) 18.dp else 11.dp).clip(CircleShape)
                                    .background(if (sel) Color(0xFFE50914) else Color(0xFF9A9AA8))
                                    .border(if (sel) 2.5.dp else 0.dp, Color.White, CircleShape)
                            )
                            Text(
                                if (sp == 1.0f) "1x (Normal)" else lbl,
                                color = if (sel) Color.White else Color(0xFFB4B4C2),
                                fontSize = 12.sp,
                                fontWeight = if (sel) FontWeight.ExtraBold else FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun NetflixScrubBar(
    positionMs: Long,
    bufferedMs: Long,
    durationMs: Long,
    isScrubbing: Boolean,
    onScrubChange: (Long) -> Unit,
    onScrubEnd: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    var widthPx by remember { mutableStateOf(1f) }
    val dur = durationMs.coerceAtLeast(1L)
    val playedFrac = (positionMs.toFloat() / dur).coerceIn(0f, 1f)
    val bufFrac = (bufferedMs.toFloat() / dur).coerceIn(0f, 1f)
    fun xToMs(x: Float) = ((x / widthPx).coerceIn(0f, 1f) * dur).toLong()

    Box(
        modifier.height(28.dp)
            .onSizeChanged { widthPx = it.width.coerceAtLeast(1).toFloat() }
            .pointerInput(dur) { detectTapGestures { off -> onScrubEnd(xToMs(off.x)) } }
            .pointerInput(dur) {
                var lastX = 0f
                detectHorizontalDragGestures(
                    onDragStart = { off -> lastX = off.x; onScrubChange(xToMs(lastX)) },
                    onHorizontalDrag = { ch, dx ->
                        ch.consume()
                        lastX = (lastX + dx).coerceIn(0f, widthPx)
                        onScrubChange(xToMs(lastX))
                    },
                    onDragEnd = { onScrubEnd(xToMs(lastX)) },
                    onDragCancel = { onScrubEnd(xToMs(lastX)) }
                )
            },
        Alignment.Center
    ) {
        Canvas(Modifier.fillMaxWidth().height(20.dp)) {
            val cy = size.height / 2f
            val th = if (isScrubbing) 5.dp.toPx() else 3.2.dp.toPx()
            val r = CornerRadius(th / 2f)
            drawRoundRect(Color(0x4DFFFFFF), Offset(0f, cy - th / 2f), Size(size.width, th), r)
            drawRoundRect(Color(0x88FFFFFF), Offset(0f, cy - th / 2f), Size(size.width * bufFrac, th), r)
            drawRoundRect(Color(0xFFE50914), Offset(0f, cy - th / 2f), Size(size.width * playedFrac, th), r)
            drawCircle(Color(0xFFE50914), if (isScrubbing) 8.5.dp.toPx() else 6.5.dp.toPx(), Offset(size.width * playedFrac, cy))
        }
    }
}

@Composable
internal fun VerticalMeterBar(isBrightness: Boolean, fraction: Float, modifier: Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(16.dp)).background(Color(0xC20C0C12))
            .border(0.7.dp, Color(0x28FFFFFF), RoundedCornerShape(16.dp))
            .padding(horizontal = 10.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        Box(Modifier.width(5.dp).height(116.dp).clip(RoundedCornerShape(3.dp)).background(Color(0x40FFFFFF)), Alignment.BottomCenter) {
            Box(Modifier.fillMaxWidth().fillMaxHeight(fraction.coerceIn(0.02f, 1f)).background(Color.White))
        }
        Canvas(Modifier.size(18.dp)) {
            val sw = 1.6.dp.toPx()
            if (isBrightness) {
                val r = size.minDimension * 0.22f
                drawCircle(Color.White, r, center, style = Stroke(sw))
                for (i in 0 until 8) {
                    val a = Math.toRadians(i * 45.0)
                    val s = Offset(center.x + (r * 1.45f * cos(a)).toFloat(), center.y + (r * 1.45f * sin(a)).toFloat())
                    val e = Offset(center.x + (r * 2.05f * cos(a)).toFloat(), center.y + (r * 2.05f * sin(a)).toFloat())
                    drawLine(Color.White, s, e, sw, StrokeCap.Round)
                }
            } else {
                val w = size.width; val h = size.height
                val spk = Path().apply {
                    moveTo(w * 0.14f, h * 0.36f); lineTo(w * 0.34f, h * 0.36f)
                    lineTo(w * 0.56f, h * 0.16f); lineTo(w * 0.56f, h * 0.84f)
                    lineTo(w * 0.34f, h * 0.64f); lineTo(w * 0.14f, h * 0.64f); close()
                }
                drawPath(spk, Color.White)
                if (fraction > 0.02f) drawArc(Color.White, -45f, 90f, false, Offset(w * 0.52f, h * 0.28f), Size(w * 0.34f, h * 0.44f), style = Stroke(sw, cap = StrokeCap.Round))
            }
        }
    }
}

@Composable
internal fun PauseOrPlayGlyph(isPlaying: Boolean) {
    Canvas(Modifier.size(46.dp)) {
        if (isPlaying) {
            val w = size.width * 0.22f; val h = size.height * 0.72f; val top = (size.height - h) / 2f
            drawRoundRect(Color.White, Offset(size.width * 0.20f, top), Size(w, h), CornerRadius(4f))
            drawRoundRect(Color.White, Offset(size.width * 0.58f, top), Size(w, h), CornerRadius(4f))
        } else {
            val p = Path().apply {
                moveTo(size.width * 0.24f, size.height * 0.14f)
                lineTo(size.width * 0.86f, size.height * 0.50f)
                lineTo(size.width * 0.24f, size.height * 0.86f); close()
            }
            drawPath(p, Color.White)
        }
    }
}

@Composable
internal fun SkipTenButton(forward: Boolean, onClick: () -> Unit) {
    Box(Modifier.size(54.dp).clip(CircleShape).clickable(onClick = onClick), Alignment.Center) {
        Canvas(Modifier.size(40.dp)) {
            val sw = 2.3.dp.toPx(); val pad = 4.dp.toPx()
            val sz = Size(size.width - pad * 2, size.height - pad * 2)
            drawArc(Color.White, if (forward) -65f else -115f, if (forward) 305f else -305f, false, Offset(pad, pad), sz, style = Stroke(sw, cap = StrokeCap.Round))
            val tipX = if (forward) size.width * 0.68f else size.width * 0.32f; val tipY = pad + 2.dp.toPx()
            val dir = if (forward) 1f else -1f
            drawLine(Color.White, Offset(tipX, tipY), Offset(tipX - dir * 6.dp.toPx(), tipY - 2.dp.toPx()), sw, StrokeCap.Round)
            drawLine(Color.White, Offset(tipX, tipY), Offset(tipX - dir * 1.dp.toPx(), tipY - 6.dp.toPx()), sw, StrokeCap.Round)
        }
        Text("10", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold)
    }
}

@Composable
internal fun PlayerTopPill(label: String, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(6.dp)).background(Color(0x55000000))
            .border(0.8.dp, Color(0x55FFFFFF), RoundedCornerShape(6.dp))
            .clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 5.dp)
    ) { Text(label, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
}

@Composable
internal fun PlayerBottomBtn(label: String, onClick: () -> Unit, icon: @Composable () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        icon()
        Text(label, color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
internal fun SpeedDialGlyph() {
    Canvas(Modifier.size(18.dp)) {
        val sw = 1.6.dp.toPx()
        drawArc(Color.White, 150f, 240f, false, Offset(2f, 2f), Size(size.width - 4f, size.height - 4f), style = Stroke(sw, cap = StrokeCap.Round))
        drawLine(Color.White, center, Offset(size.width * 0.74f, size.height * 0.34f), sw, StrokeCap.Round)
        drawCircle(Color.White, 2.dp.toPx(), center)
    }
}

@Composable
internal fun EpisodesStackGlyph() {
    Canvas(Modifier.size(18.dp)) {
        val sw = 1.6.dp.toPx()
        drawRoundRect(Color.White, Offset(2f, size.height * 0.32f), Size(size.width * 0.74f, size.height * 0.56f), CornerRadius(3f), style = Stroke(sw))
        drawLine(Color.White, Offset(size.width * 0.24f, size.height * 0.16f), Offset(size.width * 0.90f, size.height * 0.16f), sw, StrokeCap.Round)
        drawLine(Color.White, Offset(size.width * 0.90f, size.height * 0.16f), Offset(size.width * 0.90f, size.height * 0.68f), sw, StrokeCap.Round)
    }
}

@Composable
internal fun SubtitlesBoxGlyph() {
    Canvas(Modifier.size(18.dp)) {
        val sw = 1.6.dp.toPx()
        drawRoundRect(Color.White, Offset(1.5f, size.height * 0.16f), Size(size.width - 3f, size.height * 0.68f), CornerRadius(3f), style = Stroke(sw))
        drawLine(Color.White, Offset(size.width * 0.22f, size.height * 0.54f), Offset(size.width * 0.52f, size.height * 0.54f), sw, StrokeCap.Round)
        drawLine(Color.White, Offset(size.width * 0.62f, size.height * 0.54f), Offset(size.width * 0.78f, size.height * 0.54f), sw, StrokeCap.Round)
        drawLine(Color.White, Offset(size.width * 0.22f, size.height * 0.70f), Offset(size.width * 0.78f, size.height * 0.70f), sw, StrokeCap.Round)
    }
}

@Composable
internal fun NextEpisodeGlyph() {
    Canvas(Modifier.size(18.dp)) {
        val sw = 1.8.dp.toPx()
        val p = Path().apply {
            moveTo(size.width * 0.18f, size.height * 0.20f)
            lineTo(size.width * 0.64f, size.height * 0.50f)
            lineTo(size.width * 0.18f, size.height * 0.80f); close()
        }
        drawPath(p, Color.White, style = Stroke(sw, join = StrokeJoin.Round))
        drawLine(Color.White, Offset(size.width * 0.80f, size.height * 0.20f), Offset(size.width * 0.80f, size.height * 0.80f), sw, StrokeCap.Round)
    }
}

@Composable
internal fun UpNextOverlayCard(label: String, countdown: Int, bottomPaddingDp: Int, modifier: Modifier, onNext: () -> Unit, onCancel: () -> Unit) {
    Column(
        modifier.displayCutoutPadding().padding(end = 22.dp, bottom = bottomPaddingDp.dp)
            .width(248.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xEB12121A))
            .border(0.8.dp, Color(0x36FFFFFF), RoundedCornerShape(12.dp)).padding(14.dp)
    ) {
        Text("UP NEXT", color = Color(0xFFE50914), fontSize = 10.5.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp)
        Text(label, color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp, bottom = 10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.clip(RoundedCornerShape(6.dp)).background(Color.White).clickable(onClick = onNext).padding(horizontal = 14.dp, vertical = 8.dp)) {
                Text(if (countdown > 0) "▶  Next (${countdown}s)" else "▶  Next Episode", color = Color.Black, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
            }
            Box(Modifier.clip(RoundedCornerShape(6.dp)).background(Color(0xFF282834)).clickable(onClick = onCancel).padding(horizontal = 12.dp, vertical = 8.dp)) {
                Text("Cancel", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
internal fun PlayerErrorOverlay(
    message: String,
    isRetrying: Boolean,
    onRetry: () -> Unit,
    onBack: () -> Unit
) {
    Box(
        Modifier.fillMaxSize().background(Color(0xDD08080C))
            .displayCutoutPadding().padding(horizontal = 32.dp),
        Alignment.Center
    ) {
        Column(
            Modifier.widthIn(max = 420.dp).clip(RoundedCornerShape(16.dp))
                .background(Color(0xF515151E))
                .border(0.8.dp, Color(0x2EFFFFFF), RoundedCornerShape(16.dp))
                .padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Playback Interrupted", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Text(message, color = Color(0xFFB4B4C2), fontSize = 13.sp, lineHeight = 18.sp, textAlign = TextAlign.Center)
            if (isRetrying) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 4.dp)) {
                    CircularProgressIndicator(color = Color(0xFFE50914), strokeWidth = 2.4.dp, modifier = Modifier.size(20.dp))
                    Text("Reconnecting...", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 4.dp)) {
                    Row(
                        Modifier.height(40.dp).clip(RoundedCornerShape(8.dp)).background(Color.White)
                            .clickable(onClick = onRetry).padding(horizontal = 18.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Filled.Refresh, null, tint = Color.Black, modifier = Modifier.size(17.dp))
                        Text("Retry", color = Color.Black, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                    }
                    Row(
                        Modifier.height(40.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF282834))
                            .clickable(onClick = onBack).padding(horizontal = 18.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Filled.ArrowBack, null, tint = Color.White, modifier = Modifier.size(17.dp))
                        Text("Go Back", color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

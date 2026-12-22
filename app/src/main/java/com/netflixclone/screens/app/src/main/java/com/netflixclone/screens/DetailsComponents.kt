package com.netflixclone.screens

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import coil.compose.AsyncImage
import com.lagradost.cloudstream3.Episode
import com.netflixclone.data_models.Media
import com.netflixclone.plugins.DownloadState
import com.netflixclone.plugins.WatchHistoryStore

@Composable
internal fun DetailsHeroBanner(
    hero: String?, title: String, showPlay: Boolean,
    onBack: () -> Unit, onCast: () -> Unit, onServers: () -> Unit, onPlay: () -> Unit
) {
    Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color(0xFF141418))) {
        AsyncImage(hero, title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = BiasAlignment(0f, -0.35f))
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x70000000), Color.Transparent, Color.Black))))
        TopCircle(Modifier.align(Alignment.TopStart).padding(12.dp), true, onBack) { Icon(Icons.Default.ArrowBack, "Back", tint = Color.White, modifier = Modifier.size(20.dp)) }
        Row(Modifier.align(Alignment.TopEnd).padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TopCircle(Modifier.alpha(if (showPlay) 1f else 0.35f), showPlay, onServers) { Icon(Icons.Default.Menu, "Servers", tint = Color.White, modifier = Modifier.size(19.dp)) }
            TopCircle(Modifier, true, onCast) { NetflixCastIcon(Modifier.size(19.dp)) }
            TopCircle(Modifier, true, onBack) { Icon(Icons.Default.Close, "Close", tint = Color.White, modifier = Modifier.size(19.dp)) }
        }
        if (showPlay) Box(Modifier.align(Alignment.Center).size(54.dp).clip(CircleShape).background(Color(0xAA000000)).border(1.5.dp, Color.White, CircleShape).clickable(onClick = onPlay), Alignment.Center) { Icon(Icons.Default.PlayArrow, null, tint = Color.White, modifier = Modifier.size(30.dp)) }
    }
}

@Composable
private fun TopCircle(mod: Modifier, enabled: Boolean, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(mod.size(36.dp).clip(CircleShape).background(Color(0xAA101014)).clickable(enabled = enabled, onClick = onClick), Alignment.Center) { content() }
}

@Composable
internal fun DetailsSkeletonBlock() {
    val shift by rememberInfiniteTransition().animateFloat(0f, 1000f, infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Restart))
    val shimmer = Brush.linearGradient(
        colors = listOf(Color(0xFF1D1D25), Color(0xFF323240), Color(0xFF1D1D25)),
        start = Offset(shift - 320f, 0f),
        end = Offset(shift, 220f)
    )
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(6.dp)).background(shimmer))
        Box(Modifier.fillMaxWidth().height(42.dp).clip(RoundedCornerShape(6.dp)).background(shimmer))
        Spacer(Modifier.height(4.dp))
        Box(Modifier.fillMaxWidth(0.92f).height(14.dp).clip(RoundedCornerShape(4.dp)).background(shimmer))
        Box(Modifier.fillMaxWidth(0.75f).height(14.dp).clip(RoundedCornerShape(4.dp)).background(shimmer))
        Box(Modifier.fillMaxWidth(0.52f).height(14.dp).clip(RoundedCornerShape(4.dp)).background(shimmer))
        Spacer(Modifier.height(10.dp))
        repeat(2) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(124.dp).height(70.dp).clip(RoundedCornerShape(6.dp)).background(shimmer))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.fillMaxWidth(0.7f).height(14.dp).clip(RoundedCornerShape(4.dp)).background(shimmer))
                    Box(Modifier.fillMaxWidth(0.45f).height(12.dp).clip(RoundedCornerShape(4.dp)).background(shimmer))
                }
            }
        }
    }
}

@Composable
internal fun DetailsPlayButtons(
    playText: String, dlText: String, dlState: DownloadState, progress: Float?, busy: Boolean,
    onPlay: () -> Unit, onDownload: () -> Unit
) {
    var pf by remember { mutableStateOf(false) }; var df by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(6.dp)).background(Color.White).border(if (pf) 2.5.dp else 0.dp, if (pf) Color(0xFFE50914) else Color.Transparent, RoundedCornerShape(6.dp)).onFocusChanged { pf = it.isFocused }.clickable(enabled = !busy, onClick = onPlay), Arrangement.Center, Alignment.CenterVertically) {
        Icon(Icons.Default.PlayArrow, null, tint = Color.Black, modifier = Modifier.size(23.dp)); Text(playText, color = Color.Black, fontSize = 15.sp, fontWeight = FontWeight.Bold)
    }
    if (progress != null && progress > 0f) Box(Modifier.fillMaxWidth().padding(top = 6.dp).height(3.dp).clip(RoundedCornerShape(2.dp)).background(Color(0xFF2E2E38))) { Box(Modifier.fillMaxHeight().fillMaxWidth(progress).background(Color(0xFFE50914))) }
    Spacer(Modifier.height(8.dp))
    val dlBg = when (dlState) { DownloadState.COMPLETED -> Color(0xFF1E2B22); DownloadState.DOWNLOADING -> Color(0xFF261C22); else -> Color(0xFF26262E) }
    Row(Modifier.fillMaxWidth().height(42.dp).clip(RoundedCornerShape(6.dp)).background(dlBg).border(if (df) 2.dp else 0.dp, if (df) Color.White else Color.Transparent, RoundedCornerShape(6.dp)).onFocusChanged { df = it.isFocused }.clickable(enabled = !busy, onClick = onDownload), Arrangement.Center, Alignment.CenterVertically) {
        DlStateIcon(dlState, 18.dp); Spacer(Modifier.width(8.dp))
        Text(dlText, color = if (dlState == DownloadState.COMPLETED) Color(0xFF46D369) else Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun DlStateIcon(st: DownloadState, sz: Dp) = when (st) {
    DownloadState.COMPLETED -> Icon(Icons.Default.Check, "Done", tint = Color(0xFF46D369), modifier = Modifier.size(sz + 2.dp))
    DownloadState.DOWNLOADING -> CircularProgressIndicator(color = Color(0xFFE50914), strokeWidth = 2.dp, modifier = Modifier.size(sz - 1.dp))
    else -> NetflixDownloadIcon(Modifier.size(sz))
}

@Composable
internal fun DetailsActionSection(
    inMyList: Boolean, rating: Int, showRateMenu: Boolean, dlLabel: String, dlState: DownloadState,
    onToggleList: () -> Unit, onToggleRateMenu: () -> Unit, onDismissRate: () -> Unit,
    onSelectRate: (Int) -> Unit, onShare: () -> Unit, onDownload: () -> Unit
) {
    Box(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 6.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            ActionBtn("My List", inMyList, onToggleList) { Icon(if (inMyList) Icons.Default.Check else Icons.Default.Add, null, tint = if (inMyList) Color(0xFF46D369) else Color.White, modifier = Modifier.size(22.dp)) }
            val rLbl = when (rating) { WatchHistoryStore.RATING_DISLIKE -> "Not for me"; WatchHistoryStore.RATING_LIKE -> "Liked"; WatchHistoryStore.RATING_LOVE -> "Loved"; else -> "Rate" }
            ActionBtn(rLbl, rating != WatchHistoryStore.RATING_NONE, onToggleRateMenu) {
                when (rating) {
                    WatchHistoryStore.RATING_LOVE -> DoubleThumbIcon(Color(0xFFE50914))
                    WatchHistoryStore.RATING_LIKE -> Icon(Icons.Filled.ThumbUp, null, tint = Color.White, modifier = Modifier.size(22.dp))
                    WatchHistoryStore.RATING_DISLIKE -> Icon(Icons.Filled.ThumbUp, null, tint = Color(0xFFE50914), modifier = Modifier.size(22.dp).graphicsLayer { rotationZ = 180f })
                    else -> Icon(Icons.Outlined.ThumbUp, null, tint = Color.White, modifier = Modifier.size(22.dp))
                }
            }
            ActionBtn("Share", false, onShare) { NetflixSharePlaneIcon() }
            ActionBtn(dlLabel, false, onDownload) { DlStateIcon(dlState, 20.dp) }
        }
        if (showRateMenu) {
            Popup(Alignment.TopCenter, IntOffset(0, -185), onDismissRate, PopupProperties(focusable = true)) {
                Row(Modifier.clip(RoundedCornerShape(28.dp)).background(Color(0xFF23232C)).border(0.8.dp, Color(0x38FFFFFF), RoundedCornerShape(28.dp)).padding(horizontal = 10.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    RateOpt("Not for me", rating == WatchHistoryStore.RATING_DISLIKE, { onSelectRate(WatchHistoryStore.RATING_DISLIKE) }) { Icon(Icons.Filled.ThumbUp, null, tint = Color.White, modifier = Modifier.size(20.dp).graphicsLayer { rotationZ = 180f }) }
                    RateOpt("I like this", rating == WatchHistoryStore.RATING_LIKE, { onSelectRate(WatchHistoryStore.RATING_LIKE) }) { Icon(Icons.Filled.ThumbUp, null, tint = Color.White, modifier = Modifier.size(20.dp)) }
                    RateOpt("Love this!", rating == WatchHistoryStore.RATING_LOVE, { onSelectRate(WatchHistoryStore.RATING_LOVE) }) { DoubleThumbIcon(Color.White) }
                }
            }
        }
    }
}

@Composable
fun NetflixSharePlaneIcon(modifier: Modifier = Modifier.size(22.dp)) {
    Canvas(modifier) {
        val w = size.width; val h = size.height
        val p = Path().apply { moveTo(w * 0.08f, h * 0.22f); lineTo(w * 0.92f, h * 0.22f); lineTo(w * 0.44f, h * 0.90f); lineTo(w * 0.36f, h * 0.50f); close() }
        drawPath(p, Color.White, style = Stroke(1.7.dp.toPx(), join = StrokeJoin.Round))
        drawLine(Color.White, Offset(w * 0.36f, h * 0.50f), Offset(w * 0.90f, h * 0.23f), 1.6.dp.toPx(), StrokeCap.Round)
    }
}

@Composable
private fun DoubleThumbIcon(tint: Color) {
    Box(Modifier.size(26.dp, 22.dp)) {
        Icon(Icons.Filled.ThumbUp, null, tint = tint, modifier = Modifier.size(18.dp).align(Alignment.CenterStart))
        Icon(Icons.Filled.ThumbUp, null, tint = tint, modifier = Modifier.size(18.dp).align(Alignment.CenterEnd).offset(x = 2.dp))
    }
}

@Composable
private fun ActionBtn(lbl: String, hi: Boolean, onClick: () -> Unit, icon: @Composable () -> Unit) {
    Column(Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        icon(); Spacer(Modifier.height(5.dp)); Text(lbl, color = if (hi) Color.White else Color(0xFFB8B8C4), fontSize = 11.5.sp, fontWeight = if (hi) FontWeight.Bold else FontWeight.Medium, maxLines = 1)
    }
}

@Composable
private fun RateOpt(lbl: String, active: Boolean, onClick: () -> Unit, icon: @Composable () -> Unit) {
    Column(Modifier.clip(RoundedCornerShape(16.dp)).background(if (active) Color(0xFFE50914) else Color.Transparent).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        icon(); Spacer(Modifier.height(3.dp)); Text(lbl, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
internal fun DetailsTabBtn(lbl: String, sel: Boolean, onClick: () -> Unit) {
    Column(Modifier.clickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.width(74.dp).height(3.dp).background(if (sel) Color(0xFFE50914) else Color.Transparent)); Spacer(Modifier.height(7.dp))
        Text(lbl, color = if (sel) Color.White else Color(0xFF8C8C96), fontSize = 14.5.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium)
    }
}

@Composable
internal fun DetailsEpRow(idx: Int, ep: Episode, fb: String?, dlState: DownloadState, dlPct: Int, onPlay: () -> Unit, onDownload: () -> Unit) {
    val num = ep.episode ?: (idx + 1); val name = ep.name?.ifBlank { null } ?: "Episode $num"
    Column(Modifier.fillMaxWidth().clickable(onClick = onPlay).padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(124.dp).height(70.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xFF1D1D24))) {
                AsyncImage(ep.posterUrl?.takeIf { it.isNotBlank() } ?: fb, name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                Box(Modifier.align(Alignment.Center).size(30.dp).clip(CircleShape).background(Color(0xAA000000)).border(1.2.dp, Color.White, CircleShape), Alignment.Center) { Icon(Icons.Default.PlayArrow, null, tint = Color.White, modifier = Modifier.size(18.dp)) }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("$num. $name", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                ep.runTime?.takeIf { it > 0 }?.let { Text("${it}m", color = Color(0xFF9696A0), fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp)) }
            }
            Box(Modifier.size(40.dp).clip(CircleShape).clickable(onClick = onDownload), Alignment.Center) {
                if (dlState == DownloadState.DOWNLOADING) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = Color(0xFFE50914), strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                    if (dlPct > 0) Text("$dlPct%", color = Color(0xFFB8B8C4), fontSize = 8.5.sp)
                } else DlStateIcon(dlState, 20.dp)
            }
        }
        ep.description?.takeIf { it.isNotBlank() }?.let { Text(it, color = Color(0xFF9E9EA8), fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp)) }
    }
}

@Composable
internal fun DetailsRecRow(row: List<Media>, onOpen: (Int, String, String?) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        row.forEach { m ->
            val (rid, rt, rp) = when (m) { is Media.Movie -> Triple(m.id, m.title, m.posterPath); is Media.Tv -> Triple(m.id, m.name, m.posterPath); else -> Triple(0, "", null) }
            Box(Modifier.weight(1f).aspectRatio(0.67f).clip(RoundedCornerShape(6.dp)).background(Color(0xFF1A1A22)).clickable { if (rid != 0) onOpen(rid, rt, rp) }) { AsyncImage(rp, rt, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        }
        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
    }
}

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
    val a by rememberInfiniteTransition().animateFloat(0.28f, 0.65f, infiniteRepeatable(tween(750), RepeatMode.Reverse))
    val col = Color(0xFF282834).copy(alpha = a)
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(6.dp)).background(col))
        Box(Modifier.fillMaxWidth().height(42.dp).clip(RoundedCornerShape(6.dp)).background(col))
        Spacer(Modifier.height(4.dp))
        Box(Modifier.fillMaxWidth(0.92f).height(14.dp).clip(RoundedCornerShape(4.dp)).background(col))
        Box(Modifier.fillMaxWidth(0.75f).height(14.dp).clip(RoundedCornerShape(4.dp)).background(col))
        Box(Modifier.fillMaxWidth(0.52f).height(14.dp).clip(RoundedCornerShape(4.dp)).background(col))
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
    Box(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 4.dp)) {
        if (showRateMenu) {
            Popup(Alignment.TopCenter, IntOffset(0, -195), onDismissRate, PopupProperties(focusable = true)) {
                Row(Modifier.shadow(20.dp, RoundedCornerShape(34.dp)).clip(RoundedCornerShape(34.dp)).background(Color(0xF5202029)).border(1.dp, Color(0x40FFFFFF), RoundedCornerShape(34.dp)).padding(horizontal = 18.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(22.dp), verticalAlignment = Alignment.CenterVertically) {
                    RateOption("Not for me", rating == WatchHistoryStore.RATING_DISLIKE, { onSelectRate(WatchHistoryStore.RATING_DISLIKE) }) { Icon(Icons.Outlined.ThumbUp, "Not for me", tint = if (rating == WatchHistoryStore.RATING_DISLIKE) Color(0xFFE50914) else Color.White, modifier = Modifier.size(22.dp).graphicsLayer { rotationZ = 180f }) }
                    RateOption("I like this", rating == WatchHistoryStore.RATING_LIKE, { onSelectRate(WatchHistoryStore.RATING_LIKE) }) { Icon(if (rating == WatchHistoryStore.RATING_LIKE) Icons.Default.ThumbUp else Icons.Outlined.ThumbUp, "I like this", tint = if (rating == WatchHistoryStore.RATING_LIKE) Color(0xFF46D369) else Color.White, modifier = Modifier.size(22.dp)) }
                    RateOption("Love this!", rating == WatchHistoryStore.RATING_LOVE, { onSelectRate(WatchHistoryStore.RATING_LOVE) }) { DoubleThumbIcon(if (rating == WatchHistoryStore.RATING_LOVE) Color(0xFFE50914) else Color.White) }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceAround, Alignment.CenterVertically) {
            ActionBtn("My List", false, onToggleList) { Icon(if (inMyList) Icons.Default.Check else Icons.Default.Add, "My List", tint = if (inMyList) Color(0xFF46D369) else Color.White, modifier = Modifier.size(23.dp)) }
            val rLbl = when { showRateMenu -> "Close"; rating == WatchHistoryStore.RATING_LOVE -> "Loved"; rating == WatchHistoryStore.RATING_LIKE -> "Liked"; rating == WatchHistoryStore.RATING_DISLIKE -> "Not for me"; else -> "Rate" }
            ActionBtn(rLbl, showRateMenu, onToggleRateMenu) {
                when {
                    showRateMenu -> Icon(Icons.Default.Close, "Close", tint = Color.White, modifier = Modifier.size(21.dp))
                    rating == WatchHistoryStore.RATING_LOVE -> DoubleThumbIcon(Color(0xFFE50914))
                    rating == WatchHistoryStore.RATING_LIKE -> Icon(Icons.Default.ThumbUp, "Liked", tint = Color(0xFF46D369), modifier = Modifier.size(21.dp))
                    rating == WatchHistoryStore.RATING_DISLIKE -> Icon(Icons.Outlined.ThumbUp, "Disliked", tint = Color.White, modifier = Modifier.size(21.dp).graphicsLayer { rotationZ = 180f })
                    else -> Icon(Icons.Outlined.ThumbUp, "Rate", tint = Color.White, modifier = Modifier.size(21.dp))
                }
            }
            ActionBtn("Share", false, onShare) { NetflixSharePlaneIcon() }
            ActionBtn(dlLabel, false, onDownload) { DlStateIcon(dlState, 20.dp) }
        }
    }
}

@Composable
private fun DoubleThumbIcon(tint: Color) {
    Box(Modifier.size(25.dp), Alignment.Center) {
        Icon(Icons.Outlined.ThumbUp, null, tint = tint.copy(alpha = 0.72f), modifier = Modifier.size(18.dp).offset(x = (-3).dp, y = (-2).dp))
        Icon(Icons.Outlined.ThumbUp, null, tint = tint, modifier = Modifier.size(19.dp).offset(x = 3.dp, y = 2.dp))
    }
}

@Composable
fun NetflixSharePlaneIcon(modifier: Modifier = Modifier.size(22.dp)) {
    Canvas(modifier) {
        val sw = 1.7.dp.toPx()
        val p = Path().apply { moveTo(2.dp.toPx(), size.height * 0.44f); lineTo(size.width - 2.dp.toPx(), 3.dp.toPx()); lineTo(size.width * 0.56f, size.height - 2.dp.toPx()); lineTo(size.width * 0.42f, size.height * 0.56f); close() }
        drawPath(p, Color.White, style = Stroke(sw, join = StrokeJoin.Round))
        drawLine(Color.White, Offset(size.width * 0.42f, size.height * 0.56f), Offset(size.width - 2.dp.toPx(), 3.dp.toPx()), sw, StrokeCap.Round)
    }
}

@Composable
private fun RateOption(label: String, sel: Boolean, onClick: () -> Unit, icon: @Composable () -> Unit) {
    var f by remember { mutableStateOf(false) }
    Column(Modifier.clip(RoundedCornerShape(10.dp)).border(if (f) 1.5.dp else 0.dp, if (f) Color.White else Color.Transparent, RoundedCornerShape(10.dp)).onFocusChanged { f = it.isFocused }.clickable(onClick = onClick).padding(horizontal = 6.dp, vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        icon(); Spacer(Modifier.height(5.dp)); Text(label, color = if (sel) Color.White else Color(0xFFB8B8C2), fontSize = 11.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium)
    }
}

@Composable
private fun ActionBtn(label: String, circleBg: Boolean, onClick: () -> Unit, icon: @Composable () -> Unit) {
    var f by remember { mutableStateOf(false) }
    Column(Modifier.clip(RoundedCornerShape(10.dp)).border(if (f) 1.5.dp else 0.dp, if (f) Color.White else Color.Transparent, RoundedCornerShape(10.dp)).onFocusChanged { f = it.isFocused }.clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(34.dp).clip(CircleShape).background(if (circleBg) Color(0xFF2B2B36) else Color.Transparent).border(if (circleBg) 1.2.dp else 0.dp, if (circleBg) Color(0x66FFFFFF) else Color.Transparent, CircleShape), Alignment.Center) { icon() }
        Spacer(Modifier.height(3.dp)); Text(label, color = Color(0xFFB8B8C2), fontSize = 11.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

@Composable
internal fun DetailsTabBtn(label: String, sel: Boolean, onClick: () -> Unit) {
    var f by remember { mutableStateOf(false) }
    Column(Modifier.clip(RoundedCornerShape(4.dp)).border(if (f) 1.dp else 0.dp, if (f) Color.White else Color.Transparent, RoundedCornerShape(4.dp)).onFocusChanged { f = it.isFocused }.clickable(onClick = onClick).padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.width(68.dp).height(3.5.dp).clip(RoundedCornerShape(2.dp)).background(if (sel) Color(0xFFE50914) else Color.Transparent))
        Spacer(Modifier.height(6.dp)); Text(label, color = if (sel) Color.White else Color(0xFF8C8C96), fontSize = 14.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
internal fun DetailsEpRow(idx: Int, ep: Episode, fb: String?, dlState: DownloadState, dlPct: Int, onPlay: () -> Unit, onDownload: () -> Unit) {
    val num = ep.episode ?: (idx + 1); val name = ep.name?.ifBlank { null } ?: "Episode $num"
    var f by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).clip(RoundedCornerShape(8.dp)).border(if (f) 1.5.dp else 0.dp, if (f) Color.White else Color.Transparent, RoundedCornerShape(8.dp)).onFocusChanged { f = it.isFocused }.clickable(onClick = onPlay).padding(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(120.dp).height(68.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xFF1A1A22))) {
                AsyncImage(ep.posterUrl ?: fb, name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = BiasAlignment(0f, -0.3f))
                Box(Modifier.align(Alignment.Center).size(30.dp).clip(CircleShape).background(Color(0xAA000000)).border(1.dp, Color.White, CircleShape), Alignment.Center) { Icon(Icons.Default.PlayArrow, null, tint = Color.White, modifier = Modifier.size(16.dp)) }
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("$num. $name", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                ep.runTime?.takeIf { it > 0 }?.let { Text("${it}m", color = Color(0xFF9A9AA6), fontSize = 12.sp) }
            }
            Box(Modifier.size(40.dp).clip(CircleShape).clickable(onClick = onDownload), Alignment.Center) {
                if (dlState == DownloadState.DOWNLOADING) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = Color(0xFFE50914), strokeWidth = 2.dp, modifier = Modifier.size(15.dp))
                    if (dlPct > 0) Text("$dlPct%", color = Color(0xFFE50914), fontSize = 8.5.sp, fontWeight = FontWeight.Bold)
                } else DlStateIcon(dlState, 19.dp)
            }
        }
        ep.description?.takeIf { it.isNotBlank() }?.let { Text(it, color = Color(0xFF9E9EA8), fontSize = 12.sp, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 5.dp)) }
    }
}

@Composable
internal fun DetailsRecRow(row: List<Media>, onOpen: (Int, String, String?) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        row.forEach { r ->
            val (rid, rt, rp) = when (r) { is Media.Movie -> Triple(r.id, r.title, r.posterPath); is Media.Tv -> Triple(r.id, r.name, r.posterPath); else -> Triple(0, "", null) }
            var rf by remember { mutableStateOf(false) }
            if (rid != 0) Box(Modifier.weight(1f).aspectRatio(0.68f).clip(RoundedCornerShape(6.dp)).background(Color(0xFF1A1A22)).border(if (rf) 2.dp else 0.dp, if (rf) Color.White else Color.Transparent, RoundedCornerShape(6.dp)).onFocusChanged { rf = it.isFocused }.clickable { onOpen(rid, rt, rp) }) {
                AsyncImage(rp, rt, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            } else Spacer(Modifier.weight(1f))
        }
        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
    }
}

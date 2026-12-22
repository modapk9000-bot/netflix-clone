package com.netflixclone.screens

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import coil.compose.AsyncImage
import com.lagradost.cloudstream3.Episode
import com.netflixclone.data_models.Media
import com.netflixclone.plugins.DownloadState
import com.netflixclone.plugins.PluginRepository
import com.netflixclone.plugins.WatchHistoryStore
import com.netflixclone.plugins.rememberSizedImageReq

@Composable
fun NetflixSharePlaneIcon(modifier: Modifier = Modifier.size(22.dp)) {
    Canvas(modifier) {
        val w = size.width; val h = size.height
        val p = Path().apply {
            moveTo(w * 0.08f, h * 0.22f); lineTo(w * 0.92f, h * 0.22f)
            lineTo(w * 0.44f, h * 0.90f); lineTo(w * 0.36f, h * 0.50f); close()
        }
        drawPath(p, Color.White, style = Stroke(1.7.dp.toPx(), join = StrokeJoin.Round))
        drawLine(Color.White, Offset(w * 0.36f, h * 0.50f), Offset(w * 0.90f, h * 0.23f), 1.6.dp.toPx(), StrokeCap.Round)
    }
}

@Composable
internal fun DetailsHeroBanner(
    hero: String?, title: String, hasData: Boolean,
    onBack: () -> Unit, onCast: () -> Unit, onPickServer: () -> Unit, onPlay: () -> Unit
) {
    Box(Modifier.fillMaxWidth().height(270.dp).background(Color(0xFF101016))) {
        AsyncImage(rememberSizedImageReq(hero, 480.dp, 270.dp, allowRgb565 = true, crossfadeMs = 140), title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = BiasAlignment(0f, -0.35f))
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x88000000), Color.Transparent, Color(0xCC000000), Color.Black))))
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 10.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            HeroCircleBtn(onBack) { Icon(Icons.Default.ArrowBack, "Back", tint = Color.White, modifier = Modifier.size(22.dp)) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HeroCircleBtn(onCast) { NetflixCastIcon(Modifier.size(20.dp)) }
                if (hasData) {
                    var sf by remember { mutableStateOf(false) }
                    Box(Modifier.height(38.dp).graphicsLayer { val s = if (sf) 1.07f else 1f; scaleX = s; scaleY = s }.clip(RoundedCornerShape(19.dp)).background(Color(0xAA000000)).border(if (sf) 2.dp else 1.dp, if (sf) Color.White else Color(0x55FFFFFF), RoundedCornerShape(19.dp)).onFocusChanged { sf = it.isFocused }.clickable(onClick = onPickServer).padding(horizontal = 13.dp), Alignment.Center) {
                        Text("Servers", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
        if (hasData) {
            var cf by remember { mutableStateOf(false) }
            Box(Modifier.align(Alignment.Center).size(62.dp).graphicsLayer { val s = if (cf) 1.1f else 1f; scaleX = s; scaleY = s }.clip(CircleShape).background(Color(0xB3000000)).border(2.dp, if (cf) Color(0xFFE50914) else Color.White, CircleShape).onFocusChanged { cf = it.isFocused }.clickable(onClick = onPlay), Alignment.Center) {
                Icon(Icons.Default.PlayArrow, "Play", tint = Color.White, modifier = Modifier.size(34.dp))
            }
        }
    }
}

@Composable
private fun HeroCircleBtn(onClick: () -> Unit, content: @Composable () -> Unit) {
    var f by remember { mutableStateOf(false) }
    Box(Modifier.size(38.dp).graphicsLayer { val s = if (f) 1.08f else 1f; scaleX = s; scaleY = s }.clip(CircleShape).background(Color(0x99000000)).border(if (f) 2.dp else 0.dp, if (f) Color.White else Color.Transparent, CircleShape).onFocusChanged { f = it.isFocused }.clickable(onClick = onClick), Alignment.Center) { content() }
}

@Composable
internal fun DetailsSkeletonBlock() {
    val tr = rememberInfiniteTransition()
    val shift by tr.animateFloat(-420f, 920f, infiniteRepeatable(tween(1150, easing = FastOutSlowInEasing)))
    val brush = Brush.linearGradient(
        listOf(Color(0xFF1A1A22), Color(0xFF2B2B38), Color(0xFF1A1A22)),
        Offset(shift, 0f), Offset(shift + 380f, 160f)
    )
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(6.dp)).background(brush))
        Box(Modifier.fillMaxWidth().height(42.dp).clip(RoundedCornerShape(6.dp)).background(brush))
        Spacer(Modifier.height(4.dp))
        Box(Modifier.fillMaxWidth(0.68f).height(13.dp).clip(RoundedCornerShape(4.dp)).background(brush))
        Box(Modifier.fillMaxWidth().height(13.dp).clip(RoundedCornerShape(4.dp)).background(brush))
        Box(Modifier.fillMaxWidth(0.86f).height(13.dp).clip(RoundedCornerShape(4.dp)).background(brush))
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly) {
            repeat(4) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.size(24.dp).clip(CircleShape).background(brush))
                    Box(Modifier.width(46.dp).height(10.dp).clip(RoundedCornerShape(4.dp)).background(brush))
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
                    WatchHistoryStore.RATING_LOVE -> Icon(Icons.Default.Favorite, null, tint = Color(0xFFE50914), modifier = Modifier.size(21.dp))
                    WatchHistoryStore.RATING_LIKE -> Icon(Icons.Default.ThumbUp, null, tint = Color(0xFF46D369), modifier = Modifier.size(20.dp))
                    WatchHistoryStore.RATING_DISLIKE -> Icon(Icons.Default.ThumbUp, null, tint = Color(0xFFFF6B6B), modifier = Modifier.size(20.dp).graphicsLayer { rotationZ = 180f })
                    else -> Icon(Icons.Default.ThumbUp, null, tint = Color.White, modifier = Modifier.size(20.dp))
                }
            }
            ActionBtn("Share", false, onShare) { NetflixSharePlaneIcon(Modifier.size(20.dp)) }
            ActionBtn(dlLabel, dlState == DownloadState.COMPLETED, onDownload) { DlStateIcon(dlState, 20.dp) }
        }
        DropdownMenu(showRateMenu, onDismissRate, modifier = Modifier.background(Color(0xFF1A1A22))) {
            DropdownMenuItem(onClick = { onSelectRate(WatchHistoryStore.RATING_DISLIKE) }) { Icon(Icons.Default.ThumbUp, null, tint = Color(0xFFFF6B6B), modifier = Modifier.size(18.dp).graphicsLayer { rotationZ = 180f }); Spacer(Modifier.width(10.dp)); Text("Not for me", color = Color.White, fontSize = 13.5.sp) }
            DropdownMenuItem(onClick = { onSelectRate(WatchHistoryStore.RATING_LIKE) }) { Icon(Icons.Default.ThumbUp, null, tint = Color(0xFF46D369), modifier = Modifier.size(18.dp)); Spacer(Modifier.width(10.dp)); Text("I like this", color = Color.White, fontSize = 13.5.sp) }
            DropdownMenuItem(onClick = { onSelectRate(WatchHistoryStore.RATING_LOVE) }) { Icon(Icons.Default.Favorite, null, tint = Color(0xFFE50914), modifier = Modifier.size(18.dp)); Spacer(Modifier.width(10.dp)); Text("Love this!", color = Color.White, fontSize = 13.5.sp) }
        }
    }
}

@Composable
private fun ActionBtn(label: String, active: Boolean, onClick: () -> Unit, icon: @Composable () -> Unit) {
    var f by remember { mutableStateOf(false) }
    Column(Modifier.graphicsLayer { val s = if (f) 1.08f else 1f; scaleX = s; scaleY = s }.clip(RoundedCornerShape(8.dp)).border(if (f) 1.5.dp else 0.dp, if (f) Color.White else Color.Transparent, RoundedCornerShape(8.dp)).onFocusChanged { f = it.isFocused }.clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        icon(); Spacer(Modifier.height(4.dp)); Text(label, color = if (active) Color.White else Color(0xFFB8B8C2), fontSize = 11.sp, fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun DetailsTabBtn(label: String, sel: Boolean, onClick: () -> Unit) {
    var f by remember { mutableStateOf(false) }
    Column(Modifier.graphicsLayer { val s = if (f) 1.05f else 1f; scaleX = s; scaleY = s }.onFocusChanged { f = it.isFocused }.clickable(onClick = onClick).padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, color = if (sel || f) Color.White else Color(0xFF8C8C98), fontSize = 15.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(5.dp)); Box(Modifier.width(74.dp).height(3.dp).clip(RoundedCornerShape(2.dp)).background(if (sel) Color(0xFFE50914) else Color.Transparent))
    }
}

@Composable
internal fun DetailsEpRow(idx: Int, ep: Episode, fb: String?, dlState: DownloadState, dlPct: Int, onPlay: () -> Unit, onDownload: () -> Unit) {
    var rf by remember { mutableStateOf(false) }; var df by remember { mutableStateOf(false) }
    val num = ep.episode ?: (idx + 1); val name = ep.name?.takeIf { it.isNotBlank() } ?: "Episode $num"
    Row(Modifier.fillMaxWidth().graphicsLayer { val s = if (rf) 1.02f else 1f; scaleX = s; scaleY = s }.clip(RoundedCornerShape(8.dp)).background(if (rf) Color(0x22FFFFFF) else Color.Transparent).border(if (rf) 1.5.dp else 0.dp, if (rf) Color.White else Color.Transparent, RoundedCornerShape(8.dp)).onFocusChanged { rf = it.isFocused }.clickable(onClick = onPlay).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(124.dp).height(70.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xFF1A1A22))) {
            AsyncImage(rememberSizedImageReq(ep.posterUrl?.takeIf { it.isNotBlank() } ?: fb, 124.dp, 70.dp, allowRgb565 = true, crossfadeMs = 100), name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            Box(Modifier.align(Alignment.Center).size(30.dp).clip(CircleShape).background(Color(0xAA000000)).border(1.dp, Color.White, CircleShape), Alignment.Center) { Icon(Icons.Default.PlayArrow, null, tint = Color.White, modifier = Modifier.size(16.dp)) }
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text("$num. $name", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            ep.runTime?.takeIf { it > 0 }?.let { Text("${it}m", color = Color(0xFF9A9AA6), fontSize = 11.5.sp, modifier = Modifier.padding(top = 2.dp)) }
            ep.description?.takeIf { it.isNotBlank() }?.let { Text(it, color = Color(0xFF8C8C98), fontSize = 11.5.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp)) }
        }
        Box(Modifier.size(40.dp).graphicsLayer { val s = if (df) 1.08f else 1f; scaleX = s; scaleY = s }.clip(CircleShape).border(if (df) 1.5.dp else 0.dp, if (df) Color.White else Color.Transparent, CircleShape).onFocusChanged { df = it.isFocused }.clickable(onClick = onDownload), Alignment.Center) {
            if (dlState == DownloadState.DOWNLOADING) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(color = Color(0xFFE50914), strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                if (dlPct > 0) Text("$dlPct%", color = Color.White, fontSize = 8.5.sp, fontWeight = FontWeight.Bold)
            } else DlStateIcon(dlState, 20.dp)
        }
    }
}

@Composable
internal fun DetailsRecRow(row: List<Media>, onOpen: (Int, String, String?) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        row.forEach { m ->
            val (rid, rt, rp) = when (m) { is Media.Movie -> Triple(m.id, m.title, m.posterPath); is Media.Tv -> Triple(m.id, m.name, m.posterPath); else -> Triple(0, "", null) }
            val src = PluginRepository.getCachedItem(rid)?.apiName
            val title = rt.takeIf { PluginRepository.isRealTitle(it, src) }.orEmpty()
            var f by remember { mutableStateOf(false) }
            Box(Modifier.weight(1f).aspectRatio(0.67f).graphicsLayer { val s = if (f) 1.05f else 1f; scaleX = s; scaleY = s }.clip(RoundedCornerShape(6.dp)).background(Color(0xFF1A1A22)).border(if (f) 2.dp else 0.dp, if (f) Color.White else Color.Transparent, RoundedCornerShape(6.dp)).onFocusChanged { f = it.isFocused }.clickable { if (rid != 0) onOpen(rid, title, rp) }) {
                AsyncImage(rememberSizedImageReq(rp, 128.dp, 192.dp, allowRgb565 = true, crossfadeMs = 100), rt, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                if (title.isNotBlank()) Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xE608080D)))).padding(5.dp)) { Text(title, color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            }
        }
        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
    }
}

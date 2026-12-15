package com.netflixclone.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.lagradost.cloudstream3.Episode
import com.netflixclone.data_models.Media
import com.netflixclone.plugins.WatchHistoryStore

@Composable
internal fun DetailsHeroBanner(hero: String?, title: String, showPlay: Boolean, onBack: () -> Unit, onPlay: () -> Unit) {
    Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color(0xFF141418))) {
        AsyncImage(hero, title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x70000000), Color.Transparent, Color.Black))))
        Box(Modifier.align(Alignment.TopStart).padding(12.dp).size(36.dp).clip(CircleShape).background(Color(0xAA101014)).clickable(onClick = onBack), Alignment.Center) {
            Icon(Icons.Default.ArrowBack, null, tint = Color.White, modifier = Modifier.size(20.dp))
        }
        if (showPlay) {
            Box(Modifier.align(Alignment.Center).size(54.dp).clip(CircleShape).background(Color(0xAA000000)).border(1.5.dp, Color.White, CircleShape).clickable(onClick = onPlay), Alignment.Center) {
                Icon(Icons.Default.PlayArrow, null, tint = Color.White, modifier = Modifier.size(30.dp))
            }
        }
    }
}

@Composable
internal fun DetailsPlayButtons(playText: String, progress: Float?, busy: Boolean, onPlay: () -> Unit, onServers: () -> Unit) {
    var playF by remember { mutableStateOf(false) }; var srvF by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(6.dp)).background(Color.White)
            .border(if (playF) 2.5.dp else 0.dp, if (playF) Color(0xFFE50914) else Color.Transparent, RoundedCornerShape(6.dp))
            .onFocusChanged { playF = it.isFocused }.clickable(enabled = !busy, onClick = onPlay),
        Arrangement.Center, Alignment.CenterVertically
    ) {
        Icon(Icons.Default.PlayArrow, null, tint = Color.Black, modifier = Modifier.size(23.dp))
        Text(playText, color = Color.Black, fontSize = 15.sp, fontWeight = FontWeight.Bold)
    }
    if (progress != null && progress > 0f) {
        Box(Modifier.fillMaxWidth().padding(top = 6.dp).height(3.dp).clip(RoundedCornerShape(2.dp)).background(Color(0xFF2E2E38))) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(progress).background(Color(0xFFE50914)))
        }
    }
    Spacer(Modifier.height(8.dp))
    Row(
        Modifier.fillMaxWidth().height(42.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xFF26262E))
            .border(if (srvF) 2.dp else 0.dp, if (srvF) Color.White else Color.Transparent, RoundedCornerShape(6.dp))
            .onFocusChanged { srvF = it.isFocused }.clickable(enabled = !busy, onClick = onServers),
        Arrangement.Center, Alignment.CenterVertically
    ) {
        Icon(Icons.Default.Menu, null, tint = Color.White, modifier = Modifier.size(18.dp))
        Text("  Select Server / Quality", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
internal fun DetailsActionSection(
    inMyList: Boolean, rating: Int, showRateMenu: Boolean,
    onToggleList: () -> Unit, onToggleRateMenu: () -> Unit, onSelectRate: (Int) -> Unit, onShare: () -> Unit, onServers: () -> Unit
) {
    AnimatedVisibility(visible = showRateMenu, enter = fadeIn(), exit = fadeOut()) {
        Box(Modifier.fillMaxWidth().padding(top = 12.dp), Alignment.Center) {
            Row(
                Modifier.shadow(16.dp, RoundedCornerShape(30.dp)).clip(RoundedCornerShape(30.dp))
                    .background(Color(0xFF1F1F28)).border(1.dp, Color(0x3DFFFFFF), RoundedCornerShape(30.dp))
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically
            ) {
                RateOption("Not for me", Icons.Outlined.ThumbUp, rating == WatchHistoryStore.RATING_DISLIKE, flip = true) { onSelectRate(WatchHistoryStore.RATING_DISLIKE) }
                RateOption("I like this", Icons.Default.ThumbUp, rating == WatchHistoryStore.RATING_LIKE) { onSelectRate(WatchHistoryStore.RATING_LIKE) }
                RateOption("Love this!", Icons.Default.Favorite, rating == WatchHistoryStore.RATING_LOVE, Color(0xFFE50914)) { onSelectRate(WatchHistoryStore.RATING_LOVE) }
            }
        }
    }

    Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 4.dp), Arrangement.SpaceAround, Alignment.CenterVertically) {
        ActionIconItem(if (inMyList) Icons.Default.Check else Icons.Default.Add, "My List", if (inMyList) Color(0xFF46D369) else Color.White, onClick = onToggleList)
        val rateIcon = when { showRateMenu -> Icons.Default.Close; rating == WatchHistoryStore.RATING_LOVE -> Icons.Default.Favorite; rating == WatchHistoryStore.RATING_LIKE -> Icons.Default.ThumbUp; else -> Icons.Outlined.ThumbUp }
        val rateLbl = when { showRateMenu -> "Close"; rating == WatchHistoryStore.RATING_LOVE -> "Loved"; rating == WatchHistoryStore.RATING_LIKE -> "Liked"; rating == WatchHistoryStore.RATING_DISLIKE -> "Not for me"; else -> "Rate" }
        val rateTint = when { !showRateMenu && rating == WatchHistoryStore.RATING_LOVE -> Color(0xFFE50914); !showRateMenu && rating == WatchHistoryStore.RATING_LIKE -> Color(0xFF46D369); else -> Color.White }
        ActionIconItem(rateIcon, rateLbl, rateTint, flip = !showRateMenu && rating == WatchHistoryStore.RATING_DISLIKE, circleBg = showRateMenu, onClick = onToggleRateMenu)
        ActionIconItem(Icons.Default.Share, "Share", Color.White, onClick = onShare)
        ActionIconItem(Icons.Default.Menu, "Servers", Color.White, onClick = onServers)
    }
}

@Composable
private fun RateOption(label: String, icon: ImageVector, sel: Boolean, tintActive: Color = Color(0xFF46D369), flip: Boolean = false, onClick: () -> Unit) {
    var f by remember { mutableStateOf(false) }
    Column(Modifier.clip(RoundedCornerShape(10.dp)).border(if (f) 1.5.dp else 0.dp, if (f) Color.White else Color.Transparent, RoundedCornerShape(10.dp)).onFocusChanged { f = it.isFocused }.clickable(onClick = onClick).padding(horizontal = 6.dp, vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, label, tint = if (sel) tintActive else Color.White, modifier = Modifier.size(22.dp).graphicsLayer { if (flip) rotationZ = 180f })
        Spacer(Modifier.height(4.dp))
        Text(label, color = if (sel) Color.White else Color(0xFFB8B8C2), fontSize = 11.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium)
    }
}

@Composable
private fun ActionIconItem(icon: ImageVector, label: String, tint: Color, flip: Boolean = false, circleBg: Boolean = false, onClick: () -> Unit) {
    var f by remember { mutableStateOf(false) }
    Column(Modifier.clip(RoundedCornerShape(10.dp)).border(if (f) 1.5.dp else 0.dp, if (f) Color.White else Color.Transparent, RoundedCornerShape(10.dp)).onFocusChanged { f = it.isFocused }.clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(34.dp).clip(CircleShape).background(if (circleBg) Color(0xFF2B2B36) else Color.Transparent).border(if (circleBg) 1.dp else 0.dp, if (circleBg) Color(0x55FFFFFF) else Color.Transparent, CircleShape), Alignment.Center) {
            Icon(icon, label, tint = tint, modifier = Modifier.size(22.dp).graphicsLayer { if (flip) rotationZ = 180f })
        }
        Spacer(Modifier.height(3.dp))
        Text(label, color = Color(0xFFB8B8C2), fontSize = 11.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
internal fun DetailsTabBtn(label: String, sel: Boolean, onClick: () -> Unit) {
    var f by remember { mutableStateOf(false) }
    Column(Modifier.clip(RoundedCornerShape(4.dp)).border(if (f) 1.dp else 0.dp, if (f) Color.White else Color.Transparent, RoundedCornerShape(4.dp)).onFocusChanged { f = it.isFocused }.clickable(onClick = onClick).padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.width(68.dp).height(3.5.dp).clip(RoundedCornerShape(2.dp)).background(if (sel) Color(0xFFE50914) else Color.Transparent))
        Spacer(Modifier.height(6.dp))
        Text(label, color = if (sel) Color.White else Color(0xFF8C8C96), fontSize = 14.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
internal fun DetailsEpRow(idx: Int, ep: Episode, fb: String?, onPlay: () -> Unit, onSrv: () -> Unit) {
    val num = ep.episode ?: (idx + 1); val name = ep.name?.ifBlank { null } ?: "Episode $num"
    var f by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).clip(RoundedCornerShape(8.dp)).border(if (f) 1.5.dp else 0.dp, if (f) Color.White else Color.Transparent, RoundedCornerShape(8.dp)).onFocusChanged { f = it.isFocused }.clickable(onClick = onPlay).padding(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(120.dp).height(68.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xFF1A1A22))) {
                AsyncImage(ep.posterUrl ?: fb, name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                Box(Modifier.align(Alignment.Center).size(30.dp).clip(CircleShape).background(Color(0xAA000000)).border(1.dp, Color.White, CircleShape), Alignment.Center) { Icon(Icons.Default.PlayArrow, null, tint = Color.White, modifier = Modifier.size(16.dp)) }
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("$num. $name", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                ep.runTime?.takeIf { it > 0 }?.let { Text("${it}m", color = Color(0xFF9A9AA6), fontSize = 12.sp) }
            }
            Text("HD", color = Color.White, fontSize = 11.sp, modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(Color(0xFF24242E)).clickable(onClick = onSrv).padding(horizontal = 8.dp, vertical = 6.dp))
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

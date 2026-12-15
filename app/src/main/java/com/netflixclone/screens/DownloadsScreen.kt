package com.netflixclone.screens

import android.content.Intent
import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import coil.compose.AsyncImage
import com.netflixclone.data_models.Media
import com.netflixclone.plugins.*

@Composable
fun DownloadsScreen() {
    val act = LocalContext.current as FragmentActivity
    val lifecycle = LocalLifecycleOwner.current
    val pm = remember { PluginManager.getInstance(act) }
    val cfg = LocalConfiguration.current
    val isTv = remember(cfg) { (cfg.uiMode and Configuration.UI_MODE_TYPE_MASK) == Configuration.UI_MODE_TYPE_TELEVISION || cfg.screenWidthDp > cfg.screenHeightDp }
    val density = LocalDensity.current
    val statusTop = remember(isTv, density) {
        if (isTv) 8.dp else {
            val id = act.resources.getIdentifier("status_bar_height", "dimen", "android")
            with(density) { if (id > 0) act.resources.getDimensionPixelSize(id).toDp() else 28.dp }
        }
    }

    val tabTick = TabSignals.myNetflixTick
    var cwList by remember { mutableStateOf<List<SavedMediaEntry>>(emptyList()) }
    var myList by remember { mutableStateOf<List<SavedMediaEntry>>(emptyList()) }
    var quickPicks by remember { mutableStateOf<List<Media>>(emptyList()) }
    var enabledCount by remember { mutableStateOf(0) }
    var activeProv by remember { mutableStateOf<String?>(null) }

    fun refreshAll() {
        PluginRepository.init(act)
        cwList = WatchHistoryStore.getContinueWatching(act)
        myList = WatchHistoryStore.getMyList(act)
        quickPicks = PluginRepository.getPopularCachedItems(14)
        enabledCount = pm.getInstalledPlugins().count { it.enabled }
        activeProv = pm.getSelectedProviderName()
    }

    LaunchedEffect(tabTick) { refreshAll() }
    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) refreshAll() }
        lifecycle.lifecycle.addObserver(obs); onDispose { lifecycle.lifecycle.removeObserver(obs) }
    }

    fun openSaved(e: SavedMediaEntry) {
        PluginRepository.ensureCachedItem(e.mediaId, e.title, e.url, e.apiName, e.posterUrl, e.isSeries)
        PluginDetailsActivity.start(act, e.mediaId, e.title, e.posterUrl)
    }

    fun openMedia(m: Media) {
        val (id, t, p) = when (m) { is Media.Movie -> Triple(m.id, m.title, m.posterPath); is Media.Tv -> Triple(m.id, m.name, m.posterPath); else -> Triple(0, "", null) }
        if (id != 0 && PluginRepository.isPluginMedia(id)) PluginDetailsActivity.start(act, id, t, p) else handleFeedItemClick(act, m)
    }

    val padX = if (isTv) 24.dp else 16.dp

    Column(Modifier.fillMaxSize().background(Color.Black).padding(top = statusTop)) {
        Row(Modifier.fillMaxWidth().height(52.dp).padding(horizontal = padX), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text("My Netflix", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.ExtraBold)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                HeaderCircleBtn(Icons.Filled.Search, "Search") { act.startActivity(Intent(act, SearchActivity::class.java)) }
                HeaderCircleBtn(Icons.Outlined.Settings, "Plugins") { act.startActivity(Intent(act, PluginsActivity::class.java)) }
            }
        }

        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 86.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            item(key = "profile_hdr") {
                Column(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        Modifier.size(72.dp).clip(RoundedCornerShape(10.dp))
                            .background(Brush.linearGradient(listOf(Color(0xFFE50914), Color(0xFF831010))))
                            .border(1.5.dp, Color(0x44FFFFFF), RoundedCornerShape(10.dp)),
                        Alignment.Center
                    ) { Text("N", color = Color.White, fontSize = 36.sp, fontWeight = FontWeight.Black) }
                    Spacer(Modifier.height(8.dp))
                    Text("Nightflix", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text("${activeProv?.takeIf { it.isNotBlank() } ?: "All Sources"}  •  $enabledCount Active Plugins", color = Color(0xFF9A9AA6), fontSize = 12.5.sp, modifier = Modifier.padding(top = 2.dp))
                }
            }

            item(key = "menu_rows") {
                Column(Modifier.fillMaxWidth().padding(horizontal = padX), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ProfileMenuRow(Icons.Filled.Add, Color(0xFFE50914), "Plugins & Sources", "$enabledCount enabled  •  Active: ${activeProv ?: "Default"}") {
                        act.startActivity(Intent(act, PluginsActivity::class.java))
                    }
                    ProfileMenuRow(Icons.Filled.Search, Color(0xFF0071EB), "Search All Catalogs", "Movies, TV shows & anime across installed plugins") {
                        act.startActivity(Intent(act, SearchActivity::class.java))
                    }
                }
            }

            item(key = "cw_section") {
                Column(Modifier.fillMaxWidth()) {
                    Text("Continue Watching", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = padX, vertical = 6.dp))
                    if (cwList.isEmpty()) EmptyHintCard(padX, "Movies & episodes you start watching will appear here with auto-resume.")
                    else LazyRow(contentPadding = PaddingValues(horizontal = padX), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(cwList, key = { "my_cw_${it.mediaId}" }) { item ->
                            ProfileCwCard(item, { openSaved(item) }) { WatchHistoryStore.removeContinueWatching(act, item.mediaId); refreshAll() }
                        }
                    }
                }
            }

            item(key = "ml_section") {
                Column(Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = padX, vertical = 6.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                        Text("My List", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        if (myList.isNotEmpty()) Text("${myList.size} saved", color = Color(0xFF9A9AA6), fontSize = 12.5.sp)
                    }
                    if (myList.isEmpty()) EmptyHintCard(padX, "Tap + My List on any movie or series to bookmark it here.")
                    else LazyRow(contentPadding = PaddingValues(horizontal = padX), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(myList, key = { "my_ml_${it.mediaId}" }) { item -> ProfilePosterCard(item.title, item.posterUrl, item.apiName) { openSaved(item) } }
                    }
                }
            }

            if (quickPicks.isNotEmpty()) {
                item(key = "picks_section") {
                    Column(Modifier.fillMaxWidth()) {
                        Text("Picks For You", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = padX, vertical = 6.dp))
                        LazyRow(contentPadding = PaddingValues(horizontal = padX), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(quickPicks, key = { "qp_${if (it is Media.Movie) it.id else if (it is Media.Tv) it.id else 0}" }) { m ->
                                val (title, poster) = when (m) { is Media.Movie -> m.title to m.posterPath; is Media.Tv -> m.name to m.posterPath; else -> "" to null }
                                ProfilePosterCard(title, poster, null) { openMedia(m) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileMenuRow(icon: ImageVector, badgeBg: Color, title: String, subtitle: String, onClick: () -> Unit) {
    var foc by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().graphicsLayer { val s = if (foc) 1.02f else 1f; scaleX = s; scaleY = s }
            .clip(RoundedCornerShape(10.dp)).background(Color(0xFF14141B))
            .border(if (foc) 2.dp else 1.dp, if (foc) Color.White else Color(0x22FFFFFF), RoundedCornerShape(10.dp))
            .onFocusChanged { foc = it.isFocused }.clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(badgeBg), Alignment.Center) { Icon(icon, null, tint = Color.White, modifier = Modifier.size(20.dp)) }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text(subtitle, color = Color(0xFF9A9AA6), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(Icons.Filled.KeyboardArrowRight, null, tint = Color(0xFFB8B8C2), modifier = Modifier.size(22.dp))
    }
}

@Composable
private fun ProfileCwCard(item: SavedMediaEntry, onOpen: () -> Unit, onRemove: () -> Unit) {
    var foc by remember { mutableStateOf(false) }
    Column(
        Modifier.width(120.dp).graphicsLayer { val s = if (foc) 1.05f else 1f; scaleX = s; scaleY = s }
            .clip(RoundedCornerShape(8.dp)).background(Color(0xFF16161C))
            .border(if (foc) 2.dp else 0.dp, if (foc) Color.White else Color.Transparent, RoundedCornerShape(8.dp))
            .onFocusChanged { foc = it.isFocused }.clickable(onClick = onOpen)
    ) {
        Box(Modifier.fillMaxWidth().height(152.dp).background(Color(0xFF1F1F27))) {
            AsyncImage(item.posterUrl, item.title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x44000000), Color.Transparent, Color(0xBB000000)))))
            Box(Modifier.align(Alignment.Center).size(40.dp).clip(CircleShape).background(Color(0xB3000000)).border(1.5.dp, Color.White, CircleShape), Alignment.Center) { Icon(Icons.Filled.PlayArrow, "Resume", tint = Color.White, modifier = Modifier.size(22.dp)) }
            Box(Modifier.align(Alignment.TopEnd).padding(5.dp).size(22.dp).clip(CircleShape).background(Color(0xAA000000)).clickable(onClick = onRemove), Alignment.Center) { Icon(Icons.Filled.Close, "Remove", tint = Color.White, modifier = Modifier.size(13.dp)) }
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.5.dp).background(Color(0x55FFFFFF))) { Box(Modifier.fillMaxHeight().fillMaxWidth(item.progress.coerceIn(0.04f, 1f)).background(Color(0xFFE50914))) }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 7.dp, vertical = 6.dp)) {
            Text(item.episodeLabel?.takeIf { it.isNotBlank() } ?: item.title, color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val left = if (item.durationMs > item.positionMs) "${((item.durationMs - item.positionMs) / 60_000L).coerceAtLeast(1L)}m left" else WatchHistoryStore.formatTime(item.positionMs)
            Text(left, color = Color(0xFF9A9AA6), fontSize = 10.sp, maxLines = 1)
        }
    }
}

@Composable
private fun ProfilePosterCard(title: String, posterUrl: String?, badge: String?, onClick: () -> Unit) {
    var foc by remember { mutableStateOf(false) }
    Box(
        Modifier.width(108.dp).height(158.dp).graphicsLayer { val s = if (foc) 1.06f else 1f; scaleX = s; scaleY = s }
            .clip(RoundedCornerShape(6.dp)).background(Color(0xFF1A1A22))
            .border(if (foc) 2.dp else 0.dp, if (foc) Color.White else Color.Transparent, RoundedCornerShape(6.dp))
            .onFocusChanged { foc = it.isFocused }.clickable(onClick = onClick)
    ) {
        AsyncImage(posterUrl, title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        if (!badge.isNullOrBlank()) Text(badge, color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold, maxLines = 1, modifier = Modifier.align(Alignment.TopStart).padding(4.dp).clip(RoundedCornerShape(4.dp)).background(Color(0xBB000000)).padding(horizontal = 5.dp, vertical = 2.dp))
    }
}

@Composable
private fun EmptyHintCard(padX: Dp, msg: String) {
    Box(Modifier.fillMaxWidth().padding(horizontal = padX).clip(RoundedCornerShape(8.dp)).background(Color(0xFF121218)).border(1.dp, Color(0x1FFFFFFF), RoundedCornerShape(8.dp)).padding(14.dp)) {
        Text(msg, color = Color(0xFF9A9AA6), fontSize = 12.5.sp, lineHeight = 18.sp)
    }
}

@Composable
private fun HeaderCircleBtn(icon: ImageVector, desc: String, onClick: () -> Unit) {
    var f by remember { mutableStateOf(false) }
    Box(
        Modifier.size(36.dp).graphicsLayer { val s = if (f) 1.08f else 1f; scaleX = s; scaleY = s }
            .clip(CircleShape).background(if (f) Color(0x44FFFFFF) else Color(0xFF181820))
            .border(if (f) 2.dp else 0.dp, if (f) Color.White else Color.Transparent, CircleShape)
            .onFocusChanged { f = it.isFocused }.clickable(onClick = onClick),
        Alignment.Center
    ) { Icon(icon, desc, tint = Color.White, modifier = Modifier.size(20.dp)) }
}

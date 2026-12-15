package com.netflixclone.screens

import android.content.Intent
import android.content.res.Configuration
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.*
import coil.compose.AsyncImage
import com.netflixclone.R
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
    val statusTop = remember(isTv, density) { if (isTv) 8.dp else { val id = act.resources.getIdentifier("status_bar_height", "dimen", "android"); with(density) { if (id > 0) act.resources.getDimensionPixelSize(id).toDp() else 28.dp } } }

    val tabTick = TabSignals.myNetflixTick
    var cwList by remember { mutableStateOf<List<SavedMediaEntry>>(emptyList()) }
    var myList by remember { mutableStateOf<List<SavedMediaEntry>>(emptyList()) }
    var likedList by remember { mutableStateOf<List<SavedMediaEntry>>(emptyList()) }
    var quickPicks by remember { mutableStateOf<List<Media>>(emptyList()) }
    var enabledCount by remember { mutableStateOf(0) }
    var activeProv by remember { mutableStateOf<String?>(null) }

    fun refreshAll() {
        PluginRepository.init(act)
        cwList = WatchHistoryStore.getContinueWatching(act)
        myList = WatchHistoryStore.getMyList(act)
        likedList = WatchHistoryStore.getLikedList(act)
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

    Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF1A141A), Color.Black, Color.Black))).padding(top = statusTop)) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = padX), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(34.dp).clip(RoundedCornerShape(7.dp)).background(Brush.linearGradient(listOf(Color(0xFFE50914), Color(0xFF8B0000)))), Alignment.Center) {
                    Text("N", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Black)
                }
                Column {
                    Text("Nightflix", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                    Text("${activeProv?.takeIf { it.isNotBlank() } ?: "All Sources"}  •  $enabledCount Plugins", color = Color(0xFF9A9AA6), fontSize = 11.sp)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                TopActionBtn(Icons.Filled.Add, "Plugins") { act.startActivity(Intent(act, PluginsActivity::class.java)) }
                TopActionBtn(Icons.Filled.Search, "Search") { act.startActivity(Intent(act, SearchActivity::class.java)) }
                TopActionBtn(Icons.Outlined.Settings, "Manage") { act.startActivity(Intent(act, PluginsActivity::class.java)) }
            }
        }

        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 8.dp, bottom = 116.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            item(key = "cw_section") {
                Column(Modifier.fillMaxWidth()) {
                    SectionHdr(padX, "Continue Watching", if (cwList.isNotEmpty()) "${cwList.size} active" else null)
                    if (cwList.isEmpty()) EmptyHint(padX, "Start any movie or episode to resume right where you left off.")
                    else LazyRow(contentPadding = PaddingValues(horizontal = padX), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(cwList, key = { "my_cw_${it.mediaId}" }) { item ->
                            LandscapeResumeCard(item, { openSaved(item) }) { WatchHistoryStore.removeContinueWatching(act, item.mediaId); refreshAll() }
                        }
                    }
                }
            }

            item(key = "ml_section") {
                Column(Modifier.fillMaxWidth()) {
                    SectionHdr(padX, "My List", if (myList.isNotEmpty()) "${myList.size} saved" else null)
                    if (myList.isEmpty()) EmptyHint(padX, "Tap + My List on any title to save it here.")
                    else LazyRow(contentPadding = PaddingValues(horizontal = padX), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(myList, key = { "my_ml_${it.mediaId}" }) { item ->
                            PosterTile(item.title, item.posterUrl, item.apiName, false) { openSaved(item) }
                        }
                    }
                }
            }

            item(key = "liked_section") {
                Column(Modifier.fillMaxWidth()) {
                    SectionHdr(padX, "TV Shows & Movies You Liked", if (likedList.isNotEmpty()) "${likedList.size}" else null)
                    if (likedList.isEmpty()) EmptyHint(padX, "Tap Rate on any detail screen to like or love your favorites.")
                    else LazyRow(contentPadding = PaddingValues(horizontal = padX), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(likedList, key = { "my_lk_${it.mediaId}" }) { item ->
                            val isLoved = WatchHistoryStore.getRating(act, item.mediaId) == WatchHistoryStore.RATING_LOVE
                            PosterTile(item.title, item.posterUrl, null, isLoved) { openSaved(item) }
                        }
                    }
                }
            }

            if (quickPicks.isNotEmpty()) {
                item(key = "picks_section") {
                    Column(Modifier.fillMaxWidth()) {
                        SectionHdr(padX, "Your Next Watch", null)
                        LazyRow(contentPadding = PaddingValues(horizontal = padX), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(quickPicks, key = { "qp_${if (it is Media.Movie) it.id else if (it is Media.Tv) it.id else 0}" }) { m ->
                                val (t, p) = when (m) { is Media.Movie -> m.title to m.posterPath; is Media.Tv -> m.name to m.posterPath; else -> "" to null }
                                PosterTile(t, p, null, false) { openMedia(m) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHdr(padX: Dp, title: String, trailing: String?) {
    Row(Modifier.fillMaxWidth().padding(horizontal = padX, vertical = 6.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Text(title, color = Color.White, fontSize = 17.5.sp, fontWeight = FontWeight.Bold)
        if (!trailing.isNullOrBlank()) Text(trailing, color = Color(0xFFB8B8C2), fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun LandscapeResumeCard(item: SavedMediaEntry, onOpen: () -> Unit, onRemove: () -> Unit) {
    var foc by remember { mutableStateOf(false) }
    Column(
        Modifier.width(210.dp).graphicsLayer { val s = if (foc) 1.04f else 1f; scaleX = s; scaleY = s }
            .clip(RoundedCornerShape(10.dp)).background(Color(0xFF14141C))
            .border(if (foc) 2.dp else 1.dp, if (foc) Color.White else Color(0x22FFFFFF), RoundedCornerShape(10.dp))
            .onFocusChanged { foc = it.isFocused }.clickable(onClick = onOpen)
    ) {
        Box(Modifier.fillMaxWidth().height(116.dp).background(Color(0xFF1E1E28))) {
            AsyncImage(item.posterUrl, item.title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x33000000), Color.Transparent, Color(0xCC0A0A10)))))
            Row(Modifier.align(Alignment.BottomStart).padding(8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(28.dp).clip(CircleShape).background(Color(0xBB000000)).border(1.2.dp, Color.White, CircleShape), Alignment.Center) {
                    Icon(Icons.Filled.PlayArrow, "Resume", tint = Color.White, modifier = Modifier.size(16.dp))
                }
                val left = if (item.durationMs > item.positionMs) "${((item.durationMs - item.positionMs) / 60_000L).coerceAtLeast(1L)}m left" else WatchHistoryStore.formatTime(item.positionMs)
                Text(left, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
            Box(Modifier.align(Alignment.TopEnd).padding(6.dp).size(24.dp).clip(CircleShape).background(Color(0xAA000000)).clickable(onClick = onRemove), Alignment.Center) {
                Icon(Icons.Filled.Close, "Remove", tint = Color.White, modifier = Modifier.size(13.dp))
            }
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color(0x44FFFFFF))) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(item.progress.coerceIn(0.04f, 1f)).background(Color(0xFFE50914)))
            }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp)) {
            Text("Starts at ${WatchHistoryStore.formatTime(item.positionMs)}", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            val sub = if (!item.episodeLabel.isNullOrBlank()) "${item.title}  |  ${item.episodeLabel}" else item.title
            Text(sub, color = Color(0xFF9A9AA6), fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
        }
    }
}

@Composable
private fun PosterTile(title: String, posterUrl: String?, badge: String?, loved: Boolean, onClick: () -> Unit) {
    var foc by remember { mutableStateOf(false) }
    Box(
        Modifier.width(108.dp).height(158.dp).graphicsLayer { val s = if (foc) 1.06f else 1f; scaleX = s; scaleY = s }
            .clip(RoundedCornerShape(8.dp)).background(Color(0xFF1A1A22))
            .border(if (foc) 2.dp else 0.dp, if (foc) Color.White else Color.Transparent, RoundedCornerShape(8.dp))
            .onFocusChanged { foc = it.isFocused }.clickable(onClick = onClick)
    ) {
        AsyncImage(posterUrl, title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        Image(painterResource(R.drawable.ic_netflix_short_logo), null, Modifier.align(Alignment.TopStart).padding(6.dp).size(16.dp))
        if (loved) {
            Box(Modifier.align(Alignment.TopEnd).padding(5.dp).size(22.dp).clip(CircleShape).background(Color(0xCCE50914)), Alignment.Center) {
                Icon(Icons.Filled.Favorite, null, tint = Color.White, modifier = Modifier.size(12.dp))
            }
        } else if (!badge.isNullOrBlank()) {
            Text(badge, color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold, maxLines = 1, modifier = Modifier.align(Alignment.TopEnd).padding(5.dp).clip(RoundedCornerShape(4.dp)).background(Color(0xAA000000)).padding(horizontal = 5.dp, vertical = 2.dp))
        }
    }
}

@Composable
private fun EmptyHint(padX: Dp, msg: String) {
    Box(Modifier.fillMaxWidth().padding(horizontal = padX).clip(RoundedCornerShape(10.dp)).background(Color(0xFF121218)).border(1.dp, Color(0x1EFFFFFF), RoundedCornerShape(10.dp)).padding(14.dp)) {
        Text(msg, color = Color(0xFF9A9AA6), fontSize = 12.5.sp, lineHeight = 18.sp)
    }
}

@Composable
private fun TopActionBtn(icon: ImageVector, desc: String, onClick: () -> Unit) {
    var f by remember { mutableStateOf(false) }
    Box(Modifier.size(36.dp).graphicsLayer { val s = if (f) 1.08f else 1f; scaleX = s; scaleY = s }.clip(CircleShape).background(if (f) Color(0x38FFFFFF) else Color.Transparent).border(if (f) 1.8.dp else 0.dp, if (f) Color.White else Color.Transparent, CircleShape).onFocusChanged { f = it.isFocused }.clickable(onClick = onClick), Alignment.Center) {
        Icon(icon, desc, tint = Color.White, modifier = Modifier.size(22.dp))
    }
}

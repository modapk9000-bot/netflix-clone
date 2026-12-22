package com.netflixclone.screens

import android.content.Intent
import androidx.activity.compose.BackHandler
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
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.*
import coil.compose.AsyncImage
import com.netflixclone.data_models.Media
import com.netflixclone.plugins.*

@Composable
fun DownloadsScreen() {
    val act = LocalContext.current as FragmentActivity
    val lifecycle = LocalLifecycleOwner.current
    val cfg = LocalConfiguration.current
    val isTv = remember(cfg) { (cfg.uiMode and Configuration.UI_MODE_TYPE_MASK) == Configuration.UI_MODE_TYPE_TELEVISION || cfg.screenWidthDp > cfg.screenHeightDp }
    val density = LocalDensity.current
    val statusTop = remember(isTv, density) { if (isTv) 8.dp else { val id = act.resources.getIdentifier("status_bar_height", "dimen", "android"); with(density) { if (id > 0) act.resources.getDimensionPixelSize(id).toDp() else 28.dp } } }

    val activeProfile = ProfileStore.activeProfile
    val histVer = WatchHistoryStore.version
    val tabTick = TabSignals.myNetflixTick
    val listState = rememberLazyListState()
    var cwList by remember { mutableStateOf<List<SavedMediaEntry>>(emptyList()) }
    var myList by remember { mutableStateOf<List<SavedMediaEntry>>(emptyList()) }
    var likedList by remember { mutableStateOf<List<SavedMediaEntry>>(emptyList()) }
    var quickPicks by remember { mutableStateOf<List<Media>>(emptyList()) }
    var seeAllTitle by remember { mutableStateOf<String?>(null) }
    var seeAllItems by remember { mutableStateOf<List<SavedMediaEntry>>(emptyList()) }

    fun refreshAll() {
        PluginRepository.init(act); cwList = WatchHistoryStore.getContinueWatching(act)
        myList = WatchHistoryStore.getMyList(act); likedList = WatchHistoryStore.getLikedList(act)
        quickPicks = PluginRepository.getPopularCachedItems(14)
    }

    LaunchedEffect(tabTick, activeProfile.id, histVer) { refreshAll() }
    LaunchedEffect(activeProfile.id, cwList.firstOrNull()?.mediaId, cwList.firstOrNull()?.updatedAt) { if (cwList.isNotEmpty()) listState.animateScrollToItem(0) }
    BackHandler(enabled = seeAllTitle != null) { seeAllTitle = null }
    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) refreshAll() }
        lifecycle.lifecycle.addObserver(obs); onDispose { lifecycle.lifecycle.removeObserver(obs) }
    }

    fun openSaved(e: SavedMediaEntry) { PluginRepository.ensureCachedItem(e.mediaId, e.title, e.url, e.apiName, e.posterUrl, e.isSeries); PluginDetailsActivity.start(act, e.mediaId, e.title, e.posterUrl) }
    fun shareItem(title: String) { act.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, "Watch $title on Netflix") }, "Share")) }
    fun openMedia(m: Media) {
        val (id, t, p) = when (m) { is Media.Movie -> Triple(m.id, m.title, m.posterPath); is Media.Tv -> Triple(m.id, m.name, m.posterPath); else -> Triple(0, "", null) }
        if (id != 0 && PluginRepository.isPluginMedia(id)) PluginDetailsActivity.start(act, id, t, p) else handleFeedItemClick(act, m)
    }

    val padX = if (isTv) 24.dp else 16.dp

    Box(Modifier.fillMaxSize().background(Color.Black).padding(top = statusTop)) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = padX), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                var profF by remember { mutableStateOf(false) }
                Row(Modifier.clip(RoundedCornerShape(8.dp)).border(if (profF) 1.5.dp else 0.dp, if (profF) Color.White else Color.Transparent, RoundedCornerShape(8.dp)).onFocusChanged { profF = it.isFocused }.clickable { TabSignals.openOverlay("profile") }.padding(4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ProfileAvatarBox(activeProfile, 32.dp)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(activeProfile.name, color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                        Icon(Icons.Filled.KeyboardArrowDown, "Switch Profile", tint = Color.White, modifier = Modifier.size(20.dp))
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                    ProfileIconBtn({ TabSignals.openCast(act) }) { NetflixCastIcon(Modifier.size(21.dp)) }
                    ProfileIconBtn({ TabSignals.openOverlay("downloads") }) { NetflixDownloadIcon(Modifier.size(20.dp)) }
                    ProfileIconBtn({ TabSignals.openOverlay("notifications") }) { NetflixBellIcon(Modifier.size(20.dp)) }
                    ProfileIconBtn({ TabSignals.openOverlay("settings") }) { Icon(Icons.Filled.Menu, "Settings", tint = Color.White, modifier = Modifier.size(22.dp)) }
                }
            }

            LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 6.dp, bottom = 116.dp), verticalArrangement = Arrangement.spacedBy(22.dp)) {
                if (cwList.isNotEmpty()) item(key = "cw_section") {
                    Column(Modifier.fillMaxWidth()) {
                        SectionHdr(padX, "Continue Watching", "See All") { seeAllTitle = "Continue Watching"; seeAllItems = cwList }
                        LazyRow(contentPadding = PaddingValues(horizontal = padX), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(cwList, key = { "my_cw_${it.mediaId}" }) { item -> LandscapeResumeCard(item, { openSaved(item) }, { shareItem(item.title) }) { WatchHistoryStore.removeContinueWatching(act, item.mediaId); refreshAll() } }
                        }
                    }
                }
                if (myList.isNotEmpty() || cwList.isEmpty()) item(key = "ml_section") {
                    Column(Modifier.fillMaxWidth()) {
                        SectionHdr(padX, "My List", if (myList.isNotEmpty()) "See All" else null) { seeAllTitle = "My List"; seeAllItems = myList }
                        if (myList.isEmpty()) Text("Tap + My List on any show or movie to keep track of it here.", color = Color(0xFF8C8C98), fontSize = 13.sp, modifier = Modifier.padding(horizontal = padX, vertical = 4.dp))
                        else LazyRow(contentPadding = PaddingValues(horizontal = padX), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(myList, key = { "my_ml_${it.mediaId}" }) { item -> PosterTile(item.title, item.posterUrl, false) { openSaved(item) } }
                        }
                    }
                }
                if (likedList.isNotEmpty()) item(key = "liked_section") {
                    Column(Modifier.fillMaxWidth()) {
                        SectionHdr(padX, "TV Shows & Movies You Liked", "See All") { seeAllTitle = "Liked Shows & Movies"; seeAllItems = likedList }
                        LazyRow(contentPadding = PaddingValues(horizontal = padX), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(likedList, key = { "my_lk_${it.mediaId}" }) { item -> PosterTile(item.title, item.posterUrl, WatchHistoryStore.getRating(act, item.mediaId) == WatchHistoryStore.RATING_LOVE) { openSaved(item) } }
                        }
                    }
                }
                if (quickPicks.isNotEmpty()) item(key = "picks_section") {
                    Column(Modifier.fillMaxWidth()) {
                        SectionHdr(padX, "Your Next Watch", null) {}
                        LazyRow(contentPadding = PaddingValues(horizontal = padX), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(quickPicks, key = { "qp_${if (it is Media.Movie) it.id else if (it is Media.Tv) it.id else 0}" }) { m ->
                                val (t, p) = when (m) { is Media.Movie -> m.title to m.posterPath; is Media.Tv -> m.name to m.posterPath; else -> "" to null }
                                PosterTile(t, p, false) { openMedia(m) }
                            }
                        }
                    }
                }
            }
        }

        if (seeAllTitle != null) {
            val cols = if (isTv) 5 else 3
            Column(Modifier.fillMaxSize().background(Color.Black)) {
                Row(Modifier.fillMaxWidth().height(54.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(38.dp).clip(CircleShape).clickable { seeAllTitle = null }, Alignment.Center) { Icon(Icons.Filled.ArrowBack, "Back", tint = Color.White, modifier = Modifier.size(22.dp)) }
                    Spacer(Modifier.width(10.dp)); Text(seeAllTitle.orEmpty(), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                }
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = padX, end = padX, top = 8.dp, bottom = 116.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(seeAllItems.chunked(cols)) { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { e -> Box(Modifier.weight(1f).aspectRatio(0.67f).clip(RoundedCornerShape(6.dp)).background(Color(0xFF1A1A22)).clickable { seeAllTitle = null; openSaved(e) }) { AsyncImage(rememberSizedImageReq(e.posterUrl, 132.dp, 197.dp), e.title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } }
                            repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHdr(padX: Dp, title: String, trailing: String?, onTrailing: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = padX, vertical = 6.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Text(title, color = Color.White, fontSize = 17.5.sp, fontWeight = FontWeight.Bold)
        if (!trailing.isNullOrBlank()) Row(Modifier.clip(RoundedCornerShape(6.dp)).clickable(onClick = onTrailing).padding(horizontal = 4.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(trailing, color = Color(0xFFD0D0DA), fontSize = 13.sp, fontWeight = FontWeight.Medium); Icon(Icons.Filled.KeyboardArrowRight, null, tint = Color(0xFFD0D0DA), modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun LandscapeResumeCard(item: SavedMediaEntry, onOpen: () -> Unit, onShare: () -> Unit, onRemove: () -> Unit) {
    var foc by remember { mutableStateOf(false) }
    val backdrop = PluginRepository.toBackdropUrl(item.posterUrl) ?: item.posterUrl
    Column(Modifier.width(216.dp).graphicsLayer { val s = if (foc) 1.04f else 1f; scaleX = s; scaleY = s }.clip(RoundedCornerShape(10.dp)).background(Color(0xFF14141B)).border(if (foc) 2.dp else 0.5.dp, if (foc) Color.White else Color(0x20FFFFFF), RoundedCornerShape(10.dp)).onFocusChanged { foc = it.isFocused }.clickable(onClick = onOpen)) {
        Box(Modifier.fillMaxWidth().height(118.dp).background(Color(0xFF1C1C26))) {
            AsyncImage(rememberSizedImageReq(backdrop, 216.dp, 118.dp), item.title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x28000000), Color.Transparent, Color(0xCC0A0A10)))))
            Row(Modifier.align(Alignment.BottomStart).padding(8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(28.dp).clip(CircleShape).background(Color(0xBB000000)).border(1.2.dp, Color.White, CircleShape), Alignment.Center) { Icon(Icons.Filled.PlayArrow, "Resume", tint = Color.White, modifier = Modifier.size(16.dp)) }
                val left = if (item.durationMs > item.positionMs) "${((item.durationMs - item.positionMs) / 60_000L).coerceAtLeast(1L)}m left" else WatchHistoryStore.formatTime(item.positionMs)
                Text(left, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
            Box(Modifier.align(Alignment.BottomEnd).padding(8.dp).size(26.dp).clip(CircleShape).clickable(onClick = onShare), Alignment.Center) { NetflixSharePlaneIcon(Modifier.size(17.dp)) }
            Box(Modifier.align(Alignment.TopEnd).padding(6.dp).size(24.dp).clip(CircleShape).background(Color(0xAA000000)).clickable(onClick = onRemove), Alignment.Center) { Icon(Icons.Filled.Close, "Remove", tint = Color.White, modifier = Modifier.size(13.dp)) }
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color(0x44FFFFFF))) { Box(Modifier.fillMaxHeight().fillMaxWidth(item.progress.coerceIn(0.04f, 1f)).background(Color(0xFFE50914))) }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp)) {
            Text("Starts at ${WatchHistoryStore.formatTime(item.positionMs)}", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            Text(if (!item.episodeLabel.isNullOrBlank()) "${item.title}  |  ${item.episodeLabel}" else item.title, color = Color(0xFF9A9AA6), fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
        }
    }
}

@Composable
private fun PosterTile(title: String, posterUrl: String?, loved: Boolean, onClick: () -> Unit) {
    var foc by remember { mutableStateOf(false) }
    Box(Modifier.width(108.dp).height(158.dp).graphicsLayer { val s = if (foc) 1.06f else 1f; scaleX = s; scaleY = s }.clip(RoundedCornerShape(6.dp)).background(Color(0xFF1A1A22)).border(if (foc) 2.dp else 0.dp, if (foc) Color.White else Color.Transparent, RoundedCornerShape(6.dp)).onFocusChanged { foc = it.isFocused }.clickable(onClick = onClick), Alignment.Center) {
        if (title.isNotBlank()) Text(title, color = Color(0xFF7C7C88), fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(8.dp))
        AsyncImage(rememberSizedImageReq(posterUrl, 108.dp, 158.dp), title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        if (loved) Box(Modifier.align(Alignment.TopEnd).padding(5.dp).size(22.dp).clip(CircleShape).background(Color(0xCCE50914)), Alignment.Center) { Icon(Icons.Filled.Favorite, null, tint = Color.White, modifier = Modifier.size(12.dp)) }
    }
}

@Composable
private fun ProfileIconBtn(onClick: () -> Unit, content: @Composable () -> Unit) {
    var f by remember { mutableStateOf(false) }
    Box(Modifier.size(36.dp).graphicsLayer { val s = if (f) 1.08f else 1f; scaleX = s; scaleY = s }.clip(CircleShape).background(if (f) Color(0x36FFFFFF) else Color.Transparent).border(if (f) 1.6.dp else 0.dp, if (f) Color.White else Color.Transparent, CircleShape).onFocusChanged { f = it.isFocused }.clickable(onClick = onClick), Alignment.Center) { content() }
}

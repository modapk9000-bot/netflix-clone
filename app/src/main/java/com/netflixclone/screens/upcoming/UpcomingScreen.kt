package com.netflixclone.screens.upcoming

import android.content.Intent
import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.ExperimentalMaterialApi
import androidx.compose.material.pullrefresh.PullRefreshIndicator
import androidx.compose.material.pullrefresh.pullRefresh
import androidx.compose.material.pullrefresh.rememberPullRefreshState
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import coil.compose.AsyncImage
import com.netflixclone.data.FeedItem
import com.netflixclone.data_models.Media
import com.netflixclone.plugins.*
import com.netflixclone.plugins.rememberSizedImageReq
import com.netflixclone.screens.*
import kotlinx.coroutines.launch

private data class HotTab(val id: String, val label: String)

private val HOT_TABS = listOf(
    HotTab("watching", "Everyone's Watching"),
    HotTab("top_movies", "Top 10 Movies"),
    HotTab("top_tv", "Top 10 Shows"),
    HotTab("trending", "Trending Now")
)

private val TV_HINTS = listOf("series", "show", "tv", "drama", "korean", "anime", "special", "season", "original", "sitcom", "bingeworthy")
private val MOV_HINTS = listOf("movie", "film", "bollywood", "hollywood", "blockbuster", "cinema")

@OptIn(ExperimentalMaterialApi::class)
@Composable
fun UpcomingScreen() {
    val act = LocalContext.current as FragmentActivity
    val lifecycle = LocalLifecycleOwner.current
    val cfg = LocalConfiguration.current
    val isTv = remember(cfg) { (cfg.uiMode and Configuration.UI_MODE_TYPE_MASK) == Configuration.UI_MODE_TYPE_TELEVISION || cfg.screenWidthDp > cfg.screenHeightDp }
    val density = LocalDensity.current
    val statusTop = remember(isTv, density) { if (isTv) 8.dp else { val id = act.resources.getIdentifier("status_bar_height", "dimen", "android"); with(density) { if (id > 0) act.resources.getDimensionPixelSize(id).toDp() else 28.dp } } }

    val pm = remember { PluginManager.getInstance(act) }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val tabTick = TabSignals.newHotTick
    val histVer = WatchHistoryStore.version
    val profileId = ProfileStore.activeProfile.id
    val metaVer = PluginRepository.metaVersion

    var activeTab by remember { mutableStateOf("watching") }
    var rows by remember { mutableStateOf<List<FeedItem.HorizontalList>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var refreshing by remember { mutableStateOf(false) }
    var listVer by remember(histVer, profileId) { mutableStateOf(histVer) }

    fun loadCatalog(force: Boolean = false) {
        val prov = pm.getSelectedProviderName()
        if (rows.isEmpty() || force) loading = true
        errorMsg = null
        scope.launch {
            val data = PluginRepository.fetchHomeRows(act, prov, forceRefresh = force)
            val lists = data.filterIsInstance<FeedItem.HorizontalList>()
            if (lists.isNotEmpty()) rows = lists
            else if (rows.isEmpty()) errorMsg = PluginRepository.lastPluginError ?: "No titles available for this source."
            loading = false; refreshing = false
        }
    }

    LaunchedEffect(tabTick, profileId) { listState.scrollToItem(0); loadCatalog(force = false) }
    LaunchedEffect(activeTab) { listState.scrollToItem(0) }
    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) { listVer = WatchHistoryStore.version; if (rows.isEmpty()) loadCatalog(false) } }
        lifecycle.lifecycle.addObserver(obs); onDispose { lifecycle.lifecycle.removeObserver(obs) }
    }

    val pullState = rememberPullRefreshState(refreshing, { refreshing = true; loadCatalog(force = true) })
    val isTop10 = activeTab == "top_movies" || activeTab == "top_tv"
    val items = remember(rows, activeTab, metaVer) {
        if (rows.isEmpty()) emptyList()
        else when (activeTab) {
            "top_movies" -> {
                val movs = rows.flatMap { r -> r.data.map { r.title to it } }.filter { (_, m) ->
                    val id = mediaId(m); val q = if (id != 0) PluginRepository.getQuickMeta(act, id) else null
                    m is Media.Movie && q?.isSeries != true
                }.distinctBy { mediaId(it.second) }.take(10)
                movs.ifEmpty { rows.flatMap { r -> r.data.map { r.title to it } }.distinctBy { mediaId(it.second) }.take(10) }
            }
            "top_tv" -> {
                val shows = rows.flatMap { r -> r.data.map { r.title to it } }.filter { (rt, m) ->
                    val id = mediaId(m); val q = if (id != 0) PluginRepository.getQuickMeta(act, id) else null
                    val low = rt.lowercase()
                    m is Media.Tv || q?.isSeries == true || (TV_HINTS.any { low.contains(it) } && !MOV_HINTS.any { low.contains(it) })
                }.distinctBy { mediaId(it.second) }.take(10)
                shows.ifEmpty { rows.flatMap { r -> r.data.map { r.title to it } }.distinctBy { mediaId(it.second) }.take(10) }
            }
            "trending" -> {
                val trend = rows.filter { it.title.contains("trend", true) || it.title.contains("popular", true) || it.title.contains("hot", true) || it.title.contains("top", true) }
                val src = trend.ifEmpty { rows }
                src.flatMap { r -> r.data.map { r.title to it } }.distinctBy { mediaId(it.second) }.take(24)
            }
            else -> rows.flatMap { r -> r.data.map { r.title to it } }.distinctBy { mediaId(it.second) }.take(28)
        }
    }

    LaunchedEffect(items, activeTab) {
        if (items.isNotEmpty()) PluginRepository.prefillMissingMeta(act, items.map { mediaId(it.second) })
    }

    val padX = if (isTv) 24.dp else 14.dp
    val cols = if (isTv) 2 else 1

    Box(Modifier.fillMaxSize().background(Color.Black).pullRefresh(pullState, enabled = !isTv).padding(top = statusTop)) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = padX), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text("New & Hot", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                    HotIconBtn({ TabSignals.openCast(act) }) { NetflixCastIcon() }
                    HotIconBtn({ TabSignals.openOverlay("downloads") }) { NetflixDownloadIcon() }
                    HotIconBtn({ act.startActivity(Intent(act, SearchActivity::class.java)) }) { Icon(Icons.Filled.Search, "Search", tint = Color.White, modifier = Modifier.size(22.dp)) }
                }
            }

            LazyRow(contentPadding = PaddingValues(horizontal = padX, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(HOT_TABS, key = { _, t -> t.id }) { _, tab ->
                    val sel = tab.id == activeTab; var f by remember { mutableStateOf(false) }
                    Box(
                        Modifier.height(34.dp).graphicsLayer { val s = if (f) 1.06f else 1f; scaleX = s; scaleY = s }
                            .clip(RoundedCornerShape(50)).background(if (sel) Color.White else Color(0x26FFFFFF))
                            .border(if (f) 2.dp else 0.8.dp, if (f || sel) Color.White else Color(0x42FFFFFF), RoundedCornerShape(50))
                            .onFocusChanged { f = it.isFocused }.clickable { activeTab = tab.id }.padding(horizontal = 14.dp),
                        Alignment.Center
                    ) { Text(tab.label, color = if (sel) Color.Black else Color.White, fontSize = 12.5.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.SemiBold, maxLines = 1) }
                }
            }

            when {
                loading && items.isEmpty() -> Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) { CircularProgressIndicator(color = Color(0xFFE50914), strokeWidth = 2.8.dp) }
                items.isEmpty() -> Box(Modifier.weight(1f).fillMaxWidth().padding(28.dp), Alignment.Center) { Text(errorMsg ?: "No updates right now.", color = Color(0xFF9A9AA8), fontSize = 14.sp) }
                else -> LazyColumn(state = listState, modifier = Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(start = padX, end = padX, top = 8.dp, bottom = 116.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    itemsIndexed(items.chunked(cols), key = { idx, row -> "${activeTab}_${idx}_${mediaId(row.first().second)}" }) { rIdx, row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            row.forEachIndexed { cIdx, (rt, m) ->
                                val (id, rawT, p) = mediaTriple(m)
                                val apiName = PluginRepository.getCachedItem(id)?.apiName
                                val qTitle = PluginRepository.getQuickMeta(act, id)?.title
                                val openTitle = qTitle?.takeIf { PluginRepository.isRealTitle(it, apiName) } ?: rawT.takeIf { PluginRepository.isRealTitle(it, apiName) }.orEmpty()
                                Box(Modifier.weight(1f)) {
                                    NewHotCard(act, m, rt, if (isTop10) rIdx * cols + cIdx + 1 else null, listVer, { handleFeedPlayClick(act, m) }, {
                                        if (id != 0 && PluginRepository.isPluginMedia(id)) PluginDetailsActivity.start(act, id, openTitle, p) else handleFeedItemClick(act, m)
                                    }) { listVer = WatchHistoryStore.version }
                                }
                            }
                            repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
        PullRefreshIndicator(refreshing, pullState, Modifier.align(Alignment.TopCenter), Color(0xFF16161E), Color(0xFFE50914))
    }
}

@Composable
private fun NewHotCard(act: FragmentActivity, media: Media, rowLabel: String, rank: Int?, listVer: Int, onPlay: () -> Unit, onOpen: () -> Unit, onToggle: () -> Unit) {
    val (id, rawTitle, rawPoster) = mediaTriple(media)
    val cached = remember(id) { PluginRepository.getCachedItem(id) }
    val metaVer = PluginRepository.metaVersion
    val quick = remember(id, metaVer) { if (id != 0) PluginRepository.getQuickMeta(act, id) else null }
    val apiName = cached?.apiName?.takeIf { it.isNotBlank() }
    val realTitle = quick?.title?.takeIf { PluginRepository.isRealTitle(it, apiName) } ?: rawTitle.takeIf { PluginRepository.isRealTitle(it, apiName) }
    val backdrop = quick?.backdropUrl ?: PluginRepository.toBackdropUrl(rawPoster) ?: rawPoster
    val rowLow = rowLabel.lowercase()
    val isSeries = quick?.isSeries ?: (media is Media.Tv || (TV_HINTS.any { rowLow.contains(it) } && !MOV_HINTS.any { rowLow.contains(it) }))
    val inList = remember(id, listVer) { WatchHistoryStore.isInMyList(act, id) }
    var cardF by remember { mutableStateOf(false) }

    Column(
        Modifier.fillMaxWidth().graphicsLayer { val s = if (cardF) 1.02f else 1f; scaleX = s; scaleY = s }
            .clip(RoundedCornerShape(12.dp)).background(Color(0xFF101016))
            .border(if (cardF) 2.dp else 0.7.dp, if (cardF) Color.White else Color(0x28FFFFFF), RoundedCornerShape(12.dp))
            .onFocusChanged { cardF = it.isFocused }.clickable(onClick = onOpen)
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color(0xFF181822))) {
            val thumbReq = rememberSizedImageReq(backdrop, 384.dp, 216.dp, allowRgb565 = true, crossfadeMs = 120)
            AsyncImage(thumbReq, realTitle ?: rowLabel, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = BiasAlignment(0f, -0.35f))
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x22000000), Color.Transparent, Color(0xCC101016)))))
            if (rank != null) {
                Box(Modifier.align(Alignment.TopStart).padding(10.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xFFE50914)).padding(horizontal = 8.dp, vertical = 3.dp)) {
                    Text("TOP $rank", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Black)
                }
            }
        }

        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("N ", color = Color(0xFFE50914), fontSize = 13.sp, fontWeight = FontWeight.Black)
                Text(if (isSeries) "SERIES" else "FILM", color = Color(0xFFB8B8C2), fontSize = 10.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                Text("  •  $rowLabel", color = Color(0xFF9A9AA6), fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (!realTitle.isNullOrBlank()) {
                Text(realTitle, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
            } else {
                Box(Modifier.padding(top = 6.dp).fillMaxWidth(0.55f).height(16.dp).clip(RoundedCornerShape(4.dp)).background(Color(0xFF262632)))
            }
            quick?.tags?.filter { it.length <= 22 }?.take(3)?.takeIf { it.isNotEmpty() }?.let {
                Text(it.joinToString("  •  "), color = Color(0xFFB8B8C2), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                var playF by remember { mutableStateOf(false) }; var listF by remember { mutableStateOf(false) }
                Row(
                    Modifier.weight(1f).height(38.dp).clip(RoundedCornerShape(6.dp)).background(Color.White)
                        .border(if (playF) 2.dp else 0.dp, if (playF) Color(0xFFE50914) else Color.Transparent, RoundedCornerShape(6.dp))
                        .onFocusChanged { playF = it.isFocused }.clickable(onClick = onPlay),
                    Arrangement.Center, Alignment.CenterVertically
                ) { Icon(Icons.Filled.PlayArrow, null, tint = Color.Black, modifier = Modifier.size(20.dp)); Text(" Play", color = Color.Black, fontSize = 13.5.sp, fontWeight = FontWeight.Bold) }
                Row(
                    Modifier.weight(1f).height(38.dp).clip(RoundedCornerShape(6.dp))
                        .background(if (inList) Color(0xFF1F2B22) else Color(0x2EFFFFFF))
                        .border(if (listF) 2.dp else 0.dp, if (listF) Color.White else Color.Transparent, RoundedCornerShape(6.dp))
                        .onFocusChanged { listF = it.isFocused }.clickable {
                            WatchHistoryStore.toggleMyList(act, SavedMediaEntry(id, realTitle ?: rowLabel, cached?.url.orEmpty(), apiName.orEmpty(), quick?.posterUrl ?: rawPoster, isSeries)); onToggle()
                        },
                    Arrangement.Center, Alignment.CenterVertically
                ) { Icon(if (inList) Icons.Filled.Check else Icons.Filled.Add, null, tint = if (inList) Color(0xFF46D369) else Color.White, modifier = Modifier.size(18.dp)); Text(" My List", color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold) }
            }
        }
    }
}

@Composable
private fun HotIconBtn(onClick: () -> Unit, content: @Composable () -> Unit) {
    var f by remember { mutableStateOf(false) }
    Box(Modifier.size(38.dp).graphicsLayer { val s = if (f) 1.08f else 1f; scaleX = s; scaleY = s }.clip(CircleShape).background(if (f) Color(0x36FFFFFF) else Color.Transparent).border(if (f) 1.6.dp else 0.dp, if (f) Color.White else Color.Transparent, CircleShape).onFocusChanged { f = it.isFocused }.clickable(onClick = onClick), Alignment.Center) { content() }
}

private fun mediaId(m: Media) = when (m) { is Media.Movie -> m.id; is Media.Tv -> m.id; is Media.Person -> m.id }
private fun mediaTriple(m: Media) = when (m) { is Media.Movie -> Triple(m.id, m.title, m.posterPath); is Media.Tv -> Triple(m.id, m.name, m.posterPath); is Media.Person -> Triple(m.id, m.name, null) }

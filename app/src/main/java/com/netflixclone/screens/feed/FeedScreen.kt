package com.netflixclone.screens.feed

import android.content.Intent
import android.content.res.Configuration
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.*
import androidx.lifecycle.viewmodel.compose.viewModel
import com.netflixclone.R
import com.netflixclone.data.FeedItem
import com.netflixclone.data.FeedViewModel
import com.netflixclone.data_models.Media
import com.netflixclone.plugins.*
import com.netflixclone.screens.*
import kotlinx.coroutines.launch

object Tab { const val TV_SHOWS = "Shows"; const val MOVIES = "Movies"; const val CATEGORIES = "Categories" }

private val TV_KEYS = listOf("series", "show", "tv", "drama", "k-drama", "korean", "anime", "special", "season", "web", "serial", "sitcom", "laughs", "supernatural", "epic worlds", "bingeworthy", "stories", "original")
private val MOV_KEYS = listOf("movie", "film", "cinema", "bollywood", "hollywood", "tollywood", "kollywood", "blockbuster", "release", "hits")

@Composable
fun FeedScreen(feedViewModel: FeedViewModel = viewModel()) {
    val feedList = feedViewModel.feedList.value
    val isLoading = feedViewModel.isLoadingPluginFeed.value
    val errorMsg = feedViewModel.pluginErrorMessage.value
    val cfg = LocalConfiguration.current
    val isTv = remember(cfg) { (cfg.uiMode and Configuration.UI_MODE_TYPE_MASK) == Configuration.UI_MODE_TYPE_TELEVISION || cfg.screenWidthDp > cfg.screenHeightDp }

    val act = LocalContext.current as FragmentActivity
    val lifecycle = LocalLifecycleOwner.current
    val pm = remember { PluginManager.getInstance(act) }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val statusTop = remember(isTv, density) { if (isTv) 0.dp else { val id = act.resources.getIdentifier("status_bar_height", "dimen", "android"); with(density) { if (id > 0) act.resources.getDimensionPixelSize(id).toDp() else 28.dp } } }
    val topOffsetPx = remember(statusTop, density) { with(density) { (statusTop + 60.dp).toPx() } }

    var providers by remember { mutableStateOf(pm.getInstalledPlugins().filter { it.enabled }.map { it.name }) }
    var selectedProv by remember { mutableStateOf(pm.getSelectedProviderName()) }
    var filter by remember { mutableStateOf<String?>(null) }
    var showCats by remember { mutableStateOf(false) }
    var cwList by remember { mutableStateOf(WatchHistoryStore.getContinueWatching(act)) }
    var myList by remember { mutableStateOf(WatchHistoryStore.getMyList(act)) }
    var loadedSig by remember { mutableStateOf<String?>(null) }
    var ambientColor by remember { mutableStateOf(Color(0xFF28283B)) }

    val raw = feedList.data.orEmpty()
    val hasPlugin = remember(raw) { raw.any { val m = if (it is FeedItem.Header) it.data else (it as? FeedItem.HorizontalList)?.data?.firstOrNull(); val id = when (m) { is Media.Movie -> m.id; is Media.Tv -> m.id; else -> 0 }; id != 0 && PluginRepository.isPluginMedia(id) } }
    val latestHasPlugin by rememberUpdatedState(hasPlugin)
    val latestLoading by rememberUpdatedState(isLoading)

    val refreshLib = remember(act) { { cwList = WatchHistoryStore.getContinueWatching(act); myList = WatchHistoryStore.getMyList(act) } }
    val openMedia = remember(act) { { m: Media -> val (id, t, p) = when (m) { is Media.Movie -> Triple(m.id, m.title, m.posterPath); is Media.Tv -> Triple(m.id, m.name, m.posterPath); else -> Triple(0, "", null) }; if (id != 0 && PluginRepository.isPluginMedia(id)) PluginDetailsActivity.start(act, id, t, p) else handleFeedItemClick(act, m) } }
    val openSaved = remember(act) { { e: SavedMediaEntry -> PluginRepository.ensureCachedItem(e.mediaId, e.title, e.url, e.apiName, e.posterUrl, e.isSeries); PluginDetailsActivity.start(act, e.mediaId, e.title, e.posterUrl) } }
    val playHero = remember(act) { { m: Media -> handleFeedPlayClick(act, m) } }

    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) {
                PluginRepository.init(act); refreshLib()
                val newProvs = pm.getInstalledPlugins().filter { it.enabled }.map { it.name }
                val newProv = pm.getSelectedProviderName()
                providers = newProvs; selectedProv = newProv
                val sig = "${newProv.orEmpty()}|${newProvs.joinToString(",")}"
                if (loadedSig != sig || (newProvs.isNotEmpty() && !latestHasPlugin && !latestLoading)) { loadedSig = sig; feedViewModel.fetchData(newProv) }
            }
        }
        lifecycle.lifecycle.addObserver(obs); onDispose { lifecycle.lifecycle.removeObserver(obs) }
    }

    val waiting = providers.isNotEmpty() && isLoading && !hasPlugin
    val items = remember(raw, filter, waiting) {
        if (waiting) emptyList() else if (filter == null) raw else {
            val wantTv = filter == Tab.TV_SHOWS; val all = raw.filterIsInstance<FeedItem.HorizontalList>()
            val strict = all.filter { r -> val t = r.title.lowercase(); val tvR = TV_KEYS.any { t.contains(it) }; val movR = MOV_KEYS.any { t.contains(it) }; if (wantTv) (tvR && !movR) || r.data.any { it is Media.Tv } else movR && !tvR }
            val rows = if (strict.isNotEmpty()) strict else all.filter { r -> val t = r.title.lowercase(); if (wantTv) !MOV_KEYS.any { t.contains(it) } else !TV_KEYS.any { t.contains(it) } }
            if (rows.isEmpty()) raw else buildList { rows.first().data.firstOrNull()?.let { add(FeedItem.Header(it)) }; addAll(rows) }
        }
    }

    val hero = remember(items) { items.filterIsInstance<FeedItem.Header>().firstOrNull() }
    val rows = remember(items) { items.filterIsInstance<FeedItem.HorizontalList>() }
    val showCw = !waiting && filter == null && cwList.isNotEmpty()
    val showMl = !waiting && filter == null && myList.isNotEmpty()
    val needSpacer = !waiting && hero == null && (showCw || showMl || rows.isNotEmpty())
    val offset = (if (hero != null || needSpacer) 1 else 0) + (if (showCw) 1 else 0) + (if (showMl) 1 else 0)
    val cats = remember(rows, offset) { rows.mapIndexedNotNull { i, it -> if (it.title.isNotBlank()) (i + offset) to it.title else null } }

    val listState = rememberLazyListState()
    LaunchedEffect(selectedProv, filter) { listState.scrollToItem(0) }
    val playFocus = remember { FocusRequester() }
    val padX = if (isTv) 24.dp else 0.dp

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        LazyColumn(state = listState, contentPadding = PaddingValues(start = padX, end = padX, bottom = 112.dp)) {
            if (hero != null) item(key = "${selectedProv ?: "d"}_${filter ?: "a"}_h", contentType = 1) { FeedHeader(hero.data, playFocus, playHero, openMedia, refreshLib) { ambientColor = it } }
            else if (needSpacer) item(key = "top_sp", contentType = 0) { Spacer(Modifier.height(statusTop + 108.dp)) }
            if (showCw) item(key = "cw_row", contentType = 2) { ContinueWatchingRow(cwList, openSaved) { WatchHistoryStore.removeContinueWatching(act, it.mediaId); refreshLib() } }
            if (showMl) item(key = "ml_row", contentType = 3) { MyListRow(myList, openSaved) }
            itemsIndexed(rows, key = { i, _ -> "${selectedProv ?: "d"}_${filter ?: "a"}_r_$i" }, contentType = { _, _ -> 4 }) { _, row -> FeedHorizontalList(row.title, row.data, row.isLarge, openMedia) }
        }

        FeedTopBar(listState, statusTop, isTv, selectedProv, filter, showCats, ambientColor, playFocus, { act.startActivity(Intent(act, PluginsActivity::class.java)) }, { act.startActivity(Intent(act, SearchActivity::class.java)) }, { f -> filter = f; scope.launch { listState.scrollToItem(0) } }, { showCats = true }, { TabSignals.openTab(1) })

        Box(Modifier.fillMaxSize().navigationBarsPadding().padding(bottom = 78.dp)) {
            PluginFeedOverlay(act, isTv, isLoading, errorMsg, providers, selectedProv) { chosen ->
                filter = null; PluginRepository.clearCrashState(act); pm.setSelectedProviderName(chosen)
                selectedProv = chosen; loadedSig = "$chosen|${providers.joinToString(",")}"; feedViewModel.fetchData(chosen)
            }
        }

        if (showCats) {
            Box(Modifier.fillMaxSize().background(Color(0xF506060A)).clickable { showCats = false }) {
                LazyColumn(Modifier.fillMaxSize().padding(top = statusTop + 56.dp, bottom = 112.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(22.dp)) {
                    item { Text("Home", color = if (filter == null) Color.White else Color(0xFFB0B0BA), fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { filter = null; showCats = false; scope.launch { listState.animateScrollToItem(0) } }) }
                    itemsIndexed(cats) { _, (rowIdx, rowTitle) -> Text(rowTitle, color = Color(0xFFD6D6DE), fontSize = 18.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 24.dp).clickable { showCats = false; scope.launch { listState.scrollToItem(rowIdx); if (rowIdx > 0) listState.animateScrollBy(-topOffsetPx) } }) }
                }
                Box(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 26.dp).size(52.dp).clip(CircleShape).background(Color.White).clickable { showCats = false }, Alignment.Center) { Icon(Icons.Filled.Close, "Close", tint = Color.Black, modifier = Modifier.size(26.dp)) }
            }
        }
    }
}

@Composable
private fun FeedTopBar(listState: LazyListState, statusTop: Dp, isTv: Boolean, selectedProv: String?, filter: String?, showCats: Boolean, ambientColor: Color, playFocus: FocusRequester, onPlugins: () -> Unit, onSearch: () -> Unit, onFilter: (String?) -> Unit, onOpenCats: () -> Unit, onNewHot: () -> Unit) {
    val scrolled by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 36 } }
    val barBg by animateColorAsState(if (scrolled) Color(ambientColor.red * 0.35f, ambientColor.green * 0.35f, ambientColor.blue * 0.35f, 0.94f) else Color.Transparent, tween(350))
    var plugF by remember { mutableStateOf(false) }; var searchF by remember { mutableStateOf(false) }
    fun toPlay(e: KeyEvent) = e.type == KeyEventType.KeyDown && e.key == Key.DirectionDown && runCatching { playFocus.requestFocus() }.isSuccess

    Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(if (scrolled) listOf(barBg, barBg) else listOf(Color(0x55000000), Color.Transparent))).padding(top = statusTop)) {
        Row(Modifier.fillMaxWidth().height(52.dp).padding(horizontal = if (isTv) 24.dp else 18.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Image(painterResource(R.drawable.ic_netflix_short_logo), "Nightflix", Modifier.size(26.dp))
                Text(selectedProv?.takeIf { it.isNotBlank() } ?: "Home", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.height(34.dp).graphicsLayer { val s = if (plugF) 1.06f else 1f; scaleX = s; scaleY = s }.clip(RoundedCornerShape(10.dp)).background(if (plugF) Color(0x45FFFFFF) else Color(0x26FFFFFF)).border(if (plugF) 1.8.dp else 0.dp, if (plugF) Color.White else Color.Transparent, RoundedCornerShape(10.dp)).onPreviewKeyEvent(::toPlay).onFocusChanged { plugF = it.isFocused }.clickable(onClick = onPlugins).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(Icons.Filled.Add, "Plugins", Modifier.size(16.dp), tint = Color.White); Text("Plugins", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                }
                Box(Modifier.size(38.dp).graphicsLayer { val s = if (searchF) 1.08f else 1f; scaleX = s; scaleY = s }.clip(CircleShape).background(if (searchF) Color(0x38FFFFFF) else Color.Transparent).border(if (searchF) 1.8.dp else 0.dp, if (searchF) Color.White else Color.Transparent, CircleShape).onPreviewKeyEvent(::toPlay).onFocusChanged { searchF = it.isFocused }.clickable(onClick = onSearch), Alignment.Center) {
                    Icon(Icons.Filled.Search, "Search", Modifier.size(24.dp), tint = Color.White)
                }
            }
        }
        AnimatedVisibility(visible = !scrolled || isTv, enter = fadeIn(), exit = fadeOut()) {
            LazyRow(Modifier.fillMaxWidth(), contentPadding = PaddingValues(start = if (isTv) 24.dp else 18.dp, end = 18.dp, top = 4.dp, bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (filter != null) item("clr") { Box(Modifier.size(36.dp).clip(RoundedCornerShape(11.dp)).background(Color(0x30FFFFFF)).clickable { onFilter(null) }, Alignment.Center) { Icon(Icons.Filled.Close, "Clear", tint = Color.White, modifier = Modifier.size(18.dp)) } }
                if (filter == null || filter == Tab.TV_SHOWS) item("tv") { GlassChip(Tab.TV_SHOWS, filter == Tab.TV_SHOWS, false, ::toPlay) { onFilter(if (filter == Tab.TV_SHOWS) null else Tab.TV_SHOWS) } }
                if (filter == null || filter == Tab.MOVIES) item("mv") { GlassChip(Tab.MOVIES, filter == Tab.MOVIES, false, ::toPlay) { onFilter(if (filter == Tab.MOVIES) null else Tab.MOVIES) } }
                item("cat") { GlassChip(Tab.CATEGORIES, showCats, true, ::toPlay, onOpenCats) }
                if (filter == null) item("nh") { GlassChip("New & Hot", false, false, ::toPlay, onNewHot) }
            }
        }
    }
}

@Composable
private fun GlassChip(label: String, sel: Boolean, chevron: Boolean, onDown: (KeyEvent) -> Boolean, onClick: () -> Unit) {
    var f by remember { mutableStateOf(false) }
    Row(Modifier.height(36.dp).graphicsLayer { val s = if (f) 1.06f else 1f; scaleX = s; scaleY = s }.clip(RoundedCornerShape(11.dp)).background(if (sel) Color.White else Color(0x2EFFFFFF)).border(if (f) 2.dp else 0.6.dp, if (f) Color.White else Color(0x26FFFFFF), RoundedCornerShape(11.dp)).onPreviewKeyEvent(onDown).onFocusChanged { f = it.isFocused }.clickable(onClick = onClick).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(label, color = if (sel) Color.Black else Color.White, fontSize = 13.5.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.SemiBold)
        if (chevron) Icon(Icons.Filled.KeyboardArrowDown, null, tint = if (sel) Color.Black else Color.White, modifier = Modifier.size(16.dp))
    }
}

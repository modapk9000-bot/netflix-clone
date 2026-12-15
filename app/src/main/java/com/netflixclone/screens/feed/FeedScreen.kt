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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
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
    val topOffPx = remember(statusTop, density) { with(density) { (statusTop + 60.dp).toPx() } }

    var providers by remember { mutableStateOf(pm.getInstalledPlugins().filter { it.enabled }.map { it.name }) }
    var selProv by remember { mutableStateOf(pm.getSelectedProviderName()) }
    var filter by remember { mutableStateOf<String?>(null) }
    var showCats by remember { mutableStateOf(false) }
    var cwList by remember { mutableStateOf(WatchHistoryStore.getContinueWatching(act)) }
    var myList by remember { mutableStateOf(WatchHistoryStore.getMyList(act)) }
    var loadedSig by remember { mutableStateOf<String?>(null) }
    var ambient by remember { mutableStateOf(Color(0xFF28283B)) }

    val raw = feedList.data.orEmpty()
    val hasPlugin = remember(raw) { raw.any { val m = if (it is FeedItem.Header) it.data else (it as? FeedItem.HorizontalList)?.data?.firstOrNull(); val id = when (m) { is Media.Movie -> m.id; is Media.Tv -> m.id; else -> 0 }; id != 0 && PluginRepository.isPluginMedia(id) } }
    val latestHas by rememberUpdatedState(hasPlugin)
    val latestLoad by rememberUpdatedState(isLoading)

    val refreshLib = remember(act) { { cwList = WatchHistoryStore.getContinueWatching(act); myList = WatchHistoryStore.getMyList(act) } }
    val openMedia = remember(act) { { m: Media -> val (id, t, p) = when (m) { is Media.Movie -> Triple(m.id, m.title, m.posterPath); is Media.Tv -> Triple(m.id, m.name, m.posterPath); else -> Triple(0, "", null) }; if (id != 0 && PluginRepository.isPluginMedia(id)) PluginDetailsActivity.start(act, id, t, p) else handleFeedItemClick(act, m) } }
    val openSaved = remember(act) { { e: SavedMediaEntry -> PluginRepository.ensureCachedItem(e.mediaId, e.title, e.url, e.apiName, e.posterUrl, e.isSeries); PluginDetailsActivity.start(act, e.mediaId, e.title, e.posterUrl) } }
    val playHero = remember(act) { { m: Media -> handleFeedPlayClick(act, m) } }

    fun switchProv(chosen: String) {
        filter = null; PluginRepository.clearCrashState(act); pm.setSelectedProviderName(chosen)
        selProv = chosen; loadedSig = "$chosen|${providers.joinToString(",")}"; feedViewModel.fetchData(chosen)
    }

    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) {
                PluginRepository.init(act); refreshLib()
                val np = pm.getInstalledPlugins().filter { it.enabled }.map { it.name }; val cur = pm.getSelectedProviderName()
                providers = np; selProv = cur
                val sig = "${cur.orEmpty()}|${np.joinToString(",")}"
                if (loadedSig != sig || (np.isNotEmpty() && !latestHas && !latestLoad)) { loadedSig = sig; feedViewModel.fetchData(cur) }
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
    val needSp = !waiting && hero == null && (showCw || showMl || rows.isNotEmpty())
    val offset = (if (hero != null || needSp) 1 else 0) + (if (showCw) 1 else 0) + (if (showMl) 1 else 0)
    val cats = remember(rows, offset) { rows.mapIndexedNotNull { i, it -> if (it.title.isNotBlank()) (i + offset) to it.title else null } }

    val listState = rememberLazyListState()
    LaunchedEffect(selProv, filter) { listState.scrollToItem(0) }
    val playFocus = remember { FocusRequester() }
    val padX = if (isTv) 24.dp else 0.dp

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        LazyColumn(state = listState, contentPadding = PaddingValues(start = padX, end = padX, bottom = 112.dp)) {
            if (hero != null) item(key = "${selProv ?: "d"}_${filter ?: "a"}_h", contentType = 1) { FeedHeader(hero.data, playFocus, playHero, openMedia, refreshLib) { ambient = it } }
            else if (needSp) item(key = "top_sp", contentType = 0) { Spacer(Modifier.height(statusTop + 102.dp)) }
            if (showCw) item(key = "cw_row", contentType = 2) { ContinueWatchingRow(cwList, openSaved) { WatchHistoryStore.removeContinueWatching(act, it.mediaId); refreshLib() } }
            if (showMl) item(key = "ml_row", contentType = 3) { MyListRow(myList, openSaved) }
            itemsIndexed(rows, key = { i, _ -> "${selProv ?: "d"}_${filter ?: "a"}_r_$i" }, contentType = { _, _ -> 4 }) { _, row -> FeedHorizontalList(row.title, row.data, row.isLarge, openMedia) }
        }

        FeedTopBar(listState, statusTop, isTv, selProv, providers.size > 1, filter, showCats, ambient, playFocus,
            { if (providers.isNotEmpty()) showProviderPickerDialog(act, providers, selProv, ::switchProv) else act.startActivity(Intent(act, PluginsActivity::class.java)) },
            { act.startActivity(Intent(act, PluginsActivity::class.java)) }, { TabSignals.openTab(3) }, { TabSignals.openTab(1) },
            { f -> filter = f; scope.launch { listState.scrollToItem(0) } }, { showCats = true }
        )

        Box(Modifier.fillMaxSize().navigationBarsPadding().padding(bottom = 78.dp)) { PluginFeedOverlay(act, isTv, isLoading, errorMsg, providers, selProv, ::switchProv) }

        if (showCats) {
            Box(Modifier.fillMaxSize().background(Color(0xF506060A)).clickable { showCats = false }) {
                LazyColumn(Modifier.fillMaxSize().padding(top = statusTop + 56.dp, bottom = 112.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(22.dp)) {
                    item { Text("Home", color = if (filter == null) Color.White else Color(0xFFB0B0BA), fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { filter = null; showCats = false; scope.launch { listState.animateScrollToItem(0) } }) }
                    itemsIndexed(cats) { _, (i, t) -> Text(t, color = Color(0xFFD6D6DE), fontSize = 18.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 24.dp).clickable { showCats = false; scope.launch { listState.scrollToItem(i); if (i > 0) listState.animateScrollBy(-topOffPx) } }) }
                }
                Box(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 26.dp).size(52.dp).clip(CircleShape).background(Color.White).clickable { showCats = false }, Alignment.Center) { Icon(Icons.Filled.Close, "Close", tint = Color.Black, modifier = Modifier.size(26.dp)) }
            }
        }
    }
}

@Composable
private fun FeedTopBar(
    listState: LazyListState, statusTop: Dp, isTv: Boolean, selProv: String?, multiProv: Boolean, filter: String?,
    showCats: Boolean, ambient: Color, playFocus: FocusRequester,
    onSwitch: () -> Unit, onPlugins: () -> Unit, onMyList: () -> Unit, onNewHot: () -> Unit, onFilter: (String?) -> Unit, onCats: () -> Unit
) {
    val scrolled by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 36 } }
    val barBg by animateColorAsState(if (scrolled) Color(ambient.red * 0.32f, ambient.green * 0.32f, ambient.blue * 0.32f, 0.95f) else Color.Transparent, tween(300))
    fun toPlay(e: KeyEvent) = e.type == KeyEventType.KeyDown && e.key == Key.DirectionDown && runCatching { playFocus.requestFocus() }.isSuccess
    val hdr = if (selProv.isNullOrBlank() || selProv.equals("Netflix", true)) "Home" else selProv

    Column(Modifier.fillMaxWidth().background(if (scrolled) barBg else Color.Transparent).padding(top = statusTop)) {
        Row(Modifier.fillMaxWidth().height(50.dp).padding(horizontal = if (isTv) 24.dp else 18.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            var titleF by remember { mutableStateOf(false) }
            Row(Modifier.clip(RoundedCornerShape(8.dp)).border(if (titleF) 1.5.dp else 0.dp, if (titleF) Color.White else Color.Transparent, RoundedCornerShape(8.dp)).onPreviewKeyEvent(::toPlay).onFocusChanged { titleF = it.isFocused }.clickable(onClick = onSwitch).padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Image(painterResource(R.drawable.ic_netflix_short_logo), "Home", Modifier.size(26.dp))
                Text(hdr, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (multiProv) Icon(Icons.Filled.KeyboardArrowDown, "Switch", tint = Color(0xCCFFFFFF), modifier = Modifier.size(19.dp))
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TopIcon(::toPlay, onPlugins) { NetflixCastIcon() }
                TopIcon(::toPlay, onMyList) { NetflixDownloadIcon() }
                TopIcon(::toPlay, onNewHot) { NetflixBellIcon() }
            }
        }
        AnimatedVisibility(visible = !scrolled || isTv, enter = fadeIn(tween(180)), exit = fadeOut(tween(140))) {
            LazyRow(Modifier.fillMaxWidth(), contentPadding = PaddingValues(start = if (isTv) 24.dp else 18.dp, end = 18.dp, top = 2.dp, bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (filter != null) item("clr") { Box(Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(Color(0x28FFFFFF)).clickable { onFilter(null) }, Alignment.Center) { Icon(Icons.Filled.Close, "Clear", tint = Color.White, modifier = Modifier.size(17.dp)) } }
                if (filter == null || filter == Tab.TV_SHOWS) item("tv") { GlassChip(Tab.TV_SHOWS, filter == Tab.TV_SHOWS, false, ::toPlay) { onFilter(if (filter == Tab.TV_SHOWS) null else Tab.TV_SHOWS) } }
                if (filter == null || filter == Tab.MOVIES) item("mv") { GlassChip(Tab.MOVIES, filter == Tab.MOVIES, false, ::toPlay) { onFilter(if (filter == Tab.MOVIES) null else Tab.MOVIES) } }
                if (filter == null) item("nh") { GlassChip("New & Hot", false, false, ::toPlay, onNewHot) }
                if (filter == null) item("ml") { GlassChip("My List", false, false, ::toPlay, onMyList) }
                item("cat") { GlassChip(Tab.CATEGORIES, showCats, true, ::toPlay, onCats) }
            }
        }
    }
}

@Composable
private fun TopIcon(onDown: (KeyEvent) -> Boolean, onClick: () -> Unit, draw: @Composable () -> Unit) {
    var f by remember { mutableStateOf(false) }
    Box(Modifier.size(38.dp).graphicsLayer { val s = if (f) 1.10f else 1f; scaleX = s; scaleY = s }.clip(CircleShape).background(if (f) Color(0x36FFFFFF) else Color.Transparent).border(if (f) 1.6.dp else 0.dp, if (f) Color.White else Color.Transparent, CircleShape).onPreviewKeyEvent(onDown).onFocusChanged { f = it.isFocused }.clickable(onClick = onClick), Alignment.Center) { draw() }
}

@Composable
private fun GlassChip(label: String, sel: Boolean, chevron: Boolean, onDown: (KeyEvent) -> Boolean, onClick: () -> Unit) {
    var f by remember { mutableStateOf(false) }
    Row(Modifier.height(34.dp).graphicsLayer { val s = if (f) 1.06f else 1f; scaleX = s; scaleY = s }.clip(RoundedCornerShape(10.dp)).background(if (sel) Color.White else Color(0x26FFFFFF)).border(if (f) 1.8.dp else 0.5.dp, if (f) Color.White else Color(0x1EFFFFFF), RoundedCornerShape(10.dp)).onPreviewKeyEvent(onDown).onFocusChanged { f = it.isFocused }.clickable(onClick = onClick).padding(horizontal = 13.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(label, color = if (sel) Color.Black else Color.White, fontSize = 13.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.SemiBold)
        if (chevron) Icon(Icons.Filled.KeyboardArrowDown, null, tint = if (sel) Color.Black else Color.White, modifier = Modifier.size(15.dp))
    }
}


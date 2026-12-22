package com.netflixclone.screens.feed

import android.app.AlertDialog
import android.content.Intent
import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.ExperimentalMaterialApi
import androidx.compose.material.pullrefresh.PullRefreshIndicator
import androidx.compose.material.pullrefresh.pullRefresh
import androidx.compose.material.pullrefresh.rememberPullRefreshState
import androidx.compose.material.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import androidx.lifecycle.viewmodel.compose.viewModel
import com.netflixclone.data.FeedItem
import com.netflixclone.data.FeedViewModel
import com.netflixclone.data_models.Media
import com.netflixclone.plugins.*
import com.netflixclone.screens.*
import kotlinx.coroutines.launch

object Tab {
    const val TV_SHOWS = "Shows"
    const val MOVIES = "Movies"
    const val CATEGORIES = "Categories"
}

private val TV_KEYS = listOf("series", "show", "tv", "drama", "k-drama", "korean", "anime", "special", "season", "web", "serial", "sitcom", "original")
private val MOV_KEYS = listOf("movie", "film", "cinema", "bollywood", "hollywood", "tollywood", "kollywood", "blockbuster", "hits")

private fun mediaIdOf(m: Media) = when (m) {
    is Media.Movie -> m.id
    is Media.Tv -> m.id
    is Media.Person -> m.id
}

@OptIn(ExperimentalMaterialApi::class)
@Composable
fun FeedScreen(feedViewModel: FeedViewModel = viewModel()) {
    val feedList = feedViewModel.feedList.value
    val isLoading = feedViewModel.isLoadingPluginFeed.value
    val errorMsg = feedViewModel.pluginErrorMessage.value
    val hasFetched = feedViewModel.hasCompletedFirstFetch.value
    val cfg = LocalConfiguration.current
    val isTv = remember(cfg) {
        (cfg.uiMode and Configuration.UI_MODE_TYPE_MASK) == Configuration.UI_MODE_TYPE_TELEVISION ||
            cfg.screenWidthDp > cfg.screenHeightDp
    }

    val act = LocalContext.current as FragmentActivity
    val lifecycle = LocalLifecycleOwner.current
    val pm = remember { PluginManager.getInstance(act) }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val statusTop = remember(isTv, density) {
        if (isTv) 0.dp else {
            val id = act.resources.getIdentifier("status_bar_height", "dimen", "android")
            with(density) { if (id > 0) act.resources.getDimensionPixelSize(id).toDp() else 28.dp }
        }
    }
    val topOffPx = remember(statusTop, density) { with(density) { (statusTop + 60.dp).toPx() } }

    fun activeProvNames() = pm.getInstalledPlugins().filter { it.enabled && !it.isUtility }.map { it.name }

    var providers by remember { mutableStateOf(activeProvNames()) }
    var selProv by remember { mutableStateOf(pm.getSelectedProviderName()) }
    var bootstrapping by remember { mutableStateOf(providers.isEmpty()) }
    var filter by remember { mutableStateOf<String?>(null) }
    var showCats by remember { mutableStateOf(false) }
    val activeProfileId = ProfileStore.activeProfile.id
    val histVer = WatchHistoryStore.version
    var cwList by remember(activeProfileId, histVer) { mutableStateOf(WatchHistoryStore.getContinueWatching(act)) }
    var myList by remember(activeProfileId, histVer) { mutableStateOf(WatchHistoryStore.getMyList(act)) }
    var pullRefreshing by remember { mutableStateOf(false) }
    var loadedSig by remember { mutableStateOf<String?>(null) }
    var ambient by remember { mutableStateOf(Color(0xFF28283B)) }

    val raw = feedList.data.orEmpty()
    val hasPlugin = remember(raw) {
        raw.any {
            val m = if (it is FeedItem.Header) it.data else (it as? FeedItem.HorizontalList)?.data?.firstOrNull()
            val id = m?.let(::mediaIdOf) ?: 0
            id != 0 && PluginRepository.isPluginMedia(id)
        }
    }
    val latestHas by rememberUpdatedState(hasPlugin)
    val latestLoad by rememberUpdatedState(isLoading)
    val latestErr by rememberUpdatedState(errorMsg)

    val refreshLib = remember(act) {
        { cwList = WatchHistoryStore.getContinueWatching(act); myList = WatchHistoryStore.getMyList(act) }
    }
    val openMedia = remember(act) {
        { m: Media ->
            val (id, t, p) = when (m) {
                is Media.Movie -> Triple(m.id, m.title, m.posterPath)
                is Media.Tv -> Triple(m.id, m.name, m.posterPath)
                else -> Triple(0, "", null)
            }
            if (id != 0 && PluginRepository.isPluginMedia(id)) PluginDetailsActivity.start(act, id, t, p)
            else handleFeedItemClick(act, m)
        }
    }
    val openSaved = remember(act) {
        { e: SavedMediaEntry ->
            PluginRepository.ensureCachedItem(e.mediaId, e.title, e.url, e.apiName, e.posterUrl, e.isSeries)
            PluginDetailsActivity.start(act, e.mediaId, e.title, e.posterUrl)
        }
    }
    val playHero = remember(act) { { m: Media -> handleFeedPlayClick(act, m) } }

    fun loadProv(target: String?, force: Boolean = false) {
        val np = activeProvNames()
        providers = np
        selProv = target
        loadedSig = "${target.orEmpty()}|${np.joinToString(",")}"
        feedViewModel.fetchData(target, forceRefresh = force)
    }

    fun openSourcePicker() {
        if (providers.size <= 1) {
            act.startActivity(Intent(act, PluginsActivity::class.java))
            return
        }
        val opts = providers + "Manage Extensions..."
        AlertDialog.Builder(act, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Switch Home Source")
            .setItems(opts.toTypedArray()) { _, i ->
                if (i < providers.size) {
                    val chosen = providers[i]
                    pm.setSelectedProviderName(chosen)
                    PluginRepository.clearCrashState(act)
                    loadProv(chosen, force = true)
                } else {
                    act.startActivity(Intent(act, PluginsActivity::class.java))
                }
            }.show()
    }

    LaunchedEffect(Unit) {
        PluginRepository.init(act)
        if (providers.isEmpty()) {
            bootstrapping = true
            NetflixBootstrapper.ensureNetflixReady(act)
            val np = activeProvNames()
            val cur = pm.getSelectedProviderName()
            providers = np
            selProv = cur
            if (np.isNotEmpty()) loadProv(cur)
            bootstrapping = false
        } else if (!hasPlugin && !isLoading) {
            loadProv(selProv)
        }
    }

    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) {
                PluginRepository.init(act)
                refreshLib()
                val np = activeProvNames()
                val cur = pm.getSelectedProviderName()
                providers = np
                selProv = cur
                val sig = "${cur.orEmpty()}|${np.joinToString(",")}"
                if (np.isNotEmpty() && (loadedSig != sig || (!latestHas && !latestLoad && latestErr == null))) {
                    loadedSig = sig
                    feedViewModel.fetchData(cur)
                }
            }
        }
        lifecycle.lifecycle.addObserver(obs)
        onDispose { lifecycle.lifecycle.removeObserver(obs) }
    }

    LaunchedEffect(isLoading) { if (!isLoading) pullRefreshing = false }
    val showLoader = bootstrapping || (isLoading && !hasPlugin) || (!hasFetched && !hasPlugin && providers.isNotEmpty())
    val showError = !showLoader && !hasPlugin
    val items = remember(raw, filter, showLoader, showError) {
        if (showLoader || showError) emptyList()
        else if (filter == null) raw
        else {
            val wantTv = filter == Tab.TV_SHOWS
            val all = raw.filterIsInstance<FeedItem.HorizontalList>()
            val strict = all.filter { r ->
                val t = r.title.lowercase()
                val tvR = TV_KEYS.any { t.contains(it) }
                val movR = MOV_KEYS.any { t.contains(it) }
                if (wantTv) (tvR && !movR) || r.data.any { it is Media.Tv } else movR && !tvR
            }
            val matched = strict.ifEmpty {
                all.filter { r ->
                    val t = r.title.lowercase()
                    if (wantTv) !MOV_KEYS.any { t.contains(it) } else !TV_KEYS.any { t.contains(it) }
                }
            }
            if (matched.isEmpty()) raw
            else buildList {
                matched.first().data.firstOrNull()?.let { add(FeedItem.Header(it)) }
                addAll(matched)
            }
        }
    }

    val hero = remember(items) { items.filterIsInstance<FeedItem.Header>().firstOrNull() }
    val rows = remember(items, hero) {
        val rawRows = items.filterIsInstance<FeedItem.HorizontalList>()
        val hid = hero?.data?.let(::mediaIdOf) ?: 0
        if (hid == 0 || rawRows.isEmpty()) rawRows
        else rawRows.mapIndexed { idx, row ->
            if (idx == 0 && row.data.size > 1) row.copy(data = row.data.filterNot { mediaIdOf(it) == hid }) else row
        }
    }
    val showCw = !showLoader && !showError && filter == null && cwList.isNotEmpty()
    val showMl = !showLoader && !showError && filter == null && myList.isNotEmpty()
    val offset = (if (hero != null) 1 else 0) + (if (showCw) 1 else 0) + (if (showMl) 1 else 0)
    val cats = remember(rows, offset) { rows.mapIndexedNotNull { i, it -> if (it.title.isNotBlank()) (i + offset) to it.title else null } }

    val listState = rememberLazyListState()
    LaunchedEffect(selProv, filter) { listState.scrollToItem(0) }
    val playFocus = remember { FocusRequester() }
    val padX = if (isTv) 24.dp else 0.dp
    val pullState = rememberPullRefreshState(refreshing = pullRefreshing, onRefresh = {
        pullRefreshing = true; PluginRepository.clearCrashState(act); refreshLib(); loadProv(selProv, force = true)
    })

    Box(Modifier.fillMaxSize().background(Color.Black).pullRefresh(pullState, enabled = !isTv && !showCats)) {
        when {
            showLoader -> Box(
                Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF1D1014), Color.Black))),
                Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    CircularProgressIndicator(color = Color(0xFFE50914), strokeWidth = 2.8.dp, modifier = Modifier.size(34.dp))
                    Text(
                        if (bootstrapping) "Setting up catalog..." else "Loading ${selProv ?: "Catalog"}...",
                        color = Color(0xFFD0D0DA),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
            showError -> {
                val dlVer = DownloadStore.version
                val dlCount = remember(dlVer) { DownloadStore.getAll(act).size }
                FeedErrorBox(
                    sourceName = selProv ?: "source",
                    errorMsg = errorMsg,
                    isOffline = !PluginRepository.isDeviceOnline(act),
                    downloadCount = dlCount,
                    onOpenDownloads = { TabSignals.openOverlay("downloads") },
                    onRetry = { PluginRepository.clearCrashState(act); loadProv(selProv, force = true) },
                    onSwitch = ::openSourcePicker
                )
            }
            else -> LazyColumn(state = listState, contentPadding = PaddingValues(start = padX, end = padX, bottom = 112.dp)) {
                if (hero != null) item(key = "${selProv ?: "d"}_${filter ?: "a"}_h", contentType = 1) {
                    FeedHeader(hero.data, playFocus, playHero, openMedia, refreshLib) { ambient = it }
                }
                if (showCw) item(key = "cw_row", contentType = 2) {
                    ContinueWatchingRow(cwList, openSaved) { WatchHistoryStore.removeContinueWatching(act, it.mediaId); refreshLib() }
                }
                if (showMl) item(key = "ml_row", contentType = 3) { MyListRow(myList, openSaved) }
                itemsIndexed(rows, key = { i, _ -> "${selProv ?: "d"}_${filter ?: "a"}_r_$i" }, contentType = { _, _ -> 4 }) { _, row ->
                    FeedHorizontalList(row.title, row.data, row.isLarge, openMedia)
                }
            }
        }

        PullRefreshIndicator(pullRefreshing, pullState, Modifier.align(Alignment.TopCenter).padding(top = statusTop + 56.dp), Color(0xFF16161E), Color(0xFFE50914))

        FeedTopBar(
            listState = listState,
            statusTop = statusTop,
            isTv = isTv,
            filter = filter,
            showCats = showCats,
            ambient = ambient,
            playFocus = playFocus,
            onCast = { TabSignals.openCast(act) },
            onDownloads = { TabSignals.openOverlay("downloads") },
            onBell = { TabSignals.openOverlay("notifications") },
            onNewHot = { TabSignals.openTab(1) },
            onFilter = { f -> filter = f; scope.launch { listState.scrollToItem(0) } },
            onCats = { showCats = true }
        )

        if (showCats) {
            Box(Modifier.fillMaxSize().background(Color(0xF506060A)).clickable { showCats = false }) {
                LazyColumn(
                    Modifier.fillMaxSize().padding(top = statusTop + 56.dp, bottom = 112.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(22.dp)
                ) {
                    item {
                        Text(
                            "Home",
                            color = if (filter == null) Color.White else Color(0xFFB0B0BA),
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.clickable {
                                filter = null; showCats = false
                                scope.launch { listState.animateScrollToItem(0) }
                            }
                        )
                    }
                    itemsIndexed(cats) { _, (i, t) ->
                        Text(
                            t,
                            color = Color(0xFFD6D6DE),
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 24.dp).clickable {
                                showCats = false
                                scope.launch { listState.scrollToItem(i); if (i > 0) listState.animateScrollBy(-topOffPx) }
                            }
                        )
                    }
                }
                Box(
                    Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 26.dp)
                        .size(52.dp).clip(CircleShape).background(Color.White).clickable { showCats = false },
                    Alignment.Center
                ) {
                    Icon(Icons.Filled.Close, "Close", tint = Color.Black, modifier = Modifier.size(26.dp))
                }
            }
        }
    }
}


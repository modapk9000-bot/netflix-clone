package com.netflixclone.screens.feed

import android.content.Intent
import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.ripple.rememberRipple
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.viewmodel.compose.viewModel
import com.netflixclone.R
import com.netflixclone.data.FeedItem
import com.netflixclone.data.FeedViewModel
import com.netflixclone.data_models.Media
import com.netflixclone.plugins.*
import com.netflixclone.screens.PluginDetailsActivity
import com.netflixclone.screens.SearchActivity
import kotlinx.coroutines.launch

object Tab {
    const val TV_SHOWS = "TV Shows"
    const val MOVIES = "Movies"
    const val CATEGORIES = "Categories"
}

@Composable
fun FeedScreen(feedViewModel: FeedViewModel = viewModel()) {
    val feedList = feedViewModel.feedList.value
    val isLoading = feedViewModel.isLoadingPluginFeed.value
    val errorMsg = feedViewModel.pluginErrorMessage.value
    val cfg = LocalConfiguration.current
    val isTv = remember(cfg) {
        (cfg.uiMode and Configuration.UI_MODE_TYPE_MASK) == Configuration.UI_MODE_TYPE_TELEVISION ||
            cfg.screenWidthDp > cfg.screenHeightDp
    }

    val act = LocalContext.current as FragmentActivity
    val lifecycle = LocalLifecycleOwner.current
    val pm = remember { PluginManager.getInstance(act) }
    val scope = rememberCoroutineScope()

    var providers by remember { mutableStateOf<List<String>>(emptyList()) }
    var selectedProv by remember { mutableStateOf<String?>(null) }
    var filter by remember { mutableStateOf<String?>(null) }
    var showCats by remember { mutableStateOf(false) }

    fun syncAndFetch() {
        PluginRepository.init(act)
        providers = pm.getInstalledPlugins().filter { it.enabled }.map { it.name }
        val cur = pm.getSelectedProviderName()
        selectedProv = cur
        feedViewModel.fetchData(cur)
    }

    fun openDetails(media: Media) {
        val (id, title, poster) = when (media) {
            is Media.Movie -> Triple(media.id, media.title, media.posterPath)
            is Media.Tv -> Triple(media.id, media.name, media.posterPath)
            else -> Triple(0, "", null)
        }
        if (id != 0 && PluginRepository.isPluginMedia(id)) PluginDetailsActivity.start(act, id, title, poster)
        else handleFeedItemClick(act, media)
    }

    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) syncAndFetch() }
        lifecycle.lifecycle.addObserver(obs)
        onDispose { lifecycle.lifecycle.removeObserver(obs) }
    }

    val rawItems = feedList.data.orEmpty()
    val items = remember(rawItems, filter) {
        if (filter == null) rawItems else {
            val wantTv = filter == Tab.TV_SHOWS
            val rows = rawItems.filterIsInstance<FeedItem.HorizontalList>().mapNotNull { r ->
                val matched = r.data.filter { if (wantTv) it is Media.Tv else it is Media.Movie }
                if (matched.isNotEmpty()) FeedItem.HorizontalList(r.title, matched, r.isLarge) else null
            }
            if (rows.isEmpty()) rawItems else buildList {
                rows.first().data.firstOrNull()?.let { add(FeedItem.Header(it)) }
                addAll(rows)
            }
        }
    }

    val cats = remember(items) {
        items.mapIndexedNotNull { i, it -> if (it is FeedItem.HorizontalList && it.title.isNotBlank()) i to it.title else null }
    }

    val listState = rememberLazyListState()
    val scrolled by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 36 } }
    val topBg by animateColorAsState(if (scrolled) Color(0xEB0A0A0E) else Color.Transparent)
    val playFocus = remember { FocusRequester() }
    var plugFocus by remember { mutableStateOf(false) }
    var searchFocus by remember { mutableStateOf(false) }
    val padX = if (isTv) 24.dp else 0.dp

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        LazyColumn(state = listState, contentPadding = PaddingValues(start = padX, end = padX, bottom = 78.dp)) {
            itemsIndexed(
                items = items,
                key = { i, it -> "${selectedProv ?: "d"}_${filter ?: "a"}_${if (it is FeedItem.Header) "h" else "r"}_$i" },
                contentType = { _, it -> if (it is FeedItem.Header) 1 else 2 }
            ) { _, item ->
                when (item) {
                    is FeedItem.Header -> FeedHeader(item.data, playFocus, { handleFeedPlayClick(act, it) }, { openDetails(it) })
                    is FeedItem.HorizontalList -> FeedHorizontalList(item.title, item.data, item.isLarge) { openDetails(it) }
                }
            }
        }

        Column(
            Modifier.fillMaxWidth().background(
                if (scrolled) Brush.verticalGradient(listOf(topBg, topBg))
                else Brush.verticalGradient(listOf(Color(0xCC000000), Color(0x55000000), Color.Transparent))
            ).padding(horizontal = if (isTv) 24.dp else 14.dp)
        ) {
            Row(Modifier.fillMaxWidth().height(54.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Image(painterResource(R.drawable.ic_netflix_short_logo), "Nightflix", Modifier.size(30.dp))
                    Text(selectedProv?.takeIf { it.isNotBlank() } ?: "For You", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        Modifier.height(34.dp).graphicsLayer { val s = if (plugFocus) 1.06f else 1f; scaleX = s; scaleY = s }
                            .clip(RoundedCornerShape(17.dp))
                            .background(if (plugFocus) Color.White.copy(alpha = 0.28f) else Color(0x9916161C))
                            .border(if (plugFocus) 2.dp else 1.dp, if (plugFocus) Color.White else Color.White.copy(alpha = 0.28f), RoundedCornerShape(17.dp))
                            .onPreviewKeyEvent { e -> if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionDown) runCatching { playFocus.requestFocus() }.isSuccess else false }
                            .onFocusChanged { plugFocus = it.isFocused }
                            .clickable(remember { MutableInteractionSource() }, if (isTv) null else rememberRipple(bounded = true)) { act.startActivity(Intent(act, PluginsActivity::class.java)) }
                            .padding(horizontal = 11.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(Icons.Filled.Add, "Plugins", Modifier.size(16.dp), tint = Color.White)
                        Text("Plugins", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Box(
                        Modifier.size(38.dp).graphicsLayer { val s = if (searchFocus) 1.08f else 1f; scaleX = s; scaleY = s }
                            .clip(CircleShape).background(if (searchFocus) Color.White.copy(alpha = 0.25f) else Color(0x8816161C))
                            .border(if (searchFocus) 2.dp else 0.dp, if (searchFocus) Color.White else Color.Transparent, CircleShape)
                            .onPreviewKeyEvent { e -> if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionDown) runCatching { playFocus.requestFocus() }.isSuccess else false }
                            .onFocusChanged { searchFocus = it.isFocused }
                            .clickable(remember { MutableInteractionSource() }, if (isTv) null else rememberRipple(bounded = true)) { act.startActivity(Intent(act, SearchActivity::class.java)) },
                        contentAlignment = Alignment.Center
                    ) { Icon(Icons.Filled.Search, "Search", Modifier.size(22.dp), tint = Color.White) }
                }
            }

            AnimatedVisibility(visible = !scrolled || isTv, enter = fadeIn(), exit = fadeOut()) {
                Row(Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (filter != null) {
                        Box(Modifier.size(32.dp).clip(CircleShape).background(Color(0x9916161C)).border(1.dp, Color.White.copy(alpha = 0.5f), CircleShape).clickable { filter = null }, contentAlignment = Alignment.Center) {
                            Icon(Icons.Filled.Close, "Clear", tint = Color.White, modifier = Modifier.size(16.dp))
                        }
                    }
                    if (filter == null || filter == Tab.TV_SHOWS) {
                        FilterPill(Tab.TV_SHOWS, filter == Tab.TV_SHOWS, isTv, false, playFocus) { filter = if (filter == Tab.TV_SHOWS) null else Tab.TV_SHOWS }
                    }
                    if (filter == null || filter == Tab.MOVIES) {
                        FilterPill(Tab.MOVIES, filter == Tab.MOVIES, isTv, false, playFocus) { filter = if (filter == Tab.MOVIES) null else Tab.MOVIES }
                    }
                    FilterPill(Tab.CATEGORIES, showCats, isTv, true, playFocus) { showCats = true }
                }
            }
        }

        PluginFeedOverlay(act, isTv, isLoading, errorMsg, providers, selectedProv) { chosen ->
            filter = null
            PluginRepository.clearCrashState(act)
            pm.setSelectedProviderName(chosen)
            selectedProv = chosen
            feedViewModel.fetchData(chosen)
        }

        if (showCats) {
            Box(Modifier.fillMaxSize().background(Color(0xEE08080C)).clickable { showCats = false }) {
                LazyColumn(Modifier.fillMaxSize().padding(top = 64.dp, bottom = 96.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(22.dp)) {
                    item {
                        Text("Home", color = if (filter == null) Color.White else Color(0xFFB0B0BA), fontSize = 20.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.clickable { filter = null; showCats = false; scope.launch { listState.animateScrollToItem(0) } })
                    }
                    itemsIndexed(cats) { _, (rowIdx, rowTitle) ->
                        Text(rowTitle, color = Color(0xFFD6D6DE), fontSize = 18.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 24.dp).clickable { showCats = false; scope.launch { listState.animateScrollToItem(rowIdx) } })
                    }
                }
                Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 28.dp).size(52.dp).clip(CircleShape).background(Color.White).clickable { showCats = false }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Close, "Close", tint = Color.Black, modifier = Modifier.size(26.dp))
                }
            }
        }
    }
}

@Composable
private fun FilterPill(label: String, sel: Boolean, isTv: Boolean, chevron: Boolean, playFocus: FocusRequester, onClick: () -> Unit) {
    var focus by remember { mutableStateOf(false) }
    Row(
        Modifier.height(32.dp).graphicsLayer { val s = if (focus) 1.06f else 1f; scaleX = s; scaleY = s }
            .clip(RoundedCornerShape(16.dp)).background(if (sel) Color.White else Color(0x8814141A))
            .border(if (focus) 2.dp else 1.dp, if (focus || sel) Color.White else Color.White.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
            .onPreviewKeyEvent { e -> if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionDown) runCatching { playFocus.requestFocus() }.isSuccess else false }
            .onFocusChanged { focus = it.isFocused }
            .clickable(remember { MutableInteractionSource() }, if (isTv) null else rememberRipple(bounded = true), onClick = onClick)
            .padding(horizontal = 13.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(label, color = if (sel) Color.Black else Color.White, fontSize = 13.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium)
        if (chevron) Icon(Icons.Filled.KeyboardArrowDown, null, tint = if (sel) Color.Black else Color.White, modifier = Modifier.size(16.dp))
    }
}

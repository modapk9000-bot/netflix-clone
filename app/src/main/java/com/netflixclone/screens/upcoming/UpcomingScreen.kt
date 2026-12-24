package com.netflixclone.screens.upcoming

import android.content.Intent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.ExperimentalMaterialApi
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.pullrefresh.PullRefreshIndicator
import androidx.compose.material.pullrefresh.pullRefresh
import androidx.compose.material.pullrefresh.rememberPullRefreshState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import coil.compose.AsyncImage
import com.netflixclone.R
import com.netflixclone.data.FeedItem
import com.netflixclone.data_models.Media
import com.netflixclone.plugins.*
import com.netflixclone.screens.*
import kotlinx.coroutines.delay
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
    val isTv = rememberIsTv()
    val density = LocalDensity.current
    val statusTop = remember(isTv, density) {
        if (isTv) 8.dp else {
            val id = act.resources.getIdentifier("status_bar_height", "dimen", "android")
            with(density) { if (id > 0) act.resources.getDimensionPixelSize(id).toDp() else 28.dp }
        }
    }

    val pm = remember { PluginManager.getInstance(act) }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val firstTabFocus = remember { FocusRequester() }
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

    LaunchedEffect(tabTick, profileId) {
        listState.scrollToItem(0)
        loadCatalog(force = false)
        if (isTv && TabSignals.activeOverlay == null && TabSignals.activeTab == 1) {
            delay(100L)
            runCatching { firstTabFocus.requestFocus() }
        }
    }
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

    val padX = if (isTv) 26.dp else 16.dp
    val cols = if (isTv) 2 else 1

    Box(
        Modifier.fillMaxSize()
            .background(Brush.verticalGradient(0.0f to Color(0xFF13131C), 0.24f to Color(0xFF07070B), 1.0f to Color.Black))
            .pullRefresh(pullState, enabled = !isTv)
            .padding(top = statusTop)
    ) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().height(56.dp).padding(horizontal = padX),
                Arrangement.SpaceBetween,
                Alignment.CenterVertically
            ) {
                Text(
                    "New & Hot",
                    color = Color.White,
                    fontSize = 23.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.3).sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    HotIconBtn({ TabSignals.openCast(act) }) { NetflixCastIcon() }
                    HotIconBtn({ TabSignals.openOverlay("downloads") }) { NetflixDownloadIcon() }
                    HotIconBtn({ act.startActivity(Intent(act, SearchActivity::class.java)) }) {
                        Icon(Icons.Filled.Search, "Search", tint = Color.White, modifier = Modifier.size(22.dp))
                    }
                }
            }

            LazyRow(
                contentPadding = PaddingValues(horizontal = padX, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(HOT_TABS, key = { _, t -> t.id }) { idx, tab ->
                    HotGlassChip(
                        label = tab.label,
                        selected = tab.id == activeTab,
                        modifier = if (idx == 0) Modifier.focusRequester(firstTabFocus) else Modifier,
                        onClick = { activeTab = tab.id }
                    )
                }
            }

            when {
                loading && items.isEmpty() -> HotSkeletonList(padX = padX, cols = cols, modifier = Modifier.weight(1f).fillMaxWidth())
                items.isEmpty() -> Box(Modifier.weight(1f).fillMaxWidth().padding(28.dp), Alignment.Center) {
                    Text(errorMsg ?: "No updates right now.", color = Color(0xFF9A9AA8), fontSize = 14.sp)
                }
                else -> LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(start = padX, end = padX, top = 8.dp, bottom = 108.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    itemsIndexed(items.chunked(cols), key = { idx, row -> "${activeTab}_${idx}_${mediaId(row.first().second)}" }) { rIdx, row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            row.forEachIndexed { cIdx, (rt, m) ->
                                val (id, rawT, p) = mediaTriple(m)
                                val apiName = PluginRepository.getCachedItem(id)?.apiName
                                val qTitle = PluginRepository.getQuickMeta(act, id)?.title
                                val openTitle = qTitle?.takeIf { PluginRepository.isRealTitle(it, apiName) } ?: rawT.takeIf { PluginRepository.isRealTitle(it, apiName) }.orEmpty()
                                Box(Modifier.weight(1f)) {
                                    NewHotCard(
                                        act = act,
                                        media = m,
                                        rowLabel = rt,
                                        rank = if (isTop10) rIdx * cols + cIdx + 1 else null,
                                        listVer = listVer,
                                        onPlay = { handleFeedPlayClick(act, m) },
                                        onOpen = {
                                            if (id != 0 && PluginRepository.isPluginMedia(id)) PluginDetailsActivity.start(act, id, openTitle, p)
                                            else handleFeedItemClick(act, m)
                                        },
                                        onToggle = { listVer = WatchHistoryStore.version }
                                    )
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
private fun HotGlassChip(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    var f by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val shape = RoundedCornerShape(12.dp)
    val scale by animateFloatAsState(
        targetValue = when {
            pressed -> 0.95f
            f -> 1.06f
            else -> 1f
        },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow)
    )
    val topFill by animateColorAsState(
        targetValue = when {
            selected -> Color.White
            f -> Color(0x4AFFFFFF)
            pressed -> Color(0x3CFFFFFF)
            else -> Color(0x28FFFFFF)
        },
        animationSpec = tween(160)
    )
    val botFill by animateColorAsState(
        targetValue = when {
            selected -> Color(0xFFF2F2F7)
            f -> Color(0x32FFFFFF)
            pressed -> Color(0x2AFFFFFF)
            else -> Color(0x16FFFFFF)
        },
        animationSpec = tween(160)
    )
    val textColor by animateColorAsState(
        targetValue = if (selected) Color.Black else Color.White,
        animationSpec = tween(160)
    )

    Box(
        modifier
            .height(36.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(shape)
            .background(Brush.verticalGradient(listOf(topFill, botFill)))
            .border(
                width = if (f) 2.dp else 0.75.dp,
                brush = if (f || selected) Brush.verticalGradient(listOf(Color.White, Color.White))
                else Brush.verticalGradient(listOf(Color(0x3BFFFFFF), Color(0x12FFFFFF))),
                shape = shape
            )
            .onFocusChanged { f = it.isFocused || it.hasFocus }
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 15.dp),
        Alignment.Center
    ) {
        Text(
            label,
            color = textColor,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

@Composable
private fun NewHotCard(
    act: FragmentActivity,
    media: Media,
    rowLabel: String,
    rank: Int?,
    listVer: Int,
    onPlay: () -> Unit,
    onOpen: () -> Unit,
    onToggle: () -> Unit
) {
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
    var imgLoaded by remember { mutableStateOf(false) }
    val cardShape = RoundedCornerShape(14.dp)
    val cardScale by animateFloatAsState(
        targetValue = if (cardF) 1.02f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow)
    )

    Column(
        Modifier.fillMaxWidth()
            .graphicsLayer { scaleX = cardScale; scaleY = cardScale }
            .shadow(16.dp, cardShape, ambientColor = Color.Black, spotColor = Color.Black)
            .clip(cardShape)
            .background(Color(0xFF111118))
            .border(
                width = if (cardF) 2.2.dp else 0.dp,
                color = if (cardF) Color.White else Color.Transparent,
                shape = cardShape
            )
            .onFocusChanged { cardF = it.isFocused || it.hasFocus }
            .clickable(onClick = onOpen)
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color(0xFF181822))) {
            if (!imgLoaded) HotShimmerBox(Modifier.fillMaxSize())
            val thumbReq = rememberSizedImageReq(backdrop, 384.dp, 216.dp, allowRgb565 = true, crossfadeMs = 220)
            AsyncImage(
                model = thumbReq,
                contentDescription = realTitle ?: rowLabel,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                alignment = BiasAlignment(0f, -0.35f),
                onSuccess = { imgLoaded = true }
            )
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(
                        0.0f to Color(0x1E000000),
                        0.45f to Color.Transparent,
                        0.80f to Color(0x99111118),
                        1.0f to Color(0xFF111118)
                    )
                )
            )
            if (rank != null) {
                Box(
                    Modifier.align(Alignment.TopStart).padding(10.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xFFE50914))
                        .padding(horizontal = 9.dp, vertical = 3.5.dp)
                ) {
                    Text("TOP $rank", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Black, letterSpacing = 0.4.sp)
                }
            }
        }

        Column(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.ic_netflix_short_logo), null, Modifier.size(13.dp))
                Spacer(Modifier.width(5.dp))
                Text(
                    if (isSeries) "SERIES" else "FILM",
                    color = Color(0xFFC8C8D4),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 2.4.sp
                )
                Text(
                    "  •  $rowLabel",
                    color = Color(0xFF9494A4),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (!realTitle.isNullOrBlank()) {
                Text(
                    realTitle,
                    color = Color.White,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = (-0.2).sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 5.dp)
                )
            } else {
                HotShimmerBox(
                    Modifier.padding(top = 7.dp).fillMaxWidth(0.55f).height(17.dp).clip(RoundedCornerShape(5.dp))
                )
            }
            quick?.tags?.filter { it.length <= 22 }?.take(3)?.takeIf { it.isNotEmpty() }?.let {
                Text(
                    it.joinToString("  •  "),
                    color = Color(0xFFB8B8C6),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                var playF by remember { mutableStateOf(false) }
                val playInt = remember { MutableInteractionSource() }
                val playPressed by playInt.collectIsPressedAsState()
                val playScale by animateFloatAsState(
                    if (playPressed) 0.96f else if (playF) 1.04f else 1f,
                    spring(stiffness = Spring.StiffnessMediumLow)
                )
                Row(
                    Modifier.weight(1f).height(40.dp)
                        .graphicsLayer { scaleX = playScale; scaleY = playScale }
                        .clip(RoundedCornerShape(7.dp))
                        .background(Color.White)
                        .border(if (playF) 2.dp else 0.dp, if (playF) Color(0xFFE50914) else Color.Transparent, RoundedCornerShape(7.dp))
                        .onFocusChanged { playF = it.isFocused || it.hasFocus }
                        .clickable(interactionSource = playInt, indication = null, onClick = onPlay),
                    Arrangement.Center,
                    Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.PlayArrow, null, tint = Color.Black, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Play", color = Color.Black, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }

                var listF by remember { mutableStateOf(false) }
                val listInt = remember { MutableInteractionSource() }
                val listPressed by listInt.collectIsPressedAsState()
                val listScale by animateFloatAsState(
                    if (listPressed) 0.96f else if (listF) 1.04f else 1f,
                    spring(stiffness = Spring.StiffnessMediumLow)
                )
                val listBg by animateColorAsState(
                    targetValue = when {
                        listPressed -> Color(0x45FFFFFF)
                        inList -> Color(0x36FFFFFF)
                        else -> Color(0x28FFFFFF)
                    },
                    animationSpec = tween(160)
                )
                Row(
                    Modifier.weight(1f).height(40.dp)
                        .graphicsLayer { scaleX = listScale; scaleY = listScale }
                        .clip(RoundedCornerShape(7.dp))
                        .background(listBg)
                        .border(if (listF) 2.dp else 0.dp, if (listF) Color.White else Color.Transparent, RoundedCornerShape(7.dp))
                        .onFocusChanged { listF = it.isFocused || it.hasFocus }
                        .clickable(interactionSource = listInt, indication = null) {
                            WatchHistoryStore.toggleMyList(
                                act,
                                SavedMediaEntry(id, realTitle ?: rowLabel, cached?.url.orEmpty(), apiName.orEmpty(), quick?.posterUrl ?: rawPoster, isSeries)
                            )
                            onToggle()
                        },
                    Arrangement.Center,
                    Alignment.CenterVertically
                ) {
                    Icon(
                        if (inList) Icons.Filled.Check else Icons.Filled.Add,
                        null,
                        tint = if (inList) Color(0xFF46D369) else Color.White,
                        modifier = Modifier.size(19.dp)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text("My List", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun HotSkeletonList(padX: Dp, cols: Int, modifier: Modifier = Modifier) {
    Column(
        modifier.padding(horizontal = padX, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        repeat(2) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                repeat(cols) {
                    Column(
                        Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(Color(0xFF111118))
                    ) {
                        HotShimmerBox(Modifier.fillMaxWidth().aspectRatio(16f / 9f))
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            HotShimmerBox(Modifier.width(120.dp).height(12.dp).clip(RoundedCornerShape(4.dp)))
                            HotShimmerBox(Modifier.fillMaxWidth(0.68f).height(18.dp).clip(RoundedCornerShape(5.dp)))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 4.dp)) {
                                HotShimmerBox(Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(7.dp)))
                                HotShimmerBox(Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(7.dp)))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HotShimmerBox(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition()
    val shift by transition.animateFloat(
        initialValue = -300f,
        targetValue = 700f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1250, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        )
    )
    val brush = Brush.linearGradient(
        colors = listOf(Color(0xFF15151C), Color(0xFF23232F), Color(0xFF15151C)),
        start = Offset(shift, 0f),
        end = Offset(shift + 280f, 220f)
    )
    Box(modifier.background(brush))
}

@Composable
private fun HotIconBtn(onClick: () -> Unit, content: @Composable () -> Unit) {
    var f by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = when {
            pressed -> 0.90f
            f -> 1.08f
            else -> 1f
        },
        animationSpec = spring(stiffness = Spring.StiffnessMedium)
    )
    Box(
        Modifier.size(38.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(CircleShape)
            .background(if (f || pressed) Color(0x2EFFFFFF) else Color.Transparent)
            .border(if (f) 1.6.dp else 0.dp, if (f) Color.White else Color.Transparent, CircleShape)
            .onFocusChanged { f = it.isFocused || it.hasFocus }
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        Alignment.Center
    ) { content() }
}

private fun mediaId(m: Media) = when (m) { is Media.Movie -> m.id; is Media.Tv -> m.id; is Media.Person -> m.id }
private fun mediaTriple(m: Media) = when (m) { is Media.Movie -> Triple(m.id, m.title, m.posterPath); is Media.Tv -> Triple(m.id, m.name, m.posterPath); is Media.Person -> Triple(m.id, m.name, null) }

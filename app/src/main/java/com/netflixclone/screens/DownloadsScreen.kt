package com.netflixclone.screens

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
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
import kotlinx.coroutines.delay

@Composable
fun DownloadsScreen() {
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

    val activeProfile = ProfileStore.activeProfile
    val histVer = WatchHistoryStore.version
    val tabTick = TabSignals.myNetflixTick
    val listState = rememberLazyListState()
    val profileFocus = remember { FocusRequester() }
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

    LaunchedEffect(tabTick, activeProfile.id, histVer) {
        refreshAll()
        if (isTv && TabSignals.activeOverlay == null && TabSignals.activeTab == 3 && seeAllTitle == null) {
            delay(100L)
            runCatching { profileFocus.requestFocus() }
        }
    }
    LaunchedEffect(activeProfile.id, cwList.firstOrNull()?.mediaId, cwList.firstOrNull()?.updatedAt) {
        if (cwList.isNotEmpty()) listState.animateScrollToItem(0)
    }
    BackHandler(enabled = seeAllTitle != null) { seeAllTitle = null }
    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) refreshAll() }
        lifecycle.lifecycle.addObserver(obs); onDispose { lifecycle.lifecycle.removeObserver(obs) }
    }

    fun openSaved(e: SavedMediaEntry) {
        PluginRepository.ensureCachedItem(e.mediaId, e.title, e.url, e.apiName, e.posterUrl, e.isSeries)
        PluginDetailsActivity.start(act, e.mediaId, e.title, e.posterUrl)
    }
    fun shareItem(title: String) {
        act.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, "Watch $title on Nightflix")
        }, "Share"))
    }
    fun openMedia(m: Media) {
        val (id, t, p) = when (m) {
            is Media.Movie -> Triple(m.id, m.title, m.posterPath)
            is Media.Tv -> Triple(m.id, m.name, m.posterPath)
            else -> Triple(0, "", null)
        }
        if (id != 0 && PluginRepository.isPluginMedia(id)) PluginDetailsActivity.start(act, id, t, p)
        else handleFeedItemClick(act, m)
    }

    val rawTint = remember(activeProfile.id, activeProfile.colorIdx, activeProfile.iconId) {
        val base = ProfileStore.avatarColors(activeProfile).first
        Color(base.red * 0.22f, base.green * 0.22f, base.blue * 0.22f, 1f)
    }
    val topGlow by animateColorAsState(rawTint, tween(500, easing = FastOutSlowInEasing))
    val padX = if (isTv) 26.dp else 16.dp

    Box(
        Modifier.fillMaxSize()
            .background(
                Brush.verticalGradient(
                    0.0f to topGlow,
                    0.26f to Color(0xFF09090E),
                    1.0f to Color.Black
                )
            )
            .padding(top = statusTop)
    ) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().height(58.dp).padding(horizontal = padX),
                Arrangement.SpaceBetween,
                Alignment.CenterVertically
            ) {
                var profF by remember { mutableStateOf(false) }
                val profInt = remember { MutableInteractionSource() }
                val profPressed by profInt.collectIsPressedAsState()
                val profScale by animateFloatAsState(
                    if (profPressed) 0.96f else if (profF) 1.04f else 1f,
                    spring(stiffness = Spring.StiffnessMediumLow)
                )
                Row(
                    Modifier
                        .graphicsLayer { scaleX = profScale; scaleY = profScale }
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (profF || profPressed) Color(0x26FFFFFF) else Color.Transparent)
                        .border(if (profF) 1.8.dp else 0.dp, if (profF) Color.White else Color.Transparent, RoundedCornerShape(10.dp))
                        .focusRequester(profileFocus)
                        .onFocusChanged { profF = it.isFocused || it.hasFocus }
                        .clickable(interactionSource = profInt, indication = null) { TabSignals.openOverlay("profile") }
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ProfileAvatarBox(activeProfile, 32.dp, radiusDp = 6.dp)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            activeProfile.name,
                            color = Color.White,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = (-0.3).sp,
                            maxLines = 1
                        )
                        Spacer(Modifier.width(2.dp))
                        Icon(Icons.Filled.KeyboardArrowDown, "Switch Profile", tint = Color(0xFFD8D8E4), modifier = Modifier.size(20.dp))
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    ProfileIconBtn({ TabSignals.openCast(act) }) { NetflixCastIcon(Modifier.size(21.dp)) }
                    ProfileIconBtn({ TabSignals.openOverlay("downloads") }) { NetflixDownloadIcon(Modifier.size(20.dp)) }
                    ProfileIconBtn({ TabSignals.openOverlay("notifications") }) { NetflixBellIcon(Modifier.size(20.dp)) }
                    ProfileIconBtn({ TabSignals.openOverlay("settings") }) { Icon(Icons.Filled.Menu, "Settings", tint = Color.White, modifier = Modifier.size(22.dp)) }
                }
            }

            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 8.dp, bottom = 108.dp),
                verticalArrangement = Arrangement.spacedBy(22.dp)
            ) {
                if (cwList.isNotEmpty()) item(key = "cw_section") {
                    Column(Modifier.fillMaxWidth()) {
                        SectionHdr(padX, "Continue Watching", "See All") { seeAllTitle = "Continue Watching"; seeAllItems = cwList }
                        LazyRow(contentPadding = PaddingValues(horizontal = padX), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(cwList, key = { "my_cw_${it.mediaId}" }) { item ->
                                LandscapeResumeCard(
                                    item = item,
                                    onOpen = { openSaved(item) },
                                    onShare = { shareItem(item.title) },
                                    onRemove = { WatchHistoryStore.removeContinueWatching(act, item.mediaId); refreshAll() }
                                )
                            }
                        }
                    }
                }
                if (myList.isNotEmpty() || cwList.isEmpty()) item(key = "ml_section") {
                    Column(Modifier.fillMaxWidth()) {
                        SectionHdr(padX, "My List", if (myList.isNotEmpty()) "See All" else null) { seeAllTitle = "My List"; seeAllItems = myList }
                        if (myList.isEmpty()) {
                            Box(
                                Modifier.fillMaxWidth()
                                    .padding(horizontal = padX, vertical = 4.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color(0xFF12121A))
                                    .padding(horizontal = 16.dp, vertical = 16.dp)
                            ) {
                                Text(
                                    "Tap + My List on any show or movie to keep track of it here.",
                                    color = Color(0xFF9C9CAA),
                                    fontSize = 13.5.sp,
                                    lineHeight = 19.sp
                                )
                            }
                        } else {
                            LazyRow(contentPadding = PaddingValues(horizontal = padX), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                                items(myList, key = { "my_ml_${it.mediaId}" }) { item ->
                                    PosterTile(item.title, item.posterUrl, false) { openSaved(item) }
                                }
                            }
                        }
                    }
                }
                if (likedList.isNotEmpty()) item(key = "liked_section") {
                    Column(Modifier.fillMaxWidth()) {
                        SectionHdr(padX, "TV Shows & Movies You Liked", "See All") { seeAllTitle = "Liked Shows & Movies"; seeAllItems = likedList }
                        LazyRow(contentPadding = PaddingValues(horizontal = padX), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                            items(likedList, key = { "my_lk_${it.mediaId}" }) { item ->
                                PosterTile(item.title, item.posterUrl, WatchHistoryStore.getRating(act, item.mediaId) == WatchHistoryStore.RATING_LOVE) { openSaved(item) }
                            }
                        }
                    }
                }
                if (quickPicks.isNotEmpty()) item(key = "picks_section") {
                    Column(Modifier.fillMaxWidth()) {
                        SectionHdr(padX, "Your Next Watch", null) {}
                        LazyRow(contentPadding = PaddingValues(horizontal = padX), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                            items(quickPicks, key = { "qp_${if (it is Media.Movie) it.id else if (it is Media.Tv) it.id else 0}" }) { m ->
                                val (t, p) = when (m) {
                                    is Media.Movie -> m.title to m.posterPath
                                    is Media.Tv -> m.name to m.posterPath
                                    else -> "" to null
                                }
                                PosterTile(t, p, false) { openMedia(m) }
                            }
                        }
                    }
                }
            }
        }

        if (seeAllTitle != null) {
            val cols = if (isTv) 5 else 3
            val backFocus = remember { FocusRequester() }
            LaunchedEffect(seeAllTitle) {
                if (isTv) {
                    delay(80L)
                    runCatching { backFocus.requestFocus() }
                }
            }
            Column(Modifier.fillMaxSize().background(Color.Black)) {
                Row(
                    Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    var bf by remember { mutableStateOf(false) }
                    Box(
                        Modifier.size(38.dp).clip(CircleShape)
                            .background(if (bf) Color(0x30FFFFFF) else Color.Transparent)
                            .border(if (bf) 1.8.dp else 0.dp, if (bf) Color.White else Color.Transparent, CircleShape)
                            .focusRequester(backFocus)
                            .onFocusChanged { bf = it.isFocused || it.hasFocus }
                            .clickable { seeAllTitle = null },
                        Alignment.Center
                    ) { Icon(Icons.Filled.ArrowBack, "Back", tint = Color.White, modifier = Modifier.size(22.dp)) }
                    Spacer(Modifier.width(10.dp))
                    Text(
                        seeAllTitle.orEmpty(),
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.2).sp
                    )
                }
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = padX, end = padX, top = 8.dp, bottom = 108.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(seeAllItems.chunked(cols)) { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                            row.forEach { e ->
                                var tf by remember { mutableStateOf(false) }
                                var loaded by remember { mutableStateOf(false) }
                                val tileShape = RoundedCornerShape(6.dp)
                                Box(
                                    Modifier.weight(1f).aspectRatio(0.67f)
                                        .graphicsLayer { val s = if (tf) 1.05f else 1f; scaleX = s; scaleY = s }
                                        .clip(tileShape)
                                        .background(Color(0xFF16161E))
                                        .border(if (tf) 2.5.dp else 0.dp, if (tf) Color.White else Color.Transparent, tileShape)
                                        .onFocusChanged { tf = it.isFocused || it.hasFocus }
                                        .clickable { seeAllTitle = null; openSaved(e) }
                                ) {
                                    if (!loaded) ProfileShimmerBox(Modifier.fillMaxSize())
                                    AsyncImage(
                                        model = rememberSizedImageReq(e.posterUrl, 132.dp, 197.dp, crossfadeMs = 220),
                                        contentDescription = e.title,
                                        modifier = Modifier.fillMaxSize(),
                                        contentScale = ContentScale.Crop,
                                        onSuccess = { loaded = true }
                                    )
                                }
                            }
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
    Row(
        Modifier.fillMaxWidth().padding(start = padX, end = padX, bottom = 10.dp),
        Arrangement.SpaceBetween,
        Alignment.CenterVertically
    ) {
        Text(
            title,
            color = Color.White,
            fontSize = 18.5.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.2).sp
        )
        if (!trailing.isNullOrBlank()) {
            var tf by remember { mutableStateOf(false) }
            Row(
                Modifier.clip(RoundedCornerShape(8.dp))
                    .background(if (tf) Color(0x28FFFFFF) else Color.Transparent)
                    .border(if (tf) 1.5.dp else 0.dp, if (tf) Color.White else Color.Transparent, RoundedCornerShape(8.dp))
                    .onFocusChanged { tf = it.isFocused || it.hasFocus }
                    .clickable(onClick = onTrailing)
                    .padding(horizontal = 6.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(trailing, color = Color(0xFFD0D0DC), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Icon(Icons.Filled.KeyboardArrowRight, null, tint = Color(0xFFD0D0DC), modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun LandscapeResumeCard(
    item: SavedMediaEntry,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onRemove: () -> Unit
) {
    var foc by remember { mutableStateOf(false) }
    var loaded by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = when {
            pressed -> 0.96f
            foc -> 1.04f
            else -> 1f
        },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow)
    )
    val backdrop = PluginRepository.toBackdropUrl(item.posterUrl) ?: item.posterUrl
    val cardShape = RoundedCornerShape(10.dp)

    Column(
        Modifier
            .padding(vertical = 3.dp)
            .width(224.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .shadow(14.dp, cardShape, ambientColor = Color.Black, spotColor = Color.Black)
            .clip(cardShape)
            .background(Color(0xFF12121A))
            .border(
                width = if (foc) 2.2.dp else 0.dp,
                color = if (foc) Color.White else Color.Transparent,
                shape = cardShape
            )
            .onFocusChanged { foc = it.isFocused || it.hasFocus }
            .clickable(interactionSource = interaction, indication = null, onClick = onOpen)
    ) {
        Box(Modifier.fillMaxWidth().height(124.dp).background(Color(0xFF181822))) {
            if (!loaded) ProfileShimmerBox(Modifier.fillMaxSize())
            AsyncImage(
                model = rememberSizedImageReq(backdrop, 224.dp, 124.dp, crossfadeMs = 220),
                contentDescription = item.title,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                onSuccess = { loaded = true }
            )
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(
                        0.0f to Color(0x28000000),
                        0.45f to Color.Transparent,
                        1.0f to Color(0xD80A0A10)
                    )
                )
            )
            Row(
                Modifier.align(Alignment.BottomStart).padding(9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Box(
                    Modifier.size(30.dp).clip(CircleShape)
                        .background(Color(0xAA08080D))
                        .border(1.3.dp, Color(0xEBFFFFFF), CircleShape),
                    Alignment.Center
                ) {
                    Icon(Icons.Filled.PlayArrow, "Resume", tint = Color.White, modifier = Modifier.size(17.dp))
                }
                val left = if (item.durationMs > item.positionMs) "${((item.durationMs - item.positionMs) / 60_000L).coerceAtLeast(1L)}m left" else WatchHistoryStore.formatTime(item.positionMs)
                Text(left, color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
            }
            Box(
                Modifier.align(Alignment.BottomEnd).padding(8.dp).size(28.dp).clip(CircleShape).clickable(onClick = onShare),
                Alignment.Center
            ) { NetflixSharePlaneIcon(Modifier.size(17.dp)) }
            Box(
                Modifier.align(Alignment.TopEnd).padding(7.dp).size(24.dp).clip(CircleShape)
                    .background(Color(0x99000000)).clickable(onClick = onRemove),
                Alignment.Center
            ) { Icon(Icons.Filled.Close, "Remove", tint = Color.White, modifier = Modifier.size(13.dp)) }
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color(0x3DFFFFFF))) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(item.progress.coerceIn(0.04f, 1f)).background(Color(0xFFE50914)))
            }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 11.dp, vertical = 9.dp)) {
            Text(
                "Starts at ${WatchHistoryStore.formatTime(item.positionMs)}",
                color = Color.White,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
            Text(
                if (!item.episodeLabel.isNullOrBlank()) "${item.title}  •  ${item.episodeLabel}" else item.title,
                color = Color(0xFF9C9CAA),
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp)
            )
        }
    }
}

@Composable
private fun PosterTile(title: String, posterUrl: String?, loved: Boolean, onClick: () -> Unit) {
    var foc by remember { mutableStateOf(false) }
    var loaded by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = when {
            pressed -> 0.96f
            foc -> 1.06f
            else -> 1f
        },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow)
    )
    val shape = RoundedCornerShape(6.dp)

    Box(
        Modifier
            .padding(vertical = 3.dp)
            .width(112.dp)
            .aspectRatio(0.67f)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(shape)
            .background(Color(0xFF16161E))
            .border(if (foc) 2.5.dp else 0.dp, if (foc) Color.White else Color.Transparent, shape)
            .onFocusChanged { foc = it.isFocused || it.hasFocus }
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        Alignment.Center
    ) {
        if (!loaded) ProfileShimmerBox(Modifier.fillMaxSize())
        AsyncImage(
            model = rememberSizedImageReq(posterUrl, 112.dp, 168.dp, crossfadeMs = 220),
            contentDescription = title,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
            onSuccess = { loaded = true }
        )
        if (loved) {
            Box(
                Modifier.align(Alignment.TopEnd).padding(6.dp).size(22.dp)
                    .clip(CircleShape).background(Color(0xDCE50914)),
                Alignment.Center
            ) { Icon(Icons.Filled.Favorite, null, tint = Color.White, modifier = Modifier.size(12.dp)) }
        }
    }
}

@Composable
private fun ProfileShimmerBox(modifier: Modifier = Modifier) {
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
private fun ProfileIconBtn(onClick: () -> Unit, content: @Composable () -> Unit) {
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

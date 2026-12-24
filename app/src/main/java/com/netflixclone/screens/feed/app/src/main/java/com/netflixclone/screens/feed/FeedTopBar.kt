package com.netflixclone.screens.feed

import androidx.compose.animation.*
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netflixclone.R
import com.netflixclone.screens.NetflixBellIcon
import com.netflixclone.screens.NetflixCastIcon
import com.netflixclone.screens.NetflixDownloadIcon
import kotlinx.coroutines.delay

@Composable
internal fun FeedErrorBox(
    sourceName: String,
    errorMsg: String?,
    isOffline: Boolean = false,
    downloadCount: Int = 0,
    onOpenDownloads: () -> Unit = {},
    onRetry: () -> Unit,
    onSwitch: () -> Unit
) {
    val dlLabel = if (downloadCount > 0) "Go to Downloads ($downloadCount)" else "Go to Downloads"
    val primaryFocus = remember { FocusRequester() }
    LaunchedEffect(isOffline) { delay(90L); runCatching { primaryFocus.requestFocus() } }
    Box(
        Modifier.fillMaxSize()
            .background(Brush.verticalGradient(listOf(if (isOffline) Color(0xFF12121A) else Color(0xFF1A1014), Color.Black)))
            .padding(horizontal = 28.dp),
        Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (isOffline) {
                Box(Modifier.size(72.dp).clip(CircleShape).background(Color(0xFF1B1B24)), Alignment.Center) {
                    NetflixDownloadIcon(Modifier.size(32.dp))
                }
                Text("You're offline", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
                Text(
                    if (downloadCount > 0) "No internet connection. Watch your $downloadCount downloaded title${if (downloadCount == 1) "" else "s"} offline."
                    else "Connect to the internet to browse Nightflix, or check your saved downloads.",
                    color = Color(0xFFA0A0AC), fontSize = 13.5.sp, lineHeight = 19.sp, textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(6.dp))
                var dlF by remember { mutableStateOf(false) }
                Box(Modifier.height(44.dp).graphicsLayer { val s = if (dlF) 1.06f else 1f; scaleX = s; scaleY = s }.clip(RoundedCornerShape(8.dp)).background(Color.White).border(if (dlF) 2.5.dp else 0.dp, if (dlF) Color(0xFFE50914) else Color.Transparent, RoundedCornerShape(8.dp)).focusRequester(primaryFocus).onFocusChanged { dlF = it.isFocused || it.hasFocus }.clickable(onClick = onOpenDownloads).padding(horizontal = 24.dp), Alignment.Center) {
                    Text(dlLabel, color = Color.Black, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                }
                Row(
                    Modifier.height(40.dp).clip(RoundedCornerShape(8.dp)).background(Color(0x26FFFFFF)).clickable(onClick = onRetry).padding(horizontal = 18.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Filled.Refresh, null, tint = Color.White, modifier = Modifier.size(17.dp))
                    Text("Try Again", color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                }
            } else {
                Text("Couldn't load $sourceName", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                Text(
                    errorMsg?.take(220) ?: "No titles were returned by this provider. Try again or switch to another source.",
                    color = Color(0xFFA0A0AC), fontSize = 13.sp, lineHeight = 19.sp, textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    var rF by remember { mutableStateOf(false) }
                    Row(
                        Modifier.height(42.dp).graphicsLayer { val s = if (rF) 1.06f else 1f; scaleX = s; scaleY = s }.clip(RoundedCornerShape(8.dp)).background(Color.White).border(if (rF) 2.5.dp else 0.dp, if (rF) Color(0xFFE50914) else Color.Transparent, RoundedCornerShape(8.dp)).focusRequester(primaryFocus).onFocusChanged { rF = it.isFocused || it.hasFocus }.clickable(onClick = onRetry).padding(horizontal = 20.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Filled.Refresh, null, tint = Color.Black, modifier = Modifier.size(18.dp))
                        Text("Retry", color = Color.Black, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                    var sF by remember { mutableStateOf(false) }
                    Box(Modifier.height(42.dp).graphicsLayer { val s = if (sF) 1.06f else 1f; scaleX = s; scaleY = s }.clip(RoundedCornerShape(8.dp)).background(if (sF) Color(0x45FFFFFF) else Color(0x28FFFFFF)).border(if (sF) 2.dp else 0.dp, if (sF) Color.White else Color.Transparent, RoundedCornerShape(8.dp)).onFocusChanged { sF = it.isFocused || it.hasFocus }.clickable(onClick = onSwitch).padding(horizontal = 18.dp), Alignment.Center) {
                        Text("Switch Source", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                if (downloadCount > 0) {
                    Text(dlLabel, color = Color(0xFFD0D0DC), fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp).clip(RoundedCornerShape(8.dp)).clickable(onClick = onOpenDownloads).padding(horizontal = 14.dp, vertical = 8.dp))
                }
            }
        }
    }
}

@Composable
internal fun FeedTopBar(
    listState: LazyListState,
    statusTop: Dp,
    isTv: Boolean,
    filter: String?,
    activeCategory: String?,
    showCats: Boolean,
    ambient: Color,
    playFocus: FocusRequester,
    onCast: () -> Unit,
    onDownloads: () -> Unit,
    onBell: () -> Unit,
    onNewHot: () -> Unit,
    onFilter: (String?) -> Unit,
    onClearCategory: () -> Unit,
    onCats: () -> Unit
) {
    val scrolled by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 70 }
    }
    var lastIdx by remember { mutableStateOf(0) }
    var lastOff by remember { mutableStateOf(0) }
    var chipsVis by remember { mutableStateOf(true) }

    LaunchedEffect(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset) {
        val i = listState.firstVisibleItemIndex
        val o = listState.firstVisibleItemScrollOffset
        if (i == 0 && o < 45) chipsVis = true
        else if (i > lastIdx || (i == lastIdx && o > lastOff + 14)) chipsVis = false
        else if (i < lastIdx || (i == lastIdx && o < lastOff - 14)) chipsVis = true
        lastIdx = i
        lastOff = o
    }

    fun toPlay(e: KeyEvent): Boolean {
        if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionDown) {
            runCatching { playFocus.requestFocus() }
            return true
        }
        return false
    }

    val topBg by animateColorAsState(
        targetValue = if (scrolled) Color(0xEE0B0B10) else ambient.copy(alpha = 0.22f),
        animationSpec = tween(260, easing = FastOutSlowInEasing)
    )
    val botBg by animateColorAsState(
        targetValue = if (scrolled) Color(0xD20B0B10) else Color.Transparent,
        animationSpec = tween(260, easing = FastOutSlowInEasing)
    )

    Column(
        Modifier.fillMaxWidth()
            .background(Brush.verticalGradient(listOf(topBg, botBg)))
            .padding(top = statusTop)
    ) {
        Row(
            Modifier.fillMaxWidth().height(56.dp).padding(horizontal = if (isTv) 26.dp else 16.dp),
            Arrangement.SpaceBetween,
            Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.ic_netflix_short_logo), "Nightflix", Modifier.size(30.dp))
                Spacer(Modifier.width(10.dp))
                Text(
                    filter ?: "Home",
                    color = Color.White,
                    fontSize = 23.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.3).sp
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                TopIcon(::toPlay, onCast) { NetflixCastIcon() }
                TopIcon(::toPlay, onDownloads) { NetflixDownloadIcon() }
                TopIcon(::toPlay, onBell) { NetflixBellIcon() }
            }
        }

        AnimatedVisibility(
            visible = chipsVis && !showCats,
            enter = expandVertically(tween(200, easing = FastOutSlowInEasing)) + fadeIn(tween(170)),
            exit = shrinkVertically(tween(180, easing = FastOutSlowInEasing)) + fadeOut(tween(140))
        ) {
            LazyRow(
                Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 10.dp),
                contentPadding = PaddingValues(horizontal = if (isTv) 26.dp else 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (filter != null || activeCategory != null) {
                    item(key = "clr") {
                        var f by remember { mutableStateOf(false) }
                        val shape = RoundedCornerShape(12.dp)
                        Box(
                            Modifier.size(37.dp).graphicsLayer { val s = if (f) 1.07f else 1f; scaleX = s; scaleY = s }
                                .clip(shape)
                                .background(Brush.verticalGradient(listOf(Color(0x36FFFFFF), Color(0x20FFFFFF))))
                                .border(if (f) 2.dp else 0.75.dp, if (f) Color.White else Color(0x38FFFFFF), shape)
                                .onFocusChanged { f = it.isFocused || it.hasFocus }
                                .onPreviewKeyEvent(::toPlay)
                                .clickable { onFilter(null); onClearCategory() },
                            Alignment.Center
                        ) {
                            Icon(Icons.Filled.Close, "Reset", tint = Color.White, modifier = Modifier.size(16.dp))
                        }
                    }
                }
                item(key = "shows") {
                    TopChip("Shows", filter == Tab.TV_SHOWS, false, ::toPlay) {
                        onFilter(if (filter == Tab.TV_SHOWS) null else Tab.TV_SHOWS)
                    }
                }
                item(key = "movies") {
                    TopChip("Movies", filter == Tab.MOVIES, false, ::toPlay) {
                        onFilter(if (filter == Tab.MOVIES) null else Tab.MOVIES)
                    }
                }
                item(key = "cats") {
                    TopChip(activeCategory ?: "Categories", activeCategory != null, true, ::toPlay, onCats)
                }
            }
        }
    }
}

@Composable
private fun TopIcon(onDown: (KeyEvent) -> Boolean, onClick: () -> Unit, content: @Composable () -> Unit) {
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
        Modifier.size(38.dp).graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(CircleShape)
            .background(if (f || pressed) Color(0x2EFFFFFF) else Color.Transparent)
            .border(if (f) 1.6.dp else 0.dp, if (f) Color.White else Color.Transparent, CircleShape)
            .onFocusChanged { f = it.isFocused || it.hasFocus }
            .onPreviewKeyEvent(onDown)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        Alignment.Center
    ) { content() }
}

@Composable
private fun TopChip(label: String, sel: Boolean, arrow: Boolean, onDown: (KeyEvent) -> Boolean, onClick: () -> Unit) {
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
            sel -> Color.White
            f -> Color(0x4AFFFFFF)
            pressed -> Color(0x3CFFFFFF)
            else -> Color(0x2AFFFFFF)
        },
        animationSpec = tween(160)
    )
    val botFill by animateColorAsState(
        targetValue = when {
            sel -> Color(0xFFF2F2F7)
            f -> Color(0x32FFFFFF)
            pressed -> Color(0x2AFFFFFF)
            else -> Color(0x18FFFFFF)
        },
        animationSpec = tween(160)
    )
    val contentColor by animateColorAsState(
        targetValue = if (sel) Color.Black else Color.White,
        animationSpec = tween(160)
    )

    Row(
        Modifier.height(37.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(shape)
            .background(Brush.verticalGradient(listOf(topFill, botFill)))
            .border(
                width = if (f) 2.dp else 0.75.dp,
                brush = if (f || sel) Brush.verticalGradient(listOf(Color.White, Color.White))
                else Brush.verticalGradient(listOf(Color(0x3DFFFFFF), Color(0x14FFFFFF))),
                shape = shape
            )
            .onFocusChanged { f = it.isFocused || it.hasFocus }
            .onPreviewKeyEvent(onDown)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 16.dp),
        Arrangement.Center,
        Alignment.CenterVertically
    ) {
        Text(
            label,
            color = contentColor,
            fontSize = 13.5.sp,
            fontWeight = if (sel) FontWeight.Bold else FontWeight.SemiBold,
            letterSpacing = 0.1.sp,
            maxLines = 1
        )
        if (arrow) {
            Spacer(Modifier.width(4.dp))
            Icon(
                Icons.Filled.KeyboardArrowDown,
                null,
                tint = contentColor,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

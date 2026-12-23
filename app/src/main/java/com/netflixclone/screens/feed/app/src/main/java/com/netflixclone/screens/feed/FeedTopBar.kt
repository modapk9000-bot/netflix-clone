package com.netflixclone.screens.feed

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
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
                    Modifier.height(40.dp).clip(RoundedCornerShape(8.dp)).background(Color(0x26FFFFFF)).border(1.2.dp, Color(0x55FFFFFF), RoundedCornerShape(8.dp)).clickable(onClick = onRetry).padding(horizontal = 18.dp),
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
                    Box(Modifier.height(42.dp).graphicsLayer { val s = if (sF) 1.06f else 1f; scaleX = s; scaleY = s }.clip(RoundedCornerShape(8.dp)).background(if (sF) Color(0x45FFFFFF) else Color(0x28FFFFFF)).border(if (sF) 2.dp else 0.8.dp, if (sF) Color.White else Color(0x3DFFFFFF), RoundedCornerShape(8.dp)).onFocusChanged { sF = it.isFocused || it.hasFocus }.clickable(onClick = onSwitch).padding(horizontal = 18.dp), Alignment.Center) {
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

    val barBg = if (scrolled) Color(0xE80A0A0F) else ambient.copy(alpha = 0.25f)
    Column(
        Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(barBg, if (scrolled) Color(0xCC0A0A0F) else Color.Transparent)))
            .padding(top = statusTop)
    ) {
        Row(
            Modifier.fillMaxWidth().height(54.dp).padding(horizontal = if (isTv) 24.dp else 14.dp),
            Arrangement.SpaceBetween,
            Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.ic_netflix_short_logo), "Nightflix", Modifier.size(32.dp))
                Spacer(Modifier.width(10.dp))
                Text(
                    filter ?: "Home",
                    color = Color.White,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                TopIcon(::toPlay, onCast) { NetflixCastIcon() }
                TopIcon(::toPlay, onDownloads) { NetflixDownloadIcon() }
                TopIcon(::toPlay, onBell) { NetflixBellIcon() }
            }
        }

        AnimatedVisibility(
            visible = chipsVis && !showCats,
            enter = expandVertically(tween(170)) + fadeIn(tween(150)),
            exit = shrinkVertically(tween(170)) + fadeOut(tween(150))
        ) {
            LazyRow(
                Modifier.fillMaxWidth().padding(bottom = 8.dp),
                contentPadding = PaddingValues(horizontal = if (isTv) 24.dp else 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (filter != null || activeCategory != null) {
                    item(key = "clr") {
                        var f by remember { mutableStateOf(false) }
                        Box(
                            Modifier.size(34.dp).graphicsLayer { val s = if (f) 1.08f else 1f; scaleX = s; scaleY = s }
                                .clip(CircleShape).background(Color(0x36FFFFFF))
                                .border(if (f) 2.dp else 0.9.dp, if (f) Color.White else Color(0x52FFFFFF), CircleShape)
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
                if (isTv) {
                    item(key = "nh") { TopChip("New & Hot", false, false, ::toPlay, onNewHot) }
                }
                item(key = "cats") { TopChip(activeCategory ?: "Categories", activeCategory != null, true, ::toPlay, onCats) }
            }
        }
    }
}

@Composable
private fun TopIcon(onDown: (KeyEvent) -> Boolean, onClick: () -> Unit, content: @Composable () -> Unit) {
    var f by remember { mutableStateOf(false) }
    Box(
        Modifier.size(38.dp).graphicsLayer { val s = if (f) 1.08f else 1f; scaleX = s; scaleY = s }
            .clip(CircleShape).background(if (f) Color(0x36FFFFFF) else Color.Transparent)
            .border(if (f) 1.6.dp else 0.dp, if (f) Color.White else Color.Transparent, CircleShape)
            .onFocusChanged { f = it.isFocused || it.hasFocus }
            .onPreviewKeyEvent(onDown)
            .clickable(onClick = onClick),
        Alignment.Center
    ) { content() }
}

@Composable
private fun TopChip(label: String, sel: Boolean, arrow: Boolean, onDown: (KeyEvent) -> Boolean, onClick: () -> Unit) {
    var f by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(50)
    Row(
        Modifier.height(34.dp).graphicsLayer { val s = if (f) 1.06f else 1f; scaleX = s; scaleY = s }
            .clip(shape)
            .background(if (sel) Color.White else if (f) Color(0x45FFFFFF) else Color(0x33000000))
            .border(if (f) 2.dp else 1.dp, if (f || sel) Color.White else Color(0x52FFFFFF), shape)
            .onFocusChanged { f = it.isFocused || it.hasFocus }
            .onPreviewKeyEvent(onDown)
            .clickable(onClick = onClick)
            .padding(horizontal = 15.dp),
        Arrangement.Center,
        Alignment.CenterVertically
    ) {
        Text(
            label,
            color = if (sel) Color.Black else Color.White,
            fontSize = 13.sp,
            fontWeight = if (sel) FontWeight.Bold else FontWeight.SemiBold,
            maxLines = 1
        )
        if (arrow) {
            Spacer(Modifier.width(3.dp))
            Icon(
                Icons.Filled.KeyboardArrowDown,
                null,
                tint = if (sel) Color.Black else Color.White,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

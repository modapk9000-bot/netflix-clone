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

@Composable
internal fun FeedErrorBox(
    sourceName: String,
    errorMsg: String?,
    onRetry: () -> Unit,
    onSwitch: () -> Unit
) {
    Box(
        Modifier.fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF1A1014), Color.Black)))
            .padding(horizontal = 28.dp),
        Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                "Couldn't load $sourceName",
                color = Color.White,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            Text(
                errorMsg?.take(220) ?: "No titles were returned by this provider. Try again or switch to another source.",
                color = Color(0xFFA0A0AC),
                fontSize = 13.sp,
                lineHeight = 19.sp,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(6.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    Modifier.height(42.dp).clip(RoundedCornerShape(8.dp))
                        .background(Color.White)
                        .clickable(onClick = onRetry)
                        .padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Filled.Refresh, null, tint = Color.Black, modifier = Modifier.size(18.dp))
                    Text("Retry", color = Color.Black, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
                Box(
                    Modifier.height(42.dp).clip(RoundedCornerShape(8.dp))
                        .background(Color(0x28FFFFFF))
                        .border(0.8.dp, Color(0x3DFFFFFF), RoundedCornerShape(8.dp))
                        .clickable(onClick = onSwitch)
                        .padding(horizontal = 18.dp),
                    Alignment.Center
                ) {
                    Text("Switch Source", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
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
    showCats: Boolean,
    ambient: Color,
    playFocus: FocusRequester,
    onCast: () -> Unit,
    onDownloads: () -> Unit,
    onBell: () -> Unit,
    onNewHot: () -> Unit,
    onFilter: (String?) -> Unit,
    onCats: () -> Unit
) {
    val scrolled by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 18 }
    }
    val barBg by animateColorAsState(
        if (scrolled) Color(ambient.red * 0.18f, ambient.green * 0.18f, ambient.blue * 0.18f, 0.99f) else Color.Transparent,
        tween(220)
    )
    fun toPlay(e: KeyEvent) =
        e.type == KeyEventType.KeyDown && e.key == Key.DirectionDown && runCatching { playFocus.requestFocus() }.isSuccess

    Column(Modifier.fillMaxWidth().background(if (scrolled) barBg else Color.Transparent).padding(top = statusTop)) {
        Row(
            Modifier.fillMaxWidth().height(50.dp).padding(horizontal = if (isTv) 24.dp else 16.dp),
            Arrangement.SpaceBetween,
            Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Image(painterResource(R.drawable.ic_netflix_short_logo), "Home", Modifier.size(26.dp))
                Text("Home", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TopIcon(::toPlay, onCast) { NetflixCastIcon() }
                TopIcon(::toPlay, onDownloads) { NetflixDownloadIcon() }
                TopIcon(::toPlay, onBell) { NetflixBellIcon() }
            }
        }
        AnimatedVisibility(
            visible = !scrolled || isTv,
            enter = fadeIn(tween(150)) + expandVertically(tween(150)),
            exit = fadeOut(tween(120)) + shrinkVertically(tween(120))
        ) {
            LazyRow(
                Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(start = if (isTv) 24.dp else 14.dp, end = 14.dp, top = 2.dp, bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (filter != null) {
                    item("clr") {
                        Box(
                            Modifier.size(34.dp).clip(CircleShape)
                                .background(Color(0x28FFFFFF))
                                .border(0.8.dp, Color(0x3DFFFFFF), CircleShape)
                                .clickable { onFilter(null) },
                            Alignment.Center
                        ) {
                            Icon(Icons.Filled.Close, "Clear", tint = Color.White, modifier = Modifier.size(16.dp))
                        }
                    }
                }
                if (filter == null || filter == Tab.TV_SHOWS) {
                    item("tv") {
                        GlassChip(Tab.TV_SHOWS, filter == Tab.TV_SHOWS, true, false, ::toPlay) {
                            onFilter(if (filter == Tab.TV_SHOWS) null else Tab.TV_SHOWS)
                        }
                    }
                }
                if (filter == null || filter == Tab.MOVIES) {
                    item("mv") {
                        GlassChip(Tab.MOVIES, filter == Tab.MOVIES, false, false, ::toPlay) {
                            onFilter(if (filter == Tab.MOVIES) null else Tab.MOVIES)
                        }
                    }
                }
                if (filter == null) {
                    item("nh") { GlassChip("New & Hot", false, false, false, ::toPlay, onNewHot) }
                }
                item("cat") { GlassChip(Tab.CATEGORIES, showCats, true, true, ::toPlay, onCats) }
            }
        }
    }
}

@Composable
private fun TopIcon(onDown: (KeyEvent) -> Boolean, onClick: () -> Unit, draw: @Composable () -> Unit) {
    var f by remember { mutableStateOf(false) }
    Box(
        Modifier.size(38.dp)
            .graphicsLayer { val s = if (f) 1.10f else 1f; scaleX = s; scaleY = s }
            .clip(CircleShape)
            .background(if (f) Color(0x36FFFFFF) else Color.Transparent)
            .border(if (f) 1.6.dp else 0.dp, if (f) Color.White else Color.Transparent, CircleShape)
            .onPreviewKeyEvent(onDown)
            .onFocusChanged { f = it.isFocused }
            .clickable(onClick = onClick),
        Alignment.Center
    ) { draw() }
}

@Composable
private fun GlassChip(
    label: String,
    sel: Boolean,
    isPill: Boolean,
    chevron: Boolean,
    onDown: (KeyEvent) -> Boolean,
    onClick: () -> Unit
) {
    var f by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(if (isPill) 50 else 30)
    Row(
        Modifier.height(34.dp)
            .graphicsLayer { val s = if (f) 1.06f else 1f; scaleX = s; scaleY = s }
            .clip(shape)
            .background(if (sel) Color.White else Color(0x28FFFFFF))
            .border(if (f) 1.8.dp else 0.8.dp, if (f) Color.White else Color(0x3DFFFFFF), shape)
            .onPreviewKeyEvent(onDown)
            .onFocusChanged { f = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(label, color = if (sel) Color.Black else Color.White, fontSize = 12.5.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.SemiBold, maxLines = 1)
        if (chevron) {
            Icon(Icons.Filled.KeyboardArrowDown, null, tint = if (sel) Color.Black else Color.White, modifier = Modifier.size(15.dp))
        }
    }
}

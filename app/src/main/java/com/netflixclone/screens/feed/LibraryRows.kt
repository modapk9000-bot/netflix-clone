package com.netflixclone.screens.feed

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.netflixclone.plugins.SavedMediaEntry
import com.netflixclone.plugins.WatchHistoryStore
import com.netflixclone.plugins.rememberSizedImageReq

@Composable
fun ContinueWatchingRow(
    entries: List<SavedMediaEntry>,
    onOpen: (SavedMediaEntry) -> Unit,
    onRemove: (SavedMediaEntry) -> Unit
) {
    if (entries.isEmpty()) return
    Column(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 4.dp)) {
        Text(
            text = "Continue Watching",
            color = Color.White,
            fontSize = 18.5.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.2).sp,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp)
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(entries, key = { "cw_${it.mediaId}" }, contentType = { 1 }) { item ->
                ContinueWatchingCard(
                    item = item,
                    onOpen = { onOpen(item) },
                    onRemove = { onRemove(item) }
                )
            }
        }
    }
}

@Composable
private fun ContinueWatchingCard(
    item: SavedMediaEntry,
    onOpen: () -> Unit,
    onRemove: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    var loaded by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = when {
            pressed -> 0.96f
            focused -> 1.05f
            else -> 1f
        },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow)
    )
    val shape = RoundedCornerShape(8.dp)

    Column(
        Modifier
            .padding(vertical = 3.dp)
            .width(124.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(shape)
            .background(Color(0xFF14141B))
            .border(
                width = if (focused) 2.5.dp else 0.dp,
                color = if (focused) Color.White else Color.Transparent,
                shape = shape
            )
            .onFocusChanged { focused = it.isFocused || it.hasFocus }
            .clickable(interactionSource = interaction, indication = null, onClick = onOpen)
    ) {
        Box(Modifier.fillMaxWidth().height(156.dp).background(Color(0xFF181822))) {
            if (!loaded) LibraryShimmerBox(Modifier.fillMaxSize())
            AsyncImage(
                model = rememberSizedImageReq(item.posterUrl, 124.dp, 156.dp, crossfadeMs = 220),
                contentDescription = item.title,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                onSuccess = { loaded = true }
            )
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(
                        0.0f to Color(0x38000000),
                        0.38f to Color.Transparent,
                        0.72f to Color(0x55000000),
                        1.0f to Color(0xCC0A0A10)
                    )
                )
            )
            Box(
                Modifier.align(Alignment.Center).size(42.dp).clip(CircleShape)
                    .background(Color(0x9908080D))
                    .border(1.5.dp, Color(0xE6FFFFFF), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.PlayArrow, "Resume", tint = Color.White, modifier = Modifier.size(24.dp))
            }
            var rmF by remember { mutableStateOf(false) }
            Box(
                Modifier.align(Alignment.TopEnd).padding(6.dp).size(24.dp).clip(CircleShape)
                    .background(if (rmF) Color(0xFFE50914) else Color(0x99000000))
                    .border(if (rmF) 1.5.dp else 0.dp, if (rmF) Color.White else Color.Transparent, CircleShape)
                    .onFocusChanged { rmF = it.isFocused || it.hasFocus }
                    .clickable(onClick = onRemove),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.Close, "Remove", tint = Color.White, modifier = Modifier.size(13.dp))
            }
            Box(
                Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.5.dp)
                    .background(Color(0x3DFFFFFF))
            ) {
                Box(
                    Modifier.fillMaxHeight().fillMaxWidth(item.progress.coerceIn(0.04f, 1f))
                        .background(Color(0xFFE50914))
                )
            }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 9.dp, vertical = 8.dp)) {
            val sub = item.episodeLabel?.takeIf { it.isNotBlank() } ?: item.title
            Text(
                text = sub,
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val timeHint = if (item.durationMs > item.positionMs) {
                val leftMin = ((item.durationMs - item.positionMs) / 60_000L).coerceAtLeast(1L)
                "${leftMin}m left"
            } else WatchHistoryStore.formatTime(item.positionMs)
            Text(
                text = timeHint,
                color = Color(0xFF9C9CAA),
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                modifier = Modifier.padding(top = 2.dp)
            )
        }
    }
}

@Composable
fun MyListRow(
    entries: List<SavedMediaEntry>,
    onOpen: (SavedMediaEntry) -> Unit
) {
    if (entries.isEmpty()) return
    Column(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 4.dp)) {
        Text(
            text = "My List",
            color = Color.White,
            fontSize = 18.5.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.2).sp,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp)
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            items(entries, key = { "ml_${it.mediaId}" }, contentType = { 2 }) { item ->
                MyListPosterCard(item = item, onOpen = { onOpen(item) })
            }
        }
    }
}

@Composable
private fun MyListPosterCard(
    item: SavedMediaEntry,
    onOpen: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    var loaded by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = when {
            pressed -> 0.96f
            focused -> 1.06f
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
            .border(
                width = if (focused) 2.5.dp else 0.dp,
                color = if (focused) Color.White else Color.Transparent,
                shape = shape
            )
            .onFocusChanged { focused = it.isFocused || it.hasFocus }
            .clickable(interactionSource = interaction, indication = null, onClick = onOpen)
    ) {
        if (!loaded) LibraryShimmerBox(Modifier.fillMaxSize())
        AsyncImage(
            model = rememberSizedImageReq(item.posterUrl, 112.dp, 168.dp, crossfadeMs = 220),
            contentDescription = item.title,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
            onSuccess = { loaded = true }
        )
    }
}

@Composable
private fun LibraryShimmerBox(modifier: Modifier = Modifier) {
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
        colors = listOf(Color(0xFF15151C), Color(0xFF22222D), Color(0xFF15151C)),
        start = Offset(shift, 0f),
        end = Offset(shift + 280f, 220f)
    )
    Box(modifier.background(brush))
}

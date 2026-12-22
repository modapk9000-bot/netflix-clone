package com.netflixclone.screens.feed

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
    Column(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 6.dp)) {
        Text(
            text = "Continue Watching",
            color = Color.White,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(entries, key = { "cw_${it.mediaId}" }, contentType = { 1 }) { item ->
                Column(
                    Modifier.width(116.dp).clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF16161C))
                        .clickable { onOpen(item) }
                ) {
                    Box(Modifier.fillMaxWidth().height(150.dp).background(Color(0xFF1F1F27))) {
                        AsyncImage(
                            model = rememberSizedImageReq(item.posterUrl, 116.dp, 150.dp),
                            contentDescription = item.title,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop
                        )
                        Box(
                            Modifier.fillMaxSize().background(
                                Brush.verticalGradient(listOf(Color(0x55000000), Color.Transparent, Color(0xBB000000)))
                            )
                        )
                        Box(
                            Modifier.align(Alignment.Center).size(42.dp).clip(CircleShape)
                                .background(Color(0xB3000000)).border(1.5.dp, Color.White, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Filled.PlayArrow, "Resume", tint = Color.White, modifier = Modifier.size(24.dp))
                        }
                        Box(
                            Modifier.align(Alignment.TopEnd).padding(5.dp).size(22.dp).clip(CircleShape)
                                .background(Color(0xAA000000)).clickable { onRemove(item) },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Filled.Close, "Remove", tint = Color.White, modifier = Modifier.size(13.dp))
                        }
                        if (item.apiName.isNotBlank()) {
                            Text(
                                text = item.apiName,
                                color = Color.White,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                modifier = Modifier.align(Alignment.TopStart).padding(5.dp)
                                    .clip(RoundedCornerShape(4.dp)).background(Color(0xAA000000))
                                    .padding(horizontal = 5.dp, vertical = 2.dp)
                            )
                        }
                        Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.5.dp).background(Color(0x55FFFFFF))) {
                            Box(
                                Modifier.fillMaxHeight().fillMaxWidth(item.progress.coerceIn(0.04f, 1f))
                                    .background(Color(0xFFE50914))
                            )
                        }
                    }
                    Column(Modifier.fillMaxWidth().padding(horizontal = 7.dp, vertical = 6.dp)) {
                        val sub = item.episodeLabel?.takeIf { it.isNotBlank() } ?: item.title
                        Text(
                            text = sub,
                            color = Color.White,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val timeHint = if (item.durationMs > item.positionMs) {
                            val leftMin = ((item.durationMs - item.positionMs) / 60_000L).coerceAtLeast(1L)
                            "${leftMin}m left"
                        } else WatchHistoryStore.formatTime(item.positionMs)
                        Text(text = timeHint, color = Color(0xFF9A9AA6), fontSize = 10.sp, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
fun MyListRow(
    entries: List<SavedMediaEntry>,
    onOpen: (SavedMediaEntry) -> Unit
) {
    if (entries.isEmpty()) return
    Column(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 6.dp)) {
        Text(
            text = "My List",
            color = Color.White,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(entries, key = { "ml_${it.mediaId}" }, contentType = { 2 }) { item ->
                Box(
                    Modifier.width(108.dp).height(158.dp).clip(RoundedCornerShape(6.dp))
                        .background(Color(0xFF1A1A22))
                        .clickable { onOpen(item) }
                ) {
                    AsyncImage(
                        model = rememberSizedImageReq(item.posterUrl, 108.dp, 158.dp),
                        contentDescription = item.title,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                    if (item.apiName.isNotBlank()) {
                        Text(
                            text = item.apiName,
                            color = Color.White,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            modifier = Modifier.align(Alignment.TopStart).padding(4.dp)
                                .clip(RoundedCornerShape(4.dp)).background(Color(0xBB000000))
                                .padding(horizontal = 5.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }
    }
}


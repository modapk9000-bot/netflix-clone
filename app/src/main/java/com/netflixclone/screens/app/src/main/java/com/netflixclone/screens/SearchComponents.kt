package com.netflixclone.screens

import android.content.Context
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.netflixclone.plugins.ProfileStore
import com.netflixclone.plugins.rememberSizedImageReq
import org.json.JSONArray

internal object SearchHistoryStore {
    private const val PREF_BASE = "nightflix_search_history"
    private const val KEY = "recent_v1"

    private fun prefs(ctx: Context): android.content.SharedPreferences {
        val pid = ProfileStore.activeProfile.id.trim()
        val name = if (pid.isBlank() || pid == "1") PREF_BASE else "${PREF_BASE}_$pid"
        return ctx.applicationContext.getSharedPreferences(name, Context.MODE_PRIVATE)
    }

    fun getAll(ctx: Context): List<String> = runCatching {
        val raw = prefs(ctx).getString(KEY, null) ?: return emptyList()
        val arr = JSONArray(raw)
        List(arr.length()) { arr.optString(it).trim() }.filter { it.isNotBlank() }
    }.getOrDefault(emptyList())

    fun add(ctx: Context, term: String): List<String> {
        val clean = term.trim(); if (clean.length < 2) return getAll(ctx)
        val next = (listOf(clean) + getAll(ctx).filterNot { it.equals(clean, true) }).take(10)
        prefs(ctx).edit().putString(KEY, JSONArray(next).toString()).apply()
        return next
    }

    fun remove(ctx: Context, term: String): List<String> =
        getAll(ctx).filterNot { it.equals(term, true) }.also { prefs(ctx).edit().putString(KEY, JSONArray(it).toString()).apply() }

    fun clear(ctx: Context): List<String> { prefs(ctx).edit().remove(KEY).apply(); return emptyList() }
}

@Composable
internal fun RecentSearchesSection(
    recent: List<String>, padX: Dp,
    onSelect: (String) -> Unit, onRemove: (String) -> Unit, onClearAll: () -> Unit
) {
    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = padX, vertical = 4.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text("Recent Searches", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Text(
                "Clear", color = Color(0xFF9E9EA8), fontSize = 12.5.sp, fontWeight = FontWeight.Medium,
                modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable(onClick = onClearAll).padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
        LazyRow(contentPadding = PaddingValues(horizontal = padX, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(recent, key = { "rec_$it" }) { term ->
                Row(
                    Modifier.height(34.dp).clip(RoundedCornerShape(17.dp)).background(Color(0xFF1D1D24))
                        .border(0.6.dp, Color(0x26FFFFFF), RoundedCornerShape(17.dp))
                        .clickable { onSelect(term) }.padding(start = 12.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(term, color = Color(0xFFE6E6EE), fontSize = 13.sp, maxLines = 1)
                    Icon(Icons.Default.Close, "Remove", tint = Color(0xFF8E8E98), modifier = Modifier.size(15.dp).clickable { onRemove(term) })
                }
            }
        }
    }
}

@Composable
internal fun NetflixTopSearchRow(
    title: String, subtitle: String, thumbUrl: String?, isLoading: Boolean, padX: Dp,
    onOpen: () -> Unit, onPlay: () -> Unit
) {
    var foc by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = padX).clip(RoundedCornerShape(8.dp))
            .background(if (foc) Color(0x22FFFFFF) else Color.Transparent)
            .border(if (foc) 1.5.dp else 0.dp, if (foc) Color.White else Color.Transparent, RoundedCornerShape(8.dp))
            .onFocusChanged { foc = it.isFocused }.clickable(onClick = onOpen).padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.width(136.dp).height(76.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xFF1A1A22))) {
            AsyncImage(rememberSizedImageReq(thumbUrl, 136.dp, 76.dp, allowRgb565 = true, crossfadeMs = 100), title.ifBlank { "Recommended" }, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = BiasAlignment(0f, -0.25f))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f).padding(end = 8.dp)) {
            if (title.isNotBlank()) {
                Text(title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            } else {
                Box(Modifier.fillMaxWidth(0.72f).height(14.dp).clip(RoundedCornerShape(4.dp)).background(Color(0xFF262632)))
            }
            if (subtitle.isNotBlank()) Text(subtitle, color = Color(0xFF8E8E98), fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
        }
        Box(
            Modifier.size(38.dp).clip(CircleShape).background(Color(0x22FFFFFF))
                .border(1.4.dp, Color.White, CircleShape).clickable(enabled = !isLoading, onClick = onPlay),
            Alignment.Center
        ) {
            if (isLoading) CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
            else Icon(Icons.Filled.PlayArrow, "Play", tint = Color.White, modifier = Modifier.size(21.dp))
        }
    }
}

@Composable
internal fun RowScope.SearchPosterCard(title: String, poster: String?, badge: String?, onClick: () -> Unit) {
    var foc by remember { mutableStateOf(false) }
    Box(
        Modifier.weight(1f).aspectRatio(0.67f).graphicsLayer { val s = if (foc) 1.05f else 1f; scaleX = s; scaleY = s }
            .clip(RoundedCornerShape(6.dp)).background(Color(0xFF17171F))
            .border(if (foc) 2.dp else 0.dp, if (foc) Color.White else Color.Transparent, RoundedCornerShape(6.dp))
            .onFocusChanged { foc = it.isFocused }.clickable(onClick = onClick)
    ) {
        AsyncImage(rememberSizedImageReq(poster, 128.dp, 192.dp, allowRgb565 = true, crossfadeMs = 100), title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        if (!badge.isNullOrBlank()) {
            Text(
                badge, color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.TopEnd).padding(5.dp).clip(RoundedCornerShape(4.dp))
                    .background(Color(0xB3000000)).padding(horizontal = 5.dp, vertical = 2.dp)
            )
        }
        if (title.isNotBlank()) {
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xE608080D)))).padding(horizontal = 6.dp, vertical = 6.dp)) {
                Text(title, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
internal fun SearchMicGlyph() {
    Canvas(Modifier.size(18.dp)) {
        val sw = 1.6.dp.toPx(); val w = size.width; val h = size.height
        drawRoundRect(Color(0xFFC8C8D4), Offset(w * 0.34f, h * 0.10f), Size(w * 0.32f, h * 0.48f), CornerRadius(w * 0.16f), style = Stroke(sw))
        drawArc(Color(0xFFC8C8D4), 0f, 180f, false, Offset(w * 0.18f, h * 0.24f), Size(w * 0.64f, h * 0.48f), style = Stroke(sw, cap = StrokeCap.Round))
        drawLine(Color(0xFFC8C8D4), Offset(w * 0.50f, h * 0.72f), Offset(w * 0.50f, h * 0.90f), sw, StrokeCap.Round)
        drawLine(Color(0xFFC8C8D4), Offset(w * 0.32f, h * 0.90f), Offset(w * 0.68f, h * 0.90f), sw, StrokeCap.Round)
    }
}

@Composable
internal fun SearchStatusBox(
    title: String, body: String,
    primaryLabel: String? = null, onPrimary: (() -> Unit)? = null,
    secondaryLabel: String? = null, onSecondary: (() -> Unit)? = null
) {
    Box(Modifier.fillMaxSize().padding(horizontal = 32.dp), Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, color = Color.White, fontSize = 18.5.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Text(body, color = Color(0xFF9A9AA8), fontSize = 13.5.sp, lineHeight = 19.sp, textAlign = TextAlign.Center)
            if (!primaryLabel.isNullOrBlank() && onPrimary != null) {
                Spacer(Modifier.height(4.dp))
                Row(
                    Modifier.height(40.dp).clip(RoundedCornerShape(8.dp)).background(Color.White).clickable(onClick = onPrimary).padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (primaryLabel == "Retry") Icon(Icons.Default.Refresh, null, tint = Color.Black, modifier = Modifier.size(17.dp))
                    Text(primaryLabel, color = Color.Black, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                }
            }
            if (!secondaryLabel.isNullOrBlank() && onSecondary != null) {
                Text(
                    secondaryLabel, color = Color(0xFFD0D0DC), fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onSecondary).padding(horizontal = 14.dp, vertical = 7.dp)
                )
            }
        }
    }
}

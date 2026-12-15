package com.netflixclone.screens

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.widget.EditText
import androidx.compose.foundation.*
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
import androidx.compose.ui.focus.onFocusChanged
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

private val AVATAR_COLORS = listOf(
    Color(0xFF2B88D8) to Color(0xFF145299),
    Color(0xFFE50914) to Color(0xFF8B0000),
    Color(0xFF22A06B) to Color(0xFF0E5E3C),
    Color(0xFFE67E22) to Color(0xFF9C4A08),
    Color(0xFF8E44AD) to Color(0xFF4A1B66)
)

@Composable
fun DownloadsScreen() {
    val act = LocalContext.current as FragmentActivity
    val lifecycle = LocalLifecycleOwner.current
    val cfg = LocalConfiguration.current
    val isTv = remember(cfg) { (cfg.uiMode and Configuration.UI_MODE_TYPE_MASK) == Configuration.UI_MODE_TYPE_TELEVISION || cfg.screenWidthDp > cfg.screenHeightDp }
    val density = LocalDensity.current
    val statusTop = remember(isTv, density) { if (isTv) 8.dp else { val id = act.resources.getIdentifier("status_bar_height", "dimen", "android"); with(density) { if (id > 0) act.resources.getDimensionPixelSize(id).toDp() else 28.dp } } }

    val profilePrefs = remember { act.getSharedPreferences("netflix_profile_prefs", Context.MODE_PRIVATE) }
    var profileName by remember { mutableStateOf(profilePrefs.getString("name", "Profile") ?: "Profile") }
    var avatarIdx by remember { mutableStateOf(profilePrefs.getInt("avatar_idx", 0).coerceIn(0, AVATAR_COLORS.lastIndex)) }

    val tabTick = TabSignals.myNetflixTick
    var cwList by remember { mutableStateOf<List<SavedMediaEntry>>(emptyList()) }
    var myList by remember { mutableStateOf<List<SavedMediaEntry>>(emptyList()) }
    var likedList by remember { mutableStateOf<List<SavedMediaEntry>>(emptyList()) }
    var quickPicks by remember { mutableStateOf<List<Media>>(emptyList()) }

    fun refreshAll() {
        PluginRepository.init(act)
        cwList = WatchHistoryStore.getContinueWatching(act)
        myList = WatchHistoryStore.getMyList(act)
        likedList = WatchHistoryStore.getLikedList(act)
        quickPicks = PluginRepository.getPopularCachedItems(14)
    }

    LaunchedEffect(tabTick) { refreshAll() }
    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) refreshAll() }
        lifecycle.lifecycle.addObserver(obs); onDispose { lifecycle.lifecycle.removeObserver(obs) }
    }

    fun editProfile() {
        val input = EditText(act).apply { setText(profileName); setTextColor(android.graphics.Color.WHITE); setPadding(44, 24, 44, 24) }
        AlertDialog.Builder(act, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Edit Profile")
            .setView(input)
            .setNeutralButton("Change Color") { _, _ ->
                avatarIdx = (avatarIdx + 1) % AVATAR_COLORS.size
                profilePrefs.edit().putInt("avatar_idx", avatarIdx).apply()
            }
            .setPositiveButton("Save") { _, _ ->
                val clean = input.text.toString().trim().ifBlank { "Profile" }
                profileName = clean; profilePrefs.edit().putString("name", clean).apply()
            }
            .setNegativeButton("Cancel", null).show()
    }

    fun openSaved(e: SavedMediaEntry) {
        PluginRepository.ensureCachedItem(e.mediaId, e.title, e.url, e.apiName, e.posterUrl, e.isSeries)
        PluginDetailsActivity.start(act, e.mediaId, e.title, e.posterUrl)
    }

    fun openMedia(m: Media) {
        val (id, t, p) = when (m) { is Media.Movie -> Triple(m.id, m.title, m.posterPath); is Media.Tv -> Triple(m.id, m.name, m.posterPath); else -> Triple(0, "", null) }
        if (id != 0 && PluginRepository.isPluginMedia(id)) PluginDetailsActivity.start(act, id, t, p) else handleFeedItemClick(act, m)
    }

    val padX = if (isTv) 24.dp else 16.dp
    val (avTop, avBot) = AVATAR_COLORS[avatarIdx]

    Column(Modifier.fillMaxSize().background(Color.Black).padding(top = statusTop)) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = padX), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            var profF by remember { mutableStateOf(false) }
            Row(
                Modifier.clip(RoundedCornerShape(8.dp))
                    .border(if (profF) 1.5.dp else 0.dp, if (profF) Color.White else Color.Transparent, RoundedCornerShape(8.dp))
                    .onFocusChanged { profF = it.isFocused }.clickable { editProfile() }.padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                NetflixSmileAvatar(32.dp, avTop, avBot)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(profileName, color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                    Icon(Icons.Filled.KeyboardArrowDown, "Edit Profile", tint = Color.White, modifier = Modifier.size(20.dp))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                ProfileIconBtn({ act.startActivity(Intent(act, PluginsActivity::class.java)) }) { NetflixCastIcon() }
                ProfileIconBtn({ TabSignals.openTab(1) }) { NetflixBellIcon() }
                ProfileIconBtn({ act.startActivity(Intent(act, PluginsActivity::class.java)) }) { Icon(Icons.Filled.Menu, "Extensions", tint = Color.White, modifier = Modifier.size(23.dp)) }
            }
        }

        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 6.dp, bottom = 116.dp), verticalArrangement = Arrangement.spacedBy(22.dp)) {
            if (cwList.isNotEmpty()) {
                item(key = "cw_section") {
                    Column(Modifier.fillMaxWidth()) {
                        SectionHdr(padX, "Continue Watching", "See All")
                        LazyRow(contentPadding = PaddingValues(horizontal = padX), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(cwList, key = { "my_cw_${it.mediaId}" }) { item ->
                                LandscapeResumeCard(item, { openSaved(item) }) { WatchHistoryStore.removeContinueWatching(act, item.mediaId); refreshAll() }
                            }
                        }
                    }
                }
            }

            if (myList.isNotEmpty() || cwList.isEmpty()) {
                item(key = "ml_section") {
                    Column(Modifier.fillMaxWidth()) {
                        SectionHdr(padX, "My List", if (myList.isNotEmpty()) "See All" else null)
                        if (myList.isEmpty()) {
                            Text("Tap + My List on any show or movie to keep track of it here.", color = Color(0xFF8C8C98), fontSize = 13.sp, modifier = Modifier.padding(horizontal = padX, vertical = 4.dp))
                        } else {
                            LazyRow(contentPadding = PaddingValues(horizontal = padX), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(myList, key = { "my_ml_${it.mediaId}" }) { item -> PosterTile(item.title, item.posterUrl, false) { openSaved(item) } }
                            }
                        }
                    }
                }
            }

            if (likedList.isNotEmpty()) {
                item(key = "liked_section") {
                    Column(Modifier.fillMaxWidth()) {
                        SectionHdr(padX, "TV Shows & Movies You Liked", "See All")
                        LazyRow(contentPadding = PaddingValues(horizontal = padX), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(likedList, key = { "my_lk_${it.mediaId}" }) { item ->
                                val loved = WatchHistoryStore.getRating(act, item.mediaId) == WatchHistoryStore.RATING_LOVE
                                PosterTile(item.title, item.posterUrl, loved) { openSaved(item) }
                            }
                        }
                    }
                }
            }

            if (quickPicks.isNotEmpty()) {
                item(key = "picks_section") {
                    Column(Modifier.fillMaxWidth()) {
                        SectionHdr(padX, "Your Next Watch", null)
                        LazyRow(contentPadding = PaddingValues(horizontal = padX), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(quickPicks, key = { "qp_${if (it is Media.Movie) it.id else if (it is Media.Tv) it.id else 0}" }) { m ->
                                val (t, p) = when (m) { is Media.Movie -> m.title to m.posterPath; is Media.Tv -> m.name to m.posterPath; else -> "" to null }
                                PosterTile(t, p, false) { openMedia(m) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHdr(padX: Dp, title: String, trailing: String?) {
    Row(Modifier.fillMaxWidth().padding(horizontal = padX, vertical = 6.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Text(title, color = Color.White, fontSize = 17.5.sp, fontWeight = FontWeight.Bold)
        if (!trailing.isNullOrBlank()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(trailing, color = Color(0xFFD0D0DA), fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Icon(Icons.Filled.KeyboardArrowRight, null, tint = Color(0xFFD0D0DA), modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun LandscapeResumeCard(item: SavedMediaEntry, onOpen: () -> Unit, onRemove: () -> Unit) {
    var foc by remember { mutableStateOf(false) }
    Column(
        Modifier.width(216.dp).graphicsLayer { val s = if (foc) 1.04f else 1f; scaleX = s; scaleY = s }
            .clip(RoundedCornerShape(10.dp)).background(Color(0xFF14141B))
            .border(if (foc) 2.dp else 0.5.dp, if (foc) Color.White else Color(0x20FFFFFF), RoundedCornerShape(10.dp))
            .onFocusChanged { foc = it.isFocused }.clickable(onClick = onOpen)
    ) {
        Box(Modifier.fillMaxWidth().height(118.dp).background(Color(0xFF1C1C26))) {
            AsyncImage(item.posterUrl, item.title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x28000000), Color.Transparent, Color(0xCC0A0A10)))))
            Row(Modifier.align(Alignment.BottomStart).padding(8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(28.dp).clip(CircleShape).background(Color(0xBB000000)).border(1.2.dp, Color.White, CircleShape), Alignment.Center) {
                    Icon(Icons.Filled.PlayArrow, "Resume", tint = Color.White, modifier = Modifier.size(16.dp))
                }
                val left = if (item.durationMs > item.positionMs) "${((item.durationMs - item.positionMs) / 60_000L).coerceAtLeast(1L)}m left" else WatchHistoryStore.formatTime(item.positionMs)
                Text(left, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
            Box(Modifier.align(Alignment.TopEnd).padding(6.dp).size(24.dp).clip(CircleShape).background(Color(0xAA000000)).clickable(onClick = onRemove), Alignment.Center) {
                Icon(Icons.Filled.Close, "Remove", tint = Color.White, modifier = Modifier.size(13.dp))
            }
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color(0x44FFFFFF))) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(item.progress.coerceIn(0.04f, 1f)).background(Color(0xFFE50914)))
            }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp)) {
            Text("Starts at ${WatchHistoryStore.formatTime(item.positionMs)}", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            val sub = if (!item.episodeLabel.isNullOrBlank()) "${item.title}  |  ${item.episodeLabel}" else item.title
            Text(sub, color = Color(0xFF9A9AA6), fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
        }
    }
}

@Composable
private fun PosterTile(title: String, posterUrl: String?, loved: Boolean, onClick: () -> Unit) {
    var foc by remember { mutableStateOf(false) }
    Box(
        Modifier.width(108.dp).height(158.dp).graphicsLayer { val s = if (foc) 1.06f else 1f; scaleX = s; scaleY = s }
            .clip(RoundedCornerShape(6.dp)).background(Color(0xFF1A1A22))
            .border(if (foc) 2.dp else 0.dp, if (foc) Color.White else Color.Transparent, RoundedCornerShape(6.dp))
            .onFocusChanged { foc = it.isFocused }.clickable(onClick = onClick)
    ) {
        AsyncImage(posterUrl, title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        if (loved) {
            Box(Modifier.align(Alignment.TopEnd).padding(5.dp).size(22.dp).clip(CircleShape).background(Color(0xCCE50914)), Alignment.Center) {
                Icon(Icons.Filled.Favorite, null, tint = Color.White, modifier = Modifier.size(12.dp))
            }
        }
    }
}

@Composable
private fun ProfileIconBtn(onClick: () -> Unit, content: @Composable () -> Unit) {
    var f by remember { mutableStateOf(false) }
    Box(Modifier.size(38.dp).graphicsLayer { val s = if (f) 1.08f else 1f; scaleX = s; scaleY = s }.clip(CircleShape).background(if (f) Color(0x36FFFFFF) else Color.Transparent).border(if (f) 1.6.dp else 0.dp, if (f) Color.White else Color.Transparent, CircleShape).onFocusChanged { f = it.isFocused }.clickable(onClick = onClick), Alignment.Center) { content() }
}

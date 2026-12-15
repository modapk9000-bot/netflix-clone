package com.netflixclone.screens

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import coil.compose.AsyncImage
import com.netflixclone.data_models.Media
import com.netflixclone.plugins.*

@Composable
internal fun NotificationsSheet(act: FragmentActivity, onClose: () -> Unit) {
    val items = remember { PluginRepository.getPopularCachedItems(14) }
    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding()) {
        OverlayTopBar("Notifications", onClose)
        if (items.isEmpty()) {
            Box(Modifier.fillMaxSize(), Alignment.Center) {
                Text("No new notifications yet.", color = Color(0xFF8E8E9A), fontSize = 14.sp)
            }
        } else {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(items) { m ->
                    val (id, rawT, poster) = when (m) {
                        is Media.Movie -> Triple(m.id, m.title, m.posterPath)
                        is Media.Tv -> Triple(m.id, m.name, m.posterPath)
                        else -> Triple(0, "", null)
                    }
                    val qm = remember(id) { PluginRepository.getQuickMeta(act, id) }
                    val realTitle = qm?.title?.takeIf { it.isNotBlank() } ?: rawT.takeIf { it.isNotBlank() && !it.equals("Netflix", true) }
                    val thumb = PluginRepository.toBackdropUrl(poster) ?: poster
                    var f by remember { mutableStateOf(false) }
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Color(0xFF14141C))
                            .border(if (f) 1.5.dp else 0.dp, if (f) Color.White else Color.Transparent, RoundedCornerShape(10.dp))
                            .onFocusChanged { f = it.isFocused }
                            .clickable { onClose(); PluginDetailsActivity.start(act, id, realTitle.orEmpty(), poster) }.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AsyncImage(thumb, realTitle ?: "New Arrival", Modifier.width(120.dp).height(68.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xFF1E1E28)), contentScale = ContentScale.Crop)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("New Arrival", color = Color(0xFFE50914), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            if (!realTitle.isNullOrBlank()) {
                                Text(realTitle, color = Color.White, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                            }
                            Text("Now streaming on Netflix", color = Color(0xFF9A9AA8), fontSize = 12.sp, modifier = Modifier.padding(top = 3.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun DownloadsSheet(act: FragmentActivity, onClose: () -> Unit) {
    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding()) {
        OverlayTopBar("Downloads", onClose)
        Column(Modifier.fillMaxSize().padding(28.dp), Arrangement.Center, Alignment.CenterHorizontally) {
            Box(Modifier.size(84.dp).clip(CircleShape).background(Color(0xFF181822)), Alignment.Center) {
                NetflixDownloadIcon(Modifier.size(38.dp))
            }
            Spacer(Modifier.height(18.dp))
            Text("No Downloads Yet", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Text("Bookmark movies and shows in My List to watch anytime.", color = Color(0xFF9A9AA8), fontSize = 13.5.sp)
            Spacer(Modifier.height(22.dp))
            Box(
                Modifier.clip(RoundedCornerShape(8.dp)).background(Color.White)
                    .clickable { onClose(); TabSignals.openTab(0) }.padding(horizontal = 24.dp, vertical = 12.dp)
            ) { Text("Find Something to Watch", color = Color.Black, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
        }
    }
}

@Composable
internal fun ProfileSettingsSheet(act: FragmentActivity, onClose: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Color(0xB8000000)).clickable(onClick = onClose)) {
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                .background(Color(0xFF15151E)).border(0.8.dp, Color(0x28FFFFFF), RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                .navigationBarsPadding().clickable(enabled = false) {}.padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(Modifier.align(Alignment.CenterHorizontally).width(40.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color(0x44FFFFFF)))
            Spacer(Modifier.height(6.dp))
            SettingsRow(Icons.Outlined.Settings, "App Settings & Plugins", "Manage extensions and streaming plugins") {
                onClose(); act.startActivity(Intent(act, PluginsActivity::class.java))
            }
            SettingsRow(Icons.Filled.Person, "Switch Profile", "Current: ${ProfileStore.activeProfile.name}") {
                TabSignals.activeOverlay = "profile"
            }
            SettingsRow(Icons.Filled.Delete, "Clear Continue Watching", "Remove saved playback history") {
                WatchHistoryStore.getContinueWatching(act).forEach { WatchHistoryStore.removeContinueWatching(act, it.mediaId) }
                TabSignals.myNetflixTick++
                Toast.makeText(act, "Watch history cleared", Toast.LENGTH_SHORT).show()
                onClose()
            }
        }
    }
}

@Composable
private fun SettingsRow(icon: ImageVector, title: String, sub: String, onClick: () -> Unit) {
    var f by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (f) Color(0x22FFFFFF) else Color.Transparent)
            .border(if (f) 1.5.dp else 0.dp, if (f) Color.White else Color.Transparent, RoundedCornerShape(12.dp))
            .onFocusChanged { f = it.isFocused }.clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(22.dp))
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(sub, color = Color(0xFF9A9AA8), fontSize = 12.sp)
        }
        Icon(Icons.Filled.KeyboardArrowRight, null, tint = Color(0xFF8E8E9A), modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun OverlayTopBar(title: String, onClose: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(54.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(38.dp).clip(CircleShape).clickable(onClick = onClose), Alignment.Center) {
            Icon(Icons.Filled.ArrowBack, "Back", tint = Color.White, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(10.dp))
        Text(title, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
    }
}

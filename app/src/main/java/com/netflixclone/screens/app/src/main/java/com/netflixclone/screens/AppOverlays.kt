package com.netflixclone.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Icon
import androidx.compose.material.LinearProgressIndicator
import androidx.compose.material.Switch
import androidx.compose.material.SwitchDefaults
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import coil.compose.AsyncImage
import com.netflixclone.data_models.Media
import com.netflixclone.plugins.*
import java.io.File

@Composable
internal fun DownloadsSheet(act: FragmentActivity, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val ver = DownloadStore.version
    val list = remember(ver) { DownloadStore.getAll(act) }
    val done = remember(list, ver) { list.filter { DownloadStore.isPlayableOffline(it) } }
    val totalSz = remember(done) { DownloadStore.formatSize(done.sumOf { DownloadStore.actualFileBytes(it) }) }

    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding()) {
        OverlayTopBar("Downloads", onClose)
        if (list.isNotEmpty()) {
            val qCnt = list.count { val p = DownloadStore.progressMap[it.key]; p?.status == "Queued" || (p == null && it.status == DownloadStore.ST_QUEUED) }
            val actCnt = list.count { val p = DownloadStore.progressMap[it.key]; (p != null && p.percent >= 0 && p.status != "Queued") || (p == null && it.status == DownloadStore.ST_DOWNLOADING) }
            val failCnt = list.count { val p = DownloadStore.progressMap[it.key]; (p != null && p.percent < 0) || (p == null && it.status == DownloadStore.ST_FAILED) }
            val meta = buildList {
                add("${done.size} offline${if (totalSz.isNotBlank()) " • $totalSz" else ""}")
                if (actCnt > 0) add("$actCnt active")
                if (qCnt > 0) add("$qCnt queued")
                if (failCnt > 0) add("$failCnt failed")
            }.joinToString("  •  ")
            Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text(meta, color = Color(0xFF9A9AA8), fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (failCnt > 0) Box(Modifier.clip(RoundedCornerShape(6.dp)).background(Color(0xFF282834)).clickable { DownloadStore.retryAllFailed(act) }.padding(horizontal = 9.dp, vertical = 4.dp)) {
                        Text("Retry Failed", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                    if (actCnt + qCnt > 1) Box(Modifier.clip(RoundedCornerShape(6.dp)).background(Color(0x2AE50914)).clickable { DownloadStore.cancelAllActive(act) }.padding(horizontal = 9.dp, vertical = 4.dp)) {
                        Text("Cancel All", color = Color(0xFFFF7A7A), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        if (list.isEmpty()) {
            Column(Modifier.fillMaxSize().padding(horizontal = 32.dp), Arrangement.Center, Alignment.CenterHorizontally) {
                Box(Modifier.size(116.dp).clip(CircleShape).background(Color(0xFF1A1A1A)), Alignment.Center) { NetflixDownloadIcon(Modifier.size(48.dp)) }
                Spacer(Modifier.height(24.dp))
                Text("Never be without Netflix", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                Spacer(Modifier.height(14.dp))
                Text("Download shows and movies so you'll never be without something to watch — even when you're offline.", color = Color(0xFF999999), fontSize = 15.sp, lineHeight = 22.sp, textAlign = TextAlign.Center)
                Spacer(Modifier.height(26.dp))
                Box(Modifier.clip(RoundedCornerShape(4.dp)).background(Color.White).clickable { onClose(); TabSignals.openTab(0) }.padding(horizontal = 28.dp, vertical = 14.dp)) {
                    Text("See What You Can Download", color = Color.Black, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        } else LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(list, key = { it.key }) { item ->
                val prog = DownloadStore.progressMap[item.key]
                val isQueued = prog?.status == "Queued" || (prog == null && item.status == DownloadStore.ST_QUEUED)
                val isActive = !isQueued && ((prog != null && prog.percent >= 0) || (prog == null && item.status == DownloadStore.ST_DOWNLOADING))
                val isBusy = isActive || isQueued
                val playable = remember(item, prog, ver) { !isBusy && DownloadStore.isPlayableOffline(item) }
                val isFailed = !isBusy && !playable
                val sz = remember(item, ver) { if (playable) DownloadStore.actualFileBytes(item) else 0L }
                val pct = prog?.percent?.coerceIn(0, 100) ?: 0
                val animFrac by animateFloatAsState(if (isActive) (pct / 100f).coerceIn(0.03f, 1f) else 0f, tween(280))
                var f by remember { mutableStateOf(false) }

                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(NightflixColors.Surface)
                        .border(if (f) 1.5.dp else 0.dp, if (f) Color.White else Color.Transparent, RoundedCornerShape(10.dp))
                        .onFocusChanged { f = it.isFocused }
                        .clickable {
                            when {
                                isQueued -> Toast.makeText(act, "Waiting in queue...", Toast.LENGTH_SHORT).show()
                                isActive -> Toast.makeText(act, prog?.status ?: "Downloading...", Toast.LENGTH_SHORT).show()
                                isFailed -> DownloadStore.retry(act, item)
                                else -> {
                                    val lbl = if (!item.episodeLabel.isNullOrBlank()) "${item.title} ${item.episodeLabel}" else item.title
                                    PlayerActivity.start(act, lbl, Uri.fromFile(File(item.localPath)).toString(), mediaId = item.mediaId, episodeLabel = item.episodeLabel, posterUrl = item.posterUrl, isSeries = item.isSeries)
                                }
                            }
                        }.padding(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.width(120.dp).height(68.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xFF1E1E28))) {
                            AsyncImage(rememberSizedImageReq(item.backdropUrl ?: item.posterUrl, 120.dp, 68.dp, allowRgb565 = true, crossfadeMs = 100), item.title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = BiasAlignment(0f, -0.35f))
                            Box(Modifier.align(Alignment.Center).size(30.dp).clip(CircleShape).background(Color(0xAA000000)).border(1.dp, Color.White, CircleShape), Alignment.Center) {
                                Icon(if (isFailed) Icons.Filled.Refresh else Icons.Filled.PlayArrow, null, tint = Color.White, modifier = Modifier.size(16.dp))
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(item.title, color = Color.White, fontSize = 14.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            val meta = listOfNotNull(item.episodeLabel, item.qualityLabel.ifBlank { null }, if (item.audioLabels.size > 1) "${item.audioLabels.size} Audio" else null, item.downloadedByProfileName.ifBlank { null }).joinToString("  •  ")
                            if (meta.isNotBlank()) Text(meta, color = Color(0xFFB4B4C2), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                            val sStr = DownloadStore.formatSize(prog?.bytes?.takeIf { it > 0L } ?: sz)
                            val statusLine = when {
                                isQueued -> "Queued • waiting..."
                                isActive -> listOfNotNull(prog?.status ?: "Starting...", sStr.ifBlank { null }).joinToString(" • ")
                                isFailed -> prog?.status?.takeIf { it.isNotBlank() } ?: item.errorMessage.ifBlank { "Failed — tap Retry" }
                                else -> listOfNotNull(sStr.ifBlank { null }, "Offline").joinToString(" • ")
                            }
                            Text(statusLine, color = if (isFailed) Color(0xFFFF6B6B) else if (playable) Color(0xFF46D369) else Color(0xFF9A9AA8), fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                        }
                        if (isFailed) Box(Modifier.padding(end = 4.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xFF282834)).clickable { DownloadStore.retry(act, item) }.padding(horizontal = 9.dp, vertical = 6.dp)) {
                            Text("Retry", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                        }
                        Box(Modifier.size(34.dp).clip(CircleShape).clickable { DownloadStore.remove(act, item.key) }, Alignment.Center) {
                            Icon(if (isBusy) Icons.Filled.Close else Icons.Filled.Delete, "Delete", tint = Color(0xFF9A9AA8), modifier = Modifier.size(19.dp))
                        }
                    }
                    if (isActive) {
                        Spacer(Modifier.height(8.dp))
                        if (pct == 0) LinearProgressIndicator(Modifier.fillMaxWidth().height(3.5.dp).clip(RoundedCornerShape(2.dp)), color = NightflixColors.Accent, backgroundColor = Color(0xFF282834))
                        else Box(Modifier.fillMaxWidth().height(3.5.dp).clip(RoundedCornerShape(2.dp)).background(Color(0xFF282834))) {
                            Box(Modifier.fillMaxHeight().fillMaxWidth(animFrac).background(NightflixColors.Accent))
                        }
                    } else if (isQueued) {
                        Spacer(Modifier.height(8.dp))
                        Box(Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)).background(Color(0xFF282834)))
                    }
                }
            }
        }
    }
}

@Composable
internal fun ProfileSettingsSheet(act: FragmentActivity, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val curDns = CloudStreamNetwork.dnsIndex
    val curJsDelivr = CloudStreamNetwork.jsDelivrEnabled
    val subSummary = remember(SubtitleStyleStore.sizeIdx, SubtitleStyleStore.themeIdx) { SubtitleStyleStore.summary(act) }
    var showSubDialog by remember { mutableStateOf(false) }
    var showBackupDialog by remember { mutableStateOf(false) }
    var showDnsSheet by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize().background(Color(0xB8000000)).clickable(onClick = onClose)) {
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                .background(NightflixColors.Sheet).border(0.8.dp, Color(0x28FFFFFF), RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                .navigationBarsPadding().clickable(enabled = false) {}
                .verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Box(Modifier.align(Alignment.CenterHorizontally).width(40.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color(0x44FFFFFF)))
            Spacer(Modifier.height(6.dp))
            SettingsRow(Icons.Outlined.Settings, "Extensions & Repositories", "Manage repositories & streaming sources") {
                onClose()
                act.startActivity(Intent(act, PluginsActivity::class.java))
                @Suppress("DEPRECATION") act.overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
            }
            SettingsRow(Icons.Filled.Edit, "Manage Profiles", "Add, edit, or delete user profiles") { TabSignals.activeOverlay = "manage_profiles" }
            SettingsRow(Icons.Filled.Person, "Switch Profile", "Active: ${ProfileStore.activeProfile.name}") { TabSignals.activeOverlay = "profile" }
            SettingsRow(Icons.Filled.Star, "Subtitle Appearance", subSummary) { showSubDialog = true }
            SettingsRow(Icons.Filled.Share, "Backup & Restore", "Export or import profiles, lists & repos") { showBackupDialog = true }
            SettingsRow(Icons.Filled.Lock, "DNS over HTTPS (ISP Bypass)", "Active: ${CloudStreamNetwork.DNS_NAMES[curDns]}") {
                showDnsSheet = true
            }
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Refresh, null, tint = Color.White, modifier = Modifier.size(22.dp))
                Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                    Text("GitHub jsDelivr Proxy", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Text("Speeds up GitHub repo downloads", color = Color(0xFF9A9AA8), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Switch(curJsDelivr, { CloudStreamNetwork.setJsDelivrProxy(act, it) }, colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = NightflixColors.Accent))
            }
            SettingsRow(Icons.Filled.Delete, "Clear Cache & History", "Reset network cache & watch history") {
                CloudStreamNetwork.clearHttpCache(act)
                WatchHistoryStore.clearActiveProfileHistory(act)
                TabSignals.myNetflixTick++; Toast.makeText(act, "Cache & history cleared", Toast.LENGTH_SHORT).show(); onClose()
            }
        }
    }

    if (showSubDialog) SubtitleAppearanceDialog(act) { showSubDialog = false }
    if (showBackupDialog) BackupRestoreDialog(act) { showBackupDialog = false }
    if (showDnsSheet) {
        NightflixOptionSheet(
            title = "DNS over HTTPS",
            subtitle = "Bypass ISP blocks & speed up provider requests",
            options = CloudStreamNetwork.DNS_NAMES,
            selectedIndex = curDns,
            onDismiss = { showDnsSheet = false }
        ) { idx ->
            CloudStreamNetwork.setDnsProvider(act, idx)
            Toast.makeText(act, "DNS set to ${CloudStreamNetwork.DNS_NAMES[idx]}", Toast.LENGTH_SHORT).show()
            showDnsSheet = false
        }
    }
}

@Composable
private fun SettingsRow(icon: ImageVector, title: String, sub: String, onClick: () -> Unit) {
    var f by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (f) Color(0x22FFFFFF) else Color.Transparent)
            .border(if (f) 1.5.dp else 0.dp, if (f) Color.White else Color.Transparent, RoundedCornerShape(12.dp))
            .onFocusChanged { f = it.isFocused }.clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(22.dp))
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(sub, color = Color(0xFF9A9AA8), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(Icons.Filled.KeyboardArrowRight, null, tint = Color(0xFF8E8E9A), modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun OverlayTopBar(title: String, onClose: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(54.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(38.dp).clip(CircleShape).clickable(onClick = onClose), Alignment.Center) { Icon(Icons.Filled.ArrowBack, "Back", tint = Color.White, modifier = Modifier.size(22.dp)) }
        Spacer(Modifier.width(10.dp))
        Text(title, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
    }
}

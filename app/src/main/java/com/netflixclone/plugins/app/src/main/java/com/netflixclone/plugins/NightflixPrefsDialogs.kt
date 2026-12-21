package com.netflixclone.plugins

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.launch

@Composable
internal fun SubtitleAppearanceDialog(act: FragmentActivity, onDismiss: () -> Unit) {
    LaunchedEffect(Unit) { SubtitleStyleStore.init(act) }
    val sIdx = SubtitleStyleStore.sizeIdx
    val tIdx = SubtitleStyleStore.themeIdx

    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null, onClick = onDismiss), Alignment.BottomCenter) {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                    .background(Color(0xFF15151E)).border(0.7.dp, Color(0x28FFFFFF), RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                    .clickable(remember { MutableInteractionSource() }, null) {}
                    .navigationBarsPadding().padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Text("Subtitle Appearance", color = Color.White, fontSize = 18.5.sp, fontWeight = FontWeight.Bold)
                    Box(Modifier.size(32.dp).clip(CircleShape).clickable(onClick = onDismiss), Alignment.Center) {
                        Icon(Icons.Filled.Close, "Close", tint = Color(0xFFA0A0AC), modifier = Modifier.size(20.dp))
                    }
                }

                Box(
                    Modifier.fillMaxWidth().height(92.dp).clip(RoundedCornerShape(10.dp))
                        .background(Brush.linearGradient(listOf(Color(0xFF1C2333), Color(0xFF0E0E14), Color(0xFF2B1418)))),
                    Alignment.BottomCenter
                ) {
                    val txtCol = if (tIdx == 3) Color(0xFFFFE047) else Color.White
                    val boxBg = if (tIdx == 2) Color(0xC2000000) else Color.Transparent
                    val shadow = if (tIdx == 2) null else Shadow(Color.Black, Offset(if (tIdx == 1) 0f else 2f, if (tIdx == 1) 0f else 2f), if (tIdx == 1) 8f else 4f)
                    Text(
                        "You either die a hero, or live long enough...",
                        style = TextStyle(color = txtCol, fontSize = (SubtitleStyleStore.SIZE_SP[sIdx] * 0.78f).sp, fontWeight = FontWeight.Bold, shadow = shadow, textAlign = TextAlign.Center),
                        modifier = Modifier.padding(10.dp).clip(RoundedCornerShape(4.dp)).background(boxBg).padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }

                Text("Text Size", color = Color(0xFFB8B8C4), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SubtitleStyleStore.SIZE_NAMES.forEachIndexed { i, lbl ->
                        val sel = i == sIdx
                        Box(
                            Modifier.weight(1f).height(36.dp).clip(RoundedCornerShape(8.dp))
                                .background(if (sel) Color.White else Color(0xFF24242E))
                                .clickable { SubtitleStyleStore.setSize(act, i) },
                            Alignment.Center
                        ) { Text(lbl.replace("Extra Large", "XL"), color = if (sel) Color.Black else Color.White, fontSize = 12.5.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium) }
                    }
                }

                Text("Style", color = Color(0xFFB8B8C4), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SubtitleStyleStore.THEME_NAMES.forEachIndexed { i, lbl ->
                        val sel = i == tIdx
                        Box(
                            Modifier.weight(1f).height(36.dp).clip(RoundedCornerShape(8.dp))
                                .background(if (sel) Color.White else Color(0xFF24242E))
                                .clickable { SubtitleStyleStore.setTheme(act, i) },
                            Alignment.Center
                        ) { Text(lbl.replace("Drop ", ""), color = if (sel) Color.Black else Color.White, fontSize = 12.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium, maxLines = 1) }
                    }
                }

                Box(Modifier.fillMaxWidth().height(42.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFFE50914)).clickable(onClick = onDismiss), Alignment.Center) {
                    Text("Done", color = Color.White, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
internal fun BackupRestoreDialog(act: FragmentActivity, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            val res = NightflixBackupManager.exportToUri(act, uri)
            busy = false
            res.onSuccess { Toast.makeText(act, it, Toast.LENGTH_LONG).show(); onDismiss() }
                .onFailure { Toast.makeText(act, "Backup failed: ${it.message}", Toast.LENGTH_LONG).show() }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            val res = NightflixBackupManager.importFromUri(act, uri)
            busy = false
            res.onSuccess { Toast.makeText(act, it, Toast.LENGTH_LONG).show(); onDismiss() }
                .onFailure { Toast.makeText(act, "Restore failed: ${it.message}", Toast.LENGTH_LONG).show() }
        }
    }

    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp).clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF16161E)).border(0.8.dp, Color(0x28FFFFFF), RoundedCornerShape(16.dp)).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text("Backup & Restore", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                Box(Modifier.size(30.dp).clip(CircleShape).clickable(onClick = onDismiss), Alignment.Center) {
                    Icon(Icons.Filled.Close, "Close", tint = Color(0xFFA0A0AC), modifier = Modifier.size(19.dp))
                }
            }
            Text(
                "Save or restore your profiles, Netflix icons, saved repositories, My List, Continue Watching, and subtitle preferences.",
                color = Color(0xFFA4A4B0), fontSize = 13.sp, lineHeight = 18.sp
            )
            if (busy) {
                Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), Alignment.Center) {
                    CircularProgressIndicator(color = Color(0xFFE50914), strokeWidth = 2.6.dp, modifier = Modifier.size(28.dp))
                }
            } else {
                Box(
                    Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(8.dp)).background(Color.White)
                        .clickable { runCatching { exportLauncher.launch("nightflix-backup.json") }.onFailure { Toast.makeText(act, "File picker unavailable", Toast.LENGTH_SHORT).show() } },
                    Alignment.Center
                ) { Text("Export Backup (.json)", color = Color.Black, fontSize = 14.5.sp, fontWeight = FontWeight.Bold) }

                Box(
                    Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF282834))
                        .border(0.7.dp, Color(0x33FFFFFF), RoundedCornerShape(8.dp))
                        .clickable { runCatching { importLauncher.launch(arrayOf("application/json", "text/*", "*/*")) }.onFailure { Toast.makeText(act, "File picker unavailable", Toast.LENGTH_SHORT).show() } },
                    Alignment.Center
                ) { Text("Restore from Backup", color = Color.White, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold) }
            }
        }
    }
}


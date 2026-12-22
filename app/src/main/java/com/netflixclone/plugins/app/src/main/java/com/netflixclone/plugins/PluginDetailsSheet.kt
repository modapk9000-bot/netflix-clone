package com.netflixclone.plugins

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Divider
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage

@Composable
internal fun ExtensionsFloatingStack(
    modifier: Modifier,
    activeSource: String?,
    expanded: Boolean,
    onSwitchSource: () -> Unit,
    onAddRepo: () -> Unit
) {
    Column(modifier.padding(end = 16.dp, bottom = 14.dp), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            Modifier.height(42.dp).shadow(12.dp, RoundedCornerShape(21.dp)).clip(RoundedCornerShape(21.dp))
                .background(Brush.verticalGradient(listOf(Color(0xEB26262F), Color(0xF516161C))))
                .border(0.8.dp, Color(0x36FFFFFF), RoundedCornerShape(21.dp))
                .clickable(onClick = onSwitchSource)
                .padding(horizontal = if (expanded) 14.dp else 11.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(Color(0xFFE50914)))
            AnimatedVisibility(visible = expanded) {
                Text(activeSource ?: "Switch Source", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(Icons.Filled.KeyboardArrowDown, "Switch Source", tint = Color(0xFFD0D0DA), modifier = Modifier.size(17.dp))
        }
        Row(
            Modifier.height(48.dp).shadow(14.dp, RoundedCornerShape(24.dp)).clip(RoundedCornerShape(24.dp))
                .background(Color.White).clickable(onClick = onAddRepo)
                .padding(horizontal = if (expanded) 18.dp else 13.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(Icons.Filled.Add, "Add repository", tint = Color.Black, modifier = Modifier.size(21.dp))
            AnimatedVisibility(visible = expanded) {
                Text("Add repository", color = Color.Black, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
internal fun PluginDetailsSheet(
    ctx: Context, item: RepoPluginItem, repoUrl: String?, isInstalled: Boolean, hasSettings: Boolean,
    onDismiss: () -> Unit, onInstall: () -> Unit, onRemove: () -> Unit, onSettings: () -> Unit
) {
    val (statusLabel, statusColor) = when (item.status) {
        0 -> "Down" to Color(0xFFE50914)
        2 -> "Slow" to Color(0xFFF59E0B)
        3 -> "Beta" to Color(0xFF60A5FA)
        else -> "Working" to Color(0xFF46D369)
    }
    val sizeText = if (item.fileSize > 0L) "${(item.fileSize / 1024L).coerceAtLeast(1L)} kB" else null
    val authorsText = item.authors.filter { it.isNotBlank() }.joinToString(", ").ifBlank { null }
    val typesText = item.tvTypes.filter { it.isNotBlank() }.joinToString(", ").ifBlank { null }
    val browserUrl = remember(item, repoUrl) { resolveBrowserUrl(item.repositoryUrl, item.url, repoUrl) }

    Dialog(onDismiss, DialogProperties(dismissOnBackPress = true, dismissOnClickOutside = true, usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null, onClick = onDismiss), Alignment.BottomCenter) {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                    .background(Color(0xFF141418)).border(0.7.dp, Color(0x24FFFFFF), RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                    .clickable(remember { MutableInteractionSource() }, null) {}
                    .navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 14.dp)
            ) {
                Box(Modifier.align(Alignment.CenterHorizontally).width(40.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color(0x44FFFFFF)))
                Spacer(Modifier.height(16.dp))

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Box(Modifier.size(54.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF1E1E26)), Alignment.Center) {
                        if (!item.iconUrl.isNullOrBlank()) AsyncImage(rememberSizedImageReq(item.iconUrl, 54.dp, 54.dp, allowRgb565 = false, crossfadeMs = 100), item.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        else Icon(Icons.Filled.PlayArrow, null, tint = Color.White, modifier = Modifier.size(26.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(item.name, color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                Box(Modifier.size(7.dp).clip(CircleShape).background(statusColor))
                                Text(statusLabel, color = statusColor, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                            Text("•  v${item.version}", color = Color(0xFF9E9EA8), fontSize = 12.sp)
                            if (isInstalled) Text("•  Installed", color = Color(0xFF46D369), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                if (item.description.isNotBlank()) {
                    Spacer(Modifier.height(14.dp))
                    Text(item.description, color = Color(0xFFD6D6E0), fontSize = 13.5.sp, lineHeight = 19.sp)
                }

                Spacer(Modifier.height(14.dp))
                Divider(color = Color(0x18FFFFFF), thickness = 0.6.dp)
                Spacer(Modifier.height(10.dp))

                authorsText?.let { DetailMetaRow("Authors", it) }
                DetailMetaRow("Version", "v${item.version}")
                sizeText?.let { DetailMetaRow("Size", it) }
                item.language?.takeIf { it.isNotBlank() }?.let { DetailMetaRow("Language", it.uppercase()) }
                typesText?.let { DetailMetaRow("Supported", it) }

                Spacer(Modifier.height(16.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(8.dp))
                            .background(if (isInstalled) Color(0x2AE50914) else Color.White)
                            .border(if (isInstalled) 0.8.dp else 0.dp, if (isInstalled) Color(0x66E50914) else Color.Transparent, RoundedCornerShape(8.dp))
                            .clickable { onDismiss(); if (isInstalled) onRemove() else onInstall() },
                        Alignment.Center
                    ) { Text(if (isInstalled) "Uninstall" else "Install", color = if (isInstalled) Color(0xFFFF6B6B) else Color.Black, fontSize = 14.5.sp, fontWeight = FontWeight.Bold) }
                    if (isInstalled && hasSettings) {
                        Box(Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF282832)).clickable { onDismiss(); onSettings() }, Alignment.Center) {
                            Icon(Icons.Filled.Settings, "Settings", tint = Color.White, modifier = Modifier.size(20.dp))
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.weight(1f).height(42.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF24242C)).clickable(onClick = onDismiss), Alignment.Center) {
                        Text("Dismiss", color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                    if (!browserUrl.isNullOrBlank()) {
                        Box(
                            Modifier.weight(1f).height(42.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF24242C))
                                .clickable {
                                    onDismiss()
                                    if (runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(browserUrl))) }.isFailure) Toast.makeText(ctx, "No browser found", Toast.LENGTH_SHORT).show()
                                },
                            Alignment.Center
                        ) { Text("Open In Browser", color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold) }
                    }
                }
                Spacer(Modifier.height(6.dp))
            }
        }
    }
}

@Composable
private fun DetailMetaRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), Arrangement.SpaceBetween, Alignment.Top) {
        Text(label, color = Color(0xFF8E8E98), fontSize = 13.sp, modifier = Modifier.width(92.dp))
        Text(value, color = Color(0xFFE6E6EE), fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
    }
}

private fun resolveBrowserUrl(explicitRepo: String?, pluginUrl: String, savedRepoUrl: String?): String? {
    explicitRepo?.trim()?.takeIf { it.startsWith("http", true) }?.let { return it }
    val src = savedRepoUrl?.takeIf { it.startsWith("http", true) } ?: pluginUrl
    val ghRaw = Regex("^https://raw\\.githubusercontent\\.com/([^/]+)/([^/]+)/", RegexOption.IGNORE_CASE).find(src)
    if (ghRaw != null) return "https://github.com/${ghRaw.groupValues[1]}/${ghRaw.groupValues[2]}"
    val jsDelivr = Regex("^https://cdn\\.jsdelivr\\.net/gh/([^/]+)/([^@/]+)", RegexOption.IGNORE_CASE).find(src)
    if (jsDelivr != null) return "https://github.com/${jsDelivr.groupValues[1]}/${jsDelivr.groupValues[2]}"
    return src.takeIf { it.startsWith("http", true) }
}

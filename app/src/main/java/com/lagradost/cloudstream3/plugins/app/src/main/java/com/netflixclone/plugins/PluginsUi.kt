package com.netflixclone.plugins

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.netflixclone.screens.NetflixDownloadIcon
import java.io.File

internal val EXT_CATEGORIES = listOf("All", "Movies", "Shows", "Anime", "Asian Drama", "Others")

@Composable
internal fun ExtensionsTopBar(
    title: String, padX: Dp, isRepoDetail: Boolean, hideMenu: Boolean, langActive: Boolean,
    onBack: () -> Unit, onOpenLangFilter: () -> Unit, onDownloadAll: () -> Unit,
    onDeleteAllRepoPlugins: () -> Unit, onOpenInstalled: () -> Unit,
    onOpenProviderTest: () -> Unit, onUpdateManual: () -> Unit
) {
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = padX), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.weight(1f)) {
            ExtIconBtn(onBack) { Icon(Icons.Filled.ArrowBack, "Back", tint = Color.White, modifier = Modifier.size(22.dp)) }
            Text(title, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (isRepoDetail) {
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                ExtIconBtn(onOpenLangFilter) { GlobeIcon(if (langActive) Color(0xFFE50914) else Color.White) }
                ExtIconBtn(onDownloadAll) { NetflixDownloadIcon(Modifier.size(20.dp)) }
                ExtIconBtn(onDeleteAllRepoPlugins) { Icon(Icons.Outlined.Delete, "Delete all", tint = Color.White, modifier = Modifier.size(21.dp)) }
            }
        } else if (!hideMenu) {
            Box {
                ExtIconBtn({ menu = true }) { Icon(Icons.Filled.MoreVert, "Menu", tint = Color.White, modifier = Modifier.size(22.dp)) }
                DropdownMenu(menu, { menu = false }, modifier = Modifier.background(Color(0xFF1A1A1F))) {
                    DropdownMenuItem(onClick = { menu = false; onOpenInstalled() }) {
                        Text("Installed plugins", color = Color.White, fontSize = 14.5.sp, fontWeight = FontWeight.Medium)
                    }
                    DropdownMenuItem(onClick = { menu = false; onOpenProviderTest() }) {
                        Text("Provider test", color = Color.White, fontSize = 14.5.sp, fontWeight = FontWeight.Medium)
                    }
                    DropdownMenuItem(onClick = { menu = false; onUpdateManual() }) {
                        Text("Update plugins manually", color = Color.White, fontSize = 14.5.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
    }
}

@Composable
internal fun ExtensionsSearchBar(padX: Dp, query: String, onQuery: (String) -> Unit) {
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    var focused by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = padX, vertical = 6.dp).height(44.dp)
            .clip(RoundedCornerShape(10.dp)).background(Color(0xFF1C1C20))
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (focused || query.isNotEmpty()) {
            Icon(
                Icons.Filled.ArrowBack, "Close search", tint = Color.White,
                modifier = Modifier.size(20.dp).clickable { onQuery(""); focus.clearFocus(); keyboard?.hide() }
            )
        } else {
            Icon(Icons.Filled.Search, null, tint = Color(0xFF8E8E98), modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f).fillMaxHeight(), Alignment.CenterStart) {
            if (query.isEmpty()) Text("Search", color = Color(0xFF8E8E98), fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            BasicTextField(
                value = query, onValueChange = onQuery, singleLine = true,
                textStyle = TextStyle(color = Color.White, fontSize = 15.sp),
                cursorBrush = SolidColor(Color.White),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focus.clearFocus(); keyboard?.hide() }),
                modifier = Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused }
            )
        }
        if (query.isNotEmpty()) Icon(Icons.Filled.Close, "Clear", tint = Color(0xFFB8B8C2), modifier = Modifier.size(19.dp).clickable { onQuery("") })
    }
}

@Composable
internal fun CategoryFilterRow(padX: Dp, selected: String, onSelect: (String) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = padX, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(EXT_CATEGORIES) { cat ->
            val sel = cat == selected; var f by remember { mutableStateOf(false) }
            Box(
                Modifier.height(34.dp).graphicsLayer { val s = if (f) 1.05f else 1f; scaleX = s; scaleY = s }
                    .clip(RoundedCornerShape(50))
                    .background(if (sel) Color.White else Color(0x22FFFFFF))
                    .border(if (f) 1.6.dp else 0.7.dp, if (f) Color.White else Color(0x2EFFFFFF), RoundedCornerShape(50))
                    .onFocusChanged { f = it.isFocused }.clickable { onSelect(cat) }.padding(horizontal = 14.dp),
                Alignment.Center
            ) { Text(cat, color = if (sel) Color.Black else Color.White, fontSize = 12.5.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium) }
        }
    }
}

@Composable
internal fun RepoListCard(repo: SavedRepo, dlCount: Int, totCount: Int, onOpen: () -> Unit, onRemove: () -> Unit) {
    var f by remember { mutableStateOf(false) }
    val hasErr = !repo.loadError.isNullOrBlank()
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                .background(if (f) Color(0x1EFFFFFF) else Color.Transparent)
                .border(if (f) 1.5.dp else 0.dp, if (f) Color.White else Color.Transparent, RoundedCornerShape(10.dp))
                .onFocusChanged { f = it.isFocused }.clickable(onClick = onOpen).padding(vertical = 12.dp, horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF1A1A20)), Alignment.Center) {
                if (!repo.iconUrl.isNullOrBlank()) AsyncImage(rememberSizedImageReq(repo.iconUrl, 44.dp, 44.dp, allowRgb565 = false, crossfadeMs = 100), repo.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                else Icon(if (hasErr) Icons.Filled.Warning else Icons.Filled.Star, null, tint = if (hasErr) Color(0xFFF59E0B) else Color(0xFFD0D0DA), modifier = Modifier.size(21.dp))
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f).padding(end = 8.dp)) {
                Text(repo.name, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val sub = if (totCount > 0) "Downloaded: $dlCount/$totCount" else if (dlCount > 0) "Downloaded: $dlCount" else "Tap to browse"
                Text(sub, color = Color(0xFFA0A0AC), fontSize = 12.5.sp, modifier = Modifier.padding(top = 2.dp))
                val desc = if (hasErr) "Could not load: ${repo.loadError}" else repo.description
                if (desc.isNotBlank()) Text(desc, color = if (hasErr) Color(0xFFF59E0B) else Color(0xFF7C7C88), fontSize = 12.5.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
            }
            ExtIconBtn(onRemove) { Icon(Icons.Outlined.Delete, "Remove Repo", tint = Color(0xFFA8A8B4), modifier = Modifier.size(20.dp)) }
        }
        Divider(color = Color(0x16FFFFFF), thickness = 0.5.dp)
    }
}

@Composable
internal fun RepoPluginCard(
    item: RepoPluginItem, isDone: Boolean, hasSettings: Boolean,
    onOpenDetails: () -> Unit, onSettings: () -> Unit, onInstall: () -> Unit, onRemove: () -> Unit
) {
    var f by remember { mutableStateOf(false) }
    val meta = remember(item, isDone) {
        buildList {
            item.language?.takeIf { it.isNotBlank() }?.let { add(it.uppercase()) }
            add("v${item.version}")
            if (item.fileSize > 0L) add("${(item.fileSize / 1024L).coerceAtLeast(1L)} kB")
            if (isDone) add("Installed")
        }.joinToString("  •  ")
    }
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                .background(if (f) Color(0x1EFFFFFF) else Color.Transparent)
                .border(if (f) 1.5.dp else 0.dp, if (f) Color.White else Color.Transparent, RoundedCornerShape(10.dp))
                .onFocusChanged { f = it.isFocused }.clickable(onClick = onOpenDetails).padding(vertical = 11.dp, horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF1A1A20)), Alignment.Center) {
                if (!item.iconUrl.isNullOrBlank()) AsyncImage(rememberSizedImageReq(item.iconUrl, 44.dp, 44.dp, allowRgb565 = false, crossfadeMs = 100), item.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                else Icon(Icons.Filled.PlayArrow, null, tint = if (isDone) Color.White else Color(0xFF9A9AA8), modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f).padding(end = 6.dp)) {
                Text(item.name, color = Color.White, fontSize = 15.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(meta, color = if (isDone) Color(0xFF46D369) else Color(0xFF9E9EA8), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                if (item.description.isNotBlank()) Text(item.description, color = Color(0xFF7C7C88), fontSize = 12.5.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
            }
            if (isDone && hasSettings) {
                ExtIconBtn(onSettings) { Icon(Icons.Filled.Settings, "Plugin settings", tint = Color.White, modifier = Modifier.size(20.dp)) }
            }
            ExtIconBtn({ if (isDone) onRemove() else onInstall() }) {
                if (isDone) Icon(Icons.Outlined.Delete, "Remove", tint = Color.White, modifier = Modifier.size(21.dp))
                else NetflixDownloadIcon(Modifier.size(20.dp))
            }
        }
        Divider(color = Color(0x16FFFFFF), thickness = 0.5.dp)
    }
}

@Composable
internal fun InstalledPluginRow(
    plugin: InstalledPlugin, isActive: Boolean,
    onSelect: () -> Unit, onToggle: (Boolean) -> Unit, onDelete: () -> Unit
) {
    var f by remember { mutableStateOf(false) }
    val sizeKb = remember(plugin.filePath) { runCatching { (File(plugin.filePath).length() / 1024L).coerceAtLeast(1L) }.getOrDefault(0L) }
    val meta = remember(plugin, isActive, sizeKb) {
        buildList {
            add("v${plugin.version}")
            if (sizeKb > 0L) add("$sizeKb kB")
            if (plugin.isUtility) add("Utility")
            else if (isActive) add("Active source")
            else if (!plugin.enabled) add("Disabled")
        }.joinToString("  •  ")
    }
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                .background(if (f) Color(0x1EFFFFFF) else Color.Transparent)
                .border(if (f) 1.5.dp else 0.dp, if (f) Color.White else Color.Transparent, RoundedCornerShape(10.dp))
                .onFocusChanged { f = it.isFocused }.clickable(enabled = !plugin.isUtility, onClick = onSelect)
                .padding(vertical = 11.dp, horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(42.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF1A1A20)), Alignment.Center) {
                Icon(if (plugin.isUtility) Icons.Filled.Build else Icons.Filled.PlayArrow, null, tint = if (isActive) Color(0xFFE50914) else Color(0xFFC8C8D4), modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f).padding(end = 6.dp)) {
                Text(plugin.name, color = Color.White, fontSize = 15.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(meta, color = if (isActive) Color(0xFF46D369) else Color(0xFF9E9EA8), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                if (plugin.mainUrl.isNotBlank()) Text(plugin.mainUrl, color = Color(0xFF7C7C88), fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
            }
            if (!plugin.isUtility) {
                Switch(
                    checked = plugin.enabled,
                    onCheckedChange = onToggle,
                    colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = Color(0xFFE50914), uncheckedThumbColor = Color(0xFF9E9EA8), uncheckedTrackColor = Color(0xFF2E2E36))
                )
            }
            ExtIconBtn(onDelete) { Icon(Icons.Outlined.Delete, "Remove", tint = Color(0xFFA8A8B4), modifier = Modifier.size(20.dp)) }
        }
        Divider(color = Color(0x16FFFFFF), thickness = 0.5.dp)
    }
}

@Composable
internal fun ExtensionsStatsBar(padX: Dp, dlCount: Int, disCount: Int, notDlCount: Int) {
    Column(Modifier.fillMaxWidth().background(Color.Black)) {
        Divider(color = Color(0x1EFFFFFF), thickness = 0.5.dp)
        Column(Modifier.fillMaxWidth().padding(horizontal = padX, vertical = 10.dp)) {
            val sum = (dlCount + disCount + notDlCount).coerceAtLeast(1)
            Row(Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)).background(Color(0xFF26262E))) {
                if (dlCount > 0) Box(Modifier.fillMaxHeight().weight(dlCount.toFloat() / sum).background(Color(0xFFE50914)))
                if (disCount > 0) Box(Modifier.fillMaxHeight().weight(disCount.toFloat() / sum).background(Color(0xFF6E6E7C)))
                if (notDlCount > 0) Box(Modifier.fillMaxHeight().weight(notDlCount.toFloat() / sum).background(Color(0xFF26262E)))
            }
            Spacer(Modifier.height(7.dp))
            Text(
                "$dlCount Installed   •   $disCount Disabled   •   $notDlCount Available",
                color = Color(0xFF9E9EA8), fontSize = 11.5.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun ExtIconBtn(onClick: () -> Unit, content: @Composable () -> Unit) {
    var f by remember { mutableStateOf(false) }
    Box(
        Modifier.size(38.dp).graphicsLayer { val s = if (f) 1.08f else 1f; scaleX = s; scaleY = s }
            .clip(CircleShape).background(if (f) Color(0x36FFFFFF) else Color.Transparent)
            .border(if (f) 1.6.dp else 0.dp, if (f) Color.White else Color.Transparent, CircleShape)
            .onFocusChanged { f = it.isFocused }.clickable(onClick = onClick),
        Alignment.Center
    ) { content() }
}

@Composable
private fun GlobeIcon(tint: Color) {
    Canvas(Modifier.size(20.dp)) {
        val sw = 1.6.dp.toPx(); val r = size.minDimension / 2f - sw
        drawCircle(tint, r, center, style = Stroke(sw))
        drawOval(tint, Offset(center.x - r * 0.45f, center.y - r), Size(r * 0.9f, r * 2f), style = Stroke(sw))
        drawLine(tint, Offset(center.x - r, center.y), Offset(center.x + r, center.y), sw)
    }
}

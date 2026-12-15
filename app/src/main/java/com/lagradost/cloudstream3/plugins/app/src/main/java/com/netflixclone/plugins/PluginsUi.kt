package com.netflixclone.plugins

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.netflixclone.screens.NetflixDownloadIcon
import kotlinx.coroutines.delay

@Composable
internal fun ExtensionsTopBar(
    title: String, padX: Dp, isRepoDetail: Boolean, showInstalled: Boolean, installedCount: Int,
    onBack: () -> Unit, onDownloadAll: () -> Unit, onToggleInstalled: () -> Unit, onPickCs3: () -> Unit
) {
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = padX), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.weight(1f)) {
            Box(Modifier.size(38.dp).clip(CircleShape).clickable(onClick = onBack), Alignment.Center) {
                Icon(Icons.Filled.ArrowBack, "Back", tint = Color.White, modifier = Modifier.size(22.dp))
            }
            Text(title, color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (isRepoDetail) {
            Box(Modifier.size(38.dp).clip(CircleShape).clickable(onClick = onDownloadAll), Alignment.Center) { NetflixDownloadIcon(Modifier.size(21.dp)) }
        } else {
            Box {
                Box(Modifier.size(38.dp).clip(CircleShape).clickable { menu = true }, Alignment.Center) {
                    Icon(Icons.Filled.MoreVert, "Menu", tint = Color.White, modifier = Modifier.size(22.dp))
                }
                DropdownMenu(menu, { menu = false }, modifier = Modifier.background(Color(0xFF1A1A24))) {
                    DropdownMenuItem(onClick = { menu = false; onToggleInstalled() }) {
                        Text(if (showInstalled) "Show Repositories" else "Installed Plugins ($installedCount)", color = Color.White, fontSize = 14.sp)
                    }
                    DropdownMenuItem(onClick = { menu = false; onPickCs3() }) { Text("Install local .cs3 file", color = Color.White, fontSize = 14.sp) }
                }
            }
        }
    }
}

@Composable
internal fun ExtensionsSearchPill(padX: Dp, query: String, onQuery: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = padX, vertical = 6.dp).height(46.dp)
            .clip(RoundedCornerShape(24.dp)).background(Color(0xFF14141A)).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Filled.Search, null, tint = Color(0xFF8C8C98), modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f).fillMaxHeight(), Alignment.CenterStart) {
            if (query.isEmpty()) Text("Search...", color = Color(0xFF8C8C98), fontSize = 15.sp)
            BasicTextField(
                value = query,
                onValueChange = onQuery,
                singleLine = true,
                textStyle = TextStyle(color = Color.White, fontSize = 15.sp),
                cursorBrush = SolidColor(Color.White),
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (query.isNotEmpty()) Icon(Icons.Filled.Close, "Clear", tint = Color(0xFF9A9AA8), modifier = Modifier.size(18.dp).clickable { onQuery("") })
    }
}

@Composable
internal fun RepoListRow(repo: SavedRepo, dlCount: Int, totCount: Int, onOpen: () -> Unit, onRemove: () -> Unit) {
    var f by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (f) Color(0xFF1C1C26) else Color.Transparent)
            .border(if (f) 1.5.dp else 0.dp, if (f) Color.White else Color.Transparent, RoundedCornerShape(12.dp))
            .onFocusChanged { f = it.isFocused }.clickable(onClick = onOpen).padding(vertical = 6.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(Color(0xFF181822)), Alignment.Center) {
            if (!repo.iconUrl.isNullOrBlank()) AsyncImage(repo.iconUrl, repo.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else Icon(Icons.Filled.Build, null, tint = Color(0xFFD0D0DC), modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f).padding(end = 10.dp)) {
            Text(repo.name, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("Downloaded: $dlCount/$totCount", color = Color(0xFF9A9AA8), fontSize = 12.5.sp, modifier = Modifier.padding(top = 2.dp))
            if (repo.description.isNotBlank()) Text(repo.description, color = Color(0xFF8C8C98), fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
        }
        Box(Modifier.size(36.dp).clip(CircleShape).clickable(onClick = onRemove), Alignment.Center) {
            Icon(Icons.Outlined.Delete, "Remove Repo", tint = Color.White, modifier = Modifier.size(21.dp))
        }
    }
}

@Composable
internal fun RepoPluginRow(item: RepoPluginItem, isDone: Boolean, onInstall: () -> Unit, onRemove: () -> Unit) {
    var f by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (f) Color(0xFF1E1E28) else Color.Transparent)
            .border(if (f) 1.5.dp else 0.dp, if (f) Color.White else Color.Transparent, RoundedCornerShape(12.dp))
            .onFocusChanged { f = it.isFocused }.clickable { if (isDone) onRemove() else onInstall() }.padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF181822)), Alignment.Center) {
            Icon(Icons.Filled.Star, null, tint = if (isDone) Color(0xFF46D369) else Color(0xFFB8B8C6), modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f).padding(end = 10.dp)) {
            Text(item.name, color = Color.White, fontSize = 15.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("v${item.version}" + if (isDone) "  •  Installed" else "", color = if (isDone) Color(0xFF46D369) else Color(0xFF9A9AA8), fontSize = 12.sp)
            if (item.description.isNotBlank()) Text(item.description, color = Color(0xFF8C8C98), fontSize = 12.5.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
        }
        Box(Modifier.size(38.dp).clip(CircleShape).clickable { if (isDone) onRemove() else onInstall() }, Alignment.Center) {
            if (isDone) Icon(Icons.Outlined.Delete, "Remove", tint = Color.White, modifier = Modifier.size(22.dp))
            else NetflixDownloadIcon(Modifier.size(20.dp))
        }
    }
}

@Composable
internal fun ExtensionsStatsBar(padX: Dp, dlCount: Int, disCount: Int, notDlCount: Int) {
    Column(Modifier.fillMaxWidth().background(Color(0xFF0A0A0F)).padding(horizontal = padX, vertical = 10.dp)) {
        Text("Extensions", color = Color.White, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        val sum = (dlCount + disCount + notDlCount).coerceAtLeast(1)
        Row(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(Color(0xFF3E3E48))) {
            if (dlCount > 0) Box(Modifier.fillMaxHeight().weight(dlCount.toFloat() / sum).background(Color.White))
            if (disCount > 0) Box(Modifier.fillMaxHeight().weight(disCount.toFloat() / sum).background(Color(0xFF3B82F6)))
            if (notDlCount > 0) Box(Modifier.fillMaxHeight().weight(notDlCount.toFloat() / sum).background(Color(0xFF6E6E78)))
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            StatLegend(Color.White, "Downloaded: $dlCount")
            StatLegend(Color(0xFF3B82F6), "Disabled: $disCount")
            StatLegend(Color(0xFF7A7A86), "Not downloaded: $notDlCount")
        }
    }
}

@Composable
private fun StatLegend(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(Modifier.size(8.dp).clip(RoundedCornerShape(2.dp)).background(color))
        Text(label, color = Color(0xFFB8B8C6), fontSize = 11.5.sp, maxLines = 1)
    }
}

@Composable
internal fun AddRepoModal(onDismiss: () -> Unit, onSubmit: (String) -> Unit, onPickCs3: () -> Unit) {
    var input by remember { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    LaunchedEffect(Unit) {
        delay(120L)
        runCatching { focusRequester.requestFocus() }
        keyboard?.show()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(dismissOnBackPress = true, dismissOnClickOutside = true, usePlatformDefaultWidth = false)
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 22.dp).clip(RoundedCornerShape(20.dp))
                .background(Color(0xFF14141C)).border(0.8.dp, Color(0x28FFFFFF), RoundedCornerShape(20.dp))
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text("Add repository", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.SemiBold)
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                singleLine = true,
                placeholder = { Text("Repository URL or Shortcode", color = Color(0xFF8C8C98), fontSize = 15.sp) },
                textStyle = TextStyle(color = Color.White, fontSize = 15.sp),
                shape = RoundedCornerShape(12.dp),
                colors = TextFieldDefaults.outlinedTextFieldColors(
                    textColor = Color.White,
                    cursorColor = Color.White,
                    focusedBorderColor = Color.White,
                    unfocusedBorderColor = Color(0x88FFFFFF),
                    placeholderColor = Color(0xFF8C8C98),
                    backgroundColor = Color(0xFF0B0B10)
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = {
                    keyboard?.hide()
                    if (input.isNotBlank()) onSubmit(input)
                }),
                trailingIcon = if (input.isNotEmpty()) {
                    {
                        IconButton(onClick = { input = "" }) {
                            Icon(Icons.Filled.Close, "Clear", tint = Color(0xFF9A9AA8), modifier = Modifier.size(18.dp))
                        }
                    }
                } else null,
                modifier = Modifier.fillMaxWidth().focusRequester(focusRequester)
            )
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
                Box(Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(22.dp)).background(Color(0xFF22222C)).clickable(onClick = onDismiss), Alignment.Center) {
                    Text("Cancel", color = Color.White, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
                }
                Box(
                    Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(22.dp)).background(Color.White)
                        .clickable { keyboard?.hide(); onSubmit(input) },
                    Alignment.Center
                ) {
                    Text("Add repository", color = Color.Black, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                }
            }
            Text("Or install a local .cs3 file", color = Color(0xFF9A9AA8), fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().clickable(onClick = onPickCs3).padding(top = 2.dp))
        }
    }
}

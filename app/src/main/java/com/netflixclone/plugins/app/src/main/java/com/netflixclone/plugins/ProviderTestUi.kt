package com.netflixclone.plugins

import android.view.WindowManager
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageRequest
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first

enum class ProviderTestStatus { NO_DATA, RUNNING, PASSED, WARNING, FAILED }

data class ProviderTestEntry(
    val name: String,
    val status: ProviderTestStatus = ProviderTestStatus.NO_DATA,
    val detail: String = "Not tested yet",
    val durationMs: Long = 0L
)

@Composable
internal fun AddRepoDialog(onDismiss: () -> Unit, onSubmit: (String) -> Unit) {
    var input by remember { mutableStateOf("") }
    val focusReq = remember { FocusRequester() }
    val kb = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    val clipboard = LocalClipboardManager.current
    val canSubmit = input.trim().isNotEmpty()

    fun close() { focus.clearFocus(); kb?.hide(); onDismiss() }
    fun submit() { val c = input.trim(); if (c.isEmpty()) return; focus.clearFocus(); kb?.hide(); onSubmit(c) }

    Dialog(::close, DialogProperties(dismissOnBackPress = true, dismissOnClickOutside = true, usePlatformDefaultWidth = false)) {
        val view = LocalView.current
        val winInfo = LocalWindowInfo.current
        val dlgWin = (view.parent as? DialogWindowProvider)?.window ?: (view as? DialogWindowProvider)?.window

        DisposableEffect(dlgWin) {
            dlgWin?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE or WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            onDispose {}
        }
        LaunchedEffect(winInfo) {
            runCatching { focusReq.requestFocus() }
            snapshotFlow { winInfo.isWindowFocused }.first { it }
            withFrameNanos { }
            runCatching { focusReq.requestFocus() }
            kb?.show()
        }

        Column(
            Modifier.fillMaxWidth().padding(horizontal = 22.dp).verticalScroll(rememberScrollState())
                .clip(RoundedCornerShape(16.dp)).background(Color(0xFF16161B))
                .border(0.7.dp, Color(0x28FFFFFF), RoundedCornerShape(16.dp)).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text("Add repository", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            OutlinedTextField(
                value = input, onValueChange = { input = it }, singleLine = true,
                placeholder = { Text("Repository URL or shortcode", color = Color(0xFF8E8E98), fontSize = 14.5.sp) },
                textStyle = TextStyle(color = Color.White, fontSize = 15.sp), shape = RoundedCornerShape(10.dp),
                colors = TextFieldDefaults.outlinedTextFieldColors(
                    textColor = Color.White, cursorColor = Color(0xFFE50914),
                    focusedBorderColor = Color(0xCCFFFFFF), unfocusedBorderColor = Color(0x38FFFFFF),
                    placeholderColor = Color(0xFF8E8E98), backgroundColor = Color(0xFF0C0C10)
                ),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrect = false, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submit() }),
                trailingIcon = {
                    if (input.isNotEmpty()) {
                        IconButton(onClick = { input = "" }) { Icon(Icons.Filled.Close, "Clear", tint = Color(0xFF9A9AA8), modifier = Modifier.size(18.dp)) }
                    } else {
                        Text(
                            "Paste", color = Color(0xFFE0E0E8), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(end = 6.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xFF23232C))
                                .clickable {
                                    clipboard.getText()?.text?.trim()?.takeIf { it.isNotEmpty() }?.let {
                                        input = it; runCatching { focusReq.requestFocus() }
                                    }
                                }.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth().focusRequester(focusReq)
            )
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
                Box(Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF282830)).clickable { close() }, Alignment.Center) {
                    Text("Cancel", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
                Box(
                    Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(8.dp))
                        .background(if (canSubmit) Color.White else Color(0xFF34343E))
                        .clickable(enabled = canSubmit) { submit() },
                    Alignment.Center
                ) { Text("Add repository", color = if (canSubmit) Color.Black else Color(0xFF90909C), fontSize = 14.sp, fontWeight = FontWeight.Bold) }
            }
        }
    }
}

@Composable
internal fun SourceSwitcherSheet(
    plugins: List<InstalledPlugin>,
    activeName: String?,
    onDismiss: () -> Unit,
    onSelect: (InstalledPlugin) -> Unit,
    onToggle: (InstalledPlugin, Boolean) -> Unit,
    onDelete: (InstalledPlugin) -> Unit
) {
    val sources = remember(plugins) { plugins.filter { !it.isUtility } }
    Dialog(onDismiss, DialogProperties(dismissOnBackPress = true, dismissOnClickOutside = true, usePlatformDefaultWidth = false)) {
        Box(
            Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null, onClick = onDismiss),
            Alignment.BottomCenter
        ) {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                    .background(Color(0xFF141418)).border(0.7.dp, Color(0x22FFFFFF), RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                    .clickable(remember { MutableInteractionSource() }, null) {}
                    .navigationBarsPadding().padding(horizontal = 18.dp, vertical = 14.dp)
            ) {
                Box(Modifier.align(Alignment.CenterHorizontally).width(40.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color(0x44FFFFFF)))
                Spacer(Modifier.height(14.dp))
                Text("Switch Home Source", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                Text("Choose which plugin powers Home, New & Hot, and Search", color = Color(0xFF8E8E98), fontSize = 12.5.sp, modifier = Modifier.padding(top = 3.dp, bottom = 12.dp))
                if (sources.isEmpty()) {
                    Text("No streaming plugins installed yet. Add a repository and install a plugin first.", color = Color(0xFF9E9EA8), fontSize = 13.5.sp, modifier = Modifier.padding(vertical = 18.dp))
                } else {
                    LazyColumn(Modifier.heightIn(max = 360.dp)) {
                        items(sources, key = { it.id }) { p ->
                            val isActive = p.enabled && p.name.equals(activeName, true)
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                                    .background(if (isActive) Color(0x1EFFFFFF) else Color.Transparent)
                                    .clickable { onSelect(p) }.padding(horizontal = 10.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(Modifier.size(8.dp).clip(CircleShape).background(if (isActive) Color(0xFFE50914) else Color(0x33FFFFFF)))
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text(p.name, color = Color.White, fontSize = 15.sp, fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(if (isActive) "Active Home source" else p.mainUrl.ifBlank { "Tap to switch" }, color = if (isActive) Color(0xFFD0D0DC) else Color(0xFF7C7C88), fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Switch(
                                    checked = p.enabled,
                                    onCheckedChange = { onToggle(p, it) },
                                    colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = Color(0xFFE50914), uncheckedThumbColor = Color(0xFF9E9EA8), uncheckedTrackColor = Color(0xFF2E2E36))
                                )
                                ExtIconBtn({ onDelete(p) }) { Icon(Icons.Outlined.Delete, "Remove", tint = Color(0xFF9E9EA8), modifier = Modifier.size(19.dp)) }
                            }
                            Divider(color = Color(0x14FFFFFF), thickness = 0.5.dp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun DeleteConfirmDialog(title: String, body: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp).clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF16161B)).border(0.7.dp, Color(0x22FFFFFF), RoundedCornerShape(16.dp)).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(title, color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold)
            Text(body, color = Color(0xFFB4B4C2), fontSize = 13.5.sp, lineHeight = 19.sp)
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
                Box(Modifier.weight(1f).height(42.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF282830)).clickable(onClick = onDismiss), Alignment.Center) {
                    Text("Cancel", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
                Box(Modifier.weight(1f).height(42.dp).clip(RoundedCornerShape(8.dp)).background(Color.White).clickable(onClick = onConfirm), Alignment.Center) {
                    Text("Delete", color = Color.Black, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
internal fun LanguagePickerDialog(langs: List<String>, selected: String?, onDismiss: () -> Unit, onSelect: (String?) -> Unit) {
    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 28.dp).clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF16161B)).border(0.7.dp, Color(0x22FFFFFF), RoundedCornerShape(16.dp)).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text("Filter by language", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
            Column(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                (listOf<String?>(null) + langs).forEach { code ->
                    val sel = code == selected
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                            .background(if (sel) Color(0x22FFFFFF) else Color.Transparent)
                            .clickable { onSelect(code) }.padding(horizontal = 12.dp, vertical = 10.dp),
                        Arrangement.SpaceBetween, Alignment.CenterVertically
                    ) {
                        Text(if (code == null) "All Languages" else code.uppercase(), color = if (sel) Color.White else Color(0xFFB8B8C4), fontSize = 14.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium)
                        if (sel) Icon(Icons.Filled.Check, null, tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

@Composable
internal fun ProviderTestView(pm: PluginManager, padX: Dp, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val apis = remember(pm.stateVersion) { pm.getActiveApis() }
    val results = remember(apis) {
        mutableStateMapOf<String, ProviderTestEntry>().apply { apis.forEach { put(it.name, ProviderTestEntry(it.name)) } }
    }
    var filter by remember { mutableStateOf<ProviderTestStatus?>(null) }
    var testJob by remember { mutableStateOf<Job?>(null) }
    val running = testJob?.isActive == true

    DisposableEffect(Unit) { onDispose { testJob?.cancel() } }

    fun toggleRun() {
        if (running) { testJob?.cancel(); testJob = null; return }
        if (apis.isEmpty()) return
        testJob = scope.launch {
            apis.forEach { results[it.name] = ProviderTestEntry(it.name, ProviderTestStatus.NO_DATA, "Queued...") }
            for (api in apis) {
                if (!isActive) break
                results[api.name] = ProviderTestEntry(api.name, ProviderTestStatus.RUNNING, "Testing main page...")
                results[api.name] = runSingleProviderTest(api)
            }
            testJob = null
        }
    }

    val allEntries = apis.map { results[it.name] ?: ProviderTestEntry(it.name) }
    val passed = allEntries.count { it.status == ProviderTestStatus.PASSED }
    val warn = allEntries.count { it.status == ProviderTestStatus.WARNING }
    val fail = allEntries.count { it.status == ProviderTestStatus.FAILED }
    val noData = allEntries.count { it.status == ProviderTestStatus.NO_DATA || it.status == ProviderTestStatus.RUNNING }
    val shown = if (filter == null) allEntries else allEntries.filter {
        if (filter == ProviderTestStatus.NO_DATA) it.status == ProviderTestStatus.NO_DATA || it.status == ProviderTestStatus.RUNNING else it.status == filter
    }

    Column(Modifier.fillMaxSize().background(Color.Black)) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = padX), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.weight(1f)) {
                ExtIconBtn({ testJob?.cancel(); onBack() }) { Icon(Icons.Filled.ArrowBack, "Back", tint = Color.White, modifier = Modifier.size(22.dp)) }
                Text("Provider Test", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
            }
            Row(
                Modifier.height(36.dp).clip(RoundedCornerShape(8.dp))
                    .background(if (running) Color(0xFF282830) else Color.White)
                    .clickable { toggleRun() }.padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(if (running) Icons.Filled.Close else Icons.Filled.PlayArrow, null, tint = if (running) Color.White else Color.Black, modifier = Modifier.size(18.dp))
                Text(if (running) "Stop" else "Run Test", color = if (running) Color.White else Color.Black, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        }

        LazyRow(contentPadding = PaddingValues(horizontal = padX, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val chips = listOf(null to "All (${allEntries.size})", ProviderTestStatus.PASSED to "Passed ($passed)", ProviderTestStatus.WARNING to "Warning ($warn)", ProviderTestStatus.FAILED to "Failed ($fail)", ProviderTestStatus.NO_DATA to "No Data ($noData)")
            items(chips) { (st, lbl) ->
                val sel = filter == st
                Box(
                    Modifier.height(34.dp).clip(RoundedCornerShape(50))
                        .background(if (sel) Color.White else Color(0x22FFFFFF))
                        .border(0.7.dp, Color(0x2EFFFFFF), RoundedCornerShape(50))
                        .clickable { filter = st }.padding(horizontal = 13.dp),
                    Alignment.Center
                ) { Text(lbl, color = if (sel) Color.Black else Color.White, fontSize = 12.5.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium) }
            }
        }

        if (apis.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth().padding(28.dp), Alignment.Center) { Text("No active streaming providers installed to test.", color = Color(0xFF8E8E98), fontSize = 14.sp) }
        } else {
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(horizontal = padX, vertical = 8.dp)) {
                items(shown, key = { it.name }) { entry ->
                    val col = when (entry.status) { ProviderTestStatus.PASSED -> Color(0xFF46D369); ProviderTestStatus.WARNING -> Color(0xFFF59E0B); ProviderTestStatus.FAILED -> Color(0xFFE50914); ProviderTestStatus.RUNNING -> Color.White; ProviderTestStatus.NO_DATA -> Color(0xFF7A7A88) }
                    val lbl = when (entry.status) { ProviderTestStatus.PASSED -> "PASSED"; ProviderTestStatus.WARNING -> "WARNING"; ProviderTestStatus.FAILED -> "FAILED"; ProviderTestStatus.RUNNING -> "TESTING"; ProviderTestStatus.NO_DATA -> "NO DATA" }
                    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp, horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(col))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f).padding(end = 10.dp)) {
                            Text(entry.name, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(entry.detail, color = Color(0xFF8E8E98), fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                        }
                        if (entry.status == ProviderTestStatus.RUNNING) CircularProgressIndicator(color = Color(0xFFE50914), strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                        else Text(lbl, color = col, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                    Divider(color = Color(0x16FFFFFF), thickness = 0.5.dp)
                }
            }
        }
    }
}

private suspend fun runSingleProviderTest(api: MainAPI): ProviderTestEntry = withContext(Dispatchers.IO) {
    val t0 = System.currentTimeMillis()
    try {
        val req = api.mainPage.firstOrNull()?.let { MainPageRequest(it.name, it.data, it.horizontalImages) } ?: MainPageRequest(api.name, api.mainUrl, false)
        val res = withTimeoutOrNull(12_000L) { api.getMainPage(1, req) }
        val ms = System.currentTimeMillis() - t0
        val count = res?.items?.sumOf { it.list.size } ?: 0
        when {
            res == null -> ProviderTestEntry(api.name, ProviderTestStatus.FAILED, "Timed out after ${ms}ms", ms)
            count > 0 -> ProviderTestEntry(api.name, ProviderTestStatus.PASSED, "$count titles loaded in ${ms}ms", ms)
            else -> ProviderTestEntry(api.name, ProviderTestStatus.WARNING, "Connected, 0 titles returned (${ms}ms)", ms)
        }
    } catch (t: Throwable) {
        val ms = System.currentTimeMillis() - t0
        ProviderTestEntry(api.name, ProviderTestStatus.FAILED, (t.cause ?: t).message ?: t.javaClass.simpleName, ms)
    }
}

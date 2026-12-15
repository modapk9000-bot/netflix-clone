package com.netflixclone.plugins

import android.content.res.Configuration
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

class PluginsActivity : AppCompatActivity() {

    private lateinit var pm: PluginManager
    private var installed by mutableStateOf<List<InstalledPlugin>>(emptyList())
    private var repos by mutableStateOf<List<SavedRepo>>(emptyList())
    private var activeProv by mutableStateOf<String?>(null)
    private var repoItems by mutableStateOf<List<RepoPluginItem>>(emptyList())
    private var repoTitle by mutableStateOf("Repository")
    private var loadingMsg by mutableStateOf<String?>(null)

    private val pickCs3 = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) installUri(uri) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pm = PluginManager.getInstance(this)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        window.navigationBarColor = android.graphics.Color.BLACK
        refresh()

        setContentView(ComposeView(this).apply {
            setContent {
                PluginsScreen(
                    installed, repos, activeProv, repoTitle, repoItems, loadingMsg,
                    { finish() }, { pickCs3.launch(arrayOf("*/*")) }, { loadRepo(it, it) }, { loadRepo(it.url, it.name) },
                    { pm.removeRepo(it.url); refresh() }, { repoItems = emptyList() }, ::installItem,
                    { p -> if (p.enabled) { pm.setSelectedProviderName(p.name); activeProv = p.name; toast("Active: ${p.name}") } },
                    { p, en -> pm.setPluginEnabled(p.id, en); refresh() },
                    { p -> pm.removePlugin(p.id); toast("Removed ${p.name}"); refresh() }
                )
            }
        })
    }

    private fun refresh() { installed = pm.getInstalledPlugins(); repos = pm.getSavedRepos(); activeProv = pm.getSelectedProviderName() }
    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    private fun installUri(uri: Uri) {
        loadingMsg = "Installing .cs3..."
        lifecycleScope.launch {
            val res = pm.installFromUri(uri); loadingMsg = null
            res.onSuccess { l -> toast("Installed: ${l.joinToString { it.name }}"); refresh() }
                .onFailure { Toast.makeText(this@PluginsActivity, "Failed: ${it.message}", Toast.LENGTH_LONG).show() }
        }
    }

    private fun loadRepo(raw: String, hint: String) {
        val inp = raw.trim(); if (inp.isBlank()) { toast("Enter URL or Shortcode"); return }
        loadingMsg = "Fetching $hint..."
        lifecycleScope.launch {
            val res = pm.fetchRepoPlugins(inp); loadingMsg = null
            res.onSuccess { items ->
                refresh()
                if (items.size == 1 && inp.endsWith(".cs3", true)) installItem(items.first())
                else { repoTitle = hint.substringAfterLast('/').ifBlank { "Repository" }; repoItems = items }
            }.onFailure { Toast.makeText(this@PluginsActivity, "Repo error: ${it.message}", Toast.LENGTH_LONG).show() }
        }
    }

    private fun installItem(item: RepoPluginItem) {
        loadingMsg = "Installing ${item.name}..."
        lifecycleScope.launch {
            val res = pm.installSinglePluginFromUrl(item.url); loadingMsg = null
            res.onSuccess { l -> toast("Installed: ${l.joinToString { it.name }}"); refresh() }
                .onFailure { Toast.makeText(this@PluginsActivity, "${item.name}: ${it.message}", Toast.LENGTH_LONG).show() }
        }
    }
}

@Composable
private fun PluginsScreen(
    installed: List<InstalledPlugin>, savedRepos: List<SavedRepo>, activeProv: String?,
    repoTitle: String, repoItems: List<RepoPluginItem>, loadingMsg: String?,
    onBack: () -> Unit, onPickFile: () -> Unit, onLoadUrl: (String) -> Unit, onOpenRepo: (SavedRepo) -> Unit,
    onRemoveRepo: (SavedRepo) -> Unit, onCloseRepo: () -> Unit, onInstallRepo: (RepoPluginItem) -> Unit,
    onSelectActive: (InstalledPlugin) -> Unit, onToggle: (InstalledPlugin, Boolean) -> Unit, onDelete: (InstalledPlugin) -> Unit
) {
    val cfg = LocalConfiguration.current
    val isTv = remember(cfg) { (cfg.uiMode and Configuration.UI_MODE_TYPE_MASK) == Configuration.UI_MODE_TYPE_TELEVISION || cfg.screenWidthDp > cfg.screenHeightDp }
    val padX = if (isTv) 28.dp else 16.dp
    var urlText by remember { mutableStateOf("") }; var filterText by remember { mutableStateOf("") }
    val instSet = remember(installed) { installed.map { it.name.lowercase() }.toSet() }
    val busy = loadingMsg != null
    val q = filterText.trim().lowercase()
    val shown = remember(repoItems, q) { if (q.isEmpty()) repoItems else repoItems.filter { it.name.lowercase().contains(q) || it.description.lowercase().contains(q) } }

    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = padX), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(38.dp).clip(CircleShape).clickable(onClick = onBack), Alignment.Center) { Icon(Icons.Filled.ArrowBack, "Back", tint = Color.White, modifier = Modifier.size(22.dp)) }
                Text("Extensions", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
            }
            Text("${installed.count { it.enabled }} active", color = Color(0xFF9A9AA8), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
        }

        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = padX, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item(key = "add_card") {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0xFF14141C)).border(0.8.dp, Color(0x26FFFFFF), RoundedCornerShape(14.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Add Repository", color = Color.White, fontSize = 15.5.sp, fontWeight = FontWeight.Bold)
                    GlassInput(urlText, { urlText = it }, "Repository URL or Shortcode (e.g. megarepo)")
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        var lf by remember { mutableStateOf(false) }; var ff by remember { mutableStateOf(false) }
                        Box(Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(10.dp)).background(Color.White).border(if (lf) 2.dp else 0.dp, if (lf) Color(0xFFE50914) else Color.Transparent, RoundedCornerShape(10.dp)).onFocusChanged { lf = it.isFocused }.clickable(enabled = !busy) { onLoadUrl(urlText) }, Alignment.Center) { Text("Add Repository", color = Color.Black, fontSize = 13.5.sp, fontWeight = FontWeight.Bold) }
                        Row(Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(10.dp)).background(Color(0x28FFFFFF)).border(if (ff) 1.8.dp else 0.6.dp, if (ff) Color.White else Color(0x24FFFFFF), RoundedCornerShape(10.dp)).onFocusChanged { ff = it.isFocused }.clickable(enabled = !busy, onClick = onPickFile), Arrangement.Center, Alignment.CenterVertically) { Icon(Icons.Filled.Add, null, tint = Color.White, modifier = Modifier.size(17.dp)); Text(" .cs3 File", color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold) }
                    }
                    if (loadingMsg != null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CircularProgressIndicator(color = Color(0xFFE50914), strokeWidth = 2.dp, modifier = Modifier.size(16.dp)); Text(loadingMsg, color = Color(0xFFB8B8C6), fontSize = 12.5.sp)
                    }
                }
            }

            if (repoItems.isNotEmpty()) {
                item(key = "repo_hdr") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                            Text("$repoTitle (${shown.size})", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            Text("Close", color = Color(0xFFE50914), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable { filterText = ""; onCloseRepo() }.padding(4.dp))
                        }
                        GlassInput(filterText, { filterText = it }, "Search plugins...", Icons.Filled.Search)
                    }
                }
                items(shown.take(80), key = { "rp_${it.name}_${it.url}" }) { item ->
                    val done = instSet.contains(item.name.lowercase()); var bf by remember { mutableStateOf(false) }
                    ExtCard(false, {}) {
                        Column(Modifier.weight(1f).padding(end = 10.dp)) {
                            Text("${item.name}  v${item.version}", color = Color.White, fontSize = 14.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(item.description.ifBlank { item.url }, color = Color(0xFF9A9AA8), fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        Box(Modifier.height(34.dp).clip(RoundedCornerShape(8.dp)).background(if (done) Color(0xFF1D3324) else Color.White).border(if (bf) 1.8.dp else 0.dp, if (bf) Color(0xFFE50914) else Color.Transparent, RoundedCornerShape(8.dp)).onFocusChanged { bf = it.isFocused }.clickable(enabled = !busy) { onInstallRepo(item) }.padding(horizontal = 14.dp), Alignment.Center) {
                            Text(if (done) "Installed" else "Install", color = if (done) Color(0xFF46D369) else Color.Black, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            if (savedRepos.isNotEmpty()) {
                item(key = "repos_hdr") { Text("Saved Repositories (${savedRepos.size})", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold) }
                items(savedRepos, key = { "sr_${it.url}" }) { repo ->
                    ExtCard(false, { if (!busy) onOpenRepo(repo) }) {
                        Column(Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(repo.name, color = Color.White, fontSize = 14.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(repo.description.ifBlank { repo.url }, color = Color(0xFF9A9AA8), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        DelIcon { onRemoveRepo(repo) }
                    }
                }
            }

            item(key = "inst_hdr") { Text("Installed (${installed.size})", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold) }
            if (installed.isEmpty()) item(key = "empty") { Text("Add a repo URL, shortcode (megarepo), or .cs3 file above.", color = Color(0xFF8C8C98), fontSize = 13.sp) }
            else items(installed, key = { it.id }) { p ->
                val active = p.enabled && p.name.equals(activeProv, true)
                ExtCard(active, { onSelectActive(p) }) {
                    Column(Modifier.weight(1f).padding(end = 8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(p.name, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (active) Text("ACTIVE", color = Color(0xFF46D369), fontSize = 9.5.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(Color(0x2846D369)).padding(horizontal = 5.dp, vertical = 1.dp))
                        }
                        Text(p.mainUrl.ifBlank { p.className }, color = Color(0xFF8C8C98), fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Switch(p.enabled, { onToggle(p, it) }, colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = Color(0xFFE50914)))
                    DelIcon { onDelete(p) }
                }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun DelIcon(onClick: () -> Unit) {
    Box(Modifier.size(34.dp).clip(CircleShape).clickable(onClick = onClick), Alignment.Center) { Icon(Icons.Filled.Delete, "Remove", tint = Color(0xFF9A9AA8), modifier = Modifier.size(19.dp)) }
}

@Composable
private fun ExtCard(highlight: Boolean, onClick: () -> Unit, content: @Composable RowScope.() -> Unit) {
    var f by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0xFF14141C)).border(if (f) 1.8.dp else 0.7.dp, if (f) Color.White else if (highlight) Color(0x6646D369) else Color(0x20FFFFFF), RoundedCornerShape(12.dp)).onFocusChanged { f = it.isFocused }.clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, content = content)
}

@Composable
private fun GlassInput(value: String, onChange: (String) -> Unit, hint: String, leadIcon: ImageVector? = null) {
    Row(Modifier.fillMaxWidth().height(42.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF0C0C12)).border(0.8.dp, Color(0x28FFFFFF), RoundedCornerShape(10.dp)).padding(horizontal = 11.dp), verticalAlignment = Alignment.CenterVertically) {
        if (leadIcon != null) { Icon(leadIcon, null, tint = Color(0xFF8C8C98), modifier = Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)) }
        Box(Modifier.weight(1f), Alignment.CenterStart) {
            if (value.isEmpty()) Text(hint, color = Color(0xFF7A7A88), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            BasicTextField(value, onChange, singleLine = true, textStyle = TextStyle(color = Color.White, fontSize = 13.5.sp), cursorBrush = SolidColor(Color(0xFFE50914)), modifier = Modifier.fillMaxWidth())
        }
        if (value.isNotEmpty()) Icon(Icons.Filled.Close, "Clear", tint = Color(0xFF9A9AA8), modifier = Modifier.size(17.dp).clickable { onChange("") })
    }
}

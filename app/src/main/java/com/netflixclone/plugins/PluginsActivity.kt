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
    private var installedState by mutableStateOf<List<InstalledPlugin>>(emptyList())
    private var selectedProv by mutableStateOf<String?>(null)
    private var repoItems by mutableStateOf<List<RepoPluginItem>>(emptyList())
    private var loadingMsg by mutableStateOf<String?>(null)

    private val pickCs3 = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) installFromUri(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pm = PluginManager.getInstance(this)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        window.navigationBarColor = android.graphics.Color.BLACK
        refreshList()

        setContentView(ComposeView(this).apply {
            setContent {
                PluginsScreen(
                    installed = installedState,
                    activeProv = selectedProv,
                    repoItems = repoItems,
                    loadingMsg = loadingMsg,
                    onBack = { finish() },
                    onPickFile = { pickCs3.launch(arrayOf("*/*")) },
                    onLoadUrl = ::loadRepo,
                    onCloseRepo = { repoItems = emptyList() },
                    onInstallRepo = ::installRepoItem,
                    onSelectActive = { p ->
                        if (p.enabled) {
                            pm.setSelectedProviderName(p.name)
                            selectedProv = p.name
                            Toast.makeText(this@PluginsActivity, "Active source: ${p.name}", Toast.LENGTH_SHORT).show()
                        }
                    },
                    onToggle = { p, en -> pm.setPluginEnabled(p.id, en); refreshList() },
                    onDelete = { p -> pm.removePlugin(p.id); Toast.makeText(this@PluginsActivity, "Removed ${p.name}", Toast.LENGTH_SHORT).show(); refreshList() }
                )
            }
        })
    }

    private fun refreshList() { installedState = pm.getInstalledPlugins(); selectedProv = pm.getSelectedProviderName() }

    private fun installFromUri(uri: Uri) {
        loadingMsg = "Installing .cs3..."
        lifecycleScope.launch {
            val res = pm.installFromUri(uri); loadingMsg = null
            res.onSuccess { list -> Toast.makeText(this@PluginsActivity, "Installed: ${list.joinToString { it.name }}", Toast.LENGTH_SHORT).show(); refreshList() }
                .onFailure { Toast.makeText(this@PluginsActivity, "Install failed: ${it.message}", Toast.LENGTH_LONG).show() }
        }
    }

    private fun loadRepo(raw: String) {
        val url = raw.trim()
        if (url.isBlank()) { Toast.makeText(this, "Enter a Repo JSON or .cs3 URL", Toast.LENGTH_SHORT).show(); return }
        loadingMsg = "Fetching repository..."
        lifecycleScope.launch {
            val res = pm.fetchRepoPlugins(url); loadingMsg = null
            res.onSuccess { items -> if (items.size == 1 && url.endsWith(".cs3", true)) installRepoItem(items.first()) else repoItems = items }
                .onFailure { Toast.makeText(this@PluginsActivity, "Repo error: ${it.message}", Toast.LENGTH_LONG).show() }
        }
    }

    private fun installRepoItem(item: RepoPluginItem) {
        loadingMsg = "Installing ${item.name}..."
        lifecycleScope.launch {
            val res = pm.installSinglePluginFromUrl(item.url); loadingMsg = null
            res.onSuccess { list -> Toast.makeText(this@PluginsActivity, "Installed: ${list.joinToString { it.name }}", Toast.LENGTH_SHORT).show(); refreshList() }
                .onFailure { Toast.makeText(this@PluginsActivity, "${item.name}: ${it.message}", Toast.LENGTH_LONG).show() }
        }
    }
}

@Composable
private fun PluginsScreen(
    installed: List<InstalledPlugin>, activeProv: String?, repoItems: List<RepoPluginItem>, loadingMsg: String?,
    onBack: () -> Unit, onPickFile: () -> Unit, onLoadUrl: (String) -> Unit, onCloseRepo: () -> Unit,
    onInstallRepo: (RepoPluginItem) -> Unit, onSelectActive: (InstalledPlugin) -> Unit,
    onToggle: (InstalledPlugin, Boolean) -> Unit, onDelete: (InstalledPlugin) -> Unit
) {
    val cfg = LocalConfiguration.current
    val isTv = remember(cfg) { (cfg.uiMode and Configuration.UI_MODE_TYPE_MASK) == Configuration.UI_MODE_TYPE_TELEVISION || cfg.screenWidthDp > cfg.screenHeightDp }
    val padX = if (isTv) 28.dp else 16.dp
    var urlText by remember { mutableStateOf("") }
    val installedNames = remember(installed) { installed.map { it.name.lowercase() }.toSet() }
    val busy = loadingMsg != null

    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = padX), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                var backF by remember { mutableStateOf(false) }
                Box(Modifier.size(38.dp).clip(CircleShape).background(if (backF) Color(0x36FFFFFF) else Color.Transparent).border(if (backF) 1.6.dp else 0.dp, if (backF) Color.White else Color.Transparent, CircleShape).onFocusChanged { backF = it.isFocused }.clickable(onClick = onBack), Alignment.Center) {
                    Icon(Icons.Filled.ArrowBack, "Back", tint = Color.White, modifier = Modifier.size(22.dp))
                }
                Text("Extensions", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
            }
            Text("${installed.count { it.enabled }} active", color = Color(0xFF9A9AA8), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
        }

        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = padX, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item(key = "add_card") {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0xFF14141C)).border(0.8.dp, Color(0x26FFFFFF), RoundedCornerShape(14.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Add Repository or Plugin", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Row(Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF0C0C12)).border(0.8.dp, Color(0x24FFFFFF), RoundedCornerShape(10.dp)).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f), Alignment.CenterStart) {
                            if (urlText.isEmpty()) Text("Paste repo JSON or .cs3 URL...", color = Color(0xFF7A7A88), fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            BasicTextField(urlText, { urlText = it }, singleLine = true, textStyle = TextStyle(color = Color.White, fontSize = 13.5.sp), cursorBrush = SolidColor(Color(0xFFE50914)), modifier = Modifier.fillMaxWidth())
                        }
                        if (urlText.isNotEmpty()) Icon(Icons.Filled.Close, "Clear", tint = Color(0xFF9A9AA8), modifier = Modifier.size(18.dp).clickable { urlText = "" })
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        var loadF by remember { mutableStateOf(false) }; var fileF by remember { mutableStateOf(false) }
                        Row(Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(10.dp)).background(Color.White).border(if (loadF) 2.dp else 0.dp, if (loadF) Color(0xFFE50914) else Color.Transparent, RoundedCornerShape(10.dp)).onFocusChanged { loadF = it.isFocused }.clickable(enabled = !busy) { onLoadUrl(urlText) }, Arrangement.Center, Alignment.CenterVertically) {
                            Text("Load URL", color = Color.Black, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                        }
                        Row(Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(10.dp)).background(Color(0x28FFFFFF)).border(if (fileF) 1.8.dp else 0.6.dp, if (fileF) Color.White else Color(0x24FFFFFF), RoundedCornerShape(10.dp)).onFocusChanged { fileF = it.isFocused }.clickable(enabled = !busy, onClick = onPickFile), Arrangement.Center, Alignment.CenterVertically) {
                            Icon(Icons.Filled.Add, null, tint = Color.White, modifier = Modifier.size(17.dp)); Text(" .cs3 File", color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    if (loadingMsg != null) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CircularProgressIndicator(color = Color(0xFFE50914), strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                            Text(loadingMsg, color = Color(0xFFB8B8C6), fontSize = 12.5.sp)
                        }
                    }
                }
            }

            if (repoItems.isNotEmpty()) {
                item(key = "repo_hdr") {
                    Row(Modifier.fillMaxWidth().padding(top = 4.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                        Text("Repository (${repoItems.size})", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        Text("Close", color = Color(0xFFE50914), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable(onClick = onCloseRepo).padding(4.dp))
                    }
                }
                items(repoItems, key = { "rp_${it.name}_${it.url}" }) { item ->
                    val done = installedNames.contains(item.name.lowercase()); var btnF by remember { mutableStateOf(false) }
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0xFF14141C)).border(0.6.dp, Color(0x20FFFFFF), RoundedCornerShape(12.dp)).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).padding(end = 10.dp)) {
                            Text("${item.name}  v${item.version}", color = Color.White, fontSize = 14.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(item.description.ifBlank { item.url }, color = Color(0xFF9A9AA8), fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                        }
                        Box(Modifier.height(34.dp).clip(RoundedCornerShape(8.dp)).background(if (done) Color(0xFF1D3324) else Color.White).border(if (btnF) 1.8.dp else 0.dp, if (btnF) Color(0xFFE50914) else Color.Transparent, RoundedCornerShape(8.dp)).onFocusChanged { btnF = it.isFocused }.clickable(enabled = !busy) { onInstallRepo(item) }.padding(horizontal = 14.dp), Alignment.Center) {
                            Text(if (done) "Installed" else "Install", color = if (done) Color(0xFF46D369) else Color.Black, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            item(key = "inst_hdr") { Text("Installed (${installed.size})", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp)) }
            if (installed.isEmpty()) {
                item(key = "empty") { Text("No extensions installed yet. Paste a repo URL or pick a .cs3 file above.", color = Color(0xFF8C8C98), fontSize = 13.sp, modifier = Modifier.padding(vertical = 8.dp)) }
            } else {
                items(installed, key = { it.id }) { plugin ->
                    val active = plugin.enabled && plugin.name.equals(activeProv, true); var cardF by remember { mutableStateOf(false) }
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0xFF14141C)).border(if (cardF) 1.8.dp else 0.8.dp, if (cardF) Color.White else if (active) Color(0x6646D369) else Color(0x20FFFFFF), RoundedCornerShape(12.dp)).onFocusChanged { cardF = it.isFocused }.clickable { onSelectActive(plugin) }.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).padding(end = 8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(plugin.name, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (active) Text("ACTIVE", color = Color(0xFF46D369), fontSize = 9.5.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(Color(0x2846D369)).padding(horizontal = 5.dp, vertical = 1.dp))
                            }
                            Text(plugin.mainUrl.ifBlank { plugin.className }, color = Color(0xFF8C8C98), fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                        }
                        Switch(plugin.enabled, { onToggle(plugin, it) }, colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = Color(0xFFE50914), uncheckedThumbColor = Color(0xFFB0B0BA), uncheckedTrackColor = Color(0xFF2E2E3A)))
                        Box(Modifier.size(34.dp).clip(CircleShape).clickable { onDelete(plugin) }, Alignment.Center) { Icon(Icons.Filled.Delete, "Remove", tint = Color(0xFF9A9AA8), modifier = Modifier.size(19.dp)) }
                    }
                }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

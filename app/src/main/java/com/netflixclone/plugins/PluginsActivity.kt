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
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

class PluginsActivity : AppCompatActivity() {

    private lateinit var pm: PluginManager
    private var openedRepo by mutableStateOf<SavedRepo?>(null)
    private var repoItems by mutableStateOf<List<RepoPluginItem>>(emptyList())
    private var showInstalled by mutableStateOf(false)
    private var showAddModal by mutableStateOf(false)
    private var loadingMsg by mutableStateOf<String?>(null)
    private val repoCache = mutableStateMapOf<String, List<RepoPluginItem>>()

    private val pickCs3 = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) installUri(uri) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pm = PluginManager.getInstance(this)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        window.navigationBarColor = android.graphics.Color.BLACK

        setContentView(ComposeView(this).apply { setContent { ExtensionsHost() } })
    }

    @Composable
    private fun ExtensionsHost() {
        val cfg = LocalConfiguration.current
        val isTv = remember(cfg) { (cfg.uiMode and Configuration.UI_MODE_TYPE_MASK) == Configuration.UI_MODE_TYPE_TELEVISION || cfg.screenWidthDp > cfg.screenHeightDp }
        val padX = if (isTv) 28.dp else 16.dp
        val ver = pm.stateVersion
        val installed = remember(ver) { pm.getInstalledPlugins() }
        val repos = remember(ver) { pm.getSavedRepos() }
        val activeProv = remember(ver) { pm.getSelectedProviderName() }
        var query by remember(openedRepo, showInstalled) { mutableStateOf("") }
        val q = query.trim().lowercase()

        val dlCount = if (openedRepo != null) repoItems.count { pm.isRepoItemInstalled(it) } else installed.count { it.enabled }
        val disCount = if (openedRepo != null) 0 else installed.count { !it.enabled }
        val totAvail = if (openedRepo != null) repoItems.size else repos.sumOf { it.totalPlugins }
        val notDlCount = (totAvail - dlCount - disCount).coerceAtLeast(0)

        Box(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding()) {
            Column(Modifier.fillMaxSize()) {
                ExtensionsTopBar(
                    title = when { openedRepo != null -> openedRepo!!.name; showInstalled -> "Installed Plugins"; else -> "Extensions" },
                    padX = padX, isRepoDetail = openedRepo != null, showInstalled = showInstalled, installedCount = installed.size,
                    onBack = { when { openedRepo != null -> { openedRepo = null; repoItems = emptyList() }; showInstalled -> showInstalled = false; else -> finish() } },
                    onDownloadAll = { repoItems.filterNot { pm.isRepoItemInstalled(it) }.forEach(::installItem) },
                    onToggleInstalled = { showInstalled = !showInstalled },
                    onPickCs3 = { pickCs3.launch(arrayOf("*/*")) }
                )
                ExtensionsSearchPill(padX, query) { query = it }
                if (loadingMsg != null) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = padX, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CircularProgressIndicator(color = Color(0xFFE50914), strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                        Text(loadingMsg.orEmpty(), color = Color(0xFFB8B8C6), fontSize = 12.5.sp)
                    }
                }

                Box(Modifier.weight(1f).fillMaxWidth()) {
                    when {
                        openedRepo != null -> {
                            val shown = remember(repoItems, q) { if (q.isEmpty()) repoItems else repoItems.filter { it.name.lowercase().contains(q) || it.description.lowercase().contains(q) } }
                            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = padX, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                items(shown, key = { "ri_${it.name}_${it.url}" }) { item ->
                                    RepoPluginRow(item, pm.isRepoItemInstalled(item), { installItem(item) }) { pm.removeRepoItem(item); toast("Removed ${item.name}") }
                                }
                            }
                        }
                        showInstalled -> {
                            val shown = remember(installed, q) { if (q.isEmpty()) installed else installed.filter { it.name.lowercase().contains(q) } }
                            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = padX, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(shown, key = { it.id }) { p ->
                                    val active = p.enabled && !p.isUtility && p.name.equals(activeProv, true)
                                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0xFF14141C)).border(0.7.dp, if (active) Color(0x6646D369) else Color(0x20FFFFFF), RoundedCornerShape(12.dp)).clickable { if (p.enabled && !p.isUtility) { pm.setSelectedProviderName(p.name); toast("Active: ${p.name}") } }.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f).padding(end = 8.dp)) {
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                Text(p.name, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                if (active) Text("ACTIVE", color = Color(0xFF46D369), fontSize = 9.5.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(Color(0x2846D369)).padding(horizontal = 5.dp, vertical = 1.dp))
                                            }
                                            Text(if (p.isUtility) "Repository utility plugin" else p.mainUrl.ifBlank { p.className }, color = Color(0xFF8C8C98), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                        if (!p.isUtility) Switch(p.enabled, { pm.setPluginEnabled(p.id, it) }, colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = Color(0xFFE50914)))
                                        Box(Modifier.size(34.dp).clip(CircleShape).clickable { pm.removePlugin(p.id); toast("Removed ${p.name}") }, Alignment.Center) { Icon(Icons.Outlined.Delete, "Remove", tint = Color(0xFF9A9AA8), modifier = Modifier.size(20.dp)) }
                                    }
                                }
                            }
                        }
                        repos.isEmpty() -> {
                            Column(Modifier.fillMaxSize().padding(32.dp), Arrangement.Center, Alignment.CenterHorizontally) {
                                Text("Add repositories to discover and install extensions.", color = Color(0xFFB8B8C6), fontSize = 15.sp, textAlign = TextAlign.Center)
                                Spacer(Modifier.height(22.dp))
                                Row(Modifier.clip(RoundedCornerShape(12.dp)).clickable { showAddModal = true }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(Icons.Filled.Add, null, tint = Color.White, modifier = Modifier.size(22.dp))
                                    Text("Add repository", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                        else -> {
                            val shown = remember(repos, q) { if (q.isEmpty()) repos else repos.filter { it.name.lowercase().contains(q) || it.description.lowercase().contains(q) } }
                            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = padX, end = padX, top = 8.dp, bottom = 84.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                items(shown, key = { "sr_${it.url}" }) { repo ->
                                    val list = repoCache[repo.url]
                                    RepoListRow(repo, list?.count { pm.isRepoItemInstalled(it) } ?: 0, list?.size ?: repo.totalPlugins, { openRepo(repo) }) { pm.removeRepo(repo.url); repoCache.remove(repo.url) }
                                }
                            }
                        }
                    }

                    if (openedRepo == null && !showInstalled) {
                        val compact = repos.size > 4
                        Row(
                            Modifier.align(Alignment.BottomEnd).padding(end = 18.dp, bottom = 14.dp).height(50.dp)
                                .clip(RoundedCornerShape(16.dp)).background(Color(0xFF1E1E28))
                                .border(0.8.dp, Color(0x2EFFFFFF), RoundedCornerShape(16.dp))
                                .clickable { showAddModal = true }.padding(horizontal = if (compact) 14.dp else 18.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Filled.Add, "Add repository", tint = Color.White, modifier = Modifier.size(22.dp))
                            if (!compact) Text("Add repository", color = Color.White, fontSize = 14.5.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
                ExtensionsStatsBar(padX, dlCount, disCount, notDlCount)
            }
            if (showAddModal) AddRepoModal({ showAddModal = false }, { showAddModal = false; addRepoInput(it) }) { showAddModal = false; pickCs3.launch(arrayOf("*/*")) }
        }
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    private fun installUri(uri: Uri) {
        loadingMsg = "Installing .cs3..."
        lifecycleScope.launch {
            val res = pm.installFromUri(uri); loadingMsg = null
            res.onSuccess { l -> toast("Installed: ${l.joinToString { it.name }}") }
                .onFailure { Toast.makeText(this@PluginsActivity, "Failed: ${it.message}", Toast.LENGTH_LONG).show() }
        }
    }

    private fun addRepoInput(raw: String) {
        val inp = raw.trim(); if (inp.isBlank()) { toast("Enter URL or Shortcode"); return }
        loadingMsg = "Adding repository..."
        lifecycleScope.launch {
            val res = pm.fetchRepoPlugins(inp); loadingMsg = null
            res.onSuccess { items ->
                if (items.size == 1 && inp.endsWith(".cs3", true)) installItem(items.first())
                else pm.getSavedRepos().lastOrNull()?.let { r -> repoCache[r.url] = items; toast("Added ${r.name}") }
            }.onFailure { Toast.makeText(this@PluginsActivity, "Repo error: ${it.message}", Toast.LENGTH_LONG).show() }
        }
    }

    private fun openRepo(repo: SavedRepo) {
        openedRepo = repo
        repoCache[repo.url]?.let { repoItems = it; return }
        repoItems = emptyList(); loadingMsg = "Loading ${repo.name}..."
        lifecycleScope.launch {
            val res = pm.fetchRepoPlugins(repo.url); loadingMsg = null
            res.onSuccess { items -> repoCache[repo.url] = items; if (openedRepo?.url == repo.url) repoItems = items }
                .onFailure { Toast.makeText(this@PluginsActivity, "Error: ${it.message}", Toast.LENGTH_LONG).show() }
        }
    }

    private fun installItem(item: RepoPluginItem) {
        loadingMsg = "Installing ${item.name}..."
        lifecycleScope.launch {
            val before = pm.getSavedRepos().size
            val res = pm.installSinglePluginFromUrl(item.url); loadingMsg = null
            res.onSuccess { l ->
                val added = pm.getSavedRepos().size - before
                val err = PluginRepository.lastPluginError
                val msg = when {
                    added > 0 -> "Installed ${item.name} • Added $added repos!"
                    !err.isNullOrBlank() && l.all { it.isUtility } -> "Installed ${item.name} (${err.take(60)})"
                    else -> "Installed: ${l.joinToString { it.name }}"
                }
                toast(msg)
            }.onFailure { Toast.makeText(this@PluginsActivity, "${item.name}: ${it.message}", Toast.LENGTH_LONG).show() }
        }
    }
}

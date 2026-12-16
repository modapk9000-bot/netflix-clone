package com.netflixclone.plugins

import android.content.res.Configuration
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import com.lagradost.cloudstream3.CommonActivity
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class PluginsActivity : AppCompatActivity() {

    private lateinit var pm: PluginManager
    private var openedRepo by mutableStateOf<SavedRepo?>(null)
    private var repoItems by mutableStateOf<List<RepoPluginItem>>(emptyList())
    private var showInstalled by mutableStateOf(false)
    private var showTest by mutableStateOf(false)
    private var showSource by mutableStateOf(false)
    private var showAdd by mutableStateOf(false)
    private var showDelAll by mutableStateOf(false)
    private var showLang by mutableStateOf(false)
    private var selLang by mutableStateOf<String?>(null)
    private var loadingMsg by mutableStateOf<String?>(null)
    private var banner by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CommonActivity.init(this)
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
        val kb = LocalSoftwareKeyboardController.current
        val focus = LocalFocusManager.current

        val ver = pm.stateVersion
        val installed = remember(ver) { pm.getInstalledPlugins() }
        val repos = remember(ver) { pm.getSavedRepos() }
        val activeSrc = remember(ver) { pm.getSelectedProviderName() }
        var query by remember(openedRepo, showInstalled, showTest) { mutableStateOf("") }
        var selCat by remember(openedRepo) { mutableStateOf("All") }
        val listState = rememberLazyListState()
        val fabExp by remember { derivedStateOf { listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset < 24 } }

        fun navBack() {
            focus.clearFocus(); kb?.hide()
            when {
                showSource -> showSource = false
                showAdd -> showAdd = false
                showDelAll -> showDelAll = false
                showLang -> showLang = false
                showTest -> showTest = false
                showInstalled -> showInstalled = false
                openedRepo != null -> { openedRepo = null; repoItems = emptyList(); selLang = null }
                query.isNotEmpty() -> query = ""
                else -> finish()
            }
        }

        BackHandler(showSource || showAdd || showDelAll || showLang || showTest || showInstalled || openedRepo != null || query.isNotEmpty()) { navBack() }
        LaunchedEffect(banner) { if (banner != null) { delay(3200L); banner = null } }

        if (showTest) {
            Box(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding()) {
                ProviderTestView(pm, padX) { showTest = false }
            }
            return
        }

        val q = query.trim().lowercase()
        val dlCnt = if (openedRepo != null) repoItems.count { pm.isRepoItemInstalled(it) } else installed.count { it.enabled && !it.isUtility }
        val disCnt = if (openedRepo != null) 0 else installed.count { !it.enabled && !it.isUtility }
        val tot = if (openedRepo != null) repoItems.size else repos.sumOf { pm.countDownloadedInRepo(it.url).second }
        val notDl = (tot - dlCnt - disCnt).coerceAtLeast(0)
        val langs = remember(repoItems) { repoItems.mapNotNull { it.language?.trim()?.lowercase()?.takeIf { l -> l.isNotBlank() } }.distinct().sorted() }

        Box(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding()) {
            Column(Modifier.fillMaxSize()) {
                ExtensionsTopBar(
                    title = when { openedRepo != null -> openedRepo!!.name; showInstalled -> "Installed plugins"; else -> "Extensions" },
                    padX = padX, isRepoDetail = openedRepo != null, hideMenu = showInstalled, langActive = selLang != null,
                    onBack = ::navBack, onOpenLangFilter = { showLang = true },
                    onDownloadAll = { val p = repoItems.filterNot { pm.isRepoItemInstalled(it) }; if (p.isEmpty()) toast("All plugins installed") else installBatch(p) },
                    onDeleteAllRepoPlugins = { showDelAll = true }, onOpenInstalled = { showInstalled = true },
                    onOpenProviderTest = { showTest = true }, onUpdateManual = ::runManualUpdate
                )
                ExtensionsSearchBar(padX, query) { query = it }
                if (openedRepo != null) CategoryFilterRow(padX, selCat) { selCat = it }

                loadingMsg?.let { msg ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = padX, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CircularProgressIndicator(color = Color(0xFFE50914), strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                        Text(msg, color = Color(0xFFD0D0DC), fontSize = 12.5.sp)
                    }
                }
                banner?.let { msg ->
                    Box(Modifier.fillMaxWidth().padding(horizontal = padX, vertical = 4.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF1C1C22)).padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Text(msg, color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                    }
                }

                Box(Modifier.weight(1f).fillMaxWidth()) {
                    when {
                        openedRepo != null -> {
                            val shown = remember(repoItems, q, selCat, selLang) {
                                repoItems.filter { item ->
                                    (q.isEmpty() || item.name.lowercase().contains(q) || item.description.lowercase().contains(q)) &&
                                        (selLang == null || item.language.equals(selLang, true)) && matchesCat(item, selCat)
                                }
                            }
                            if (shown.isEmpty() && loadingMsg == null) {
                                Box(Modifier.fillMaxSize().padding(28.dp), Alignment.Center) { Text("No matching plugins.", color = Color(0xFF8E8E98), fontSize = 14.sp) }
                            } else {
                                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = padX, vertical = 4.dp)) {
                                    items(shown, key = { "ri_${it.name}_${it.url}" }) { item ->
                                        val done = pm.isRepoItemInstalled(item)
                                        val hasCfg = remember(ver, item.url, done) { done && pm.hasPluginSettings(item) }
                                        RepoPluginCard(
                                            item, done, hasCfg,
                                            onSettings = { if (!pm.openPluginSettings(this@PluginsActivity, item)) toast("No settings") },
                                            onInstall = { installItem(item) },
                                            onRemove = { pm.removeRepoItem(item); toast("Removed ${item.name}") }
                                        )
                                    }
                                }
                            }
                        }
                        showInstalled -> {
                            val shown = remember(installed, q) { if (q.isEmpty()) installed else installed.filter { it.name.lowercase().contains(q) || it.mainUrl.lowercase().contains(q) } }
                            if (shown.isEmpty()) {
                                Box(Modifier.fillMaxSize().padding(28.dp), Alignment.Center) { Text("No installed plugins yet.", color = Color(0xFF8E8E98), fontSize = 14.sp) }
                            } else {
                                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = padX, vertical = 4.dp)) {
                                    items(shown, key = { it.id }) { p ->
                                        InstalledPluginRow(
                                            p, p.enabled && !p.isUtility && p.name.equals(activeSrc, true),
                                            onSelect = { if (!p.enabled) pm.setPluginEnabled(p.id, true); pm.setSelectedProviderName(p.name); banner = "Home source: ${p.name}" },
                                            onToggle = { en -> pm.setPluginEnabled(p.id, en) },
                                            onDelete = { pm.removePlugin(p.id); toast("Removed ${p.name}") }
                                        )
                                    }
                                }
                            }
                        }
                        repos.isEmpty() -> {
                            Box(Modifier.fillMaxSize().padding(32.dp), Alignment.Center) {
                                Text("Add a repository to discover and install extensions.", color = Color(0xFF9E9EA8), fontSize = 14.5.sp, textAlign = TextAlign.Center)
                            }
                        }
                        else -> {
                            val shown = remember(repos, q) { if (q.isEmpty()) repos else repos.filter { it.name.lowercase().contains(q) || it.description.lowercase().contains(q) } }
                            LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(start = padX, end = padX, top = 4.dp, bottom = 136.dp)) {
                                items(shown, key = { "sr_${it.url}" }) { repo ->
                                    val (dl, t) = remember(ver, repo.url) { pm.countDownloadedInRepo(repo.url) }
                                    RepoListCard(repo, dl, t, { openRepo(repo) }) { pm.removeRepo(repo.url); toast("Removed ${repo.name}") }
                                }
                            }
                        }
                    }

                    if (openedRepo == null && !showInstalled) {
                        Column(Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = 14.dp), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                Modifier.height(42.dp).shadow(12.dp, RoundedCornerShape(21.dp)).clip(RoundedCornerShape(21.dp))
                                    .background(Brush.verticalGradient(listOf(Color(0xEB26262F), Color(0xF516161C))))
                                    .border(0.8.dp, Color(0x36FFFFFF), RoundedCornerShape(21.dp))
                                    .clickable { showSource = true }.padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                Box(Modifier.size(7.dp).clip(CircleShape).background(Color(0xFFE50914)))
                                Text(activeSrc ?: "Switch Source", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Icon(Icons.Filled.KeyboardArrowDown, "Switch", tint = Color(0xFFD0D0DA), modifier = Modifier.size(17.dp))
                            }
                            Row(
                                Modifier.height(48.dp).shadow(14.dp, RoundedCornerShape(24.dp)).clip(RoundedCornerShape(24.dp))
                                    .background(Color.White).clickable { showAdd = true }.padding(horizontal = if (fabExp) 18.dp else 13.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Filled.Add, "Add repository", tint = Color.Black, modifier = Modifier.size(21.dp))
                                AnimatedVisibility(visible = fabExp) { Text("Add repository", color = Color.Black, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
                            }
                        }
                    }
                }
                ExtensionsStatsBar(padX, dlCnt, disCnt, notDl)
            }

            if (showSource) {
                SourceSwitcherSheet(
                    installed, activeSrc, { showSource = false },
                    onSelect = { p -> if (!p.enabled) pm.setPluginEnabled(p.id, true); pm.setSelectedProviderName(p.name); showSource = false; banner = "Home source: ${p.name}" },
                    onToggle = { p, en -> pm.setPluginEnabled(p.id, en) },
                    onDelete = { p -> pm.removePlugin(p.id); toast("Removed ${p.name}") }
                )
            }
            if (showAdd) AddRepoDialog({ showAdd = false }) { raw -> showAdd = false; addRepoInput(raw) }
            if (showDelAll && openedRepo != null) {
                DeleteConfirmDialog("Delete Files", "Delete all installed plugins from ${openedRepo!!.name}?", { showDelAll = false }) {
                    showDelAll = false
                    val n = pm.removeAllPluginsForRepo(openedRepo!!.url)
                    toast(if (n > 0) "Deleted $n plugin(s)" else "No installed plugins in this repo")
                }
            }
            if (showLang) LanguagePickerDialog(langs, selLang, { showLang = false }) { l -> selLang = l; showLang = false }
        }
    }

    private fun matchesCat(item: RepoPluginItem, cat: String): Boolean {
        if (cat == "All") return true
        val t = item.tvTypes.joinToString(" ").lowercase()
        return when (cat) {
            "Movies" -> t.contains("movie")
            "Shows" -> t.contains("tvseries") || t.contains("show")
            "Anime" -> t.contains("anime") || t.contains("ova")
            "Asian Drama" -> t.contains("asian") || t.contains("drama")
            else -> t.isBlank() || (!t.contains("movie") && !t.contains("tvseries") && !t.contains("anime") && !t.contains("asian"))
        }
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    private fun addRepoInput(raw: String) {
        val inp = raw.trim(); if (inp.isBlank()) { toast("Enter URL or Shortcode"); return }
        loadingMsg = "Adding repository..."
        lifecycleScope.launch {
            val res = pm.fetchRepoPlugins(inp); loadingMsg = null
            res.onSuccess { items ->
                if (items.size == 1 && inp.endsWith(".cs3", true)) installItem(items.first())
                else pm.getSavedRepos().lastOrNull()?.let { r -> banner = "Added ${r.name} (${items.size} plugins)" }
            }.onFailure { Toast.makeText(this@PluginsActivity, "Repo error: ${it.message}", Toast.LENGTH_LONG).show() }
        }
    }

    private fun openRepo(repo: SavedRepo) {
        openedRepo = repo; selLang = null
        val cached = pm.getCachedRepoItems(repo.url)
        repoItems = cached; loadingMsg = if (cached.isEmpty()) "Loading ${repo.name}..." else null
        lifecycleScope.launch {
            val res = pm.fetchRepoPlugins(repo.url); loadingMsg = null
            res.onSuccess { items -> if (openedRepo?.url == repo.url) repoItems = items }
                .onFailure { if (cached.isEmpty()) Toast.makeText(this@PluginsActivity, "Error: ${it.message}", Toast.LENGTH_LONG).show() }
        }
    }

    private fun installBatch(items: List<RepoPluginItem>) {
        lifecycleScope.launch {
            var ok = 0
            items.forEachIndexed { i, item ->
                loadingMsg = "Installing ${item.name} (${i + 1}/${items.size})..."
                if (pm.installSinglePluginFromUrl(item.url).isSuccess) ok++
            }
            loadingMsg = null; banner = "Installed $ok of ${items.size} plugins"
        }
    }

    private fun installItem(item: RepoPluginItem) {
        loadingMsg = "Installing ${item.name}..."
        lifecycleScope.launch {
            val before = pm.getSavedRepos().size
            val res = pm.installSinglePluginFromUrl(item.url)
            if (res.isSuccess && res.getOrNull()?.all { it.isUtility } == true) delay(2200L)
            loadingMsg = null
            res.onSuccess { l ->
                val added = pm.getSavedRepos().size - before
                val err = PluginRepository.lastPluginError
                when {
                    added > 0 -> banner = "Installed ${item.name} • Added $added repositories"
                    !err.isNullOrBlank() && l.all { it.isUtility } -> Toast.makeText(this@PluginsActivity, "${item.name}: ${err.take(180)}", Toast.LENGTH_LONG).show()
                    else -> banner = "Installed ${l.joinToString { it.name }}"
                }
            }.onFailure { Toast.makeText(this@PluginsActivity, "${item.name}: ${it.message}", Toast.LENGTH_LONG).show() }
        }
    }

    private fun runManualUpdate() {
        loadingMsg = "Checking plugin updates..."
        lifecycleScope.launch {
            val (u, c) = pm.updateAllInstalledPlugins(); loadingMsg = null
            banner = if (u > 0) "Updated $u plugins" else "All $c plugins are up to date"
        }
    }
}

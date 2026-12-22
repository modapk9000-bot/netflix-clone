package com.netflixclone.screens

import android.app.Activity
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.netflixclone.data_models.Media
import com.netflixclone.plugins.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

class SearchActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        PluginRepository.init(this)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        window.navigationBarColor = android.graphics.Color.BLACK
        setContentView(ComposeView(this).apply {
            setContent {
                NetflixSearchScreen(this@SearchActivity) { media ->
                    val (id, title, poster) = mediaInfo(media)
                    if (id != 0) PluginDetailsActivity.start(this@SearchActivity, id, title, poster)
                }
            }
        })
    }
}

private fun mediaInfo(media: Media): Triple<Int, String, String?> = when (media) {
    is Media.Movie -> Triple(media.id, media.title, media.posterPath)
    is Media.Tv -> Triple(media.id, media.name, media.posterPath)
    else -> Triple(0, "", null)
}

@Composable
private fun NetflixSearchScreen(act: AppCompatActivity, onOpen: (Media) -> Unit) {
    val focus = LocalFocusManager.current; val kb = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope(); val lifecycle = LocalLifecycleOwner.current
    val cfg = LocalConfiguration.current
    val isTv = remember(cfg) { (cfg.uiMode and Configuration.UI_MODE_TYPE_MASK) == Configuration.UI_MODE_TYPE_TELEVISION || cfg.screenWidthDp > cfg.screenHeightDp }
    val cols = if (isTv) 5 else 3; val padX = if (isTv) 24.dp else 14.dp

    fun loadProviders() = runCatching { PluginManager.getInstance(act).getActiveApis().map { it.name }.distinct().sorted() }.getOrDefault(emptyList())
    var activeProviders by remember { mutableStateOf(loadProviders()) }
    val multiProv = activeProviders.size > 1
    val providers = remember(activeProviders) { if (multiProv) listOf("All") + activeProviders else activeProviders }
    val topItems = remember { PluginRepository.getPopularCachedItems(limit = 24) }
    val metaVer = PluginRepository.metaVersion

    var query by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf("All") }
    var results by remember { mutableStateOf<List<Media>>(emptyList()) }
    var outcome by remember { mutableStateOf<SearchOutcome?>(null) }
    var searching by remember { mutableStateOf(false) }
    var retryTick by remember { mutableStateOf(0) }
    var recent by remember { mutableStateOf(SearchHistoryStore.getAll(act)) }
    var busyPlayId by remember { mutableStateOf(0) }
    val searchToken = remember { AtomicInteger(0) }

    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) {
                val refreshed = loadProviders()
                activeProviders = refreshed
                if (selected != "All" && refreshed.none { it.equals(selected, true) }) selected = "All"
                recent = SearchHistoryStore.getAll(act)
            }
        }
        lifecycle.lifecycle.addObserver(obs)
        onDispose { lifecycle.lifecycle.removeObserver(obs) }
    }

    LaunchedEffect(topItems) {
        if (topItems.isNotEmpty()) PluginRepository.prefillMissingMeta(act, topItems.map { mediaInfo(it).first })
    }

    val voiceLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.trim()?.takeIf { it.isNotBlank() }?.let { spoken ->
                query = spoken; recent = SearchHistoryStore.add(act, spoken); focus.clearFocus(); kb?.hide()
            }
        }
    }

    fun launchVoice() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Search shows, movies, anime...")
        }
        if (runCatching { voiceLauncher.launch(intent) }.isFailure) Toast.makeText(act, "Voice search not available", Toast.LENGTH_SHORT).show()
    }

    fun quickPlay(media: Media, title: String) {
        val (id, _, poster) = mediaInfo(media); if (id == 0 || busyPlayId != 0) return
        busyPlayId = id
        scope.launch {
            val det = PluginRepository.getCachedDetailsOrDisk(act, id) ?: PluginRepository.loadMediaDetails(act, id, true).getOrNull()
            val ep = if (det?.isSeries == true) det.episodes.firstOrNull() else null
            val targetUrl = if (det?.isSeries == true) ep?.data else det?.movieDataUrl
            if (det == null || targetUrl.isNullOrBlank()) { busyPlayId = 0; onOpen(media); return@launch }
            val epTag = ep?.let { "S${it.season ?: 1} E${it.episode ?: 1}" }
            val safeTitle = det.title.ifBlank { title.ifBlank { "Nightflix" } }
            val lbl = if (epTag != null) "$safeTitle $epTag" else safeTitle
            PluginRepository.extractPlayableLinks(act, id, targetUrl).onSuccess { links ->
                busyPlayId = 0; val best = links.first()
                PlayerActivity.start(act, lbl, best.url, mediaId = id, episodeLabel = epTag, posterUrl = det.posterUrl ?: poster, isSeries = det.isSeries)
            }.onFailure { busyPlayId = 0; onOpen(media) }
        }
    }

    BackHandler(enabled = query.isNotEmpty()) { query = ""; focus.clearFocus(); kb?.hide() }

    LaunchedEffect(query, selected, retryTick, activeProviders) {
        val clean = query.trim()
        val token = searchToken.incrementAndGet()
        if (clean.isEmpty()) { results = emptyList(); outcome = null; searching = false; return@LaunchedEffect }
        results = emptyList(); outcome = null; searching = true
        delay(280L)
        if (token != searchToken.get()) return@LaunchedEffect
        val finalOutcome = PluginRepository.searchAllPluginsWithStatus(
            act, clean, if (!multiProv || selected == "All") null else selected
        ) { partial ->
            if (token == searchToken.get()) results = partial
        }
        if (token == searchToken.get()) {
            results = finalOutcome.items; outcome = finalOutcome; searching = false
        }
    }

    fun realTitle(id: Int, raw: String, src: String?): String {
        val qm = PluginRepository.getQuickMeta(act, id)?.title
        if (PluginRepository.isRealTitle(qm, src)) return qm!!.trim()
        return if (PluginRepository.isRealTitle(raw, src)) raw.trim() else ""
    }

    val curOutcome = outcome
    val skippedCount = (curOutcome?.failedCount ?: 0) + (curOutcome?.timedOutCount ?: 0)
    val allFailed = curOutcome != null && curOutcome.queriedCount > 0 && skippedCount >= curOutcome.queriedCount
    val hasLocalDownloads = remember(curOutcome?.isOffline) {
        curOutcome?.isOffline == true && DownloadStore.getAll(act).any { it.localPath.isNotBlank() && File(it.localPath).exists() }
    }

    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = padX, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            var backF by remember { mutableStateOf(false) }
            Box(Modifier.size(38.dp).graphicsLayer { val s = if (backF) 1.08f else 1f; scaleX = s; scaleY = s }.clip(CircleShape).background(if (backF) Color(0x36FFFFFF) else Color.Transparent).border(if (backF) 1.6.dp else 0.dp, if (backF) Color.White else Color.Transparent, CircleShape).onFocusChanged { backF = it.isFocused }.clickable { act.finish() }, Alignment.Center) {
                Icon(Icons.Default.ArrowBack, "Back", tint = Color.White, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.width(8.dp))
            Row(Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF222228)).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Search, null, tint = Color(0xFF9A9AA8), modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Box(Modifier.weight(1f), Alignment.CenterStart) {
                    if (query.isEmpty()) Text("Search shows, movies, anime...", color = Color(0xFF8C8C98), fontSize = 14.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    BasicTextField(
                        value = query, onValueChange = { query = it }, singleLine = true,
                        textStyle = TextStyle(color = Color.White, fontSize = 15.sp), cursorBrush = SolidColor(Color(0xFFE50914)),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { if (query.trim().length >= 2) recent = SearchHistoryStore.add(act, query); focus.clearFocus(); kb?.hide() }),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (query.isNotEmpty()) Icon(Icons.Default.Close, "Clear", tint = Color(0xFFB8B8C2), modifier = Modifier.size(20.dp).clickable { query = "" })
                else Box(Modifier.size(30.dp).clip(CircleShape).clickable { launchVoice() }, Alignment.Center) { SearchMicGlyph() }
            }
        }

        if (multiProv && query.trim().isNotEmpty()) {
            LazyRow(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = padX, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(providers) { p ->
                    val active = p == selected; var foc by remember { mutableStateOf(false) }
                    Box(Modifier.height(34.dp).graphicsLayer { val s = if (foc) 1.06f else 1f; scaleX = s; scaleY = s }.clip(RoundedCornerShape(17.dp)).background(if (active) Color.White else Color(0x26FFFFFF)).border(if (foc) 1.8.dp else 0.5.dp, if (foc) Color.White else Color(0x1EFFFFFF), RoundedCornerShape(17.dp)).onFocusChanged { foc = it.isFocused }.clickable { selected = p }.padding(horizontal = 14.dp), Alignment.Center) {
                        Text(p, color = if (active) Color.Black else Color.White, fontSize = 13.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold)
                    }
                }
            }
        }

        when {
            query.trim().isEmpty() -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 4.dp, bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (recent.isNotEmpty()) item(key = "recent_block") {
                    RecentSearchesSection(recent, padX, { term -> query = term; focus.clearFocus(); kb?.hide() }, { term -> recent = SearchHistoryStore.remove(act, term) }, { recent = SearchHistoryStore.clear(act) })
                }
                item(key = "top_hdr") { Text("Recommended TV Shows & Movies", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(horizontal = padX, vertical = 4.dp)) }
                if (topItems.isEmpty()) item(key = "empty_rec") { Box(Modifier.fillMaxWidth().padding(top = 80.dp), Alignment.Center) { Text("Type a title to search shows, movies & anime", color = Color(0xFF8C8C98), fontSize = 14.sp) } }
                else items(topItems, key = { "ts_${mediaInfo(it).first}" }) { media ->
                    val (id, rawT, poster) = mediaInfo(media)
                    val cached = remember(id) { PluginRepository.getCachedItem(id) }
                    val qm = remember(id, metaVer) { PluginRepository.getQuickMeta(act, id) }
                    val title = realTitle(id, rawT, cached?.apiName)
                    val meta = listOfNotNull(if (media is Media.Tv || qm?.isSeries == true) "Series" else "Movie", qm?.year?.toString()).joinToString("  •  ")
                    NetflixTopSearchRow(title, meta, PluginRepository.toBackdropUrl(qm?.backdropUrl ?: poster) ?: poster, busyPlayId == id, padX, { focus.clearFocus(); kb?.hide(); onOpen(media) }) { focus.clearFocus(); kb?.hide(); quickPlay(media, title) }
                }
            }
            searching && results.isEmpty() -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = Color(0xFFE50914), strokeWidth = 2.5.dp)
                    Spacer(Modifier.height(10.dp)); Text("Searching...", color = Color(0xFF9A9AA8), fontSize = 13.sp)
                }
            }
            results.isEmpty() && curOutcome?.isOffline == true -> SearchStatusBox(
                "You're offline", "Check your internet connection to search online, or watch your saved downloads.",
                "Retry", { retryTick++ },
                if (hasLocalDownloads) "Go to Downloads" else null, { TabSignals.openOverlay("downloads"); act.finish() }
            )
            results.isEmpty() && curOutcome != null && curOutcome.queriedCount == 0 -> SearchStatusBox(
                "No active sources", curOutcome.errorDetail ?: "Enable a streaming source in Extensions to search.",
                "Open Extensions", { act.startActivity(Intent(act, PluginsActivity::class.java)) }
            )
            results.isEmpty() && allFailed -> SearchStatusBox(
                "Couldn't reach sources", curOutcome?.errorDetail ?: "Sources timed out or failed to respond. Please try again.",
                "Retry", { retryTick++ }
            )
            results.isEmpty() -> SearchStatusBox(
                "Oh darn. We don't have that.", "Try searching for another movie, show, or anime."
            )
            else -> {
                Row(Modifier.fillMaxWidth().padding(horizontal = padX, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Movies & TV (${results.size})", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    if (searching) CircularProgressIndicator(color = Color(0xFFE50914), strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                    else if (skippedCount > 0) Text("•  $skippedCount source${if (skippedCount == 1) "" else "s"} unavailable", color = Color(0xFF9E9EA8), fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = padX, end = padX, bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(results.chunked(cols)) { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { media ->
                                val (id, rawT, poster) = mediaInfo(media); val src = PluginRepository.getCachedItem(id)?.apiName
                                SearchPosterCard(realTitle(id, rawT, src), poster, if (multiProv && selected == "All") src else null) {
                                    recent = SearchHistoryStore.add(act, query); focus.clearFocus(); kb?.hide(); onOpen(media)
                                }
                            }
                            repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
    }
}

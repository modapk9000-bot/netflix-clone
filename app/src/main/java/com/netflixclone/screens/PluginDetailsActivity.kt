package com.netflixclone.screens

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Divider
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.*
import com.lagradost.cloudstream3.Episode
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.netflixclone.plugins.*
import kotlinx.coroutines.launch

class PluginDetailsActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        PluginRepository.init(this)
        window.statusBarColor = android.graphics.Color.BLACK
        window.navigationBarColor = android.graphics.Color.BLACK
        val id = intent.getIntExtra("id", 0)
        setContentView(ComposeView(this).apply { setContent { DetailsUi(this@PluginDetailsActivity, id, intent.getStringExtra("t").orEmpty(), intent.getStringExtra("p")) } })
    }

    companion object {
        fun start(ctx: Context, mediaId: Int, title: String? = null, posterUrl: String? = null) {
            ctx.startActivity(Intent(ctx, PluginDetailsActivity::class.java).apply { putExtra("id", mediaId); putExtra("t", title); putExtra("p", posterUrl) })
        }
    }
}

private val EP_REGEX = Regex("S(\\d+)\\s*E(\\d+)", RegexOption.IGNORE_CASE)

@Composable
private fun DetailsUi(act: AppCompatActivity, id: Int, fTitle: String, fPoster: String?) {
    val scope = rememberCoroutineScope(); val lifecycle = LocalLifecycleOwner.current
    val cached = remember(id) { PluginRepository.getCachedItem(id) }
    val quick = remember(id) { PluginRepository.getQuickMeta(act, id) }
    var data by remember(id) { mutableStateOf(PluginRepository.getCachedDetailsOrDisk(act, id)) }
    var loading by remember(id) { mutableStateOf(data == null) }
    var err by remember { mutableStateOf<String?>(null) }
    var retryTick by remember { mutableStateOf(0) }; var busy by remember { mutableStateOf(false) }
    var tab by remember { mutableStateOf(if (data?.isSeries == true && data?.episodes.orEmpty().isNotEmpty()) 0 else 1) }
    var season by remember { mutableStateOf(1) }
    val histVer = WatchHistoryStore.version
    var inMyList by remember(id, histVer) { mutableStateOf(WatchHistoryStore.isInMyList(act, id)) }
    var rating by remember(id, histVer) { mutableStateOf(WatchHistoryStore.getRating(act, id)) }
    var showRate by remember { mutableStateOf(false) }
    var plotExpanded by remember { mutableStateOf(false) }
    var showSeasonSheet by remember { mutableStateOf(false) }
    var serverPick by remember { mutableStateOf<Triple<List<ExtractorLink>, String, String?>?>(null) }
    var resume by remember(id, histVer) { mutableStateOf(WatchHistoryStore.getContinueEntry(act, id)) }
    val dlVer = DownloadStore.version

    DisposableEffect(lifecycle, id) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) { inMyList = WatchHistoryStore.isInMyList(act, id); rating = WatchHistoryStore.getRating(act, id); resume = WatchHistoryStore.getContinueEntry(act, id) } }
        lifecycle.lifecycle.addObserver(obs); onDispose { lifecycle.lifecycle.removeObserver(obs) }
    }

    LaunchedEffect(id, retryTick) {
        if (data != null && retryTick == 0) {
            season = WatchHistoryStore.getContinueEntry(act, id)?.episodeLabel?.let { EP_REGEX.find(it)?.groupValues?.getOrNull(1)?.toIntOrNull() } ?: (data!!.episodes.map { it.season ?: 1 }.minOrNull() ?: 1)
            loading = false; return@LaunchedEffect
        }
        loading = true; err = null
        PluginRepository.loadMediaDetails(act, id, true).onSuccess { res ->
            data = res
            season = WatchHistoryStore.getContinueEntry(act, id)?.episodeLabel?.let { EP_REGEX.find(it)?.groupValues?.getOrNull(1)?.toIntOrNull() } ?: (res.episodes.map { it.season ?: 1 }.minOrNull() ?: 1)
            tab = if (res.isSeries && res.episodes.isNotEmpty()) 0 else 1
        }.onFailure { err = it.message ?: "Failed to load" }
        loading = false
    }

    val apiName = cached?.apiName?.takeIf { it.isNotBlank() }
    val title = data?.title?.takeIf { PluginRepository.isRealTitle(it, apiName) } ?: quick?.title?.takeIf { PluginRepository.isRealTitle(it, apiName) } ?: cached?.title?.takeIf { PluginRepository.isRealTitle(it, apiName) } ?: fTitle.takeIf { PluginRepository.isRealTitle(it, apiName) } ?: ""
    val playTitle = title.ifBlank { "Netflix" }
    val hero = PluginRepository.toBackdropUrl(data?.backdropUrl ?: quick?.backdropUrl ?: data?.posterUrl ?: cached?.posterUrl ?: fPoster)
    val posterSave = data?.posterUrl ?: quick?.posterUrl ?: cached?.posterUrl ?: fPoster
    val isSeries = data?.isSeries ?: quick?.isSeries ?: false
    val eps = data?.episodes.orEmpty()
    val seasons = remember(eps) { eps.map { it.season ?: 1 }.distinct().sorted() }
    val curEps = remember(eps, season) { eps.filter { (it.season ?: 1) == season } }
    val recs = data?.recommendations.orEmpty()

    fun savedEntry() = SavedMediaEntry(id, playTitle, cached?.url.orEmpty(), apiName.orEmpty(), posterSave, isSeries)
    fun openPlayer(l: ExtractorLink, lbl: String, ep: String?) {
        PluginRepository.lastStreamHeaders = buildMap { putAll(l.headers); if (l.referer.isNotBlank() && !containsKey("Referer")) put("Referer", l.referer) }
        PlayerActivity.start(act, lbl, l.url, mediaId = id, episodeLabel = ep, posterUrl = posterSave, isSeries = isSeries)
    }

    fun play(url: String?, lbl: String, ep: String?, pick: Boolean) {
        if (busy || url.isNullOrBlank()) return; busy = true
        scope.launch {
            val res = PluginRepository.extractPlayableLinks(act, id, url); busy = false
            res.onSuccess { links ->
                if (pick && links.size > 1) {
                    serverPick = Triple(links, lbl, ep)
                } else openPlayer(links.first(), lbl, ep)
            }.onFailure { Toast.makeText(act, it.message ?: "No stream", Toast.LENGTH_LONG).show() }
        }
    }

    fun startDownload(dataUrl: String?, epTag: String?) {
        if (busy || dataUrl.isNullOrBlank()) return
        val (st, pct) = DownloadStore.getState(act, id, epTag)
        if (st == DownloadState.DOWNLOADING) { Toast.makeText(act, "Downloading ${epTag ?: playTitle} ($pct%)...", Toast.LENGTH_SHORT).show(); return }
        if (st == DownloadState.COMPLETED) { Toast.makeText(act, "${epTag ?: playTitle} already downloaded", Toast.LENGTH_SHORT).show(); return }
        busy = true; Toast.makeText(act, "Preparing download...", Toast.LENGTH_SHORT).show()
        scope.launch {
            val res = PluginRepository.extractPlayableLinks(act, id, dataUrl); busy = false
            res.onSuccess { links ->
                val b = links.first(); val hdrs = buildMap { putAll(b.headers); if (b.referer.isNotBlank() && !containsKey("Referer")) put("Referer", b.referer) }
                DownloadStore.enqueueDownload(act, id, playTitle, epTag, posterSave, hero, b.url, dataUrl, apiName.orEmpty(), isSeries, b.quality, hdrs, PluginRepository.lastSubtitles)
                Toast.makeText(act, "Downloading ${epTag ?: playTitle}...", Toast.LENGTH_SHORT).show()
            }.onFailure { Toast.makeText(act, it.message ?: "Download failed", Toast.LENGTH_LONG).show() }
        }
    }

    fun primaryEp(): Pair<Episode?, String?> {
        if (!isSeries) return null to null
        resume?.episodeLabel?.let { EP_REGEX.find(it) }?.let { m ->
            val s = m.groupValues[1].toIntOrNull(); val e = m.groupValues[2].toIntOrNull()
            eps.firstOrNull { (it.season ?: 1) == s && it.episode == e }?.let { return it to "S$s E$e" }
        }
        val f = curEps.firstOrNull(); return f to f?.let { "S$season E${it.episode ?: 1}" }
    }

    fun playTop(pick: Boolean) { val (ep, tag) = primaryEp(); play(ep?.data ?: data?.movieDataUrl, if (tag != null) "$playTitle $tag" else playTitle, tag, pick) }
    fun dlTop() { val (ep, tag) = primaryEp(); startDownload(ep?.data ?: data?.movieDataUrl, tag) }

    LazyColumn(Modifier.fillMaxSize().background(Color.Black), contentPadding = PaddingValues(bottom = 28.dp)) {
        item { DetailsHeroBanner(hero, title, !loading && data != null, { act.finish() }, { TabSignals.openCast(act) }, { playTop(true) }) { playTop(false) } }
        item {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                if (data != null || quick != null) Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("N ", color = Color(0xFFE50914), fontSize = 14.sp, fontWeight = FontWeight.Black)
                    Text(if (isSeries) "SERIES" else "FILM", color = Color(0xFFB8B8C2), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                }
                if (title.isNotBlank()) Text(title, color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                if (data != null || quick != null) Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    (data?.year ?: quick?.year)?.let { Text("$it", color = Color(0xFFB8B8C2), fontSize = 13.sp) }
                    if (isSeries && seasons.isNotEmpty()) Text("${seasons.size} ${if (seasons.size == 1) "Season" else "Seasons"}", color = Color(0xFFB8B8C2), fontSize = 13.sp)
                    Text("HD", color = Color.White, fontSize = 10.sp, modifier = Modifier.border(1.dp, Color(0xFF6A6A74), RoundedCornerShape(3.dp)).padding(horizontal = 4.dp, vertical = 1.dp))
                    (data?.ratingText ?: quick?.ratingText)?.let { Text("★ $it", color = Color(0xFF46D369), fontSize = 13.sp, fontWeight = FontWeight.Bold) }
                    data?.durationMins?.takeIf { it > 0 }?.let { m -> Text(if (m >= 60) "${m / 60}h ${m % 60}m" else "${m}m", color = Color(0xFFB8B8C2), fontSize = 13.sp) }
                }
                Spacer(Modifier.height(14.dp))
                when {
                    loading -> DetailsSkeletonBlock()
                    err != null -> Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(err.orEmpty(), color = Color(0xFFFF6B6B), fontSize = 13.sp); Spacer(Modifier.height(10.dp))
                        Row(Modifier.clip(RoundedCornerShape(6.dp)).background(Color(0xFFE50914)).clickable { retryTick++ }.padding(horizontal = 20.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Refresh, null, tint = Color.White, modifier = Modifier.size(18.dp)); Text("  Retry", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    else -> {
                        val (_, epTag) = primaryEp(); val hasRes = (resume?.positionMs ?: 0L) > 5_000L
                        val liveTop = DownloadStore.progressMap[DownloadStore.makeKey(id, epTag)]
                        val (topSt, topPct) = remember(id, epTag, dlVer, liveTop) { DownloadStore.getState(act, id, epTag) }
                        val btnTxt = when { busy -> " Extracting..."; hasRes && epTag != null -> " Resume $epTag"; hasRes -> " Resume (${WatchHistoryStore.formatTime(resume!!.positionMs)})"; epTag != null -> " Play $epTag"; else -> " Play" }
                        val dlTxt = when (topSt) { DownloadState.COMPLETED -> "Downloaded"; DownloadState.FAILED -> "Retry Download"; DownloadState.DOWNLOADING -> if (topPct > 0) "Downloading $topPct%" else "Downloading..."; else -> if (epTag != null) "Download ${epTag.replace(" ", ":")}" else "Download" }
                        DetailsPlayButtons(btnTxt, dlTxt, topSt, if (hasRes) resume?.progress else null, busy, { playTop(false) }) { dlTop() }
                        data?.tags?.take(5)?.takeIf { it.isNotEmpty() }?.let { Text(it.joinToString("  •  "), color = Color(0xFFDADAE0), fontSize = 12.sp, modifier = Modifier.padding(top = 12.dp)) }
                        data?.plot?.takeIf { it.isNotBlank() }?.let { Text(it, color = Color(0xFFE6E6EC), fontSize = 13.5.sp, lineHeight = 19.sp, maxLines = if (plotExpanded) Int.MAX_VALUE else 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp).clickable { plotExpanded = !plotExpanded }) }
                        data?.actors?.take(6)?.takeIf { it.isNotEmpty() }?.let { Text("Starring: ${it.joinToString(", ")}", color = Color(0xFF9A9AA6), fontSize = 12.sp, maxLines = if (plotExpanded) 4 else 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp).clickable { plotExpanded = !plotExpanded }) }
                        DetailsActionSection(
                            inMyList, rating, showRate, if (topSt == DownloadState.DOWNLOADING) "$topPct%" else if (isSeries) "Download\nSeason $season" else "Download", topSt,
                            { inMyList = WatchHistoryStore.toggleMyList(act, savedEntry()); Toast.makeText(act, if (inMyList) "Added to My List" else "Removed from My List", Toast.LENGTH_SHORT).show() },
                            { showRate = !showRate }, { showRate = false },
                            { r -> rating = WatchHistoryStore.setRating(act, savedEntry(), r); showRate = false },
                            { act.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, "Watch $playTitle on Netflix") }, "Share")) },
                            { dlTop() }
                        )
                    }
                }
            }
        }
        if (!loading && data != null && (eps.isNotEmpty() || recs.isNotEmpty())) {
            item {
                Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    Divider(color = Color(0xFF24242C), thickness = 1.dp)
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) { if (eps.isNotEmpty()) DetailsTabBtn("Episodes", tab == 0) { tab = 0 }; if (recs.isNotEmpty()) DetailsTabBtn("More Like This", tab == 1) { tab = 1 } }
                }
            }
            if (tab == 0 && eps.isNotEmpty()) {
                if (seasons.size > 1) item {
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp).clip(RoundedCornerShape(6.dp)).background(NightflixColors.Control).clickable {
                        showSeasonSheet = true
                    }.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Season $season", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold); Icon(Icons.Default.KeyboardArrowDown, null, tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                }
                itemsIndexed(curEps) { i, ep ->
                    val epTag = "S$season E${ep.episode ?: (i + 1)}"
                    val epProg = DownloadStore.progressMap[DownloadStore.makeKey(id, epTag)]
                    val (epSt, epPct) = remember(id, epTag, dlVer, epProg) { DownloadStore.getState(act, id, epTag) }
                    DetailsEpRow(i, ep, hero, epSt, epPct, { play(ep.data, "$playTitle $epTag", epTag, false) }) { startDownload(ep.data, epTag) }
                }
            } else if (recs.isNotEmpty()) itemsIndexed(recs.chunked(3)) { _, row -> DetailsRecRow(row) { rid, rt, rp -> PluginDetailsActivity.start(act, rid, rt, rp) } }
        }
    }

    if (showSeasonSheet && seasons.size > 1) {
        NightflixOptionSheet(
            title = "Select Season",
            options = seasons.map { "Season $it" },
            selectedIndex = seasons.indexOf(season),
            onDismiss = { showSeasonSheet = false }
        ) { i ->
            seasons.getOrNull(i)?.let { season = it }
            showSeasonSheet = false
        }
    }

    serverPick?.let { (links, lbl, ep) ->
        NightflixOptionSheet(
            title = "Select Server",
            subtitle = "${links.size} streams available",
            options = links.map { l -> l.name.ifBlank { "Server" } + if (l.quality > 0) "  •  ${l.quality}p" else "" },
            onDismiss = { serverPick = null }
        ) { i ->
            serverPick = null
            links.getOrNull(i)?.let { openPlayer(it, lbl, ep) }
        }
    }
}

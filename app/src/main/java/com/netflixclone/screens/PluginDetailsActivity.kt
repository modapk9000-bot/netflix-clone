package com.netflixclone.screens

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import coil.compose.AsyncImage
import com.lagradost.cloudstream3.Episode
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.netflixclone.data_models.Media
import com.netflixclone.plugins.PluginRepository
import com.netflixclone.plugins.ResolvedPluginContent
import com.netflixclone.plugins.SavedMediaEntry
import com.netflixclone.plugins.WatchHistoryStore
import kotlinx.coroutines.launch

class PluginDetailsActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        PluginRepository.init(this)
        window.statusBarColor = android.graphics.Color.BLACK
        window.navigationBarColor = android.graphics.Color.BLACK
        val id = intent.getIntExtra("id", 0)
        val t = intent.getStringExtra("t").orEmpty()
        val p = intent.getStringExtra("p")
        setContentView(ComposeView(this).apply { setContent { DetailsUi(this@PluginDetailsActivity, id, t, p) } })
    }

    companion object {
        fun start(ctx: Context, mediaId: Int, title: String? = null, posterUrl: String? = null) {
            ctx.startActivity(Intent(ctx, PluginDetailsActivity::class.java).apply {
                putExtra("id", mediaId); putExtra("t", title); putExtra("p", posterUrl)
            })
        }
    }
}

private val EP_REGEX = Regex("S(\\d+)\\s*E(\\d+)", RegexOption.IGNORE_CASE)

@Composable
private fun DetailsUi(act: AppCompatActivity, id: Int, fTitle: String, fPoster: String?) {
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current
    val cached = remember(id) { PluginRepository.getCachedItem(id) }
    var data by remember { mutableStateOf<ResolvedPluginContent?>(null) }
    var loading by remember { mutableStateOf(true) }
    var err by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var tab by remember { mutableStateOf(0) }
    var season by remember { mutableStateOf(1) }
    var inMyList by remember(id) { mutableStateOf(WatchHistoryStore.isInMyList(act, id)) }
    var resumeEntry by remember(id) { mutableStateOf(WatchHistoryStore.getContinueEntry(act, id)) }

    DisposableEffect(lifecycle, id) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) {
                inMyList = WatchHistoryStore.isInMyList(act, id)
                resumeEntry = WatchHistoryStore.getContinueEntry(act, id)
            }
        }
        lifecycle.lifecycle.addObserver(obs)
        onDispose { lifecycle.lifecycle.removeObserver(obs) }
    }

    LaunchedEffect(id) {
        loading = true; err = null
        PluginRepository.loadMediaDetails(act, id).onSuccess { res ->
            data = res
            val savedEp = WatchHistoryStore.getContinueEntry(act, id)?.episodeLabel
            val savedSeason = savedEp?.let { EP_REGEX.find(it)?.groupValues?.getOrNull(1)?.toIntOrNull() }
            season = savedSeason ?: (res.episodes.map { e -> e.season ?: 1 }.minOrNull() ?: 1)
            tab = if (res.isSeries && res.episodes.isNotEmpty()) 0 else 1
        }.onFailure { err = it.message ?: "Failed to load" }
        loading = false
    }

    val apiName = cached?.apiName?.takeIf { it.isNotBlank() }
    val title = data?.title?.takeIf { it.isNotBlank() }
        ?: cached?.title?.takeIf { it.isNotBlank() && !it.equals(apiName, true) }
        ?: fTitle.takeIf { it.isNotBlank() && !it.equals(apiName, true) } ?: ""
    val playTitle = title.ifBlank { apiName ?: "Nightflix" }
    val hero = data?.backdropUrl ?: data?.posterUrl ?: cached?.posterUrl ?: fPoster
    val posterForSave = data?.posterUrl ?: cached?.posterUrl ?: fPoster
    val isSeries = data?.isSeries == true
    val eps = data?.episodes.orEmpty()
    val seasons = remember(eps) { eps.map { it.season ?: 1 }.distinct().sorted() }
    val curEps = remember(eps, season) { eps.filter { (it.season ?: 1) == season } }
    val recs = data?.recommendations.orEmpty()

    fun openPlayer(link: ExtractorLink, label: String, epTag: String?) {
        PluginRepository.lastStreamHeaders = buildMap {
            putAll(link.headers)
            if (link.referer.isNotBlank() && !containsKey("Referer")) put("Referer", link.referer)
        }
        PlayerActivity.start(act, title = label, streamUrl = link.url, mediaId = id, episodeLabel = epTag, posterUrl = posterForSave, isSeries = isSeries)
    }

    fun play(url: String?, label: String, epTag: String?, pick: Boolean) {
        if (busy || url.isNullOrBlank()) return
        busy = true
        scope.launch {
            val res = PluginRepository.extractPlayableLinks(act, id, url)
            busy = false
            res.onSuccess { links ->
                if (pick && links.size > 1) {
                    val items = links.map { l -> l.name.ifBlank { "Server" } + if (l.quality > 0) " (${l.quality}p)" else "" }.toTypedArray()
                    AlertDialog.Builder(act, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                        .setTitle("Select Server").setItems(items) { _, i -> openPlayer(links[i], label, epTag) }.show()
                } else openPlayer(links.first(), label, epTag)
            }.onFailure { Toast.makeText(act, it.message ?: "No stream", Toast.LENGTH_LONG).show() }
        }
    }

    fun resolvePrimaryEpisode(): Pair<Episode?, String?> {
        if (!isSeries) return null to null
        val savedEpTag = resumeEntry?.episodeLabel
        val match = savedEpTag?.let { EP_REGEX.find(it) }
        if (match != null) {
            val sNum = match.groupValues[1].toIntOrNull()
            val eNum = match.groupValues[2].toIntOrNull()
            val found = eps.firstOrNull { (it.season ?: 1) == sNum && it.episode == eNum }
            if (found != null) return found to "S$sNum E$eNum"
        }
        val first = curEps.firstOrNull()
        return first to (first?.let { "S$season E${it.episode ?: 1}" })
    }

    fun playTop(pick: Boolean) {
        val (ep, epTag) = resolvePrimaryEpisode()
        val label = if (epTag != null) "$playTitle $epTag" else playTitle
        play(ep?.data ?: data?.movieDataUrl, label, epTag, pick)
    }

    LazyColumn(Modifier.fillMaxSize().background(Color.Black), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color(0xFF141418))) {
                AsyncImage(hero, title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x88000000), Color.Transparent, Color.Black))))
                Box(Modifier.align(Alignment.TopStart).padding(12.dp).size(36.dp).clip(CircleShape).background(Color(0xAA101014)).clickable { act.finish() }, Alignment.Center) {
                    Icon(Icons.Default.ArrowBack, null, tint = Color.White, modifier = Modifier.size(20.dp))
                }
                if (!loading && data != null) {
                    Box(Modifier.align(Alignment.Center).size(52.dp).clip(CircleShape).background(Color(0xBB000000)).border(1.5.dp, Color.White, CircleShape).clickable { playTop(false) }, Alignment.Center) {
                        Icon(Icons.Default.PlayArrow, null, tint = Color.White, modifier = Modifier.size(28.dp))
                    }
                }
            }
        }
        item {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                if (!loading && data != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("N ", color = Color(0xFFE50914), fontSize = 14.sp, fontWeight = FontWeight.Black)
                        Text(if (isSeries) "SERIES" else "FILM", color = Color(0xFFB8B8C2), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        apiName?.let { Text(it, color = Color.White, fontSize = 11.sp, modifier = Modifier.padding(start = 8.dp).clip(RoundedCornerShape(4.dp)).background(Color(0xFF23232B)).padding(horizontal = 6.dp, vertical = 2.dp)) }
                    }
                }
                if (title.isNotBlank()) Text(title, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                if (!loading && data != null) {
                    Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        data?.year?.let { Text("$it", color = Color(0xFFB8B8C2), fontSize = 13.sp) }
                        Text("HD", color = Color.White, fontSize = 10.sp, modifier = Modifier.border(1.dp, Color(0xFF6A6A74), RoundedCornerShape(3.dp)).padding(horizontal = 4.dp, vertical = 1.dp))
                        data?.ratingText?.let { Text("★ $it", color = Color(0xFF46D369), fontSize = 13.sp, fontWeight = FontWeight.Bold) }
                        data?.durationMins?.takeIf { it > 0 }?.let { m -> Text(if (m >= 60) "${m / 60}h ${m % 60}m" else "${m}m", color = Color(0xFFB8B8C2), fontSize = 13.sp) }
                    }
                }
                Spacer(Modifier.height(12.dp))
                when {
                    loading -> Row(Modifier.fillMaxWidth().padding(vertical = 28.dp), Arrangement.Center, Alignment.CenterVertically) {
                        CircularProgressIndicator(color = Color(0xFFE50914), strokeWidth = 2.5.dp, modifier = Modifier.size(24.dp))
                        Text("  Loading details...", color = Color(0xFFB8B8C2), fontSize = 14.sp)
                    }
                    err != null -> Text(err.orEmpty(), color = Color(0xFFFF6B6B), fontSize = 13.sp)
                    else -> {
                        val (_, primaryEpTag) = resolvePrimaryEpisode()
                        val hasResume = (resumeEntry?.positionMs ?: 0L) > 5_000L
                        val playBtnText = when {
                            busy -> " Extracting..."
                            hasResume && primaryEpTag != null -> " Resume $primaryEpTag"
                            hasResume -> " Resume (${WatchHistoryStore.formatTime(resumeEntry!!.positionMs)})"
                            primaryEpTag != null -> " Play $primaryEpTag"
                            else -> " Play"
                        }
                        Row(Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(6.dp)).background(Color.White).clickable(enabled = !busy) { playTop(false) }, Arrangement.Center, Alignment.CenterVertically) {
                            Icon(Icons.Default.PlayArrow, null, tint = Color.Black, modifier = Modifier.size(22.dp))
                            Text(playBtnText, color = Color.Black, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        }
                        if (hasResume && (resumeEntry?.progress ?: 0f) > 0f) {
                            Box(Modifier.fillMaxWidth().padding(top = 6.dp).height(3.dp).clip(RoundedCornerShape(2.dp)).background(Color(0xFF2E2E38))) {
                                Box(Modifier.fillMaxHeight().fillMaxWidth(resumeEntry!!.progress).background(Color(0xFFE50914)))
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(Modifier.weight(1.25f).height(42.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xFF26262E)).clickable(enabled = !busy) { playTop(true) }, Arrangement.Center, Alignment.CenterVertically) {
                                Icon(Icons.Default.Menu, null, tint = Color.White, modifier = Modifier.size(18.dp))
                                Text("  Servers / Quality", color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                            Row(
                                Modifier.weight(0.75f).height(42.dp).clip(RoundedCornerShape(6.dp))
                                    .background(if (inMyList) Color(0xFF1F2B22) else Color(0xFF26262E))
                                    .border(1.dp, if (inMyList) Color(0xFF46D369) else Color.Transparent, RoundedCornerShape(6.dp))
                                    .clickable {
                                        val entry = SavedMediaEntry(id, playTitle, cached?.url.orEmpty(), apiName.orEmpty(), posterForSave, isSeries)
                                        inMyList = WatchHistoryStore.toggleMyList(act, entry)
                                        Toast.makeText(act, if (inMyList) "Added to My List" else "Removed from My List", Toast.LENGTH_SHORT).show()
                                    },
                                Arrangement.Center, Alignment.CenterVertically
                            ) {
                                Icon(if (inMyList) Icons.Default.Check else Icons.Default.Add, null, tint = if (inMyList) Color(0xFF46D369) else Color.White, modifier = Modifier.size(18.dp))
                                Text(" My List", color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        data?.tags?.take(5)?.takeIf { it.isNotEmpty() }?.let { Text(it.joinToString(" • "), color = Color(0xFFDADAE0), fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp)) }
                        data?.plot?.takeIf { it.isNotBlank() }?.let { Text(it, color = Color(0xFFE6E6EC), fontSize = 13.sp, lineHeight = 19.sp, modifier = Modifier.padding(top = 6.dp)) }
                        data?.actors?.take(6)?.takeIf { it.isNotEmpty() }?.let { Text("Starring: ${it.joinToString(", ")}", color = Color(0xFF9A9AA6), fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp)) }
                    }
                }
            }
        }
        if (!loading && data != null && (eps.isNotEmpty() || recs.isNotEmpty())) {
            item {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    if (eps.isNotEmpty()) TabBtn("Episodes", tab == 0) { tab = 0 }
                    if (recs.isNotEmpty()) TabBtn("More Like This", tab == 1) { tab = 1 }
                }
            }
            if (tab == 0 && eps.isNotEmpty()) {
                if (seasons.size > 1) {
                    item {
                        Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xFF26262E)).clickable {
                            AlertDialog.Builder(act, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle("Select Season")
                                .setItems(seasons.map { "Season $it" }.toTypedArray()) { _, i -> season = seasons[i] }.show()
                        }.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Season $season", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Icon(Icons.Default.KeyboardArrowDown, null, tint = Color.White, modifier = Modifier.size(18.dp))
                        }
                    }
                }
                itemsIndexed(curEps) { i, ep ->
                    val epTag = "S$season E${ep.episode ?: (i + 1)}"
                    val lbl = "$playTitle $epTag"
                    EpRow(i, ep, hero, { play(ep.data, lbl, epTag, false) }, { play(ep.data, lbl, epTag, true) })
                }
            } else if (recs.isNotEmpty()) {
                itemsIndexed(recs.chunked(3)) { _, row ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { r ->
                            val (rid, rt, rp) = when (r) {
                                is Media.Movie -> Triple(r.id, r.title, r.posterPath)
                                is Media.Tv -> Triple(r.id, r.name, r.posterPath)
                                else -> Triple(0, "", null)
                            }
                            if (rid != 0) Box(Modifier.weight(1f).aspectRatio(0.68f).clip(RoundedCornerShape(6.dp)).background(Color(0xFF1A1A22)).clickable { PluginDetailsActivity.start(act, rid, rt, rp) }) {
                                AsyncImage(rp, rt, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                            } else Spacer(Modifier.weight(1f))
                        }
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun TabBtn(label: String, sel: Boolean, onClick: () -> Unit) {
    Column(Modifier.clickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.width(68.dp).height(3.5.dp).clip(RoundedCornerShape(2.dp)).background(if (sel) Color(0xFFE50914) else Color.Transparent))
        Spacer(Modifier.height(6.dp))
        Text(label, color = if (sel) Color.White else Color(0xFF8C8C96), fontSize = 14.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun EpRow(idx: Int, ep: Episode, fb: String?, onPlay: () -> Unit, onSrv: () -> Unit) {
    val num = ep.episode ?: (idx + 1)
    val name = ep.name?.ifBlank { null } ?: "Episode $num"
    Column(Modifier.fillMaxWidth().clickable(onClick = onPlay).padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(120.dp).height(68.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xFF1A1A22))) {
                AsyncImage(ep.posterUrl ?: fb, name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                Box(Modifier.align(Alignment.Center).size(30.dp).clip(CircleShape).background(Color(0xAA000000)).border(1.dp, Color.White, CircleShape), Alignment.Center) {
                    Icon(Icons.Default.PlayArrow, null, tint = Color.White, modifier = Modifier.size(16.dp))
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("$num. $name", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                ep.runTime?.takeIf { it > 0 }?.let { Text("${it}m", color = Color(0xFF9A9AA6), fontSize = 12.sp) }
            }
            Text("HD", color = Color.White, fontSize = 11.sp, modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(Color(0xFF24242E)).clickable(onClick = onSrv).padding(horizontal = 8.dp, vertical = 6.dp))
        }
        ep.description?.takeIf { it.isNotBlank() }?.let { Text(it, color = Color(0xFF9E9EA8), fontSize = 12.sp, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 5.dp)) }
    }
}

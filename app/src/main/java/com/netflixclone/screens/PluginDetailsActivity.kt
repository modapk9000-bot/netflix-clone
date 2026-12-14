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
import androidx.compose.material.icons.filled.ArrowBack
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.lagradost.cloudstream3.Episode
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.netflixclone.data_models.Media
import com.netflixclone.plugins.PluginRepository
import com.netflixclone.plugins.ResolvedPluginContent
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

@Composable
private fun DetailsUi(act: AppCompatActivity, id: Int, fTitle: String, fPoster: String?) {
    val scope = rememberCoroutineScope()
    val cached = remember(id) { PluginRepository.getCachedItem(id) }
    var data by remember { mutableStateOf<ResolvedPluginContent?>(null) }
    var loading by remember { mutableStateOf(true) }
    var err by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var tab by remember { mutableStateOf(0) }
    var season by remember { mutableStateOf(1) }

    LaunchedEffect(id) {
        loading = true; err = null
        PluginRepository.loadMediaDetails(act, id).onSuccess {
            data = it
            season = it.episodes.map { e -> e.season ?: 1 }.minOrNull() ?: 1
            tab = if (it.isSeries && it.episodes.isNotEmpty()) 0 else 1
        }.onFailure { err = it.message ?: "Failed to load" }
        loading = false
    }

    fun open(link: ExtractorLink, title: String) {
        PluginRepository.lastStreamHeaders = buildMap {
            putAll(link.headers)
            if (link.referer.isNotBlank() && !containsKey("Referer")) put("Referer", link.referer)
        }
        PlayerActivity.start(act, title = title, streamUrl = link.url)
    }

    fun play(url: String?, title: String, pick: Boolean) {
        if (busy || url.isNullOrBlank()) return
        busy = true
        scope.launch {
            val res = PluginRepository.extractPlayableLinks(act, id, url)
            busy = false
            res.onSuccess { links ->
                if (pick && links.size > 1) {
                    val items = links.map { l -> l.name.ifBlank { "Server" } + if (l.quality > 0) " (${l.quality}p)" else "" }.toTypedArray()
                    AlertDialog.Builder(act, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                        .setTitle("Select Server").setItems(items) { _, i -> open(links[i], title) }.show()
                } else open(links.first(), title)
            }.onFailure { Toast.makeText(act, it.message ?: "No stream", Toast.LENGTH_LONG).show() }
        }
    }

    val apiName = cached?.apiName?.takeIf { it.isNotBlank() }
    val title = data?.title?.takeIf { it.isNotBlank() }
        ?: cached?.title?.takeIf { it.isNotBlank() && !it.equals(apiName, true) }
        ?: fTitle.takeIf { it.isNotBlank() && !it.equals(apiName, true) } ?: ""
    val playTitle = title.ifBlank { apiName ?: "Nightflix" }
    val hero = data?.backdropUrl ?: data?.posterUrl ?: cached?.posterUrl ?: fPoster
    val isSeries = data?.isSeries == true
    val eps = data?.episodes.orEmpty()
    val seasons = remember(eps) { eps.map { it.season ?: 1 }.distinct().sorted() }
    val curEps = remember(eps, season) { eps.filter { (it.season ?: 1) == season } }
    val recs = data?.recommendations.orEmpty()

    fun playTop(pick: Boolean) {
        val ep = if (isSeries) curEps.firstOrNull() else null
        play(ep?.data ?: data?.movieDataUrl, if (ep != null) "$playTitle S$season E${ep.episode ?: 1}" else playTitle, pick)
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
                        Row(Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(6.dp)).background(Color.White).clickable(enabled = !busy) { playTop(false) }, Arrangement.Center, Alignment.CenterVertically) {
                            Icon(Icons.Default.PlayArrow, null, tint = Color.Black, modifier = Modifier.size(22.dp))
                            Text(if (busy) " Extracting..." else if (isSeries) " Play S$season E${curEps.firstOrNull()?.episode ?: 1}" else " Play", color = Color.Black, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(Modifier.fillMaxWidth().height(42.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xFF26262E)).clickable(enabled = !busy) { playTop(true) }, Arrangement.Center, Alignment.CenterVertically) {
                            Icon(Icons.Default.Menu, null, tint = Color.White, modifier = Modifier.size(18.dp))
                            Text("  Select Server / Quality", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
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
                    val lbl = "$playTitle S$season E${ep.episode ?: (i + 1)}"
                    EpRow(i, ep, hero, { play(ep.data, lbl, false) }, { play(ep.data, lbl, true) })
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

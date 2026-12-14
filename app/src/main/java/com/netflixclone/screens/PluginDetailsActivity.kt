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

        val mediaId = intent.getIntExtra(EXTRA_ID, 0)
        val fallbackTitle = intent.getStringExtra(EXTRA_TITLE).orEmpty()
        val fallbackPoster = intent.getStringExtra(EXTRA_POSTER)

        setContentView(ComposeView(this).apply {
            setContent {
                PluginDetailsScreen(this@PluginDetailsActivity, mediaId, fallbackTitle, fallbackPoster)
            }
        })
    }

    companion object {
        private const val EXTRA_ID = "extra_media_id"
        private const val EXTRA_TITLE = "extra_title"
        private const val EXTRA_POSTER = "extra_poster"

        fun start(context: Context, mediaId: Int, title: String? = null, posterUrl: String? = null) {
            val intent = Intent(context, PluginDetailsActivity::class.java).apply {
                putExtra(EXTRA_ID, mediaId)
                if (!title.isNullOrBlank()) putExtra(EXTRA_TITLE, title)
                if (!posterUrl.isNullOrBlank()) putExtra(EXTRA_POSTER, posterUrl)
            }
            context.startActivity(intent)
        }
    }
}

@Composable
private fun PluginDetailsScreen(
    activity: AppCompatActivity,
    mediaId: Int,
    fallbackTitle: String,
    fallbackPoster: String?
) {
    val scope = rememberCoroutineScope()
    val cached = remember(mediaId) { PluginRepository.getCachedItem(mediaId) }
    var content by remember { mutableStateOf<ResolvedPluginContent?>(null) }
    var loading by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var extracting by remember { mutableStateOf(false) }
    var tab by remember { mutableStateOf(0) }
    var season by remember { mutableStateOf(1) }

    LaunchedEffect(mediaId) {
        loading = true
        errorMsg = null
        PluginRepository.loadMediaDetails(activity, mediaId).onSuccess { res ->
            content = res
            season = res.episodes.map { it.season ?: 1 }.minOrNull() ?: 1
            tab = if (res.isSeries && res.episodes.isNotEmpty()) 0 else 1
        }.onFailure { errorMsg = it.message ?: "Failed to load details" }
        loading = false
    }

    fun playLink(link: ExtractorLink, title: String) {
        PluginRepository.lastStreamHeaders = buildMap {
            putAll(link.headers)
            if (link.referer.isNotBlank() && !containsKey("Referer")) put("Referer", link.referer)
        }
        PlayerActivity.start(activity, title = title, streamUrl = link.url)
    }

    fun startStream(dataUrl: String?, title: String, pickServer: Boolean) {
        if (extracting) return
        if (dataUrl.isNullOrBlank()) {
            Toast.makeText(activity, "No stream data available", Toast.LENGTH_SHORT).show()
            return
        }
        extracting = true
        scope.launch {
            val res = PluginRepository.extractPlayableLinks(activity, mediaId, dataUrl)
            extracting = false
            res.onSuccess { links ->
                if (pickServer && links.size > 1) {
                    val items = links.map { l ->
                        val q = if (l.quality > 0) " (${l.quality}p)" else ""
                        l.name.ifBlank { l.source } + q
                    }.toTypedArray()
                    AlertDialog.Builder(activity, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                        .setTitle("Select Server / Quality")
                        .setItems(items) { _, i -> playLink(links[i], title) }
                        .setNegativeButton("Cancel", null)
                        .show()
                } else {
                    playLink(links.first(), title)
                }
            }.onFailure {
                Toast.makeText(activity, it.message ?: "No playable stream found", Toast.LENGTH_LONG).show()
            }
        }
    }

    val title = content?.title?.takeIf { it.isNotBlank() }
        ?: cached?.title?.takeIf { it.isNotBlank() }
        ?: fallbackTitle.ifBlank { "Nightflix" }
    val hero = content?.backdropUrl ?: content?.posterUrl ?: cached?.posterUrl ?: fallbackPoster
    val isSeries = content?.isSeries == true
    val episodes = content?.episodes.orEmpty()
    val seasons = remember(episodes) { episodes.map { it.season ?: 1 }.distinct().sorted() }
    val seasonEps = remember(episodes, season) { episodes.filter { (it.season ?: 1) == season } }
    val recs = content?.recommendations.orEmpty()

    fun playPrimary(pickServer: Boolean) {
        val ep = if (isSeries) seasonEps.firstOrNull() else null
        val url = if (ep != null) ep.data else content?.movieDataUrl
        val label = if (ep != null) "$title - S$season E${ep.episode ?: 1}" else title
        startStream(url, label, pickServer)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(Color.Black),
        contentPadding = PaddingValues(bottom = 32.dp)
    ) {
        item {
            Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color(0xFF141418))) {
                AsyncImage(hero, title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x88000000), Color.Transparent, Color(0xCC000000), Color.Black))))
                Box(
                    Modifier.align(Alignment.TopStart).padding(14.dp).size(38.dp).clip(CircleShape)
                        .background(Color(0xAA101014)).clickable { activity.finish() },
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.Default.ArrowBack, "Back", tint = Color.White, modifier = Modifier.size(22.dp)) }

                if (!loading && content != null) {
                    Box(
                        Modifier.align(Alignment.Center).size(56.dp).clip(CircleShape).background(Color(0xBB000000))
                            .border(1.5.dp, Color.White.copy(alpha = 0.8f), CircleShape).clickable { playPrimary(false) },
                        contentAlignment = Alignment.Center
                    ) { Icon(Icons.Default.PlayArrow, "Play", tint = Color.White, modifier = Modifier.size(32.dp)) }
                }
            }
        }

        item {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("N", color = Color(0xFFE50914), fontSize = 14.sp, fontWeight = FontWeight.Black)
                    Spacer(Modifier.width(4.dp))
                    Text(if (isSeries) "SERIES" else "FILM", color = Color(0xFFB8B8C2), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                    cached?.apiName?.takeIf { it.isNotBlank() }?.let { src ->
                        Spacer(Modifier.width(8.dp))
                        Text(src, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(Color(0xFF23232B)).padding(horizontal = 7.dp, vertical = 2.dp))
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(title, color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    content?.year?.let { Text(it.toString(), color = Color(0xFFB8B8C2), fontSize = 13.sp) }
                    Text("HD", color = Color(0xFFE0E0E6), fontSize = 10.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.border(1.dp, Color(0xFF6A6A74), RoundedCornerShape(3.dp)).padding(horizontal = 5.dp, vertical = 1.dp))
                    content?.ratingText?.let { Text("★ $it", color = Color(0xFF46D369), fontSize = 13.sp, fontWeight = FontWeight.Bold) }
                    content?.durationMins?.takeIf { it > 0 }?.let { m ->
                        Text(if (m >= 60) "${m / 60}h ${m % 60}m" else "${m}m", color = Color(0xFFB8B8C2), fontSize = 13.sp)
                    }
                    if (isSeries && seasons.isNotEmpty()) {
                        Text(if (seasons.size > 1) "${seasons.size} Seasons" else "${episodes.size} Episodes", color = Color(0xFFB8B8C2), fontSize = 13.sp)
                    }
                }
                Spacer(Modifier.height(14.dp))

                when {
                    loading -> Row(Modifier.fillMaxWidth().padding(vertical = 22.dp), Arrangement.Center, Alignment.CenterVertically) {
                        CircularProgressIndicator(color = Color(0xFFE50914), strokeWidth = 2.5.dp, modifier = Modifier.size(24.dp))
                        Spacer(Modifier.width(10.dp))
                        Text("Loading details...", color = Color(0xFFB8B8C2), fontSize = 14.sp)
                    }
                    errorMsg != null -> Text(errorMsg.orEmpty(), color = Color(0xFFFF6B6B), fontSize = 13.sp, modifier = Modifier.padding(vertical = 10.dp))
                    else -> {
                        Row(
                            Modifier.fillMaxWidth().height(46.dp).clip(RoundedCornerShape(6.dp)).background(Color.White)
                                .clickable(enabled = !extracting) { playPrimary(false) },
                            Arrangement.Center, Alignment.CenterVertically
                        ) {
                            if (extracting) {
                                CircularProgressIndicator(color = Color.Black, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Extracting Stream...", color = Color.Black, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            } else {
                                Icon(Icons.Default.PlayArrow, null, tint = Color.Black, modifier = Modifier.size(24.dp))
                                Spacer(Modifier.width(6.dp))
                                val playText = if (isSeries) "Play S$season E${seasonEps.firstOrNull()?.episode ?: 1}" else "Play"
                                Text(playText, color = Color.Black, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(
                            Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xFF26262E))
                                .clickable(enabled = !extracting) { playPrimary(true) },
                            Arrangement.Center, Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Menu, null, tint = Color.White, modifier = Modifier.size(19.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Select Server / Quality", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Spacer(Modifier.height(12.dp))
                        content?.tags?.take(5)?.takeIf { it.isNotEmpty() }?.let { t ->
                            Text(t.joinToString("  •  "), color = Color(0xFFDADAE0), fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                            Spacer(Modifier.height(8.dp))
                        }
                        content?.plot?.takeIf { it.isNotBlank() }?.let { p ->
                            Text(p, color = Color(0xFFE6E6EC), fontSize = 13.5.sp, lineHeight = 20.sp)
                            Spacer(Modifier.height(10.dp))
                        }
                        content?.actors?.take(6)?.takeIf { it.isNotEmpty() }?.let { cast ->
                            Text("Starring: ${cast.joinToString(", ")}", color = Color(0xFF9A9AA6), fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Spacer(Modifier.height(10.dp))
                        }
                    }
                }
            }
        }

        if (!loading && content != null && (episodes.isNotEmpty() || recs.isNotEmpty())) {
            item {
                Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFF24242C)))
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                        if (episodes.isNotEmpty()) DetailTab("Episodes", tab == 0) { tab = 0 }
                        if (recs.isNotEmpty()) DetailTab("More Like This", tab == 1) { tab = 1 }
                    }
                }
            }
            if (tab == 0 && episodes.isNotEmpty()) {
                if (seasons.size > 1) {
                    item {
                        Box(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                            Row(
                                Modifier.clip(RoundedCornerShape(6.dp)).background(Color(0xFF26262E)).clickable {
                                    val labels = seasons.map { "Season $it" }.toTypedArray()
                                    AlertDialog.Builder(activity, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                                        .setTitle("Select Season")
                                        .setItems(labels) { _, i -> season = seasons[i] }
                                        .show()
                                }.padding(horizontal = 14.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Season $season", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                Spacer(Modifier.width(6.dp))
                                Icon(Icons.Default.KeyboardArrowDown, null, tint = Color.White, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
                itemsIndexed(seasonEps) { idx, ep ->
                    val epLabel = "$title - S$season E${ep.episode ?: (idx + 1)}"
                    EpisodeItem(idx, ep, hero, { startStream(ep.data, epLabel, false) }, { startStream(ep.data, epLabel, true) })
                }
            } else if (recs.isNotEmpty()) {
                itemsIndexed(recs.chunked(3)) { _, row ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { rec ->
                            val (id, rTitle, rPoster) = when (rec) {
                                is Media.Movie -> Triple(rec.id, rec.title, rec.posterPath)
                                is Media.Tv -> Triple(rec.id, rec.name, rec.posterPath)
                                is Media.Person -> Triple(rec.id, rec.name, rec.profilePath)
                            }
                            Box(Modifier.weight(1f).aspectRatio(0.68f).clip(RoundedCornerShape(6.dp)).background(Color(0xFF1A1A22))
                                .clickable { PluginDetailsActivity.start(activity, id, rTitle, rPoster) }) {
                                AsyncImage(rPoster, rTitle, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                            }
                        }
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailTab(label: String, selected: Boolean, onClick: () -> Unit) {
    Column(Modifier.clickable(onClick = onClick).padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.width(64.dp).height(3.dp).background(if (selected) Color(0xFFE50914) else Color.Transparent))
        Spacer(Modifier.height(8.dp))
        Text(label, color = if (selected) Color.White else Color(0xFF8C8C96), fontSize = 14.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun EpisodeItem(index: Int, ep: Episode, fallbackThumb: String?, onPlay: () -> Unit, onServer: () -> Unit) {
    val num = ep.episode ?: (index + 1)
    val name = ep.name?.takeIf { it.isNotBlank() } ?: "Episode $num"
    Column(Modifier.fillMaxWidth().clickable(onClick = onPlay).padding(horizontal = 16.dp, vertical = 9.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(124.dp).height(70.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xFF1A1A22))) {
                AsyncImage(ep.posterUrl ?: fallbackThumb, name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                Box(Modifier.align(Alignment.Center).size(32.dp).clip(CircleShape).background(Color(0xAA000000))
                    .border(1.dp, Color.White.copy(alpha = 0.8f), CircleShape), Alignment.Center) {
                    Icon(Icons.Default.PlayArrow, null, tint = Color.White, modifier = Modifier.size(18.dp))
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("$num. $name", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                ep.runTime?.takeIf { it > 0 }?.let { Text("${it}m", color = Color(0xFF9A9AA6), fontSize = 12.sp) }
            }
            Text("HD", color = Color(0xFFB8B8C2), fontSize = 11.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(Color(0xFF24242E)).clickable(onClick = onServer).padding(horizontal = 8.dp, vertical = 6.dp))
        }
        ep.description?.takeIf { it.isNotBlank() }?.let { d ->
            Spacer(Modifier.height(6.dp

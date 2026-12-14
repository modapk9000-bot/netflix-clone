package com.netflixclone.screens

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Color as AndroidColor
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
        window.statusBarColor = AndroidColor.BLACK
        window.navigationBarColor = AndroidColor.BLACK

        val mediaId = intent.getIntExtra(EXTRA_MEDIA_ID, 0)
        val fallbackTitle = intent.getStringExtra(EXTRA_TITLE).orEmpty()
        val fallbackPoster = intent.getStringExtra(EXTRA_POSTER)

        setContentView(
            ComposeView(this).apply {
                setContent {
                    PluginDetailsScreen(
                        activity = this@PluginDetailsActivity,
                        mediaId = mediaId,
                        fallbackTitle = fallbackTitle,
                        fallbackPoster = fallbackPoster,
                        onBack = { finish() },
                        onOpenMedia = { rec ->
                            when (rec) {
                                is Media.Movie -> start(this@PluginDetailsActivity, rec.id, rec.title, rec.posterPath)
                                is Media.Tv -> start(this@PluginDetailsActivity, rec.id, rec.name, rec.posterPath)
                                is Media.Person -> start(this@PluginDetailsActivity, rec.id, rec.name, rec.profilePath)
                            }
                        }
                    )
                }
            }
        )
    }

    companion object {
        private const val EXTRA_MEDIA_ID = "extra_media_id"
        private const val EXTRA_TITLE = "extra_title"
        private const val EXTRA_POSTER = "extra_poster"

        fun start(context: Context, mediaId: Int, title: String? = null, posterUrl: String? = null) {
            val intent = Intent(context, PluginDetailsActivity::class.java).apply {
                putExtra(EXTRA_MEDIA_ID, mediaId)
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
    fallbackPoster: String?,
    onBack: () -> Unit,
    onOpenMedia: (Media) -> Unit
) {
    val scope = rememberCoroutineScope()
    val cachedItem = remember(mediaId) { PluginRepository.getCachedItem(mediaId) }
    var content by remember { mutableStateOf<ResolvedPluginContent?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var isExtracting by remember { mutableStateOf(false) }
    var selectedTab by remember { mutableStateOf(0) }
    var selectedSeason by remember { mutableStateOf(1) }

    LaunchedEffect(mediaId) {
        isLoading = true
        errorMessage = null
        PluginRepository.loadMediaDetails(activity, mediaId).onSuccess { resolved ->
            content = resolved
            selectedSeason = resolved.episodes.map { it.season ?: 1 }.minOrNull() ?: 1
            selectedTab = if (resolved.isSeries && resolved.episodes.isNotEmpty()) 0 else 1
        }.onFailure { err ->
            errorMessage = err.message ?: "Failed to load details"
        }
        isLoading = false
    }

    fun playLink(link: ExtractorLink, title: String) {
        PluginRepository.lastStreamHeaders = buildMap {
            putAll(link.headers)
            if (link.referer.isNotBlank() && !containsKey("Referer")) {
                put("Referer", link.referer)
            }
        }
        PlayerActivity.start(activity, title = title, streamUrl = link.url)
    }

    fun triggerStream(dataUrl: String?, title: String, pickServer: Boolean) {
        if (isExtracting) return
        if (dataUrl.isNullOrBlank()) {
            Toast.makeText(activity, "No stream data available", Toast.LENGTH_SHORT).show()
            return
        }
        isExtracting = true
        scope.launch {
            val res = PluginRepository.extractPlayableLinks(activity, mediaId, dataUrl)
            isExtracting = false
            res.onSuccess { links ->
                if (pickServer && links.size > 1) {
                    val labels = links.map { link ->
                        val q = if (link.quality > 0) " (${link.quality}p)" else ""
                        link.name.ifBlank { link.source } + q
                    }.toTypedArray()
                    AlertDialog.Builder(activity, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                        .setTitle("Select Server / Quality")
                        .setItems(labels) { _, which -> playLink(links[which], title) }
                        .setNegativeButton("Cancel", null)
                        .show()
                } else {
                    playLink(links.first(), title)
                }
            }.onFailure { err ->
                Toast.makeText(activity, err.message ?: "No playable stream found", Toast.LENGTH_LONG).show()
            }
        }
    }

    val displayTitle = content?.title?.takeIf { it.isNotBlank() }
        ?: cachedItem?.title?.takeIf { it.isNotBlank() }
        ?: fallbackTitle.ifBlank { "Nightflix" }
    val heroImage = content?.backdropUrl ?: content?.posterUrl ?: cachedItem?.posterUrl ?: fallbackPoster
    val isSeries = content?.isSeries == true
    val episodes = content?.episodes.orEmpty()
    val seasons = remember(episodes) { episodes.map { it.season ?: 1 }.distinct().sorted() }
    val seasonEpisodes = remember(episodes, selectedSeason) {
        episodes.filter { (it.season ?: 1) == selectedSeason }
    }
    val recommendations = content?.recommendations.orEmpty()

    fun launchPrimary(pickServer: Boolean) {
        if (isSeries && seasonEpisodes.isNotEmpty()) {
            val first = seasonEpisodes.first()
            val label = "$displayTitle - S$selectedSeason E${first.episode ?: 1}"
            triggerStream(first.data, label, pickServer)
        } else {
            triggerStream(content?.movieDataUrl, displayTitle, pickServer)
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
        contentPadding = PaddingValues(bottom = 36.dp)
    ) {
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .background(Color(0xFF141418))
            ) {
                AsyncImage(
                    model = heroImage,
                    contentDescription = displayTitle,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color(0x88000000), Color.Transparent, Color(0xCC000000), Color.Black)
                            )
                        )
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(14.dp)
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(Color(0xAA101014))
                        .clickable(onClick = onBack),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.ArrowBack, "Back", tint = Color.White, modifier = Modifier.size(22.dp))
                }
                if (!isLoading && content != null) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(58.dp)
                            .clip(CircleShape)
                            .background(Color(0xBB000000))
                            .border(1.5.dp, Color.White.copy(alpha = 0.8f), CircleShape)
                            .clickable(onClick = { launchPrimary(false) }),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.PlayArrow, "Play", tint = Color.White, modifier = Modifier.size(34.dp))
                    }
                }
            }
        }

        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("N", color = Color(0xFFE50914), fontSize = 14.sp, fontWeight = FontWeight.Black)
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = if (isSeries) "SERIES" else "FILM",
                        color = Color(0xFFB8B8C2),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 2.sp
                    )
                    if (!cachedItem?.apiName.isNullOrBlank()) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = cachedItem?.apiName.orEmpty(),
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color(0xFF23232B))
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = displayTitle,
                    color = Color.White,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    content?.year?.let { Text(it.toString(), color = Color(0xFFB8B8C2), fontSize = 13.sp) }
                    Text(
                        text = "HD",
                        color = Color(0xFFE0E0E6),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .border(1.dp, Color(0xFF6A6A74), RoundedCornerShape(3.dp))
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                    )
                    content?.ratingText?.let {
                        Text("★ $it", color = Color(0xFF46D369), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                    content?.durationMins?.takeIf { it > 0 }?.let { mins ->
                        val text = if (mins >= 60) "${mins / 60}h ${mins % 60}m" else "${mins}m"
                        Text(text, color = Color(0xFFB8B8C2), fontSize = 13.sp)
                    }
                    if (isSeries && seasons.isNotEmpty()) {
                        val count = if (seasons.size > 1) "${seasons.size} Seasons" else "${episodes.size} Episodes"
                        Text(count, color = Color(0xFFB8B8C2), fontSize = 13.sp)
                    }
                }
                Spacer(Modifier.height(16.dp))

                if (isLoading) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(
                            color = Color(0xFFE50914),
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(26.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                        Text("Loading details...", color = Color(0xFFB8B8C2), fontSize = 14.sp)
                    }
                } else if (errorMessage != null) {
                    Text(
                        text = errorMessage.orEmpty(),
                        color = Color(0xFFFF6B6B),
                        fontSize = 13.sp,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color.White)
                            .clickable(enabled = !isExtracting, onClick = { launchPrimary(false) }),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (isExtracting) {
                            CircularProgressIndicator(
                                color = Color.Black,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Extracting Stream...", color = Color.Black, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        } else {
                            Icon(Icons.Default.PlayArrow, null, tint = Color.Black, modifier = Modifier.size(24.dp))
                            Spacer(Modifier.width(6.dp))
                            val label = if (isSeries) {
                                "Play S$selectedSeason E${seasonEpisodes.firstOrNull()?.episode ?: 1}"
                            } else {
                                "Play"
                            }
                            Text(label, color = Color.Black, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFF26262E))
                            .clickable(enabled = !isExtracting, onClick = { launchPrimary(true) }),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Menu, null, tint = Color.White, modifier = Modifier.size(19.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Select Server / Quality", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(Modifier.height(14.dp))

                    val tags = content?.tags.orEmpty().take(5)
                    if (tags.isNotEmpty()) {
                        Text(
                            text = tags.joinToString("  •  "),
                            color = Color(0xFFDADAE0),
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                    content?.plot?.takeIf { it.isNotBlank() }?.let { plotText ->
                        Text(plotText, color = Color(0xFFE6E6EC), fontSize = 13.5.sp, lineHeight = 20.sp)
                        Spacer(Modifier.height(10.dp))
                    }
                    val cast = content?.actors.orEmpty().take(6)
                    if (cast.isNotEmpty()) {
                        Text(
                            text = "Starring: ${cast.joinToString(", ")}",
                            color = Color(0xFF9A9AA6),
                            fontSize = 12.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(12.dp))
                    }
                }
            }
        }

        if (!isLoading && content != null && (episodes.isNotEmpty() || recommendations.isNotEmpty())) {
            item {
                Column(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(Color(0xFF24242C)))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(24.dp)
                    ) {
                        if (episodes.isNotEmpty()) {
                            NetflixTabButton("Episodes", selectedTab == 0) { selectedTab = 0 }
                        }
                        if (recommendations.isNotEmpty()) {
                            NetflixTabButton("More Like This", selectedTab == 1) { selectedTab = 1 }
                        }
                    }
                }
            }

            if (selectedTab == 0 && episodes.isNotEmpty()) {
                if (seasons.size > 1) {
                    item {
                        Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerS

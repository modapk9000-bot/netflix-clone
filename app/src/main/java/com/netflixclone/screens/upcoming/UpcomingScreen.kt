package com.netflixclone.screens.upcoming

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.*
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.netflixclone.data.FeedItem
import com.netflixclone.data_models.Media
import com.netflixclone.plugins.*
import com.netflixclone.screens.*
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

private const val CLIP_UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
private data class ClipStream(val streamUrl: String, val headers: Map<String, String>)
private val clipStreamCache = ConcurrentHashMap<Int, ClipStream>()

private suspend fun resolveClipStream(ctx: Context, mediaId: Int): ClipStream? {
    clipStreamCache[mediaId]?.let { return it }
    val d = PluginRepository.loadMediaDetails(ctx, mediaId, false).getOrNull() ?: return null
    val dataUrl = d.episodes.firstOrNull()?.data ?: d.movieDataUrl ?: return null
    val best = PluginRepository.extractPlayableLinks(ctx, mediaId, dataUrl).getOrNull()?.firstOrNull() ?: return null
    val hdrs = buildMap { putAll(best.headers); if (best.referer.isNotBlank() && !containsKey("Referer")) put("Referer", best.referer) }
    return ClipStream(best.url, hdrs).also { clipStreamCache[mediaId] = it }
}

@Composable
fun UpcomingScreen() {
    val act = LocalContext.current as FragmentActivity
    val lifecycle = LocalLifecycleOwner.current
    val tabTick = TabSignals.newHotTick
    val visible = TabSignals.activeTab == 1 && TabSignals.activeOverlay == null

    var clips by remember { mutableStateOf<List<Pair<String, Media>>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var muted by remember { mutableStateOf(false) }
    var paused by remember { mutableStateOf(false) }
    var listVer by remember { mutableStateOf(0) }
    var resumed by remember { mutableStateOf(true) }
    val listState = rememberLazyListState()

    LaunchedEffect(tabTick) {
        PluginRepository.init(act)
        if (clips.isEmpty()) loading = true
        val rows = PluginRepository.fetchHomeRows(act).filterIsInstance<FeedItem.HorizontalList>()
        clips = rows.flatMap { r -> r.data.map { r.title to it } }.distinctBy { mediaId(it.second) }.take(24)
        loading = false; listVer++
    }

    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) { resumed = true; listVer++ }
            else if (e == Lifecycle.Event.ON_PAUSE) resumed = false
        }
        lifecycle.lifecycle.addObserver(obs); onDispose { lifecycle.lifecycle.removeObserver(obs) }
    }

    val curIdx by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val mid = (info.viewportStartOffset + info.viewportEndOffset) / 2
            info.visibleItemsInfo.minByOrNull { abs((it.offset + it.size / 2) - mid) }?.index ?: listState.firstVisibleItemIndex
        }
    }

    LaunchedEffect(listState.isScrollInProgress) {
        if (!listState.isScrollInProgress && clips.isNotEmpty()) {
            val target = curIdx.coerceIn(0, clips.lastIndex)
            if (listState.firstVisibleItemIndex != target || listState.firstVisibleItemScrollOffset != 0) listState.animateScrollToItem(target)
        }
    }
    LaunchedEffect(curIdx) { paused = false }

    val activeId = clips.getOrNull(curIdx)?.second?.let(::mediaId) ?: 0
    var activePreview by remember { mutableStateOf<ClipStream?>(null) }
    var loadingStream by remember { mutableStateOf(false) }

    LaunchedEffect(activeId, visible) {
        if (!visible || activeId == 0) { activePreview = null; loadingStream = false; return@LaunchedEffect }
        activePreview = null; loadingStream = true
        activePreview = resolveClipStream(act, activeId)
        loadingStream = false
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        when {
            loading && clips.isEmpty() -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator(color = Color(0xFFE50914), strokeWidth = 2.5.dp) }
            clips.isEmpty() -> Box(Modifier.fillMaxSize().padding(24.dp), Alignment.Center) { Text("Loading Netflix Clips...", color = Color(0xFF9A9AA6), fontSize = 14.sp) }
            else -> LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                itemsIndexed(clips, key = { i, (_, m) -> "clip_${mediaId(m)}_$i" }) { idx, (rowLabel, media) ->
                    val isCur = idx == curIdx
                    Box(Modifier.fillParentMaxSize()) {
                        ClipFullPage(
                            act, media, rowLabel, if (isCur) activePreview else null,
                            isCur && visible && resumed && !paused, isCur && loadingStream,
                            muted, isCur && paused, listVer, { paused = !paused }, { muted = !muted }, { listVer++ }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ClipFullPage(
    act: FragmentActivity, media: Media, rowLabel: String, preview: ClipStream?,
    shouldPlay: Boolean, loadingStream: Boolean, muted: Boolean, paused: Boolean, listVer: Int,
    onTogglePause: () -> Unit, onToggleMute: () -> Unit, onListChanged: () -> Unit
) {
    val (id, rawT, poster) = mediaTriple(media)
    val cached = remember(id) { PluginRepository.getCachedItem(id) }
    val metaVer = PluginRepository.metaVersion
    val quick = remember(id, metaVer) { if (id != 0) PluginRepository.getQuickMeta(act, id) else null }
    val apiName = cached?.apiName?.takeIf { it.isNotBlank() }
    val title = quick?.title?.takeIf { it.isNotBlank() } ?: rawT.takeIf { it.isNotBlank() && !it.equals(apiName, true) } ?: rowLabel
    val genres = quick?.tags?.take(3)?.takeIf { it.isNotEmpty() }?.joinToString(", ") ?: rowLabel
    val plot = quick?.plot?.takeIf { it.isNotBlank() }
    val isSeries = quick?.isSeries ?: (media is Media.Tv)
    val inList = remember(id, listVer) { WatchHistoryStore.isInMyList(act, id) }
    var videoReady by remember(preview?.streamUrl) { mutableStateOf(false) }

    fun openDetails() { PluginDetailsActivity.start(act, id, title, poster) }

    Box(Modifier.fillMaxSize().background(Color.Black).clickable(onClick = onTogglePause)) {
        AsyncImage(poster, title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        if (preview != null) {
            ClipExoPreview(act, preview, shouldPlay, muted) { videoReady = true }
            if (!videoReady) AsyncImage(poster, title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x66000000), Color.Transparent, Color.Transparent, Color(0xBB000000), Color(0xF5000000)))))

        if (paused) {
            Box(Modifier.align(Alignment.Center).size(62.dp).clip(CircleShape).background(Color(0x99000000)).border(1.5.dp, Color.White, CircleShape), Alignment.Center) {
                Icon(Icons.Filled.PlayArrow, "Resume", tint = Color.White, modifier = Modifier.size(34.dp))
            }
        } else if (loadingStream && !videoReady) {
            CircularProgressIndicator(color = Color(0xFFE50914), strokeWidth = 2.dp, modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(18.dp).size(18.dp))
        }

        Column(Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(end = 14.dp, bottom = 96.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.dp)) {
            ClipActionCircle(onToggleMute) { MuteSpeakerIcon(muted) }
            ClipActionCircle({
                val added = WatchHistoryStore.toggleMyList(act, SavedMediaEntry(id, title, cached?.url.orEmpty(), apiName.orEmpty(), quick?.posterUrl ?: poster, isSeries))
                onListChanged(); Toast.makeText(act, if (added) "Added to My List" else "Removed from My List", Toast.LENGTH_SHORT).show()
            }) { Icon(if (inList) Icons.Filled.Check else Icons.Filled.Add, "My List", tint = if (inList) Color(0xFF46D369) else Color.White, modifier = Modifier.size(26.dp)) }
            ClipActionCircle({
                act.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, "Watch $title on Netflix") }, "Share"))
            }) { NetflixSharePlaneIcon(Modifier.size(23.dp)) }
            var pFoc by remember { mutableStateOf(false) }
            Box(Modifier.size(46.dp).graphicsLayer { val s = if (pFoc) 1.10f else 1f; scaleX = s; scaleY = s }.clip(CircleShape).border(if (pFoc) 2.5.dp else 1.8.dp, Color.White, CircleShape).background(Color(0xFF1A1A22)).onFocusChanged { pFoc = it.isFocused }.clickable { openDetails() }) {
                AsyncImage(poster, title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            }
        }

        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth(0.76f).navigationBarsPadding().padding(start = 16.dp, bottom = 96.dp).clickable { openDetails() }) {
            Text(title, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (genres.isNotBlank()) Text(genres, color = Color(0xFFE0E0E8), fontSize = 12.5.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
            Text(if (!plot.isNullOrBlank()) "$plot  ...more" else "Tap for episodes & details  ...more", color = Color(0xFFC2C2CC), fontSize = 12.5.sp, lineHeight = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun ClipExoPreview(ctx: Context, link: ClipStream, play: Boolean, muted: Boolean, onFirstFrame: () -> Unit) {
    val player = remember(link.streamUrl) {
        val hdrs = mutableMapOf<String, String>()
        link.headers.forEach { (k, v) -> if (k.isNotBlank() && v.isNotBlank() && !k.equals("Host", true)) hdrs[k] = v }
        val uaKey = hdrs.keys.firstOrNull { it.equals("User-Agent", true) }
        val ua = uaKey?.let { hdrs.remove(it) }?.takeIf { it.isNotBlank() } ?: CLIP_UA
        val http = DefaultHttpDataSource.Factory().setUserAgent(ua).setAllowCrossProtocolRedirects(true).setConnectTimeoutMs(12000).setReadTimeoutMs(15000)
        if (hdrs.isNotEmpty()) http.setDefaultRequestProperties(hdrs)
        ExoPlayer.Builder(ctx).setMediaSourceFactory(DefaultMediaSourceFactory(http)).build().apply {
            val b = MediaItem.Builder().setUri(link.streamUrl)
            if (link.streamUrl.contains("m3u8", true)) b.setMimeType(MimeTypes.APPLICATION_M3U8)
            setMediaItem(b.build()); repeatMode = Player.REPEAT_MODE_ONE
            addListener(object : Player.Listener { override fun onRenderedFirstFrame() { onFirstFrame() } })
            prepare()
        }
    }
    LaunchedEffect(player, play) { player.playWhenReady = play }
    LaunchedEffect(player, muted) { player.volume = if (muted) 0f else 1f }
    DisposableEffect(player) { onDispose { player.release() } }
    AndroidView({ c -> PlayerView(c).apply { useController = false; resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM; this.player = player } }, Modifier.fillMaxSize()) { it.player = player }
}

@Composable
private fun ClipActionCircle(onClick: () -> Unit, icon: @Composable () -> Unit) {
    var f by remember { mutableStateOf(false) }
    Box(Modifier.size(44.dp).graphicsLayer { val s = if (f) 1.10f else 1f; scaleX = s; scaleY = s }.clip(CircleShape).background(if (f) Color(0x55FFFFFF) else Color(0x40000000)).border(if (f) 1.8.dp else 0.6.dp, if (f) Color.White else Color(0x30FFFFFF), CircleShape).onFocusChanged { f = it.isFocused }.clickable(onClick = onClick), Alignment.Center) { icon() }
}

@Composable
private fun MuteSpeakerIcon(muted: Boolean) {
    Canvas(Modifier.size(22.dp)) {
        val sw = 1.8.dp.toPx()
        val p = Path().apply {
            moveTo(2.dp.toPx(), size.height * 0.36f); lineTo(6.5.dp.toPx(), size.height * 0.36f)
            lineTo(11.5.dp.toPx(), size.height * 0.16f); lineTo(11.5.dp.toPx(), size.height * 0.84f)
            lineTo(6.5.dp.toPx(), size.height * 0.64f); lineTo(2.dp.toPx(), size.height * 0.64f); close()
        }
        drawPath(p, Color.White, style = Stroke(sw, join = StrokeJoin.Round))
        if (muted) {
            drawLine(Color.White, Offset(14.5.dp.toPx(), size.height * 0.34f), Offset(20.dp.toPx(), size.height * 0.66f), sw, StrokeCap.Round)
            drawLine(Color.White, Offset(20.dp.toPx(), size.height * 0.34f), Offset(14.5.dp.toPx(), size.height * 0.66f), sw, StrokeCap.Round)
        } else {
            drawArc(Color.White, -45f, 90f, false, Offset(11.dp.toPx(), size.height * 0.28f), Size(7.dp.toPx(), size.height * 0.44f), style = Stroke(sw, cap = StrokeCap.Round))
            drawArc(Color.White, -45f, 90f, false, Offset(13.dp.toPx(), size.height * 0.16f), Size(9.dp.toPx(), size.height * 0.68f), style = Stroke(sw, cap = StrokeCap.Round))
        }
    }
}

private fun mediaId(m: Media) = when (m) { is Media.Movie -> m.id; is Media.Tv -> m.id; is Media.Person -> m.id }
private fun mediaTriple(m: Media) = when (m) { is Media.Movie -> Triple(m.id, m.title, m.posterPath); is Media.Tv -> Triple(m.id, m.name, m.posterPath); is Media.Person -> Triple(m.id, m.name, null) }

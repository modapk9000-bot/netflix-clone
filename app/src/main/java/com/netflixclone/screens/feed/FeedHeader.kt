package com.netflixclone.screens.feed

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.*
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.netflixclone.R
import com.netflixclone.constants.ImageSize
import com.netflixclone.data_models.Media
import com.netflixclone.extensions.getPosterUrl
import com.netflixclone.helpers.getGenresText
import com.netflixclone.plugins.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun FeedHeader(
    data: Media,
    playFocusRequester: FocusRequester = remember { FocusRequester() },
    onPlayClick: (Media) -> Unit = {},
    onInfoClick: (Media) -> Unit,
    onMyListChanged: () -> Unit = {},
    onAmbientColor: (Color) -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current
    val cfg = LocalConfiguration.current
    val isTv = remember(cfg) { (cfg.uiMode and Configuration.UI_MODE_TYPE_MASK) == Configuration.UI_MODE_TYPE_TELEVISION || cfg.screenWidthDp > cfg.screenHeightDp }
    val density = LocalDensity.current
    val statusTop = remember(density) { val id = context.resources.getIdentifier("status_bar_height", "dimen", "android"); with(density) { if (id > 0) context.resources.getDimensionPixelSize(id).toDp() else 28.dp } }

    val mediaId = when (data) { is Media.Movie -> data.id; is Media.Tv -> data.id; is Media.Person -> data.id }
    val isPlugin = remember(mediaId) { mediaId != 0 && PluginRepository.isPluginMedia(mediaId) }
    val cached = remember(mediaId) { PluginRepository.getCachedItem(mediaId) }
    var quick by remember(mediaId) { mutableStateOf(if (isPlugin) PluginRepository.getQuickMeta(context, mediaId) else null) }
    var inMyList by remember(mediaId) { mutableStateOf(WatchHistoryStore.isInMyList(context, mediaId)) }
    var tick by remember(mediaId) { mutableStateOf(0) }

    DisposableEffect(lifecycle, mediaId) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) { inMyList = WatchHistoryStore.isInMyList(context, mediaId); if (isPlugin && quick == null) tick++ } }
        lifecycle.lifecycle.addObserver(obs); onDispose { lifecycle.lifecycle.removeObserver(obs) }
    }

    LaunchedEffect(mediaId, tick) {
        if (isPlugin && quick == null) {
            PluginRepository.getQuickMeta(context, mediaId)?.let { quick = it; return@LaunchedEffect }
            PluginRepository.loadMediaDetails(context, mediaId, false).onSuccess { quick = QuickMediaMeta(it.title, it.year, it.isSeries, it.ratingText, it.tags, it.posterUrl, it.backdropUrl) }
        }
    }

    val baseTitle = when (data) { is Media.Movie -> data.title; is Media.Tv -> data.name; else -> "" }
    val sourceBadge = cached?.apiName?.takeIf { it.isNotBlank() }
    val title = quick?.title?.takeIf { it.isNotBlank() } ?: baseTitle.takeIf { it.isNotBlank() && !it.equals(sourceBadge, true) } ?: ""
    val isSeries = quick?.isSeries ?: (data is Media.Tv)
    val basePoster = when (data) { is Media.Movie -> data.getPosterUrl(ImageSize.ORIGINAL); is Media.Tv -> data.getPosterUrl(ImageSize.ORIGINAL); else -> null }
    val heroImage = if (isTv) quick?.backdropUrl ?: quick?.posterUrl ?: basePoster else quick?.posterUrl ?: basePoster
    val imgReq = remember(heroImage) { ImageRequest.Builder(context).data(heroImage).crossfade(220).build() }

    var rawAmbient by remember { mutableStateOf(Color(0xFF28283B)) }
    LaunchedEffect(heroImage) { extractAmbientColor(context, heroImage)?.let { rawAmbient = it; onAmbientColor(it) } }
    val ambient by animateColorAsState(rawAmbient, tween(600))
    val ambientMid = remember(ambient) { Color(ambient.red * 0.5f, ambient.green * 0.5f, ambient.blue * 0.5f, 1f) }

    val baseGenres = when (data) { is Media.Movie -> getGenresText(data.genreIds).orEmpty(); is Media.Tv -> getGenresText(data.genreIds).orEmpty(); else -> "" }
    val metaLine = remember(quick, cached, baseGenres) {
        val tags = quick?.tags.orEmpty().filter { it.isNotBlank() }.take(3)
        if (tags.isNotEmpty()) tags.joinToString("  •  ")
        else buildList { (quick?.year ?: cached?.year)?.let { add("$it") }; quick?.ratingText?.let { add("★ $it") }; if (baseGenres.isNotBlank()) add(baseGenres) }.joinToString("  •  ")
    }

    fun toggleList() {
        inMyList = WatchHistoryStore.toggleMyList(context, SavedMediaEntry(mediaId, title.ifBlank { baseTitle.ifBlank { "Nightflix" } }, cached?.url.orEmpty(), cached?.apiName.orEmpty(), quick?.posterUrl ?: cached?.posterUrl ?: basePoster, isSeries))
        onMyListChanged()
    }

    var playF by remember { mutableStateOf(false) }; var listF by remember { mutableStateOf(false) }; var infoF by remember { mutableStateOf(false) }

    if (isTv) {
        Box(Modifier.fillMaxWidth().height(320.dp).background(Brush.verticalGradient(listOf(ambient, Color.Black)))) {
            AsyncImage(imgReq, title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(Color(0xF008080A), Color(0xAE08080A), Color.Transparent))))
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(ambient.copy(0.55f), Color.Transparent, Color.Black))))
            Column(Modifier.align(Alignment.BottomStart).fillMaxWidth(0.68f).padding(start = 28.dp, bottom = 22.dp, end = 24.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(painterResource(R.drawable.ic_netflix_short_logo), null, Modifier.size(18.dp))
                    Spacer(Modifier.width(5.dp)); Text(if (isSeries) "SERIES" else "FILM", color = Color(0xFFE6E6EA), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.5.sp)
                    sourceBadge?.let { Spacer(Modifier.width(8.dp)); Text(it, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(Color(0x66000000)).padding(horizontal = 6.dp, vertical = 2.dp)) }
                }
                if (title.isNotBlank()) { Spacer(Modifier.height(6.dp)); Text(title, color = Color.White, fontSize = 27.sp, fontWeight = FontWeight.Black, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                if (metaLine.isNotBlank()) { Spacer(Modifier.height(6.dp)); Text(metaLine, color = Color(0xFFDCE0EC), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(Modifier.height(40.dp).graphicsLayer { val s = if (playF) 1.06f else 1f; scaleX = s; scaleY = s }.clip(RoundedCornerShape(6.dp)).background(Color.White).border(if (playF) 2.5.dp else 0.dp, if (playF) colorResource(R.color.red) else Color.Transparent, RoundedCornerShape(6.dp)).focusRequester(playFocusRequester).onFocusChanged { playF = it.isFocused }.clickable { onPlayClick(data) }.padding(horizontal = 22.dp), verticalAlignment = Alignment.CenterVertically) {
                        Image(painterResource(R.drawable.ic_play), null, Modifier.size(20.dp), colorFilter = ColorFilter.tint(Color.Black)); Spacer(Modifier.width(6.dp)); Text("Play", color = Color.Black, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                    Row(Modifier.height(40.dp).graphicsLayer { val s = if (listF) 1.06f else 1f; scaleX = s; scaleY = s }.clip(RoundedCornerShape(6.dp)).background(Color(0x45FFFFFF)).border(if (listF) 2.dp else 0.dp, if (listF) Color.White else Color.Transparent, RoundedCornerShape(6.dp)).onFocusChanged { listF = it.isFocused }.clickable { toggleList() }.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (inMyList) Icons.Filled.Check else Icons.Filled.Add, null, tint = Color.White, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(5.dp)); Text("My List", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Row(Modifier.height(40.dp).graphicsLayer { val s = if (infoF) 1.06f else 1f; scaleX = s; scaleY = s }.clip(RoundedCornerShape(6.dp)).background(Color(0x45FFFFFF)).border(if (infoF) 2.dp else 0.dp, if (infoF) Color.White else Color.Transparent, RoundedCornerShape(6.dp)).onFocusChanged { infoF = it.isFocused }.clickable { onInfoClick(data) }.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Image(painterResource(R.drawable.ic_info), null, Modifier.size(18.dp), colorFilter = ColorFilter.tint(Color.White)); Spacer(Modifier.width(5.dp)); Text("Info", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
        return
    }

    Box(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(ambient, ambientMid, Color.Black))).padding(top = statusTop + 108.dp, start = 20.dp, end = 20.dp, bottom = 18.dp)) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(0.71f)
                .shadow(18.dp, RoundedCornerShape(16.dp))
                .clip(RoundedCornerShape(16.dp))
                .border(1.dp, Brush.verticalGradient(listOf(Color(0x40FFFFFF), Color(0x16FFFFFF))), RoundedCornerShape(16.dp))
                .background(Color(0xFF141418)).clickable { onInfoClick(data) }
        ) {
            AsyncImage(imgReq, title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            Image(painterResource(R.drawable.ic_netflix_short_logo), null, Modifier.align(Alignment.TopStart).padding(12.dp).size(22.dp))
            sourceBadge?.let { Text(it, color = Color(0xE6FFFFFF), fontSize = 10.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.align(Alignment.TopEnd).padding(12.dp).clip(RoundedCornerShape(6.dp)).background(Color(0x70000000)).padding(horizontal = 7.dp, vertical = 3.dp)) }
            Box(Modifier.fillMaxWidth().fillMaxHeight(0.56f).align(Alignment.BottomCenter).background(Brush.verticalGradient(listOf(Color.Transparent, ambientMid.copy(0.72f), Color(0xE80A0A10), Color(0xF508080C)))))
            Column(Modifier.fillMaxWidth().align(Alignment.BottomCenter).padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                if (title.isNotBlank()) Text(title, color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Black, letterSpacing = 0.5.sp, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (metaLine.isNotBlank()) { Spacer(Modifier.height(6.dp)); Text(metaLine, color = Color(0xFFE6E8F0), fontSize = 12.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                Spacer(Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f).height(43.dp).clip(RoundedCornerShape(6.dp)).background(Color.White).focusRequester(playFocusRequester).clickable { onPlayClick(data) }, Arrangement.Center, Alignment.CenterVertically) {
                        Image(painterResource(R.drawable.ic_play), null, Modifier.size(21.dp), colorFilter = ColorFilter.tint(Color.Black)); Spacer(Modifier.width(6.dp)); Text("Play", color = Color.Black, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                    }
                    Row(Modifier.weight(1f).height(43.dp).clip(RoundedCornerShape(6.dp)).background(Color(0x3DFFFFFF)).clickable { toggleList() }, Arrangement.Center, Alignment.CenterVertically) {
                        Icon(if (inMyList) Icons.Filled.Check else Icons.Filled.Add, null, tint = Color.White, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(6.dp)); Text("My List", color = Color.White, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

private suspend fun extractAmbientColor(ctx: Context, url: String?): Color? = withContext(Dispatchers.IO) {
    if (url.isNullOrBlank()) return@withContext null
    runCatching {
        val req = ImageRequest.Builder(ctx).data(url).size(24, 24).allowHardware(false).build()
        val dr = (ctx.imageLoader.execute(req) as? SuccessResult)?.drawable ?: return@withContext null
        val bmp = if (dr is BitmapDrawable && dr.bitmap != null) dr.bitmap else {
            val w = dr.intrinsicWidth.coerceIn(1, 24); val h = dr.intrinsicHeight.coerceIn(1, 24)
            Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { val c = Canvas(it); dr.setBounds(0, 0, w, h); dr.draw(c) }
        }
        var rS = 0L; var gS = 0L; var bS = 0L; var wS = 0L; val hsv = FloatArray(3)
        for (y in 0 until bmp.height step 2) for (x in 0 until bmp.width step 2) {
            val px = bmp.getPixel(x, y); if (android.graphics.Color.alpha(px) < 128) continue
            android.graphics.Color.colorToHSV(px, hsv); if (hsv[2] < 0.12f || hsv[2] > 0.95f) continue
            val wt = (1 + (hsv[1] * 6f).toInt()).toLong()
            rS += android.graphics.Color.red(px) * wt; gS += android.graphics.Color.green(px) * wt; bS += android.graphics.Color.blue(px) * wt; wS += wt
        }
        if (wS == 0L) return@withContext null
        val avg = android.graphics.Color.rgb((rS / wS).toInt(), (gS / wS).toInt(), (bS / wS).toInt())
        android.graphics.Color.colorToHSV(avg, hsv); hsv[1] = hsv[1].coerceIn(0.28f, 0.60f); hsv[2] = 0.34f
        Color(android.graphics.Color.HSVToColor(hsv))
    }.getOrNull()
}

val sampleMovie = Media.Movie(475557, "Joker", "/mZuAPY4ETMQPHhCXIcJ90kd6RaS.jpg", "", "", "", 8.2, listOf(80, 53, 18))

@Composable
@Preview
fun FeedHeaderPreview() { Box(Modifier.width(411.dp).height(731.dp).background(Color.Black)) { FeedHeader(sampleMovie, onInfoClick = {}) } }

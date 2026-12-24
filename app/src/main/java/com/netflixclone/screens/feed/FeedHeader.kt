package com.netflixclone.screens.feed

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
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
import com.netflixclone.screens.rememberIsTv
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
    val isTv = rememberIsTv()
    val density = LocalDensity.current
    val statusTop = remember(density) {
        val id = context.resources.getIdentifier("status_bar_height", "dimen", "android")
        with(density) { if (id > 0) context.resources.getDimensionPixelSize(id).toDp() else 28.dp }
    }

    val mediaId = when (data) { is Media.Movie -> data.id; is Media.Tv -> data.id; is Media.Person -> data.id }
    val isPlugin = remember(mediaId) { mediaId != 0 && PluginRepository.isPluginMedia(mediaId) }
    val cached = remember(mediaId) { PluginRepository.getCachedItem(mediaId) }
    val metaVer = PluginRepository.metaVersion
    var quick by remember(mediaId, metaVer) { mutableStateOf(if (isPlugin) PluginRepository.getQuickMeta(context, mediaId) else null) }
    val histVer = WatchHistoryStore.version
    val profId = ProfileStore.activeProfile.id
    var inMyList by remember(mediaId, histVer, profId) { mutableStateOf(WatchHistoryStore.isInMyList(context, mediaId)) }

    DisposableEffect(lifecycle, mediaId) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) inMyList = WatchHistoryStore.isInMyList(context, mediaId) }
        lifecycle.lifecycle.addObserver(obs); onDispose { lifecycle.lifecycle.removeObserver(obs) }
    }

    LaunchedEffect(mediaId) {
        if (isPlugin && quick == null) {
            PluginRepository.getQuickMeta(context, mediaId)?.let { quick = it; return@LaunchedEffect }
            PluginRepository.loadMediaDetails(context, mediaId, true).onSuccess {
                quick = QuickMediaMeta(it.title, it.year, it.isSeries, it.ratingText, it.tags, it.posterUrl, it.backdropUrl, it.plot)
            }
        }
    }

    val baseTitle = when (data) { is Media.Movie -> data.title; is Media.Tv -> data.name; else -> "" }
    val sourceBadge = cached?.apiName?.takeIf { it.isNotBlank() }
    val title = quick?.title?.takeIf { PluginRepository.isRealTitle(it, sourceBadge) } ?: baseTitle.takeIf { PluginRepository.isRealTitle(it, sourceBadge) } ?: ""
    val isSeries = quick?.isSeries ?: (data is Media.Tv)
    val basePoster = when (data) { is Media.Movie -> data.getPosterUrl(ImageSize.ORIGINAL); is Media.Tv -> data.getPosterUrl(ImageSize.ORIGINAL); else -> null }
    val heroImage = if (isTv) quick?.backdropUrl ?: PluginRepository.toBackdropUrl(basePoster) else quick?.posterUrl ?: basePoster
    val heroW = if (isTv) 640.dp else cfg.screenWidthDp.dp
    val heroH = if (isTv) 320.dp else (cfg.screenWidthDp / 0.74f).coerceAtMost(468f).dp
    val imgReq = rememberSizedImageReq(heroImage, heroW, heroH, allowRgb565 = true, crossfadeMs = 260)

    var rawAmbient by remember { mutableStateOf(Color(0xFF1F2233)) }
    LaunchedEffect(heroImage) { extractAmbientColor(context, heroImage)?.let { rawAmbient = it; onAmbientColor(it) } }
    val ambient by animateColorAsState(rawAmbient, tween(650, easing = FastOutSlowInEasing))
    val ambientMid = remember(ambient) { Color(ambient.red * 0.52f, ambient.green * 0.52f, ambient.blue * 0.52f, 1f) }
    val ambientLow = remember(ambient) { Color(ambient.red * 0.18f, ambient.green * 0.18f, ambient.blue * 0.18f, 1f) }

    val baseGenres = when (data) { is Media.Movie -> getGenresText(data.genreIds).orEmpty(); is Media.Tv -> getGenresText(data.genreIds).orEmpty(); else -> "" }
    val metaLine = remember(quick, cached, baseGenres) {
        val rawTags = quick?.tags.orEmpty().map { it.trim() }.filter { it.isNotBlank() }
        val shortTags = rawTags.filter { it.length <= 22 }.ifEmpty { rawTags }.take(3)
        if (shortTags.isNotEmpty()) shortTags.joinToString("  •  ")
        else buildList { (quick?.year ?: cached?.year)?.let { add("$it") }; quick?.ratingText?.let { add("★ $it") }; if (baseGenres.isNotBlank()) add(baseGenres) }.joinToString("  •  ")
    }

    fun toggleList() {
        inMyList = WatchHistoryStore.toggleMyList(context, SavedMediaEntry(mediaId, title.ifBlank { baseTitle.ifBlank { "Nightflix" } }, cached?.url.orEmpty(), cached?.apiName.orEmpty(), quick?.posterUrl ?: cached?.posterUrl ?: basePoster, isSeries))
        onMyListChanged()
    }

    var playF by remember { mutableStateOf(false) }; var listF by remember { mutableStateOf(false) }; var infoF by remember { mutableStateOf(false) }

    if (isTv) {
        Box(Modifier.fillMaxWidth().height(320.dp).background(Brush.verticalGradient(listOf(ambient, Color.Black)))) {
            AsyncImage(imgReq, title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = BiasAlignment(0f, -0.35f))
            Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(Color(0xF008080A), Color(0xAE08080A), Color.Transparent))))
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(ambient.copy(0.55f), Color.Transparent, Color.Black))))
            Column(Modifier.align(Alignment.BottomStart).fillMaxWidth(0.68f).padding(start = 28.dp, bottom = 22.dp, end = 24.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(painterResource(R.drawable.ic_netflix_short_logo), null, Modifier.size(18.dp))
                    Spacer(Modifier.width(5.dp)); Text(if (isSeries) "SERIES" else "FILM", color = Color(0xFFE6E6EA), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.8.sp)
                }
                if (title.isNotBlank()) { Spacer(Modifier.height(6.dp)); Text(title, color = Color.White, fontSize = 27.sp, fontWeight = FontWeight.Black, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                if (metaLine.isNotBlank()) { Spacer(Modifier.height(6.dp)); Text(metaLine, color = Color(0xFFDCE0EC), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(Modifier.height(40.dp).graphicsLayer { val s = if (playF) 1.06f else 1f; scaleX = s; scaleY = s }.clip(RoundedCornerShape(6.dp)).background(Color.White).border(if (playF) 2.5.dp else 0.dp, if (playF) colorResource(R.color.red) else Color.Transparent, RoundedCornerShape(6.dp)).focusRequester(playFocusRequester).onFocusChanged { playF = it.isFocused || it.hasFocus }.clickable { onPlayClick(data) }.padding(horizontal = 22.dp), verticalAlignment = Alignment.CenterVertically) {
                        Image(painterResource(R.drawable.ic_play), null, Modifier.size(20.dp), colorFilter = ColorFilter.tint(Color.Black)); Spacer(Modifier.width(6.dp)); Text("Play", color = Color.Black, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                    Row(Modifier.height(40.dp).graphicsLayer { val s = if (listF) 1.06f else 1f; scaleX = s; scaleY = s }.clip(RoundedCornerShape(6.dp)).background(Color(0x45FFFFFF)).border(if (listF) 2.dp else 0.dp, if (listF) Color.White else Color.Transparent, RoundedCornerShape(6.dp)).onFocusChanged { listF = it.isFocused || it.hasFocus }.clickable { toggleList() }.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (inMyList) Icons.Filled.Check else Icons.Filled.Add, null, tint = Color.White, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(5.dp)); Text("My List", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Row(Modifier.height(40.dp).graphicsLayer { val s = if (infoF) 1.06f else 1f; scaleX = s; scaleY = s }.clip(RoundedCornerShape(6.dp)).background(Color(0x45FFFFFF)).border(if (infoF) 2.dp else 0.dp, if (infoF) Color.White else Color.Transparent, RoundedCornerShape(6.dp)).onFocusChanged { infoF = it.isFocused || it.hasFocus }.clickable { onInfoClick(data) }.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Image(painterResource(R.drawable.ic_info), null, Modifier.size(18.dp), colorFilter = ColorFilter.tint(Color.White)); Spacer(Modifier.width(5.dp)); Text("Info", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
        return
    }

    val playInteraction = remember { MutableInteractionSource() }
    val playPressed by playInteraction.collectIsPressedAsState()
    val playScale by animateFloatAsState(if (playPressed) 0.96f else 1f, spring(stiffness = Spring.StiffnessMediumLow))

    val listInteraction = remember { MutableInteractionSource() }
    val listPressed by listInteraction.collectIsPressedAsState()
    val listScale by animateFloatAsState(if (listPressed) 0.96f else 1f, spring(stiffness = Spring.StiffnessMediumLow))
    val listBg by animateColorAsState(
        targetValue = when {
            listPressed -> Color(0x4AFFFFFF)
            inMyList -> Color(0x3DFFFFFF)
            else -> Color(0x30FFFFFF)
        },
        animationSpec = tween(180)
    )

    val cardShape = RoundedCornerShape(16.dp)
    Box(
        Modifier.fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    0.0f to ambient,
                    0.42f to ambientMid,
                    0.82f to ambientLow,
                    1.0f to Color.Black
                )
            )
            .padding(top = statusTop + 106.dp, start = 18.dp, end = 18.dp, bottom = 10.dp)
    ) {
        Box(
            Modifier.fillMaxWidth()
                .heightIn(max = 468.dp)
                .aspectRatio(0.74f)
                .shadow(26.dp, cardShape, ambientColor = Color.Black, spotColor = Color.Black)
                .clip(cardShape)
                .background(Color(0xFF14141B))
                .border(
                    0.65.dp,
                    Brush.verticalGradient(listOf(Color(0x30FFFFFF), Color(0x0DFFFFFF), Color(0x08FFFFFF))),
                    cardShape
                )
                .clickable { onInfoClick(data) }
        ) {
            AsyncImage(
                model = imgReq,
                contentDescription = title,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopCenter
            )
            // Subtle top-left corner scrim so the red N mark stays crisp on light posters
            Box(
                Modifier.align(Alignment.TopStart).size(84.dp)
                    .background(
                        Brush.radialGradient(
                            colors = listOf(Color(0x66000000), Color.Transparent),
                            center = Offset(0f, 0f),
                            radius = 190f
                        )
                    )
            )
            Image(
                painter = painterResource(R.drawable.ic_netflix_short_logo),
                contentDescription = null,
                modifier = Modifier.align(Alignment.TopStart).padding(14.dp).size(22.dp)
            )
            // Smooth velvet bottom scrim so title, genres & buttons stay crisp on any poster
            Box(
                Modifier.fillMaxWidth().fillMaxHeight(0.56f).align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color.Transparent,
                            0.28f to Color(0x4D08080C),
                            0.58f to Color(0xBD08080C),
                            0.84f to Color(0xEE09090E),
                            1.0f to Color(0xFA0A0A0F)
                        )
                    )
            )
            Column(
                Modifier.fillMaxWidth().align(Alignment.BottomCenter)
                    .padding(horizontal = 16.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (title.isNotBlank()) {
                    Text(
                        title,
                        style = TextStyle(
                            color = Color.White,
                            fontSize = 28.sp,
                            lineHeight = 31.sp,
                            fontWeight = FontWeight.Black,
                            letterSpacing = 0.6.sp,
                            textAlign = TextAlign.Center,
                            shadow = Shadow(Color(0xD8000000), Offset(0f, 3f), 14f)
                        ),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (metaLine.isNotBlank()) {
                    Spacer(Modifier.height(7.dp))
                    Text(
                        metaLine,
                        color = Color(0xEBE6E8F2),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.height(14.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        Modifier.weight(1f).height(44.dp)
                            .graphicsLayer { scaleX = playScale; scaleY = playScale }
                            .clip(RoundedCornerShape(7.dp))
                            .background(Color.White)
                            .focusRequester(playFocusRequester)
                            .clickable(interactionSource = playInteraction, indication = null) { onPlayClick(data) },
                        Arrangement.Center,
                        Alignment.CenterVertically
                    ) {
                        Image(painterResource(R.drawable.ic_play), null, Modifier.size(20.dp), colorFilter = ColorFilter.tint(Color.Black))
                        Spacer(Modifier.width(7.dp))
                        Text("Play", color = Color.Black, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    }
                    Row(
                        Modifier.weight(1f).height(44.dp)
                            .graphicsLayer { scaleX = listScale; scaleY = listScale }
                            .clip(RoundedCornerShape(7.dp))
                            .background(listBg)
                            .clickable(interactionSource = listInteraction, indication = null) { toggleList() },
                        Arrangement.Center,
                        Alignment.CenterVertically
                    ) {
                        Icon(if (inMyList) Icons.Filled.Check else Icons.Filled.Add, null, tint = Color.White, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(7.dp))
                        Text("My List", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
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
            android.graphics.Color.colorToHSV(px, hsv); if (hsv[2] < 0.14f || hsv[2] > 0.94f) continue
            val wt = (1 + (hsv[1] * 6f).toInt()).toLong()
            rS += android.graphics.Color.red(px) * wt; gS += android.graphics.Color.green(px) * wt; bS += android.graphics.Color.blue(px) * wt; wS += wt
        }
        if (wS == 0L) return@withContext null
        val avg = android.graphics.Color.rgb((rS / wS).toInt(), (gS / wS).toInt(), (bS / wS).toInt())
        android.graphics.Color.colorToHSV(avg, hsv)
        // Soften muddy yellow/brown hues into deep cinema tones
        if (hsv[0] in 28f..75f) {
            hsv[1] = (hsv[1] * 0.65f).coerceIn(0.16f, 0.34f)
            hsv[2] = 0.19f
        } else {
            hsv[1] = hsv[1].coerceIn(0.24f, 0.52f)
            hsv[2] = 0.23f
        }
        Color(android.graphics.Color.HSVToColor(hsv))
    }.getOrNull()
}

val sampleMovie = Media.Movie(475557, "Joker", "/mZuAPY4ETMQPHhCXIcJ90kd6RaS.jpg", "", "", "", 8.2, listOf(80, 53, 18))

@Composable
@Preview
fun FeedHeaderPreview() { Box(Modifier.width(411.dp).height(731.dp).background(Color.Black)) { FeedHeader(sampleMovie, onInfoClick = {}) } }

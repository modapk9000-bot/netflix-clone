package com.netflixclone.screens.feed

import android.content.res.Configuration
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.ripple.rememberRipple
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.netflixclone.R
import com.netflixclone.constants.ImageSize
import com.netflixclone.data_models.Media
import com.netflixclone.extensions.getPosterUrl
import com.netflixclone.helpers.getGenresText
import com.netflixclone.plugins.PluginRepository
import com.netflixclone.plugins.ResolvedPluginContent
import com.netflixclone.plugins.SavedMediaEntry
import com.netflixclone.plugins.WatchHistoryStore

@Composable
fun FeedHeader(
    data: Media,
    playFocusRequester: FocusRequester = remember { FocusRequester() },
    onPlayClick: (Media) -> Unit = {},
    onInfoClick: (Media) -> Unit,
    onMyListChanged: () -> Unit = {}
) {
    val context = LocalContext.current
    val cfg = LocalConfiguration.current
    val isTv = remember(cfg) {
        (cfg.uiMode and Configuration.UI_MODE_TYPE_MASK) == Configuration.UI_MODE_TYPE_TELEVISION ||
            cfg.screenWidthDp > cfg.screenHeightDp
    }

    val statusBarTop = with(LocalDensity.current) {
        val resId = context.resources.getIdentifier("status_bar_height", "dimen", "android")
        if (resId > 0) context.resources.getDimensionPixelSize(resId).toDp() else 28.dp
    }

    val mediaId = when (data) {
        is Media.Movie -> data.id
        is Media.Tv -> data.id
        is Media.Person -> data.id
    }
    val isPlugin = remember(mediaId) { mediaId != 0 && PluginRepository.isPluginMedia(mediaId) }
    val cached = remember(mediaId) { PluginRepository.getCachedItem(mediaId) }
    var resolved by remember(mediaId) { mutableStateOf<ResolvedPluginContent?>(null) }
    var inMyList by remember(mediaId) { mutableStateOf(WatchHistoryStore.isInMyList(context, mediaId)) }

    LaunchedEffect(mediaId) {
        resolved = null
        inMyList = WatchHistoryStore.isInMyList(context, mediaId)
        if (isPlugin) {
            PluginRepository.loadMediaDetails(context, mediaId).onSuccess { resolved = it }
        }
    }

    val baseTitle = when (data) {
        is Media.Movie -> data.title
        is Media.Tv -> data.name
        else -> ""
    }
    val sourceBadge = cached?.apiName?.takeIf { it.isNotBlank() }
    val displayTitle = resolved?.title?.takeIf { it.isNotBlank() }
        ?: baseTitle.takeIf { it.isNotBlank() && !it.equals(sourceBadge, ignoreCase = true) }
        ?: ""

    val showTypeBadge = !isPlugin || resolved != null
    val isSeries = resolved?.isSeries ?: (data is Media.Tv)
    val typeLabel = if (isSeries) "SERIES" else "FILM"

    val basePoster = when (data) {
        is Media.Movie -> data.getPosterUrl(ImageSize.ORIGINAL)
        is Media.Tv -> data.getPosterUrl(ImageSize.ORIGINAL)
        else -> null
    }
    val heroImage = if (isTv) {
        resolved?.backdropUrl ?: resolved?.posterUrl ?: basePoster
    } else {
        resolved?.posterUrl ?: basePoster
    }

    val baseGenres = when (data) {
        is Media.Movie -> getGenresText(data.genreIds).orEmpty()
        is Media.Tv -> getGenresText(data.genreIds).orEmpty()
        else -> ""
    }
    val metaLine = remember(resolved, cached, baseGenres) {
        val tagList = resolved?.tags.orEmpty().filter { it.isNotBlank() }.take(4)
        if (tagList.isNotEmpty()) tagList.joinToString("  •  ")
        else buildList {
            (resolved?.year ?: cached?.year)?.let { add(it.toString()) }
            resolved?.ratingText?.let { add("★ $it") }
            if (baseGenres.isNotBlank()) add(baseGenres)
        }.joinToString("  •  ")
    }

    fun toggleList() {
        val entry = SavedMediaEntry(
            mediaId = mediaId,
            title = displayTitle.ifBlank { baseTitle.ifBlank { "Nightflix" } },
            url = cached?.url.orEmpty(),
            apiName = cached?.apiName.orEmpty(),
            posterUrl = resolved?.posterUrl ?: cached?.posterUrl ?: basePoster,
            isSeries = isSeries
        )
        inMyList = WatchHistoryStore.toggleMyList(context, entry)
        onMyListChanged()
    }

    var playFocused by remember { mutableStateOf(false) }
    var listFocused by remember { mutableStateOf(false) }
    var infoFocused by remember { mutableStateOf(false) }

    if (isTv) {
        Box(Modifier.fillMaxWidth().height(310.dp).background(Color.Black)) {
            AsyncImage(heroImage, displayTitle, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(Color(0xF008080A), Color(0xB308080A), Color.Transparent))))
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x99000000), Color.Transparent, Color.Black))))
            Column(Modifier.align(Alignment.BottomStart).fillMaxWidth(0.68f).padding(start = 28.dp, bottom = 22.dp, end = 24.dp)) {
                if (showTypeBadge) NetflixTypeBadge(typeLabel, sourceBadge)
                if (displayTitle.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(displayTitle, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                if (metaLine.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(metaLine, color = Color(0xFFD6D6DC), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        Modifier.height(40.dp).graphicsLayer { val s = if (playFocused) 1.06f else 1f; scaleX = s; scaleY = s }
                            .clip(RoundedCornerShape(6.dp)).background(Color.White)
                            .border(if (playFocused) 2.5.dp else 0.dp, if (playFocused) colorResource(R.color.red) else Color.Transparent, RoundedCornerShape(6.dp))
                            .focusRequester(playFocusRequester).onFocusChanged { playFocused = it.isFocused }
                            .clickable(remember { MutableInteractionSource() }, null) { onPlayClick(data) }.padding(horizontal = 20.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Image(painterResource(R.drawable.ic_play), null, Modifier.size(20.dp), colorFilter = ColorFilter.tint(Color.Black))
                        Spacer(Modifier.width(6.dp))
                        Text("Play", color = Color.Black, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                    Row(
                        Modifier.height(40.dp).graphicsLayer { val s = if (listFocused) 1.06f else 1f; scaleX = s; scaleY = s }
                            .clip(RoundedCornerShape(6.dp)).background(Color(0xCC2A2A32))
                            .border(if (listFocused) 2.dp else 1.dp, if (listFocused) Color.White else Color.White.copy(alpha = 0.2f), RoundedCornerShape(6.dp))
                            .onFocusChanged { listFocused = it.isFocused }
                            .clickable(remember { MutableInteractionSource() }, null) { toggleList() }.padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(if (inMyList) Icons.Filled.Check else Icons.Filled.Add, null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("My List", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Row(
                        Modifier.height(40.dp).graphicsLayer { val s = if (infoFocused) 1.06f else 1f; scaleX = s; scaleY = s }
                            .clip(RoundedCornerShape(6.dp)).background(Color(0xCC2A2A32))
                            .border(if (infoFocused) 2.dp else 1.dp, if (infoFocused) Color.White else Color.White.copy(alpha = 0.2f), RoundedCornerShape(6.dp))
                            .onFocusChanged { infoFocused = it.isFocused }
                            .clickable(remember { MutableInteractionSource() }, null) { onInfoClick(data) }.padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Image(painterResource(R.drawable.ic_info), null, Modifier.size(18.dp), colorFilter = ColorFilter.tint(Color.White))
                        Spacer(Modifier.width(5.dp))
                        Text("Info", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
        return
    }

    Box(
        Modifier.fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color(0xFF28080B), Color(0xFF140709), Color.Black)))
            .padding(top = statusBarTop + 102.dp, start = 18.dp, end = 18.dp, bottom = 14.dp)
    ) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(0.72f).clip(RoundedCornerShape(14.dp))
                .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(14.dp))
                .background(Color(0xFF141418))
                .clickable(remember { MutableInteractionSource() }, rememberRipple(color = Color.White)) { onInfoClick(data) }
        ) {
            AsyncImage(heroImage, displayTitle, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            Box(
                Modifier.fillMaxWidth().fillMaxHeight(0.62f).align(Alignment.BottomCenter)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0x8808080A), Color(0xE608080A), Color(0xFA060608))))
            )
            Column(
                Modifier.fillMaxWidth().align(Alignment.BottomCenter).padding(horizontal = 16.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (showTypeBadge) NetflixTypeBadge(typeLabel, sourceBadge)
                if (displayTitle.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(displayTitle, color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                if (metaLine.isNotBlank()) {
                    Spacer(Modifier.height(5.dp))
                    Text(metaLine, color = Color(0xFFE0E0E6), fontSize = 12.5.sp, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        Modifier.weight(1f).height(42.dp).clip(RoundedCornerShape(6.dp)).background(Color.White)
                            .focusRequester(playFocusRequester)
                            .clickable(remember { MutableInteractionSource() }, rememberRipple(color = Color.DarkGray)) { onPlayClick(data) },
                        Arrangement.Center, Alignment.CenterVertically
                    ) {
                        Image(painterResource(R.drawable.ic_play), null, Modifier.size(22.dp), colorFilter = ColorFilter.tint(Color.Black))
                        Spacer(Modifier.width(6.dp))
                        Text("Play", color = Color.Black, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                    }
                    Row(
                        Modifier.weight(1f).height(42.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xCC2C2C32))
                            .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(6.dp))
                            .clickable(remember { MutableInteractionSource() }, rememberRipple(color = Color.White)) { toggleList() },
                        Arrangement.Center, Alignment.CenterVertically
                    ) {
                        Icon(if (inMyList) Icons.Filled.Check else Icons.Filled.Add, null, tint = Color.White, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (inMyList) "My List" else "My List", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun NetflixTypeBadge(typeLabel: String, sourceBadge: String?) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        Text("N", color = Color(0xFFE50914), fontSize = 14.sp, fontWeight = FontWeight.Black)
        Spacer(Modifier.width(4.dp))
        Text(typeLabel, color = Color(0xFFE6E6EA), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.5.sp)
        if (!sourceBadge.isNullOrBlank()) {
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier.clip(RoundedCornerShape(4.dp)).background(Color(0x99000000))
                    .border(0.8.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(4.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) { Text(sourceBadge, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.SemiBold) }
        }
    }
}

val sampleMovie = Media.Movie(475557, "Joker", "/mZuAPY4ETMQPHhCXIcJ90kd6RaS.jpg", "", "", "", 8.2, listOf(80, 53, 18))

@Composable
@Preview
fun FeedHeaderPreview() {
    Box(Modifier.width(411.dp).height(731.dp).background(Color.Black)) {
        FeedHeader(sampleMovie, onInfoClick = {})
    }
}

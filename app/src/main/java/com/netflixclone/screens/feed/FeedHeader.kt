package com.netflixclone.screens.feed

import android.content.res.Configuration
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.material.ripple.rememberRipple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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

private data class HeroUiModel(
    val title: String,
    val posterUrl: String?,
    val typeLabel: String,
    val metaLine: String,
    val sourceBadge: String?
)

@Composable
fun FeedHeader(
    data: Media,
    playFocusRequester: FocusRequester = remember { FocusRequester() },
    onPlayClick: (Media) -> Unit = {},
    onInfoClick: (Media) -> Unit,
) {
    val configuration = LocalConfiguration.current
    val isTv = remember(configuration) {
        (configuration.uiMode and Configuration.UI_MODE_TYPE_MASK) == Configuration.UI_MODE_TYPE_TELEVISION ||
            configuration.screenWidthDp > configuration.screenHeightDp
    }

    val hero = remember(data) {
        when (data) {
            is Media.Movie -> {
                val cached = PluginRepository.getCachedItem(data.id)
                val genres = getGenresText(data.genreIds).orEmpty()
                val meta = buildList {
                    cached?.year?.let { add(it.toString()) }
                    if (genres.isNotBlank()) add(genres)
                    if (isEmpty()) add("HD")
                }.joinToString("  •  ")
                HeroUiModel(
                    title = data.title,
                    posterUrl = data.getPosterUrl(ImageSize.ORIGINAL),
                    typeLabel = "FILM",
                    metaLine = meta,
                    sourceBadge = cached?.apiName
                )
            }
            is Media.Tv -> {
                val cached = PluginRepository.getCachedItem(data.id)
                val genres = getGenresText(data.genreIds).orEmpty()
                val meta = buildList {
                    cached?.year?.let { add(it.toString()) }
                    if (genres.isNotBlank()) add(genres)
                    if (isEmpty()) add("HD")
                }.joinToString("  •  ")
                HeroUiModel(
                    title = data.name,
                    posterUrl = data.getPosterUrl(ImageSize.ORIGINAL),
                    typeLabel = "SERIES",
                    metaLine = meta,
                    sourceBadge = cached?.apiName
                )
            }
            else -> HeroUiModel(
                title = "Nightflix",
                posterUrl = null,
                typeLabel = "FEATURED",
                metaLine = "",
                sourceBadge = null
            )
        }
    }

    var playFocused by remember { mutableStateOf(false) }
    var infoFocused by remember { mutableStateOf(false) }
    val playInteraction = remember { MutableInteractionSource() }
    val infoInteraction = remember { MutableInteractionSource() }
    val cardInteraction = remember { MutableInteractionSource() }

    if (isTv) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(310.dp)
                .background(Color.Black)
        ) {
            AsyncImage(
                model = hero.posterUrl,
                contentDescription = hero.title,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                Color(0xF008080A),
                                Color(0xB308080A),
                                Color.Transparent
                            )
                        )
                    )
            )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0x99000000),
                                Color.Transparent,
                                Color.Black
                            )
                        )
                    )
            )

            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth(0.65f)
                    .padding(start = 28.dp, bottom = 22.dp, end = 24.dp)
            ) {
                NetflixTypeBadge(hero.typeLabel, hero.sourceBadge)

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = hero.title,
                    color = Color.White,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                if (hero.metaLine.isNotBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = hero.metaLine,
                        color = Color(0xFFD6D6DC),
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        modifier = Modifier
                            .height(40.dp)
                            .graphicsLayer {
                                val s = if (playFocused) 1.06f else 1f
                                scaleX = s; scaleY = s
                            }
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color.White)
                            .border(
                                width = if (playFocused) 2.5.dp else 0.dp,
                                color = if (playFocused) colorResource(R.color.red) else Color.Transparent,
                                shape = RoundedCornerShape(6.dp)
                            )
                            .focusRequester(playFocusRequester)
                            .onFocusChanged { playFocused = it.isFocused }
                            .clickable(
                                interactionSource = playInteraction,
                                indication = null,
                                onClick = { onPlayClick(data) }
                            )
                            .padding(horizontal = 22.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Image(
                            painter = painterResource(R.drawable.ic_play),
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                            colorFilter = ColorFilter.tint(Color.Black)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Play",
                            color = Color.Black,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Spacer(modifier = Modifier.width(12.dp))

                    Row(
                        modifier = Modifier
                            .height(40.dp)
                            .graphicsLayer {
                                val s = if (infoFocused) 1.06f else 1f
                                scaleX = s; scaleY = s
                            }
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xCC2A2A32))
                            .border(
                                width = if (infoFocused) 2.dp else 1.dp,
                                color = if (infoFocused) Color.White else Color.White.copy(alpha = 0.2f),
                                shape = RoundedCornerShape(6.dp)
                            )
                            .onFocusChanged { infoFocused = it.isFocused }
                            .clickable(
                                interactionSource = infoInteraction,
                                indication = null,
                                onClick = { onInfoClick(data) }
                            )
                            .padding(horizontal = 18.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Image(
                            painter = painterResource(R.drawable.ic_info),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            colorFilter = ColorFilter.tint(Color.White)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "More Info",
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
        return
    }

    // Modern Netflix Mobile Featured Card with Ambient Backdrop Glow
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF28080B),
                        Color(0xFF140709),
                        Color.Black
                    )
                )
            )
            .padding(top = 112.dp, start = 18.dp, end = 18.dp, bottom = 14.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.72f)
                .clip(RoundedCornerShape(14.dp))
                .border(
                    width = 1.dp,
                    color = Color.White.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(14.dp)
                )
                .background(Color(0xFF141418))
                .clickable(
                    interactionSource = cardInteraction,
                    indication = rememberRipple(color = Color.White),
                    onClick = { onInfoClick(data) }
                )
        ) {
            AsyncImage(
                model = hero.posterUrl,
                contentDescription = hero.title,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )

            // Bottom cinematic gradient scrim
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.62f)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color(0x8808080A),
                                Color(0xE608080A),
                                Color(0xFA060608)
                            )
                        )
                    )
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 16.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                NetflixTypeBadge(hero.typeLabel, hero.sourceBadge)

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = hero.title,
                    color = Color.White,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.ExtraBold,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                if (hero.metaLine.isNotBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = hero.metaLine,
                        color = Color(0xFFE0E0E6),
                        fontSize = 12.5.sp,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Crisp White Netflix Play Button
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color.White)
                            .focusRequester(playFocusRequester)
                            .clickable(
                                interactionSource = playInteraction,
                                indication = rememberRipple(color = Color.DarkGray),
                                onClick = { onPlayClick(data) }
                            ),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Image(
                            painter = painterResource(R.drawable.ic_play),
                            contentDescription = null,
                            modifier = Modifier.size(22.dp),
                            colorFilter = ColorFilter.tint(Color.Black)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Play",
                            color = Color.Black,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    // Translucent Dark-Glass Info / Episodes Button
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xCC2C2C32))
                            .border(
                                width = 1.dp,
                                color = Color.White.copy(alpha = 0.16f),
                                shape = RoundedCornerShape(6.dp)
                            )
                            .clickable(
                                interactionSource = infoInteraction,
                                indication = rememberRipple(color = Color.White),
                                onClick = { onInfoClick(data) }
                            ),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Image(
                            painter = painterResource(R.drawable.ic_info),
                            contentDescription = null,
                            modifier = Modifier.size(19.dp),
                            colorFilter = ColorFilter.tint(Color.White)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "More Info",
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NetflixTypeBadge(typeLabel: String, sourceBadge: String?) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Text(
            text = "N",
            color = Color(0xFFE50914),
            fontSize = 14.sp,
            fontWeight = FontWeight.Black
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = typeLabel,
            color = Color(0xFFE6E6EA),
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 2.5.sp
        )
        if (!sourceBadge.isNullOrBlank()) {
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color(0x99000000))
                    .border(
                        width = 0.8.dp,
                        color = Color.White.copy(alpha = 0.25f),
                        shape = RoundedCornerShape(4.dp)
                    )
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = sourceBadge,
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

val sampleMovie = Media.Movie(
    475557,
    "Joker",
    "/mZuAPY4ETMQPHhCXIcJ90kd6RaS.jpg",
    "",
    "",
    "",
    8.2,
    listOf(80, 53, 18)
)

@Composable
@Preview
fun FeedHeaderPreview() {
    Box(
        Modifier
            .width(411.dp)
            .height(731.dp)
            .background(Color.Black)
    ) {
        FeedHeader(sampleMovie, onInfoClick = {})
    }
}

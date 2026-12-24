package com.netflixclone.screens.feed

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.netflixclone.plugins.rememberSizedImageReq

@Composable
fun Poster(url: String?, isLarge: Boolean = false, onClick: () -> Unit) {
    var isFocused by remember { mutableStateOf(false) }
    var isLoaded by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = when {
            pressed -> 0.96f
            isFocused -> 1.06f
            else -> 1f
        },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow)
    )
    val radius = if (isLarge) 8.dp else 6.dp
    val shape = RoundedCornerShape(radius)
    val wDp = if (isLarge) 168.dp else 112.dp
    val hDp = if (isLarge) 252.dp else 168.dp
    val req = rememberSizedImageReq(url, wDp, hDp, crossfadeMs = 220)

    Box(
        Modifier
            .padding(vertical = 3.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .width(wDp)
            .aspectRatio(0.67f)
            .clip(shape)
            .background(Color(0xFF16161E))
            .border(
                width = if (isFocused) 2.5.dp else 0.dp,
                color = if (isFocused) Color.White else Color.Transparent,
                shape = shape
            )
            .onFocusChanged { isFocused = it.isFocused || it.hasFocus }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
    ) {
        if (!isLoaded) {
            PosterShimmerPlaceholder(Modifier.fillMaxSize())
        }
        AsyncImage(
            model = req,
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
            onSuccess = { isLoaded = true }
        )

        if (isLarge) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.26f)
                    .align(androidx.compose.ui.Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color(0xCC000000))
                        )
                    )
            )
        }
    }
}

@Composable
internal fun PosterShimmerPlaceholder(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition()
    val shift by transition.animateFloat(
        initialValue = -300f,
        targetValue = 700f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1250, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        )
    )
    val brush = Brush.linearGradient(
        colors = listOf(Color(0xFF15151C), Color(0xFF22222D), Color(0xFF15151C)),
        start = Offset(shift, 0f),
        end = Offset(shift + 280f, 220f)
    )
    Box(modifier.background(brush))
}

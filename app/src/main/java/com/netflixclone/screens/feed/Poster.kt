package com.netflixclone.screens.feed

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.ripple.rememberRipple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.netflixclone.R
import com.netflixclone.plugins.rememberSizedImageReq

@Composable
fun Poster(url: String?, isLarge: Boolean = false, onClick: () -> Unit) {
    var isFocused by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(4.dp)

    Box(
        Modifier
            .padding(start = 8.dp, top = 4.dp, bottom = 4.dp)
            .graphicsLayer {
                val scale = if (isFocused) 1.05f else 1f
                scaleX = scale
                scaleY = scale
            }
    ) {
        val wDp = if (isLarge) 175.dp else 110.dp
        val hDp = if (isLarge) 265.dp else 166.dp
        val req = rememberSizedImageReq(url, wDp, hDp)
        AsyncImage(
            model = req,
            contentDescription = null,
            modifier = Modifier
                .width(wDp)
                .aspectRatio(0.66f)
                .clip(shape)
                .background(colorResource(R.color.dark_gray))
                .border(
                    width = if (isFocused) 2.5.dp else 0.dp,
                    color = if (isFocused) Color.White else Color.Transparent,
                    shape = shape,
                )
                .onFocusChanged { isFocused = it.isFocused }
                .clickable(
                    interactionSource = interactionSource,
                    indication = rememberRipple(),
                    onClick = onClick
                ),
            contentScale = ContentScale.Crop,
        )

        if (isLarge) {
            Column(
                Modifier
                    .width(175.dp)
                    .aspectRatio(0.66f)
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .weight(0.8f)
                )
                Box(
                    Modifier
                        .fillMaxWidth()
                        .weight(0.2f)
                        .background(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    Color.Black.copy(alpha = 1f)
                                )
                            )
                        )
                )
            }
        }
    }
}

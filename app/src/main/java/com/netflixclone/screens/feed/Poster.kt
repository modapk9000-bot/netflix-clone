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
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.netflixclone.plugins.rememberSizedImageReq

@Composable
fun Poster(url: String?, isLarge: Boolean = false, onClick: () -> Unit) {
    var isFocused by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(6.dp)

    Box(
        Modifier
            .padding(vertical = 4.dp)
            .graphicsLayer {
                val scale = if (isFocused) 1.06f else 1f
                scaleX = scale
                scaleY = scale
            }
    ) {
        val wDp = if (isLarge) 168.dp else 112.dp
        val hDp = if (isLarge) 252.dp else 168.dp
        val req = rememberSizedImageReq(url, wDp, hDp)
        AsyncImage(
            model = req,
            contentDescription = null,
            modifier = Modifier
                .width(wDp)
                .aspectRatio(0.67f)
                .clip(shape)
                .background(Color(0xFF16161E))
                .border(
                    width = if (isFocused) 2.5.dp else 0.7.dp,
                    color = if (isFocused) Color.White else Color(0x1EFFFFFF),
                    shape = shape,
                )
                .onFocusChanged { isFocused = it.isFocused || it.hasFocus }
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
                    .width(wDp)
                    .aspectRatio(0.67f)
            ) {
                Box(Modifier.fillMaxWidth().weight(0.76f))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .weight(0.24f)
                        .clip(RoundedCornerShape(bottomStart = 6.dp, bottomEnd = 6.dp))
                        .background(
                            brush = Brush.verticalGradient(
                                colors = listOf(Color.Transparent, Color(0xD8000000))
                            )
                        )
                )
            }
        }
    }
}

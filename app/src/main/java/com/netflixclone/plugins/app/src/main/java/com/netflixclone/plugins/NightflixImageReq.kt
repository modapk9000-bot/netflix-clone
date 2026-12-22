package com.netflixclone.plugins

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.size.Precision
import kotlin.math.roundToInt

@Composable
fun rememberSizedImageReq(
    url: String?,
    widthDp: Dp,
    heightDp: Dp,
    allowRgb565: Boolean = true,
    crossfadeMs: Int = 120
): ImageRequest? {
    if (url.isNullOrBlank()) return null
    val ctx = LocalContext.current
    val density = LocalDensity.current
    val wPx = remember(widthDp, density) { with(density) { widthDp.toPx() }.roundToInt().coerceIn(64, 1080) }
    val hPx = remember(heightDp, density) { with(density) { heightDp.toPx() }.roundToInt().coerceIn(64, 1600) }
    return remember(url, wPx, hPx, allowRgb565, crossfadeMs) {
        ImageRequest.Builder(ctx)
            .data(url)
            .size(wPx, hPx)
            .precision(Precision.INEXACT)
            .allowRgb565(allowRgb565)
            .memoryCachePolicy(CachePolicy.ENABLED)
            .diskCachePolicy(CachePolicy.ENABLED)
            .crossfade(crossfadeMs)
            .build()
    }
}

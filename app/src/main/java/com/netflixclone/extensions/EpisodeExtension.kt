package com.netflixclone.extensions

import com.netflixclone.constants.IMAGE_BASE_URL
import com.netflixclone.constants.ImageSize
import com.netflixclone.data_models.Episode

fun Episode.getStillUrl(size: ImageSize = ImageSize.ORIGINAL): String {
    val path = this.stillPath.orEmpty().trim()
    if (path.isEmpty()) return ""
    if (path.startsWith("http://", ignoreCase = true) || path.startsWith("https://", ignoreCase = true)) {
        return path
    }
    return "$IMAGE_BASE_URL${size.value}$path"
}

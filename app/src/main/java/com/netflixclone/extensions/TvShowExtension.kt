package com.netflixclone.extensions

import android.annotation.SuppressLint
import com.netflixclone.constants.IMAGE_BASE_URL
import com.netflixclone.constants.ImageSize
import com.netflixclone.data_models.ITvShow
import com.netflixclone.data_models.MediaBsData
import java.text.SimpleDateFormat
import java.util.*

fun ITvShow.getPosterUrl(size: ImageSize = ImageSize.NORMAL): String {
    val path = this.posterPath.orEmpty().trim()
    if (path.isEmpty()) return ""
    if (path.startsWith("http://", ignoreCase = true) || path.startsWith("https://", ignoreCase = true)) {
        return path
    }
    return "$IMAGE_BASE_URL${size.value}$path"
}

fun ITvShow.getBackdropUrl(size: ImageSize = ImageSize.ORIGINAL): String {
    val path = this.backdropPath.orEmpty().trim()
    if (path.isEmpty()) return ""
    if (path.startsWith("http://", ignoreCase = true) || path.startsWith("https://", ignoreCase = true)) {
        return path
    }
    return "$IMAGE_BASE_URL${size.value}$path"
}

@SuppressLint("SimpleDateFormat")
fun ITvShow.getFirstAirDate(): String? {
    val rawDate = this.firstAirDate?.trim().orEmpty()
    if (rawDate.isEmpty()) return null
    return try {
        val format = SimpleDateFormat("yyyy-MM-dd")
        val date: Date = format.parse(rawDate) ?: return null
        val df = SimpleDateFormat("yyyy")
        df.format(date)
    } catch (_: Exception) {
        rawDate.take(4).ifEmpty { null }
    }
}

fun ITvShow.toMediaBsData(): MediaBsData {
    return MediaBsData(
        "tv",
        this.id,
        this.getPosterUrl(),
        this.name,
        this.getFirstAirDate(),
        this.overview
    )
}

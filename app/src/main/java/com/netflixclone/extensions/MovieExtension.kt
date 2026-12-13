package com.netflixclone.extensions

import android.annotation.SuppressLint
import com.netflixclone.constants.IMAGE_BASE_URL
import com.netflixclone.constants.ImageSize
import com.netflixclone.data_models.IMovie
import com.netflixclone.data_models.MediaBsData
import com.netflixclone.data_models.Movie
import com.netflixclone.helpers.getGenresText
import java.text.SimpleDateFormat
import java.util.*

fun IMovie.getPosterUrl(size: ImageSize = ImageSize.NORMAL): String {
    val path = this.posterPath.orEmpty().trim()
    if (path.isEmpty()) return ""
    if (path.startsWith("http://", ignoreCase = true) || path.startsWith("https://", ignoreCase = true)) {
        return path
    }
    return "$IMAGE_BASE_URL${size.value}$path"
}

fun IMovie.getBackdropUrl(size: ImageSize = ImageSize.ORIGINAL): String {
    val path = this.backdropPath.orEmpty().trim()
    if (path.isEmpty()) return ""
    if (path.startsWith("http://", ignoreCase = true) || path.startsWith("https://", ignoreCase = true)) {
        return path
    }
    return "$IMAGE_BASE_URL${size.value}$path"
}

fun Movie.getGenresText(): String? {
    return getGenresText(genreIds)
}

@Suppress("NULLABILITY_MISMATCH_BASED_ON_JAVA_ANNOTATIONS")
@SuppressLint("SimpleDateFormat")
fun IMovie.getReleaseDayMonth(): String? {
    val rawDate = this.releaseDate?.trim().orEmpty()
    if (rawDate.isEmpty()) return null
    return try {
        val format = SimpleDateFormat("yyyy-MM-dd")
        val date: Date = format.parse(rawDate) ?: return null
        val df = SimpleDateFormat("MMMM dd")
        df.format(date)
    } catch (_: Exception) {
        null
    }
}

@SuppressLint("SimpleDateFormat")
fun IMovie.getReleaseYear(): String? {
    val rawDate = this.releaseDate?.trim().orEmpty()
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

fun IMovie.toMediaBsData(): MediaBsData {
    return MediaBsData(
        "movie",
        this.id,
        this.getPosterUrl(),
        this.title,
        this.getReleaseYear(),
        this.overview
    )
}

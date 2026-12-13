package com.netflixclone.constants

const val TMDB_BASE_URL = "https://api.themoviedb.org/3/"
const val IMAGE_BASE_URL = "https://image.tmdb.org/t/p/"

fun hasValidTmdbApiKey(apiKey: String?): Boolean {
    val trimmed = apiKey?.trim().orEmpty()
    return trimmed.isNotEmpty() &&
        !trimmed.equals("null", ignoreCase = true) &&
        !trimmed.equals("YOUR_API_KEY", ignoreCase = true)
}

enum class ImageSize(val value: String) {
    NORMAL("w500"),
    ORIGINAL("original"),
}

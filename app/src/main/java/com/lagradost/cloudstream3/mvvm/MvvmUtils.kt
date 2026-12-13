package com.lagradost.cloudstream3.mvvm

import android.util.Log

sealed class Resource<out T> {
    data class Success<out T>(val value: T) : Resource<T>()
    data class Failure(
        val isNetworkError: Boolean,
        val errorCode: Int?,
        val errorResponse: Any?,
        val errorString: String
    ) : Resource<Nothing>()
    data class Loading(val url: String? = null) : Resource<Nothing>()
}

fun logError(throwable: Throwable) {
    Log.e("NightflixPlugin", throwable.message ?: "Plugin error", throwable)
}

suspend fun <T> safeApiCall(apiCall: suspend () -> T): Resource<T> {
    return try {
        Resource.Success(apiCall.invoke())
    } catch (throwable: Throwable) {
        logError(throwable)
        Resource.Failure(
            isNetworkError = false,
            errorCode = null,
            errorResponse = null,
            errorString = throwable.message ?: "Unknown error"
        )
    }
}

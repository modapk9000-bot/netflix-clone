@file:JvmName("ArchComponentExtKt")

package com.lagradost.cloudstream3.mvvm

import android.util.Log
import com.netflixclone.plugins.PluginRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext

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
    val root = throwable.cause ?: throwable
    if (throwable is LinkageError || root is LinkageError) {
        PluginRepository.lastPluginError = "${root.javaClass.simpleName}: ${root.message}"
    }
}

fun <T> safe(apiCall: () -> T): T? = try {
    apiCall.invoke()
} catch (throwable: Throwable) {
    logError(throwable)
    null
}

suspend fun <T> safeAsync(apiCall: suspend () -> T): T? = try {
    apiCall.invoke()
} catch (throwable: Throwable) {
    logError(throwable)
    null
}

fun <T> normalSafeApiCall(apiCall: () -> T): T? = safe(apiCall)

suspend fun <T> suspendSafeApiCall(apiCall: suspend () -> T): T? = safeAsync(apiCall)

fun CoroutineScope.launchSafe(
    context: CoroutineContext = EmptyCoroutineContext,
    start: CoroutineStart = CoroutineStart.DEFAULT,
    block: suspend CoroutineScope.() -> Unit
): Job = launch(context, start) {
    try {
        block()
    } catch (throwable: Throwable) {
        logError(throwable)
    }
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

package com.lagradost.cloudstream3

import android.content.Context
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

open class AcraApplication {
    companion object {
        var context: Context? = null

        fun <T> getKey(key: String): T? = null
        fun <T> getKey(folder: String, key: String): T? = null
        fun <T> getKey(key: String, defaultVal: T): T = defaultVal
        fun setKey(key: String, value: Any?) {}
        fun setKey(folder: String, key: String, value: Any?) {}
        fun removeKey(key: String) {}
        fun removeKey(folder: String, key: String) {}
    }
}

object APIHolder {
    val allProviders = mutableListOf<MainAPI>()
    val apis = mutableListOf<MainAPI>()

    fun getApiFromNameNull(apiName: String?): MainAPI? {
        if (apiName.isNullOrBlank()) return null
        return allProviders.find { it.name.equals(apiName, ignoreCase = true) }
    }
}

suspend fun <A, B> Iterable<A>.amap(f: suspend (A) -> B): List<B> = coroutineScope {
    map { async { f(it) } }.awaitAll()
}

suspend fun argamap(vararg funcs: suspend () -> Unit) = coroutineScope {
    funcs.map { async { it() } }.awaitAll()
}

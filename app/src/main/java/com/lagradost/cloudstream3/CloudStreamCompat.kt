package com.lagradost.cloudstream3

import android.content.Context
import com.google.gson.Gson
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

open class AcraApplication {
    companion object {
        private const val PREFS_NAME = "cloudstream_plugin_datastore"
        val gson = Gson()
        var context: Context? = null

        fun prefs(folder: String? = null) = context?.applicationContext?.getSharedPreferences(
            if (folder.isNullOrBlank()) PREFS_NAME else "${PREFS_NAME}_$folder",
            Context.MODE_PRIVATE
        )

        fun getKeyRaw(key: String, folder: String? = null): String? =
            prefs(folder)?.getString(key, null)

        fun setKeyRaw(key: String, value: Any?, folder: String? = null) {
            val p = prefs(folder) ?: return
            if (value == null) p.edit().remove(key).apply()
            else {
                val encoded = if (value is String) value else runCatching { gson.toJson(value) }.getOrDefault(value.toString())
                p.edit().putString(key, encoded).apply()
            }
        }

        inline fun <reified T> decodeStored(raw: String?): T? {
            if (raw == null) return null
            return runCatching {
                when (T::class) {
                    String::class -> raw as T
                    Int::class -> raw.toIntOrNull() as T?
                    Long::class -> raw.toLongOrNull() as T?
                    Boolean::class -> raw.toBooleanStrictOrNull() as T?
                    Float::class -> raw.toFloatOrNull() as T?
                    Double::class -> raw.toDoubleOrNull() as T?
                    else -> gson.fromJson(raw, T::class.java)
                }
            }.getOrNull()
        }

        inline fun <reified T> getKey(key: String): T? = decodeStored(getKeyRaw(key))
        inline fun <reified T> getKey(folder: String, key: String): T? = decodeStored(getKeyRaw(key, folder))
        inline fun <reified T> getKey(key: String, defaultVal: T): T = decodeStored<T>(getKeyRaw(key)) ?: defaultVal

        fun setKey(key: String, value: Any?) = setKeyRaw(key, value)
        fun setKey(folder: String, key: String, value: Any?) = setKeyRaw(key, value, folder)
        fun removeKey(key: String) { prefs()?.edit()?.remove(key)?.apply() }
        fun removeKey(folder: String, key: String) { prefs(folder)?.edit()?.remove(key)?.apply() }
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


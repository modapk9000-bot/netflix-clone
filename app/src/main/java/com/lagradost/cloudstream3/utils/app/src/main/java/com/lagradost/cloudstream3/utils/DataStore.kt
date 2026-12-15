package com.lagradost.cloudstream3.utils

import android.content.Context
import android.content.SharedPreferences
import com.lagradost.cloudstream3.CloudStreamApp
import com.lagradost.cloudstream3.mvvm.logError
import com.lagradost.cloudstream3.ui.settings.extensions.REPOSITORIES_KEY
import com.lagradost.cloudstream3.ui.settings.extensions.RepositoryData
import com.netflixclone.plugins.PluginManager

const val PREFERENCES_NAME = "rebuild_preference"

object DataStore {
    val mapper = com.lagradost.cloudstream3.mapper

    private fun rawPrefs(ctx: Context): SharedPreferences =
        ctx.applicationContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    fun Context.getSharedPrefs(): SharedPreferences {
        val sp = rawPrefs(this)
        runCatching {
            val repos = PluginManager.getInstance(this).getSavedRepos()
                .map { RepositoryData(it.iconUrl, it.name, it.url, it.description) }
            sp.edit().putString(REPOSITORIES_KEY, AppUtils.toJson(repos)).apply()
        }
        return sp
    }

    fun Context.getDefaultSharedPrefs(): SharedPreferences =
        applicationContext.getSharedPreferences("${packageName}_preferences", Context.MODE_PRIVATE)

    fun getFolderName(folder: String, path: String): String = "$folder/$path"

    fun Context.getKeys(folder: String): List<String> {
        val fixed = folder.trimEnd('/') + "/"
        return rawPrefs(this).all.keys.filter { it.startsWith(fixed) }
    }

    fun Context.containsKey(path: String): Boolean = rawPrefs(this).contains(path)
    fun Context.containsKey(folder: String, path: String): Boolean = containsKey(getFolderName(folder, path))

    fun Context.removeKey(path: String) {
        try {
            rawPrefs(this).edit().remove(path).apply()
        } catch (e: Exception) {
            logError(e)
        }
    }

    fun Context.removeKey(folder: String, path: String) {
        removeKey(getFolderName(folder, path))
    }

    fun Context.removeKeys(folder: String): Int {
        val keys = getKeys(folder)
        return try {
            val ed = rawPrefs(this).edit()
            keys.forEach { ed.remove(it) }
            ed.apply()
            keys.size
        } catch (e: Exception) {
            logError(e)
            0
        }
    }

    fun <T> Context.setKey(path: String, value: T) {
        try {
            CloudStreamApp.context = applicationContext
            if (path == REPOSITORIES_KEY || path == "PREBUILT_REPOSITORIES") {
                CloudStreamApp.setKey(path, value)
            }
            if (value == null) {
                rawPrefs(this).edit().remove(path).apply()
            } else {
                rawPrefs(this).edit().putString(path, AppUtils.toJson(value)).apply()
            }
        } catch (e: Exception) {
            logError(e)
        }
    }

    fun <T> Context.setKey(folder: String, path: String, value: T) {
        setKey(getFolderName(folder, path), value)
    }

    fun <T : Any> Context.getKey(path: String, valueType: Class<T>): T? {
        return try {
            val sp = if (path == REPOSITORIES_KEY) getSharedPrefs() else rawPrefs(this)
            val json = sp.getString(path, null) ?: return null
            AppUtils.mapper.readValue(json, valueType)
        } catch (_: Throwable) {
            null
        }
    }

    inline fun <reified T : Any> Context.getKey(path: String, defVal: T?): T? {
        return try {
            val json = getSharedPrefs().getString(path, null) ?: return defVal
            AppUtils.parseJson<T>(json)
        } catch (_: Throwable) {
            defVal
        }
    }

    inline fun <reified T : Any> Context.getKey(path: String): T? = getKey(path, null)
    inline fun <reified T : Any> Context.getKey(folder: String, path: String): T? = getKey(getFolderName(folder, path), null)
    inline fun <reified T : Any> Context.getKey(folder: String, path: String, defVal: T?): T? = getKey(getFolderName(folder, path), defVal) ?: defVal
}

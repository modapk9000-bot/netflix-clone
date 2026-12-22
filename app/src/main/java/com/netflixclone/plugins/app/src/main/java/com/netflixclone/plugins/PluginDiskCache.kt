package com.netflixclone.plugins

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.google.gson.Gson
import com.lagradost.cloudstream3.Episode
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

internal object PluginDiskCache {
    private const val META_PREFS = "nightflix_quick_meta_v1"
    private const val DIR_NAME = "details_cache_v1"
    private const val TTL_MS = 24L * 60L * 60L * 1000L
    private val gson = Gson()

    fun isDeviceOnline(ctx: Context): Boolean = runCatching {
        val cm = ctx.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }.getOrDefault(true)

    fun isRealTitle(title: String?, apiName: String?): Boolean {
        val t = title?.trim().orEmpty()
        if (t.isBlank()) return false
        if (t.equals("Netflix", true) || t.equals("Custom", true) || t.equals("Unknown", true)) return false
        if (!apiName.isNullOrBlank() && t.equals(apiName.trim(), true)) return false
        return true
    }

    fun toBackdropUrl(url: String?): String? = when {
        url.isNullOrBlank() -> null
        url.contains("imgcdn.kim/poster/v/", true) -> url.replace("/poster/v/", "/poster/h/", true)
        url.contains("imgcdn.kim/pv/v/", true) -> url.replace("/pv/v/", "/pv/h/", true)
        url.contains("imgcdn.kim/hs/v/", true) -> url.replace("/hs/v/", "/hs/h/", true)
        else -> url
    }

    fun getQuickMeta(ctx: Context, id: Int): QuickMediaMeta? {
        val raw = ctx.applicationContext.getSharedPreferences(META_PREFS, 0).getString("m_$id", null) ?: return null
        return runCatching {
            val o = JSONObject(raw); val a = o.optJSONArray("g") ?: JSONArray()
            QuickMediaMeta(
                o.optString("t"), o.optInt("y").takeIf { it > 0 }, o.optBoolean("s"),
                o.optString("r").ifBlank { null }, List(a.length()) { a.optString(it) }.filter { it.isNotBlank() },
                o.optString("p").ifBlank { null }, toBackdropUrl(o.optString("b").ifBlank { null }),
                o.optString("d").ifBlank { null }
            )
        }.getOrNull()
    }

    fun saveQuickAndDetails(ctx: Context, id: Int, c: ResolvedPluginContent) {
        if (id == 0 || c.title.isBlank()) return
        runCatching {
            val o = JSONObject().put("t", c.title).put("y", c.year ?: 0).put("s", c.isSeries)
                .put("r", c.ratingText.orEmpty()).put("p", c.posterUrl.orEmpty())
                .put("b", c.backdropUrl.orEmpty()).put("d", c.plot.orEmpty().take(240))
                .put("g", JSONArray(c.tags.take(5)))
            ctx.applicationContext.getSharedPreferences(META_PREFS, 0).edit().putString("m_$id", o.toString()).apply()
        }
        runCatching {
            val epsArr = JSONArray()
            c.episodes.take(250).forEach { ep ->
                epsArr.put(JSONObject().apply {
                    put("data", ep.data)
                    ep.name?.let { put("name", it) }
                    ep.season?.let { put("season", it) }
                    ep.episode?.let { put("episode", it) }
                    ep.posterUrl?.let { put("posterUrl", it) }
                    ep.description?.let { put("description", it) }
                    ep.runTime?.let { put("runTime", it) }
                })
            }
            val obj = JSONObject().apply {
                put("ts", System.currentTimeMillis()); put("t", c.title); put("pl", c.plot.orEmpty())
                put("y", c.year ?: 0); put("s", c.isSeries); put("mu", c.movieDataUrl.orEmpty())
                put("p", c.posterUrl.orEmpty()); put("dur", c.durationMins ?: 0); put("r", c.ratingText.orEmpty())
                put("b", c.backdropUrl.orEmpty()); put("tags", JSONArray(c.tags.take(8)))
                put("cast", JSONArray(c.actors.take(10))); put("eps", epsArr)
            }
            cacheFile(ctx, id).writeText(obj.toString())
        }
    }

    fun loadDetails(ctx: Context, id: Int): ResolvedPluginContent? {
        if (id == 0) return null
        val f = cacheFile(ctx, id)
        if (!f.exists() || f.length() <= 0L) return null
        return runCatching {
            val o = JSONObject(f.readText())
            if (System.currentTimeMillis() - o.optLong("ts", 0L) > TTL_MS) return null
            val isSeries = o.optBoolean("s", false)
            val epsArr = o.optJSONArray("eps") ?: JSONArray()
            val eps = buildList {
                for (i in 0 until epsArr.length()) {
                    val eo = epsArr.optJSONObject(i) ?: continue
                    val ep = runCatching { gson.fromJson(eo.toString(), Episode::class.java) }.getOrNull()
                    if (ep != null && ep.data.isNotBlank()) add(ep)
                }
            }
            if (isSeries && eps.isEmpty()) return null
            val movUrl = o.optString("mu").ifBlank { null }
            if (!isSeries && movUrl.isNullOrBlank()) return null

            val tagsArr = o.optJSONArray("tags") ?: JSONArray()
            val castArr = o.optJSONArray("cast") ?: JSONArray()
            ResolvedPluginContent(
                title = o.optString("t"), plot = o.optString("pl").ifBlank { null },
                year = o.optInt("y", 0).takeIf { it > 0 }, isSeries = isSeries, movieDataUrl = movUrl,
                episodes = eps, posterUrl = o.optString("p").ifBlank { null },
                durationMins = o.optInt("dur", 0).takeIf { it > 0 }, ratingText = o.optString("r").ifBlank { null },
                tags = List(tagsArr.length()) { tagsArr.optString(it) }.filter { it.isNotBlank() },
                backdropUrl = o.optString("b").ifBlank { null },
                actors = List(castArr.length()) { castArr.optString(it) }.filter { it.isNotBlank() },
                recommendations = emptyList()
            )
        }.getOrNull()
    }

    private fun cacheFile(ctx: Context, id: Int): File {
        val dir = File(ctx.applicationContext.filesDir, DIR_NAME).apply { if (!exists()) mkdirs() }
        return File(dir, "d_$id.json")
    }
}

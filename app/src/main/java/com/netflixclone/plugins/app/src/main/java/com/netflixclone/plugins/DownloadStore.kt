package com.netflixclone.plugins

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

object NetflixBootstrapper {
    private const val FALLBACK_REPO = "https://raw.githubusercontent.com/RVRBEAST76/allforu-repo/builds/repo.json"
    private val lock = Mutex()

    suspend fun ensureNetflixReady(context: Context): Boolean = withContext(Dispatchers.IO) {
        val ctx = context.applicationContext
        lock.withLock {
            val pm = PluginManager.getInstance(ctx)
            if (pm.getInstalledPlugins().isNotEmpty()) {
                val nf = pm.getInstalledPlugins().firstOrNull { it.name.equals("Netflix", true) }
                if (nf != null) { if (!nf.enabled) pm.setPluginEnabled(nf.id, true); if (pm.getSelectedProviderName().isNullOrBlank()) pm.setSelectedProviderName(nf.name) }
                return@withLock pm.getInstalledPlugins().any { it.enabled }
            }
            var ok = false
            val assetCs3 = runCatching { ctx.assets.list("")?.firstOrNull { it.endsWith(".cs3", true) } }.getOrNull()
            if (assetCs3 != null) {
                ok = runCatching {
                    val out = File(ctx.cacheDir, "builtin_netflix.cs3")
                    ctx.assets.open(assetCs3).use { inp -> out.outputStream().use { inp.copyTo(it) } }
                    pm.installFromUri(Uri.fromFile(out)).isSuccess
                }.getOrDefault(false)
            }
            if (!ok) {
                val target = withTimeoutOrNull(14_000L) { pm.fetchRepoPlugins(FALLBACK_REPO) }?.getOrNull()?.firstOrNull { it.name.contains("allott", true) || it.name.contains("netflix", true) }
                if (target != null) ok = withTimeoutOrNull(20_000L) { pm.installSinglePluginFromUrl(target.url) }?.isSuccess == true
            }
            if (ok) {
                val all = pm.getInstalledPlugins()
                all.firstOrNull { it.name.equals("Netflix", true) }?.let { nf ->
                    all.forEach { if (!it.name.equals("Netflix", true)) pm.setPluginEnabled(it.id, false) }
                    pm.setPluginEnabled(nf.id, true); pm.setSelectedProviderName(nf.name)
                }
            }
            pm.getInstalledPlugins().any { it.enabled }
        }
    }
}

data class DownloadedEntry(
    val key: String, val mediaId: Int, val title: String, val episodeLabel: String?,
    val posterUrl: String?, val backdropUrl: String?, val streamUrl: String, val dataUrl: String,
    val apiName: String, val isSeries: Boolean, val qualityLabel: String, val isDirectFile: Boolean,
    val dmId: Long = -1L, val createdAt: Long = System.currentTimeMillis()
)

object DownloadStore {
    private const val PREFS = "netflix_downloads_v1"
    var version by mutableStateOf(0); private set

    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    fun makeKey(mediaId: Int, episodeLabel: String?) = "${mediaId}_${episodeLabel.orEmpty().trim()}"
    fun getAll(ctx: Context): List<DownloadedEntry> = decode(prefs(ctx).getString("items", null)).sortedByDescending { it.createdAt }

    fun isDownloaded(ctx: Context, mediaId: Int, episodeLabel: String? = null): Boolean {
        if (mediaId == 0) return false
        val k = makeKey(mediaId, episodeLabel)
        return getAll(ctx).any { it.key == k || (episodeLabel.isNullOrBlank() && it.mediaId == mediaId) }
    }

    fun enqueueDownload(
        ctx: Context, mediaId: Int, title: String, episodeLabel: String?, posterUrl: String?, backdropUrl: String?,
        streamUrl: String, dataUrl: String, apiName: String, isSeries: Boolean, quality: Int, headers: Map<String, String>
    ): DownloadedEntry {
        val clean = streamUrl.substringBefore('?')
        val isMp4 = clean.endsWith(".mp4", true) || clean.endsWith(".mkv", true)
        var dmId = -1L
        if (isMp4 && streamUrl.startsWith("http", true)) {
            runCatching {
                val safeName = (if (!episodeLabel.isNullOrBlank()) "${title}_$episodeLabel" else title).replace(Regex("[^A-Za-z0-9._-]"), "_").take(50) + ".mp4"
                val req = DownloadManager.Request(Uri.parse(streamUrl))
                    .setTitle(if (!episodeLabel.isNullOrBlank()) "$title ($episodeLabel)" else title)
                    .setDescription("Downloading for offline viewing")
                    .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                    .setDestinationInExternalFilesDir(ctx.applicationContext, Environment.DIRECTORY_MOVIES, safeName)
                headers.forEach { (k, v) -> if (k.isNotBlank() && v.isNotBlank()) req.addRequestHeader(k, v) }
                dmId = (ctx.applicationContext.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(req)
            }
        }
        val key = makeKey(mediaId, episodeLabel)
        val entry = DownloadedEntry(
            key, mediaId, title, episodeLabel?.takeIf { it.isNotBlank() }, posterUrl,
            backdropUrl ?: PluginRepository.toBackdropUrl(posterUrl), streamUrl, dataUrl, apiName, isSeries,
            if (quality > 0) "${quality}p" else "HD", dmId > 0L, dmId
        )
        val updated = getAll(ctx).filterNot { it.key == key }.toMutableList().apply { add(0, entry) }
        prefs(ctx).edit().putString("items", encode(updated.take(40))).apply()
        version++
        return entry
    }

    fun remove(ctx: Context, key: String) {
        val all = getAll(ctx)
        all.firstOrNull { it.key == key }?.let { item ->
            if (item.dmId > 0L) runCatching { (ctx.applicationContext.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).remove(item.dmId) }
        }
        prefs(ctx).edit().putString("items", encode(all.filterNot { it.key == key })).apply()
        version++
    }

    private fun encode(list: List<DownloadedEntry>): String {
        val arr = JSONArray()
        list.forEach { e ->
            arr.put(JSONObject().put("k", e.key).put("id", e.mediaId).put("t", e.title).put("ep", e.episodeLabel.orEmpty())
                .put("p", e.posterUrl.orEmpty()).put("b", e.backdropUrl.orEmpty()).put("s", e.streamUrl).put("d", e.dataUrl)
                .put("a", e.apiName).put("tv", e.isSeries).put("q", e.qualityLabel).put("df", e.isDirectFile).put("dm", e.dmId).put("ts", e.createdAt))
        }
        return arr.toString()
    }

    private fun decode(raw: String?): List<DownloadedEntry> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                DownloadedEntry(o.optString("k"), o.optInt("id"), o.optString("t"), o.optString("ep").ifBlank { null },
                    o.optString("p").ifBlank { null }, o.optString("b").ifBlank { null }, o.optString("s"), o.optString("d"),
                    o.optString("a"), o.optBoolean("tv"), o.optString("q", "HD"), o.optBoolean("df"), o.optLong("dm", -1L), o.optLong("ts", 0L))
            }
        }.getOrDefault(emptyList())
    }
}


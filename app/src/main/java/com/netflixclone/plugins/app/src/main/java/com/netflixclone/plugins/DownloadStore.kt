package com.netflixclone.plugins

import android.content.Context
import android.net.Uri
import android.os.Environment
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.lagradost.cloudstream3.SubtitleFile
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap

object NetflixBootstrapper {
    private const val CNC_REPO_URL = "https://raw.githubusercontent.com/NivinCNC/CNCVerse-Cloud-Stream-Extension/builds/CNC.json"
    private const val CNC_REPO_ALT = "https://raw.githubusercontent.com/NivinCNC/CNCVerse-Cloud-Stream-Extension/refs/heads/builds/CNC.json"
    private const val BOOT_PREFS = "nightflix_bootstrap_v2"
    private const val KEY_MIGRATED = "migrated_cncverse_v1"
    private val lock = Mutex()

    fun needsBootstrap(context: Context): Boolean {
        val ctx = context.applicationContext
        val pm = PluginManager.getInstance(ctx)
        val done = ctx.getSharedPreferences(BOOT_PREFS, Context.MODE_PRIVATE).getBoolean(KEY_MIGRATED, false)
        return !done || pm.getInstalledPlugins().none { it.enabled && !it.isUtility }
    }

    suspend fun ensureNetflixReady(context: Context): Boolean = withContext(Dispatchers.IO) {
        val ctx = context.applicationContext
        lock.withLock {
            val pm = PluginManager.getInstance(ctx)
            val bp = ctx.getSharedPreferences(BOOT_PREFS, Context.MODE_PRIVATE)
            val alreadyMigrated = bp.getBoolean(KEY_MIGRATED, false)

            // 1. One-time cleanup of legacy AllOtt repo & plugins
            if (!alreadyMigrated) {
                pm.getSavedRepos().filter {
                    it.url.contains("allforu-repo", true) || it.url.contains("rvrbeast", true) || it.name.contains("allott", true)
                }.forEach { pm.removeRepo(it.url) }

                pm.getInstalledPlugins().filter {
                    it.sourceUrl.contains("allforu-repo", true) || it.sourceUrl.contains("rvrbeast", true) || it.sourceUrl.contains("allott", true)
                }.forEach { pm.removePlugin(it.id) }
            }

            // 2. If CNCVerse / Netflix provider already installed, activate it without re-downloading
            val existing = pm.getInstalledPlugins()
            val existingNf = existing.firstOrNull { it.name.equals("Netflix", true) }
                ?: existing.firstOrNull { it.name.contains("netflix", true) && !it.isUtility }
            if (existingNf != null && existing.any { it.sourceUrl.contains("nivincnc", true) || it.sourceUrl.contains("cncverse", true) }) {
                if (!existingNf.enabled) pm.setPluginEnabled(existingNf.id, true)
                if (!alreadyMigrated || pm.getSelectedProviderName().isNullOrBlank()) pm.setSelectedProviderName(existingNf.name)
                bp.edit().putBoolean(KEY_MIGRATED, true).apply()
                return@withLock true
            }

            if (alreadyMigrated && existing.any { it.enabled && !it.isUtility }) {
                if (existingNf != null && pm.getSelectedProviderName().isNullOrBlank()) pm.setSelectedProviderName(existingNf.name)
                return@withLock true
            }

            // 3. Install built-in asset .cs3 (if bundled) or fetch CNCVerse -> "CNC Verse" plugin
            var newlyInstalled: List<InstalledPlugin> = emptyList()
            val assetCs3 = runCatching { ctx.assets.list("")?.firstOrNull { it.endsWith(".cs3", true) } }.getOrNull()
            if (assetCs3 != null) {
                newlyInstalled = runCatching {
                    val out = File(ctx.cacheDir, "builtin_netflix.cs3")
                    ctx.assets.open(assetCs3).use { inp -> out.outputStream().use { inp.copyTo(it) } }
                    pm.installFromUri(Uri.fromFile(out)).getOrDefault(emptyList())
                }.getOrDefault(emptyList())
            }

            if (newlyInstalled.isEmpty()) {
                val items = withTimeoutOrNull(14_000L) { pm.fetchRepoPlugins(CNC_REPO_URL) }?.getOrNull()
                    ?: withTimeoutOrNull(14_000L) { pm.fetchRepoPlugins(CNC_REPO_ALT) }?.getOrNull()
                    ?: emptyList()
                val target = items.firstOrNull { it.name.equals("CNC Verse", true) }
                    ?: items.firstOrNull { it.name.contains("cnc verse", true) && !it.name.contains("mobile", true) }
                    ?: items.firstOrNull { it.name.contains("netflix", true) }
                if (target != null) {
                    newlyInstalled = withTimeoutOrNull(24_000L) { pm.installSinglePluginFromUrl(target.url) }?.getOrDefault(emptyList()) ?: emptyList()
                }
            }

            if (newlyInstalled.isNotEmpty()) {
                val nf = newlyInstalled.firstOrNull { it.name.equals("Netflix", true) }
                    ?: newlyInstalled.firstOrNull { it.name.contains("netflix", true) && !it.isUtility }
                    ?: newlyInstalled.firstOrNull { !it.isUtility }
                if (nf != null) {
                    newlyInstalled.forEach { p -> if (p.id != nf.id && !p.isUtility) pm.setPluginEnabled(p.id, false) }
                    pm.setPluginEnabled(nf.id, true)
                    pm.setSelectedProviderName(nf.name)
                }
                bp.edit().putBoolean(KEY_MIGRATED, true).apply()
                return@withLock true
            }

            // Fallback: if user already has other working plugins, mark migrated so we don't block startup
            val hasAny = pm.getInstalledPlugins().any { it.enabled && !it.isUtility }
            if (hasAny) bp.edit().putBoolean(KEY_MIGRATED, true).apply()
            hasAny
        }
    }
}

enum class DownloadState { NONE, DOWNLOADING, COMPLETED, FAILED }
data class DownloadProgress(val percent: Int, val bytes: Long, val status: String)

data class DownloadedEntry(
    val key: String, val mediaId: Int, val title: String, val episodeLabel: String?,
    val posterUrl: String?, val backdropUrl: String?, val streamUrl: String, val dataUrl: String,
    val apiName: String, val isSeries: Boolean, val qualityLabel: String,
    val isDirectFile: Boolean, val localPath: String = "", val fileBytes: Long = 0L,
    val localSubs: List<String> = emptyList(), val createdAt: Long = System.currentTimeMillis()
)

object DownloadStore {
    private const val PREFS = "netflix_downloads_v2"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeJobs = ConcurrentHashMap<String, Job>()

    var version by mutableStateOf(0); private set
    val progressMap = mutableStateMapOf<String, DownloadProgress>()

    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    fun makeKey(mediaId: Int, episodeLabel: String?) = "${mediaId}_${episodeLabel.orEmpty().trim()}"
    fun getAll(ctx: Context): List<DownloadedEntry> = decode(prefs(ctx).getString("items", null)).sortedByDescending { it.createdAt }

    fun getState(ctx: Context, mediaId: Int, episodeLabel: String? = null): Pair<DownloadState, Int> {
        if (mediaId == 0) return DownloadState.NONE to 0
        val k = makeKey(mediaId, episodeLabel)
        progressMap[k]?.let { p -> return if (p.percent < 0) DownloadState.FAILED to 0 else DownloadState.DOWNLOADING to p.percent }
        val entry = getAll(ctx).firstOrNull { it.key == k } ?: return DownloadState.NONE to 0
        val f = entry.localPath.takeIf { it.isNotBlank() }?.let(::File)
        return if (f != null && f.exists() && f.length() > 0L) DownloadState.COMPLETED to 100 else DownloadState.NONE to 0
    }

    fun isDownloaded(ctx: Context, mediaId: Int, episodeLabel: String? = null): Boolean =
        getState(ctx, mediaId, episodeLabel).first == DownloadState.COMPLETED

    fun updateQualityLabel(ctx: Context, mediaId: Int, episodeLabel: String?, height: Int) {
        if (mediaId == 0 || height <= 0) return
        val k = makeKey(mediaId, episodeLabel); val lbl = "${height}p"
        val all = getAll(ctx); val ex = all.firstOrNull { it.key == k } ?: return
        if (ex.qualityLabel == lbl) return
        upsert(ctx.applicationContext, ex.copy(qualityLabel = lbl))
    }

    fun getLocalSubtitles(ctx: Context, playUri: String): List<Pair<String, String>> {
        if (!playUri.startsWith("file://", true)) return emptyList()
        val path = Uri.parse(playUri).path ?: return emptyList()
        val match = getAll(ctx).firstOrNull { it.localPath == path } ?: return emptyList()
        return match.localSubs.mapNotNull { raw ->
            val sep = raw.indexOf('|'); if (sep <= 0) return@mapNotNull null
            val f = File(raw.substring(sep + 1))
            if (f.exists() && f.length() > 0L) raw.substring(0, sep) to Uri.fromFile(f).toString() else null
        }
    }

    fun formatSize(bytes: Long): String = when {
        bytes >= 1_073_741_824L -> String.format("%.2f GB", bytes / 1_073_741_824.0)
        bytes >= 1_048_576L -> String.format("%.1f MB", bytes / 1_048_576.0)
        bytes >= 1024L -> "${bytes / 1024L} KB"
        else -> ""
    }

    fun enqueueDownload(
        ctx: Context, mediaId: Int, title: String, episodeLabel: String?, posterUrl: String?, backdropUrl: String?,
        streamUrl: String, dataUrl: String, apiName: String, isSeries: Boolean, quality: Int,
        headers: Map<String, String>, externalSubs: List<SubtitleFile> = emptyList()
    ): DownloadedEntry {
        val app = ctx.applicationContext
        val key = makeKey(mediaId, episodeLabel)
        val root = File(app.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: app.filesDir, "NightflixDownloads").apply { mkdirs() }
        val isHls = streamUrl.contains(".m3u8", true) || streamUrl.contains("playlist", true)
        val safe = (if (!episodeLabel.isNullOrBlank()) "${title}_$episodeLabel" else title).replace(Regex("[^A-Za-z0-9._-]"), "_").take(38)
        val hlsDir = File(root, "${safe}_${key.hashCode()}")
        val outFile = if (isHls) File(hlsDir, "master.m3u8") else File(root, "${safe}_${key.hashCode()}.mp4")

        val entry = DownloadedEntry(
            key, mediaId, title, episodeLabel?.takeIf { it.isNotBlank() }, posterUrl,
            backdropUrl ?: PluginRepository.toBackdropUrl(posterUrl), streamUrl, dataUrl, apiName, isSeries,
            if (quality > 0) "${quality}p" else "HD", isDirectFile = true, localPath = outFile.absolutePath
        )
        upsert(app, entry)
        activeJobs.remove(key)?.cancel()
        progressMap[key] = DownloadProgress(0, 0L, "Starting...")

        val job = scope.launch {
            try {
                if (isHls) { hlsDir.deleteRecursively(); hlsDir.mkdirs() }
                val savedSubs = HlsOfflineEngine.downloadExternalSubs(app, externalSubs, if (isHls) hlsDir else root, headers, key.hashCode())
                val totalBytes = if (isHls) HlsOfflineEngine.downloadHlsPackage(app, streamUrl, headers, hlsDir) { pct, b, st ->
                    withContext(Dispatchers.Main) { progressMap[key] = DownloadProgress(pct, b, st) }
                } else HlsOfflineEngine.downloadDirect(app, streamUrl, headers, outFile) { pct, b ->
                    withContext(Dispatchers.Main) { progressMap[key] = DownloadProgress(pct, b, "Downloading $pct%") }
                }
                if (totalBytes > 0L && outFile.exists() && outFile.length() > 0L) {
                    upsert(app, entry.copy(fileBytes = totalBytes, localPath = outFile.absolutePath, localSubs = savedSubs))
                    withContext(Dispatchers.Main) { progressMap.remove(key) }
                } else throw IllegalStateException("Empty download")
            } catch (ce: CancellationException) {
                if (isHls) hlsDir.deleteRecursively() else runCatching { outFile.delete() }
                withContext(Dispatchers.Main) { progressMap.remove(key) }
            } catch (t: Throwable) {
                if (isHls) hlsDir.deleteRecursively() else runCatching { outFile.delete() }
                withContext(Dispatchers.Main) { progressMap[key] = DownloadProgress(-1, 0L, "Failed: ${(t.message ?: "Error").take(34)}") }
            } finally { activeJobs.remove(key) }
        }
        activeJobs[key] = job
        return entry
    }

    fun remove(ctx: Context, key: String) {
        activeJobs.remove(key)?.cancel(); progressMap.remove(key)
        val all = getAll(ctx)
        all.firstOrNull { it.key == key }?.let { item ->
            if (item.localPath.isNotBlank()) {
                val f = File(item.localPath)
                if (f.name.equals("master.m3u8", true)) f.parentFile?.deleteRecursively() else runCatching { f.delete() }
            }
            item.localSubs.forEach { raw -> raw.substringAfter('|', "").takeIf { it.isNotBlank() }?.let { runCatching { File(it).delete() } } }
        }
        prefs(ctx).edit().putString("items", encode(all.filterNot { it.key == key })).apply()
        version++
    }

    private fun upsert(ctx: Context, entry: DownloadedEntry) {
        val updated = getAll(ctx).filterNot { it.key == entry.key }.toMutableList().apply { add(0, entry) }
        prefs(ctx).edit().putString("items", encode(updated.take(40))).apply()
        version++
    }

    private fun encode(list: List<DownloadedEntry>): String {
        val arr = JSONArray()
        list.forEach { e ->
            arr.put(JSONObject().put("k", e.key).put("id", e.mediaId).put("t", e.title).put("ep", e.episodeLabel.orEmpty())
                .put("p", e.posterUrl.orEmpty()).put("b", e.backdropUrl.orEmpty()).put("s", e.streamUrl).put("d", e.dataUrl)
                .put("a", e.apiName).put("tv", e.isSeries).put("q", e.qualityLabel).put("df", e.isDirectFile)
                .put("lp", e.localPath).put("fb", e.fileBytes).put("ls", JSONArray(e.localSubs)).put("ts", e.createdAt))
        }
        return arr.toString()
    }

    private fun decode(raw: String?): List<DownloadedEntry> = if (raw.isNullOrBlank()) emptyList() else runCatching {
        val arr = JSONArray(raw)
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i); val sa = o.optJSONArray("ls")
            val subs = if (sa != null) List(sa.length()) { sa.optString(it) }.filter { it.isNotBlank() } else emptyList()
            DownloadedEntry(o.optString("k"), o.optInt("id"), o.optString("t"), o.optString("ep").ifBlank { null },
                o.optString("p").ifBlank { null }, o.optString("b").ifBlank { null }, o.optString("s"), o.optString("d"),
                o.optString("a"), o.optBoolean("tv"), o.optString("q", "HD"), o.optBoolean("df"),
                o.optString("lp", ""), o.optLong("fb", 0L), subs, o.optLong("ts", 0L))
        }
    }.getOrDefault(emptyList())
}


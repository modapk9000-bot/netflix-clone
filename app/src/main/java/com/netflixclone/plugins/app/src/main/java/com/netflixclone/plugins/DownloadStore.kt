package com.netflixclone.plugins

import android.content.Context
import android.net.Uri
import android.os.Environment
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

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

data class DownloadProgress(val percent: Int, val bytes: Long, val status: String)

data class DownloadedEntry(
    val key: String, val mediaId: Int, val title: String, val episodeLabel: String?,
    val posterUrl: String?, val backdropUrl: String?, val streamUrl: String, val dataUrl: String,
    val apiName: String, val isSeries: Boolean, val qualityLabel: String,
    val isDirectFile: Boolean, val localPath: String = "", val fileBytes: Long = 0L,
    val createdAt: Long = System.currentTimeMillis()
)

object DownloadStore {
    private const val PREFS = "netflix_downloads_v2"
    private const val UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeJobs = ConcurrentHashMap<String, Job>()

    var version by mutableStateOf(0); private set
    val progressMap = mutableStateMapOf<String, DownloadProgress>()

    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    fun makeKey(mediaId: Int, episodeLabel: String?) = "${mediaId}_${episodeLabel.orEmpty().trim()}"
    fun getAll(ctx: Context): List<DownloadedEntry> = decode(prefs(ctx).getString("items", null)).sortedByDescending { it.createdAt }

    fun isDownloaded(ctx: Context, mediaId: Int, episodeLabel: String? = null): Boolean {
        if (mediaId == 0) return false
        val k = makeKey(mediaId, episodeLabel)
        return getAll(ctx).any { it.key == k || (episodeLabel.isNullOrBlank() && it.mediaId == mediaId) }
    }

    fun formatSize(bytes: Long): String = when {
        bytes >= 1_073_741_824L -> String.format("%.2f GB", bytes / 1_073_741_824.0)
        bytes >= 1_048_576L -> String.format("%.1f MB", bytes / 1_048_576.0)
        bytes >= 1024L -> "${bytes / 1024L} KB"
        else -> ""
    }

    fun enqueueDownload(
        ctx: Context, mediaId: Int, title: String, episodeLabel: String?, posterUrl: String?, backdropUrl: String?,
        streamUrl: String, dataUrl: String, apiName: String, isSeries: Boolean, quality: Int, headers: Map<String, String>
    ): DownloadedEntry {
        val app = ctx.applicationContext
        val key = makeKey(mediaId, episodeLabel)
        val dir = File(app.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: app.filesDir, "NightflixDownloads").apply { mkdirs() }
        val isHls = streamUrl.contains(".m3u8", true) || streamUrl.contains("playlist", true)
        val ext = if (isHls) "ts" else "mp4"
        val safe = (if (!episodeLabel.isNullOrBlank()) "${title}_$episodeLabel" else title).replace(Regex("[^A-Za-z0-9._-]"), "_").take(46)
        val outFile = File(dir, "${safe}_${key.hashCode()}.$ext")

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
                val totalBytes = if (isHls) downloadHls(streamUrl, headers, outFile) { pct, b ->
                    withContext(Dispatchers.Main) { progressMap[key] = DownloadProgress(pct, b, "Downloading $pct%") }
                } else downloadDirect(streamUrl, headers, outFile) { pct, b ->
                    withContext(Dispatchers.Main) { progressMap[key] = DownloadProgress(pct, b, "Downloading $pct%") }
                }
                if (totalBytes > 0L && outFile.exists()) {
                    upsert(app, entry.copy(fileBytes = totalBytes, localPath = outFile.absolutePath))
                    withContext(Dispatchers.Main) { progressMap.remove(key) }
                } else throw IllegalStateException("Empty file")
            } catch (ce: CancellationException) {
                runCatching { outFile.delete() }
                withContext(Dispatchers.Main) { progressMap.remove(key) }
            } catch (t: Throwable) {
                runCatching { outFile.delete() }
                withContext(Dispatchers.Main) { progressMap[key] = DownloadProgress(-1, 0L, "Failed: ${(t.message ?: "Error").take(36)}") }
            } finally { activeJobs.remove(key) }
        }
        activeJobs[key] = job
        return entry
    }

    fun remove(ctx: Context, key: String) {
        activeJobs.remove(key)?.cancel()
        progressMap.remove(key)
        val all = getAll(ctx)
        all.firstOrNull { it.key == key }?.let { item ->
            if (item.localPath.isNotBlank()) runCatching { File(item.localPath).delete() }
        }
        prefs(ctx).edit().putString("items", encode(all.filterNot { it.key == key })).apply()
        version++
    }

    private suspend fun downloadDirect(url: String, headers: Map<String, String>, outFile: File, onProg: suspend (Int, Long) -> Unit): Long {
        val conn = openConn(url, headers)
        val total = conn.contentLengthLong
        var written = 0L; var lastUp = 0L
        conn.inputStream.use { inp ->
            BufferedOutputStream(FileOutputStream(outFile), 65536).use { out ->
                val buf = ByteArray(32768)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val n = inp.read(buf); if (n <= 0) break
                    out.write(buf, 0, n); written += n
                    val now = System.currentTimeMillis()
                    if (now - lastUp > 450L) { lastUp = now; onProg(if (total > 0L) ((written * 100L) / total).toInt().coerceIn(1, 99) else 50, written) }
                }
            }
        }
        return written
    }

    private suspend fun downloadHls(masterUrl: String, headers: Map<String, String>, outFile: File, onProg: suspend (Int, Long) -> Unit): Long {
        var plUrl = masterUrl
        var text = fetchBytes(plUrl, headers).decodeToString()
        if (text.contains("#EXT-X-STREAM-INF")) {
            val lines = text.lines(); var bestBw = -1L; var bestUrl: String? = null
            for (i in lines.indices) {
                val l = lines[i].trim()
                if (l.startsWith("#EXT-X-STREAM-INF")) {
                    val bw = Regex("BANDWIDTH=(\\d+)").find(l)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
                    val next = lines.drop(i + 1).firstOrNull { it.isNotBlank() && !it.startsWith("#") }?.trim()
                    if (next != null && bw >= bestBw) { bestBw = bw; bestUrl = URL(URL(plUrl), next).toString() }
                }
            }
            if (bestUrl != null) { plUrl = bestUrl; text = fetchBytes(plUrl, headers).decodeToString() }
        }

        val base = URL(plUrl)
        var aesKey: ByteArray? = null; var aesIv: ByteArray? = null
        var initSeg: String? = null; val segs = mutableListOf<String>()
        for (raw in text.lines()) {
            val l = raw.trim(); if (l.isEmpty()) continue
            when {
                l.startsWith("#EXT-X-KEY") && l.contains("AES-128", true) -> {
                    Regex("URI=\"([^\"]+)\"").find(l)?.groupValues?.get(1)?.let { u -> aesKey = fetchBytes(URL(base, u).toString(), headers) }
                    Regex("IV=0x([0-9a-fA-F]+)").find(l)?.groupValues?.get(1)?.let { hx -> aesIv = hexToIv(hx) }
                }
                l.startsWith("#EXT-X-MAP") -> Regex("URI=\"([^\"]+)\"").find(l)?.groupValues?.get(1)?.let { initSeg = URL(base, it).toString() }
                !l.startsWith("#") -> segs.add(URL(base, l).toString())
            }
        }
        if (segs.isEmpty()) return downloadDirect(masterUrl, headers, outFile, onProg)

        var written = 0L; var done = 0
        BufferedOutputStream(FileOutputStream(outFile), 131072).use { out ->
            if (initSeg != null) { val b = fetchBytes(initSeg!!, headers); out.write(b); written += b.size }
            val batches = segs.withIndex().chunked(4)
            for (batch in batches) {
                currentCoroutineContext().ensureActive()
                val chunks = coroutineScope {
                    batch.map { (idx, segUrl) -> async {
                        val rawBytes = fetchBytes(segUrl, headers)
                        if (aesKey != null) decryptAes(rawBytes, aesKey!!, aesIv ?: seqIv(idx)) else rawBytes
                    } }.awaitAll()
                }
                for (c in chunks) { out.write(c); written += c.size; done++ }
                onProg(((done * 100) / segs.size).coerceIn(1, 99), written)
            }
        }
        return written
    }

    private fun openConn(url: String, headers: Map<String, String>): HttpURLConnection = (URL(url).openConnection() as HttpURLConnection).apply {
        instanceFollowRedirects = true; connectTimeout = 15000; readTimeout = 20000
        setRequestProperty("User-Agent", headers.entries.firstOrNull { it.key.equals("User-Agent", true) }?.value ?: UA)
        headers.forEach { (k, v) -> if (k.isNotBlank() && v.isNotBlank() && !k.equals("Host", true) && !k.equals("User-Agent", true)) setRequestProperty(k, v) }
    }

    private fun fetchBytes(url: String, headers: Map<String, String>): ByteArray {
        val c = openConn(url, headers); return try { c.inputStream.use { it.readBytes() } } finally { c.disconnect() }
    }

    private fun decryptAes(data: ByteArray, key: ByteArray, iv: ByteArray): ByteArray =
        Cipher.getInstance("AES/CBC/PKCS5Padding").apply { init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv)) }.doFinal(data)

    private fun seqIv(seq: Int) = ByteArray(16).apply { this[12] = (seq shr 24).toByte(); this[13] = (seq shr 16).toByte(); this[14] = (seq shr 8).toByte(); this[15] = seq.toByte() }
    private fun hexToIv(hex: String) = ByteArray(16).also { out -> val p = hex.padStart(32, '0').takeLast(32); for (i in 0 until 16) out[i] = p.substring(i * 2, i * 2 + 2).toInt(16).toByte() }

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
                .put("lp", e.localPath).put("fb", e.fileBytes).put("ts", e.createdAt))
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
                    o.optString("a"), o.optBoolean("tv"), o.optString("q", "HD"), o.optBoolean("df"),
                    o.optString("lp", ""), o.optLong("fb", 0L), o.optLong("ts", 0L))
            }
        }.getOrDefault(emptyList())
    }
}

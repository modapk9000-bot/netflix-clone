package com.netflixclone.plugins

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

internal object DownloadStoreCodec {
    fun isFileComplete(localPath: String): Boolean {
        if (localPath.isBlank()) return false
        val f = File(localPath)
        if (!f.exists() || f.length() <= 0L) return false
        if (f.name.equals("master.m3u8", true)) {
            val v = File(f.parentFile, "v.m3u8")
            return v.exists() && v.length() > 0L
        }
        return true
    }

    fun cleanupFiles(localPath: String, localSubs: List<String>) {
        if (localPath.isNotBlank()) {
            val f = File(localPath)
            if (f.name.equals("master.m3u8", true)) f.parentFile?.deleteRecursively()
            else {
                runCatching { f.delete() }
                runCatching { File(f.parentFile, "${f.name}.part").delete() }
            }
        }
        localSubs.forEach { raw ->
            raw.substringAfter('|', "").takeIf { it.isNotBlank() }?.let { runCatching { File(it).delete() } }
        }
    }

    fun actualFileBytes(e: DownloadedEntry): Long {
        if (e.fileBytes > 0L) return e.fileBytes
        val f = e.localPath.takeIf { it.isNotBlank() }?.let(::File)?.takeIf { it.exists() } ?: return 0L
        return if (f.name.equals("master.m3u8", true)) f.parentFile?.listFiles()?.sumOf { it.length() } ?: 0L else f.length()
    }

    fun encodeHeaders(m: Map<String, String>): String = runCatching {
        JSONObject().apply { m.forEach { (k, v) -> put(k, v) } }.toString()
    }.getOrDefault("")

    fun decodeHeaders(raw: String): Map<String, String> = if (raw.isBlank()) emptyMap() else runCatching {
        val o = JSONObject(raw)
        buildMap { val it = o.keys(); while (it.hasNext()) { val k = it.next(); put(k, o.optString(k)) } }
    }.getOrDefault(emptyMap())

    fun encode(list: List<DownloadedEntry>): String {
        val arr = JSONArray()
        list.forEach { e ->
            arr.put(JSONObject().put("k", e.key).put("id", e.mediaId).put("t", e.title).put("ep", e.episodeLabel.orEmpty())
                .put("p", e.posterUrl.orEmpty()).put("b", e.backdropUrl.orEmpty()).put("s", e.streamUrl).put("d", e.dataUrl)
                .put("a", e.apiName).put("tv", e.isSeries).put("q", e.qualityLabel).put("df", e.isDirectFile)
                .put("lp", e.localPath).put("fb", e.fileBytes).put("ls", JSONArray(e.localSubs)).put("ts", e.createdAt)
                .put("st", e.status).put("em", e.errorMessage).put("hj", e.headersJson)
                .put("al", JSONArray(e.audioLabels)).put("pid", e.downloadedByProfileId).put("pn", e.downloadedByProfileName)
                .put("ah", e.actualHeight))
        }
        return arr.toString()
    }

    fun decode(raw: String?): List<DownloadedEntry> = if (raw.isNullOrBlank()) emptyList() else runCatching {
        val arr = JSONArray(raw)
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i); val sa = o.optJSONArray("ls"); val aa = o.optJSONArray("al")
            val subs = if (sa != null) List(sa.length()) { sa.optString(it) }.filter { it.isNotBlank() } else emptyList()
            val auds = if (aa != null) List(aa.length()) { aa.optString(it) }.filter { it.isNotBlank() } else emptyList()
            val lp = o.optString("lp", "")
            val status = if (o.has("st")) o.optString("st", DownloadStore.ST_FAILED)
                else if (isFileComplete(lp)) DownloadStore.ST_COMPLETED else DownloadStore.ST_FAILED
            val errMsg = o.optString("em", if (!o.has("st") && status == DownloadStore.ST_FAILED) "Incomplete — tap Retry" else "")
            DownloadedEntry(o.optString("k"), o.optInt("id"), o.optString("t"), o.optString("ep").ifBlank { null },
                o.optString("p").ifBlank { null }, o.optString("b").ifBlank { null }, o.optString("s"), o.optString("d"),
                o.optString("a"), o.optBoolean("tv"), o.optString("q", "HD"), o.optBoolean("df"),
                lp, o.optLong("fb", 0L), subs, o.optLong("ts", 0L),
                status, errMsg, o.optString("hj", ""), auds,
                o.optString("pid", ""), o.optString("pn", ""), o.optInt("ah", 0))
        }
    }.getOrDefault(emptyList())
}

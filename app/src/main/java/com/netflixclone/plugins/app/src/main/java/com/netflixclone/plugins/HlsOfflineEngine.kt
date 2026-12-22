package com.netflixclone.plugins

import android.content.Context
import android.media.MediaMetadataRetriever
import com.lagradost.cloudstream3.SubtitleFile
import kotlinx.coroutines.*
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.URL
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

private data class HlsTrack(
    val type: String, val groupId: String, val name: String,
    val lang: String, val isDefault: Boolean, val url: String
)

internal data class HlsDownloadResult(
    val totalBytes: Long,
    val width: Int = 0,
    val height: Int = 0,
    val audioLabels: List<String> = emptyList(),
    val subLabels: List<String> = emptyList()
)

internal object HlsOfflineEngine {
    private const val UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
    private val RES_RX = Regex("RESOLUTION=(\\d+)x(\\d+)", RegexOption.IGNORE_CASE)
    private val BW_RX = Regex("BANDWIDTH=(\\d+)", RegexOption.IGNORE_CASE)
    private val SEQ_RX = Regex("#EXT-X-MEDIA-SEQUENCE:(\\d+)", RegexOption.IGNORE_CASE)
    private val IV_RX = Regex("IV=0x([0-9a-fA-F]+)", RegexOption.IGNORE_CASE)

    fun buildClient(ctx: Context, interceptor: Interceptor?): OkHttpClient {
        val base = CloudStreamNetwork.getClient(ctx)
        return if (interceptor != null) base.newBuilder().addInterceptor(interceptor).build() else base
    }

    fun extractVideoSize(file: File): Pair<Int, Int> {
        if (!file.exists() || file.length() <= 0L) return 0 to 0
        val mmr = MediaMetadataRetriever()
        return try {
            mmr.setDataSource(file.absolutePath)
            val w = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            val h = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            val rot = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            if (rot == 90 || rot == 270) h to w else w to h
        } catch (_: Throwable) { 0 to 0 }
        finally { runCatching { mmr.release() } }
    }

    suspend fun downloadExternalSubs(
        ctx: Context, subs: List<SubtitleFile>, dir: File, headers: Map<String, String>,
        salt: Int, interceptor: Interceptor? = null
    ): List<String> {
        val client = buildClient(ctx, interceptor)
        val picked = subs.filter { it.url.startsWith("http", true) }.sortedBy { s ->
            when { s.lang.contains("en", true) -> 0; s.lang.contains("hi", true) -> 1; else -> 2 }
        }.distinctBy { it.lang.lowercase() }.take(3)
        return picked.mapIndexedNotNull { idx, sub ->
            currentCoroutineContext().ensureActive()
            runCatching {
                val bytes = fetchBytes(client, sub.url, headers)
                val ext = if (sub.url.contains(".srt", true)) "srt" else "vtt"
                val f = File(dir, "ext_sub_${salt}_$idx.$ext").apply { writeBytes(bytes) }
                "${sub.lang.ifBlank { "Subtitle ${idx + 1}" }}|${f.absolutePath}"
            }.getOrNull()
        }
    }

    suspend fun downloadDirect(
        ctx: Context, url: String, headers: Map<String, String>, outFile: File,
        interceptor: Interceptor? = null, onProg: suspend (Int, Long, Long) -> Unit
    ): HlsDownloadResult {
        val client = buildClient(ctx, interceptor)
        val partFile = File(outFile.parentFile, "${outFile.name}.part")
        runCatching { partFile.delete() }
        try {
            val written = client.newCall(buildReq(url, headers)).execute().use { resp ->
                if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
                val body = resp.body ?: throw IllegalStateException("Empty body")
                val total = body.contentLength()
                var count = 0L; var lastUp = 0L
                body.byteStream().use { inp ->
                    BufferedOutputStream(FileOutputStream(partFile), 65536).use { out ->
                        val buf = ByteArray(32768)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val n = inp.read(buf); if (n <= 0) break
                            out.write(buf, 0, n); count += n
                            val now = System.currentTimeMillis()
                            if (now - lastUp > 350L) {
                                lastUp = now
                                val pct = if (total > 0L) ((count * 100L) / total).toInt().coerceIn(1, 99) else 50
                                onProg(pct, count, total)
                            }
                        }
                    }
                }
                if (count <= 0L) throw IllegalStateException("Empty file")
                if (total > 0L && count < total) throw IllegalStateException("Incomplete (${count}/${total}B)")
                count
            }
            if (outFile.exists()) outFile.delete()
            if (!partFile.renameTo(outFile)) { partFile.copyTo(outFile, overwrite = true); partFile.delete() }
            val (w, h) = extractVideoSize(outFile)
            return HlsDownloadResult(written, w, h)
        } catch (t: Throwable) {
            runCatching { partFile.delete() }
            throw t
        }
    }

    suspend fun downloadHlsPackage(
        ctx: Context, masterUrl: String, headers: Map<String, String>, dir: File,
        interceptor: Interceptor? = null, onProg: suspend (Int, Long, String) -> Unit
    ): HlsDownloadResult {
        val client = buildClient(ctx, interceptor)
        val masterText = fetchBytes(client, masterUrl, headers).decodeToString()
        val masterBase = URL(masterUrl)
        val totalBytes = AtomicLong(0L)

        if (!masterText.contains("#EXT-X-STREAM-INF")) {
            val bytes = downloadPlaylist(client, masterUrl, masterText, headers, dir, "v", false, totalBytes) { p ->
                onProg(p, totalBytes.get(), "Downloading $p%")
            }
            writeAtomic(File(dir, "master.m3u8"), "#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-STREAM-INF:BANDWIDTH=2000000\nv.m3u8\n")
            val seg = dir.listFiles()?.firstOrNull { it.name.startsWith("v_") && (it.name.endsWith(".ts") || it.name.endsWith(".mp4")) }
            val (w, h) = if (seg != null) extractVideoSize(seg) else (0 to 0)
            return HlsDownloadResult(bytes, w, h)
        }

        val lines = masterText.lines()
        val allAudios = mutableListOf<HlsTrack>(); val allSubs = mutableListOf<HlsTrack>()
        var bestH = -1; var bestW = 0; var bestBw = -1L
        var bestVidUrl = masterUrl; var bestInf = "#EXT-X-STREAM-INF:BANDWIDTH=2000000"
        var bestAudioGrp: String? = null; var bestSubGrp: String? = null

        for (i in lines.indices) {
            val l = lines[i].trim()
            if (l.startsWith("#EXT-X-MEDIA:")) {
                val type = attr(l, "TYPE") ?: continue
                val uri = attr(l, "URI") ?: continue
                val tr = HlsTrack(type, attr(l, "GROUP-ID").orEmpty(), attr(l, "NAME") ?: type, attr(l, "LANGUAGE") ?: "und", l.contains("DEFAULT=YES", true), URL(masterBase, uri).toString())
                if (type.equals("AUDIO", true)) allAudios.add(tr) else if (type.equals("SUBTITLES", true)) allSubs.add(tr)
            } else if (l.startsWith("#EXT-X-STREAM-INF:")) {
                val rm = RES_RX.find(l)
                val w = rm?.groupValues?.get(1)?.toIntOrNull() ?: 0
                val h = rm?.groupValues?.get(2)?.toIntOrNull() ?: 0
                val bw = BW_RX.find(l)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
                val next = lines.drop(i + 1).firstOrNull { it.isNotBlank() && !it.startsWith("#") }?.trim()
                if (next != null && (h > bestH || (h == bestH && bw >= bestBw))) {
                    bestH = h; bestW = w; bestBw = bw; bestInf = l
                    bestVidUrl = URL(masterBase, next).toString()
                    bestAudioGrp = attr(l, "AUDIO"); bestSubGrp = attr(l, "SUBTITLES")
                }
            }
        }

        val audios = pickTracks(if (!bestAudioGrp.isNullOrBlank()) allAudios.filter { it.groupId == bestAudioGrp }.ifEmpty { allAudios } else allAudios, 2)
        val subs = pickTracks(if (!bestSubGrp.isNullOrBlank()) allSubs.filter { it.groupId == bestSubGrp }.ifEmpty { allSubs } else allSubs, 3)

        val vidText = fetchBytes(client, bestVidUrl, headers).decodeToString()
        downloadPlaylist(client, bestVidUrl, vidText, headers, dir, "v", false, totalBytes) { p ->
            val ov = (p * 72 / 100).coerceIn(1, 72); onProg(ov, totalBytes.get(), "Video $ov%")
        }

        val savedAudios = mutableListOf<Pair<HlsTrack, String>>()
        audios.forEachIndexed { idx, tr ->
            currentCoroutineContext().ensureActive()
            runCatching {
                val t = fetchBytes(client, tr.url, headers).decodeToString(); val pref = "a$idx"
                downloadPlaylist(client, tr.url, t, headers, dir, pref, false, totalBytes) { p ->
                    val ov = 72 + ((idx * 100 + p) * 22 / (audios.size * 100).coerceAtLeast(1))
                    onProg(ov.coerceIn(72, 94), totalBytes.get(), "Audio $ov%")
                }
                savedAudios.add(tr to "$pref.m3u8")
            }
        }

        val savedSubs = mutableListOf<Pair<HlsTrack, String>>()
        subs.forEachIndexed { idx, tr ->
            currentCoroutineContext().ensureActive()
            runCatching {
                onProg((95 + idx).coerceAtMost(99), totalBytes.get(), "Subtitles...")
                val t = fetchBytes(client, tr.url, headers).decodeToString(); val pref = "s$idx"
                if (t.contains("#EXTINF")) downloadPlaylist(client, tr.url, t, headers, dir, pref, true, totalBytes) {}
                else {
                    File(dir, "$pref.vtt").writeText(t)
                    writeAtomic(File(dir, "$pref.m3u8"), "#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-TARGETDURATION:99999\n#EXT-X-PLAYLIST-TYPE:VOD\n#EXTINF:99999.0,\n$pref.vtt\n#EXT-X-ENDLIST\n")
                }
                savedSubs.add(tr to "$pref.m3u8")
            }
        }

        val sb = StringBuilder("#EXTM3U\n#EXT-X-VERSION:3\n")
        savedAudios.forEachIndexed { i, (tr, uri) -> sb.append("#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID=\"aud\",NAME=\"${cleanAttr(tr.name)}\",LANGUAGE=\"${cleanAttr(tr.lang)}\",DEFAULT=${if (i == 0) "YES" else "NO"},AUTOSELECT=YES,URI=\"$uri\"\n") }
        savedSubs.forEachIndexed { i, (tr, uri) -> sb.append("#EXT-X-MEDIA:TYPE=SUBTITLES,GROUP-ID=\"sub\",NAME=\"${cleanAttr(tr.name)}\",LANGUAGE=\"${cleanAttr(tr.lang)}\",DEFAULT=${if (i == 0) "YES" else "NO"},AUTOSELECT=YES,URI=\"$uri\"\n") }
        sb.append(bestInf.replace(Regex(",?AUDIO=\"[^\"]*\""), "").replace(Regex(",?SUBTITLES=\"[^\"]*\""), ""))
        if (savedAudios.isNotEmpty()) sb.append(",AUDIO=\"aud\"")
        if (savedSubs.isNotEmpty()) sb.append(",SUBTITLES=\"sub\"")
        sb.append("\nv.m3u8\n")
        writeAtomic(File(dir, "master.m3u8"), sb.toString())

        var finalW = bestW; var finalH = bestH.coerceAtLeast(0)
        if (finalH <= 0) dir.listFiles()?.firstOrNull { it.name.startsWith("v_") && it.name.endsWith(".ts") }?.let { seg ->
            val (pw, ph) = extractVideoSize(seg); if (ph > 0) { finalW = pw; finalH = ph }
        }
        return HlsDownloadResult(totalBytes.get(), finalW, finalH, savedAudios.map { cleanAttr(it.first.name) }.distinct(), savedSubs.map { cleanAttr(it.first.name) }.distinct())
    }

    private suspend fun downloadPlaylist(
        client: OkHttpClient, plUrl: String, text: String, headers: Map<String, String>,
        dir: File, prefix: String, isSub: Boolean, totalBytes: AtomicLong, onPct: suspend (Int) -> Unit
    ): Long {
        val base = URL(plUrl)
        val mediaSeq = SEQ_RX.find(text)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        var aesKey: ByteArray? = null; var aesIv: ByteArray? = null
        var isFmp4 = false; var seqIdx = 0
        val jobs = mutableListOf<Triple<String, String, Pair<ByteArray?, ByteArray?>>>()
        val outLines = mutableListOf<String>()

        for (raw in text.lines()) {
            val l = raw.trim(); if (l.isEmpty()) continue
            when {
                l.startsWith("#EXT-X-KEY") && l.contains("AES-128", true) -> {
                    attr(l, "URI")?.let { u -> aesKey = fetchBytes(client, URL(base, u).toString(), headers) }
                    IV_RX.find(l)?.groupValues?.get(1)?.let { aesIv = hexToIv(it) }
                }
                l.startsWith("#EXT-X-KEY") -> Unit
                l.startsWith("#EXT-X-MAP") -> {
                    isFmp4 = true
                    attr(l, "URI")?.let { u ->
                        val initName = "${prefix}_init.mp4"
                        val b = fetchBytes(client, URL(base, u).toString(), headers)
                        File(dir, initName).writeBytes(b); totalBytes.addAndGet(b.size.toLong())
                        outLines.add("#EXT-X-MAP:URI=\"$initName\"")
                    }
                }
                l.startsWith("#") -> outLines.add(l)
                else -> {
                    val abs = URL(base, l).toString()
                    val ext = when { isSub -> "vtt"; isFmp4 -> "m4s"; abs.substringBefore('?').endsWith(".aac", true) -> "aac"; else -> "ts" }
                    val localName = "${prefix}_${seqIdx}.$ext"
                    jobs.add(Triple(abs, localName, aesKey to (aesIv ?: seqIv(mediaSeq + seqIdx))))
                    outLines.add(localName); seqIdx++
                }
            }
        }
        if (jobs.isEmpty()) throw IllegalStateException("Empty HLS playlist")
        if (outLines.none { it.startsWith("#EXT-X-ENDLIST") }) outLines.add("#EXT-X-ENDLIST")

        val done = AtomicInteger(0); val total = jobs.size.coerceAtLeast(1)
        for (batch in jobs.chunked(4)) {
            currentCoroutineContext().ensureActive()
            coroutineScope {
                batch.map { (remote, localName, crypto) -> async {
                    val raw = fetchBytes(client, remote, headers)
                    val finalBytes = if (crypto.first != null) decryptAes(raw, crypto.first!!, crypto.second!!) else raw
                    File(dir, localName).writeBytes(finalBytes)
                    totalBytes.addAndGet(finalBytes.size.toLong()); done.incrementAndGet()
                } }.awaitAll()
            }
            onPct(((done.get() * 100) / total).coerceIn(1, 99))
        }
        writeAtomic(File(dir, "$prefix.m3u8"), outLines.joinToString("\n") + "\n")
        return totalBytes.get()
    }

    private fun writeAtomic(target: File, content: String) {
        val tmp = File(target.parentFile, "${target.name}.tmp")
        tmp.writeText(content)
        if (target.exists()) target.delete()
        if (!tmp.renameTo(target)) { tmp.copyTo(target, overwrite = true); tmp.delete() }
    }

    private fun pickTracks(list: List<HlsTrack>, max: Int): List<HlsTrack> =
        list.distinctBy { it.url }.sortedBy { t ->
            when { t.isDefault -> 0; t.lang.startsWith("en", true) || t.name.contains("eng", true) -> 1; t.lang.startsWith("hi", true) || t.name.contains("hin", true) -> 2; else -> 3 }
        }.take(max)

    private fun attr(line: String, key: String): String? =
        Regex("$key=\"([^\"]+)\"").find(line)?.groupValues?.get(1) ?: Regex("$key=([^,\\s]+)").find(line)?.groupValues?.get(1)

    private fun cleanAttr(s: String) = s.replace("\"", "").replace(",", " ").trim().ifBlank { "Track" }

    private fun buildReq(url: String, headers: Map<String, String>): Request = Request.Builder().url(url).apply {
        val ua = headers.entries.firstOrNull { it.key.equals("User-Agent", true) }?.value ?: UA
        header("User-Agent", ua)
        headers.forEach { (k, v) -> if (k.isNotBlank() && v.isNotBlank() && !k.equals("Host", true) && !k.equals("User-Agent", true)) header(k, v) }
    }.build()

    private suspend fun fetchBytes(client: OkHttpClient, url: String, headers: Map<String, String>): ByteArray {
        var lastErr: Throwable? = null
        repeat(3) { attempt ->
            currentCoroutineContext().ensureActive()
            try {
                client.newCall(buildReq(url, headers)).execute().use { r ->
                    if (!r.isSuccessful) throw IllegalStateException("HTTP ${r.code}")
                    return r.body?.bytes() ?: throw IllegalStateException("Empty body")
                }
            } catch (ce: CancellationException) { throw ce }
            catch (t: Throwable) { lastErr = t; if (attempt < 2) delay(350L) }
        }
        throw lastErr ?: IllegalStateException("Network failed")
    }

    private fun decryptAes(data: ByteArray, key: ByteArray, iv: ByteArray): ByteArray =
        Cipher.getInstance("AES/CBC/PKCS5Padding").apply { init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv)) }.doFinal(data)

    private fun seqIv(seq: Int) = ByteArray(16).apply { this[12] = (seq shr 24).toByte(); this[13] = (seq shr 16).toByte(); this[14] = (seq shr 8).toByte(); this[15] = seq.toByte() }
    private fun hexToIv(hex: String) = ByteArray(16).also { out -> val p = hex.padStart(32, '0').takeLast(32); for (i in 0 until 16) out[i] = p.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
}

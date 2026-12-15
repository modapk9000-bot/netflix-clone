package com.netflixclone.plugins

import android.content.Context
import com.lagradost.cloudstream3.SubtitleFile
import kotlinx.coroutines.*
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

private data class HlsTrack(val type: String, val name: String, val lang: String, val isDefault: Boolean, val url: String)

internal object HlsOfflineEngine {
    private const val UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

    fun downloadExternalSubs(ctx: Context, subs: List<SubtitleFile>, dir: File, headers: Map<String, String>, salt: Int): List<String> {
        val picked = subs.filter { it.url.startsWith("http", true) }.sortedBy { s ->
            when { s.lang.contains("en", true) -> 0; s.lang.contains("hi", true) -> 1; else -> 2 }
        }.distinctBy { it.lang.lowercase() }.take(3)
        return picked.mapIndexedNotNull { idx, sub ->
            runCatching {
                val bytes = fetchBytes(ctx, sub.url, headers)
                val ext = if (sub.url.contains(".srt", true)) "srt" else "vtt"
                val f = File(dir, "ext_sub_${salt}_$idx.$ext").apply { writeBytes(bytes) }
                "${sub.lang.ifBlank { "Subtitle ${idx + 1}" }}|${f.absolutePath}"
            }.getOrNull()
        }
    }

    suspend fun downloadDirect(ctx: Context, url: String, headers: Map<String, String>, outFile: File, onProg: suspend (Int, Long) -> Unit): Long {
        CloudStreamNetwork.getClient(ctx).newCall(buildReq(url, headers)).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
            val body = resp.body ?: throw IllegalStateException("Empty body")
            val total = body.contentLength()
            var written = 0L; var lastUp = 0L
            body.byteStream().use { inp ->
                BufferedOutputStream(FileOutputStream(outFile), 65536).use { out ->
                    val buf = ByteArray(32768)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = inp.read(buf); if (n <= 0) break
                        out.write(buf, 0, n); written += n
                        val now = System.currentTimeMillis()
                        if (now - lastUp > 400L) {
                            lastUp = now
                            onProg(if (total > 0L) ((written * 100L) / total).toInt().coerceIn(1, 99) else 50, written)
                        }
                    }
                }
            }
            return written
        }
    }

    suspend fun downloadHlsPackage(ctx: Context, masterUrl: String, headers: Map<String, String>, dir: File, onProg: suspend (Int, Long, String) -> Unit): Long {
        val masterText = fetchBytes(ctx, masterUrl, headers).decodeToString()
        val masterBase = URL(masterUrl)
        val totalBytes = AtomicLong(0L)

        if (!masterText.contains("#EXT-X-STREAM-INF")) {
            val bytes = downloadPlaylist(ctx, masterUrl, masterText, headers, dir, "v", false, totalBytes) { p ->
                onProg(p, totalBytes.get(), "Downloading $p%")
            }
            File(dir, "master.m3u8").writeText("#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-STREAM-INF:BANDWIDTH=2000000\nv.m3u8\n")
            return bytes
        }

        val lines = masterText.lines()
        val allAudios = mutableListOf<HlsTrack>(); val allSubs = mutableListOf<HlsTrack>()
        var bestBw = -1L; var bestVidUrl = masterUrl; var bestInf = "#EXT-X-STREAM-INF:BANDWIDTH=2000000"

        for (i in lines.indices) {
            val l = lines[i].trim()
            if (l.startsWith("#EXT-X-MEDIA:")) {
                val type = attr(l, "TYPE") ?: continue
                val uri = attr(l, "URI") ?: continue
                val absUrl = URL(masterBase, uri).toString()
                val tr = HlsTrack(type, attr(l, "NAME") ?: type, attr(l, "LANGUAGE") ?: "und", l.contains("DEFAULT=YES", true), absUrl)
                if (type.equals("AUDIO", true)) allAudios.add(tr)
                else if (type.equals("SUBTITLES", true)) allSubs.add(tr)
            } else if (l.startsWith("#EXT-X-STREAM-INF:")) {
                val bw = Regex("BANDWIDTH=(\\d+)").find(l)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
                val next = lines.drop(i + 1).firstOrNull { it.isNotBlank() && !it.startsWith("#") }?.trim()
                if (next != null && bw >= bestBw) { bestBw = bw; bestVidUrl = URL(masterBase, next).toString(); bestInf = l }
            }
        }

        val audios = pickTracks(allAudios, 2)
        val subs = pickTracks(allSubs, 3)

        val vidText = fetchBytes(ctx, bestVidUrl, headers).decodeToString()
        downloadPlaylist(ctx, bestVidUrl, vidText, headers, dir, "v", false, totalBytes) { p ->
            val ov = (p * 72 / 100).coerceIn(1, 72)
            onProg(ov, totalBytes.get(), "Video $ov%")
        }

        val savedAudios = mutableListOf<Pair<HlsTrack, String>>()
        audios.forEachIndexed { idx, tr ->
            runCatching {
                val t = fetchBytes(ctx, tr.url, headers).decodeToString()
                val pref = "a$idx"
                downloadPlaylist(ctx, tr.url, t, headers, dir, pref, false, totalBytes) { p ->
                    val ov = 72 + ((idx * 100 + p) * 22 / (audios.size * 100).coerceAtLeast(1))
                    onProg(ov.coerceIn(72, 94), totalBytes.get(), "Audio $ov%")
                }
                savedAudios.add(tr to "$pref.m3u8")
            }
        }

        val savedSubs = mutableListOf<Pair<HlsTrack, String>>()
        subs.forEachIndexed { idx, tr ->
            runCatching {
                onProg((95 + idx).coerceAtMost(99), totalBytes.get(), "Subtitles...")
                val t = fetchBytes(ctx, tr.url, headers).decodeToString()
                val pref = "s$idx"
                if (t.contains("#EXTINF")) {
                    downloadPlaylist(ctx, tr.url, t, headers, dir, pref, true, totalBytes) {}
                    savedSubs.add(tr to "$pref.m3u8")
                } else {
                    File(dir, "$pref.vtt").writeText(t)
                    File(dir, "$pref.m3u8").writeText("#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-TARGETDURATION:99999\n#EXT-X-PLAYLIST-TYPE:VOD\n#EXTINF:99999.0,\n$pref.vtt\n#EXT-X-ENDLIST\n")
                    savedSubs.add(tr to "$pref.m3u8")
                }
            }
        }

        val sb = StringBuilder("#EXTM3U\n#EXT-X-VERSION:3\n")
        savedAudios.forEachIndexed { i, (tr, uri) ->
            sb.append("#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID=\"aud\",NAME=\"${cleanAttr(tr.name)}\",LANGUAGE=\"${cleanAttr(tr.lang)}\",DEFAULT=${if (i == 0) "YES" else "NO"},AUTOSELECT=YES,URI=\"$uri\"\n")
        }
        savedSubs.forEachIndexed { i, (tr, uri) ->
            sb.append("#EXT-X-MEDIA:TYPE=SUBTITLES,GROUP-ID=\"sub\",NAME=\"${cleanAttr(tr.name)}\",LANGUAGE=\"${cleanAttr(tr.lang)}\",DEFAULT=${if (i == 0) "YES" else "NO"},AUTOSELECT=YES,URI=\"$uri\"\n")
        }
        val cleanInf = bestInf.replace(Regex(",?AUDIO=\"[^\"]*\""), "").replace(Regex(",?SUBTITLES=\"[^\"]*\""), "")
        sb.append(cleanInf)
        if (savedAudios.isNotEmpty()) sb.append(",AUDIO=\"aud\"")
        if (savedSubs.isNotEmpty()) sb.append(",SUBTITLES=\"sub\"")
        sb.append("\nv.m3u8\n")
        File(dir, "master.m3u8").writeText(sb.toString())
        return totalBytes.get()
    }

    private suspend fun downloadPlaylist(
        ctx: Context, plUrl: String, text: String, headers: Map<String, String>,
        dir: File, prefix: String, isSub: Boolean, totalBytes: AtomicLong, onPct: suspend (Int) -> Unit
    ): Long {
        val base = URL(plUrl)
        var aesKey: ByteArray? = null; var aesIv: ByteArray? = null
        var isFmp4 = false; var seqIdx = 0
        val jobs = mutableListOf<Triple<String, String, Pair<ByteArray?, ByteArray?>>>()
        val outLines = mutableListOf<String>()

        for (raw in text.lines()) {
            val l = raw.trim(); if (l.isEmpty()) continue
            when {
                l.startsWith("#EXT-X-KEY") && l.contains("AES-128", true) -> {
                    attr(l, "URI")?.let { u -> aesKey = fetchBytes(ctx, URL(base, u).toString(), headers) }
                    Regex("IV=0x([0-9a-fA-F]+)").find(l)?.groupValues?.get(1)?.let { aesIv = hexToIv(it) }
                }
                l.startsWith("#EXT-X-KEY") -> Unit
                l.startsWith("#EXT-X-MAP") -> {
                    isFmp4 = true
                    attr(l, "URI")?.let { u ->
                        val initName = "${prefix}_init.mp4"
                        val b = fetchBytes(ctx, URL(base, u).toString(), headers)
                        File(dir, initName).writeBytes(b); totalBytes.addAndGet(b.size.toLong())
                        outLines.add("#EXT-X-MAP:URI=\"$initName\"")
                    }
                }
                l.startsWith("#") -> outLines.add(l)
                else -> {
                    val abs = URL(base, l).toString()
                    val ext = when { isSub -> "vtt"; isFmp4 -> "m4s"; abs.substringBefore('?').endsWith(".aac", true) -> "aac"; else -> "ts" }
                    val localName = "${prefix}_${seqIdx}.$ext"
                    jobs.add(Triple(abs, localName, aesKey to (aesIv ?: seqIv(seqIdx))))
                    outLines.add(localName); seqIdx++
                }
            }
        }
        if (outLines.none { it.startsWith("#EXT-X-ENDLIST") }) outLines.add("#EXT-X-ENDLIST")

        val done = AtomicInteger(0); val total = jobs.size.coerceAtLeast(1)
        for (batch in jobs.chunked(4)) {
            currentCoroutineContext().ensureActive()
            coroutineScope {
                batch.map { (remote, localName, crypto) -> async {
                    val raw = fetchBytes(ctx, remote, headers)
                    val finalBytes = if (crypto.first != null) decryptAes(raw, crypto.first!!, crypto.second!!) else raw
                    File(dir, localName).writeBytes(finalBytes)
                    totalBytes.addAndGet(finalBytes.size.toLong())
                    done.incrementAndGet()
                } }.awaitAll()
            }
            onPct(((done.get() * 100) / total).coerceIn(1, 99))
        }
        File(dir, "$prefix.m3u8").writeText(outLines.joinToString("\n") + "\n")
        return totalBytes.get()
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

    private fun fetchBytes(ctx: Context, url: String, headers: Map<String, String>): ByteArray {
        val client = CloudStreamNetwork.getClient(ctx); var lastErr: Throwable? = null
        repeat(3) { attempt ->
            try {
                client.newCall(buildReq(url, headers)).execute().use { r ->
                    if (!r.isSuccessful) throw IllegalStateException("HTTP ${r.code}")
                    return r.body?.bytes() ?: throw IllegalStateException("Empty body")
                }
            } catch (t: Throwable) { lastErr = t; if (attempt < 2) Thread.sleep(350L) }
        }
        throw lastErr ?: IllegalStateException("Network failed")
    }

    private fun decryptAes(data: ByteArray, key: ByteArray, iv: ByteArray): ByteArray =
        Cipher.getInstance("AES/CBC/PKCS5Padding").apply { init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv)) }.doFinal(data)

    private fun seqIv(seq: Int) = ByteArray(16).apply { this[12] = (seq shr 24).toByte(); this[13] = (seq shr 16).toByte(); this[14] = (seq shr 8).toByte(); this[15] = seq.toByte() }
    private fun hexToIv(hex: String) = ByteArray(16).also { out -> val p = hex.padStart(32, '0').takeLast(32); for (i in 0 until 16) out[i] = p.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
}

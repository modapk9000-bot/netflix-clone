package com.lagradost.cloudstream3.utils

import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.lagradost.cloudstream3.CommonActivity
import com.lagradost.cloudstream3.app
import com.lagradost.cloudstream3.mvvm.logError
import com.netflixclone.plugins.PluginRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.regex.Pattern

const val USER_AGENT =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

fun String.encodeUri(): String = try { URLEncoder.encode(this, "UTF-8") } catch (_: Throwable) { this }
fun String.decodeUri(): String = try { URLDecoder.decode(this, "UTF-8") } catch (_: Throwable) { this }

object Coroutines {
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private fun reportPluginFailure(t: Throwable) {
        logError(t)
        val root = t.cause ?: t
        if (t is LinkageError || root is LinkageError) {
            val msg = "${root.javaClass.simpleName}: ${root.message}"
            PluginRepository.lastPluginError = msg
            CommonActivity.showToast("Plugin error: $msg", Toast.LENGTH_LONG)
        }
    }

    fun <T> T.ioSafe(work: suspend CoroutineScope.(T) -> Unit): Job {
        val value = this
        return ioScope.launch {
            try { work(value) } catch (t: Throwable) { reportPluginFailure(t) }
        }
    }

    fun <T> T.main(work: suspend (T) -> Unit): Job {
        val value = this
        return mainScope.launch {
            try { work(value) } catch (t: Throwable) { reportPluginFailure(t) }
        }
    }

    suspend fun <T, V> V.ioWorkSafe(work: suspend CoroutineScope.(V) -> T): T? {
        val value = this
        return withContext(Dispatchers.IO) {
            try { work(value) } catch (t: Throwable) { reportPluginFailure(t); null }
        }
    }

    suspend fun <T, V> V.ioWork(work: suspend CoroutineScope.(V) -> T): T {
        val value = this
        return withContext(Dispatchers.IO) { work(value) }
    }

    suspend fun <T, V> V.mainWork(work: suspend CoroutineScope.(V) -> T): T {
        val value = this
        return withContext(Dispatchers.Main) { work(value) }
    }

    fun ioSafe(work: suspend CoroutineScope.() -> Unit): Job =
        ioScope.launch { try { work() } catch (t: Throwable) { reportPluginFailure(t) } }

    fun main(work: suspend CoroutineScope.() -> Unit): Job =
        mainScope.launch { try { work() } catch (t: Throwable) { reportPluginFailure(t) } }

    fun runOnMainThread(work: () -> Unit) {
        val safeWork = { try { work() } catch (t: Throwable) { reportPluginFailure(t) } }
        if (Looper.myLooper() == Looper.getMainLooper()) safeWork()
        else Handler(Looper.getMainLooper()).post(safeWork)
    }
}

class M3u8Helper {
    companion object {
        @JvmStatic
        suspend fun generateM3u8(
            source: String,
            streamUrl: String,
            referer: String,
            quality: Int? = null,
            headers: Map<String, String> = emptyMap(),
            name: String = source
        ): List<ExtractorLink> {
            val resolvedHeaders = buildMap {
                putAll(headers)
                if (referer.isNotBlank() && !containsKey("Referer")) put("Referer", referer)
            }
            val fallback = listOf(
                ExtractorLink(source, name, streamUrl, referer, quality ?: Qualities.Unknown.value, true, headers = resolvedHeaders)
            )
            return try {
                val text = app.get(streamUrl, headers = resolvedHeaders, referer = referer).text
                if (!text.contains("#EXT-X-STREAM-INF")) return fallback

                val links = mutableListOf<ExtractorLink>()
                val lines = text.lines()
                val baseUrl = streamUrl.substringBeforeLast('/') + "/"
                for (i in lines.indices) {
                    val line = lines[i].trim()
                    if (line.startsWith("#EXT-X-STREAM-INF")) {
                        val height = Regex("RESOLUTION=\\d+x(\\d+)").find(line)?.groupValues?.getOrNull(1)?.toIntOrNull()
                            ?: quality ?: Qualities.Unknown.value
                        val nextUrl = lines.getOrNull(i + 1)?.trim().orEmpty()
                        if (nextUrl.isNotBlank() && !nextUrl.startsWith("#")) {
                            val fullUrl = when {
                                nextUrl.startsWith("http") -> nextUrl
                                nextUrl.startsWith("/") -> Regex("^(https?://[^/]+)").find(streamUrl)?.value.orEmpty() + nextUrl
                                else -> "$baseUrl$nextUrl"
                            }
                            links.add(
                                ExtractorLink(source, if (height > 0) "$name (${height}p)" else name, fullUrl, referer, height, true, headers = resolvedHeaders)
                            )
                        }
                    }
                }
                links.ifEmpty { fallback }
            } catch (_: Throwable) { fallback }
        }
    }
}

class JsUnpacker(private val packedJS: String?) {
    fun detect(): Boolean {
        val js = packedJS?.replace(" ", "") ?: return false
        return Pattern.compile("eval\\(function\\(p,a,c,k,e,[rd]").matcher(js).find()
    }

    fun unpack(): String? {
        val js = packedJS ?: return null
        return try {
            val m = Pattern.compile("\\}\\s*\\('(.*)',\\s*(.*?),\\s*(\\d+),\\s*'(.*?)'\\.split\\('\\|'\\)", Pattern.DOTALL).matcher(js)
            if (!m.find()) return null
            val payload = m.group(1) ?: return null
            val radixStr = m.group(2)?.trim() ?: "36"
            val radix = if (radixStr.contains("[]")) 36 else radixStr.toIntOrNull() ?: 36
            val count = m.group(3)?.toIntOrNull() ?: return null
            val symtab = m.group(4)?.split("|") ?: return null
            if (symtab.size != count) return null
            val unbase = Unbaser(radix)
            val wordMatcher = Pattern.compile("\\b\\w+\\b").matcher(payload)
            val sb = StringBuffer()
            while (wordMatcher.find()) {
                val word = wordMatcher.group(0) ?: ""
                val idx = unbase.unbase(word)
                val rep = if (idx in symtab.indices && symtab[idx].isNotEmpty()) symtab[idx] else word
                wordMatcher.appendReplacement(sb, rep.replace("$", "\\$"))
            }
            wordMatcher.appendTail(sb)
            sb.toString()
        } catch (_: Throwable) { null }
    }

    private class Unbaser(private val base: Int) {
        private val alphabet = "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ"
        fun unbase(value: String): Int {
            if (base in 2..36) return value.toIntOrNull(base) ?: 0
            var result = 0
            for (ch in value) { val pos = alphabet.indexOf(ch); if (pos >= 0) result = result * base + pos }
            return result
        }
    }
}

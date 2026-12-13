package com.lagradost.cloudstream3.utils

import android.os.Handler
import android.os.Looper
import com.lagradost.cloudstream3.app
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.regex.Pattern

const val USER_AGENT =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

fun String.encodeUri(): String = try {
    URLEncoder.encode(this, "UTF-8")
} catch (_: Throwable) {
    this
}

fun String.decodeUri(): String = try {
    URLDecoder.decode(this, "UTF-8")
} catch (_: Throwable) {
    this
}

object Coroutines {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun ioSafe(work: suspend CoroutineScope.() -> Unit): Job {
        return scope.launch {
            try {
                work()
            } catch (_: Throwable) {
            }
        }
    }

    fun main(work: suspend CoroutineScope.() -> Unit): Job {
        return CoroutineScope(SupervisorJob() + Dispatchers.Main).launch {
            try {
                work()
            } catch (_: Throwable) {
            }
        }
    }

    fun runOnMainThread(work: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            work()
        } else {
            Handler(Looper.getMainLooper()).post(work)
        }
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
                if (referer.isNotBlank() && !containsKey("Referer")) {
                    put("Referer", referer)
                }
            }

            return try {
                val resp = app.get(streamUrl, headers = resolvedHeaders, referer = referer)
                val text = resp.text
                if (!text.contains("#EXT-X-STREAM-INF")) {
                    return listOf(
                        ExtractorLink(
                            source = source,
                            name = name,
                            url = streamUrl,
                            referer = referer,
                            quality = quality ?: Qualities.Unknown.value,
                            isM3u8 = true,
                            headers = resolvedHeaders
                        )
                    )
                }

                val links = mutableListOf<ExtractorLink>()
                val lines = text.lines()
                val baseUrl = streamUrl.substringBeforeLast('/') + "/"

                for (i in lines.indices) {
                    val line = lines[i].trim()
                    if (line.startsWith("#EXT-X-STREAM-INF")) {
                        val resMatch = Regex("RESOLUTION=\\d+x(\\d+)").find(line)
                        val height = resMatch?.groupValues?.getOrNull(1)?.toIntOrNull()
                            ?: quality
                            ?: Qualities.Unknown.value
                        val nextUrl = lines.getOrNull(i + 1)?.trim().orEmpty()
                        if (nextUrl.isNotBlank() && !nextUrl.startsWith("#")) {
                            val fullUrl = when {
                                nextUrl.startsWith("http") -> nextUrl
                                nextUrl.startsWith("/") -> {
                                    val origin = Regex("^(https?://[^/]+)").find(streamUrl)?.value.orEmpty()
                                    "$origin$nextUrl"
                                }
                                else -> "$baseUrl$nextUrl"
                            }
                            links.add(
                                ExtractorLink(
                                    source = source,
                                    name = if (height > 0) "$name (${height}p)" else name,
                                    url = fullUrl,
                                    referer = referer,
                                    quality = height,
                                    isM3u8 = true,
                                    headers = resolvedHeaders
                                )
                            )
                        }
                    }
                }

                links.ifEmpty {
                    listOf(
                        ExtractorLink(
                            source = source,
                            name = name,
                            url = streamUrl,
                            referer = referer,
                            quality = quality ?: Qualities.Unknown.value,
                            isM3u8 = true,
                            headers = resolvedHeaders
                        )
                    )
                }
            } catch (_: Throwable) {
                listOf(
                    ExtractorLink(
                        source = source,
                        name = name,
                        url = streamUrl,
                        referer = referer,
                        quality = quality ?: Qualities.Unknown.value,
                        isM3u8 = true,
                        headers = resolvedHeaders
                    )
                )
            }
        }
    }
}

class JsUnpacker(private val packedJS: String?) {
    fun detect(): Boolean {
        val js = packedJS?.replace(" ", "") ?: return false
        val p = Pattern.compile("eval\\(function\\(p,a,c,k,e,[rd]")
        return p.matcher(js).find()
    }

    fun unpack(): String? {
        val js = packedJS ?: return null
        return try {
            val p = Pattern.compile(
                "\\}\\s*\\('(.*)',\\s*(.*?),\\s*(\\d+),\\s*'(.*?)'\\.split\\('\\|'\\)",
                Pattern.DOTALL
            )
            val m = p.matcher(js)
            if (!m.find()) return null

            val payload = m.group(1) ?: return null
            val radixStr = m.group(2)?.trim() ?: "36"
            val radix = if (radixStr.contains("[]")) 36 else radixStr.toIntOrNull() ?: 36
            val count = m.group(3)?.toIntOrNull() ?: return null
            val symtab = m.group(4)?.split("|") ?: return null
            if (symtab.size != count) return null

            val unbase = Unbaser(radix)
            val wordPattern = Pattern.compile("\\b\\w+\\b")
            val wordMatcher = wordPattern.matcher(payload)
            val sb = StringBuffer()
            while (wordMatcher.find()) {
                val word = wordMatcher.group(0) ?: ""
                val idx = unbase.unbase(word)
                val replacement = if (idx in symtab.indices && symtab[idx].isNotEmpty()) {
                    symtab[idx]
                } else {
                    word
                }
                wordMatcher.appendReplacement(sb, replacement.replace("$", "\\$"))
            }
            wordMatcher.appendTail(sb)
            sb.toString()
        } catch (_: Throwable) {
            null
        }
    }

    private class Unbaser(private val base: Int) {
        private val alphabet = "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ"
        fun unbase(value: String): Int {
            if (base in 2..36) {
                return value.toIntOrNull(base) ?: 0
            }
            var result = 0
            for (ch in value) {
                val pos = alphabet.indexOf(ch)
                if (pos >= 0) {
                    result = result * base + pos
                }
            }
            return result
        }
    }
}

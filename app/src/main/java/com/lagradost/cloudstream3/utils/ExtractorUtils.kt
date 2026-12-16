@file:JvmName("ExtractorApiKt")

package com.lagradost.cloudstream3.utils

import com.fasterxml.jackson.databind.DeserializationFeature
import com.fasterxml.jackson.databind.json.JsonMapper
import com.fasterxml.jackson.module.kotlin.KotlinModule
import com.fasterxml.jackson.module.kotlin.readValue
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.json
import kotlinx.serialization.InternalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.serializer
import kotlinx.serialization.serializerOrNull
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.reflect.KClass

class Event<T> {
    private val observers = CopyOnWriteArrayList<(T) -> Unit>()

    operator fun plusAssign(observer: (T) -> Unit) {
        observers.add(observer)
    }

    operator fun minusAssign(observer: (T) -> Unit) {
        observers.remove(observer)
    }

    operator fun invoke(value: T) {
        for (observer in observers) {
            try {
                observer(value)
            } catch (_: Throwable) {
            }
        }
    }
}

fun getAndUnpack(string: String): String = JsUnpacker(string).unpack() ?: string

fun httpsify(url: String): String = if (url.startsWith("//")) "https:$url" else url

enum class Qualities(val value: Int) {
    Unknown(0), P144(144), P240(240), P360(360), P480(480),
    P720(720), P1080(1080), P1440(1440), P2160(2160)
}

enum class ExtractorLinkType {
    VIDEO, M3U8, DASH, TORRENT, MAGNET, INFER_TYPE
}

val INFER_TYPE = ExtractorLinkType.INFER_TYPE

open class ExtractorLink(
    val source: String,
    val name: String,
    val url: String,
    var referer: String = "",
    var quality: Int = Qualities.Unknown.value,
    var isM3u8: Boolean = false,
    var headers: Map<String, String> = emptyMap(),
    var extractorData: String? = null,
    var type: ExtractorLinkType = if (isM3u8 || url.contains(".m3u8", ignoreCase = true)) {
        ExtractorLinkType.M3U8
    } else {
        ExtractorLinkType.VIDEO
    }
) {
    constructor(
        source: String,
        name: String,
        url: String,
        referer: String,
        quality: Int,
        isM3u8: Boolean,
        headers: Map<String, String>,
        extractorData: String?
    ) : this(
        source = source, name = name, url = url, referer = referer,
        quality = quality, isM3u8 = isM3u8, headers = headers, extractorData = extractorData,
        type = if (isM3u8 || url.contains(".m3u8", ignoreCase = true)) ExtractorLinkType.M3U8 else ExtractorLinkType.VIDEO
    )

    constructor(
        source: String,
        name: String,
        url: String,
        referer: String,
        quality: Int,
        type: ExtractorLinkType,
        headers: Map<String, String> = emptyMap(),
        extractorData: String? = null
    ) : this(
        source = source, name = name, url = url, referer = referer, quality = quality,
        isM3u8 = type == ExtractorLinkType.M3U8 || url.contains(".m3u8", ignoreCase = true),
        headers = headers, extractorData = extractorData, type = type
    )
}

suspend fun newExtractorLink(
    source: String,
    name: String,
    url: String,
    type: ExtractorLinkType = INFER_TYPE,
    initializer: suspend ExtractorLink.() -> Unit = {}
): ExtractorLink {
    val isHls = type == ExtractorLinkType.M3U8 ||
        (type == INFER_TYPE && url.contains(".m3u8", ignoreCase = true))
    val link = ExtractorLink(
        source = source,
        name = name,
        url = url,
        isM3u8 = isHls,
        type = if (isHls) ExtractorLinkType.M3U8 else type
    )
    link.initializer()
    if (link.type == ExtractorLinkType.M3U8 || link.url.contains(".m3u8", ignoreCase = true)) {
        link.isM3u8 = true
    }
    return link
}

fun getQualityFromName(qualityString: String?): Int {
    if (qualityString.isNullOrBlank()) return Qualities.Unknown.value
    val q = qualityString.lowercase()
    return when {
        q.contains("2160") || q.contains("4k") || q.contains("uhd") -> Qualities.P2160.value
        q.contains("1440") || q.contains("2k") -> Qualities.P1440.value
        q.contains("1080") || q.contains("fhd") -> Qualities.P1080.value
        q.contains("720") || q.contains("hd") -> Qualities.P720.value
        q.contains("480") || q.contains("sd") -> Qualities.P480.value
        q.contains("360") -> Qualities.P360.value
        q.contains("240") -> Qualities.P240.value
        q.contains("144") -> Qualities.P144.value
        else -> Qualities.Unknown.value
    }
}

abstract class ExtractorApi {
    open val name: String = "Extractor"
    open val mainUrl: String = ""
    open val requiresReferer: Boolean = false

    open suspend fun getUrl(
        url: String,
        referer: String? = null,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ) {
        getUrl(url, referer)?.forEach(callback)
    }

    open suspend fun getUrl(url: String, referer: String? = null): List<ExtractorLink>? = null
}

object ExtractorRegistry {
    val extractors = CopyOnWriteArrayList<ExtractorApi>()

    fun register(extractor: ExtractorApi) {
        if (extractors.none { it.javaClass.name == extractor.javaClass.name }) {
            extractors.add(extractor)
        }
    }
}

suspend fun loadExtractor(
    url: String,
    subtitleCallback: (SubtitleFile) -> Unit,
    callback: (ExtractorLink) -> Unit
): Boolean = loadExtractor(url, null, subtitleCallback, callback)

suspend fun loadExtractor(
    url: String,
    referer: String? = null,
    subtitleCallback: (SubtitleFile) -> Unit,
    callback: (ExtractorLink) -> Unit
): Boolean {
    if (url.isBlank()) return false

    for (extractor in ExtractorRegistry.extractors) {
        if (extractor.mainUrl.isNotBlank() && url.startsWith(extractor.mainUrl, ignoreCase = true)) {
            try {
                extractor.getUrl(url, referer, subtitleCallback, callback)
                return true
            } catch (_: Throwable) {
            }
        }
    }

    if (url.contains(".m3u8", ignoreCase = true) || url.contains(".mp4", ignoreCase = true)) {
        callback(
            ExtractorLink(
                source = "Direct",
                name = "Direct Stream",
                url = url,
                referer = referer.orEmpty(),
                isM3u8 = url.contains(".m3u8", ignoreCase = true)
            )
        )
        return true
    }
    return false
}

object AppUtils {
    val mapper: JsonMapper = JsonMapper.builder()
        .addModule(KotlinModule.Builder().build())
        .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false)
        .build()

    @OptIn(InternalSerializationApi::class)
    fun <T : Any> parseJson(value: String, kClass: KClass<T>): T {
        val ser = kClass.serializerOrNull() ?: json.serializersModule.getContextual(kClass)
        if (ser != null) {
            runCatching { return json.decodeFromString(ser, value) }
        }
        return mapper.readValue(value, kClass.java)
    }

    inline fun <reified T> parseJson(value: String): T {
        val ser = runCatching { serializer<T>() }.getOrNull()
        if (ser != null) {
            runCatching { return json.decodeFromString(ser, value) }
        }
        return mapper.readValue(value)
    }

    inline fun <reified T> tryParseJson(value: String?): T? {
        if (value.isNullOrBlank()) return null
        return try {
            parseJson<T>(value)
        } catch (_: Throwable) {
            null
        }
    }

    fun toJson(obj: Any): String = if (obj is String) obj else toJsonLiteral(obj)

    @OptIn(InternalSerializationApi::class)
    fun toJsonLiteral(obj: Any): String {
        @Suppress("UNCHECKED_CAST")
        val ser = (obj::class.serializerOrNull() ?: json.serializersModule.getContextual(obj::class)) as? KSerializer<Any>
        if (ser != null) {
            runCatching { return json.encodeToString(ser, obj) }
        }
        return mapper.writeValueAsString(obj)
    }
}

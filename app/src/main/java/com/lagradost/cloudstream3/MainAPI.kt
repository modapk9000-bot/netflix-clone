package com.lagradost.cloudstream3

import android.util.Base64
import com.lagradost.cloudstream3.utils.AppUtils
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.loadExtractor as utilsLoadExtractor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.net.Proxy
import java.util.concurrent.TimeUnit

const val USER_AGENT =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

fun mainPageOf(vararg elements: Pair<String, String>): List<MainPageData> {
    return elements.map { MainPageData(name = it.second, data = it.first) }
}

fun mainPage(
    url: String,
    name: String,
    horizontalImages: Boolean = false
): MainPageData {
    return MainPageData(name = name, data = url, horizontalImages = horizontalImages)
}

fun getQualityFromString(string: String?): SearchQuality {
    val clean = string?.replace(" ", "")?.lowercase().orEmpty()
    return when {
        clean.contains("4k") || clean.contains("2160") || clean.contains("uhd") -> SearchQuality.UHD
        clean.contains("1080") || clean.contains("fhd") -> SearchQuality.Hd
        clean.contains("720") || clean.contains("hd") -> SearchQuality.Hd
        clean.contains("bluray") || clean.contains("bdrip") -> SearchQuality.BluRay
        clean.contains("webdl") || clean.contains("web-dl") -> SearchQuality.WebDl
        clean.contains("webrip") -> SearchQuality.WebRip
        clean.contains("cam") -> SearchQuality.Cam
        clean.contains("480") || clean.contains("sd") -> SearchQuality.SD
        else -> SearchQuality.Hd
    }
}

inline fun <reified T> parseJson(value: String): T {
    return AppUtils.parseJson(value)
}

inline fun <reified T> tryParseJson(value: String?): T? {
    return AppUtils.tryParseJson(value)
}

fun base64Decode(string: String): String {
    return String(Base64.decode(string, Base64.DEFAULT), Charsets.UTF_8)
}

fun base64DecodeArray(string: String): ByteArray {
    return Base64.decode(string, Base64.DEFAULT)
}

fun base64Encode(array: ByteArray): String {
    return String(Base64.encode(array, Base64.NO_WRAP), Charsets.UTF_8)
}

fun httpsify(url: String): String {
    return if (url.startsWith("//")) "https:$url" else url
}

suspend fun <A, B> Iterable<A>.apmap(f: suspend (A) -> B): List<B> = coroutineScope {
    map { async { f(it) } }.awaitAll()
}

data class NiceFile(
    val name: String,
    val fileName: String,
    val body: RequestBody
)

data class NiceResponse(
    val url: String,
    val code: Int,
    val text: String,
    val headers: Map<String, String>,
    val cookies: Map<String, String> = emptyMap(),
    val bytes: ByteArray = text.toByteArray(Charsets.UTF_8)
) {
    val isSuccessful: Boolean
        get() = code in 200..299

    val document: Document by lazy { Jsoup.parse(text, url) }

    inline fun <reified T> parsed(): T {
        return AppUtils.parseJson(text)
    }

    inline fun <reified T> parsedSafe(): T? {
        return AppUtils.tryParseJson(text)
    }
}

object app {
    const val DEFAULT_USER_AGENT = USER_AGENT

    var defaultCacheTime: Int = 0
    var defaultCacheUnit: TimeUnit = TimeUnit.MINUTES
    var defaultTimeOut: Long = 15L

    val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    private fun buildClient(
        allowRedirects: Boolean,
        timeout: Long,
        interceptor: Interceptor?,
        proxy: Proxy?
    ): OkHttpClient {
        val needsCustom = !allowRedirects || timeout != 15L || interceptor != null || proxy != null
        if (!needsCustom) return client
        return client.newBuilder().apply {
            followRedirects(allowRedirects)
            followSslRedirects(allowRedirects)
            if (timeout > 0) {
                connectTimeout(timeout, TimeUnit.SECONDS)
                readTimeout(timeout, TimeUnit.SECONDS)
            }
            if (interceptor != null) {
                addInterceptor(interceptor)
            }
            if (proxy != null) {
                proxy(proxy)
            }
        }.build()
    }

    private fun parseCookiesFromHeaders(setCookieValues: List<String>): Map<String, String> {
        if (setCookieValues.isEmpty()) return emptyMap()
        val result = mutableMapOf<String, String>()
        for (raw in setCookieValues) {
            val firstPart = raw.substringBefore(';').trim()
            val eqIndex = firstPart.indexOf('=')
            if (eqIndex > 0) {
                val key = firstPart.substring(0, eqIndex).trim()
                val value = firstPart.substring(eqIndex + 1).trim()
                if (key.isNotEmpty()) {
                    result[key] = value
                }
            }
        }
        return result
    }

    suspend fun get(
        url: String,
        headers: Map<String, String> = mapOf(),
        referer: String? = null,
        params: Map<String, String> = mapOf(),
        cookies: Map<String, String> = mapOf(),
        allowRedirects: Boolean = true,
        cacheTime: Int = defaultCacheTime,
        cacheUnit: TimeUnit = defaultCacheUnit,
        timeout: Long = defaultTimeOut,
        interceptor: Interceptor? = null,
        verify: Boolean = true,
        proxy: Proxy? = null,
        allowUrlEncoding: Boolean = false
    ): NiceResponse = withContext(Dispatchers.IO) {
        val finalUrl = if (params.isNotEmpty()) {
            val builder = url.toHttpUrlOrNull()?.newBuilder()
            if (builder != null) {
                params.forEach { (k, v) -> builder.addQueryParameter(k, v) }
                builder.build().toString()
            } else url
        } else url

        val reqBuilder = Request.Builder()
            .url(finalUrl)
            .header("User-Agent", headers["User-Agent"] ?: DEFAULT_USER_AGENT)

        if (!referer.isNullOrBlank()) {
            reqBuilder.header("Referer", referer)
        }
        if (cookies.isNotEmpty()) {
            val cookieHeader = cookies.entries.joinToString("; ") { "${it.key}=${it.value}" }
            reqBuilder.header("Cookie", cookieHeader)
        }
        headers.forEach { (k, v) ->
            if (!k.equals("User-Agent", ignoreCase = true)) {
                reqBuilder.header(k, v)
            }
        }

        val activeClient = buildClient(allowRedirects, timeout, interceptor, proxy)
        activeClient.newCall(reqBuilder.build()).execute().use { resp ->
            val rawBytes = resp.body?.bytes() ?: ByteArray(0)
            val bodyStr = String(rawBytes, Charsets.UTF_8)
            val respHeaders = resp.headers.toMultimap().mapValues { it.value.joinToString(", ") }
            val respCookies = parseCookiesFromHeaders(resp.headers.values("Set-Cookie"))
            NiceResponse(
                url = resp.request.url.toString(),
                code = resp.code,
                text = bodyStr,
                headers = respHeaders,
                cookies = respCookies,
                bytes = rawBytes
            )
        }
    }

    suspend fun post(
        url: String,
        headers: Map<String, String> = mapOf(),
        referer: String? = null,
        params: Map<String, String> = mapOf(),
        cookies: Map<String, String> = mapOf(),
        data: Map<String, String> = mapOf(),
        files: List<NiceFile> = listOf(),
        json: Any? = null,
        requestBody: RequestBody? = null,
        allowRedirects: Boolean = true,
        cacheTime: Int = defaultCacheTime,
        cacheUnit: TimeUnit = defaultCacheUnit,
        timeout: Long = defaultTimeOut,
        interceptor: Interceptor? = null,
        verify: Boolean = true,
        proxy: Proxy? = null,
        allowUrlEncoding: Boolean = false
    ): NiceResponse = withContext(Dispatchers.IO) {
        val finalUrl = if (params.isNotEmpty()) {
            val builder = url.toHttpUrlOrNull()?.newBuilder()
            if (builder != null) {
                params.forEach { (k, v) -> builder.addQueryParameter(k, v) }
                builder.build().toString()
            } else url
        } else url

        val body: RequestBody = when {
            requestBody != null -> requestBody
            json != null -> {
                val jsonStr = if (json is String) json else AppUtils.toJson(json)
                jsonStr.toRequestBody("application/json; charset=utf-8".toMediaTypeOrNull())
            }
            files.isNotEmpty() -> {
                MultipartBody.Builder().setType(MultipartBody.FORM).apply {
                    data.forEach { (k, v) -> addFormDataPart(k, v) }
                    files.forEach { f -> addFormDataPart(f.name, f.fileName, f.body) }
                }.build()
            }
            else -> {
                FormBody.Builder().apply {
                    data.forEach { (k, v) -> add(k, v) }
                }.build()
            }
        }

        val reqBuilder = Request.Builder()
            .url(finalUrl)
            .post(body)
            .header("User-Agent", headers["User-Agent"] ?: DEFAULT_USER_AGENT)

        if (!referer.isNullOrBlank()) {
            reqBuilder.header("Referer", referer)
        }
        if (cookies.isNotEmpty()) {
            val cookieHeader = cookies.entries.joinToString("; ") { "${it.key}=${it.value}" }
            reqBuilder.header("Cookie", cookieHeader)
        }
        headers.forEach { (k, v) ->
            if (!k.equals("User-Agent", ignoreCase = true)) {
                reqBuilder.header(k, v)
            }
        }

        val activeClient = buildClient(allowRedirects, timeout, interceptor, proxy)
        activeClient.newCall(reqBuilder.build()).execute().use { resp ->
            val rawBytes = resp.body?.bytes() ?: ByteArray(0)
            val bodyStr = String(rawBytes, Charsets.UTF_8)
            val respHeaders = resp.headers.toMultimap().mapValues { it.value.joinToString(", ") }
            val respCookies = parseCookiesFromHeaders(resp.headers.values("Set-Cookie"))
            NiceResponse(
                url = resp.request.url.toString(),
                code = resp.code,
                text = bodyStr,
                headers = respHeaders,
                cookies = respCookies,
                bytes = rawBytes
            )
        }
    }
}

open class MainAPI {
    open var name: String = "Custom"
    open var mainUrl: String = ""
    open var lang: String = "en"
    open val hasMainPage: Boolean = false
    open val hasQuickSearch: Boolean = false
    open val hasChromecastSupport: Boolean = true
    open val hasDownloadSupport: Boolean = true
    open val instantLinkLoading: Boolean = false
    open var sequentialMainPage: Boolean = false
    open var sequentialMainPageDelay: Long = 0L
    open var sequentialMainPageScrollDelay: Int = 0
    open val vpnStatus: VPNStatus = VPNStatus.None
    open val providerType: ProviderType = ProviderType.DirectProvider
    open val supportedTypes: Set<TvType> = setOf(TvType.Movie, TvType.TvSeries)
    open val mainPage: List<MainPageData> = emptyList()

    fun fixUrl(url: String): String {
        if (url.isBlank()) return ""
        return when {
            url.startsWith("http://") || url.startsWith("https://") -> url
            url.startsWith("//") -> "https:$url"
            mainUrl.isNotBlank() -> {
                val base = mainUrl.trimEnd('/')
                val path = if (url.startsWith("/")) url else "/$url"
                "$base$path"
            }
            else -> url
        }
    }

    fun fixUrlNull(url: String?): String? {
        return if (url.isNullOrBlank()) null else fixUrl(url)
    }

    fun mainPageOf(vararg elements: Pair<String, String>): List<MainPageData> {
        return elements.map { MainPageData(name = it.second, data = it.first) }
    }

    fun mainPage(
        url: String,
        name: String,
        horizontalImages: Boolean = false
    ): MainPageData {
        return MainPageData(name = name, data = url, horizontalImages = horizontalImages)
    }

    fun newMovieSearchResponse(
        name: String,
        url: String,
        type: TvType = TvType.Movie,
        fix: Boolean = true,
        initializer: MovieSearchResponse.() -> Unit = {}
    ): MovieSearchResponse {
        return MovieSearchResponse(
            name = name,
            url = if (fix) fixUrl(url) else url,
            apiName = this.name,
            type = type
        ).apply(initializer)
    }

    fun newTvSeriesSearchResponse(
        name: String,
        url: String,
        type: TvType = TvType.TvSeries,
        fix: Boolean = true,
        initializer: TvSeriesSearchResponse.() -> Unit = {}
    ): TvSeriesSearchResponse {
        return TvSeriesSearchResponse(
            name = name,
            url = if (fix) fixUrl(url) else url,
            apiName = this.name,
            type = type
        ).apply(initializer)
    }

    fun newAnimeSearchResponse(
        name: String,
        url: String,
        type: TvType = TvType.Anime,
        fix: Boolean = true,
        initializer: AnimeSearchResponse.() -> Unit = {}
    ): AnimeSearchResponse {
        return AnimeSearchResponse(
            name = name,
            url = if (fix) fixUrl(url) else url,
            apiName = this.name,
            type = type
        ).apply(initializer)
    }

    fun newMovieLoadResponse(
        name: String,
        url: String,
        type: TvType,
        data: Any?,
        initializer: MovieLoadResponse.() -> Unit = {}
    ): MovieLoadResponse {
        return MovieLoadResponse(
            name = name,
            url = fixUrl(url),
            apiName = this.name,
            type = type,
            dataUrl = data?.toString().orEmpty()
        ).apply(initializer)
    }

    fun newTvSeriesLoadResponse(
        name: String,
        url: String,
        type: TvType,
        episodes: List<Episode>,
        initializer: TvSeriesLoadResponse.() -> Unit = {}
    ): TvSeriesLoadResponse {
        return TvSeriesLoadResponse(
            name = name,
            url = fixUrl(url),
            apiName = this.name,
            type = type,
            episodes = episodes
        ).apply(initializer)
    }

    suspend fun newAnimeLoadResponse(
        name: String,
        url: String,
        type: TvType,
        initializer: suspend AnimeLoadResponse.() -> Unit = {}
    ): AnimeLoadResponse {
        return AnimeLoadResponse(
            name = name,
            url = fixUrl(url),
            apiName = this.name,
            type = type
        ).apply { initializer() }
    }

    fun newEpisode(
        data: Any?,
        initializer: Episode.() -> Unit = {}
    ): Episode {
        return Episode(data = data?.toString().orEmpty()).apply(initializer)
    }

    fun newHomePageResponse(
        list: HomePageList,
        hasNext: Boolean = false
    ): HomePageResponse {
        return HomePageResponse(listOf(list), hasNext)
    }

    fun newHomePageResponse(
        list: List<HomePageList>,
        hasNext: Boolean = false
    ): HomePageResponse {
        return HomePageResponse(list, hasNext)
    }

    open fun getVideoInterceptor(extractorLink: ExtractorLink): Interceptor? = null
    open suspend fun extractorVerifier(extractorLink: ExtractorLink) {}

    open suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse? = null
    open suspend fun search(query: String): List<SearchResponse>? = emptyList()
    open suspend fun quickSearch(query: String): List<SearchResponse>? = search(query)
    open suspend fun load(url: String): LoadResponse? = null
    open suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ): Boolean = false
}

suspend fun loadExtractor(
    url: String,
    referer: String? = null,
    subtitleCallback: (SubtitleFile) -> Unit,
    callback: (ExtractorLink) -> Unit
): Boolean {
    return utilsLoadExtractor(url, referer, subtitleCallback, callback)
}


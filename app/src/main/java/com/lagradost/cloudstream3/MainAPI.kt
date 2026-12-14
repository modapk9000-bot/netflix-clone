package com.lagradost.cloudstream3

import android.util.Base64
import com.lagradost.cloudstream3.utils.AppUtils
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.loadExtractor as utilsLoadExtractor
import com.lagradost.nicehttp.Requests
import com.lagradost.nicehttp.ResponseParser
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import kotlin.reflect.KClass

const val USER_AGENT =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

val mapper = AppUtils.mapper

private val jacksonResponseParser = object : ResponseParser {
    override fun <T : Any> parse(text: String, kClass: KClass<T>): T {
        return AppUtils.mapper.readValue(text, kClass.java)
    }

    override fun <T : Any> parseSafe(text: String, kClass: KClass<T>): T? {
        return try {
            AppUtils.mapper.readValue(text, kClass.java)
        } catch (_: Throwable) {
            null
        }
    }

    override fun writeValueAsString(obj: Any): String {
        return AppUtils.mapper.writeValueAsString(obj)
    }
}

var app = Requests(
    baseClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build(),
    defaultHeaders = mapOf("User-Agent" to USER_AGENT),
    responseParser = jacksonResponseParser
)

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

fun SearchResponse.addPoster(url: String?, headers: Map<String, String>? = null) {
    this.posterUrl = url
    if (headers != null) this.posterHeaders = headers
}

fun SearchResponse.addQuality(quality: String?) {
    this.quality = getQualityFromString(quality)
}

inline fun <reified T> parseJson(value: String): T = AppUtils.parseJson(value)

inline fun <reified T> tryParseJson(value: String?): T? = AppUtils.tryParseJson(value)

fun base64Decode(string: String): String =
    String(Base64.decode(string, Base64.DEFAULT), Charsets.UTF_8)

fun base64DecodeArray(string: String): ByteArray =
    Base64.decode(string, Base64.DEFAULT)

fun base64Encode(array: ByteArray): String =
    String(Base64.encode(array, Base64.NO_WRAP), Charsets.UTF_8)

fun httpsify(url: String): String =
    if (url.startsWith("//")) "https:$url" else url

suspend fun <A, B> Iterable<A>.apmap(f: suspend (A) -> B): List<B> = coroutineScope {
    map { async { f(it) } }.awaitAll()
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

    fun fixUrlNull(url: String?): String? =
        if (url.isNullOrBlank()) null else fixUrl(url)

    fun mainPageOf(vararg elements: Pair<String, String>): List<MainPageData> =
        elements.map { MainPageData(name = it.second, data = it.first) }

    fun mainPage(url: String, name: String, horizontalImages: Boolean = false): MainPageData =
        MainPageData(name = name, data = url, horizontalImages = horizontalImages)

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

    suspend fun newMovieLoadResponse(
        name: String,
        url: String,
        type: TvType,
        data: Any?,
        initializer: suspend MovieLoadResponse.() -> Unit = {}
    ): MovieLoadResponse {
        return MovieLoadResponse(
            name = name,
            url = fixUrl(url),
            apiName = this.name,
            type = type,
            dataUrl = data?.toString().orEmpty()
        ).apply { initializer() }
    }

    suspend fun newTvSeriesLoadResponse(
        name: String,
        url: String,
        type: TvType,
        episodes: List<Episode>,
        initializer: suspend TvSeriesLoadResponse.() -> Unit = {}
    ): TvSeriesLoadResponse {
        return TvSeriesLoadResponse(
            name = name,
            url = fixUrl(url),
            apiName = this.name,
            type = type,
            episodes = episodes
        ).apply { initializer() }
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
    ): Episode = Episode(data = data?.toString().orEmpty()).apply(initializer)

    fun newHomePageResponse(
        name: String,
        list: List<SearchResponse>,
        hasNext: Boolean = false
    ): HomePageResponse = HomePageResponse(listOf(HomePageList(name, list)), hasNext)

    fun newHomePageResponse(
        list: HomePageList,
        hasNext: Boolean = false
    ): HomePageResponse = HomePageResponse(listOf(list), hasNext)

    fun newHomePageResponse(
        list: List<HomePageList>,
        hasNext: Boolean = false
    ): HomePageResponse = HomePageResponse(list, hasNext)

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
): Boolean = utilsLoadExtractor(url, referer, subtitleCallback, callback)


package com.lagradost.cloudstream3

import android.util.Base64
import com.fasterxml.jackson.databind.json.JsonMapper
import com.lagradost.cloudstream3.utils.AppUtils
import com.lagradost.cloudstream3.utils.ExtractorApi
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.loadExtractor as utilsLoadExtractor
import okhttp3.Interceptor
import java.text.SimpleDateFormat
import java.util.EnumSet
import java.util.Locale

const val USER_AGENT =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

val mapper: JsonMapper = AppUtils.mapper
val unixTime: Long get() = System.currentTimeMillis() / 1000L
val unixTimeMS: Long get() = System.currentTimeMillis()

private fun serializePluginData(data: Any?): String = when (data) {
    null -> ""
    is String -> data
    else -> try {
        AppUtils.toJson(data)
    } catch (_: Throwable) {
        data.toString()
    }
}

fun mainPageOf(vararg elements: Pair<String, String>): List<MainPageData> =
    elements.map { MainPageData(name = it.second, data = it.first) }

fun mainPage(url: String, name: String, horizontalImages: Boolean = false): MainPageData =
    MainPageData(name = name, data = url, horizontalImages = horizontalImages)

fun newHomePageResponse(name: String, list: List<SearchResponse>, hasNext: Boolean? = null): HomePageResponse =
    HomePageResponse(listOf(HomePageList(name, list)), hasNext ?: list.isNotEmpty())

fun newHomePageResponse(list: HomePageList, hasNext: Boolean? = null): HomePageResponse =
    HomePageResponse(listOf(list), hasNext ?: list.list.isNotEmpty())

fun newHomePageResponse(list: List<HomePageList>, hasNext: Boolean? = null): HomePageResponse =
    HomePageResponse(list, hasNext ?: list.any { it.list.isNotEmpty() })

suspend fun newSubtitleFile(
    lang: String,
    url: String,
    initializer: suspend SubtitleFile.() -> Unit = {}
): SubtitleFile = SubtitleFile(lang = lang, url = url).apply { initializer() }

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

fun fixTitle(str: String): String =
    str.split(" ").joinToString(" ") { w ->
        w.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
    }

fun getDurationFromString(str: String?): Int? {
    if (str.isNullOrBlank()) return null
    val hours = Regex("(\\d+)\\s*h", RegexOption.IGNORE_CASE).find(str)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
    val mins = Regex("(\\d+)\\s*m", RegexOption.IGNORE_CASE).find(str)?.groupValues?.getOrNull(1)?.toIntOrNull()
    if (mins != null) return hours * 60 + mins
    return str.filter { it.isDigit() }.toIntOrNull()
}

fun MainAPI.fixUrl(url: String): String {
    if (url.isBlank()) return ""
    return when {
        url.startsWith("http://") || url.startsWith("https://") -> url
        url.startsWith("//") -> "https:$url"
        mainUrl.isNotBlank() -> "${mainUrl.trimEnd('/')}${if (url.startsWith("/")) url else "/$url"}"
        else -> url
    }
}

fun MainAPI.fixUrlNull(url: String?): String? = if (url.isNullOrBlank()) null else fixUrl(url)

fun ExtractorApi.fixUrl(url: String): String {
    if (url.isBlank()) return ""
    return when {
        url.startsWith("http://") || url.startsWith("https://") -> url
        url.startsWith("//") -> "https:$url"
        mainUrl.isNotBlank() -> "${mainUrl.trimEnd('/')}${if (url.startsWith("/")) url else "/$url"}"
        else -> url
    }
}

fun ExtractorApi.fixUrlNull(url: String?): String? = if (url.isNullOrBlank()) null else fixUrl(url)

fun MainAPI.newMovieSearchResponse(
    name: String,
    url: String,
    type: TvType = TvType.Movie,
    fix: Boolean = true,
    initializer: MovieSearchResponse.() -> Unit = {}
): MovieSearchResponse = MovieSearchResponse(
    name = name, url = if (fix) fixUrl(url) else url, apiName = this.name, type = type
).apply(initializer)

fun MainAPI.newTvSeriesSearchResponse(
    name: String,
    url: String,
    type: TvType = TvType.TvSeries,
    fix: Boolean = true,
    initializer: TvSeriesSearchResponse.() -> Unit = {}
): TvSeriesSearchResponse = TvSeriesSearchResponse(
    name = name, url = if (fix) fixUrl(url) else url, apiName = this.name, type = type
).apply(initializer)

fun MainAPI.newAnimeSearchResponse(
    name: String,
    url: String,
    type: TvType = TvType.Anime,
    fix: Boolean = true,
    initializer: AnimeSearchResponse.() -> Unit = {}
): AnimeSearchResponse = AnimeSearchResponse(
    name = name, url = if (fix) fixUrl(url) else url, apiName = this.name, type = type
).apply(initializer)

fun MainAPI.newLiveSearchResponse(
    name: String,
    url: String,
    type: TvType = TvType.Live,
    fix: Boolean = true,
    initializer: LiveSearchResponse.() -> Unit = {}
): LiveSearchResponse = LiveSearchResponse(
    name = name, url = if (fix) fixUrl(url) else url, apiName = this.name, type = type
).apply(initializer)

suspend fun MainAPI.newMovieLoadResponse(
    name: String,
    url: String,
    type: TvType,
    dataUrl: String,
    initializer: suspend MovieLoadResponse.() -> Unit = {}
): MovieLoadResponse = MovieLoadResponse(
    name = name, url = fixUrl(url), apiName = this.name, type = type, dataUrl = dataUrl
).apply { initializer() }

suspend fun <T> MainAPI.newMovieLoadResponse(
    name: String,
    url: String,
    type: TvType,
    data: T,
    initializer: suspend MovieLoadResponse.() -> Unit = {}
): MovieLoadResponse = MovieLoadResponse(
    name = name, url = fixUrl(url), apiName = this.name, type = type, dataUrl = serializePluginData(data)
).apply { initializer() }

suspend fun MainAPI.newTvSeriesLoadResponse(
    name: String,
    url: String,
    type: TvType,
    episodes: List<Episode>,
    initializer: suspend TvSeriesLoadResponse.() -> Unit = {}
): TvSeriesLoadResponse = TvSeriesLoadResponse(
    name = name, url = fixUrl(url), apiName = this.name, type = type, episodes = episodes
).apply { initializer() }

suspend fun MainAPI.newAnimeLoadResponse(
    name: String?,
    url: String,
    type: TvType,
    comingSoonIfNone: Boolean = true,
    initializer: suspend AnimeLoadResponse.() -> Unit = {}
): AnimeLoadResponse = AnimeLoadResponse(
    name = name.orEmpty(), url = fixUrl(url), apiName = this.name, type = type
).apply {
    initializer()
    if (comingSoonIfNone && episodes.values.all { it.isEmpty() }) {
        comingSoon = true
    }
}

suspend fun MainAPI.newLiveStreamLoadResponse(
    name: String,
    url: String,
    dataUrl: String,
    initializer: suspend LiveStreamLoadResponse.() -> Unit = {}
): LiveStreamLoadResponse = LiveStreamLoadResponse(
    name = name, url = fixUrl(url), apiName = this.name, dataUrl = dataUrl
).apply { initializer() }

suspend fun <T> MainAPI.newLiveStreamLoadResponse(
    name: String,
    url: String,
    dataUrl: T,
    initializer: suspend LiveStreamLoadResponse.() -> Unit = {}
): LiveStreamLoadResponse = LiveStreamLoadResponse(
    name = name, url = fixUrl(url), apiName = this.name, dataUrl = serializePluginData(dataUrl)
).apply { initializer() }

fun MainAPI.newEpisode(data: String, initializer: Episode.() -> Unit = {}): Episode =
    Episode(data = data).apply(initializer)

fun <T> MainAPI.newEpisode(data: T, initializer: Episode.() -> Unit = {}): Episode =
    Episode(data = serializePluginData(data)).apply(initializer)

fun newEpisode(data: String, initializer: Episode.() -> Unit = {}): Episode =
    Episode(data = data).apply(initializer)

fun <T> newEpisode(data: T, initializer: Episode.() -> Unit = {}): Episode =
    Episode(data = serializePluginData(data)).apply(initializer)

fun Episode.addDate(date: String?, format: String = "yyyy-MM-dd") {
    if (date.isNullOrBlank()) return
    try {
        this.date = SimpleDateFormat(format, Locale.US).parse(date)?.time
    } catch (_: Throwable) {
    }
}

fun SearchResponse.addPoster(url: String?, headers: Map<String, String>? = null) {
    this.posterUrl = url
    if (headers != null) this.posterHeaders = headers
}

fun SearchResponse.addQuality(quality: String?) {
    this.quality = getQualityFromString(quality)
}

fun AnimeSearchResponse.addDubStatus(
    dubExist: Boolean,
    subExist: Boolean,
    dubEpisodes: Int? = null,
    subEpisodes: Int? = null
) {
    val set = this.dubStatus ?: EnumSet.noneOf(DubStatus::class.java)
    if (dubExist) set.add(DubStatus.Dubbed)
    if (subExist) set.add(DubStatus.Subbed)
    this.dubStatus = set
}

fun AnimeSearchResponse.addDubStatus(isDub: Boolean, episodes: Int? = null) {
    val set = this.dubStatus ?: EnumSet.noneOf(DubStatus::class.java)
    set.add(if (isDub) DubStatus.Dubbed else DubStatus.Subbed)
    this.dubStatus = set
}

fun AnimeSearchResponse.addDubStatus(status: DubStatus, episodes: Int? = null) {
    val set = this.dubStatus ?: EnumSet.noneOf(DubStatus::class.java)
    set.add(status)
    this.dubStatus = set
}

fun AnimeLoadResponse.addEpisodes(status: DubStatus, episodes: List<Episode>?) {
    if (episodes != null) this.episodes[status] = episodes
}

inline fun <reified T> parseJson(value: String): T = AppUtils.parseJson(value)
inline fun <reified T> tryParseJson(value: String?): T? = AppUtils.tryParseJson(value)

fun base64Decode(string: String): String =
    String(Base64.decode(string, Base64.DEFAULT), Charsets.UTF_8)

fun base64DecodeArray(string: String): ByteArray = Base64.decode(string, Base64.DEFAULT)

fun base64Encode(array: ByteArray): String =
    String(Base64.encode(array, Base64.NO_WRAP), Charsets.UTF_8)

fun httpsify(url: String): String = if (url.startsWith("//")) "https:$url" else url

suspend fun <A, B> Iterable<A>.apmap(f: suspend (A) -> B): List<B> = amap(f)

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
    open val supportedSyncNames: Set<SyncIdName> = emptySet()
    open val usesWebView: Boolean = false
    open val mainPage: List<MainPageData> = emptyList()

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
    subtitleCallback: (SubtitleFile) -> Unit,
    callback: (ExtractorLink) -> Unit
): Boolean = utilsLoadExtractor(url, null, subtitleCallback, callback)

suspend fun loadExtractor(
    url: String,
    referer: String? = null,
    subtitleCallback: (SubtitleFile) -> Unit,
    callback: (ExtractorLink) -> Unit
): Boolean = utilsLoadExtractor(url, referer, subtitleCallback, callback)


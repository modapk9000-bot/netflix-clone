package com.lagradost.cloudstream3

import android.util.Base64
import com.fasterxml.jackson.databind.json.JsonMapper
import com.lagradost.cloudstream3.utils.AppUtils
import com.lagradost.cloudstream3.utils.ExtractorApi
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.loadExtractor as utilsLoadExtractor
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import okhttp3.Interceptor
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.absoluteValue

const val AllLanguagesName = "universal"
const val USER_AGENT =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

@OptIn(ExperimentalSerializationApi::class)
val json: Json = Json {
    encodeDefaults = true
    explicitNulls = false
    ignoreUnknownKeys = true
    isLenient = true
    coerceInputValues = true
}

val mapper: JsonMapper = AppUtils.mapper
val unixTime: Long get() = System.currentTimeMillis() / 1000L
val unixTimeMS: Long get() = System.currentTimeMillis()

private fun serializePluginData(data: Any?): String = when (data) {
    null -> ""
    is String -> data
    else -> try { AppUtils.toJson(data) } catch (_: Throwable) { data.toString() }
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

fun newSearchResponseList(list: List<SearchResponse>, hasNext: Boolean? = null): SearchResponseList =
    SearchResponseList(list, hasNext ?: list.isNotEmpty())

suspend fun newSubtitleFile(lang: String, url: String, initializer: suspend SubtitleFile.() -> Unit = {}): SubtitleFile =
    SubtitleFile(lang = lang, url = url).apply { initializer() }

suspend fun newAudioFile(url: String, initializer: suspend AudioFile.() -> Unit = {}): AudioFile =
    AudioFile(url = url).apply { initializer() }

fun getQualityFromString(string: String?): SearchQuality {
    val clean = string?.replace(" ", "")?.lowercase().orEmpty()
    return when {
        clean.contains("4k") || clean.contains("2160") || clean.contains("uhd") -> SearchQuality.UHD
        clean.contains("1080") || clean.contains("fhd") -> SearchQuality.HD
        clean.contains("720") || clean.contains("hd") -> SearchQuality.HD
        clean.contains("bluray") || clean.contains("bdrip") -> SearchQuality.BlueRay
        clean.contains("webdl") || clean.contains("web-dl") -> SearchQuality.WebDl
        clean.contains("webrip") -> SearchQuality.WebRip
        clean.contains("cam") -> SearchQuality.Cam
        clean.contains("480") || clean.contains("sd") -> SearchQuality.SD
        else -> SearchQuality.HD
    }
}

fun fixTitle(str: String): String =
    str.split(" ").joinToString(" ") { w -> w.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() } }

fun getDurationFromString(str: String?): Int? {
    if (str.isNullOrBlank()) return null
    val hours = Regex("(\\d+)\\s*h", RegexOption.IGNORE_CASE).find(str)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
    val mins = Regex("(\\d+)\\s*m", RegexOption.IGNORE_CASE).find(str)?.groupValues?.getOrNull(1)?.toIntOrNull()
    if (mins != null) return hours * 60 + mins
    return str.filter { it.isDigit() }.toIntOrNull()
}

fun fetchUrls(text: String?): List<String> {
    if (text.isNullOrEmpty()) return emptyList()
    val rx = Regex("""(https?://(www\.)?[-a-zA-Z0-9@:%._+~#=]{1,256}\.[a-zA-Z0-9()]{1,6}\b([-a-zA-Z0-9()@:%_+.~#?&/=]*))""")
    return rx.findAll(text).map { it.value.trim().removeSurrounding("\"") }.toList()
}

fun isUpcoming(dateString: String?): Boolean = runCatching {
    if (dateString.isNullOrBlank()) return false
    val parsed = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(dateString.trim().take(10)) ?: return false
    parsed.after(Date())
}.getOrDefault(false)

fun String?.toRatingInt(): Int? =
    this?.replace(" ", "")?.trim()?.toDoubleOrNull()?.absoluteValue?.times(1000.0)?.toInt()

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

fun MainAPI.updateUrl(url: String): String = runCatching {
    val orig = URL(url); val base = URL(mainUrl)
    val q = orig.query?.let { "?$it" }.orEmpty()
    val f = orig.ref?.let { "#$it" }.orEmpty()
    val p = if (base.port > 0) ":${base.port}" else ""
    "${base.protocol}://${base.host}$p${orig.path}$q$f"
}.getOrDefault(url)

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

fun MainAPI.newMovieSearchResponse(name: String, url: String, type: TvType = TvType.Movie, fix: Boolean = true, initializer: MovieSearchResponse.() -> Unit = {}): MovieSearchResponse =
    MovieSearchResponse(name, if (fix) fixUrl(url) else url, this.name, type).apply(initializer)

fun MainAPI.newTvSeriesSearchResponse(name: String, url: String, type: TvType = TvType.TvSeries, fix: Boolean = true, initializer: TvSeriesSearchResponse.() -> Unit = {}): TvSeriesSearchResponse =
    TvSeriesSearchResponse(name, if (fix) fixUrl(url) else url, this.name, type).apply(initializer)

fun MainAPI.newAnimeSearchResponse(name: String, url: String, type: TvType = TvType.Anime, fix: Boolean = true, initializer: AnimeSearchResponse.() -> Unit = {}): AnimeSearchResponse =
    AnimeSearchResponse(name, if (fix) fixUrl(url) else url, this.name, type).apply(initializer)

fun MainAPI.newLiveSearchResponse(name: String, url: String, type: TvType = TvType.Live, fix: Boolean = true, initializer: LiveSearchResponse.() -> Unit = {}): LiveSearchResponse =
    LiveSearchResponse(name, if (fix) fixUrl(url) else url, this.name, type).apply(initializer)

fun MainAPI.newTorrentSearchResponse(name: String, url: String, type: TvType = TvType.Torrent, fix: Boolean = true, initializer: TorrentSearchResponse.() -> Unit = {}): TorrentSearchResponse =
    TorrentSearchResponse(name, if (fix) fixUrl(url) else url, this.name, type).apply(initializer)

suspend fun MainAPI.newMovieLoadResponse(name: String, url: String, type: TvType, dataUrl: String, initializer: suspend MovieLoadResponse.() -> Unit = {}): MovieLoadResponse =
    MovieLoadResponse(name, fixUrl(url), this.name, type, dataUrl).apply { initializer() }

suspend fun <T> MainAPI.newMovieLoadResponse(name: String, url: String, type: TvType, data: T, initializer: suspend MovieLoadResponse.() -> Unit = {}): MovieLoadResponse =
    MovieLoadResponse(name, fixUrl(url), this.name, type, serializePluginData(data)).apply { initializer() }

suspend fun MainAPI.newTvSeriesLoadResponse(name: String, url: String, type: TvType, episodes: List<Episode>, initializer: suspend TvSeriesLoadResponse.() -> Unit = {}): TvSeriesLoadResponse =
    TvSeriesLoadResponse(name, fixUrl(url), this.name, type, episodes).apply { initializer() }

suspend fun MainAPI.newAnimeLoadResponse(name: String?, url: String, type: TvType, comingSoonIfNone: Boolean = true, initializer: suspend AnimeLoadResponse.() -> Unit = {}): AnimeLoadResponse =
    AnimeLoadResponse(name.orEmpty(), fixUrl(url), this.name, type).apply {
        initializer()
        if (comingSoonIfNone && episodes.values.all { it.isEmpty() }) comingSoon = true
    }

suspend fun MainAPI.newLiveStreamLoadResponse(name: String, url: String, dataUrl: String, initializer: suspend LiveStreamLoadResponse.() -> Unit = {}): LiveStreamLoadResponse =
    LiveStreamLoadResponse(name, fixUrl(url), this.name, dataUrl).apply { initializer() }

suspend fun <T> MainAPI.newLiveStreamLoadResponse(name: String, url: String, dataUrl: T, initializer: suspend LiveStreamLoadResponse.() -> Unit = {}): LiveStreamLoadResponse =
    LiveStreamLoadResponse(name, fixUrl(url), this.name, serializePluginData(dataUrl)).apply { initializer() }

suspend fun MainAPI.newTorrentLoadResponse(name: String, url: String, magnet: String? = null, torrent: String? = null, initializer: suspend TorrentLoadResponse.() -> Unit = {}): TorrentLoadResponse =
    TorrentLoadResponse(name, fixUrl(url), this.name, magnet, torrent, comingSoon = magnet.isNullOrBlank() && torrent.isNullOrBlank()).apply { initializer() }

fun MainAPI.newEpisode(url: String, initializer: Episode.() -> Unit = {}, fix: Boolean = true): Episode =
    Episode(data = if (fix) fixUrl(url) else url).apply(initializer)

fun <T> MainAPI.newEpisode(data: T, initializer: Episode.() -> Unit = {}): Episode =
    if (data is String) newEpisode(url = data, initializer = initializer, fix = false)
    else Episode(data = serializePluginData(data)).apply(initializer)

fun newEpisode(data: String, initializer: Episode.() -> Unit = {}): Episode = Episode(data = data).apply(initializer)
fun <T> newEpisode(data: T, initializer: Episode.() -> Unit = {}): Episode = Episode(data = serializePluginData(data)).apply(initializer)

fun Episode.addDate(date: String?, format: String = "yyyy-MM-dd") {
    if (date.isNullOrBlank()) return
    runCatching { this.date = SimpleDateFormat(format, Locale.US).parse(date)?.time }
}

fun Episode.addDate(date: Date?) { this.date = date?.time }

fun SearchResponse.addPoster(url: String?, headers: Map<String, String>? = null) { this.posterUrl = url; if (headers != null) this.posterHeaders = headers }
fun LoadResponse.addPoster(url: String?, headers: Map<String, String>? = null) { this.posterUrl = url; if (headers != null) this.posterHeaders = headers }
fun SearchResponse.addQuality(quality: String?) { this.quality = getQualityFromString(quality) }

fun AnimeSearchResponse.addDubStatus(dubExist: Boolean, subExist: Boolean, dubEpisodes: Int? = null, subEpisodes: Int? = null) {
    if (dubExist) addDubStatus(DubStatus.Dubbed, dubEpisodes)
    if (subExist) addDubStatus(DubStatus.Subbed, subEpisodes)
}

fun AnimeSearchResponse.addDubStatus(isDub: Boolean, episodes: Int? = null) = addDubStatus(if (isDub) DubStatus.Dubbed else DubStatus.Subbed, episodes)

fun AnimeSearchResponse.addDubStatus(status: DubStatus, episodes: Int? = null) {
    val set = this.dubStatus ?: mutableSetOf()
    set.add(status); this.dubStatus = set
    if (episodes != null && episodes > 0) this.episodes[status] = episodes
}

fun AnimeSearchResponse.addDubStatus(status: String, episodes: Int? = null) {
    if (status.contains("dub", true)) addDubStatus(DubStatus.Dubbed, episodes)
    else if (status.contains("sub", true)) addDubStatus(DubStatus.Subbed, episodes)
}

fun AnimeSearchResponse.addDub(episodes: Int?) { if (episodes != null && episodes > 0) addDubStatus(DubStatus.Dubbed, episodes) }
fun AnimeSearchResponse.addSub(episodes: Int?) { if (episodes != null && episodes > 0) addDubStatus(DubStatus.Subbed, episodes) }

fun AnimeLoadResponse.addEpisodes(status: DubStatus, episodes: List<Episode>?) {
    if (!episodes.isNullOrEmpty()) this.episodes[status] = (this.episodes[status] ?: emptyList()) + episodes
}

inline fun <reified T> parseJson(value: String): T = AppUtils.parseJson(value)
inline fun <reified T> tryParseJson(value: String?): T? = AppUtils.tryParseJson(value)

fun base64Decode(string: String): String = String(Base64.decode(string, Base64.DEFAULT), Charsets.UTF_8)
fun base64DecodeArray(string: String): ByteArray = Base64.decode(string, Base64.DEFAULT)
fun base64Encode(array: ByteArray): String = String(Base64.encode(array, Base64.NO_WRAP), Charsets.UTF_8)
fun httpsify(url: String): String = if (url.startsWith("//")) "https:$url" else url

open class MainAPI {
    open var name: String = "Custom"
    open var mainUrl: String = ""
    open var lang: String = "en"
    open var sourcePlugin: String? = null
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

    open suspend fun init() {}
    open fun getVideoInterceptor(extractorLink: ExtractorLink): Interceptor? = null
    open suspend fun extractorVerifier(extractorLink: ExtractorLink) {}
    open suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse? = null
    open suspend fun search(query: String): List<SearchResponse>? = emptyList()
    open suspend fun quickSearch(query: String): List<SearchResponse>? = search(query)
    open suspend fun load(url: String): LoadResponse? = null
    open suspend fun loadLinks(
        data: String, isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit, callback: (ExtractorLink) -> Unit
    ): Boolean = false
}

suspend fun loadExtractor(url: String, subtitleCallback: (SubtitleFile) -> Unit, callback: (ExtractorLink) -> Unit): Boolean =
    utilsLoadExtractor(url, null, subtitleCallback, callback)

suspend fun loadExtractor(url: String, referer: String? = null, subtitleCallback: (SubtitleFile) -> Unit, callback: (ExtractorLink) -> Unit): Boolean =
    utilsLoadExtractor(url, referer, subtitleCallback, callback)
    

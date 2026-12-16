package com.lagradost.cloudstream3

import com.fasterxml.jackson.annotation.JsonAutoDetect
import com.fasterxml.jackson.annotation.JsonProperty
import com.lagradost.cloudstream3.utils.ExtractorLink as UtilsExtractorLink
import com.lagradost.cloudstream3.utils.Qualities as UtilsQualities
import kotlin.math.absoluteValue
import kotlin.math.roundToInt

typealias ExtractorLink = UtilsExtractorLink
typealias Qualities = UtilsQualities

class ErrorLoadingException(message: String? = null) : Exception(message)

@JsonAutoDetect(fieldVisibility = JsonAutoDetect.Visibility.ANY)
class Score private constructor(
    @JsonProperty("data") private val data: Int
) {
    override fun hashCode(): Int = data.hashCode()
    override fun equals(other: Any?): Boolean = other is Score && data == other.data

    fun toOld(): Int = toInt(10000)
    fun toByte(maxScore: Int): Byte = toLong(maxScore).toByte()
    fun toInt(maxScore: Int = 10): Int = toLong(maxScore).toInt()
    fun toLong(maxScore: Int = 10): Long = (data.toLong() * maxScore.toLong()) / MAX.toLong()
    fun toFloat(maxScore: Int = 10): Float = (data.toFloat() / MAX.toFloat()) * maxScore.toFloat()
    fun toDouble(maxScore: Int = 10): Double = (data.toDouble() / MAX.toDouble()) * maxScore.toDouble()
    override fun toString(): String = toString(10)

    fun toStringNull(minScore: Double, maxScore: Int, decimals: Int = 1, removeTrailingZeros: Boolean = true, decimalChar: Char = '.'): String? =
        if (toDouble() < minScore) null else toString(maxScore, decimals, removeTrailingZeros, decimalChar)

    fun toString(maxScore: Int, decimals: Int = 1, removeTrailingZeros: Boolean = true, decimalChar: Char = '.'): String {
        val raw = String.format("%.${decimals.coerceIn(0, 6)}f", toDouble(maxScore)).replace('.', decimalChar)
        return if (removeTrailingZeros && decimals > 0) raw.trimEnd('0').trimEnd(decimalChar) else raw
    }

    companion object {
        const val MAX: Int = 1_000_000_000
        const val MIN: Int = 0
        const val MAX_ZEROS: Int = 9

        fun fromOld(value: Int?): Score? = value?.takeIf { it in 0..10000 }?.let { Score(it * 100_000) }
        fun from(value: Int?, maxScore: Int): Score? =
            value?.takeIf { maxScore > 0 && it in 0..maxScore }?.let { Score(((MAX.toDouble() / maxScore) * it).roundToInt()) }
        fun from(value: Double?, maxScore: Int): Score? =
            value?.takeIf { maxScore > 0 && it in 0.0..maxScore.toDouble() }?.let { Score(((MAX.toDouble() / maxScore) * it).roundToInt()) }
        fun from(value: Float?, maxScore: Int): Score? =
            value?.takeIf { maxScore > 0 && it >= 0f && it <= maxScore.toFloat() }?.let { Score(((MAX.toDouble() / maxScore) * it).roundToInt()) }
        fun from(value: String?, maxScore: Int): Score? =
            from(value?.trim()?.toDoubleOrNull()?.absoluteValue, maxScore)

        fun from5(value: Int?): Score? = from(value, 5)
        fun from10(value: Int?): Score? = from(value, 10)
        fun from100(value: Int?): Score? = from(value, 100)
        fun from5(value: Double?): Score? = from(value, 5)
        fun from10(value: Double?): Score? = from(value, 10)
        fun from100(value: Double?): Score? = from(value, 100)
        fun from5(value: Float?): Score? = from(value, 5)
        fun from10(value: Float?): Score? = from(value, 10)
        fun from100(value: Float?): Score? = from(value, 100)
        fun from5(value: String?): Score? = from(value, 5)
        fun from10(value: String?): Score? = from(value, 10)
        fun from100(value: String?): Score? = from(value, 100)
    }
}

enum class VPNStatus { None, MightBeNeeded, Torrent }
enum class ProviderType { DirectProvider, MetaProvider }
enum class ShowStatus { Completed, Ongoing }
enum class DubStatus(val id: Int) { None(-1), Subbed(0), Dubbed(1) }
enum class SyncIdName { MyAnimeList, AniList, Simkl, Kitsu, LocalList }
enum class SimklSyncServices(val originalName: String) { Simkl("simkl"), Imdb("imdb"), Tmdb("tmdb"), AniList("anilist"), Mal("mal") }

enum class TvType {
    Movie, AnimeMovie, TvSeries, Cartoon, Anime, OVA, Torrent, Documentary,
    AsianDrama, Live, NSFW, Others, Music, AudioBook, CustomMedia, Audio, Podcast, Video
}

fun TvType.isMovieType(): Boolean = this in setOf(TvType.AnimeMovie, TvType.Live, TvType.Movie, TvType.Torrent, TvType.Video)
fun TvType.isAudioType(): Boolean = this in setOf(TvType.Audio, TvType.AudioBook, TvType.Music, TvType.Podcast)
fun TvType.isLiveStream(): Boolean = this == TvType.Live
fun TvType.isAnimeOp(): Boolean = this == TvType.Anime || this == TvType.OVA
fun TvType?.isEpisodeBased(): Boolean = this in setOf(TvType.Anime, TvType.AsianDrama, TvType.Cartoon, TvType.TvSeries)

enum class SearchQuality {
    Cam, CamRip, HdCam, Telesync, WorkPrint, Workprint, Telecine, HQ, Hq, HD, Hd, HDR, Hdr,
    BlueRay, BluRay, DVD, Dvd, DvdScr, WebRip, WebDl, HDTV, SD, SDR, UHD, FourK, TenP
}

data class Actor(val name: String, val image: String? = null)
enum class ActorRole { Main, Supporting, Background }
data class ActorData(val actor: Actor, val role: ActorRole? = null, val roleString: String? = null, val voiceActor: Actor? = null)
data class NextAiring(val episode: Int, val unixTime: Long, val season: Int? = null)
data class SeasonData(val season: Int, val name: String? = null, val displaySeason: Int? = null)
data class TrailerData(val extractorUrl: String, val referer: String? = null, val raw: Boolean = false, val headers: Map<String, String> = emptyMap())
data class AudioFile(var url: String, var headers: Map<String, String>? = null)

interface SearchResponse {
    val name: String
    val url: String
    val apiName: String
    var type: TvType?
    var posterUrl: String?
    var posterHeaders: Map<String, String>?
    var id: Int?
    var quality: SearchQuality?
    var score: Score?
}

data class MovieSearchResponse(
    override val name: String, override val url: String, override val apiName: String,
    override var type: TvType? = TvType.Movie, override var posterUrl: String? = null,
    var year: Int? = null, override var id: Int? = null, override var quality: SearchQuality? = null,
    override var posterHeaders: Map<String, String>? = null, override var score: Score? = null
) : SearchResponse

data class TvSeriesSearchResponse(
    override val name: String, override val url: String, override val apiName: String,
    override var type: TvType? = TvType.TvSeries, override var posterUrl: String? = null,
    var year: Int? = null, var episodes: Int? = null, override var id: Int? = null,
    override var quality: SearchQuality? = null, override var posterHeaders: Map<String, String>? = null,
    override var score: Score? = null
) : SearchResponse

data class AnimeSearchResponse(
    override val name: String, override val url: String, override val apiName: String,
    override var type: TvType? = TvType.Anime, override var posterUrl: String? = null,
    var year: Int? = null, var dubStatus: MutableSet<DubStatus>? = null,
    var otherName: String? = null, var episodes: MutableMap<DubStatus, Int> = mutableMapOf(),
    override var id: Int? = null, override var quality: SearchQuality? = null,
    override var posterHeaders: Map<String, String>? = null, override var score: Score? = null
) : SearchResponse

data class LiveSearchResponse(
    override val name: String, override val url: String, override val apiName: String,
    override var type: TvType? = TvType.Live, override var posterUrl: String? = null,
    override var id: Int? = null, override var quality: SearchQuality? = null,
    override var posterHeaders: Map<String, String>? = null, override var score: Score? = null,
    var lang: String? = null
) : SearchResponse

data class TorrentSearchResponse(
    override val name: String, override val url: String, override val apiName: String,
    override var type: TvType? = TvType.Torrent, override var posterUrl: String? = null,
    override var id: Int? = null, override var quality: SearchQuality? = null,
    override var posterHeaders: Map<String, String>? = null, override var score: Score? = null
) : SearchResponse

data class HomePageList(val name: String, var list: List<SearchResponse>, val isHorizontalImages: Boolean = false)
data class HomePageResponse(val items: List<HomePageList>, val hasNext: Boolean = false)
data class SearchResponseList(val items: List<SearchResponse>, val hasNext: Boolean = false)
data class MainPageData(val name: String, val data: String, val horizontalImages: Boolean = false)
data class MainPageRequest(val name: String, val data: String, val horizontalImages: Boolean = false)

interface EpisodeResponse {
    var showStatus: ShowStatus?
    var nextAiring: NextAiring?
    var seasonNames: List<SeasonData>?
}

@JvmName("addSeasonNamesString")
fun EpisodeResponse.addSeasonNames(names: List<String>) {
    this.seasonNames = if (names.isEmpty()) null else names.mapIndexed { i, s -> SeasonData(i + 1, s) }
}

@JvmName("addSeasonNamesSeasonData")
fun EpisodeResponse.addSeasonNames(names: List<SeasonData>) {
    this.seasonNames = names.ifEmpty { null }
}

interface LoadResponse {
    var name: String
    var url: String
    var apiName: String
    var type: TvType
    var posterUrl: String?
    var posterHeaders: Map<String, String>?
    var year: Int?
    var plot: String?
    var rating: Int?
    var score: Score?
    var tags: List<String>?
    var duration: Int?
    var trailers: MutableList<TrailerData>
    var recommendations: List<SearchResponse>?
    var backgroundPosterUrl: String?
    var actors: List<ActorData>?
    var comingSoon: Boolean
    var syncData: MutableMap<String, String>
    var logoUrl: String?
    var contentRating: String?
    var uniqueUrl: String

    companion object {
        var isTrailersEnabled = true

        fun LoadResponse.isMovie(): Boolean = this.type.isMovieType() || this is MovieLoadResponse

        @JvmName("addActorNames")
        fun LoadResponse.addActors(actors: List<String>?) { this.actors = actors?.map { ActorData(Actor(it)) } }

        @JvmName("addActors")
        fun LoadResponse.addActors(actors: List<Pair<Actor, String?>>?) { this.actors = actors?.map { ActorData(it.first, roleString = it.second) } }

        @JvmName("addActorsRole")
        fun LoadResponse.addActors(actors: List<Pair<Actor, ActorRole?>>?) { this.actors = actors?.map { ActorData(it.first, role = it.second) } }

        @JvmName("addActorsOnly")
        fun LoadResponse.addActors(actors: List<Actor>?) { this.actors = actors?.map { ActorData(it) } }

        @Suppress("RedundantSuspendModifier")
        suspend fun LoadResponse.addTrailer(trailerUrl: String?, referer: String? = null, addRaw: Boolean = false) {
            if (isTrailersEnabled && !trailerUrl.isNullOrBlank()) this.trailers.add(TrailerData(trailerUrl, referer, addRaw))
        }

        @Suppress("RedundantSuspendModifier")
        suspend fun LoadResponse.addTrailer(trailerUrl: String?, referer: String? = null, addRaw: Boolean = false, headers: Map<String, String> = emptyMap()) {
            if (isTrailersEnabled && !trailerUrl.isNullOrBlank()) this.trailers.add(TrailerData(trailerUrl, referer, addRaw, headers))
        }

        @Suppress("RedundantSuspendModifier")
        suspend fun LoadResponse.addTrailer(trailerUrls: List<String>?, referer: String? = null, addRaw: Boolean = false) {
            if (isTrailersEnabled && trailerUrls != null) trailerUrls.filter { it.isNotBlank() }.forEach { this.trailers.add(TrailerData(it, referer, addRaw)) }
        }

        fun LoadResponse.addDuration(input: String?) { getDurationFromString(input)?.let { this.duration = it } }
        fun LoadResponse.addScore(score: String?, maxValue: Int = 10) { this.score = Score.from(score, maxValue) }
        fun LoadResponse.addScore(score: Score?) { this.score = score }
        fun LoadResponse.addRating(text: String?) { this.score = Score.from10(text); this.rating = this.score?.toOld() }
        fun LoadResponse.addRating(value: Int?) { this.score = Score.fromOld(value); this.rating = value }
        fun LoadResponse.addImdbId(id: String?) { if (!id.isNullOrBlank()) this.syncData["imdb"] = id }
        fun LoadResponse.addImdbUrl(url: String?) { if (!url.isNullOrBlank()) this.syncData["imdb"] = url }
        fun LoadResponse.addTmdbId(id: String?) { if (!id.isNullOrBlank()) this.syncData["tmdb"] = id }
        fun LoadResponse.addTMDbId(id: String?) { addTmdbId(id) }
        fun LoadResponse.addMalId(id: Int?) { if (id != null) this.syncData["mal"] = id.toString() }
        fun LoadResponse.addAniListId(id: Int?) { if (id != null) this.syncData["anilist"] = id.toString() }
        fun LoadResponse.addSimklId(id: Int?) { if (id != null) this.syncData["simkl"] = id.toString() }
        fun LoadResponse.addKitsuId(id: Int?) { if (id != null) this.syncData["kitsu"] = id.toString() }
        fun LoadResponse.addKitsuId(id: String?) { if (!id.isNullOrBlank()) this.syncData["kitsu"] = id }
        fun LoadResponse.addTraktId(id: String?) { if (!id.isNullOrBlank()) this.syncData["trakt"] = id }
    }
}

data class MovieLoadResponse(
    override var name: String, override var url: String, override var apiName: String,
    override var type: TvType = TvType.Movie, var dataUrl: String,
    override var posterUrl: String? = null, override var posterHeaders: Map<String, String>? = null,
    override var year: Int? = null, override var plot: String? = null,
    override var rating: Int? = null, override var score: Score? = null,
    override var tags: List<String>? = null, override var duration: Int? = null,
    override var trailers: MutableList<TrailerData> = mutableListOf(),
    override var recommendations: List<SearchResponse>? = null,
    override var backgroundPosterUrl: String? = null, override var actors: List<ActorData>? = null,
    override var comingSoon: Boolean = false, override var syncData: MutableMap<String, String> = mutableMapOf(),
    override var logoUrl: String? = null, override var contentRating: String? = null,
    override var uniqueUrl: String = url
) : LoadResponse

data class LiveStreamLoadResponse(
    override var name: String, override var url: String, override var apiName: String,
    var dataUrl: String, override var posterUrl: String? = null, override var posterHeaders: Map<String, String>? = null,
    override var year: Int? = null, override var plot: String? = null,
    override var type: TvType = TvType.Live, override var rating: Int? = null, override var score: Score? = null,
    override var tags: List<String>? = null, override var duration: Int? = null,
    override var trailers: MutableList<TrailerData> = mutableListOf(),
    override var recommendations: List<SearchResponse>? = null,
    override var backgroundPosterUrl: String? = null, override var actors: List<ActorData>? = null,
    override var comingSoon: Boolean = false, override var syncData: MutableMap<String, String> = mutableMapOf(),
    override var logoUrl: String? = null, override var contentRating: String? = null,
    override var uniqueUrl: String = url
) : LoadResponse

data class TorrentLoadResponse(
    override var name: String, override var url: String, override var apiName: String,
    var magnet: String? = null, var torrent: String? = null, override var plot: String? = null,
    override var type: TvType = TvType.Torrent, override var posterUrl: String? = null,
    override var posterHeaders: Map<String, String>? = null, override var year: Int? = null,
    override var rating: Int? = null, override var score: Score? = null,
    override var tags: List<String>? = null, override var duration: Int? = null,
    override var trailers: MutableList<TrailerData> = mutableListOf(),
    override var recommendations: List<SearchResponse>? = null,
    override var backgroundPosterUrl: String? = null, override var actors: List<ActorData>? = null,
    override var comingSoon: Boolean = false, override var syncData: MutableMap<String, String> = mutableMapOf(),
    override var logoUrl: String? = null, override var contentRating: String? = null,
    override var uniqueUrl: String = url
) : LoadResponse

data class Episode(
    var data: String, var name: String? = null, var season: Int? = null, var episode: Int? = null,
    var posterUrl: String? = null, var rating: Int? = null, var score: Score? = null,
    var description: String? = null, var date: Long? = null, var runTime: Int? = null
)

data class TvSeriesLoadResponse(
    override var name: String, override var url: String, override var apiName: String,
    override var type: TvType = TvType.TvSeries, var episodes: List<Episode>,
    override var posterUrl: String? = null, override var posterHeaders: Map<String, String>? = null,
    override var year: Int? = null, override var plot: String? = null,
    override var rating: Int? = null, override var score: Score? = null,
    override var tags: List<String>? = null, override var duration: Int? = null,
    override var trailers: MutableList<TrailerData> = mutableListOf(),
    override var recommendations: List<SearchResponse>? = null,
    override var backgroundPosterUrl: String? = null, override var actors: List<ActorData>? = null,
    override var comingSoon: Boolean = false, override var syncData: MutableMap<String, String> = mutableMapOf(),
    override var showStatus: ShowStatus? = null, override var nextAiring: NextAiring? = null,
    override var seasonNames: List<SeasonData>? = null, override var logoUrl: String? = null,
    override var contentRating: String? = null, override var uniqueUrl: String = url
) : LoadResponse, EpisodeResponse

data class AnimeLoadResponse(
    override var name: String, override var url: String, override var apiName: String,
    override var type: TvType = TvType.Anime, var episodes: MutableMap<DubStatus, List<Episode>> = mutableMapOf(),
    var engName: String? = null, var japName: String? = null, var synonyms: List<String>? = null,
    override var posterUrl: String? = null, override var posterHeaders: Map<String, String>? = null,
    override var year: Int? = null, override var plot: String? = null,
    override var rating: Int? = null, override var score: Score? = null,
    override var tags: List<String>? = null, override var duration: Int? = null,
    override var trailers: MutableList<TrailerData> = mutableListOf(),
    override var recommendations: List<SearchResponse>? = null,
    override var backgroundPosterUrl: String? = null, override var actors: List<ActorData>? = null,
    override var comingSoon: Boolean = false, override var syncData: MutableMap<String, String> = mutableMapOf(),
    override var showStatus: ShowStatus? = null, override var nextAiring: NextAiring? = null,
    override var seasonNames: List<SeasonData>? = null, override var logoUrl: String? = null,
    override var contentRating: String? = null, override var uniqueUrl: String = url
) : LoadResponse, EpisodeResponse

data class SubtitleFile @JvmOverloads constructor(
    var lang: String,
    var url: String,
    var headers: Map<String, String>? = null
)

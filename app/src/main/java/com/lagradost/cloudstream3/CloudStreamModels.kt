package com.lagradost.cloudstream3

import com.lagradost.cloudstream3.utils.ExtractorLink as UtilsExtractorLink
import com.lagradost.cloudstream3.utils.Qualities as UtilsQualities
import java.util.EnumSet

typealias ExtractorLink = UtilsExtractorLink
typealias Qualities = UtilsQualities

class ErrorLoadingException(message: String? = null) : Exception(message)

data class Score(val value: Double) {
    fun toFloat(max: Int = 10): Float = (value * max).toFloat()

    companion object {
        fun from10(value: Double?): Score? = value?.let { Score(it / 10.0) }
        fun from10(value: Float?): Score? = value?.let { Score(it / 10.0) }
        fun from10(value: String?): Score? = value?.toDoubleOrNull()?.let { Score(it / 10.0) }
        fun from100(value: Int?): Score? = value?.let { Score(it / 100.0) }
        fun from(value: Double?, max: Int): Score? = value?.let { Score(it / max.toDouble()) }
        fun from(value: String?, max: Int): Score? = value?.toDoubleOrNull()?.let { Score(it / max.toDouble()) }
    }
}

enum class VPNStatus { None, MightBeNeeded, Torrent }
enum class ProviderType { DirectProvider, MetaProvider }
enum class ShowStatus { Completed, Ongoing }
enum class DubStatus(val id: Int) { None(-1), Subbed(0), Dubbed(1) }
enum class SyncIdName { MyAnimeList, AniList, Simkl, Kitsu, LocalList }

enum class TvType {
    Movie, TvSeries, Anime, AnimeMovie, OVA, Cartoon, Live,
    Others, NSFW, Documentary, AsianDrama, Torrent, Podcast, AudioBook, CustomMedia, Music
}

enum class SearchQuality {
    Cam, CamRip, HdCam, Telesync, Workprint, Telecine, Hq, Hd, Hdr,
    BlueRay, BluRay, Dvd, DvdScr, WebRip, WebDl, HDTV, SD, UHD, FourK, TenP
}

data class Actor(val name: String, val image: String? = null)
enum class ActorRole { Main, Supporting, Background }
data class ActorData(
    val actor: Actor,
    val role: ActorRole? = null,
    val roleString: String? = null,
    val voiceActor: Actor? = null
)

data class SeasonData(val season: Int, val name: String? = null)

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
    override val name: String,
    override val url: String,
    override val apiName: String,
    override var type: TvType? = TvType.Movie,
    override var posterUrl: String? = null,
    var year: Int? = null,
    override var id: Int? = null,
    override var quality: SearchQuality? = null,
    override var posterHeaders: Map<String, String>? = null,
    override var score: Score? = null
) : SearchResponse

data class TvSeriesSearchResponse(
    override val name: String,
    override val url: String,
    override val apiName: String,
    override var type: TvType? = TvType.TvSeries,
    override var posterUrl: String? = null,
    var year: Int? = null,
    var episodes: Int? = null,
    override var id: Int? = null,
    override var quality: SearchQuality? = null,
    override var posterHeaders: Map<String, String>? = null,
    override var score: Score? = null
) : SearchResponse

data class AnimeSearchResponse(
    override val name: String,
    override val url: String,
    override val apiName: String,
    override var type: TvType? = TvType.Anime,
    override var posterUrl: String? = null,
    var year: Int? = null,
    var dubStatus: EnumSet<DubStatus>? = null,
    var otherName: String? = null,
    var episodes: MutableMap<DubStatus, Int>? = null,
    override var id: Int? = null,
    override var quality: SearchQuality? = null,
    override var posterHeaders: Map<String, String>? = null,
    override var score: Score? = null
) : SearchResponse

data class LiveSearchResponse(
    override val name: String,
    override val url: String,
    override val apiName: String,
    override var type: TvType? = TvType.Live,
    override var posterUrl: String? = null,
    override var id: Int? = null,
    override var quality: SearchQuality? = null,
    override var posterHeaders: Map<String, String>? = null,
    override var score: Score? = null,
    var lang: String? = null
) : SearchResponse

data class HomePageList(
    val name: String,
    var list: List<SearchResponse>,
    val isHorizontalImages: Boolean = false
)

data class HomePageResponse(val items: List<HomePageList>, val hasNext: Boolean = false)
data class MainPageData(val name: String, val data: String, val horizontalImages: Boolean = false)
data class MainPageRequest(val name: String, val data: String, val horizontalImages: Boolean = false)

interface LoadResponse {
    val name: String
    val url: String
    val apiName: String
    val type: TvType
    var posterUrl: String?
    var posterHeaders: Map<String, String>?
    var year: Int?
    var plot: String?
    var rating: Int?
    var score: Score?
    var tags: List<String>?
    var duration: Int?
    var trailers: MutableList<String>
    var recommendations: List<SearchResponse>?
    var backgroundPosterUrl: String?
    var actors: List<ActorData>?
    var comingSoon: Boolean

    companion object {
        fun LoadResponse.addActors(actors: List<String>?) {
            this.actors = actors?.map { ActorData(Actor(it)) }
        }
        @JvmName("addActorsPair")
        fun LoadResponse.addActors(actors: List<Pair<Actor, ActorRole?>>?) {
            this.actors = actors?.map { ActorData(it.first, it.second) }
        }
        fun LoadResponse.addActorsOnly(actors: List<String>?) {
            this.actors = actors?.map { ActorData(Actor(it)) }
        }
        fun LoadResponse.addTrailer(trailerUrl: String?, header: Map<String, String>? = null, addRaw: Boolean = false) {
            if (!trailerUrl.isNullOrBlank()) this.trailers.add(trailerUrl)
        }
        fun LoadResponse.addTrailer(trailerUrls: List<String>?, header: Map<String, String>? = null, addRaw: Boolean = false) {
            trailerUrls?.filter { it.isNotBlank() }?.let { this.trailers.addAll(it) }
        }
        fun LoadResponse.addDuration(input: String?) {
            val mins = getDurationFromString(input)
            if (mins != null) this.duration = mins
        }
        fun LoadResponse.addRating(input: String?) {
            val s = input?.toDoubleOrNull() ?: return
            this.rating = if (s <= 10.0) (s * 1000).toInt() else s.toInt()
            this.score = Score.from10(s)
        }
        fun LoadResponse.addScore(input: String?) {
            this.score = Score.from10(input)
        }
        fun LoadResponse.addImdbId(id: String?) {}
        fun LoadResponse.addImdbUrl(url: String?) {}
        fun LoadResponse.addTmdbId(id: String?) {}
        fun LoadResponse.addMalId(id: Int?) {}
        fun LoadResponse.addAniListId(id: Int?) {}
        fun LoadResponse.addSimklId(id: Int?) {}
        fun LoadResponse.addKitsuId(id: String?) {}
    }
}

data class MovieLoadResponse(
    override val name: String,
    override val url: String,
    override val apiName: String,
    override val type: TvType = TvType.Movie,
    var dataUrl: String,
    override var posterUrl: String? = null,
    override var posterHeaders: Map<String, String>? = null,
    override var year: Int? = null,
    override var plot: String? = null,
    override var rating: Int? = null,
    override var score: Score? = null,
    override var tags: List<String>? = null,
    override var duration: Int? = null,
    override var trailers: MutableList<String> = mutableListOf(),
    override var recommendations: List<SearchResponse>? = null,
    override var backgroundPosterUrl: String? = null,
    override var actors: List<ActorData>? = null,
    override var comingSoon: Boolean = false
) : LoadResponse

data class LiveStreamLoadResponse(
    override val name: String,
    override val url: String,
    override val apiName: String,
    var dataUrl: String,
    override var posterUrl: String? = null,
    override var posterHeaders: Map<String, String>? = null,
    override var year: Int? = null,
    override var plot: String? = null,
    override val type: TvType = TvType.Live,
    override var rating: Int? = null,
    override var score: Score? = null,
    override var tags: List<String>? = null,
    override var duration: Int? = null,
    override var trailers: MutableList<String> = mutableListOf(),
    override var recommendations: List<SearchResponse>? = null,
    override var backgroundPosterUrl: String? = null,
    override var actors: List<ActorData>? = null,
    override var comingSoon: Boolean = false
) : LoadResponse

data class Episode(
    val data: String,
    var name: String? = null,
    var season: Int? = null,
    var episode: Int? = null,
    var posterUrl: String? = null,
    var rating: Int? = null,
    var score: Score? = null,
    var description: String? = null,
    var date: Long? = null,
    var runTime: Int? = null
)

data class TvSeriesLoadResponse(
    override val name: String,
    override val url: String,
    override val apiName: String,
    override val type: TvType = TvType.TvSeries,
    var episodes: List<Episode>,
    override var posterUrl: String? = null,
    override var posterHeaders: Map<String, String>? = null,
    override var year: Int? = null,
    override var plot: String? = null,
    override var rating: Int? = null,
    override var score: Score? = null,
    override var tags: List<String>? = null,
    override var duration: Int? = null,
    override var trailers: MutableList<String> = mutableListOf(),
    override var recommendations: List<SearchResponse>? = null,
    override var backgroundPosterUrl: String? = null,
    override var actors: List<ActorData>? = null,
    override var comingSoon: Boolean = false,
    var showStatus: ShowStatus? = null,
    var seasonNames: List<SeasonData>? = null
) : LoadResponse

data class AnimeLoadResponse(
    override val name: String,
    override val url: String,
    override val apiName: String,
    override val type: TvType = TvType.Anime,
    var episodes: MutableMap<DubStatus, List<Episode>> = mutableMapOf(),
    override var posterUrl: String? = null,
    override var posterHeaders: Map<String, String>? = null,
    override var year: Int? = null,
    override var plot: String? = null,
    override var rating: Int? = null,
    override var score: Score? = null,
    override var tags: List<String>? = null,
    override var duration: Int? = null,
    override var trailers: MutableList<String> = mutableListOf(),
    override var recommendations: List<SearchResponse>? = null,
    override var backgroundPosterUrl: String? = null,
    override var actors: List<ActorData>? = null,
    override var comingSoon: Boolean = false,
    var showStatus: ShowStatus? = null
) : LoadResponse

data class SubtitleFile @JvmOverloads constructor(
    var lang: String,
    var url: String,
    var headers: Map<String, String>? = null
)

package com.lagradost.cloudstream3

import com.lagradost.cloudstream3.utils.ExtractorLink as UtilsExtractorLink
import com.lagradost.cloudstream3.utils.Qualities as UtilsQualities

typealias ExtractorLink = UtilsExtractorLink
typealias Qualities = UtilsQualities

class ErrorLoadingException(message: String? = null) : Exception(message)

enum class VPNStatus {
    None,
    MightBeNeeded,
    Torrent
}

enum class ProviderType {
    DirectProvider,
    MetaProvider
}

enum class ShowStatus {
    Completed,
    Ongoing
}

enum class DubStatus(val id: Int) {
    None(-1),
    Subbed(0),
    Dubbed(1)
}

enum class TvType {
    Movie,
    TvSeries,
    Anime,
    AnimeMovie,
    OVA,
    Cartoon,
    Live,
    Others,
    NSFW,
    Documentary,
    AsianDrama,
    Torrent
}

enum class SearchQuality {
    Cam,
    CamRip,
    HdCam,
    Telesync,
    Workprint,
    Telecine,
    Hq,
    Hd,
    Hdr,
    BlueRay,
    BluRay,
    Dvd,
    DvdScr,
    WebRip,
    WebDl,
    HDTV,
    SD,
    UHD,
    FourK,
    TenP
}

data class Actor(
    val name: String,
    val image: String? = null
)

enum class ActorRole {
    Main,
    Supporting,
    Background
}

data class ActorData(
    val actor: Actor,
    val role: ActorRole? = null,
    val roleString: String? = null,
    val voiceActor: Actor? = null
)

interface SearchResponse {
    val name: String
    val url: String
    val apiName: String
    var type: TvType?
    var posterUrl: String?
    var posterHeaders: Map<String, String>?
    var id: Int?
    var quality: SearchQuality?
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
    override var posterHeaders: Map<String, String>? = null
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
    override var posterHeaders: Map<String, String>? = null
) : SearchResponse

data class AnimeSearchResponse(
    override val name: String,
    override val url: String,
    override val apiName: String,
    override var type: TvType? = TvType.Anime,
    override var posterUrl: String? = null,
    var year: Int? = null,
    override var id: Int? = null,
    var dubStatus: EnumSetHolder? = null,
    override var quality: SearchQuality? = null,
    override var posterHeaders: Map<String, String>? = null
) : SearchResponse

class EnumSetHolder

data class HomePageList(
    val name: String,
    val list: List<SearchResponse>,
    val isHorizontalImages: Boolean = false
)

data class HomePageResponse(
    val items: List<HomePageList>,
    val hasNext: Boolean = false
)

data class MainPageData(
    val name: String,
    val data: String,
    val horizontalImages: Boolean = false
)

data class MainPageRequest(
    val name: String,
    val data: String,
    val horizontalImages: Boolean = false
)

interface LoadResponse {
    val name: String
    val url: String
    val apiName: String
    val type: TvType
    var posterUrl: String?
    var year: Int?
    var plot: String?
    var rating: Int?
    var tags: List<String>?
    var duration: Int?
    var trailers: MutableList<String>
    var recommendations: List<SearchResponse>?
    var backgroundPosterUrl: String?
    var actors: List<ActorData>?
    var comingSoon: Boolean

    companion object {
        suspend fun LoadResponse.addActors(actors: List<String>?) {
            this.actors = actors?.map { ActorData(Actor(it)) }
        }

        suspend fun LoadResponse.addTrailer(trailer: String?) {
            if (!trailer.isNullOrBlank()) {
                this.trailers.add(trailer)
            }
        }

        fun LoadResponse.addDuration(input: String?) {
            val mins = input?.filter { it.isDigit() }?.toIntOrNull()
            if (mins != null) this.duration = mins
        }

        fun LoadResponse.addRating(input: String?) {
            val score = input?.toDoubleOrNull()
            if (score != null) {
                this.rating = if (score <= 10.0) (score * 1000).toInt() else score.toInt()
            }
        }
    }
}

data class MovieLoadResponse(
    override val name: String,
    override val url: String,
    override val apiName: String,
    override val type: TvType = TvType.Movie,
    var dataUrl: String,
    override var posterUrl: String? = null,
    override var year: Int? = null,
    override var plot: String? = null,
    override var rating: Int? = null,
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
    var description: String? = null,
    var date: Long? = null
)

data class TvSeriesLoadResponse(
    override val name: String,
    override val url: String,
    override val apiName: String,
    override val type: TvType = TvType.TvSeries,
    var episodes: List<Episode>,
    override var posterUrl: String? = null,
    override var year: Int? = null,
    override var plot: String? = null,
    override var rating: Int? = null,
    override var tags: List<String>? = null,
    override var duration: Int? = null,
    override var trailers: MutableList<String> = mutableListOf(),
    override var recommendations: List<SearchResponse>? = null,
    override var backgroundPosterUrl: String? = null,
    override var actors: List<ActorData>? = null,
    override var comingSoon: Boolean = false,
    var showStatus: ShowStatus? = null
) : LoadResponse

data class AnimeLoadResponse(
    override val name: String,
    override val url: String,
    override val apiName: String,
    override val type: TvType = TvType.Anime,
    var episodes: MutableMap<DubStatus, List<Episode>> = mutableMapOf(),
    override var posterUrl: String? = null,
    override var year: Int? = null,
    override var plot: String? = null,
    override var rating: Int? = null,
    override var tags: List<String>? = null,
    override var duration: Int? = null,
    override var trailers: MutableList<String> = mutableListOf(),
    override var recommendations: List<SearchResponse>? = null,
    override var backgroundPosterUrl: String? = null,
    override var actors: List<ActorData>? = null,
    override var comingSoon: Boolean = false,
    var showStatus: ShowStatus? = null
) : LoadResponse

data class SubtitleFile(
    val lang: String,
    val url: String,
    val headers: Map<String, String>? = null
)


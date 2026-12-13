package com.netflixclone.data

import com.netflixclone.data_models.Episode
import com.netflixclone.data_models.Media
import com.netflixclone.data_models.Movie
import com.netflixclone.data_models.Season
import com.netflixclone.data_models.TvShow
import com.netflixclone.data_models.toMediaMovie
import com.netflixclone.data_models.toMediaTvShow
import com.netflixclone.network.models.MovieDetailsResponse
import com.netflixclone.network.models.PageResponse
import com.netflixclone.network.models.TvDetailsResponse
import com.netflixclone.network.models.TvSeasonDetailsResponse
import com.netflixclone.network.models.VideosResponse

object DemoData {

    private const val STREAM_BIG_BUCK_BUNNY =
        "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/BigBuckBunny.mp4"
    private const val STREAM_SINTEL =
        "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/Sintel.mp4"
    private const val STREAM_TEARS_OF_STEEL =
        "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/TearsOfSteel.mp4"
    private const val STREAM_ELEPHANTS_DREAM =
        "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/ElephantsDream.mp4"

    private val fallbackStreams = listOf(
        STREAM_BIG_BUCK_BUNNY,
        STREAM_SINTEL,
        STREAM_TEARS_OF_STEEL,
        STREAM_ELEPHANTS_DREAM,
    )

    private val streamById: Map<Int, String> = mapOf(
        900001 to STREAM_BIG_BUCK_BUNNY,
        900002 to STREAM_SINTEL,
        900003 to STREAM_TEARS_OF_STEEL,
        900004 to STREAM_BIG_BUCK_BUNNY,
        900005 to STREAM_ELEPHANTS_DREAM,
        900006 to STREAM_TEARS_OF_STEEL,
        910001 to STREAM_SINTEL,
        910002 to STREAM_TEARS_OF_STEEL,
        910003 to STREAM_BIG_BUCK_BUNNY,
        910004 to STREAM_ELEPHANTS_DREAM,
    )

    fun getStreamUrlForMedia(id: Int, title: String? = null): String {
        streamById[id]?.let { return it }
        val normalized = title?.lowercase().orEmpty()
        return when {
            normalized.contains("sintel") -> STREAM_SINTEL
            normalized.contains("tears") -> STREAM_TEARS_OF_STEEL
            normalized.contains("elephant") -> STREAM_ELEPHANTS_DREAM
            normalized.contains("bunny") -> STREAM_BIG_BUCK_BUNNY
            else -> fallbackStreams[kotlin.math.abs(id) % fallbackStreams.size]
        }
    }

    fun getStreamUrlForEpisode(episodeId: Int, episodeNumber: Int): String {
        val index = kotlin.math.abs(episodeId + episodeNumber) % fallbackStreams.size
        return fallbackStreams[index]
    }

    val movies: List<Movie> = listOf(
        Movie(
            id = 900001,
            title = "Big Buck Bunny",
            posterPath = "https://picsum.photos/seed/nightflix1/400/600",
            backdropPath = "https://picsum.photos/seed/nightflix1bg/800/450",
            overview = "A gentle giant rabbit wakes up to a peaceful morning in the forest, until three mischievous rodents push his patience too far.",
            releaseDate = "2008-04-10",
            voteAverage = 7.9,
            genreIds = listOf(16, 35, 12),
        ),
        Movie(
            id = 900002,
            title = "Sintel",
            posterPath = "https://picsum.photos/seed/nightflix2/400/600",
            backdropPath = "https://picsum.photos/seed/nightflix2bg/800/450",
            overview = "A lone wanderer crosses frozen peaks and ancient ruins in search of the baby dragon she rescued and raised as her own.",
            releaseDate = "2010-09-27",
            voteAverage = 8.4,
            genreIds = listOf(16, 14, 12),
        ),
        Movie(
            id = 900003,
            title = "Tears of Steel",
            posterPath = "https://picsum.photos/seed/nightflix3/400/600",
            backdropPath = "https://picsum.photos/seed/nightflix3bg/800/450",
            overview = "In a futuristic Amsterdam overrun by rogue machines, a team of warriors and scientists attempt to rewrite a fateful memory.",
            releaseDate = "2012-09-26",
            voteAverage = 7.6,
            genreIds = listOf(28, 878, 53),
        ),
        Movie(
            id = 900004,
            title = "Cosmos Laundromat",
            posterPath = "https://picsum.photos/seed/nightflix4/400/600",
            backdropPath = "https://picsum.photos/seed/nightflix4bg/800/450",
            overview = "On a desolate island, a gloomy sheep named Franck meets a quirky salesman who offers him the chance to live any life he chooses.",
            releaseDate = "2015-08-10",
            voteAverage = 8.1,
            genreIds = listOf(16, 878, 18),
        ),
        Movie(
            id = 900005,
            title = "Elephant's Dream",
            posterPath = "https://picsum.photos/seed/nightflix5/400/600",
            backdropPath = "https://picsum.photos/seed/nightflix5bg/800/450",
            overview = "Two travelers explore the surreal, labyrinthine interior of an endless mechanical world where reality bends to imagination.",
            releaseDate = "2006-03-24",
            voteAverage = 7.4,
            genreIds = listOf(16, 878, 9648),
        ),
        Movie(
            id = 900006,
            title = "Agent 327: Operation Barbershop",
            posterPath = "https://picsum.photos/seed/nightflix6/400/600",
            backdropPath = "https://picsum.photos/seed/nightflix6bg/800/450",
            overview = "Secret agent Hendrik IJzerbroot steps into an ordinary Amsterdam barbershop only to uncover a high-stakes criminal syndicate.",
            releaseDate = "2017-05-15",
            voteAverage = 8.2,
            genreIds = listOf(28, 16, 35),
        ),
    )

    val actionMovies: List<Movie> = listOf(
        movies[2],
        movies[5],
        movies[1],
        movies[3],
        movies[0],
        movies[4],
    )

    val tvShows: List<TvShow> = listOf(
        TvShow(
            id = 910001,
            name = "Nightflix Originals: Open Cinema",
            posterPath = "https://picsum.photos/seed/nightflix7/400/600",
            backdropPath = "https://picsum.photos/seed/nightflix7bg/800/450",
            overview = "An anthology series showcasing visionary open-source short films, director breakdowns, and behind-the-scenes craft.",
            firstAirDate = "2023-06-14",
            voteAverage = 8.6,
            genreIds = listOf(99, 18, 878),
        ),
        TvShow(
            id = 910002,
            name = "Neon Horizon",
            posterPath = "https://picsum.photos/seed/nightflix8/400/600",
            backdropPath = "https://picsum.photos/seed/nightflix8bg/800/450",
            overview = "In a rain-drenched coastal megacity, a rogue signal analyst uncovers an encrypted broadcast predicting disasters before they strike.",
            firstAirDate = "2024-02-09",
            voteAverage = 8.5,
            genreIds = listOf(878, 53, 9648),
        ),
        TvShow(
            id = 910003,
            name = "Shadow Circuit",
            posterPath = "https://picsum.photos/seed/nightflix9/400/600",
            backdropPath = "https://picsum.photos/seed/nightflix9bg/800/450",
            overview = "Underground street racers and hackers team up to expose a corrupt tech conglomerate controlling the city's transit grid.",
            firstAirDate = "2022-11-18",
            voteAverage = 8.0,
            genreIds = listOf(28, 80, 53),
        ),
        TvShow(
            id = 910004,
            name = "Starlight Archive",
            posterPath = "https://picsum.photos/seed/nightflix10/400/600",
            backdropPath = "https://picsum.photos/seed/nightflix10bg/800/450",
            overview = "A deep-space recovery crew decodes lost ship logs from forgotten colonies across the outer rim.",
            firstAirDate = "2025-01-20",
            voteAverage = 8.3,
            genreIds = listOf(12, 878, 18),
        ),
    )

    val trendingMedia: List<Media> = listOf(
        movies[1].toMediaMovie(),
        tvShows[1].toMediaTvShow(),
        movies[2].toMediaMovie(),
        tvShows[0].toMediaTvShow(),
        movies[5].toMediaMovie(),
        tvShows[2].toMediaTvShow(),
        movies[0].toMediaMovie(),
        tvShows[3].toMediaTvShow(),
    )

    val heroMedia: Media = movies[1].toMediaMovie()

    fun getMovieDetails(id: Int): MovieDetailsResponse {
        val movie = movies.firstOrNull { it.id == id } ?: movies.first()
        val similar = movies.filter { it.id != movie.id }
        return MovieDetailsResponse(
            id = movie.id,
            title = movie.title,
            posterPath = movie.posterPath,
            backdropPath = movie.backdropPath,
            overview = movie.overview,
            releaseDate = movie.releaseDate,
            voteAverage = movie.voteAverage,
            runtime = 104,
            similar = PageResponse(
                page = 1,
                results = similar,
                totalPages = 1,
                totalResults = similar.size,
            ),
            videos = VideosResponse(emptyList()),
        )
    }

    fun getTvDetails(id: Int): TvDetailsResponse {
        val tv = tvShows.firstOrNull { it.id == id } ?: tvShows.first()
        val similar = tvShows.filter { it.id != tv.id }
        val seasons = listOf(
            Season(
                id = tv.id * 10 + 1,
                name = "Season 1",
                seasonNumber = 1,
                posterPath = tv.posterPath,
                overview = "The opening chapter of ${tv.name}.",
                airDate = tv.firstAirDate,
            ),
            Season(
                id = tv.id * 10 + 2,
                name = "Season 2",
                seasonNumber = 2,
                posterPath = tv.posterPath,
                overview = "New mysteries unfold in Season 2 of ${tv.name}.",
                airDate = tv.firstAirDate,
            ),
        )
        return TvDetailsResponse(
            id = tv.id,
            name = tv.name,
            posterPath = tv.posterPath,
            backdropPath = tv.backdropPath,
            overview = tv.overview,
            firstAirDate = tv.firstAirDate,
            voteAverage = tv.voteAverage,
            seasons = seasons,
            similar = PageResponse(
                page = 1,
                results = similar,
                totalPages = 1,
                totalResults = similar.size,
            ),
            videos = VideosResponse(emptyList()),
        )
    }

    fun getTvSeasonDetails(tvId: Int, seasonNumber: Int): TvSeasonDetailsResponse {
        val tv = tvShows.firstOrNull { it.id == tvId } ?: tvShows.first()
        val episodes = (1..4).map { epNum ->
            Episode(
                id = tv.id * 100 + seasonNumber * 10 + epNum,
                name = "Episode $epNum: Chapter $seasonNumber.$epNum",
                episodeNumber = epNum,
                stillPath = "https://picsum.photos/seed/nightflixep${seasonNumber}_$epNum/480/270",
                overview = "In Season $seasonNumber, Episode $epNum of ${tv.name}, the crew faces an unexpected twist that raises the stakes.",
                airDate = tv.firstAirDate ?: "2024-01-01",
                voteAverage = tv.voteAverage,
            )
        }
        return TvSeasonDetailsResponse(
            id = tv.id * 10 + seasonNumber,
            seasonNumber = seasonNumber,
            name = "Season $seasonNumber",
            posterPath = tv.posterPath,
            overview = "Season $seasonNumber of ${tv.name}.",
            airDate = tv.firstAirDate,
            episodes = episodes,
        )
    }

    fun searchMedia(query: String): List<Media> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return trendingMedia
        val matchedMovies = movies
            .filter { it.title.lowercase().contains(q) || it.overview.lowercase().contains(q) }
            .map { it.toMediaMovie() }
        val matchedShows = tvShows
            .filter { it.name.lowercase().contains(q) || it.overview.lowercase().contains(q) }
            .map { it.toMediaTvShow() }
        return (matchedMovies + matchedShows).ifEmpty { trendingMedia }
    }
}

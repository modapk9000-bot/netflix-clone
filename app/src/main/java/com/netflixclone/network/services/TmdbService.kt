package com.netflixclone.network.services

import com.netflixclone.BuildConfig
import com.netflixclone.constants.hasValidTmdbApiKey
import com.netflixclone.data_models.Media
import com.netflixclone.data_models.Movie
import com.netflixclone.data_models.TvShow
import com.netflixclone.network.models.*
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

interface TmdbService {
    @GET("trending/all/{time_window}")
    suspend fun fetchTrending(
        @Path("time_window") timeWindow: String,
        @Query("page") page: Int,
    ): PageResponse<Media>

    @GET("movie/upcoming")
    suspend fun fetchUpcomingMovies(@Query("page") page: Int): PageResponse<Movie>

    @GET("movie/popular")
    suspend fun fetchPopularMovies(@Query("page") page: Int): PageResponse<Movie>

    @GET("movie/{id}?append_to_response=similar,videos")
    suspend fun fetchMovieDetails(@Path("id") movieId: Int): MovieDetailsResponse

    @GET("movie/{id}/similar")
    suspend fun fetchSimilarMovies(@Path("id") movieId: Int): PageResponse<Movie>

    @GET("movie/{id}/videos")
    suspend fun fetchMovieVideos(@Path("id") movieId: Int): VideosResponse

    @GET("tv/popular")
    suspend fun fetchPopularTvShows(@Query("page") page: Int): PageResponse<TvShow>

    @GET("tv/top_rated")
    suspend fun fetchTopRatedTvs(): PageResponse<TvShow>

    @GET("tv/{id}?append_to_response=similar,videos")
    suspend fun fetchTvDetails(@Path("id") tvId: Int): TvDetailsResponse

    @GET("tv/{id}/similar")
    suspend fun fetchSimilarTvs(@Path("id") tvId: Int): PageResponse<TvShow>

    @GET("tv/{id}/videos")
    suspend fun fetchTvVideos(@Path("id") tvId: Int): VideosResponse

    @GET("tv/{tv_id}/season/{season_number}")
    suspend fun fetchTvSeasonDetails(
        @Path("tv_id") tvId: Int,
        @Path("season_number") seasonNumber: Int,
    ): TvSeasonDetailsResponse

    @GET("search/multi")
    suspend fun fetchSearchResults(
        @Query("query") query: String,
        @Query("page") page: Int,
    ): MediaResponse

    @GET("discover/movie")
    suspend fun discoverMovies(
        @Query("with_genres") withGenres: String?,
        @Query("sort_by") sortBy: String?,
        @Query("vote_count.gte") voteCountGreater: Int?,
        @Query("with_watch_providers") withWatchProviders: Int?,
        @Query("watch_region") watchRegion: String?,
    ): PageResponse<Movie>

    @GET("discover/tv")
    suspend fun discoverTvShows(
        @Query("with_genres") withGenres: String?,
        @Query("sort_by") sortBy: String?,
        @Query("vote_count.gte") voteCountGreater: Int?,
        @Query("with_watch_providers") withWatchProviders: Int?,
        @Query("watch_region") watchRegion: String?,
    ): PageResponse<TvShow>
}

class SafeTmdbService(
    private val delegate: TmdbService?,
) : TmdbService {

    private val isConfigured: Boolean
        get() = delegate != null && hasValidTmdbApiKey(BuildConfig.API_KEY)

    private suspend inline fun <T> safeCall(
        fallback: () -> T,
        block: (TmdbService) -> T,
    ): T {
        val service = delegate
        if (!isConfigured || service == null) return fallback()
        return try {
            block(service)
        } catch (_: Exception) {
            fallback()
        }
    }

    private fun <T> emptyPage(page: Int = 1): PageResponse<T> = PageResponse(
        page = page,
        results = emptyList(),
        totalPages = 1,
        totalResults = 0,
    )

    override suspend fun fetchTrending(timeWindow: String, page: Int): PageResponse<Media> =
        safeCall(fallback = { emptyPage(page) }) { it.fetchTrending(timeWindow, page) }

    override suspend fun fetchUpcomingMovies(page: Int): PageResponse<Movie> =
        safeCall(fallback = { emptyPage(page) }) { it.fetchUpcomingMovies(page) }

    override suspend fun fetchPopularMovies(page: Int): PageResponse<Movie> =
        safeCall(fallback = { emptyPage(page) }) { it.fetchPopularMovies(page) }

    override suspend fun fetchMovieDetails(movieId: Int): MovieDetailsResponse =
        safeCall(
            fallback = {
                MovieDetailsResponse(
                    id = movieId,
                    title = "Nightflix",
                    posterPath = null,
                    backdropPath = null,
                    overview = "Add a TMDB API key to load live movie details.",
                    releaseDate = null,
                    voteAverage = 0.0,
                    runtime = null,
                    similar = emptyPage(),
                    videos = VideosResponse(emptyList()),
                )
            }
        ) { it.fetchMovieDetails(movieId) }

    override suspend fun fetchSimilarMovies(movieId: Int): PageResponse<Movie> =
        safeCall(fallback = { emptyPage() }) { it.fetchSimilarMovies(movieId) }

    override suspend fun fetchMovieVideos(movieId: Int): VideosResponse =
        safeCall(fallback = { VideosResponse(emptyList()) }) { it.fetchMovieVideos(movieId) }

    override suspend fun fetchPopularTvShows(page: Int): PageResponse<TvShow> =
        safeCall(fallback = { emptyPage(page) }) { it.fetchPopularTvShows(page) }

    override suspend fun fetchTopRatedTvs(): PageResponse<TvShow> =
        safeCall(fallback = { emptyPage() }) { it.fetchTopRatedTvs() }

    override suspend fun fetchTvDetails(tvId: Int): TvDetailsResponse =
        safeCall(
            fallback = {
                TvDetailsResponse(
                    id = tvId,
                    name = "Nightflix",
                    posterPath = null,
                    backdropPath = null,
                    overview = "Add a TMDB API key to load live TV show details.",
                    firstAirDate = null,
                    voteAverage = 0.0,
                    seasons = emptyList(),
                    similar = emptyPage(),
                    videos = VideosResponse(emptyList()),
                )
            }
        ) { it.fetchTvDetails(tvId) }

    override suspend fun fetchSimilarTvs(tvId: Int): PageResponse<TvShow> =
        safeCall(fallback = { emptyPage() }) { it.fetchSimilarTvs(tvId) }

    override suspend fun fetchTvVideos(tvId: Int): VideosResponse =
        safeCall(fallback = { VideosResponse(emptyList()) }) { it.fetchTvVideos(tvId) }

    override suspend fun fetchTvSeasonDetails(
        tvId: Int,
        seasonNumber: Int,
    ): TvSeasonDetailsResponse =
        safeCall(
            fallback = {
                TvSeasonDetailsResponse(
                    id = tvId,
                    seasonNumber = seasonNumber,
                    name = "Season $seasonNumber",
                    posterPath = null,
                    overview = "",
                    airDate = null,
                    episodes = emptyList(),
                )
            }
        ) { it.fetchTvSeasonDetails(tvId, seasonNumber) }

    override suspend fun fetchSearchResults(query: String, page: Int): MediaResponse =
        safeCall(
            fallback = {
                MediaResponse(
                    page = page,
                    results = emptyList(),
                    totalPages = 1,
                    totalResults = 0,
                )
            }
        ) { it.fetchSearchResults(query, page) }

    override suspend fun discoverMovies(
        withGenres: String?,
        sortBy: String?,
        voteCountGreater: Int?,
        withWatchProviders: Int?,
        watchRegion: String?,
    ): PageResponse<Movie> =
        safeCall(fallback = { emptyPage() }) {
            it.discoverMovies(
                withGenres,
                sortBy,
                voteCountGreater,
                withWatchProviders,
                watchRegion,
            )
        }

    override suspend fun discoverTvShows(
        withGenres: String?,
        sortBy: String?,
        voteCountGreater: Int?,
        withWatchProviders: Int?,
        watchRegion: String?,
    ): PageResponse<TvShow> =
        safeCall(fallback = { emptyPage() }) {
            it.discoverTvShows(
                withGenres,
                sortBy,
                voteCountGreater,
                withWatchProviders,
                watchRegion,
            )
        }
}

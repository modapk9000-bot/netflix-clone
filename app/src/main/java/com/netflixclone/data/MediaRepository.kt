package com.netflixclone.data

import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import com.netflixclone.BuildConfig
import com.netflixclone.constants.hasValidTmdbApiKey
import com.netflixclone.data_models.Media
import com.netflixclone.data_models.Movie
import com.netflixclone.data_models.TvShow
import com.netflixclone.network.models.MediaResponse
import com.netflixclone.network.models.MovieDetailsResponse
import com.netflixclone.network.models.PageResponse
import com.netflixclone.network.models.TvDetailsResponse
import com.netflixclone.network.models.TvSeasonDetailsResponse
import com.netflixclone.network.services.ApiClient
import kotlinx.coroutines.flow.Flow

val defaultPagingConfig = PagingConfig(
    pageSize = MediaRepository.NETWORK_PAGE_SIZE,
    enablePlaceholders = false
)

object MediaRepository {
    private var upcomingMovies: Flow<PagingData<Movie>>? = null
    private var popularMovies: Flow<PagingData<Movie>>? = null
    private var popularTvShows: Flow<PagingData<TvShow>>? = null

    private fun useLiveTmdb(): Boolean = hasValidTmdbApiKey(BuildConfig.API_KEY)

    private fun isDemoId(id: Int): Boolean = id >= 900000

    fun getUpcomingMovies(): Flow<PagingData<Movie>> {
        if (upcomingMovies != null) {
            return upcomingMovies!!
        }
        upcomingMovies = Pager(
            config = defaultPagingConfig,
            pagingSourceFactory = { UpcomingMoviesPagingSource() }
        ).flow
        return upcomingMovies!!
    }

    fun getPopularMoviesStream(): Flow<PagingData<Movie>> {
        if (popularMovies != null) {
            return popularMovies!!
        }
        popularMovies = Pager(
            config = defaultPagingConfig,
            pagingSourceFactory = { PopularMoviesPagingSource() }
        ).flow
        return popularMovies!!
    }

    fun getPopularTvShowsStream(): Flow<PagingData<TvShow>> {
        if (popularTvShows != null) {
            return popularTvShows!!
        }
        popularTvShows = Pager(
            config = defaultPagingConfig,
            pagingSourceFactory = { PopularTvShowsPagingSource() }
        ).flow
        return popularTvShows!!
    }

    suspend fun fetchTrending(timeWindow: String = "week", page: Int = 1): PageResponse<Media> {
        if (useLiveTmdb()) {
            val response = ApiClient.TMDB.fetchTrending(timeWindow, page)
            if (response.results.isNotEmpty()) return response
        }
        return PageResponse(
            page = 1,
            results = DemoData.trendingMedia,
            totalPages = 1,
            totalResults = DemoData.trendingMedia.size,
        )
    }

    suspend fun fetchMovieDetails(id: Int): MovieDetailsResponse {
        if (useLiveTmdb() && !isDemoId(id)) {
            val response = ApiClient.TMDB.fetchMovieDetails(id)
            if (response.posterPath != null || response.backdropPath != null) return response
        }
        return DemoData.getMovieDetails(id)
    }

    suspend fun fetchTvShowDetails(id: Int): TvDetailsResponse {
        if (useLiveTmdb() && !isDemoId(id)) {
            val response = ApiClient.TMDB.fetchTvDetails(id)
            if (response.posterPath != null || response.backdropPath != null) return response
        }
        return DemoData.getTvDetails(id)
    }

    suspend fun fetchSimilarMovies(id: Int): PageResponse<Movie> {
        if (useLiveTmdb() && !isDemoId(id)) {
            val response = ApiClient.TMDB.fetchSimilarMovies(id)
            if (response.results.isNotEmpty()) return response
        }
        val similar = DemoData.movies.filter { it.id != id }
        return PageResponse(1, similar, 1, similar.size)
    }

    suspend fun fetchSimilarTvShows(id: Int): PageResponse<TvShow> {
        if (useLiveTmdb() && !isDemoId(id)) {
            val response = ApiClient.TMDB.fetchSimilarTvs(id)
            if (response.results.isNotEmpty()) return response
        }
        val similar = DemoData.tvShows.filter { it.id != id }
        return PageResponse(1, similar, 1, similar.size)
    }

    suspend fun fetchMovieVideos(id: Int) = ApiClient.TMDB.fetchMovieVideos(id)

    suspend fun fetchTvShowVideos(id: Int) = ApiClient.TMDB.fetchTvVideos(id)

    suspend fun fetchTvShowSeasonDetails(id: Int, seasonNumber: Int): TvSeasonDetailsResponse {
        if (useLiveTmdb() && !isDemoId(id)) {
            val response = ApiClient.TMDB.fetchTvSeasonDetails(id, seasonNumber)
            if (response.episodes.isNotEmpty()) return response
        }
        return DemoData.getTvSeasonDetails(id, seasonNumber)
    }

    suspend fun fetchPopularMovies(page: Int): PageResponse<Movie> {
        if (useLiveTmdb()) {
            val response = ApiClient.TMDB.fetchPopularMovies(page)
            if (response.results.isNotEmpty()) return response
        }
        return PageResponse(1, DemoData.movies, 1, DemoData.movies.size)
    }

    suspend fun fetchPopularTvShows(page: Int): PageResponse<TvShow> {
        if (useLiveTmdb()) {
            val response = ApiClient.TMDB.fetchPopularTvShows(page)
            if (response.results.isNotEmpty()) return response
        }
        return PageResponse(1, DemoData.tvShows, 1, DemoData.tvShows.size)
    }

    suspend fun fetchSearchResults(query: String, page: Int): MediaResponse {
        if (useLiveTmdb()) {
            val response = ApiClient.TMDB.fetchSearchResults(query, page)
            if (response.results.isNotEmpty()) return response
        }
        val results = DemoData.searchMedia(query)
        return MediaResponse(1, results, 1, results.size)
    }

    suspend fun discoverMovies(
        withGenres: String? = null,
        sortBy: String? = null,
        voteCountGreater: Int? = null,
        withWatchProviders: Int? = null,
        watchRegion: String? = null,
    ): PageResponse<Movie> {
        if (useLiveTmdb()) {
            val response = ApiClient.TMDB.discoverMovies(
                withGenres,
                sortBy,
                voteCountGreater,
                withWatchProviders,
                watchRegion
            )
            if (response.results.isNotEmpty()) return response
        }
        return PageResponse(1, DemoData.actionMovies, 1, DemoData.actionMovies.size)
    }

    suspend fun discoverTvShows(
        withGenres: String? = null,
        sortBy: String? = null,
        voteCountGreater: Int? = null,
        withWatchProviders: Int? = null,
        watchRegion: String? = null,
    ): PageResponse<TvShow> {
        if (useLiveTmdb()) {
            val response = ApiClient.TMDB.discoverTvShows(
                withGenres,
                sortBy,
                voteCountGreater,
                withWatchProviders,
                watchRegion
            )
            if (response.results.isNotEmpty()) return response
        }
        return PageResponse(1, DemoData.tvShows, 1, DemoData.tvShows.size)
    }

    const val NETWORK_PAGE_SIZE = 20
}

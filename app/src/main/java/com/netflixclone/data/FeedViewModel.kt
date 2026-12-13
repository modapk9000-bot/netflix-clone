package com.netflixclone.data

import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.LiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.LivePagedListBuilder
import androidx.paging.PagedList
import com.netflixclone.data_models.*
import com.netflixclone.plugins.PluginRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.*
import java.util.*
import javax.inject.Inject

sealed class FeedItem {
    data class Header(val data: Media) : FeedItem()
    data class HorizontalList(
        val title: String,
        val data: List<Media>,
        val isLarge: Boolean = false,
    ) : FeedItem()
}

@HiltViewModel
class FeedViewModel @Inject constructor() : ViewModel() {
    var feedItemsSourceFactory: FeedItemsSourceFactory? = null

    var feedList = mutableStateOf(Resource(data = buildDemoFeed()))
        private set

    var isLoadingPluginFeed = mutableStateOf(false)
        private set

    var pluginErrorMessage = mutableStateOf<String?>(null)
        private set

    fun getFeedPagedList(): LiveData<PagedList<com.netflixclone.data_models.FeedItem>> {
        feedItemsSourceFactory = FeedItemsSourceFactory(viewModelScope)
        return LivePagedListBuilder(feedItemsSourceFactory!!, getPagedListConfig()).build()
    }

    private fun getPagedListConfig(): PagedList.Config {
        return PagedList.Config.Builder()
            .setEnablePlaceholders(false)
            .setInitialLoadSizeHint(5)
            .setPageSize(10)
            .build()
    }

    private fun buildDemoFeed(): List<FeedItem> {
        return listOf(
            FeedItem.Header(DemoData.heroMedia),
            FeedItem.HorizontalList(
                "Popular Movies",
                DemoData.movies.map { it.toMediaMovie() },
            ),
            FeedItem.HorizontalList(
                "Only on Nightflix",
                DemoData.tvShows.map { it.toMediaTvShow() },
                true,
            ),
            FeedItem.HorizontalList(
                "Blockbuster Action",
                DemoData.actionMovies.map { it.toMediaMovie() },
                false,
            ),
            FeedItem.HorizontalList(
                "Popular TV Shows",
                DemoData.tvShows.map { it.toMediaTvShow() },
                false,
            ),
            FeedItem.HorizontalList(
                "Top Trending",
                DemoData.trendingMedia,
                true,
            ),
        )
    }

    fun fetchData(selectedProviderName: String? = null) = viewModelScope.launch(Dispatchers.IO) {
        isLoadingPluginFeed.value = true
        val pluginRows = try {
            PluginRepository.fetchHomeRows(selectedProviderName = selectedProviderName)
        } catch (t: Throwable) {
            PluginRepository.lastPluginError = "${t.javaClass.name}: ${t.message}"
            emptyList()
        }
        isLoadingPluginFeed.value = false
        pluginErrorMessage.value = PluginRepository.lastPluginError

        if (pluginRows.isNotEmpty()) {
            feedList.value = Resource(data = pluginRows)
            return@launch
        }

        val trendingFirstDeferred = async { fetchTrendingFirst() }
        val popularMoviesDeferred = async { fetchPopularMovies() }
        val nightflixTvShowsDeferred = async { discoverNightflixTvShows() }
        val actionMoviesDeferred = async { discoverActionMovies() }
        val popularTvShowsDeferred = async { fetchPopularTvShows() }
        val trendingDeferred = async { fetchTrending() }

        val trendingFirst = trendingFirstDeferred.await() ?: DemoData.heroMedia
        val popularMovies = popularMoviesDeferred.await().orEmpty().ifEmpty { DemoData.movies }
        val nightflixTvShows = nightflixTvShowsDeferred.await().orEmpty().ifEmpty { DemoData.tvShows }
        val actionMovies = actionMoviesDeferred.await().orEmpty().ifEmpty { DemoData.actionMovies }
        val popularTvShows = popularTvShowsDeferred.await().orEmpty().ifEmpty { DemoData.tvShows }
        val trending = trendingDeferred.await().orEmpty().ifEmpty { DemoData.trendingMedia }

        val results = listOf(
            FeedItem.Header(trendingFirst),
            FeedItem.HorizontalList(
                "Popular Movies",
                popularMovies.map { it.toMediaMovie() },
            ),
            FeedItem.HorizontalList(
                "Only on Nightflix",
                nightflixTvShows.map { it.toMediaTvShow() },
                true,
            ),
            FeedItem.HorizontalList(
                "Blockbuster Action",
                actionMovies.map { it.toMediaMovie() },
                false,
            ),
            FeedItem.HorizontalList(
                "Popular TV Shows",
                popularTvShows.map { it.toMediaTvShow() },
                false,
            ),
            FeedItem.HorizontalList(
                "Top Trending",
                trending,
                true,
            ),
        )
        feedList.value = Resource(data = results)
    }

    private suspend fun fetchTrendingFirst(): Media? {
        return try {
            val response = MediaRepository.fetchTrending("day")
            val filteredResults = response.results.filter { it.mediaType != MediaType.PERSON }
            if (filteredResults.isNotEmpty()) {
                val dayOfMonth = Calendar.getInstance().get(Calendar.DAY_OF_MONTH)
                val filteredResultsCount = filteredResults.count()
                filteredResults.getOrNull(dayOfMonth % filteredResultsCount)
            } else {
                null
            }
        } catch (e: Exception) {
            null
        }
    }

    private suspend fun fetchPopularMovies(): List<Movie>? {
        return try {
            MediaRepository.fetchPopularMovies(1).results
        } catch (e: Exception) {
            null
        }
    }

    private suspend fun fetchPopularTvShows(): List<TvShow>? {
        return try {
            MediaRepository.fetchPopularTvShows(1).results
        } catch (e: Exception) {
            null
        }
    }

    private suspend fun discoverNightflixTvShows(): List<TvShow>? {
        return try {
            MediaRepository.discoverTvShows(
                voteCountGreater = 5000,
                withWatchProviders = 8,
                watchRegion = "IN"
            ).results
        } catch (e: Exception) {
            null
        }
    }

    private suspend fun discoverActionMovies(): List<Movie>? {
        return try {
            MediaRepository.discoverMovies(
                withGenres = "28",
                sortBy = "vote_average.desc",
                voteCountGreater = 1000,
            ).results
        } catch (e: Exception) {
            null
        }
    }

    private suspend fun fetchTrending(): List<Media>? {
        return try {
            val response = MediaRepository.fetchTrending(timeWindow = "week")
            val filteredResults = response.results.filter { it.mediaType != MediaType.PERSON }

            withContext(Dispatchers.Default) {
                filteredResults.sortedByDescending {
                    when (it) {
                        is Media.Movie -> it.voteAverage
                        is Media.Tv -> it.voteAverage
                        else -> null
                    }
                }
            }
        } catch (e: Exception) {
            null
        }
    }
}

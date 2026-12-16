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

    var feedList = mutableStateOf(Resource<List<FeedItem>>(data = emptyList()))
        private set

    var isLoadingPluginFeed = mutableStateOf(false)
        private set

    var pluginErrorMessage = mutableStateOf<String?>(null)
        private set

    var hasCompletedFirstFetch = mutableStateOf(false)
        private set

    private var fetchJob: Job? = null

    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        viewModelScope.launch(Dispatchers.Main) {
            isLoadingPluginFeed.value = false
            hasCompletedFirstFetch.value = true
            pluginErrorMessage.value = "${(throwable.cause ?: throwable).javaClass.simpleName}: ${(throwable.cause ?: throwable).message}"
        }
    }

    fun getFeedPagedList(): LiveData<PagedList<com.netflixclone.data_models.FeedItem>> {
        feedItemsSourceFactory = FeedItemsSourceFactory(viewModelScope)
        return LivePagedListBuilder(feedItemsSourceFactory!!, getPagedListConfig()).build()
    }

    private fun getPagedListConfig(): PagedList.Config =
        PagedList.Config.Builder().setEnablePlaceholders(false).setInitialLoadSizeHint(5).setPageSize(10).build()

    fun fetchData(selectedProviderName: String? = null, forceRefresh: Boolean = false) {
        fetchJob?.cancel()
        fetchJob = viewModelScope.launch(Dispatchers.IO + exceptionHandler) {
            withContext(Dispatchers.Main) {
                isLoadingPluginFeed.value = true
                pluginErrorMessage.value = null
            }

            val pluginRows = try {
                PluginRepository.fetchHomeRows(
                    selectedProviderName = selectedProviderName,
                    forceRefresh = forceRefresh
                )
            } catch (t: Throwable) {
                val root = t.cause ?: t
                PluginRepository.lastPluginError = "${root.javaClass.simpleName}: ${root.message}"
                emptyList()
            }

            val err = PluginRepository.lastPluginError
            withContext(Dispatchers.Main) {
                isLoadingPluginFeed.value = false
                hasCompletedFirstFetch.value = true
                if (pluginRows.isNotEmpty()) {
                    pluginErrorMessage.value = null
                    feedList.value = Resource(data = pluginRows)
                } else {
                    pluginErrorMessage.value = err ?: "${selectedProviderName ?: "This source"} returned 0 titles."
                    feedList.value = Resource(data = emptyList())
                }
            }
        }
    }
}


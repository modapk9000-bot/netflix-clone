package com.netflixclone.plugins

import android.content.Context
import com.lagradost.cloudstream3.AnimeLoadResponse
import com.lagradost.cloudstream3.AnimeSearchResponse
import com.lagradost.cloudstream3.Episode
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageRequest
import com.lagradost.cloudstream3.MovieLoadResponse
import com.lagradost.cloudstream3.MovieSearchResponse
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.TvSeriesLoadResponse
import com.lagradost.cloudstream3.TvSeriesSearchResponse
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import com.netflixclone.data.FeedItem
import com.netflixclone.data_models.Media
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap

data class PluginMediaItem(
    val id: Int,
    val title: String,
    val url: String,
    val apiName: String,
    val posterUrl: String?,
    val type: TvType,
    val year: Int? = null
)

data class ResolvedPluginContent(
    val title: String,
    val plot: String?,
    val year: Int?,
    val isSeries: Boolean,
    val movieDataUrl: String?,
    val episodes: List<Episode>
)

object PluginRepository {

    @Volatile
    private var appContext: Context? = null

    private val mediaCache = ConcurrentHashMap<Int, PluginMediaItem>()
    private val detailsCache = ConcurrentHashMap<Int, ResolvedPluginContent>()

    fun init(context: Context) {
        if (appContext == null) {
            appContext = context.applicationContext
        }
    }

    fun isPluginMedia(mediaId: Int): Boolean = mediaCache.containsKey(mediaId)

    fun getCachedItem(mediaId: Int): PluginMediaItem? = mediaCache[mediaId]

    private fun getContext(fallback: Context? = null): Context? {
        if (fallback != null && appContext == null) {
            appContext = fallback.applicationContext
        }
        return appContext
    }

    suspend fun fetchHomeRows(context: Context? = null): List<FeedItem> = withContext(Dispatchers.IO) {
        val ctx = getContext(context) ?: return@withContext emptyList()
        val apis = PluginManager.getInstance(ctx).getActiveApis()
        if (apis.isEmpty()) return@withContext emptyList()

        val rows = mutableListOf<FeedItem>()
        var heroCandidate: Media? = null

        // Limit to first 4 active plugins to stay fast and safe on 1GB RAM Fire TV Stick
        for (api in apis.take(4)) {
            try {
                val pagesToLoad = if (api.mainPage.isNotEmpty()) {
                    api.mainPage.take(3)
                } else if (api.hasMainPage) {
                    listOf(com.lagradost.cloudstream3.MainPageData(name = api.name, data = api.mainUrl))
                } else {
                    emptyList()
                }

                for (pageData in pagesToLoad) {
                    val response = withTimeoutOrNull(12_000L) {
                        api.getMainPage(
                            1,
                            MainPageRequest(
                                name = pageData.name,
                                data = pageData.data,
                                horizontalImages = pageData.horizontalImages
                            )
                        )
                    } ?: continue

                    for (homeList in response.items) {
                        val mappedMedia = homeList.list.mapNotNull { sr ->
                            mapSearchResponseToMedia(api, sr)
                        }
                        if (mappedMedia.isNotEmpty()) {
                            if (heroCandidate == null) {
                                heroCandidate = mappedMedia.firstOrNull {
                                    when (it) {
                                        is Media.Movie -> !it.posterPath.isNullOrBlank()
                                        is Media.Tv -> !it.posterPath.isNullOrBlank()
                                        else -> false
                                    }
                                } ?: mappedMedia.first()
                            }

                            val sectionTitle = if (
                                homeList.name.contains(api.name, ignoreCase = true) ||
                                homeList.name.isBlank()
                            ) {
                                homeList.name.ifBlank { api.name }
                            } else {
                                "${api.name} •${homeList.name}"
                            }

                            rows.add(
                                FeedItem.HorizontalList(
                                    title = sectionTitle,
                                    data = mappedMedia,
                                    isLarge = homeList.isHorizontalImages
                                )
                            )
                        }
                    }
                }
            } catch (_: Throwable) {
                // Skip failing plugin cleanly without crashing Home screen
            }
        }

        if (rows.isEmpty()) return@withContext emptyList()

        val finalFeed = mutableListOf<FeedItem>()
        if (heroCandidate != null) {
            finalFeed.add(FeedItem.Header(heroCandidate))
        }
        finalFeed.addAll(rows)
        finalFeed
    }

    suspend fun loadMediaDetails(
        context: Context,
        mediaId: Int
    ): Result<ResolvedPluginContent> = withContext(Dispatchers.IO) {
        try {
            detailsCache[mediaId]?.let { return@withContext Result.success(it) }

            val item = mediaCache[mediaId]
                ?: return@withContext Result.failure(IllegalStateException("Plugin item not found"))

            val api = findApiByName(context, item.apiName)
                ?: return@withContext Result.failure(IllegalStateException("Plugin ${item.apiName} is disabled"))

            val loaded: LoadResponse = withTimeoutOrNull(15_000L) {
                api.load(item.url)
            } ?: return@withContext Result.failure(IllegalStateException("Timed out loading details"))

            val resolved = when (loaded) {
                is MovieLoadResponse -> ResolvedPluginContent(
                    title = loaded.name.ifBlank { item.title },
                    plot = loaded.plot,
                    year = loaded.year ?: item.year,
                    isSeries = false,
                    movieDataUrl = loaded.dataUrl.ifBlank { loaded.url },
                    episodes = emptyList()
                )
                is TvSeriesLoadResponse -> ResolvedPluginContent(
                    title = loaded.name.ifBlank { item.title },
                    plot = loaded.plot,
                    year = loaded.year ?: item.year,
                    isSeries = true,
                    movieDataUrl = null,
                    episodes = loaded.episodes
                )
                is AnimeLoadResponse -> ResolvedPluginContent(
                    title = loaded.name.ifBlank { item.title },
                    plot = loaded.plot,
                    year = loaded.year ?: item.year,
                    isSeries = true,
                    movieDataUrl = null,
                    episodes = loaded.episodes.values.flatten()
                )
                else -> ResolvedPluginContent(
                    title = loaded.name.ifBlank { item.title },
                    plot = loaded.plot,
                    year = loaded.year ?: item.year,
                    isSeries = false,
                    movieDataUrl = loaded.url,
                    episodes = emptyList()
                )
            }

            detailsCache[mediaId] = resolved
            Result.success(resolved)
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    suspend fun extractPlayableLinks(
        context: Context,
        mediaId: Int,
        dataUrl: String
    ): Result<List<ExtractorLink>> = withContext(Dispatchers.IO) {
        try {
            val item = mediaCache[mediaId]
                ?: return@withContext Result.failure(IllegalStateException("Plugin item not found"))

            val api = findApiByName(context, item.apiName)
                ?: return@withContext Result.failure(IllegalStateException("Plugin ${item.apiName} is disabled"))

            val collected = mutableListOf<ExtractorLink>()
            withTimeoutOrNull(18_000L) {
                api.loadLinks(
                    data = dataUrl,
                    isCasting = false,
                    subtitleCallback = {},
                    callback = { link ->
                        synchronized(collected) {
                            collected.add(link)
                        }
                    }
                )
            }

            // If plugin returned direct video URL without calling callback, allow direct HTTP stream
            if (collected.isEmpty() &&
                (dataUrl.contains(".m3u8", ignoreCase = true) || dataUrl.contains(".mp4", ignoreCase = true))
            ) {
                collected.add(
                    ExtractorLink(
                        source = api.name,
                        name = "Direct Stream",
                        url = dataUrl,
                        isM3u8 = dataUrl.contains(".m3u8", ignoreCase = true)
                    )
                )
            }

            val playable = collected
                .filter { link ->
                    link.url.startsWith("http", ignoreCase = true) &&
                        link.type != ExtractorLinkType.TORRENT &&
                        link.type != ExtractorLinkType.MAGNET &&
                        !link.url.endsWith(".torrent", ignoreCase = true)
                }
                .distinctBy { it.url }
                .sortedByDescending { it.quality }

            if (playable.isEmpty()) {
                return@withContext Result.failure(IllegalStateException("No playable stream found"))
            }

            Result.success(playable)
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    private fun findApiByName(context: Context, apiName: String): MainAPI? {
        return PluginManager.getInstance(context)
            .getActiveApis()
            .find { it.name.equals(apiName, ignoreCase = true) }
    }

    private fun mapSearchResponseToMedia(api: MainAPI, item: SearchResponse): Media? {
        if (item.name.isBlank() || item.url.isBlank()) return null

        val rawHash = "${api.name}\vert{}${item.url}".hashCode()
        val pluginMediaId = when {
            rawHash == 0 -> -1
            rawHash > 0 -> -rawHash
            else -> rawHash
        }

        val fixedPoster = api.fixUrlNull(item.posterUrl)
        val itemType = item.type ?: TvType.Movie
        val yearInt = when (item) {
            is MovieSearchResponse -> item.year
            is TvSeriesSearchResponse -> item.year
            is AnimeSearchResponse -> item.year
            else -> null
        }

        mediaCache[pluginMediaId] = PluginMediaItem(
            id = pluginMediaId,
            title = item.name,
            url = api.fixUrl(item.url),
            apiName = api.name,
            posterUrl = fixedPoster,
            type = itemType,
            year = yearInt
        )

        val isSeries = itemType == TvType.TvSeries ||
            itemType == TvType.Anime ||
            itemType == TvType.AsianDrama ||
            itemType == TvType.OVA

        return if (isSeries) {
            Media.Tv(
                id = pluginMediaId,
                name = item.name,
                posterPath = fixedPoster,
                backdropPath = fixedPoster,
                overview = "Source: ${api.name}",
                firstAirDate = yearInt?.toString(),
                voteAverage = 8.0,
                genreIds = emptyList()
            )
        } else {
            Media.Movie(
                id = pluginMediaId,
                title = item.name,
                posterPath = fixedPoster,
                backdropPath = fixedPoster,
                overview = "Source: ${api.name}",
                releaseDate = yearInt?.toString(),
                voteAverage = 8.0,
                genreIds = emptyList()
            )
        }
    }
}

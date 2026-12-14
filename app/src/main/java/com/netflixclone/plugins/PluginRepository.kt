package com.netflixclone.plugins

import android.content.Context
import com.lagradost.cloudstream3.AnimeLoadResponse
import com.lagradost.cloudstream3.AnimeSearchResponse
import com.lagradost.cloudstream3.Episode
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageData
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
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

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

    private const val CRASH_PREFS = "nightflix_crash_guard"
    private const val KEY_LAST_CRASH = "last_crash"
    private const val KEY_BLOCKED_PROVIDER = "blocked_provider"

    @Volatile
    private var appContext: Context? = null

    @Volatile
    var lastPluginError: String? = null

    @Volatile
    private var activeLoadingProvider: String? = null

    private val crashHandlerInstalled = AtomicBoolean(false)
    private val mediaCache = ConcurrentHashMap<Int, PluginMediaItem>()
    private val detailsCache = ConcurrentHashMap<Int, ResolvedPluginContent>()

    fun init(context: Context) {
        val ctx = context.applicationContext
        if (appContext == null) {
            appContext = ctx
        }
        if (crashHandlerInstalled.compareAndSet(false, true)) {
            val previous = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
                try {
                    val prefs = ctx.getSharedPreferences(CRASH_PREFS, Context.MODE_PRIVATE)
                    val root = throwable.cause ?: throwable
                    val summary = "${root.javaClass.name}: ${root.message}\n" +
                        root.stackTrace.take(6).joinToString("\n") { "at $it" }
                    prefs.edit()
                        .putString(KEY_LAST_CRASH, summary)
                        .putString(KEY_BLOCKED_PROVIDER, activeLoadingProvider)
                        .commit()
                } catch (_: Throwable) {
                }
                previous?.uncaughtException(thread, throwable)
            }
        }
    }

    fun clearCrashState(context: Context) {
        context.applicationContext
            .getSharedPreferences(CRASH_PREFS, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_LAST_CRASH)
            .remove(KEY_BLOCKED_PROVIDER)
            .apply()
        lastPluginError = null
    }

    fun isPluginMedia(mediaId: Int): Boolean = mediaCache.containsKey(mediaId)

    fun getCachedItem(mediaId: Int): PluginMediaItem? = mediaCache[mediaId]

    private fun getContext(fallback: Context? = null): Context? {
        if (fallback != null && appContext == null) {
            appContext = fallback.applicationContext
        }
        return appContext
    }

    suspend fun fetchHomeRows(
        context: Context? = null,
        selectedProviderName: String? = null
    ): List<FeedItem> = withContext(Dispatchers.IO) {
        val ctx = getContext(context) ?: return@withContext emptyList()
        val crashPrefs = ctx.getSharedPreferences(CRASH_PREFS, Context.MODE_PRIVATE)
        val savedCrash = crashPrefs.getString(KEY_LAST_CRASH, null)
        val blockedProvider = crashPrefs.getString(KEY_BLOCKED_PROVIDER, null)

        val manager = PluginManager.getInstance(ctx)
        val allApis = try {
            manager.getActiveApis()
        } catch (t: Throwable) {
            lastPluginError = "Init error: ${t.javaClass.name}: ${t.message}"
            return@withContext emptyList()
        }

        if (allApis.isEmpty()) {
            lastPluginError = savedCrash
            return@withContext emptyList()
        }

        val targetProvider = selectedProviderName ?: manager.getSelectedProviderName()
        if (!savedCrash.isNullOrBlank() &&
            !blockedProvider.isNullOrBlank() &&
            blockedProvider.equals(targetProvider, ignoreCase = true)
        ) {
            lastPluginError = "Previous crash in $blockedProvider:\n$savedCrash"
            return@withContext emptyList()
        }

        val apisToLoad = if (!targetProvider.isNullOrBlank()) {
            val matched = allApis.filter { it.name.equals(targetProvider, ignoreCase = true) }
            if (matched.isNotEmpty()) matched else listOf(allApis.first())
        } else {
            allApis.take(2)
        }

        val errorList = mutableListOf<String>()
        activeLoadingProvider = apisToLoad.firstOrNull()?.name

        val perApiRows = try {
            apisToLoad.map { api ->
                async {
                    val localRows = mutableListOf<FeedItem.HorizontalList>()
                    try {
                        val pagesToLoad = if (api.mainPage.isNotEmpty()) {
                            api.mainPage.take(6)
                        } else if (api.hasMainPage) {
                            listOf(MainPageData(name = api.name, data = api.mainUrl))
                        } else {
                            emptyList()
                        }

                        for (pageData in pagesToLoad) {
                            val response = withTimeoutOrNull(14_000L) {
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
                                val mappedMedia = homeList.list
                                    .mapNotNull { sr -> mapSearchResponseToMedia(api, sr) }
                                    .distinctBy { media ->
                                        when (media) {
                                            is Media.Movie -> media.id
                                            is Media.Tv -> media.id
                                            is Media.Person -> media.id
                                        }
                                    }

                                if (mappedMedia.isNotEmpty()) {
                                    val sectionTitle = homeList.name.ifBlank { pageData.name.ifBlank { api.name } }
                                    localRows.add(
                                        FeedItem.HorizontalList(
                                            title = sectionTitle,
                                            data = mappedMedia,
                                            isLarge = homeList.isHorizontalImages
                                        )
                                    )
                                }
                            }
                        }
                    } catch (t: Throwable) {
                        val root = t.cause ?: t
                        synchronized(errorList) {
                            errorList.add("${api.name}: ${root.javaClass.name}: ${root.message}")
                        }
                    }
                    localRows
                }
            }.awaitAll().flatten()
        } finally {
            activeLoadingProvider = null
        }

        if (perApiRows.isEmpty()) {
            lastPluginError = errorList.firstOrNull() ?: savedCrash
            return@withContext emptyList()
        }

        lastPluginError = null
        crashPrefs.edit().remove(KEY_LAST_CRASH).remove(KEY_BLOCKED_PROVIDER).apply()

        val heroCandidate = perApiRows
            .flatMap { it.data }
            .firstOrNull {
                when (it) {
                    is Media.Movie -> !it.posterPath.isNullOrBlank()
                    is Media.Tv -> !it.posterPath.isNullOrBlank()
                    else -> false
                }
            } ?: perApiRows.first().data.firstOrNull()

        val finalFeed = mutableListOf<FeedItem>()
        if (heroCandidate != null) {
            finalFeed.add(FeedItem.Header(heroCandidate))
        }
        finalFeed.addAll(perApiRows)
        finalFeed
    }

    suspend fun searchAllPlugins(context: Context, query: String): List<Media> =
        withContext(Dispatchers.IO) {
            val cleanQuery = query.trim()
            if (cleanQuery.isBlank()) return@withContext emptyList()

            val ctx = getContext(context) ?: return@withContext emptyList()
            val apis = PluginManager.getInstance(ctx).getActiveApis()
            if (apis.isEmpty()) return@withContext emptyList()

            apis.take(6).map { api ->
                async {
                    try {
                        val results = withTimeoutOrNull(12_000L) {
                            api.search(cleanQuery)
                        }.orEmpty()
                        results.mapNotNull { sr -> mapSearchResponseToMedia(api, sr) }
                    } catch (t: Throwable) {
                        val root = t.cause ?: t
                        lastPluginError = "${api.name} search: ${root.javaClass.name}: ${root.message}"
                        emptyList()
                    }
                }
            }.awaitAll().flatten().distinctBy {
                when (it) {
                    is Media.Movie -> it.id
                    is Media.Tv -> it.id
                    is Media.Person -> it.id
                }
            }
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
            val root = t.cause ?: t
            Result.failure(IllegalStateException("${root.javaClass.name}: ${root.message}"))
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
                    callback = { link -> synchronized(collected) { collected.add(link) } }
                )
            }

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
            val root = t.cause ?: t
            Result.failure(IllegalStateException("${root.javaClass.name}: ${root.message}"))
        }
    }

    private fun findApiByName(context: Context, apiName: String): MainAPI? {
        return PluginManager.getInstance(context)
            .getActiveApis()
            .find { it.name.equals(apiName, ignoreCase = true) }
    }

    private fun mapSearchResponseToMedia(api: MainAPI, item: SearchResponse): Media? {
        if (item.name.isBlank() || item.url.isBlank()) return null

        val rawHash = "${api.name}_${item.url}".hashCode()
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

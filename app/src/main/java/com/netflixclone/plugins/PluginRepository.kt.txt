package com.netflixclone.plugins

import android.app.Activity
import android.content.Context
import com.lagradost.cloudstream3.*
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import com.netflixclone.data.FeedItem
import com.netflixclone.data_models.Media
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.supervisorScope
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
    val episodes: List<Episode>,
    val posterUrl: String? = null,
    val durationMins: Int? = null,
    val ratingText: String? = null,
    val tags: List<String> = emptyList(),
    val backdropUrl: String? = null,
    val actors: List<String> = emptyList(),
    val recommendations: List<Media> = emptyList()
)

object PluginRepository {

    private const val CRASH_PREFS = "nightflix_crash_guard"
    private const val KEY_LAST_CRASH = "last_crash"
    private const val KEY_BLOCKED_PROVIDER = "blocked_provider"

    @Volatile private var appContext: Context? = null
    @Volatile var lastPluginError: String? = null
    @Volatile private var lastRequestedProvider: String? = null
    @Volatile var lastStreamHeaders: Map<String, String> = emptyMap()
    @Volatile var lastSubtitles: List<SubtitleFile> = emptyList()

    private val crashHandlerInstalled = AtomicBoolean(false)
    private val mediaCache = ConcurrentHashMap<Int, PluginMediaItem>()
    private val detailsCache = ConcurrentHashMap<Int, ResolvedPluginContent>()

    fun init(context: Context) {
        val ctx = context.applicationContext
        if (appContext == null) appContext = ctx
        if (context is Activity) CommonActivity.init(context)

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
                        .putString(KEY_BLOCKED_PROVIDER, lastRequestedProvider ?: "__ANY__")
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
            .edit().remove(KEY_LAST_CRASH).remove(KEY_BLOCKED_PROVIDER).apply()
        lastPluginError = null
    }

    fun isPluginMedia(mediaId: Int): Boolean = mediaCache.containsKey(mediaId)
    fun getCachedItem(mediaId: Int): PluginMediaItem? = mediaCache[mediaId]

    fun ensureCachedItem(
        id: Int,
        title: String,
        url: String,
        apiName: String,
        posterUrl: String?,
        isSeries: Boolean
    ) {
        if (id == 0 || url.isBlank() || apiName.isBlank()) return
        if (!mediaCache.containsKey(id)) {
            mediaCache[id] = PluginMediaItem(
                id = id,
                title = title,
                url = url,
                apiName = apiName,
                posterUrl = posterUrl,
                type = if (isSeries) TvType.TvSeries else TvType.Movie
            )
        }
    }

    fun getPopularCachedItems(limit: Int = 18): List<Media> {
        return mediaCache.values
            .filter { !it.posterUrl.isNullOrBlank() && it.title.isNotBlank() }
            .distinctBy { it.id }
            .take(limit)
            .map { item ->
                val isSeries = item.type == TvType.TvSeries || item.type == TvType.Anime ||
                    item.type == TvType.AsianDrama || item.type == TvType.OVA
                if (isSeries) {
                    Media.Tv(item.id, item.title, item.posterUrl, item.posterUrl, "Source: ${item.apiName}", item.year?.toString(), 8.0, emptyList())
                } else {
                    Media.Movie(item.id, item.title, item.posterUrl, item.posterUrl, "Source: ${item.apiName}", item.year?.toString(), 8.0, emptyList())
                }
            }
    }

    private fun getContext(fallback: Context? = null): Context? {
        if (fallback != null && appContext == null) appContext = fallback.applicationContext
        return appContext
    }

    suspend fun fetchHomeRows(context: Context? = null, selectedProviderName: String? = null): List<FeedItem> =
        withContext(Dispatchers.IO) {
            val ctx = getContext(context) ?: return@withContext emptyList()
            val manager = PluginManager.getInstance(ctx)
            val targetProvider = selectedProviderName ?: manager.getSelectedProviderName()

            val crashPrefs = ctx.getSharedPreferences(CRASH_PREFS, Context.MODE_PRIVATE)
            val savedCrash = crashPrefs.getString(KEY_LAST_CRASH, null)
            val blockedProvider = crashPrefs.getString(KEY_BLOCKED_PROVIDER, null)

            if (!savedCrash.isNullOrBlank() &&
                (blockedProvider == "__ANY__" ||
                    (!blockedProvider.isNullOrBlank() && blockedProvider.equals(targetProvider, ignoreCase = true)))
            ) {
                lastPluginError = "Crash caught in ${targetProvider ?: "plugin"}:\n$savedCrash"
                return@withContext emptyList()
            }

            lastRequestedProvider = targetProvider
            val allApis = try {
                manager.getActiveApis()
            } catch (t: Throwable) {
                lastPluginError = "Init error: ${t.javaClass.name}: ${t.message}"
                return@withContext emptyList()
            }

            if (allApis.isEmpty()) {
                lastPluginError = null
                return@withContext emptyList()
            }

            val apisToLoad = if (!targetProvider.isNullOrBlank()) {
                val matched = allApis.filter { it.name.equals(targetProvider, ignoreCase = true) }
                if (matched.isNotEmpty()) matched else listOf(allApis.first())
            } else {
                allApis.take(2)
            }

            val errorList = mutableListOf<String>()
            val perApiRows = supervisorScope {
                apisToLoad.map { api ->
                    async {
                        val localRows = mutableListOf<FeedItem.HorizontalList>()
                        try {
                            val pagesToLoad = if (api.mainPage.isNotEmpty()) api.mainPage.take(6)
                            else if (api.hasMainPage) listOf(MainPageData(name = api.name, data = api.mainUrl))
                            else emptyList()

                            for (pageData in pagesToLoad) {
                                val response = withTimeoutOrNull(18_000L) {
                                    api.getMainPage(
                                        1,
                                        MainPageRequest(pageData.name, pageData.data, pageData.horizontalImages)
                                    )
                                } ?: continue

                                for (homeList in response.items) {
                                    val mappedMedia = homeList.list
                                        .mapNotNull { sr -> mapSearchResponseToMedia(api, sr) }
                                        .distinctBy { m -> mediaIdOf(m) }
                                    if (mappedMedia.isNotEmpty()) {
                                        localRows.add(
                                            FeedItem.HorizontalList(
                                                title = homeList.name.ifBlank { pageData.name.ifBlank { api.name } },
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
            }

            if (perApiRows.isEmpty()) {
                val prov = apisToLoad.firstOrNull()?.name ?: "Plugin"
                lastPluginError = errorList.firstOrNull() ?: "$prov returned 0 items"
                return@withContext emptyList()
            }

            lastPluginError = null
            crashPrefs.edit().remove(KEY_LAST_CRASH).remove(KEY_BLOCKED_PROVIDER).apply()

            val heroCandidate = perApiRows.flatMap { it.data }.firstOrNull {
                when (it) {
                    is Media.Movie -> !it.posterPath.isNullOrBlank()
                    is Media.Tv -> !it.posterPath.isNullOrBlank()
                    else -> false
                }
            } ?: perApiRows.first().data.firstOrNull()

            buildList {
                if (heroCandidate != null) add(FeedItem.Header(heroCandidate))
                addAll(perApiRows)
            }
        }

    suspend fun searchAllPlugins(
        context: Context,
        query: String,
        providerName: String? = null
    ): List<Media> = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim()
        if (cleanQuery.isBlank()) return@withContext emptyList()
        val ctx = getContext(context) ?: return@withContext emptyList()
        val allApis = PluginManager.getInstance(ctx).getActiveApis()
        if (allApis.isEmpty()) return@withContext emptyList()

        val targetApis = if (!providerName.isNullOrBlank()) {
            allApis.filter { it.name.equals(providerName, ignoreCase = true) }
        } else {
            allApis.take(8)
        }
        if (targetApis.isEmpty()) return@withContext emptyList()

        supervisorScope {
            targetApis.map { api ->
                async {
                    try {
                        withTimeoutOrNull(14_000L) { api.search(cleanQuery) }.orEmpty()
                            .mapNotNull { sr -> mapSearchResponseToMedia(api, sr) }
                    } catch (t: Throwable) {
                        val root = t.cause ?: t
                        lastPluginError = "${api.name} search: ${root.javaClass.name}: ${root.message}"
                        emptyList()
                    }
                }
            }.awaitAll().flatten().distinctBy { mediaIdOf(it) }
        }
    }

    suspend fun loadMediaDetails(context: Context, mediaId: Int): Result<ResolvedPluginContent> =
        withContext(Dispatchers.IO) {
            try {
                detailsCache[mediaId]?.let { return@withContext Result.success(it) }
                val item = mediaCache[mediaId] ?: return@withContext Result.failure(IllegalStateException("Plugin item not found"))
                val api = findApiByName(context, item.apiName) ?: return@withContext Result.failure(IllegalStateException("Plugin ${item.apiName} is disabled"))

                var timedOut = true
                val loaded: LoadResponse? = withTimeoutOrNull(18_000L) {
                    val firstTry = api.load(item.url)
                    val res = firstTry ?: if (
                        !item.url.startsWith("http", ignoreCase = true) &&
                        !item.url.trimStart().startsWith("{") &&
                        !item.url.trimStart().startsWith("[")
                    ) {
                        api.load(api.fixUrl(item.url))
                    } else null
                    timedOut = false
                    res
                }

                if (timedOut) {
                    return@withContext Result.failure(IllegalStateException("Timed out loading details from ${item.apiName}"))
                }
                if (loaded == null) {
                    return@withContext Result.failure(IllegalStateException("${item.apiName}.load() returned null"))
                }

                val ratingStr = loaded.score?.toFloat(10)?.takeIf { it > 0f }?.let { String.format("%.1f", it) }
                    ?: loaded.rating?.takeIf { it > 0 }?.let { String.format("%.1f", if (it > 100) it / 1000.0 else it.toDouble()) }
                val bestPoster = api.fixUrlNull(loaded.posterUrl) ?: item.posterUrl
                val bestBackdrop = api.fixUrlNull(loaded.backgroundPosterUrl) ?: bestPoster
                val castNames = loaded.actors.orEmpty().map { it.actor.name }.filter { it.isNotBlank() }.distinct()
                val recs = loaded.recommendations.orEmpty()
                    .mapNotNull { sr -> mapSearchResponseToMedia(api, sr) }
                    .distinctBy { mediaIdOf(it) }

                val resolved = when (loaded) {
                    is MovieLoadResponse -> ResolvedPluginContent(
                        loaded.name.ifBlank { item.title }, loaded.plot, loaded.year ?: item.year, false,
                        loaded.dataUrl.ifBlank { loaded.url }, emptyList(), bestPoster, loaded.duration,
                        ratingStr, loaded.tags.orEmpty(), bestBackdrop, castNames, recs
                    )
                    is LiveStreamLoadResponse -> ResolvedPluginContent(
                        loaded.name.ifBlank { item.title }, loaded.plot, loaded.year ?: item.year, false,
                        loaded.dataUrl.ifBlank { loaded.url }, emptyList(), bestPoster, loaded.duration,
                        ratingStr, loaded.tags.orEmpty(), bestBackdrop, castNames, recs
                    )
                    is TvSeriesLoadResponse -> ResolvedPluginContent(
                        loaded.name.ifBlank { item.title }, loaded.plot, loaded.year ?: item.year, true,
                        null, loaded.episodes, bestPoster, loaded.duration,
                        ratingStr, loaded.tags.orEmpty(), bestBackdrop, castNames, recs
                    )
                    is AnimeLoadResponse -> ResolvedPluginContent(
                        loaded.name.ifBlank { item.title }, loaded.plot, loaded.year ?: item.year, true,
                        null, loaded.episodes.values.flatten(), bestPoster, loaded.duration,
                        ratingStr, loaded.tags.orEmpty(), bestBackdrop, castNames, recs
                    )
                    else -> ResolvedPluginContent(
                        loaded.name.ifBlank { item.title }, loaded.plot, loaded.year ?: item.year, false,
                        loaded.url, emptyList(), bestPoster, loaded.duration,
                        ratingStr, loaded.tags.orEmpty(), bestBackdrop, castNames, recs
                    )
                }
                detailsCache[mediaId] = resolved
                Result.success(resolved)
            } catch (t: Throwable) {
                val root = t.cause ?: t
                Result.failure(IllegalStateException("${root.javaClass.name}: ${root.message}"))
            }
        }

    suspend fun extractPlayableLinks(context: Context, mediaId: Int, dataUrl: String): Result<List<ExtractorLink>> =
        withContext(Dispatchers.IO) {
            try {
                val item = mediaCache[mediaId] ?: return@withContext Result.failure(IllegalStateException("Plugin item not found"))
                val api = findApiByName(context, item.apiName) ?: return@withContext Result.failure(IllegalStateException("Plugin ${item.apiName} is disabled"))

                val collected = mutableListOf<ExtractorLink>()
                val subs = mutableListOf<SubtitleFile>()
                withTimeoutOrNull(20_000L) {
                    api.loadLinks(
                        data = dataUrl,
                        isCasting = false,
                        subtitleCallback = { sub -> synchronized(subs) { subs.add(sub) } },
                        callback = { link -> synchronized(collected) { collected.add(link) } }
                    )
                }
                lastSubtitles = subs.distinctBy { it.url }

                if (collected.isEmpty() && (dataUrl.contains(".m3u8", true) || dataUrl.contains(".mp4", true))) {
                    collected.add(ExtractorLink(api.name, "Direct Stream", dataUrl, isM3u8 = dataUrl.contains(".m3u8", true)))
                }

                val playable = collected
                    .filter { it.url.startsWith("http", true) && it.type != ExtractorLinkType.TORRENT && it.type != ExtractorLinkType.MAGNET && !it.url.endsWith(".torrent", true) }
                    .distinctBy { it.url }
                    .sortedByDescending { it.quality }

                if (playable.isEmpty()) return@withContext Result.failure(IllegalStateException("No playable stream found"))

                val firstLink = playable.first()
                lastStreamHeaders = buildMap {
                    putAll(firstLink.headers)
                    if (firstLink.referer.isNotBlank() && !containsKey("Referer")) put("Referer", firstLink.referer)
                }
                Result.success(playable)
            } catch (t: Throwable) {
                val root = t.cause ?: t
                Result.failure(IllegalStateException("${root.javaClass.name}: ${root.message}"))
            }
        }

    private fun mediaIdOf(media: Media): Int = when (media) {
        is Media.Movie -> media.id
        is Media.Tv -> media.id
        is Media.Person -> media.id
    }

    private fun findApiByName(context: Context, apiName: String): MainAPI? =
        PluginManager.getInstance(context).getActiveApis().find { it.name.equals(apiName, ignoreCase = true) }

    private fun mapSearchResponseToMedia(api: MainAPI, item: SearchResponse): Media? {
        if (item.url.isBlank()) return null
        val displayTitle = item.name.ifBlank { api.name }
        val rawHash = "${api.name}_${item.url}".hashCode()
        val pluginMediaId = if (rawHash == 0) -1 else if (rawHash > 0) -rawHash else rawHash
        val fixedPoster = api.fixUrlNull(item.posterUrl)
        val itemType = item.type ?: TvType.Movie
        val yearInt = when (item) {
            is MovieSearchResponse -> item.year
            is TvSeriesSearchResponse -> item.year
            is AnimeSearchResponse -> item.year
            else -> null
        }

        mediaCache[pluginMediaId] = PluginMediaItem(
            pluginMediaId, displayTitle, item.url, api.name, fixedPoster, itemType, yearInt
        )

        val isSeries = itemType == TvType.TvSeries || itemType == TvType.Anime || itemType == TvType.AsianDrama || itemType == TvType.OVA
        return if (isSeries) {
            Media.Tv(pluginMediaId, displayTitle, fixedPoster, fixedPoster, "Source: ${api.name}", yearInt?.toString(), 8.0, emptyList())
        } else {
            Media.Movie(pluginMediaId, displayTitle, fixedPoster, fixedPoster, "Source: ${api.name}", yearInt?.toString(), 8.0, emptyList())
        }
    }
}

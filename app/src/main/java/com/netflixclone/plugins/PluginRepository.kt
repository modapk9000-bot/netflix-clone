package com.netflixclone.plugins

import android.app.Activity
import android.content.Context
import com.lagradost.cloudstream3.*
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import com.netflixclone.data.FeedItem
import com.netflixclone.data_models.Media
import kotlinx.coroutines.*
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

data class PluginMediaItem(
    val id: Int, val title: String, val url: String, val apiName: String,
    val posterUrl: String?, val type: TvType, val year: Int? = null
)

data class ResolvedPluginContent(
    val title: String, val plot: String?, val year: Int?, val isSeries: Boolean,
    val movieDataUrl: String?, val episodes: List<Episode>, val posterUrl: String? = null,
    val durationMins: Int? = null, val ratingText: String? = null, val tags: List<String> = emptyList(),
    val backdropUrl: String? = null, val actors: List<String> = emptyList(), val recommendations: List<Media> = emptyList()
)

object PluginRepository {
    private const val CRASH_PREFS = "nightflix_crash_guard"
    private const val KEY_CRASH = "last_crash"
    private const val KEY_BLOCKED = "blocked_provider"

    @Volatile private var appContext: Context? = null
    @Volatile var lastPluginError: String? = null
    @Volatile private var lastRequestedProvider: String? = null
    @Volatile var lastStreamHeaders: Map<String, String> = emptyMap()
    @Volatile var lastSubtitles: List<SubtitleFile> = emptyList()

    private val repoScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val crashInstalled = AtomicBoolean(false)
    private val mediaCache = ConcurrentHashMap<Int, PluginMediaItem>()
    private val detailsCache = ConcurrentHashMap<Int, ResolvedPluginContent>()
    private val inFlightDetails = HashMap<Int, Deferred<Result<ResolvedPluginContent>>>()

    fun init(context: Context) {
        val ctx = context.applicationContext
        if (appContext == null) appContext = ctx
        if (context is Activity) CommonActivity.init(context)
        if (crashInstalled.compareAndSet(false, true)) {
            val prev = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, t ->
                runCatching {
                    val root = t.cause ?: t
                    val sum = "${root.javaClass.name}: ${root.message}\n" + root.stackTrace.take(6).joinToString("\n") { "at $it" }
                    ctx.getSharedPreferences(CRASH_PREFS, Context.MODE_PRIVATE).edit()
                        .putString(KEY_CRASH, sum).putString(KEY_BLOCKED, lastRequestedProvider ?: "__ANY__").commit()
                }
                prev?.uncaughtException(thread, t)
            }
        }
    }

    fun clearCrashState(context: Context) {
        context.applicationContext.getSharedPreferences(CRASH_PREFS, Context.MODE_PRIVATE)
            .edit().remove(KEY_CRASH).remove(KEY_BLOCKED).apply()
        lastPluginError = null
    }

    fun isPluginMedia(mediaId: Int): Boolean = mediaCache.containsKey(mediaId)
    fun getCachedItem(mediaId: Int): PluginMediaItem? = mediaCache[mediaId]

    fun ensureCachedItem(id: Int, title: String, url: String, apiName: String, posterUrl: String?, isSeries: Boolean) {
        if (id == 0 || url.isBlank() || apiName.isBlank()) return
        if (!mediaCache.containsKey(id)) {
            mediaCache[id] = PluginMediaItem(id, title, url, apiName, posterUrl, if (isSeries) TvType.TvSeries else TvType.Movie)
        }
    }

    fun getPopularCachedItems(limit: Int = 18): List<Media> =
        mediaCache.values.filter { !it.posterUrl.isNullOrBlank() && it.title.isNotBlank() }.distinctBy { it.id }.take(limit).map {
            val tv = it.type == TvType.TvSeries || it.type == TvType.Anime || it.type == TvType.AsianDrama || it.type == TvType.OVA
            if (tv) Media.Tv(it.id, it.title, it.posterUrl, it.posterUrl, "Source: ${it.apiName}", it.year?.toString(), 8.0, emptyList())
            else Media.Movie(it.id, it.title, it.posterUrl, it.posterUrl, "Source: ${it.apiName}", it.year?.toString(), 8.0, emptyList())
        }

    private fun getCtx(fb: Context? = null): Context? { if (fb != null && appContext == null) appContext = fb.applicationContext; return appContext }

    suspend fun fetchHomeRows(context: Context? = null, selectedProviderName: String? = null): List<FeedItem> = withContext(Dispatchers.IO) {
        val ctx = getCtx(context) ?: return@withContext emptyList()
        val mgr = PluginManager.getInstance(ctx)
        val target = selectedProviderName ?: mgr.getSelectedProviderName()
        val prefs = ctx.getSharedPreferences(CRASH_PREFS, Context.MODE_PRIVATE)
        val savedCrash = prefs.getString(KEY_CRASH, null)
        val blocked = prefs.getString(KEY_BLOCKED, null)
        if (!savedCrash.isNullOrBlank() && (blocked == "__ANY__" || (!blocked.isNullOrBlank() && blocked.equals(target, true)))) {
            lastPluginError = "Crash caught in ${target ?: "plugin"}:\n$savedCrash"; return@withContext emptyList()
        }

        lastRequestedProvider = target
        val allApis = try { mgr.getActiveApis() } catch (t: Throwable) { lastPluginError = "Init error: ${t.message}"; return@withContext emptyList() }
        if (allApis.isEmpty()) { lastPluginError = null; return@withContext emptyList() }
        val apis = if (!target.isNullOrBlank()) allApis.filter { it.name.equals(target, true) }.ifEmpty { listOf(allApis.first()) } else allApis.take(2)

        val errs = mutableListOf<String>()
        val rows = supervisorScope {
            apis.map { api ->
                async {
                    val local = mutableListOf<FeedItem.HorizontalList>()
                    try {
                        val pages = if (api.mainPage.isNotEmpty()) api.mainPage.take(6) else if (api.hasMainPage) listOf(MainPageData(api.name, api.mainUrl)) else emptyList()
                        for (p in pages) {
                            val res = withTimeoutOrNull(18_000L) { api.getMainPage(1, MainPageRequest(p.name, p.data, p.horizontalImages)) } ?: continue
                            for (hl in res.items) {
                                val mapped = hl.list.mapNotNull { mapItem(api, it) }.distinctBy { mediaIdOf(it) }
                                if (mapped.isNotEmpty()) local.add(FeedItem.HorizontalList(hl.name.ifBlank { p.name.ifBlank { api.name } }, mapped, hl.isHorizontalImages))
                            }
                        }
                    } catch (t: Throwable) { synchronized(errs) { errs.add("${api.name}: ${(t.cause ?: t).message}") } }
                    local
                }
            }.awaitAll().flatten()
        }

        if (rows.isEmpty()) { lastPluginError = errs.firstOrNull() ?: "${apis.firstOrNull()?.name ?: "Plugin"} returned 0 items"; return@withContext emptyList() }
        lastPluginError = null; prefs.edit().remove(KEY_CRASH).remove(KEY_BLOCKED).apply()
        val hero = rows.flatMap { it.data }.firstOrNull {
            when (it) { is Media.Movie -> !it.posterPath.isNullOrBlank(); is Media.Tv -> !it.posterPath.isNullOrBlank(); else -> false }
        } ?: rows.first().data.firstOrNull()
        buildList { if (hero != null) add(FeedItem.Header(hero)); addAll(rows) }
    }

    suspend fun searchAllPlugins(context: Context, query: String, providerName: String? = null): List<Media> = withContext(Dispatchers.IO) {
        val q = query.trim(); if (q.isBlank()) return@withContext emptyList()
        val ctx = getCtx(context) ?: return@withContext emptyList()
        val allApis = PluginManager.getInstance(ctx).getActiveApis()
        val apis = if (!providerName.isNullOrBlank()) allApis.filter { it.name.equals(providerName, true) } else allApis.take(8)
        if (apis.isEmpty()) return@withContext emptyList()
        supervisorScope {
            apis.map { api ->
                async {
                    try { withTimeoutOrNull(14_000L) { api.search(q) }.orEmpty().mapNotNull { mapItem(api, it) } }
                    catch (t: Throwable) { lastPluginError = "${api.name} search: ${(t.cause ?: t).message}"; emptyList() }
                }
            }.awaitAll().flatten().distinctBy { mediaIdOf(it) }
        }
    }

    suspend fun loadMediaDetails(context: Context, mediaId: Int): Result<ResolvedPluginContent> {
        detailsCache[mediaId]?.let { return Result.success(it) }
        val appCtx = context.applicationContext
        val job = synchronized(inFlightDetails) {
            val cur = inFlightDetails[mediaId]
            if (cur != null && cur.isActive) cur
            else repoScope.async { fetchWithRetry(appCtx, mediaId) }.also { d ->
                inFlightDetails[mediaId] = d
                d.invokeOnCompletion { synchronized(inFlightDetails) { if (inFlightDetails[mediaId] === d) inFlightDetails.remove(mediaId) } }
            }
        }
        return job.await()
    }

    private suspend fun fetchWithRetry(ctx: Context, mediaId: Int): Result<ResolvedPluginContent> {
        val item = mediaCache[mediaId] ?: return Result.failure(IllegalStateException("Plugin item not found"))
        val api = findApi(ctx, item.apiName) ?: return Result.failure(IllegalStateException("Plugin ${item.apiName} is disabled"))
        val timeouts = longArrayOf(16_000L, 24_000L)
        var lastErr = "Timed out loading details from ${item.apiName}"
        for (i in timeouts.indices) {
            try {
                var timedOut = true
                val loaded: LoadResponse? = withTimeoutOrNull(timeouts[i]) {
                    val first = api.load(item.url)
                    val res = first ?: if (!item.url.startsWith("http", true) && !item.url.trimStart().startsWith("{") && !item.url.trimStart().startsWith("[")) api.load(api.fixUrl(item.url)) else null
                    timedOut = false; res
                }
                if (loaded != null) return Result.success(buildResolved(api, item, loaded).also { detailsCache[mediaId] = it })
                lastErr = if (timedOut) "Timed out loading details from ${item.apiName}" else "${item.apiName} returned empty details"
            } catch (ce: CancellationException) { throw ce }
            catch (t: Throwable) { lastErr = "${(t.cause ?: t).javaClass.simpleName}: ${(t.cause ?: t).message}" }
            if (i < timeouts.lastIndex) delay(600L)
        }
        return Result.failure(IllegalStateException(lastErr))
    }

    private fun buildResolved(api: MainAPI, item: PluginMediaItem, loaded: LoadResponse): ResolvedPluginContent {
        val rate = loaded.score?.toFloat(10)?.takeIf { it > 0f }?.let { String.format("%.1f", it) }
            ?: loaded.rating?.takeIf { it > 0 }?.let { String.format("%.1f", if (it > 100) it / 1000.0 else it.toDouble()) }
        val poster = api.fixUrlNull(loaded.posterUrl) ?: item.posterUrl
        val bg = api.fixUrlNull(loaded.backgroundPosterUrl) ?: poster
        val cast = loaded.actors.orEmpty().map { it.actor.name }.filter { it.isNotBlank() }.distinct()
        val recs = loaded.recommendations.orEmpty().mapNotNull { mapItem(api, it) }.distinctBy { mediaIdOf(it) }
        val t = loaded.name.ifBlank { item.title }; val yr = loaded.year ?: item.year; val tags = loaded.tags.orEmpty()
        return when (loaded) {
            is MovieLoadResponse -> ResolvedPluginContent(t, loaded.plot, yr, false, loaded.dataUrl.ifBlank { loaded.url }, emptyList(), poster, loaded.duration, rate, tags, bg, cast, recs)
            is LiveStreamLoadResponse -> ResolvedPluginContent(t, loaded.plot, yr, false, loaded.dataUrl.ifBlank { loaded.url }, emptyList(), poster, loaded.duration, rate, tags, bg, cast, recs)
            is TvSeriesLoadResponse -> ResolvedPluginContent(t, loaded.plot, yr, true, null, loaded.episodes, poster, loaded.duration, rate, tags, bg, cast, recs)
            is AnimeLoadResponse -> ResolvedPluginContent(t, loaded.plot, yr, true, null, loaded.episodes.values.flatten(), poster, loaded.duration, rate, tags, bg, cast, recs)
            else -> ResolvedPluginContent(t, loaded.plot, yr, false, loaded.url, emptyList(), poster, loaded.duration, rate, tags, bg, cast, recs)
        }
    }

    suspend fun extractPlayableLinks(context: Context, mediaId: Int, dataUrl: String): Result<List<ExtractorLink>> = withContext(Dispatchers.IO) {
        try {
            val item = mediaCache[mediaId] ?: return@withContext Result.failure(IllegalStateException("Plugin item not found"))
            val api = findApi(context, item.apiName) ?: return@withContext Result.failure(IllegalStateException("Plugin ${item.apiName} is disabled"))
            val collected = mutableListOf<ExtractorLink>(); val subs = mutableListOf<SubtitleFile>()
            withTimeoutOrNull(22_000L) {
                api.loadLinks(dataUrl, false, { s -> synchronized(subs) { subs.add(s) } }, { l -> synchronized(collected) { collected.add(l) } })
            }
            lastSubtitles = subs.distinctBy { it.url }
            if (collected.isEmpty() && (dataUrl.contains(".m3u8", true) || dataUrl.contains(".mp4", true))) {
                collected.add(ExtractorLink(api.name, "Direct Stream", dataUrl, isM3u8 = dataUrl.contains(".m3u8", true)))
            }
            val playable = collected.filter { it.url.startsWith("http", true) && it.type != ExtractorLinkType.TORRENT && it.type != ExtractorLinkType.MAGNET && !it.url.endsWith(".torrent", true) }
                .distinctBy { it.url }.sortedByDescending { it.quality }
            if (playable.isEmpty()) return@withContext Result.failure(IllegalStateException("No playable stream found"))
            val first = playable.first()
            lastStreamHeaders = buildMap { putAll(first.headers); if (first.referer.isNotBlank() && !containsKey("Referer")) put("Referer", first.referer) }
            Result.success(playable)
        } catch (t: Throwable) { Result.failure(IllegalStateException("${(t.cause ?: t).javaClass.simpleName}: ${(t.cause ?: t).message}")) }
    }

    private fun mediaIdOf(m: Media): Int = when (m) { is Media.Movie -> m.id; is Media.Tv -> m.id; is Media.Person -> m.id }
    private fun findApi(ctx: Context, name: String): MainAPI? = PluginManager.getInstance(ctx).getActiveApis().find { it.name.equals(name, true) }

    private fun mapItem(api: MainAPI, item: SearchResponse): Media? {
        if (item.url.isBlank()) return null
        val t = item.name.ifBlank { api.name }
        val h = "${api.name}_${item.url}".hashCode()
        val id = if (h == 0) -1 else if (h > 0) -h else h
        val p = api.fixUrlNull(item.posterUrl); val type = item.type ?: TvType.Movie
        val yr = when (item) { is MovieSearchResponse -> item.year; is TvSeriesSearchResponse -> item.year; is AnimeSearchResponse -> item.year; else -> null }
        mediaCache[id] = PluginMediaItem(id, t, item.url, api.name, p, type, yr)
        val tv = type == TvType.TvSeries || type == TvType.Anime || type == TvType.AsianDrama || type == TvType.OVA
        return if (tv) Media.Tv(id, t, p, p, "Source: ${api.name}", yr?.toString(), 8.0, emptyList())
        else Media.Movie(id, t, p, p, "Source: ${api.name}", yr?.toString(), 8.0, emptyList())
    }
}

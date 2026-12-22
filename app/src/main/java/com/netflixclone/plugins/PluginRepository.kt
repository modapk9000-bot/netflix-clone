package com.netflixclone.plugins

import android.app.Activity
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.lagradost.cloudstream3.*
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import com.lagradost.cloudstream3.utils.newExtractorLink
import com.netflixclone.data.FeedItem
import com.netflixclone.data_models.Media
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.Interceptor
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

data class PluginMediaItem(val id: Int, val title: String, val url: String, val apiName: String, val posterUrl: String?, val type: TvType, val year: Int? = null)
data class SearchOutcome(
    val items: List<Media>, val failedCount: Int = 0, val timedOutCount: Int = 0,
    val queriedCount: Int = 0, val isOffline: Boolean = false, val errorDetail: String? = null
)
data class QuickMediaMeta(val title: String, val year: Int?, val isSeries: Boolean, val ratingText: String?, val tags: List<String>, val posterUrl: String?, val backdropUrl: String?, val plot: String? = null)
data class ResolvedPluginContent(
    val title: String, val plot: String?, val year: Int?, val isSeries: Boolean, val movieDataUrl: String?, val episodes: List<Episode>,
    val posterUrl: String? = null, val durationMins: Int? = null, val ratingText: String? = null, val tags: List<String> = emptyList(),
    val backdropUrl: String? = null, val actors: List<String> = emptyList(), val recommendations: List<Media> = emptyList()
)

object PluginRepository {
    private const val CRASH_PREFS = "nightflix_crash_guard"
    private const val HOME_TTL_MS = 600_000L

    @Volatile private var appCtx: Context? = null
    @Volatile var lastPluginError: String? = null
    @Volatile private var lastProv: String? = null
    @Volatile var lastStreamHeaders: Map<String, String> = emptyMap()
    @Volatile var lastSubtitles: List<SubtitleFile> = emptyList()
    @Volatile var lastVideoInterceptor: Interceptor? = null
    var metaVersion by mutableStateOf(0); private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val crashDone = AtomicBoolean(false)
    private val preWarmed = AtomicBoolean(false)
    private val homeMutex = Mutex()
    private val mediaCache = ConcurrentHashMap<Int, PluginMediaItem>()
    private val detailsCache = ConcurrentHashMap<Int, ResolvedPluginContent>()
    private val homeCache = ConcurrentHashMap<String, Pair<Long, List<FeedItem>>>()
    private val inFlight = HashMap<Int, Deferred<Result<ResolvedPluginContent>>>()
    private val prefillTried = Collections.newSetFromMap(ConcurrentHashMap<Int, Boolean>())

    fun init(context: Context) {
        val ctx = context.applicationContext; if (appCtx == null) appCtx = ctx
        if (context is Activity) CommonActivity.init(context)
        if (crashDone.compareAndSet(false, true)) {
            val prev = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { th, t ->
                runCatching {
                    val r = t.cause ?: t; val s = "${r.javaClass.name}: ${r.message}\n" + r.stackTrace.take(6).joinToString("\n") { "at $it" }
                    ctx.getSharedPreferences(CRASH_PREFS, 0).edit().putString("last_crash", s).putString("blocked_provider", lastProv ?: "__ANY__").commit()
                }
                prev?.uncaughtException(th, t)
            }
        }
    }

    fun preWarmCatalog(context: Context) {
        val ctx = context.applicationContext; init(ctx)
        if (!preWarmed.compareAndSet(false, true)) return
        scope.launch { runCatching { NetflixBootstrapper.ensureNetflixReady(ctx); fetchHomeRows(ctx) } }
    }

    fun clearCrashState(context: Context) { context.applicationContext.getSharedPreferences(CRASH_PREFS, 0).edit().clear().apply(); lastPluginError = null }
    fun isPluginMedia(mediaId: Int) = mediaCache.containsKey(mediaId)
    fun getCachedItem(mediaId: Int) = mediaCache[mediaId]
    fun getCachedDetails(mediaId: Int) = detailsCache[mediaId]
    fun getCachedDetailsOrDisk(ctx: Context, mediaId: Int): ResolvedPluginContent? = detailsCache[mediaId] ?: PluginDiskCache.loadDetails(ctx, mediaId)?.also { detailsCache[mediaId] = it }
    fun isRealTitle(title: String?, apiName: String?) = PluginDiskCache.isRealTitle(title, apiName)
    fun isDeviceOnline(ctx: Context) = PluginDiskCache.isDeviceOnline(ctx)
    fun toBackdropUrl(url: String?) = PluginDiskCache.toBackdropUrl(url)

    fun getQuickMeta(ctx: Context, id: Int): QuickMediaMeta? =
        detailsCache[id]?.let { QuickMediaMeta(it.title, it.year, it.isSeries, it.ratingText, it.tags, it.posterUrl, it.backdropUrl, it.plot) }
            ?: PluginDiskCache.getQuickMeta(ctx, id)

    fun prefillMissingMeta(context: Context, mediaIds: List<Int>) {
        val ctx = context.applicationContext
        val pending = mediaIds.distinct().filter { id ->
            if (id == 0 || !isPluginMedia(id) || !prefillTried.add(id)) return@filter false
            val item = mediaCache[id] ?: return@filter false
            !isRealTitle(getQuickMeta(ctx, id)?.title, item.apiName) && !isRealTitle(item.title, item.apiName)
        }
        if (pending.isEmpty()) return
        scope.launch {
            pending.chunked(3).forEach { batch ->
                supervisorScope { batch.map { id -> async { runCatching { loadMediaDetails(ctx, id, false) } } }.awaitAll() }
            }
        }
    }

    fun ensureCachedItem(id: Int, title: String, url: String, apiName: String, posterUrl: String?, isSeries: Boolean) {
        if (id != 0 && url.isNotBlank() && apiName.isNotBlank() && !mediaCache.containsKey(id)) mediaCache[id] = PluginMediaItem(id, title, url, apiName, posterUrl, if (isSeries) TvType.TvSeries else TvType.Movie)
    }

    fun getPopularCachedItems(limit: Int = 18): List<Media> = mediaCache.values.filter { !it.posterUrl.isNullOrBlank() && it.title.isNotBlank() }.distinctBy { it.id }.take(limit).map(::toMedia)

    private fun toMedia(it: PluginMediaItem): Media =
        if (it.type == TvType.TvSeries || it.type == TvType.Anime || it.type == TvType.AsianDrama || it.type == TvType.OVA) Media.Tv(it.id, it.title, it.posterUrl, it.posterUrl, "Source: ${it.apiName}", it.year?.toString(), 8.0, emptyList())
        else Media.Movie(it.id, it.title, it.posterUrl, it.posterUrl, "Source: ${it.apiName}", it.year?.toString(), 8.0, emptyList())

    private fun ctxOrNull(fb: Context? = null): Context? { if (fb != null && appCtx == null) appCtx = fb.applicationContext; return appCtx }

    private suspend fun loadPage(api: MainAPI, p: MainPageData): List<FeedItem.HorizontalList> {
        val res = withTimeoutOrNull(14_000L) { api.getMainPage(1, MainPageRequest(p.name, p.data, p.horizontalImages)) } ?: return emptyList()
        return res.items.mapNotNull { hl -> val m = hl.list.mapNotNull { mapItem(api, it) }.distinctBy(::idOf); if (m.isNotEmpty()) FeedItem.HorizontalList(hl.name.ifBlank { p.name.ifBlank { api.name } }, m, hl.isHorizontalImages) else null }
    }

    suspend fun fetchHomeRows(context: Context? = null, selectedProviderName: String? = null, forceRefresh: Boolean = false): List<FeedItem> = withContext(Dispatchers.IO) {
        val ctx = ctxOrNull(context) ?: return@withContext emptyList()
        homeMutex.withLock {
            val mgr = PluginManager.getInstance(ctx); val target = selectedProviderName ?: mgr.getSelectedProviderName()
            val key = (target ?: "__default__").lowercase()
            if (!forceRefresh) homeCache[key]?.let { (ts, list) -> if (System.currentTimeMillis() - ts < HOME_TTL_MS && list.isNotEmpty()) { lastPluginError = null; return@withLock list } }

            val prefs = ctx.getSharedPreferences(CRASH_PREFS, 0)
            val crash = prefs.getString("last_crash", null); val blk = prefs.getString("blocked_provider", null)
            if (!crash.isNullOrBlank() && (blk == "__ANY__" || (!blk.isNullOrBlank() && blk.equals(target, true)))) { lastPluginError = "Crash:\n$crash"; return@withLock emptyList() }

            lastProv = target
            val all = try { mgr.getActiveApis() } catch (t: Throwable) { lastPluginError = "Init: ${t.message}"; return@withLock emptyList() }
            if (all.isEmpty()) { lastPluginError = null; return@withLock emptyList() }
            val apis = if (!target.isNullOrBlank()) all.filter { it.name.equals(target, true) }.ifEmpty { listOf(all.first()) } else all.take(1)

            val errs = mutableListOf<String>()
            val rows = supervisorScope {
                apis.map { api -> async {
                    try {
                        val pages = if (api.mainPage.isNotEmpty()) api.mainPage.take(4) else if (api.hasMainPage) listOf(MainPageData(api.name, api.mainUrl)) else emptyList()
                        if (pages.isEmpty()) emptyList() else loadPage(api, pages.first()) + pages.drop(1).map { p -> async { loadPage(api, p) } }.awaitAll().flatten()
                    } catch (t: Throwable) { synchronized(errs) { errs.add("${api.name}: ${(t.cause ?: t).message}") }; emptyList() }
                } }.awaitAll().flatten()
            }

            if (rows.isEmpty()) { lastPluginError = errs.firstOrNull() ?: "0 items"; return@withLock emptyList() }
            lastPluginError = null; prefs.edit().clear().apply()
            val hero = rows.flatMap { it.data }.firstOrNull { when (it) { is Media.Movie -> !it.posterPath.isNullOrBlank(); is Media.Tv -> !it.posterPath.isNullOrBlank(); else -> false } } ?: rows.first().data.firstOrNull()
            val res = buildList { if (hero != null) add(FeedItem.Header(hero)); addAll(rows) }
            homeCache[key] = System.currentTimeMillis() to res
            hero?.let { h -> val hid = idOf(h); if (hid != 0 && !detailsCache.containsKey(hid)) scope.launch { loadMediaDetails(ctx, hid, false) } }
            res
        }
    }

    suspend fun searchAllPluginsWithStatus(
        context: Context, query: String, providerName: String? = null, onPartial: suspend (List<Media>) -> Unit
    ): SearchOutcome = withContext(Dispatchers.IO) {
        val q = query.trim(); if (q.isBlank()) return@withContext SearchOutcome(emptyList())
        val ctx = ctxOrNull(context) ?: return@withContext SearchOutcome(emptyList(), errorDetail = "Context unavailable")
        if (!isDeviceOnline(ctx)) return@withContext SearchOutcome(emptyList(), isOffline = true, errorDetail = "No internet connection")
        val mgr = PluginManager.getInstance(ctx); val activeName = mgr.getSelectedProviderName()
        val all = mgr.getActiveApis().sortedBy { if (it.name.equals(activeName, true)) 0 else 1 }
        val apis = if (!providerName.isNullOrBlank()) all.filter { it.name.equals(providerName, true) } else all.take(8)
        if (apis.isEmpty()) return@withContext SearchOutcome(emptyList(), errorDetail = "No active streaming sources enabled")

        val merged = LinkedHashMap<Int, Media>(); val emitLock = Mutex()
        val failed = AtomicInteger(0); val timedOut = AtomicInteger(0)
        val errors = Collections.synchronizedList(mutableListOf<String>())
        supervisorScope {
            apis.map { api -> async {
                val hits = try {
                    val raw = withTimeoutOrNull(8_000L) { api.search(q) }
                    if (raw == null) { timedOut.incrementAndGet(); errors.add("${api.name}: timed out"); emptyList() }
                    else raw.mapNotNull { mapItem(api, it) }
                } catch (ce: CancellationException) { throw ce }
                catch (t: Throwable) {
                    failed.incrementAndGet()
                    val msg = (t.cause ?: t).message ?: t.javaClass.simpleName
                    lastPluginError = msg; errors.add("${api.name}: $msg"); emptyList()
                }
                if (hits.isNotEmpty()) {
                    currentCoroutineContext().ensureActive()
                    val snap = emitLock.withLock { hits.forEach { m -> merged.putIfAbsent(idOf(m), m) }; merged.values.toList() }
                    withContext(Dispatchers.Main) { currentCoroutineContext().ensureActive(); onPartial(snap) }
                }
            } }.awaitAll()
        }
        SearchOutcome(merged.values.toList(), failed.get(), timedOut.get(), apis.size, false, errors.firstOrNull())
    }

    suspend fun searchAllPluginsProgressive(
        context: Context, query: String, providerName: String? = null, onPartial: suspend (List<Media>) -> Unit
    ): List<Media> = searchAllPluginsWithStatus(context, query, providerName, onPartial).items

    suspend fun searchAllPlugins(context: Context, query: String, providerName: String? = null): List<Media> =
        searchAllPluginsProgressive(context, query, providerName) {}

    suspend fun loadMediaDetails(context: Context, mediaId: Int, priority: Boolean = true): Result<ResolvedPluginContent> {
        detailsCache[mediaId]?.let { return Result.success(it) }
        val app = context.applicationContext
        val job = synchronized(inFlight) {
            inFlight[mediaId]?.takeIf { it.isActive } ?: scope.async { doLoad(app, mediaId, priority) }.also { d ->
                inFlight[mediaId] = d; d.invokeOnCompletion { synchronized(inFlight) { if (inFlight[mediaId] === d) inFlight.remove(mediaId) } }
            }
        }
        return job.await()
    }

    private suspend fun doLoad(ctx: Context, id: Int, prio: Boolean): Result<ResolvedPluginContent> {
        val item = mediaCache[id] ?: return Result.failure(IllegalStateException("Not found"))
        val api = findApi(ctx, item.apiName) ?: return Result.failure(IllegalStateException("${item.apiName} disabled"))
        val timeouts = if (prio) longArrayOf(28_000L, 18_000L) else longArrayOf(22_000L)
        var err = "Timed out"
        for (i in timeouts.indices) {
            try {
                var to = true
                val l = withTimeoutOrNull(timeouts[i]) {
                    val u = item.url; val r = api.load(u) ?: if (!u.startsWith("http", true) && !u.trimStart().startsWith("{") && !u.trimStart().startsWith("[")) api.load(api.fixUrl(u)) else null
                    to = false; r
                }
                if (l != null) { val c = buildRes(api, item, l); detailsCache[id] = c; PluginDiskCache.saveQuickAndDetails(ctx, id, c); withContext(Dispatchers.Main) { metaVersion++ }; return Result.success(c) }
                err = if (to) "Timed out" else "Empty details"
            } catch (ce: CancellationException) { throw ce } catch (t: Throwable) { err = (t.cause ?: t).message ?: "Load failed" }
            if (i < timeouts.lastIndex) delay(250L)
        }
        return Result.failure(IllegalStateException(err))
    }

    private fun buildRes(api: MainAPI, item: PluginMediaItem, l: LoadResponse): ResolvedPluginContent {
        val rate = l.score?.toFloat(10)?.takeIf { it > 0f }?.let { String.format("%.1f", it) }
        val p = api.fixUrlNull(l.posterUrl) ?: item.posterUrl; val bg = toBackdropUrl(api.fixUrlNull(l.backgroundPosterUrl) ?: p)
        val cast = l.actors.orEmpty().map { it.actor.name }.filter { it.isNotBlank() }.distinct()
        val recs = l.recommendations.orEmpty().mapNotNull { mapItem(api, it) }.distinctBy(::idOf)
        val isTv = l is TvSeriesLoadResponse || l is AnimeLoadResponse
        val movUrl = when (l) { is MovieLoadResponse -> l.dataUrl.ifBlank { l.url }; is LiveStreamLoadResponse -> l.dataUrl.ifBlank { l.url }; else -> if (isTv) null else l.url }
        val eps = when (l) { is TvSeriesLoadResponse -> l.episodes; is AnimeLoadResponse -> l.episodes.values.flatten(); else -> emptyList() }
        return ResolvedPluginContent(l.name.ifBlank { item.title }, l.plot, l.year ?: item.year, isTv, movUrl, eps, p, l.duration, rate, l.tags.orEmpty(), bg, cast, recs)
    }

    suspend fun extractPlayableLinks(context: Context, mediaId: Int, dataUrl: String): Result<List<ExtractorLink>> = withContext(Dispatchers.IO) {
        try {
            val item = mediaCache[mediaId] ?: return@withContext Result.failure(IllegalStateException("Not found"))
            val api = findApi(context, item.apiName) ?: return@withContext Result.failure(IllegalStateException("${item.apiName} disabled"))
            val links = mutableListOf<ExtractorLink>(); val subs = mutableListOf<SubtitleFile>()
            withTimeoutOrNull(20_000L) { api.loadLinks(dataUrl, false, { s -> synchronized(subs) { subs.add(s) } }, { l -> synchronized(links) { links.add(l) } }) }
            lastSubtitles = subs.distinctBy { it.url }
            if (links.isEmpty() && (dataUrl.contains(".m3u8", true) || dataUrl.contains(".mp4", true))) {
                links.add(newExtractorLink(api.name, "Direct", dataUrl, if (dataUrl.contains(".m3u8", true)) ExtractorLinkType.M3U8 else ExtractorLinkType.VIDEO))
            }
            val ok = links.filter { it.url.startsWith("http", true) && it.type != ExtractorLinkType.TORRENT && it.type != ExtractorLinkType.MAGNET && !it.url.endsWith(".torrent", true) }.distinctBy { it.url }.sortedByDescending { it.quality }
            if (ok.isEmpty()) return@withContext Result.failure(IllegalStateException("No stream"))
            val f = ok.first()
            lastStreamHeaders = buildMap { putAll(f.headers); if (f.referer.isNotBlank() && !containsKey("Referer")) put("Referer", f.referer) }
            lastVideoInterceptor = runCatching { api.getVideoInterceptor(f) }.getOrNull()
            Result.success(ok)
        } catch (t: Throwable) { Result.failure(IllegalStateException((t.cause ?: t).message ?: "Stream error")) }
    }

    private fun idOf(m: Media) = when (m) { is Media.Movie -> m.id; is Media.Tv -> m.id; is Media.Person -> m.id }
    private fun findApi(ctx: Context, name: String) = PluginManager.getInstance(ctx).getActiveApis().find { it.name.equals(name, true) }

    private fun mapItem(api: MainAPI, item: SearchResponse): Media? {
        if (item.url.isBlank()) return null
        val t = item.name.ifBlank { api.name }; val h = "${api.name}_${item.url}".hashCode()
        val id = if (h == 0) -1 else if (h > 0) -h else h
        val p = api.fixUrlNull(item.posterUrl); val type = item.type ?: TvType.Movie
        val yr = when (item) { is MovieSearchResponse -> item.year; is TvSeriesSearchResponse -> item.year; is AnimeSearchResponse -> item.year; else -> null }
        return toMedia(PluginMediaItem(id, t, item.url, api.name, p, type, yr).also { mediaCache[id] = it })
    }
}

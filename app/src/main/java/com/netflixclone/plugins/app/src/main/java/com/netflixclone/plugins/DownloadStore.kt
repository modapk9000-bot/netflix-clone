package com.netflixclone.plugins

import android.content.Context
import android.net.Uri
import android.os.Environment
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.lagradost.cloudstream3.SubtitleFile
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.util.concurrent.ConcurrentHashMap

object NetflixBootstrapper {
    private const val CASTLE_REPO = "https://raw.githubusercontent.com/NivinCNC/CNCVerse-Cloud-Stream-Extension/builds/CNC.json"
    private const val CASTLE_CS3 = "https://raw.githubusercontent.com/NivinCNC/CNCVerse-Cloud-Stream-Extension/builds/CastleTvProvider.cs3"
    private const val PREF_BOOT = "nightflix_bootstrap_prefs"
    private const val KEY_CASTLE_MIGRATED = "castle_default_migrated_v1"
    private val lock = Mutex()

    private fun isCastlePlugin(p: InstalledPlugin): Boolean =
        !p.isUtility && (p.name.contains("castle", true) || p.sourceUrl.contains("CastleTvProvider", true))

    suspend fun ensureNetflixReady(context: Context): Boolean = withContext(Dispatchers.IO) {
        val ctx = context.applicationContext
        lock.withLock {
            val pm = PluginManager.getInstance(ctx)
            val bootPrefs = ctx.getSharedPreferences(PREF_BOOT, Context.MODE_PRIVATE)
            val migrated = bootPrefs.getBoolean(KEY_CASTLE_MIGRATED, false)
            val currentAll = pm.getInstalledPlugins()

            if (migrated && currentAll.any { it.enabled && !it.isUtility }) {
                return@withLock true
            }

            var castle = currentAll.firstOrNull(::isCastlePlugin)
            if (castle == null) {
                var ok = false
                val repoItems = withTimeoutOrNull(14_000L) { pm.fetchRepoPlugins(CASTLE_REPO) }?.getOrNull().orEmpty()
                val target = repoItems.firstOrNull {
                    it.name.equals("CastleTvProvider", true) ||
                        it.name.contains("castletv", true) ||
                        it.name.contains("castle", true) ||
                        it.url.contains("CastleTvProvider", true)
                }
                if (target != null) {
                    ok = withTimeoutOrNull(22_000L) { pm.installSinglePluginFromUrl(target.url) }?.isSuccess == true
                }
                if (!ok) {
                    ok = withTimeoutOrNull(22_000L) { pm.installSinglePluginFromUrl(CASTLE_CS3) }?.isSuccess == true
                }
                if (ok) castle = pm.getInstalledPlugins().firstOrNull(::isCastlePlugin)
            }

            if (castle != null) {
                if (!castle.enabled) pm.setPluginEnabled(castle.id, true)
                pm.setSelectedProviderName(castle.name)
                PluginRepository.clearCrashState(ctx)
                bootPrefs.edit().putBoolean(KEY_CASTLE_MIGRATED, true).apply()
                return@withLock true
            }

            pm.getInstalledPlugins().any { it.enabled && !it.isUtility }
        }
    }
}

enum class DownloadState { NONE, QUEUED, DOWNLOADING, COMPLETED, FAILED }
data class DownloadProgress(val percent: Int, val bytes: Long, val status: String)

data class SeasonEpisodeReq(val episodeLabel: String, val dataUrl: String, val posterUrl: String? = null)

data class SeasonDownloadSummary(
    val total: Int = 0, val completed: Int = 0, val active: Int = 0, val queued: Int = 0,
    val failed: Int = 0, val activePercent: Int = 0, val activeLabel: String? = null, val activeStatus: String? = null
) {
    val isBusy get() = active > 0 || queued > 0
    val isAllDone get() = total > 0 && completed >= total
    val progress get() = if (total <= 0) 0f else ((completed + (if (active > 0) activePercent / 100f else 0f)) / total.toFloat()).coerceIn(0f, 1f)
}

private data class QueuedDownloadSpec(
    val key: String, val mediaId: Int, val title: String, val episodeLabel: String?,
    val posterUrl: String?, val backdropUrl: String?, val dataUrl: String, val apiName: String, val isSeries: Boolean
)

data class DownloadedEntry(
    val key: String, val mediaId: Int, val title: String, val episodeLabel: String?,
    val posterUrl: String?, val backdropUrl: String?, val streamUrl: String, val dataUrl: String,
    val apiName: String, val isSeries: Boolean, val qualityLabel: String,
    val isDirectFile: Boolean, val localPath: String = "", val fileBytes: Long = 0L,
    val localSubs: List<String> = emptyList(), val createdAt: Long = System.currentTimeMillis(),
    val status: String = DownloadStore.ST_COMPLETED, val errorMessage: String = "",
    val headersJson: String = "", val audioLabels: List<String> = emptyList(),
    val downloadedByProfileId: String = "", val downloadedByProfileName: String = "",
    val actualHeight: Int = 0
)

object DownloadStore {
    const val ST_QUEUED = "QUEUED"
    const val ST_DOWNLOADING = "DOWNLOADING"
    const val ST_COMPLETED = "COMPLETED"
    const val ST_FAILED = "FAILED"

    private const val PREFS = "netflix_downloads_v2"
    private const val MAX_ITEMS = 120
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val prefsLock = Any()
    private val queueLock = Any()
    private val pendingQueue = LinkedHashMap<String, QueuedDownloadSpec>()
    @Volatile private var queueWorker: Job? = null
    @Volatile private var activeQueueKey: String? = null
    private val recovered = java.util.concurrent.atomic.AtomicBoolean(false)
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())

    var version by mutableStateOf(0); private set
    val progressMap = mutableStateMapOf<String, DownloadProgress>()

    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    fun makeKey(mediaId: Int, episodeLabel: String?) = "${mediaId}_${episodeLabel.orEmpty().trim()}"
    fun isPlayableOffline(entry: DownloadedEntry): Boolean = entry.status == ST_COMPLETED && DownloadStoreCodec.isFileComplete(entry.localPath)
    fun actualFileBytes(e: DownloadedEntry): Long = DownloadStoreCodec.actualFileBytes(e)

    fun recoverInterrupted(ctx: Context) {
        if (!recovered.compareAndSet(false, true)) return
        val app = ctx.applicationContext; var changed = false
        synchronized(prefsLock) {
            val cur = DownloadStoreCodec.decode(prefs(app).getString("items", null))
            val fixed = cur.map { e ->
                if ((e.status == ST_DOWNLOADING || e.status == ST_QUEUED) && !activeJobs.containsKey(e.key)) {
                    DownloadStoreCodec.cleanupFiles(e.localPath, e.localSubs); changed = true
                    e.copy(status = ST_FAILED, fileBytes = 0L, localSubs = emptyList(), errorMessage = "Interrupted — tap Retry")
                } else if (e.status == ST_COMPLETED && !DownloadStoreCodec.isFileComplete(e.localPath)) {
                    changed = true; e.copy(status = ST_FAILED, fileBytes = 0L, errorMessage = "File missing — tap Retry")
                } else e
            }
            if (changed) prefs(app).edit().putString("items", DownloadStoreCodec.encode(fixed)).commit()
        }
        if (changed) bumpMain()
    }

    fun getAll(ctx: Context): List<DownloadedEntry> {
        recoverInterrupted(ctx)
        return synchronized(prefsLock) { DownloadStoreCodec.decode(prefs(ctx).getString("items", null)).sortedByDescending { it.createdAt } }
    }

    fun getCompleted(ctx: Context): List<DownloadedEntry> = getAll(ctx).filter(::isPlayableOffline)
    fun getCompletedCount(ctx: Context): Int = getCompleted(ctx).size
    fun getEntry(ctx: Context, mediaId: Int, episodeLabel: String? = null): DownloadedEntry? =
        if (mediaId == 0) null else getAll(ctx).firstOrNull { it.key == makeKey(mediaId, episodeLabel) }

    fun getState(ctx: Context, mediaId: Int, episodeLabel: String? = null): Pair<DownloadState, Int> {
        if (mediaId == 0) return DownloadState.NONE to 0
        val k = makeKey(mediaId, episodeLabel)
        synchronized(queueLock) { if (pendingQueue.containsKey(k) && activeQueueKey != k) return DownloadState.QUEUED to 0 }
        progressMap[k]?.let { p ->
            return when {
                p.percent < 0 -> DownloadState.FAILED to 0
                p.status == "Queued" -> DownloadState.QUEUED to 0
                else -> DownloadState.DOWNLOADING to p.percent
            }
        }
        val entry = getAll(ctx).firstOrNull { it.key == k } ?: return DownloadState.NONE to 0
        return when {
            isPlayableOffline(entry) -> DownloadState.COMPLETED to 100
            entry.status == ST_QUEUED -> DownloadState.QUEUED to 0
            entry.status == ST_DOWNLOADING -> DownloadState.DOWNLOADING to 0
            entry.status == ST_FAILED -> DownloadState.FAILED to 0
            else -> DownloadState.NONE to 0
        }
    }

    fun getSeasonSummary(ctx: Context, mediaId: Int, epTags: List<String>): SeasonDownloadSummary {
        if (mediaId == 0 || epTags.isEmpty()) return SeasonDownloadSummary()
        val entries = getAll(ctx).filter { it.mediaId == mediaId }.associateBy { it.key }
        var done = 0; var act = 0; var q = 0; var fail = 0; var actPct = 0
        var actLbl: String? = null; var actSt: String? = null
        epTags.forEach { tag ->
            val k = makeKey(mediaId, tag)
            val isPend = synchronized(queueLock) { pendingQueue.containsKey(k) && activeQueueKey != k }
            val prog = progressMap[k]
            val e = entries[k]
            when {
                isPend || prog?.status == "Queued" -> q++
                prog != null && prog.percent >= 0 -> { act++; if (actLbl == null) { actPct = prog.percent; actLbl = tag; actSt = prog.status } }
                prog != null && prog.percent < 0 -> fail++
                e != null && isPlayableOffline(e) -> done++
                e?.status == ST_QUEUED -> q++
                e?.status == ST_DOWNLOADING -> { act++; if (actLbl == null) { actLbl = tag; actSt = "Starting..." } }
                e?.status == ST_FAILED -> fail++
            }
        }
        return SeasonDownloadSummary(epTags.size, done, act, q, fail, actPct, actLbl, actSt)
    }

    fun isDownloaded(ctx: Context, mediaId: Int, episodeLabel: String? = null): Boolean =
        getState(ctx, mediaId, episodeLabel).first == DownloadState.COMPLETED

    fun updateQualityLabel(ctx: Context, mediaId: Int, episodeLabel: String?, height: Int) {
        if (mediaId == 0 || height <= 0) return
        val app = ctx.applicationContext; val k = makeKey(mediaId, episodeLabel); val lbl = "${height}p"
        var updated = false
        synchronized(prefsLock) {
            val all = DownloadStoreCodec.decode(prefs(app).getString("items", null))
            val ex = all.firstOrNull { it.key == k } ?: return
            if (ex.qualityLabel == lbl && ex.actualHeight == height) return
            prefs(app).edit().putString("items", DownloadStoreCodec.encode(all.map { if (it.key == k) it.copy(qualityLabel = lbl, actualHeight = height) else it })).apply()
            updated = true
        }
        if (updated) bumpMain()
    }

    fun getLocalSubtitles(ctx: Context, playUri: String): List<Pair<String, String>> {
        if (!playUri.startsWith("file://", true)) return emptyList()
        val path = Uri.parse(playUri).path ?: return emptyList()
        val match = getAll(ctx).firstOrNull { it.localPath == path } ?: return emptyList()
        return match.localSubs.mapNotNull { raw ->
            val sep = raw.indexOf('|'); if (sep <= 0) return@mapNotNull null
            val f = File(raw.substring(sep + 1))
            if (f.exists() && f.length() > 0L) raw.substring(0, sep) to Uri.fromFile(f).toString() else null
        }
    }

    fun formatSize(bytes: Long): String = when {
        bytes >= 1_073_741_824L -> String.format("%.2f GB", bytes / 1_073_741_824.0)
        bytes >= 1_048_576L -> String.format("%.1f MB", bytes / 1_048_576.0)
        bytes >= 1024L -> "${bytes / 1024L} KB"
        else -> ""
    }

    private fun buildTargets(app: Context, key: String, title: String, ep: String?, streamUrl: String): Triple<Boolean, File, File> {
        val root = File(app.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: app.filesDir, "NightflixDownloads").apply { mkdirs() }
        val isHls = streamUrl.contains(".m3u8", true) || streamUrl.contains("playlist", true)
        val safe = (if (!ep.isNullOrBlank()) "${title}_$ep" else title).replace(Regex("[^A-Za-z0-9._-]"), "_").take(38)
        val hlsDir = File(root, "${safe}_${key.hashCode()}")
        val outFile = if (isHls) File(hlsDir, "master.m3u8") else File(root, "${safe}_${key.hashCode()}.mp4")
        return Triple(isHls, hlsDir, outFile)
    }

    fun enqueueSeason(
        ctx: Context, mediaId: Int, title: String, posterUrl: String?, backdropUrl: String?,
        apiName: String, episodes: List<SeasonEpisodeReq>
    ): Int {
        val app = ctx.applicationContext
        if (mediaId == 0 || episodes.isEmpty()) return 0
        if (!PluginRepository.isDeviceOnline(app)) {
            mainHandler.post { android.widget.Toast.makeText(app, "Connect to internet to download season", android.widget.Toast.LENGTH_SHORT).show() }
            return 0
        }
        val prof = ProfileStore.activeProfile
        val toAdd = mutableListOf<Pair<QueuedDownloadSpec, DownloadedEntry>>()
        val baseTs = System.currentTimeMillis()
        episodes.forEachIndexed { idx, ep ->
            if (ep.dataUrl.isBlank()) return@forEachIndexed
            val (st, _) = getState(app, mediaId, ep.episodeLabel)
            if (st == DownloadState.COMPLETED || st == DownloadState.DOWNLOADING || st == DownloadState.QUEUED) return@forEachIndexed
            val key = makeKey(mediaId, ep.episodeLabel)
            val bd = ep.posterUrl?.takeIf { it.isNotBlank() } ?: backdropUrl ?: PluginRepository.toBackdropUrl(posterUrl)
            val spec = QueuedDownloadSpec(key, mediaId, title, ep.episodeLabel, posterUrl, bd, ep.dataUrl, apiName, true)
            val entry = DownloadedEntry(
                key, mediaId, title, ep.episodeLabel, posterUrl, bd, "", ep.dataUrl, apiName, true,
                "Auto", true, "", 0L, emptyList(), baseTs + idx, ST_QUEUED, "", "", emptyList(), prof.id, prof.name, 0
            )
            toAdd.add(spec to entry)
        }
        if (toAdd.isEmpty()) return 0

        synchronized(queueLock) {
            toAdd.forEach { (spec, _) -> pendingQueue[spec.key] = spec }
        }
        toAdd.forEach { (spec, _) -> setProgMain(spec.key, DownloadProgress(0, 0L, "Queued")) }
        upsertBatch(app, toAdd.map { it.second })
        ensureQueueWorker(app)
        return toAdd.size
    }

    private fun ensureQueueWorker(app: Context) {
        synchronized(queueLock) {
            if (queueWorker?.isActive == true) return
            queueWorker = scope.launch {
                while (isActive) {
                    val next = synchronized(queueLock) {
                        val first = pendingQueue.entries.firstOrNull()
                        if (first != null) { pendingQueue.remove(first.key); activeQueueKey = first.key; first.value }
                        else { activeQueueKey = null; null }
                    } ?: break

                    val k = next.key
                    val job = scope.launch {
                        val myJob = currentCoroutineContext()[Job]
                        setProgMain(k, DownloadProgress(0, 0L, "Extracting link..."))
                        try {
                            if (!PluginRepository.isDeviceOnline(app)) throw IllegalStateException("No internet connection")
                            PluginRepository.ensureCachedItem(next.mediaId, next.title, next.dataUrl, next.apiName, next.posterUrl, next.isSeries)
                            val res = PluginRepository.extractPlayableLinks(app, next.mediaId, next.dataUrl)
                            val link = res.getOrNull()?.firstOrNull() ?: throw IllegalStateException(res.exceptionOrNull()?.message ?: "Stream unavailable")
                            val hdrs = buildMap { putAll(link.headers); if (link.referer.isNotBlank() && !containsKey("Referer")) put("Referer", link.referer) }
                            val subs = PluginRepository.lastSubtitles
                            val inter = PluginRepository.lastVideoInterceptor
                            val prof = ProfileStore.activeProfile
                            val entry = DownloadedEntry(
                                k, next.mediaId, next.title, next.episodeLabel, next.posterUrl, next.backdropUrl,
                                link.url, next.dataUrl, next.apiName, next.isSeries,
                                if (link.quality > 0) "~${link.quality}p" else "Auto", true, "",
                                0L, emptyList(), System.currentTimeMillis(), ST_DOWNLOADING, "",
                                DownloadStoreCodec.encodeHeaders(hdrs), emptyList(), prof.id, prof.name, 0
                            )
                            currentCoroutineContext().ensureActive()
                            if (activeJobs[k] === myJob) executeDownload(app, entry, hdrs, subs, inter, link.quality)
                        } catch (ce: CancellationException) {
                            removeProgMain(k); throw ce
                        } catch (t: Throwable) {
                            val msg = (t.message ?: "Extraction failed").take(64)
                            if (activeJobs[k] === myJob) {
                                val prof = ProfileStore.activeProfile
                                upsert(app, DownloadedEntry(k, next.mediaId, next.title, next.episodeLabel, next.posterUrl, next.backdropUrl, "", next.dataUrl, next.apiName, next.isSeries, "Auto", true, "", 0L, emptyList(), System.currentTimeMillis(), ST_FAILED, msg, "", emptyList(), prof.id, prof.name, 0))
                                setProgMain(k, DownloadProgress(-1, 0L, "Failed: $msg"))
                            }
                        } finally { if (activeJobs[k] === myJob) activeJobs.remove(k) }
                    }
                    activeJobs[k] = job
                    try { job.join() } finally {
                        synchronized(queueLock) { if (activeQueueKey == k) activeQueueKey = null }
                    }
                }
            }
        }
    }

    fun cancelSeason(ctx: Context, mediaId: Int, epTags: List<String>) {
        val app = ctx.applicationContext
        val keys = epTags.map { makeKey(mediaId, it) }.toSet()
        synchronized(queueLock) { keys.forEach { pendingQueue.remove(it) } }
        keys.forEach { k -> activeJobs.remove(k)?.cancel(); removeProgMain(k) }
        synchronized(prefsLock) {
            val all = DownloadStoreCodec.decode(prefs(app).getString("items", null))
            val kept = all.filterNot { e ->
                val drop = e.key in keys && !isPlayableOffline(e)
                if (drop) DownloadStoreCodec.cleanupFiles(e.localPath, e.localSubs)
                drop
            }
            prefs(app).edit().putString("items", DownloadStoreCodec.encode(kept)).commit()
        }
        bumpMain()
    }

    fun deleteSeason(ctx: Context, mediaId: Int, epTags: List<String>) {
        val app = ctx.applicationContext
        val keys = epTags.map { makeKey(mediaId, it) }.toSet()
        synchronized(queueLock) { keys.forEach { pendingQueue.remove(it) } }
        keys.forEach { k -> activeJobs.remove(k)?.cancel(); removeProgMain(k) }
        synchronized(prefsLock) {
            val all = DownloadStoreCodec.decode(prefs(app).getString("items", null))
            all.filter { it.key in keys }.forEach { DownloadStoreCodec.cleanupFiles(it.localPath, it.localSubs) }
            prefs(app).edit().putString("items", DownloadStoreCodec.encode(all.filterNot { it.key in keys })).commit()
        }
        bumpMain()
    }

    fun cancelAllActive(ctx: Context) {
        val app = ctx.applicationContext
        val qKeys = synchronized(queueLock) { pendingQueue.keys.toList().also { pendingQueue.clear() } }
        val aKeys = activeJobs.keys.toList()
        val allCancel = (qKeys + aKeys).toSet()
        allCancel.forEach { k -> activeJobs.remove(k)?.cancel(); removeProgMain(k) }
        synchronized(prefsLock) {
            val all = DownloadStoreCodec.decode(prefs(app).getString("items", null))
            val kept = all.filterNot { e ->
                val drop = (e.key in allCancel || e.status == ST_QUEUED || e.status == ST_DOWNLOADING) && !isPlayableOffline(e)
                if (drop) DownloadStoreCodec.cleanupFiles(e.localPath, e.localSubs)
                drop
            }
            prefs(app).edit().putString("items", DownloadStoreCodec.encode(kept)).commit()
        }
        bumpMain()
    }

    fun retryAllFailed(ctx: Context): Int {
        val app = ctx.applicationContext
        if (!PluginRepository.isDeviceOnline(app)) {
            mainHandler.post { android.widget.Toast.makeText(app, "Connect to internet to retry downloads", android.widget.Toast.LENGTH_SHORT).show() }
            return 0
        }
        val failed = getAll(app).filter { it.status == ST_FAILED && !activeJobs.containsKey(it.key) }
        if (failed.isEmpty()) return 0
        val toAdd = mutableListOf<Pair<QueuedDownloadSpec, DownloadedEntry>>()
        failed.forEach { e ->
            if (e.dataUrl.isNotBlank() && e.apiName.isNotBlank()) {
                val spec = QueuedDownloadSpec(e.key, e.mediaId, e.title, e.episodeLabel, e.posterUrl, e.backdropUrl, e.dataUrl, e.apiName, e.isSeries)
                toAdd.add(spec to e.copy(status = ST_QUEUED, errorMessage = "", fileBytes = 0L))
            } else retry(app, e)
        }
        if (toAdd.isNotEmpty()) {
            synchronized(queueLock) { toAdd.forEach { (s, _) -> pendingQueue[s.key] = s } }
            toAdd.forEach { (s, _) -> setProgMain(s.key, DownloadProgress(0, 0L, "Queued")) }
            upsertBatch(app, toAdd.map { it.second })
            ensureQueueWorker(app)
        }
        return failed.size
    }

    fun enqueueDownload(
        ctx: Context, mediaId: Int, title: String, episodeLabel: String?, posterUrl: String?, backdropUrl: String?,
        streamUrl: String, dataUrl: String, apiName: String, isSeries: Boolean, quality: Int,
        headers: Map<String, String>, externalSubs: List<SubtitleFile> = emptyList(),
        interceptor: okhttp3.Interceptor? = PluginRepository.lastVideoInterceptor
    ): DownloadedEntry {
        val app = ctx.applicationContext; val key = makeKey(mediaId, episodeLabel)
        synchronized(queueLock) { pendingQueue.remove(key) }
        val (_, _, outFile) = buildTargets(app, key, title, episodeLabel, streamUrl)
        val prof = ProfileStore.activeProfile
        val cleanHdrs = headers.filter { (k, v) -> k.isNotBlank() && v.isNotBlank() && !k.equals("Host", true) }
        val entry = DownloadedEntry(
            key, mediaId, title, episodeLabel?.takeIf { it.isNotBlank() }, posterUrl,
            backdropUrl ?: PluginRepository.toBackdropUrl(posterUrl), streamUrl, dataUrl, apiName, isSeries,
            if (quality > 0) "~${quality}p" else "Auto", isDirectFile = true, localPath = outFile.absolutePath,
            status = ST_DOWNLOADING, headersJson = DownloadStoreCodec.encodeHeaders(cleanHdrs),
            downloadedByProfileId = prof.id, downloadedByProfileName = prof.name
        )
        activeJobs.remove(key)?.cancel()
        setProgMain(key, DownloadProgress(0, 0L, "Starting..."))
        upsert(app, entry)
        val job = scope.launch { executeDownload(app, entry, cleanHdrs, externalSubs, interceptor, quality) }
        activeJobs[key] = job
        return entry
    }

    fun retry(ctx: Context, entry: DownloadedEntry) {
        val app = ctx.applicationContext
        if (!PluginRepository.isDeviceOnline(app)) {
            android.widget.Toast.makeText(app, "Connect to internet to retry download", android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        val key = entry.key
        synchronized(queueLock) { pendingQueue.remove(key) }
        activeJobs.remove(key)?.cancel()
        val retrying = entry.copy(status = ST_DOWNLOADING, errorMessage = "", fileBytes = 0L)
        setProgMain(key, DownloadProgress(0, 0L, "Refreshing link..."))
        upsert(app, retrying)

        val job = scope.launch {
            val myJob = currentCoroutineContext()[Job]
            var url = entry.streamUrl; var hdrs = DownloadStoreCodec.decodeHeaders(entry.headersJson)
            var subs = emptyList<SubtitleFile>(); var qHint = entry.actualHeight; var inter: okhttp3.Interceptor? = null
            if (entry.dataUrl.isNotBlank() && entry.apiName.isNotBlank()) {
                PluginRepository.ensureCachedItem(entry.mediaId, entry.title, entry.dataUrl, entry.apiName, entry.posterUrl, entry.isSeries)
                PluginRepository.extractPlayableLinks(app, entry.mediaId, entry.dataUrl).getOrNull()?.firstOrNull()?.let { fresh ->
                    url = fresh.url
                    hdrs = buildMap { putAll(fresh.headers); if (fresh.referer.isNotBlank() && !containsKey("Referer")) put("Referer", fresh.referer) }
                    subs = PluginRepository.lastSubtitles; if (fresh.quality > 0) qHint = fresh.quality
                    inter = PluginRepository.lastVideoInterceptor
                }
            }
            if (url.isBlank()) {
                val msg = "Stream link unavailable"
                if (activeJobs[key] === myJob) { upsert(app, retrying.copy(status = ST_FAILED, errorMessage = msg)); setProgMain(key, DownloadProgress(-1, 0L, msg)); activeJobs.remove(key) }
                return@launch
            }
            val updatedEntry = retrying.copy(streamUrl = url, headersJson = DownloadStoreCodec.encodeHeaders(hdrs), qualityLabel = if (qHint > 0) "~${qHint}p" else "Auto")
            executeDownload(app, updatedEntry, hdrs, subs, inter, qHint)
        }
        activeJobs[key] = job
    }

    private suspend fun executeDownload(
        app: Context, entry: DownloadedEntry, headers: Map<String, String>,
        externalSubs: List<SubtitleFile>, interceptor: okhttp3.Interceptor?, qualityHint: Int
    ) {
        val key = entry.key; val myJob = currentCoroutineContext()[Job]
        val (isHls, hlsDir, outFile) = buildTargets(app, key, entry.title, entry.episodeLabel, entry.streamUrl)
        val root = outFile.parentFile?.let { if (isHls) it.parentFile else it } ?: app.filesDir
        currentCoroutineContext().ensureActive()
        if (activeJobs[key] !== myJob) return
        val activeEntry = entry.copy(localPath = outFile.absolutePath, status = ST_DOWNLOADING)
        upsert(app, activeEntry)
        try {
            if (isHls) { hlsDir.deleteRecursively(); hlsDir.mkdirs() }
            val savedSubs = HlsOfflineEngine.downloadExternalSubs(app, externalSubs, if (isHls) hlsDir else root, headers, key.hashCode(), interceptor)
            val res = if (isHls) HlsOfflineEngine.downloadHlsPackage(app, activeEntry.streamUrl, headers, hlsDir, interceptor) { pct, b, st ->
                setProgMain(key, DownloadProgress(pct, b, st))
            } else HlsOfflineEngine.downloadDirect(app, activeEntry.streamUrl, headers, outFile, interceptor) { pct, b, tot ->
                setProgMain(key, DownloadProgress(pct, b, if (tot > 0L) "Downloading $pct%" else "Downloading..."))
            }
            currentCoroutineContext().ensureActive()
            if (res.totalBytes > 0L && DownloadStoreCodec.isFileComplete(outFile.absolutePath)) {
                val qLabel = when { res.height > 0 -> "${res.height}p"; qualityHint > 0 -> "~${qualityHint}p"; else -> "HD" }
                if (activeJobs[key] === myJob) {
                    upsert(app, activeEntry.copy(fileBytes = res.totalBytes, localSubs = savedSubs, qualityLabel = qLabel, actualHeight = res.height, audioLabels = res.audioLabels, status = ST_COMPLETED, errorMessage = ""))
                    removeProgMain(key)
                }
            } else throw IllegalStateException("Empty download")
        } catch (ce: CancellationException) {
            DownloadStoreCodec.cleanupFiles(outFile.absolutePath, emptyList()); removeProgMain(key)
        } catch (t: Throwable) {
            DownloadStoreCodec.cleanupFiles(outFile.absolutePath, emptyList())
            val msg = (t.message ?: "Download error").take(64)
            if (activeJobs[key] === myJob) { upsert(app, activeEntry.copy(status = ST_FAILED, errorMessage = msg, fileBytes = 0L, localSubs = emptyList())); setProgMain(key, DownloadProgress(-1, 0L, "Failed: $msg")) }
        } finally { if (activeJobs[key] === myJob) activeJobs.remove(key) }
    }

    fun remove(ctx: Context, key: String) {
        val app = ctx.applicationContext
        synchronized(queueLock) { pendingQueue.remove(key) }
        activeJobs.remove(key)?.cancel(); removeProgMain(key)
        synchronized(prefsLock) {
            val all = DownloadStoreCodec.decode(prefs(app).getString("items", null))
            all.firstOrNull { it.key == key }?.let { DownloadStoreCodec.cleanupFiles(it.localPath, it.localSubs) }
            prefs(app).edit().putString("items", DownloadStoreCodec.encode(all.filterNot { it.key == key })).commit()
        }
        bumpMain()
    }

    private fun upsert(ctx: Context, entry: DownloadedEntry) = upsertBatch(ctx, listOf(entry))

    private fun upsertBatch(ctx: Context, entries: List<DownloadedEntry>) {
        if (entries.isEmpty()) return
        val app = ctx.applicationContext
        val keys = entries.map { it.key }.toSet()
        synchronized(prefsLock) {
            val existing = DownloadStoreCodec.decode(prefs(app).getString("items", null)).filterNot { it.key in keys }
            val updated = entries + existing
            prefs(app).edit().putString("items", DownloadStoreCodec.encode(updated.take(MAX_ITEMS))).commit()
        }
        bumpMain()
    }

    private fun setProgMain(k: String, p: DownloadProgress) { if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) progressMap[k] = p else mainHandler.post { progressMap[k] = p } }
    private fun removeProgMain(k: String) { if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) progressMap.remove(k) else mainHandler.post { progressMap.remove(k) } }
    private fun bumpMain() { if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) version++ else mainHandler.post { version++ } }
}

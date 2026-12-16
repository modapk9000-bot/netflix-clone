package com.netflixclone.plugins

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.lagradost.cloudstream3.*
import com.lagradost.cloudstream3.plugins.BasePlugin
import com.lagradost.cloudstream3.plugins.Plugin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

data class InstalledPlugin(
    val id: String, val name: String, val mainUrl: String, val className: String, val filePath: String,
    val version: Int = 1, val enabled: Boolean = true, val apiIndex: Int = 0, val apiClassName: String? = null,
    val sourceUrl: String = "", val isUtility: Boolean = false
)

data class RepoPluginItem(
    val name: String, val description: String, val url: String, val version: Int = 1, val status: Int = 1,
    val iconUrl: String? = null, val language: String? = null, val fileSize: Long = 0L,
    val tvTypes: List<String> = emptyList(), val authors: List<String> = emptyList(), val repositoryUrl: String? = null
)

data class SavedRepo(
    val name: String, val url: String, val description: String = "",
    val iconUrl: String? = null, val totalPlugins: Int = 0, val loadError: String? = null
)

class PluginManager private constructor(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("nightflix_plugins", Context.MODE_PRIVATE)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val gson = Gson()
    private val loadedApiCache = mutableMapOf<String, MainAPI>()
    private val fileApisCache = mutableMapOf<String, List<MainAPI>>()
    private val loadedPlugins = mutableMapOf<String, BasePlugin>()

    var stateVersion by mutableStateOf(0); private set

    init {
        CloudStreamApp.context = appContext
        AcraApplication.context = appContext
        CloudStreamNetwork.init(appContext)
    }

    private val pluginsDir: File get() = File(appContext.filesDir, "plugins").apply { if (!exists()) mkdirs() }
    private val optDexDir: File get() = File(appContext.codeCacheDir, "plugin_dex").apply { if (!exists()) mkdirs() }

    private fun bump() {
        if (Looper.myLooper() == Looper.getMainLooper()) stateVersion++ else mainHandler.post { stateVersion++ }
    }

    fun getSelectedProviderName(): String? {
        val saved = prefs.getString(KEY_SELECTED_PROVIDER, null) ?: return null
        val active = getInstalledPlugins().filter { it.enabled && !it.isUtility }.map { it.name }
        return if (active.any { it.equals(saved, true) }) saved else active.firstOrNull()
    }

    fun setSelectedProviderName(name: String?) {
        if (name.isNullOrBlank()) prefs.edit().remove(KEY_SELECTED_PROVIDER).apply()
        else prefs.edit().putString(KEY_SELECTED_PROVIDER, name).apply()
        bump()
    }

    fun getSavedRepos(): List<SavedRepo> {
        val raw = prefs.getString(KEY_REPOS, null) ?: return emptyList()
        return runCatching { gson.fromJson<List<SavedRepo>>(raw, object : TypeToken<List<SavedRepo>>() {}.type) ?: emptyList() }.getOrDefault(emptyList())
    }

    fun saveRepo(repo: SavedRepo) = saveReposBulk(listOf(repo))

    fun saveReposBulk(incoming: List<SavedRepo>) {
        if (incoming.isEmpty()) return
        val map = LinkedHashMap<String, SavedRepo>()
        getSavedRepos().forEach { map[it.url.lowercase()] = it }
        incoming.forEach { r ->
            if (r.url.isNotBlank()) {
                val k = r.url.lowercase(); val old = map[k]
                map[k] = SavedRepo(
                    r.name.ifBlank { old?.name ?: r.url.substringAfterLast('/') }, r.url,
                    r.description.ifBlank { old?.description.orEmpty() }, r.iconUrl ?: old?.iconUrl,
                    if (r.totalPlugins > 0) r.totalPlugins else (old?.totalPlugins ?: 0), r.loadError
                )
            }
        }
        prefs.edit().putString(KEY_REPOS, gson.toJson(map.values.toList())).apply(); bump()
    }

    fun removeRepo(url: String) {
        CloudStreamNetwork.deleteCachedRepoItems(appContext, url)
        prefs.edit().putString(KEY_REPOS, gson.toJson(getSavedRepos().filterNot { it.url.equals(url, true) })).apply(); bump()
    }

    fun getCachedRepoItems(repoUrl: String) = CloudStreamNetwork.getCachedRepoItems(appContext, repoUrl)

    fun countDownloadedInRepo(repoUrl: String): Pair<Int, Int> {
        val cached = getCachedRepoItems(repoUrl)
        if (cached.isNotEmpty()) return cached.count { isRepoItemInstalled(it) } to cached.size
        val saved = getSavedRepos().firstOrNull { it.url.equals(repoUrl, true) }
        val baseDir = repoUrl.substringBeforeLast('/', "").lowercase()
        val byPrefix = if (baseDir.length > 10) rawPlugins().count { it.sourceUrl.lowercase().startsWith(baseDir) } else 0
        return byPrefix to (saved?.totalPlugins ?: 0)
    }

    fun removeAllPluginsForRepo(repoUrl: String): Int {
        val cached = getCachedRepoItems(repoUrl); var n = 0
        if (cached.isNotEmpty()) cached.forEach { if (isRepoItemInstalled(it)) { removeRepoItem(it); n++ } }
        else {
            val baseDir = repoUrl.substringBeforeLast('/', "").lowercase()
            if (baseDir.length > 10) rawPlugins().filter { it.sourceUrl.lowercase().startsWith(baseDir) }.forEach { removePlugin(it.id); n++ }
        }
        return n
    }

    private fun rawPlugins(): List<InstalledPlugin> {
        val raw = prefs.getString(KEY_PLUGINS, null) ?: return emptyList()
        return runCatching { gson.fromJson<List<InstalledPlugin>>(raw, object : TypeToken<List<InstalledPlugin>>() {}.type) ?: emptyList() }.getOrDefault(emptyList())
    }

    fun getInstalledPlugins(): List<InstalledPlugin> = rawPlugins().sortedBy { it.name.lowercase() }
    private fun savePlugins(list: List<InstalledPlugin>) { prefs.edit().putString(KEY_PLUGINS, gson.toJson(list)).apply(); bump() }

    private fun matchesItem(p: InstalledPlugin, item: RepoPluginItem): Boolean {
        val clean = item.name.trim()
        return (p.sourceUrl.isNotBlank() && p.sourceUrl.equals(item.url, true)) ||
            p.name.equals(clean, true) || p.name.removeSuffix(" (Extractor)").equals(clean, true)
    }

    fun isRepoItemInstalled(item: RepoPluginItem) = rawPlugins().any { matchesItem(it, item) }
    fun removeRepoItem(item: RepoPluginItem) { rawPlugins().filter { matchesItem(it, item) }.forEach { removePlugin(it.id) } }

    fun hasPluginSettings(item: RepoPluginItem): Boolean {
        val m = rawPlugins().firstOrNull { matchesItem(it, item) } ?: return false
        return (getPluginInstance(m) as? Plugin)?.openSettings != null
    }

    fun openPluginSettings(ctx: Context, item: RepoPluginItem): Boolean {
        val m = rawPlugins().firstOrNull { matchesItem(it, item) } ?: return false
        val fn = (getPluginInstance(m) as? Plugin)?.openSettings ?: return false
        return runCatching { fn.invoke(ctx); true }.getOrDefault(false)
    }

    private fun getPluginInstance(p: InstalledPlugin): BasePlugin? {
        loadedPlugins[p.filePath]?.let { return it }
        val f = File(p.filePath); if (!f.exists()) return null
        runCatching { Cs3DexLoader.loadAllApisFromFile(appContext, optDexDir, f, p.className, true, loadedPlugins) }
        return loadedPlugins[p.filePath]
    }

    fun setPluginEnabled(id: String, enabled: Boolean) {
        savePlugins(rawPlugins().map { if (it.id == id) it.copy(enabled = enabled) else it })
        if (!enabled) loadedApiCache.remove(id)
    }

    fun removePlugin(id: String) {
        val cur = rawPlugins(); val t = cur.find { it.id == id }
        if (t != null) {
            if (cur.none { it.id != id && it.filePath == t.filePath }) {
                runCatching { loadedPlugins.remove(t.filePath)?.beforeUnload() }
                fileApisCache.remove(t.filePath); runCatching { File(t.filePath).delete() }
            }
            loadedApiCache.remove(id)
        }
        savePlugins(cur.filterNot { it.id == id })
    }

    fun getActiveApis(): List<MainAPI> {
        val result = mutableListOf<MainAPI>()
        for (p in getInstalledPlugins().filter { it.enabled && !it.isUtility }) {
            val cached = loadedApiCache[p.id]
            if (cached != null) { result.add(cached); continue }
            val file = File(p.filePath); if (!file.exists()) continue
            val apis = fileApisCache.getOrPut(p.filePath) {
                Cs3DexLoader.loadAllApisFromFile(appContext, optDexDir, file, p.className, true, loadedPlugins).first
            }
            val m = apis.find { !p.apiClassName.isNullOrBlank() && it.javaClass.name == p.apiClassName }
                ?: apis.find { it.name.equals(p.name, true) } ?: apis.getOrNull(p.apiIndex)
            if (m != null) { loadedApiCache[p.id] = m; result.add(m) }
        }
        return result
    }

    suspend fun installFromUri(uri: Uri): Result<List<InstalledPlugin>> = withContext(Dispatchers.IO) {
        try {
            val f = File(pluginsDir, "import_${UUID.randomUUID()}.cs3")
            appContext.contentResolver.openInputStream(uri)?.use { i -> FileOutputStream(f).use { i.copyTo(it) } }
                ?: return@withContext Result.failure(IllegalStateException("Cannot open file"))
            Result.success(registerCs3File(f, ""))
        } catch (e: Throwable) { Result.failure(e) }
    }

    suspend fun installSinglePluginFromUrl(cs3Url: String): Result<List<InstalledPlugin>> = withContext(Dispatchers.IO) {
        try { Result.success(downloadAndRegisterCs3(cs3Url.trim())) } catch (e: Throwable) { Result.failure(e) }
    }

    suspend fun fetchRepoPlugins(rawInput: String): Result<List<RepoPluginItem>> = withContext(Dispatchers.IO) {
        try {
            val resolved = CloudStreamNetwork.resolveRepoInput(appContext, rawInput)
                ?: throw IllegalStateException("Invalid URL or shortcode")
            if (resolved.endsWith(".cs3", true)) {
                val n = resolved.substringAfterLast('/').substringBeforeLast('.')
                return@withContext Result.success(listOf(RepoPluginItem(n.ifBlank { "Plugin" }, resolved, resolved)))
            }
            val body = CloudStreamNetwork.fetchTextWithFallback(appContext, resolved)
            val items = CloudStreamNetwork.extractRepoItems(appContext, body)
            if (items.isNotEmpty()) CloudStreamNetwork.saveCachedRepoItems(appContext, resolved, items)
            if (body.trim().startsWith("{")) {
                runCatching {
                    val o = JSONObject(body.trim())
                    val rName = o.optString("name").ifBlank { resolved.substringAfterLast('/').substringBeforeLast('.') }
                    if (o.has("pluginLists") || o.has("plugins")) saveRepo(SavedRepo(rName, resolved, o.optString("description", ""), o.optString("iconUrl").ifBlank { null }, items.size, null))
                }
            }
            if (items.isEmpty()) throw IllegalStateException("No .cs3 plugins found")
            Result.success(items)
        } catch (e: Throwable) {
            if (rawInput.startsWith("http", true)) {
                getSavedRepos().firstOrNull { it.url.equals(rawInput, true) }?.let { old -> saveRepo(old.copy(loadError = e.message ?: "Could not load")) }
            }
            Result.failure(e)
        }
    }

    suspend fun syncMissingRepoCounts() = withContext(Dispatchers.IO) {
        val pending = getSavedRepos().filter { it.totalPlugins <= 0 && it.loadError.isNullOrBlank() && getCachedRepoItems(it.url).isEmpty() }
        if (pending.isEmpty()) return@withContext
        pending.chunked(4).forEach { batch ->
            supervisorScope { batch.map { r -> async { runCatching { fetchRepoPlugins(r.url) } } }.awaitAll() }
        }
    }

    suspend fun updateAllInstalledPlugins(): Pair<Int, Int> = withContext(Dispatchers.IO) {
        val online = LinkedHashMap<String, RepoPluginItem>()
        getSavedRepos().forEach { r -> fetchRepoPlugins(r.url).getOrNull()?.forEach { online[it.url.lowercase()] = it } }
        var upd = 0; var chk = 0; val seen = HashSet<String>()
        rawPlugins().forEach { p ->
            val u = p.sourceUrl.lowercase()
            if (u.isNotBlank() && seen.add(u)) {
                chk++; val rem = online[u]
                if (rem != null && rem.version > p.version && runCatching { downloadAndRegisterCs3(rem.url) }.isSuccess) upd++
            }
        }
        upd to chk
    }

    private fun downloadAndRegisterCs3(cs3Url: String): List<InstalledPlugin> {
        val f = File(pluginsDir, "dl_${UUID.randomUUID()}.cs3")
        val primary = CloudStreamNetwork.convertRawGitUrl(cs3Url)
        val ok = runCatching { downloadToFile(primary, f) }.isSuccess || (primary != cs3Url && runCatching { downloadToFile(cs3Url, f) }.isSuccess)
        if (!ok) { runCatching { f.delete() }; throw IllegalStateException("Download failed") }
        return try { registerCs3File(f, cs3Url) } catch (t: Throwable) { runCatching { f.delete() }; throw t }
    }

    private fun downloadToFile(url: String, out: File) {
        CloudStreamNetwork.getClient(appContext).newCall(Request.Builder().url(url).build()).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
            resp.body?.byteStream()?.use { i -> FileOutputStream(out).use { i.copyTo(it) } } ?: throw IllegalStateException("Empty file")
        }
    }

    private fun registerCs3File(tempFile: File, sourceUrl: String): List<InstalledPlugin> {
        val m = Cs3DexLoader.readManifest(tempFile)
        PluginRepository.lastPluginError = null
        val (apis, errs) = Cs3DexLoader.loadAllApisFromFile(appContext, optDexDir, tempFile, m.className, m.requiresResources, loadedPlugins)
        if (errs.isNotEmpty()) PluginRepository.lastPluginError = errs.take(4).joinToString("\n")
        if (apis.isEmpty()) {
            if (m.className.isNotBlank()) {
                val clean = m.name.ifBlank { m.className.substringAfterLast('.') }
                val p = InstalledPlugin(UUID.randomUUID().toString(), clean, "", m.className, tempFile.absolutePath, m.version, true, 0, null, sourceUrl, isUtility = true)
                savePlugins(rawPlugins().filterNot { it.name.equals(clean, true) || it.name.equals("$clean (Extractor)", true) || (sourceUrl.isNotBlank() && it.sourceUrl.equals(sourceUrl, true)) } + p)
                return listOf(p)
            }
            throw IllegalStateException(errs.firstOrNull() ?: "Plugin registered 0 providers")
        }
        fileApisCache[tempFile.absolutePath] = apis
        val created = mutableListOf<InstalledPlugin>(); var cur = rawPlugins()
        apis.forEachIndexed { idx, api ->
            val name = when { api.name.isNotBlank() && !api.name.equals("Custom", true) -> api.name; m.name.isNotBlank() -> m.name; else -> api.javaClass.simpleName }
            val ex = cur.find { it.name.equals(name, true) }; val id = ex?.id ?: UUID.randomUUID().toString()
            val p = InstalledPlugin(id, name, api.mainUrl, m.className.ifBlank { api.javaClass.name }, tempFile.absolutePath, m.version, ex?.enabled ?: true, idx, api.javaClass.name, sourceUrl, isUtility = false)
            cur = cur.filterNot { it.name.equals(name, true) } + p; loadedApiCache[id] = api; created.add(p)
        }
        savePlugins(cur)
        if (prefs.getString(KEY_SELECTED_PROVIDER, null).isNullOrBlank() && created.isNotEmpty()) setSelectedProviderName(created.first().name)
        return created
    }

    companion object {
        private const val KEY_PLUGINS = "installed_plugins_json"
        private const val KEY_REPOS = "saved_repos_json_v1"
        private const val KEY_SELECTED_PROVIDER = "selected_provider_name"
        @Volatile private var INSTANCE: PluginManager? = null
        fun getInstance(context: Context): PluginManager = INSTANCE ?: synchronized(this) { INSTANCE ?: PluginManager(context).also { INSTANCE = it } }
    }
}

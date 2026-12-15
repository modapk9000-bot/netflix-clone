package com.netflixclone.plugins

import android.content.Context
import android.net.Uri
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.lagradost.cloudstream3.AcraApplication
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.plugins.Plugin
import dalvik.system.DexClassLoader
import dalvik.system.DexFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.lang.reflect.Modifier
import java.util.UUID
import java.util.zip.ZipFile

data class InstalledPlugin(
    val id: String, val name: String, val mainUrl: String, val className: String, val filePath: String,
    val version: Int = 1, val enabled: Boolean = true, val apiIndex: Int = 0, val apiClassName: String? = null
)

data class RepoPluginItem(val name: String, val description: String, val url: String, val version: Int = 1, val status: Int = 1)
data class SavedRepo(val name: String, val url: String, val description: String = "")

class PluginManager private constructor(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("nightflix_plugins", Context.MODE_PRIVATE)
    private val gson = Gson()
    private val loadedApiCache = mutableMapOf<String, MainAPI>()
    private val fileApisCache = mutableMapOf<String, List<MainAPI>>()

    init {
        AcraApplication.context = appContext
        CloudStreamNetwork.init(appContext)
    }

    private val pluginsDir: File get() = File(appContext.filesDir, "plugins").apply { if (!exists()) mkdirs() }
    private val optDexDir: File get() = File(appContext.codeCacheDir, "plugin_dex").apply { if (!exists()) mkdirs() }

    fun getSelectedProviderName(): String? {
        val saved = prefs.getString(KEY_SELECTED_PROVIDER, null) ?: return null
        val active = getInstalledPlugins().filter { it.enabled }.map { it.name }
        return if (active.any { it.equals(saved, true) }) saved else active.firstOrNull()
    }

    fun setSelectedProviderName(name: String?) {
        if (name.isNullOrBlank()) prefs.edit().remove(KEY_SELECTED_PROVIDER).apply()
        else prefs.edit().putString(KEY_SELECTED_PROVIDER, name).apply()
    }

    fun getSavedRepos(): List<SavedRepo> {
        val raw = prefs.getString(KEY_REPOS, null) ?: return emptyList()
        return runCatching { gson.fromJson<List<SavedRepo>>(raw, object : TypeToken<List<SavedRepo>>() {}.type) ?: emptyList() }.getOrDefault(emptyList())
    }

    fun saveRepo(repo: SavedRepo) {
        val list = getSavedRepos().filterNot { it.url.equals(repo.url, true) } + repo
        prefs.edit().putString(KEY_REPOS, gson.toJson(list)).apply()
    }

    fun removeRepo(url: String) {
        prefs.edit().putString(KEY_REPOS, gson.toJson(getSavedRepos().filterNot { it.url.equals(url, true) })).apply()
    }

    private fun getInstalledPluginsRaw(): List<InstalledPlugin> {
        val raw = prefs.getString(KEY_PLUGINS, null) ?: return emptyList()
        return runCatching { gson.fromJson<List<InstalledPlugin>>(raw, object : TypeToken<List<InstalledPlugin>>() {}.type) ?: emptyList() }.getOrDefault(emptyList())
    }

    private fun ensureMultiProviderRescanOnce() {
        if (prefs.getBoolean(KEY_RESCAN_V2, false)) return
        prefs.edit().putBoolean(KEY_RESCAN_V2, true).apply()
        getInstalledPluginsRaw().map { it.filePath }.distinct().forEach { path ->
            val f = File(path); if (f.exists()) runCatching { registerCs3File(f) }
        }
    }

    fun getInstalledPlugins(): List<InstalledPlugin> { ensureMultiProviderRescanOnce(); return getInstalledPluginsRaw().sortedBy { it.name.lowercase() } }
    private fun savePlugins(list: List<InstalledPlugin>) { prefs.edit().putString(KEY_PLUGINS, gson.toJson(list)).apply() }

    fun setPluginEnabled(id: String, enabled: Boolean) {
        savePlugins(getInstalledPluginsRaw().map { if (it.id == id) it.copy(enabled = enabled) else it })
        if (!enabled) loadedApiCache.remove(id)
    }

    fun removePlugin(id: String) {
        val cur = getInstalledPluginsRaw(); val t = cur.find { it.id == id }
        if (t != null) {
            if (cur.none { it.id != id && it.filePath == t.filePath }) { fileApisCache.remove(t.filePath); runCatching { File(t.filePath).delete() } }
            loadedApiCache.remove(id)
        }
        savePlugins(cur.filterNot { it.id == id })
    }

    fun getActiveApis(): List<MainAPI> {
        val result = mutableListOf<MainAPI>()
        for (p in getInstalledPlugins().filter { it.enabled }) {
            val cached = loadedApiCache[p.id]
            if (cached != null) {
                result.add(cached)
                continue
            }
            val file = File(p.filePath); if (!file.exists()) continue
            val apis = fileApisCache.getOrPut(p.filePath) { loadAllApisFromFile(file, p.className).first }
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
                ?: return@withContext Result.failure(IllegalStateException("Cannot open selected file"))
            Result.success(registerCs3File(f))
        } catch (e: Throwable) { Result.failure(e) }
    }

    suspend fun installSinglePluginFromUrl(cs3Url: String): Result<List<InstalledPlugin>> = withContext(Dispatchers.IO) {
        try { Result.success(downloadAndRegisterCs3(cs3Url.trim())) } catch (e: Throwable) { Result.failure(e) }
    }

    suspend fun fetchRepoPlugins(rawInput: String): Result<List<RepoPluginItem>> = withContext(Dispatchers.IO) {
        try {
            val resolved = CloudStreamNetwork.resolveRepoInput(appContext, rawInput)
                ?: throw IllegalStateException("Invalid repository URL or shortcode")
            if (resolved.endsWith(".cs3", true)) {
                val n = resolved.substringAfterLast('/').substringBeforeLast('.')
                return@withContext Result.success(listOf(RepoPluginItem(n.ifBlank { "Plugin" }, resolved, resolved)))
            }
            val body = CloudStreamNetwork.fetchTextWithFallback(appContext, resolved)
            if (body.trim().startsWith("{")) {
                runCatching {
                    val o = JSONObject(body.trim())
                    val rName = o.optString("name").ifBlank { resolved.substringAfterLast('/').substringBeforeLast('.') }
                    if (o.has("pluginLists") || o.has("plugins")) saveRepo(SavedRepo(rName, resolved, o.optString("description", "")))
                }
            }
            val items = CloudStreamNetwork.extractRepoItems(appContext, body)
            if (items.isEmpty()) throw IllegalStateException("No .cs3 plugins found in this repository")
            Result.success(items)
        } catch (e: Throwable) { Result.failure(e) }
    }

    private fun downloadAndRegisterCs3(cs3Url: String): List<InstalledPlugin> {
        val f = File(pluginsDir, "dl_${UUID.randomUUID()}.cs3")
        val primary = CloudStreamNetwork.convertRawGitUrl(cs3Url)
        val ok = runCatching { downloadToFile(primary, f) }.isSuccess || (primary != cs3Url && runCatching { downloadToFile(cs3Url, f) }.isSuccess)
        if (!ok) { runCatching { f.delete() }; throw IllegalStateException("Download failed") }
        return try { registerCs3File(f) } catch (t: Throwable) { runCatching { f.delete() }; throw t }
    }

    private fun downloadToFile(url: String, out: File) {
        CloudStreamNetwork.getClient(appContext).newCall(Request.Builder().url(url).build()).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
            resp.body?.byteStream()?.use { i -> FileOutputStream(out).use { i.copyTo(it) } } ?: throw IllegalStateException("Empty file")
        }
    }

    private fun registerCs3File(tempFile: File): List<InstalledPlugin> {
        var mName = ""; var mCls = ""; var mVer = 1
        runCatching {
            ZipFile(tempFile).use { zip ->
                zip.getEntry("manifest.json")?.let { e ->
                    val j = JSONObject(zip.getInputStream(e).bufferedReader().use { it.readText() })
                    mName = j.optString("name", ""); mCls = j.optString("pluginClassName", ""); mVer = j.optInt("version", 1)
                }
            }
        }
        val (apis, errs) = loadAllApisFromFile(tempFile, mCls)
        if (errs.isNotEmpty()) PluginRepository.lastPluginError = errs.take(4).joinToString("\n")
        if (apis.isEmpty()) {
            if (mCls.isNotBlank()) {
                val p = InstalledPlugin(UUID.randomUUID().toString(), "${mName.ifBlank { mCls.substringAfterLast('.') }} (Extractor)", "", mCls, tempFile.absolutePath, mVer, true, 0, null)
                savePlugins(getInstalledPluginsRaw().filterNot { it.name.equals(p.name, true) } + p)
                return listOf(p)
            }
            throw IllegalStateException(errs.firstOrNull() ?: "Plugin registered 0 providers")
        }
        fileApisCache[tempFile.absolutePath] = apis
        val created = mutableListOf<InstalledPlugin>(); var cur = getInstalledPluginsRaw()
        apis.forEachIndexed { idx, api ->
            val name = when { api.name.isNotBlank() && !api.name.equals("Custom", true) -> api.name; mName.isNotBlank() -> mName; else -> api.javaClass.simpleName }
            val ex = cur.find { it.name.equals(name, true) }; val id = ex?.id ?: UUID.randomUUID().toString()
            val p = InstalledPlugin(id, name, api.mainUrl, mCls.ifBlank { api.javaClass.name }, tempFile.absolutePath, mVer, ex?.enabled ?: true, idx, api.javaClass.name)
            cur = cur.filterNot { it.name.equals(name, true) } + p; loadedApiCache[id] = api; created.add(p)
        }
        savePlugins(cur)
        if (prefs.getString(KEY_SELECTED_PROVIDER, null).isNullOrBlank() && created.isNotEmpty()) setSelectedProviderName(created.first().name)
        return created
    }

    private fun loadAllApisFromFile(file: File, primaryClassName: String): Pair<List<MainAPI>, List<String>> {
        file.setReadOnly()
        val loader = DexClassLoader(file.absolutePath, optDexDir.absolutePath, null, appContext.classLoader)
        val collected = mutableListOf<MainAPI>(); val errors = mutableListOf<String>(); val loaded = mutableSetOf<String>()

        fun addUnique(api: MainAPI) { if (collected.none { it.javaClass.name == api.javaClass.name && it.name.equals(api.name, true) }) collected.add(api) }
        fun runPlugin(cls: Class<*>) {
            if (!loaded.add(cls.name)) return
            val ctor = cls.declaredConstructors.firstOrNull { it.parameterTypes.isEmpty() } ?: return
            ctor.isAccessible = true; val before = snapshotHolder().size
            when (val inst = ctor.newInstance()) {
                is Plugin -> {
                    inst.filename = file.absolutePath; inst.load(appContext)
                    if (inst.registeredMainApis.isEmpty()) runCatching { inst.javaClass.getMethod("load").invoke(inst) }
                    inst.registeredMainApis.forEach(::addUnique)
                    snapshotHolder().drop(before).forEach(::addUnique)
                }
                is MainAPI -> addUnique(inst)
            }
        }

        if (primaryClassName.isNotBlank()) runCatching { runPlugin(loader.loadClass(primaryClassName)) }.onFailure { t -> val r = t.cause ?: t; errors.add("${primaryClassName.substringAfterLast('.')}: ${r.message}") }
        @Suppress("DEPRECATION")
        val entries = runCatching { DexFile(file).let { d -> d.entries().toList().also { d.close() } } }.getOrDefault(emptyList())
        val extra = mutableListOf<Class<*>>()
        for (n in entries) {
            if (n.startsWith("com.lagradost.") || n.startsWith("kotlin.") || n.startsWith("kotlinx.") || n.startsWith("android.") || n.startsWith("androidx.") || n.contains("\$Companion") || n.contains("\$WhenMappings") || Regex("\\$\\d+").containsMatchIn(n)) continue
            runCatching {
                val c = loader.loadClass(n)
                if (!c.isInterface && !Modifier.isAbstract(c.modifiers) && !c.isSynthetic && !c.isAnonymousClass && (c.enclosingClass == null || Modifier.isStatic(c.modifiers))) {
                    when {
                        Plugin::class.java.isAssignableFrom(c) && c != Plugin::class.java -> runCatching { runPlugin(c) }.onFailure { errors.add("${c.simpleName}: ${(it.cause ?: it).message}") }
                        MainAPI::class.java.isAssignableFrom(c) && c != MainAPI::class.java -> extra.add(c)
                    }
                }
            }
        }
        val reg = collected.map { it.javaClass.name }.toSet()
        for (c in extra) {
            if (c.name in reg) continue
            val ctor = c.declaredConstructors.firstOrNull { it.parameterTypes.isEmpty() } ?: continue
            runCatching {
                ctor.isAccessible = true; val api = ctor.newInstance() as? MainAPI ?: return@runCatching
                if (api.name.isNotBlank() && !api.name.equals("Custom", true) && (api.mainUrl.isNotBlank() || api.hasMainPage)) addUnique(api)
            }
        }
        return collected to errors
    }

    private fun snapshotHolder(): List<MainAPI> = runCatching {
        val c = Class.forName("com.lagradost.cloudstream3.APIHolder")
        (c.getMethod("getAllProviders").invoke(c.getField("INSTANCE").get(null)) as? List<*>)?.filterIsInstance<MainAPI>().orEmpty()
    }.getOrDefault(emptyList())

    companion object {
        private const val KEY_PLUGINS = "installed_plugins_json"
        private const val KEY_REPOS = "saved_repos_json_v1"
        private const val KEY_SELECTED_PROVIDER = "selected_provider_name"
        private const val KEY_RESCAN_V2 = "multi_provider_rescan_v2"
        @Volatile private var INSTANCE: PluginManager? = null
        fun getInstance(context: Context): PluginManager = INSTANCE ?: synchronized(this) { INSTANCE ?: PluginManager(context).also { INSTANCE = it } }
    }
}

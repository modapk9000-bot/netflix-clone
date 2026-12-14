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
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.lang.reflect.Modifier
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.zip.ZipFile

data class InstalledPlugin(
    val id: String,
    val name: String,
    val mainUrl: String,
    val className: String,
    val filePath: String,
    val version: Int = 1,
    val enabled: Boolean = true,
    val apiIndex: Int = 0,
    val apiClassName: String? = null
)

data class RepoPluginItem(
    val name: String,
    val description: String,
    val url: String,
    val version: Int = 1,
    val status: Int = 1
)

class PluginManager private constructor(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("nightflix_plugins", Context.MODE_PRIVATE)
    private val gson = Gson()
    private val loadedApiCache = mutableMapOf<String, MainAPI>()
    private val fileApisCache = mutableMapOf<String, List<MainAPI>>()

    init {
        AcraApplication.context = appContext
    }

    private val pluginsDir: File
        get() = File(appContext.filesDir, "plugins").apply { if (!exists()) mkdirs() }

    private val optDexDir: File
        get() = File(appContext.codeCacheDir, "plugin_dex").apply { if (!exists()) mkdirs() }

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    fun getSelectedProviderName(): String? {
        val saved = prefs.getString(KEY_SELECTED_PROVIDER, null) ?: return null
        val activeNames = getInstalledPlugins().filter { it.enabled }.map { it.name }
        return if (activeNames.any { it.equals(saved, ignoreCase = true) }) saved else activeNames.firstOrNull()
    }

    fun setSelectedProviderName(name: String?) {
        if (name.isNullOrBlank()) prefs.edit().remove(KEY_SELECTED_PROVIDER).apply()
        else prefs.edit().putString(KEY_SELECTED_PROVIDER, name).apply()
    }

    private fun getInstalledPluginsRaw(): List<InstalledPlugin> {
        val raw = prefs.getString(KEY_PLUGINS, null) ?: return emptyList()
        return try {
            val type = object : TypeToken<List<InstalledPlugin>>() {}.type
            gson.fromJson<List<InstalledPlugin>>(raw, type) ?: emptyList()
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun ensureMultiProviderRescanOnce() {
        if (prefs.getBoolean(KEY_RESCAN_V2, false)) return
        prefs.edit().putBoolean(KEY_RESCAN_V2, true).apply()
        val files = getInstalledPluginsRaw().map { it.filePath }.distinct()
        for (path in files) {
            val file = File(path)
            if (file.exists()) {
                try {
                    registerCs3File(file)
                } catch (_: Throwable) {
                }
            }
        }
    }

    fun getInstalledPlugins(): List<InstalledPlugin> {
        ensureMultiProviderRescanOnce()
        return getInstalledPluginsRaw().sortedBy { it.name.lowercase() }
    }

    private fun savePlugins(list: List<InstalledPlugin>) {
        prefs.edit().putString(KEY_PLUGINS, gson.toJson(list)).apply()
    }

    fun setPluginEnabled(id: String, enabled: Boolean) {
        val updated = getInstalledPluginsRaw().map { if (it.id == id) it.copy(enabled = enabled) else it }
        savePlugins(updated)
        if (!enabled) loadedApiCache.remove(id)
    }

    fun removePlugin(id: String) {
        val current = getInstalledPluginsRaw()
        val target = current.find { it.id == id }
        if (target != null) {
            val stillUsed = current.any { it.id != id && it.filePath == target.filePath }
            if (!stillUsed) {
                fileApisCache.remove(target.filePath)
                try { File(target.filePath).delete() } catch (_: Throwable) {}
            }
            loadedApiCache.remove(id)
        }
        savePlugins(current.filterNot { it.id == id })
    }

    fun getActiveApis(): List<MainAPI> {
        val activePlugins = getInstalledPlugins().filter { it.enabled }
        val result = mutableListOf<MainAPI>()
        for (plugin in activePlugins) {
            val cached = loadedApiCache[plugin.id]
            if (cached != null) {
                result.add(cached)
                continue
            }
            val file = File(plugin.filePath)
            if (!file.exists()) continue
            val fileApis = fileApisCache.getOrPut(plugin.filePath) {
                loadAllApisFromFile(file, plugin.className).first
            }
            val matched = fileApis.find { !plugin.apiClassName.isNullOrBlank() && it.javaClass.name == plugin.apiClassName }
                ?: fileApis.find { it.name.equals(plugin.name, ignoreCase = true) }
                ?: fileApis.getOrNull(plugin.apiIndex)
            if (matched != null) {
                loadedApiCache[plugin.id] = matched
                result.add(matched)
            }
        }
        return result
    }

    suspend fun installFromUri(uri: Uri): Result<List<InstalledPlugin>> = withContext(Dispatchers.IO) {
        try {
            val tempFile = File(pluginsDir, "import_${UUID.randomUUID()}.cs3")
            appContext.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tempFile).use { output -> input.copyTo(output) }
            } ?: return@withContext Result.failure(IllegalStateException("Cannot open selected file"))
            Result.success(registerCs3File(tempFile))
        } catch (e: Throwable) {
            Result.failure(e)
        }
    }

    suspend fun installSinglePluginFromUrl(cs3Url: String): Result<List<InstalledPlugin>> =
        withContext(Dispatchers.IO) {
            try {
                Result.success(downloadAndRegisterCs3(cs3Url.trim()))
            } catch (e: Throwable) {
                Result.failure(e)
            }
        }

    suspend fun fetchRepoPlugins(rawUrl: String): Result<List<RepoPluginItem>> =
        withContext(Dispatchers.IO) {
            try {
                val cleanUrl = rawUrl.trim()
                if (cleanUrl.endsWith(".cs3", ignoreCase = true)) {
                    val fileName = cleanUrl.substringAfterLast('/').substringBeforeLast('.')
                    return@withContext Result.success(
                        listOf(RepoPluginItem(fileName.ifBlank { "Plugin" }, cleanUrl, cleanUrl))
                    )
                }
                val bodyText = httpClient.newCall(Request.Builder().url(cleanUrl).build()).execute().use { resp ->
                    if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
                    resp.body?.string().orEmpty()
                }
                val items = extractRepoItemsFromJson(bodyText)
                if (items.isEmpty()) throw IllegalStateException("No .cs3 plugins found at this URL")
                Result.success(items)
            } catch (e: Throwable) {
                Result.failure(e)
            }
        }

    private fun extractRepoItemsFromJson(jsonText: String): List<RepoPluginItem> {
        val items = mutableListOf<RepoPluginItem>()
        val trimmed = jsonText.trim()
        if (trimmed.startsWith("[")) {
            val arr = JSONArray(trimmed)
            for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { parsePluginObject(it)?.let(items::add) }
        } else if (trimmed.startsWith("{")) {
            val root = JSONObject(trimmed)
            root.optJSONArray("pluginLists")?.let { pluginLists ->
                for (i in 0 until pluginLists.length()) {
                    val listUrl = pluginLists.optString(i)
                    if (listUrl.endsWith(".cs3", ignoreCase = true)) {
                        val name = listUrl.substringAfterLast('/').substringBeforeLast('.')
                        items.add(RepoPluginItem(name, listUrl, listUrl))
                    } else if (listUrl.startsWith("http")) {
                        try {
                            val subText = httpClient.newCall(Request.Builder().url(listUrl).build())
                                .execute().use { it.body?.string().orEmpty() }
                            items.addAll(extractRepoItemsFromJson(subText))
                        } catch (_: Throwable) {}
                    }
                }
            }
            root.optJSONArray("plugins")?.let { arr ->
                for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { parsePluginObject(it)?.let(items::add) }
            }
        }
        return items.distinctBy { it.url }
    }

    private fun parsePluginObject(obj: JSONObject): RepoPluginItem? {
        val url = obj.optString("url")
        if (!url.endsWith(".cs3", ignoreCase = true)) return null
        val fallbackName = url.substringAfterLast('/').substringBeforeLast('.')
        val name = obj.optString("name").ifBlank { obj.optString("internalName").ifBlank { fallbackName } }
        return RepoPluginItem(name, obj.optString("description", ""), url, obj.optInt("version", 1), obj.optInt("status", 1))
    }

    private fun downloadAndRegisterCs3(cs3Url: String): List<InstalledPlugin> {
        val tempFile = File(pluginsDir, "dl_${UUID.randomUUID()}.cs3")
        httpClient.newCall(Request.Builder().url(cs3Url).build()).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("Download failed: HTTP ${resp.code}")
            resp.body?.byteStream()?.use { input ->
                FileOutputStream(tempFile).use { output -> input.copyTo(output) }
            } ?: throw IllegalStateException("Empty plugin file")
        }
        return try {
            registerCs3File(tempFile)
        } catch (t: Throwable) {
            try { tempFile.delete() } catch (_: Throwable) {}
            throw t
        }
    }

    private fun registerCs3File(tempFile: File): List<InstalledPlugin> {
        var manifestName = ""
        var manifestClass = ""
        var manifestVersion = 1
        try {
            ZipFile(tempFile).use { zip ->
                zip.getEntry("manifest.json")?.let { entry ->
                    val json = JSONObject(zip.getInputStream(entry).bufferedReader().use { it.readText() })
                    manifestName = json.optString("name", "")
                    manifestClass = json.optString("pluginClassName", "")
                    manifestVersion = json.optInt("version", 1)
                }
            }
        } catch (_: Throwable) {}

        val (apiInstances, loadErrors) = loadAllApisFromFile(tempFile, manifestClass)
        if (loadErrors.isNotEmpty()) {
            PluginRepository.lastPluginError = "Some providers failed in ${manifestName.ifBlank { tempFile.name }}:\n" +
                loadErrors.take(5).joinToString("\n")
        }

        if (apiInstances.isEmpty()) {
            if (manifestClass.isNotBlank()) {
                val id = UUID.randomUUID().toString()
                val plugin = InstalledPlugin(
                    id, "${manifestName.ifBlank { manifestClass.substringAfterLast('.') }} (Extractor)",
                    "", manifestClass, tempFile.absolutePath, manifestVersion, true, 0, null
                )
                savePlugins(getInstalledPluginsRaw().filterNot { it.name.equals(plugin.name, true) } + plugin)
                return listOf(plugin)
            }
            throw IllegalStateException(loadErrors.firstOrNull() ?: "Plugin registered 0 providers")
        }

        fileApisCache[tempFile.absolutePath] = apiInstances
        val createdPlugins = mutableListOf<InstalledPlugin>()
        var currentList = getInstalledPluginsRaw()

        apiInstances.forEachIndexed { index, api ->
            val finalName = when {
                api.name.isNotBlank() && !api.name.equals("Custom", true) -> api.name
                manifestName.isNotBlank() -> manifestName
                else -> api.javaClass.simpleName
            }
            val existing = currentList.find { it.name.equals(finalName, true) }
            val id = existing?.id ?: UUID.randomUUID().toString()
            val plugin = InstalledPlugin(
                id = id,
                name = finalName,
                mainUrl = api.mainUrl,
                className = manifestClass.ifBlank { api.javaClass.name },
                filePath = tempFile.absolutePath,
                version = manifestVersion,
                enabled = existing?.enabled ?: true,
                apiIndex = index,
                apiClassName = api.javaClass.name
            )
            currentList = currentList.filterNot { it.name.equals(finalName, true) } + plugin
            loadedApiCache[id] = api
            createdPlugins.add(plugin)
        }

        savePlugins(currentList)
        if (prefs.getString(KEY_SELECTED_PROVIDER, null).isNullOrBlank() && createdPlugins.isNotEmpty()) {
            setSelectedProviderName(createdPlugins.first().name)
        }
        return createdPlugins
    }

    private fun loadAllApisFromFile(file: File, primaryClassName: String): Pair<List<MainAPI>, List<String>> {
        file.setReadOnly()
        val loader = DexClassLoader(file.absolutePath, optDexDir.absolutePath, null, appContext.classLoader)
        val collected = mutableListOf<MainAPI>()
        val errors = mutableListOf<String>()
        val loadedPlugins = mutableSetOf<String>()

        fun addUnique(api: MainAPI) {
            if (collected.none { it.javaClass.name == api.javaClass.name && it.name.equals(api.name, true) }) {
                collected.add(api)
            }
        }

        fun runPluginClass(cls: Class<*>) {
            if (!loadedPlugins.add(cls.name)) return
            val ctor = cls.declaredConstructors.firstOrNull { it.parameterTypes.isEmpty() } ?: return
            ctor.isAccessible = true
            val beforeHolderCount = snapshotApiHolderProviders().size
            when (val instance = ctor.newInstance()) {
                is Plugin -> {
                    instance.filename = file.absolutePath
                    instance.load(appContext)
                    if (instance.registeredMainApis.isEmpty()) tryInvokeNoArgLoad(instance)
                    instance.registeredMainApis.forEach(::addUnique)
                    snapshotApiHolderProviders().drop(beforeHolderCount).forEach(::addUnique)
                }
                is MainAPI -> addUnique(instance)
            }
        }

        if (primaryClassName.isNotBlank()) {
            try {
                runPluginClass(loader.loadClass(primaryClassName))
            } catch (t: Throwable) {
                val root = t.cause ?: t
                errors.add("${primaryClassName.substringAfterLast('.')}: ${root.javaClass.simpleName}: ${root.message}")
            }
        }

        @Suppress("DEPRECATION")
        val dexEntries = try {
            val dex = DexFile(file)
            dex.entries().toList().also { dex.close() }
        } catch (_: Throwable) {
            emptyList()
        }

        val extraApiClasses = mutableListOf<Class<*>>()
        for (clsName in dexEntries) {
            if (clsName.startsWith("com.lagradost.") || clsName.startsWith("kotlin.") ||
                clsName.startsWith("kotlinx.") || clsName.startsWith("android.") ||
                clsName.startsWith("androidx.") || clsName.contains("\$Companion") ||
                clsName.contains("\$WhenMappings") || Regex("\\$\\d+").containsMatchIn(clsName)
            ) continue
            try {
                val cls = loader.loadClass(clsName)
                if (cls.isInterface || Modifier.isAbstract(cls.modifiers) || cls.isSynthetic || cls.isAnonymousClass) continue
                if (cls.enclosingClass != null && !Modifier.isStatic(cls.modifiers)) continue
                when {
                    Plugin::class.java.isAssignableFrom(cls) && cls != Plugin::class.java -> {
                        try { runPluginClass(cls) } catch (t: Throwable) {
                            val root = t.cause ?: t
                            errors.add("${cls.simpleName}: ${root.javaClass.simpleName}: ${root.message}")
                        }
                    }
                    MainAPI::class.java.isAssignableFrom(cls) && cls != MainAPI::class.java -> extraApiClasses.add(cls)
                }
            } catch (t: Throwable) {
                val root = t.cause ?: t
                if (t is LinkageError || root is LinkageError) {
                    errors.add("${clsName.substringAfterLast('.')}: ${root.javaClass.simpleName}: ${root.message}")
                }
            }
        }

        val registeredClasses = collected.map { it.javaClass.name }.toSet()
        for (cls in extraApiClasses) {
            if (cls.name in registeredClasses) continue
            val ctor = cls.declaredConstructors.firstOrNull { it.parameterTypes.isEmpty() } ?: continue
            try {
                ctor.isAccessible = true
                val api = ctor.newInstance() as? MainAPI ?: continue
                if (api.name.isNotBlank() && !api.name.equals("Custom", true) && (api.mainUrl.isNotBlank() || api.hasMainPage)) {
                    addUnique(api)
                }
            } catch (t: Throwable) {
                val root = t.cause ?: t
                errors.add("${cls.simpleName}: ${root.javaClass.simpleName}: ${root.message}")
            }
        }
        return collected to errors
    }

    private fun tryInvokeNoArgLoad(plugin: Plugin) {
        try { plugin.javaClass.getMethod("load").invoke(plugin) } catch (_: Throwable) {}
    }

    private fun snapshotApiHolderProviders(): List<MainAPI> {
        return try {
            val holderCls = Class.forName("com.lagradost.cloudstream3.APIHolder")
            val instance = holderCls.getField("INSTANCE").get(null)
            (holderCls.getMethod("getAllProviders").invoke(instance) as? List<*>)
                ?.filterIsInstance<MainAPI>().orEmpty()
        } catch (_: Throwable) {
            emptyList()
        }
    }

    companion object {
        private const val KEY_PLUGINS = "installed_plugins_json"
        private const val KEY_SELECTED_PROVIDER = "selected_provider_name"
        private const val KEY_RESCAN_V2 = "multi_provider_rescan_v2"

        @Volatile private var INSTANCE: PluginManager? = null

        fun getInstance(context: Context): PluginManager =
            INSTANCE ?: synchronized(this) { INSTANCE ?: PluginManager(context).also { INSTANCE = it } }
    }
}

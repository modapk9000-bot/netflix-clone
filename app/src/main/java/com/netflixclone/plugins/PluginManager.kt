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
    val apiIndex: Int = 0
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
        return if (activeNames.any { it.equals(saved, ignoreCase = true) }) {
            saved
        } else {
            activeNames.firstOrNull()
        }
    }

    fun setSelectedProviderName(name: String?) {
        if (name.isNullOrBlank()) {
            prefs.edit().remove(KEY_SELECTED_PROVIDER).apply()
        } else {
            prefs.edit().putString(KEY_SELECTED_PROVIDER, name).apply()
        }
    }

    fun getInstalledPlugins(): List<InstalledPlugin> {
        val raw = prefs.getString(KEY_PLUGINS, null) ?: return emptyList()
        return try {
            val type = object : TypeToken<List<InstalledPlugin>>() {}.type
            gson.fromJson<List<InstalledPlugin>>(raw, type) ?: emptyList()
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun savePlugins(list: List<InstalledPlugin>) {
        prefs.edit().putString(KEY_PLUGINS, gson.toJson(list)).apply()
    }

    fun setPluginEnabled(id: String, enabled: Boolean) {
        val updated = getInstalledPlugins().map {
            if (it.id == id) it.copy(enabled = enabled) else it
        }
        savePlugins(updated)
        if (!enabled) {
            loadedApiCache.remove(id)
        }
    }

    fun removePlugin(id: String) {
        val current = getInstalledPlugins()
        val target = current.find { it.id == id }
        if (target != null) {
            val stillUsed = current.any { it.id != id && it.filePath == target.filePath }
            if (!stillUsed) {
                try {
                    File(target.filePath).delete()
                } catch (_: Throwable) {
                }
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
            val instance = instantiateApi(plugin)
            if (instance != null) {
                loadedApiCache[plugin.id] = instance
                result.add(instance)
            }
        }
        return result
    }

    suspend fun installFromUri(uri: Uri): Result<List<InstalledPlugin>> = withContext(Dispatchers.IO) {
        try {
            val tempFile = File(pluginsDir, "import_${UUID.randomUUID()}.cs3")
            appContext.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tempFile).use { output ->
                    input.copyTo(output)
                }
            } ?: return@withContext Result.failure(IllegalStateException("Cannot open selected file"))

            val installed = registerCs3File(tempFile)
            Result.success(installed)
        } catch (e: Throwable) {
            Result.failure(e)
        }
    }

    suspend fun installSinglePluginFromUrl(cs3Url: String): Result<List<InstalledPlugin>> =
        withContext(Dispatchers.IO) {
            try {
                val installed = downloadAndRegisterCs3(cs3Url.trim())
                Result.success(installed)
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
                        listOf(
                            RepoPluginItem(
                                name = fileName.ifBlank { "Plugin" },
                                description = cleanUrl,
                                url = cleanUrl
                            )
                        )
                    )
                }

                val request = Request.Builder().url(cleanUrl).build()
                val bodyText = httpClient.newCall(request).execute().use { resp ->
                    if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
                    resp.body?.string().orEmpty()
                }

                val items = extractRepoItemsFromJson(bodyText)
                if (items.isEmpty()) {
                    throw IllegalStateException("No .cs3 plugins found at this URL")
                }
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
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                parsePluginObject(obj)?.let { items.add(it) }
            }
        } else if (trimmed.startsWith("{")) {
            val root = JSONObject(trimmed)
            val pluginLists = root.optJSONArray("pluginLists")
            if (pluginLists != null) {
                for (i in 0 until pluginLists.length()) {
                    val listUrl = pluginLists.optString(i)
                    if (listUrl.endsWith(".cs3", ignoreCase = true)) {
                        val name = listUrl.substringAfterLast('/').substringBeforeLast('.')
                        items.add(RepoPluginItem(name = name, description = listUrl, url = listUrl))
                    } else if (listUrl.startsWith("http")) {
                        try {
                            val subReq = Request.Builder().url(listUrl).build()
                            val subText = httpClient.newCall(subReq).execute().use { it.body?.string().orEmpty() }
                            items.addAll(extractRepoItemsFromJson(subText))
                        } catch (_: Throwable) {
                        }
                    }
                }
            }
            val pluginsArr = root.optJSONArray("plugins")
            if (pluginsArr != null) {
                for (i in 0 until pluginsArr.length()) {
                    val obj = pluginsArr.optJSONObject(i) ?: continue
                    parsePluginObject(obj)?.let { items.add(it) }
                }
            }
        }
        return items.distinctBy { it.url }
    }

    private fun parsePluginObject(obj: JSONObject): RepoPluginItem? {
        val url = obj.optString("url")
        if (!url.endsWith(".cs3", ignoreCase = true)) return null
        val fallbackName = url.substringAfterLast('/').substringBeforeLast('.')
        val name = obj.optString("name").ifBlank {
            obj.optString("internalName").ifBlank { fallbackName }
        }
        val desc = obj.optString("description", "")
        val version = obj.optInt("version", 1)
        val status = obj.optInt("status", 1)
        return RepoPluginItem(
            name = name,
            description = desc,
            url = url,
            version = version,
            status = status
        )
    }

    private fun downloadAndRegisterCs3(cs3Url: String): List<InstalledPlugin> {
        val req = Request.Builder().url(cs3Url).build()
        val tempFile = File(pluginsDir, "dl_${UUID.randomUUID()}.cs3")
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("Download failed: HTTP ${resp.code}")
            resp.body?.byteStream()?.use { input ->
                FileOutputStream(tempFile).use { output ->
                    input.copyTo(output)
                }
            } ?: throw IllegalStateException("Empty plugin file")
        }
        return try {
            registerCs3File(tempFile)
        } catch (t: Throwable) {
            try {
                tempFile.delete()
            } catch (_: Throwable) {
            }
            throw t
        }
    }

    private fun registerCs3File(tempFile: File): List<InstalledPlugin> {
        var manifestName = ""
        var manifestClass = ""
        var manifestVersion = 1

        try {
            ZipFile(tempFile).use { zip ->
                val manifestEntry = zip.getEntry("manifest.json")
                if (manifestEntry != null) {
                    val jsonStr = zip.getInputStream(manifestEntry).bufferedReader().use { it.readText() }
                    val json = JSONObject(jsonStr)
                    manifestName = json.optString("name", "")
                    manifestClass = json.optString("pluginClassName", "")
                    manifestVersion = json.optInt("version", 1)
                }
            }
        } catch (_: Throwable) {
        }

        tempFile.setReadOnly()

        val classLoader = DexClassLoader(
            tempFile.absolutePath,
            optDexDir.absolutePath,
            null,
            appContext.classLoader
        )

        var resolvedClass = manifestClass
        if (resolvedClass.isBlank()) {
            resolvedClass = findPluginOrApiClassName(tempFile, classLoader)
                ?: throw IllegalStateException("No Plugin or MainAPI class found in .cs3")
        }

        val clazz = classLoader.loadClass(resolvedClass)
        val rawInstance = clazz.getDeclaredConstructor().newInstance()

        val apiInstances: List<MainAPI> = when (rawInstance) {
            is Plugin -> {
                rawInstance.filename = tempFile.absolutePath
                rawInstance.load(appContext)
                rawInstance.registeredMainApis
            }
            is MainAPI -> listOf(rawInstance)
            else -> throw IllegalStateException("Unsupported class: ${clazz.name}")
        }

        if (apiInstances.isEmpty()) {
            if (rawInstance is Plugin) {
                val id = UUID.randomUUID().toString()
                val title = manifestName.ifBlank { clazz.simpleName }
                val plugin = InstalledPlugin(
                    id = id,
                    name = "$title (Extractor)",
                    mainUrl = "",
                    className = resolvedClass,
                    filePath = tempFile.absolutePath,
                    version = manifestVersion,
                    enabled = true,
                    apiIndex = 0
                )
                val existing = getInstalledPlugins().filterNot { it.name.equals(plugin.name, ignoreCase = true) }
                savePlugins(existing + plugin)
                return listOf(plugin)
            }
            throw IllegalStateException("Plugin registered 0 providers")
        }

        val createdPlugins = mutableListOf<InstalledPlugin>()
        var currentList = getInstalledPlugins()

        apiInstances.forEachIndexed { index, api ->
            val finalName = when {
                api.name.isNotBlank() && api.name != "Custom" -> api.name
                manifestName.isNotBlank() -> manifestName
                else -> api.javaClass.simpleName
            }
            val id = UUID.randomUUID().toString()
            val plugin = InstalledPlugin(
                id = id,
                name = finalName,
                mainUrl = api.mainUrl,
                className = resolvedClass,
                filePath = tempFile.absolutePath,
                version = manifestVersion,
                enabled = true,
                apiIndex = index
            )
            currentList = currentList.filterNot { it.name.equals(finalName, ignoreCase = true) } + plugin
            loadedApiCache[id] = api
            createdPlugins.add(plugin)
        }

        savePlugins(currentList)
        if (prefs.getString(KEY_SELECTED_PROVIDER, null).isNullOrBlank() && createdPlugins.isNotEmpty()) {
            setSelectedProviderName(createdPlugins.first().name)
        }
        return createdPlugins
    }

    @Suppress("DEPRECATION")
    private fun findPluginOrApiClassName(dexArchive: File, loader: ClassLoader): String? {
        return try {
            val dexFile = DexFile(dexArchive)
            val entries = dexFile.entries()
            var foundPlugin: String? = null
            var foundApi: String? = null
            while (entries.hasMoreElements()) {
                val clsName = entries.nextElement()
                if (clsName.startsWith("com.lagradost.") || clsName.startsWith("kotlin.")) continue
                try {
                    val cls = loader.loadClass(clsName)
                    if (Plugin::class.java.isAssignableFrom(cls) && cls != Plugin::class.java) {
                        foundPlugin = clsName
                        break
                    }
                    if (MainAPI::class.java.isAssignableFrom(cls) && cls != MainAPI::class.java) {
                        foundApi = clsName
                    }
                } catch (_: Throwable) {
                }
            }
            dexFile.close()
            foundPlugin ?: foundApi
        } catch (_: Throwable) {
            null
        }
    }

    private fun instantiateApi(plugin: InstalledPlugin): MainAPI? {
        return try {
            val file = File(plugin.filePath)
            if (!file.exists()) return null
            file.setReadOnly()
            val loader = DexClassLoader(
                file.absolutePath,
                optDexDir.absolutePath,
                null,
                appContext.classLoader
            )
            val clazz = loader.loadClass(plugin.className)
            when (val rawInstance = clazz.getDeclaredConstructor().newInstance()) {
                is Plugin -> {
                    rawInstance.filename = file.absolutePath
                    rawInstance.load(appContext)
                    rawInstance.registeredMainApis.getOrNull(plugin.apiIndex)
                        ?: rawInstance.registeredMainApis.firstOrNull()
                }
                is MainAPI -> rawInstance
                else -> null
            }
        } catch (_: Throwable) {
            null
        }
    }

    companion object {
        private const val KEY_PLUGINS = "installed_plugins_json"
        private const val KEY_SELECTED_PROVIDER = "selected_provider_name"

        @Volatile
        private var INSTANCE: PluginManager? = null

        fun getInstance(context: Context): PluginManager {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: PluginManager(context).also { INSTANCE = it }
            }
        }
    }
}


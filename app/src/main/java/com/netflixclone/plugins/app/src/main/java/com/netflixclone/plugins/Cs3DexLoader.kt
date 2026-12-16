package com.netflixclone.plugins

import android.content.Context
import android.content.res.AssetManager
import android.content.res.Resources
import com.lagradost.cloudstream3.APIHolder
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.plugins.BasePlugin
import com.lagradost.cloudstream3.plugins.Plugin
import dalvik.system.DexClassLoader
import dalvik.system.DexFile
import org.json.JSONObject
import java.io.File
import java.lang.reflect.Modifier
import java.util.zip.ZipFile

internal data class Cs3Manifest(
    val name: String = "",
    val className: String = "",
    val version: Int = 1,
    val requiresResources: Boolean = false
)

internal object Cs3DexLoader {

    fun readManifest(file: File): Cs3Manifest {
        var m = Cs3Manifest()
        runCatching {
            ZipFile(file).use { zip ->
                zip.getEntry("manifest.json")?.let { e ->
                    val j = JSONObject(zip.getInputStream(e).bufferedReader().use { it.readText() })
                    m = Cs3Manifest(
                        name = j.optString("name", ""),
                        className = j.optString("pluginClassName", ""),
                        version = j.optInt("version", 1),
                        requiresResources = j.optBoolean("requiresResources", false)
                    )
                }
            }
        }
        return m
    }

    @Suppress("DEPRECATION")
    private fun attachResources(appContext: Context, plugin: Plugin, file: File) {
        runCatching {
            val assets = AssetManager::class.java.getDeclaredConstructor().newInstance()
            AssetManager::class.java.getMethod("addAssetPath", String::class.java).invoke(assets, file.absolutePath)
            plugin.resources = Resources(assets, appContext.resources.displayMetrics, appContext.resources.configuration)
        }
    }

    private fun snapshotProviders(): List<MainAPI> =
        APIHolder.allProviders.withLock { APIHolder.allProviders.toList() }

    fun loadAllApisFromFile(
        appContext: Context,
        optDexDir: File,
        file: File,
        primaryClassName: String,
        loadResources: Boolean,
        loadedPlugins: MutableMap<String, BasePlugin>
    ): Pair<List<MainAPI>, List<String>> {
        runCatching { file.setReadOnly() }
        val loader = DexClassLoader(file.absolutePath, optDexDir.absolutePath, null, appContext.classLoader)
        val collected = mutableListOf<MainAPI>()
        val errors = mutableListOf<String>()
        val loaded = mutableSetOf<String>()

        fun addUnique(api: MainAPI) {
            if (collected.none { it.javaClass.name == api.javaClass.name && it.name.equals(api.name, true) }) {
                collected.add(api)
            }
        }

        fun runPlugin(cls: Class<*>) {
            if (!loaded.add(cls.name)) return
            val ctor = cls.declaredConstructors.firstOrNull { it.parameterTypes.isEmpty() } ?: return
            ctor.isAccessible = true
            val before = snapshotProviders().size
            when (val inst = ctor.newInstance()) {
                is Plugin -> {
                    inst.filename = file.absolutePath
                    loadedPlugins[file.absolutePath] = inst
                    if (loadResources) attachResources(appContext, inst, file)
                    inst.load(appContext)
                    snapshotProviders().drop(before).forEach(::addUnique)
                }
                is BasePlugin -> {
                    inst.filename = file.absolutePath
                    loadedPlugins[file.absolutePath] = inst
                    inst.load()
                    snapshotProviders().drop(before).forEach(::addUnique)
                }
                is MainAPI -> addUnique(inst)
            }
        }

        if (primaryClassName.isNotBlank()) {
            runCatching { runPlugin(loader.loadClass(primaryClassName)) }.onFailure { t ->
                val r = t.cause ?: t
                errors.add("${primaryClassName.substringAfterLast('.')}: ${r.javaClass.simpleName}: ${r.message}")
            }
        }

        @Suppress("DEPRECATION")
        val entries = runCatching {
            DexFile(file).let { d -> d.entries().toList().also { d.close() } }
        }.getOrDefault(emptyList())

        val extra = mutableListOf<Class<*>>()
        for (n in entries) {
            if (n.startsWith("com.lagradost.") || n.startsWith("kotlin.") || n.startsWith("kotlinx.") ||
                n.startsWith("android.") || n.startsWith("androidx.") || n.contains("\$Companion") ||
                n.contains("\$WhenMappings") || Regex("\\$\\d+").containsMatchIn(n)
            ) continue
            runCatching {
                val c = loader.loadClass(n)
                if (!c.isInterface && !Modifier.isAbstract(c.modifiers) && !c.isSynthetic &&
                    !c.isAnonymousClass && (c.enclosingClass == null || Modifier.isStatic(c.modifiers))
                ) {
                    when {
                        BasePlugin::class.java.isAssignableFrom(c) && c != BasePlugin::class.java && c != Plugin::class.java ->
                            runCatching { runPlugin(c) }.onFailure { errors.add("${c.simpleName}: ${(it.cause ?: it).message}") }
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
                ctor.isAccessible = true
                val api = ctor.newInstance() as? MainAPI ?: return@runCatching
                if (api.name.isNotBlank() && !api.name.equals("Custom", true) && (api.mainUrl.isNotBlank() || api.hasMainPage)) {
                    addUnique(api)
                }
            }
        }
        return collected to errors
    }
}


package com.netflixclone.plugins

import android.content.Context
import android.graphics.Color as AColor
import android.graphics.Typeface
import android.net.Uri
import android.util.TypedValue
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.SubtitleView
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.netflixclone.screens.TabSignals
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

object SubtitleStyleStore {
    private const val PREFS = "nightflix_subtitle_style"
    private const val K_SIZE = "size_idx"
    private const val K_THEME = "theme_idx"

    val SIZE_NAMES = listOf("Small", "Medium", "Large", "Extra Large")
    val SIZE_SP = floatArrayOf(15f, 19f, 24f, 29f)
    val THEME_NAMES = listOf("Drop Shadow", "Outline", "Dark Box", "Yellow")

    var sizeIdx by mutableStateOf(1); private set
    var themeIdx by mutableStateOf(0); private set
    private var loaded = false

    fun init(ctx: Context) {
        val p = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        sizeIdx = p.getInt(K_SIZE, 1).coerceIn(0, SIZE_NAMES.lastIndex)
        themeIdx = p.getInt(K_THEME, 0).coerceIn(0, THEME_NAMES.lastIndex)
        loaded = true
    }

    fun setSize(ctx: Context, idx: Int) {
        sizeIdx = idx.coerceIn(0, SIZE_NAMES.lastIndex)
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(K_SIZE, sizeIdx).apply()
    }

    fun setTheme(ctx: Context, idx: Int) {
        themeIdx = idx.coerceIn(0, THEME_NAMES.lastIndex)
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(K_THEME, themeIdx).apply()
    }

    fun summary(ctx: Context): String {
        if (!loaded) init(ctx)
        return "${SIZE_NAMES[sizeIdx]}  •  ${THEME_NAMES[themeIdx]}"
    }

    @OptIn(UnstableApi::class)
    fun applyTo(ctx: Context, view: SubtitleView?) {
        val sv = view ?: return
        if (!loaded) init(ctx)
        sv.setApplyEmbeddedStyles(false)
        sv.setApplyEmbeddedFontSizes(false)
        sv.setFixedTextSize(TypedValue.COMPLEX_UNIT_SP, SIZE_SP[sizeIdx])
        sv.setBottomPaddingFraction(0.10f)
        val style = when (themeIdx) {
            1 -> CaptionStyleCompat(AColor.WHITE, AColor.TRANSPARENT, AColor.TRANSPARENT, CaptionStyleCompat.EDGE_TYPE_OUTLINE, AColor.BLACK, Typeface.DEFAULT_BOLD)
            2 -> CaptionStyleCompat(AColor.WHITE, 0xB8000000.toInt(), AColor.TRANSPARENT, CaptionStyleCompat.EDGE_TYPE_NONE, AColor.BLACK, Typeface.DEFAULT_BOLD)
            3 -> CaptionStyleCompat(0xFFFFE047.toInt(), AColor.TRANSPARENT, AColor.TRANSPARENT, CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW, AColor.BLACK, Typeface.DEFAULT_BOLD)
            else -> CaptionStyleCompat(AColor.WHITE, AColor.TRANSPARENT, AColor.TRANSPARENT, CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW, AColor.BLACK, Typeface.DEFAULT_BOLD)
        }
        sv.setStyle(style)
    }
}

object NightflixBackupManager {
    private val gson = Gson()

    suspend fun exportToUri(ctx: Context, uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val app = ctx.applicationContext
            val root = JSONObject().put("app", "Nightflix").put("version", 1).put("createdAt", System.currentTimeMillis())
            root.put("profiles", dumpPrefs(app.getSharedPreferences("netflix_profiles_v4", Context.MODE_PRIVATE)))

            val pm = PluginManager.getInstance(app)
            val repos = pm.getSavedRepos()
            root.put("reposJson", gson.toJson(repos))
            root.put("selectedProvider", pm.getSelectedProviderName().orEmpty())

            root.put("network", dumpPrefs(app.getSharedPreferences("nightflix_network_settings", Context.MODE_PRIVATE)))
            root.put("subtitles", dumpPrefs(app.getSharedPreferences("nightflix_subtitle_style", Context.MODE_PRIVATE)))

            val ids = (listOf("1") + ProfileStore.profiles.map { it.id }).distinct()
            val libs = JSONObject(); val tracks = JSONObject(); val searches = JSONObject(); val notifs = JSONObject()
            ids.forEach { pid ->
                val suf = if (pid.isBlank() || pid == "1") "" else "_$pid"
                libs.put(pid, dumpPrefs(app.getSharedPreferences("nightflix_user_library$suf", Context.MODE_PRIVATE)))
                tracks.put(pid, dumpPrefs(app.getSharedPreferences("nightflix_player_tracks$suf", Context.MODE_PRIVATE)))
                searches.put(pid, dumpPrefs(app.getSharedPreferences("nightflix_search_history$suf", Context.MODE_PRIVATE)))
                notifs.put(pid, dumpPrefs(app.getSharedPreferences("nightflix_notifications$suf", Context.MODE_PRIVATE)))
            }
            root.put("libraries", libs).put("tracks", tracks).put("searches", searches).put("notifications", notifs)

            app.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(root.toString(2).toByteArray(Charsets.UTF_8))
            } ?: throw IllegalStateException("Cannot write backup file")

            "Exported ${ProfileStore.profiles.size} profiles & ${repos.size} repos"
        }
    }

    suspend fun importFromUri(ctx: Context, uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val app = ctx.applicationContext
            val raw = app.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                ?: throw IllegalStateException("Cannot read backup file")
            val root = JSONObject(raw)
            if (root.optString("app") != "Nightflix") throw IllegalStateException("Not a valid Nightflix backup")

            root.optJSONObject("profiles")?.let { restorePrefs(app.getSharedPreferences("netflix_profiles_v4", Context.MODE_PRIVATE), it) }
            root.optJSONObject("network")?.let { restorePrefs(app.getSharedPreferences("nightflix_network_settings", Context.MODE_PRIVATE), it) }
            root.optJSONObject("subtitles")?.let { restorePrefs(app.getSharedPreferences("nightflix_subtitle_style", Context.MODE_PRIVATE), it) }

            var repoCount = 0
            val reposJson = root.optString("reposJson", "")
            if (reposJson.isNotBlank()) {
                val list = runCatching { gson.fromJson<List<SavedRepo>>(reposJson, object : TypeToken<List<SavedRepo>>() {}.type) }.getOrNull().orEmpty()
                if (list.isNotEmpty()) { PluginManager.getInstance(app).saveReposBulk(list); repoCount = list.size }
            }
            root.optString("selectedProvider", "").takeIf { it.isNotBlank() }?.let {
                PluginManager.getInstance(app).setSelectedProviderName(it)
            }

            fun restorePerProfile(obj: JSONObject?, base: String) {
                obj ?: return
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val pid = keys.next()
                    val suf = if (pid.isBlank() || pid == "1") "" else "_$pid"
                    obj.optJSONObject(pid)?.let { restorePrefs(app.getSharedPreferences("$base$suf", Context.MODE_PRIVATE), it) }
                }
            }
            restorePerProfile(root.optJSONObject("libraries"), "nightflix_user_library")
            restorePerProfile(root.optJSONObject("tracks"), "nightflix_player_tracks")
            restorePerProfile(root.optJSONObject("searches"), "nightflix_search_history")
            restorePerProfile(root.optJSONObject("notifications"), "nightflix_notifications")

            withContext(Dispatchers.Main) {
                ProfileStore.init(app)
                WatchHistoryStore.invalidateCache()
                NotificationReadStore.invalidateCache()
                CloudStreamNetwork.init(app)
                SubtitleStyleStore.init(app)
                TabSignals.myNetflixTick++
            }
            "Restored ${ProfileStore.profiles.size} profiles & $repoCount repos"
        }
    }

    private fun dumpPrefs(sp: android.content.SharedPreferences): JSONObject {
        val out = JSONObject()
        sp.all.forEach { (k, v) ->
            when (v) {
                is String -> out.put(k, JSONObject().put("t", "s").put("v", v))
                is Int -> out.put(k, JSONObject().put("t", "i").put("v", v))
                is Long -> out.put(k, JSONObject().put("t", "l").put("v", v))
                is Boolean -> out.put(k, JSONObject().put("t", "b").put("v", v))
                is Float -> out.put(k, JSONObject().put("t", "f").put("v", v.toDouble()))
            }
        }
        return out
    }

    private fun restorePrefs(sp: android.content.SharedPreferences, obj: JSONObject) {
        val ed = sp.edit()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val entry = obj.optJSONObject(k) ?: continue
            when (entry.optString("t")) {
                "s" -> ed.putString(k, entry.optString("v", ""))
                "i" -> ed.putInt(k, entry.optInt("v", 0))
                "l" -> ed.putLong(k, entry.optLong("v", 0L))
                "b" -> ed.putBoolean(k, entry.optBoolean("v", false))
                "f" -> ed.putFloat(k, entry.optDouble("v", 0.0).toFloat())
            }
        }
        ed.commit()
    }
}

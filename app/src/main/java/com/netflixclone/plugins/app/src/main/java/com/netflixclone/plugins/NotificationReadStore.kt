package com.netflixclone.plugins

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.netflixclone.data_models.Media
import org.json.JSONArray

object NotificationReadStore {
    private const val PREF_BASE = "nightflix_notifications"
    private const val KEY_SEEN = "seen_ids_v1"
    private const val MAX_SEEN = 120

    private val mainHandler = Handler(Looper.getMainLooper())
    private val lock = Any()
    @Volatile private var cachedName: String? = null
    @Volatile private var cachedIds: LinkedHashSet<Int> = LinkedHashSet()

    var version by mutableStateOf(0); private set

    private fun prefName(): String {
        val pid = ProfileStore.activeProfile.id.trim()
        return if (pid.isBlank() || pid == "1") PREF_BASE else "${PREF_BASE}_$pid"
    }

    private fun loadLocked(ctx: Context, name: String): LinkedHashSet<Int> {
        if (cachedName == name) return cachedIds
        val sp = ctx.applicationContext.getSharedPreferences(name, Context.MODE_PRIVATE)
        val raw = sp.getString(KEY_SEEN, null)
        val set = LinkedHashSet<Int>()
        if (!raw.isNullOrBlank()) {
            runCatching {
                val arr = JSONArray(raw)
                for (i in 0 until arr.length()) {
                    val id = arr.optInt(i, 0)
                    if (id != 0) set.add(id)
                }
            }
        }
        cachedName = name
        cachedIds = set
        return set
    }

    private fun saveLocked(ctx: Context, name: String, set: LinkedHashSet<Int>) {
        val trimmed = if (set.size > MAX_SEEN) {
            LinkedHashSet(set.toList().takeLast(MAX_SEEN))
        } else set
        cachedName = name
        cachedIds = trimmed
        val arr = JSONArray()
        trimmed.forEach { arr.put(it) }
        ctx.applicationContext.getSharedPreferences(name, Context.MODE_PRIVATE)
            .edit().putString(KEY_SEEN, arr.toString()).apply()
    }

    private fun bumpMain() {
        if (Looper.myLooper() == Looper.getMainLooper()) version++
        else mainHandler.post { version++ }
    }

    fun notificationIds(limit: Int = 14): List<Int> =
        PluginRepository.getPopularCachedItems(limit).mapNotNull { m ->
            when (m) {
                is Media.Movie -> m.id.takeIf { it != 0 }
                is Media.Tv -> m.id.takeIf { it != 0 }
                else -> null
            }
        }

    fun isRead(ctx: Context, mediaId: Int): Boolean {
        if (mediaId == 0) return true
        val name = prefName()
        return synchronized(lock) { loadLocked(ctx, name).contains(mediaId) }
    }

    fun unreadCount(ctx: Context, ids: List<Int>): Int {
        if (ids.isEmpty()) return 0
        val name = prefName()
        return synchronized(lock) {
            val seen = loadLocked(ctx, name)
            ids.count { it != 0 && !seen.contains(it) }
        }
    }

    fun hasUnread(ctx: Context, ids: List<Int>): Boolean = unreadCount(ctx, ids) > 0

    fun markRead(ctx: Context, mediaId: Int) {
        if (mediaId == 0) return
        val name = prefName()
        val changed = synchronized(lock) {
            val seen = loadLocked(ctx, name)
            if (seen.contains(mediaId)) false
            else {
                val next = LinkedHashSet(seen).apply { add(mediaId) }
                saveLocked(ctx, name, next)
                true
            }
        }
        if (changed) bumpMain()
    }

    fun markAllRead(ctx: Context, ids: List<Int>) {
        val valid = ids.filter { it != 0 }
        if (valid.isEmpty()) return
        val name = prefName()
        val changed = synchronized(lock) {
            val seen = loadLocked(ctx, name)
            val next = LinkedHashSet(seen)
            val added = next.addAll(valid)
            if (added) saveLocked(ctx, name, next)
            added
        }
        if (changed) bumpMain()
    }

    fun invalidateCache() {
        synchronized(lock) {
            cachedName = null
            cachedIds = LinkedHashSet()
        }
        bumpMain()
    }

    fun clearForProfile(ctx: Context, pid: String) {
        val name = if (pid.isBlank() || pid == "1") PREF_BASE else "${PREF_BASE}_$pid"
        synchronized(lock) {
            if (cachedName == name) {
                cachedName = null
                cachedIds = LinkedHashSet()
            }
            runCatching {
                if (name == PREF_BASE) ctx.applicationContext.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().apply()
                else ctx.applicationContext.deleteSharedPreferences(name)
            }
        }
        bumpMain()
    }
}

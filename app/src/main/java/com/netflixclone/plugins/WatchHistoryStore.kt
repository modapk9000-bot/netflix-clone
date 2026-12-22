package com.netflixclone.plugins

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject

data class SavedMediaEntry(
    val mediaId: Int,
    val title: String,
    val url: String,
    val apiName: String,
    val posterUrl: String?,
    val isSeries: Boolean,
    val episodeLabel: String? = null,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val updatedAt: Long = System.currentTimeMillis()
) {
    val progress: Float
        get() = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0.03f, 1f) else 0f
}

object WatchHistoryStore {
    const val RATING_DISLIKE = -1
    const val RATING_NONE = 0
    const val RATING_LIKE = 1
    const val RATING_LOVE = 2

    private const val PREFS = "nightflix_user_library"
    private const val KEY_MY_LIST = "my_list_v1"
    private const val KEY_CONTINUE = "continue_watching_v1"
    private const val KEY_LIKED = "liked_list_v1"
    private const val KEY_POS_PREFIX = "pos_"
    private const val KEY_RATE_PREFIX = "rate_"
    private const val MAX_ITEMS = 30
    private const val MAX_CONTINUE = 20

    private val mainHandler = Handler(Looper.getMainLooper())
    private val lock = Any()
    @Volatile private var cachedName: String? = null
    @Volatile private var cachedMyList: List<SavedMediaEntry> = emptyList()
    @Volatile private var cachedLiked: List<SavedMediaEntry> = emptyList()
    @Volatile private var cachedContinue: List<SavedMediaEntry> = emptyList()

    var version by mutableStateOf(0); private set

    private fun bump() {
        if (Looper.myLooper() == Looper.getMainLooper()) version++
        else mainHandler.post { version++ }
    }

    private fun prefName(): String {
        val pid = ProfileStore.activeProfile.id.trim()
        return if (pid.isBlank() || pid == "1") PREFS else "${PREFS}_$pid"
    }

    private fun prefs(ctx: Context, name: String = prefName()): android.content.SharedPreferences =
        ctx.applicationContext.getSharedPreferences(name, Context.MODE_PRIVATE)

    private fun ensureLoadedLocked(ctx: Context, name: String) {
        if (cachedName == name) return
        val p = prefs(ctx, name)
        cachedMyList = decodeList(p.getString(KEY_MY_LIST, null)).sortedByDescending { it.updatedAt }
        cachedLiked = decodeList(p.getString(KEY_LIKED, null)).sortedByDescending { it.updatedAt }
        cachedContinue = decodeList(p.getString(KEY_CONTINUE, null)).sortedByDescending { it.updatedAt }
        cachedName = name
    }

    fun invalidateCache() {
        synchronized(lock) { cachedName = null }
        bump()
    }

    fun clearActiveProfileHistory(ctx: Context) {
        val name = prefName()
        synchronized(lock) {
            val p = prefs(ctx, name)
            val ed = p.edit().remove(KEY_CONTINUE)
            p.all.keys.filter { it.startsWith(KEY_POS_PREFIX) }.forEach { ed.remove(it) }
            ed.apply()
            if (cachedName == name) cachedContinue = emptyList()
        }
        bump()
    }

    fun getMyList(ctx: Context): List<SavedMediaEntry> {
        val name = prefName()
        return synchronized(lock) { ensureLoadedLocked(ctx, name); cachedMyList }
    }

    fun isInMyList(ctx: Context, mediaId: Int): Boolean =
        mediaId != 0 && getMyList(ctx).any { it.mediaId == mediaId }

    fun toggleMyList(ctx: Context, entry: SavedMediaEntry): Boolean {
        if (entry.mediaId == 0) return false
        val name = prefName()
        val added = synchronized(lock) {
            ensureLoadedLocked(ctx, name)
            val next = cachedMyList.toMutableList()
            val existed = next.removeAll { it.mediaId == entry.mediaId }
            if (!existed) next.add(0, entry.copy(updatedAt = System.currentTimeMillis()))
            val finalList = next.take(MAX_ITEMS)
            cachedMyList = finalList
            prefs(ctx, name).edit().putString(KEY_MY_LIST, encodeList(finalList)).apply()
            !existed
        }
        bump()
        return added
    }

    fun getRating(ctx: Context, mediaId: Int): Int =
        if (mediaId == 0) RATING_NONE else prefs(ctx).getInt("$KEY_RATE_PREFIX$mediaId", RATING_NONE)

    fun setRating(ctx: Context, entry: SavedMediaEntry, rating: Int): Int {
        if (entry.mediaId == 0) return RATING_NONE
        val name = prefName()
        val next = synchronized(lock) {
            ensureLoadedLocked(ctx, name)
            val p = prefs(ctx, name)
            val cur = p.getInt("$KEY_RATE_PREFIX${entry.mediaId}", RATING_NONE)
            val target = if (cur == rating) RATING_NONE else rating
            val liked = cachedLiked.filterNot { it.mediaId == entry.mediaId }.toMutableList()
            if (target == RATING_LIKE || target == RATING_LOVE) {
                liked.add(0, entry.copy(updatedAt = System.currentTimeMillis()))
            }
            val finalLiked = liked.take(MAX_ITEMS)
            cachedLiked = finalLiked
            p.edit().apply {
                if (target == RATING_NONE) remove("$KEY_RATE_PREFIX${entry.mediaId}")
                else putInt("$KEY_RATE_PREFIX${entry.mediaId}", target)
                putString(KEY_LIKED, encodeList(finalLiked))
            }.apply()
            target
        }
        bump()
        return next
    }

    fun getLikedList(ctx: Context): List<SavedMediaEntry> {
        val name = prefName()
        return synchronized(lock) { ensureLoadedLocked(ctx, name); cachedLiked }
    }

    fun getContinueWatching(ctx: Context): List<SavedMediaEntry> {
        val name = prefName()
        return synchronized(lock) { ensureLoadedLocked(ctx, name); cachedContinue }
    }

    fun getContinueEntry(ctx: Context, mediaId: Int): SavedMediaEntry? =
        if (mediaId == 0) null else getContinueWatching(ctx).firstOrNull { it.mediaId == mediaId }

    fun removeContinueWatching(ctx: Context, mediaId: Int) {
        val name = prefName()
        synchronized(lock) {
            ensureLoadedLocked(ctx, name)
            val finalList = cachedContinue.filterNot { it.mediaId == mediaId }
            cachedContinue = finalList
            prefs(ctx, name).edit().putString(KEY_CONTINUE, encodeList(finalList)).apply()
        }
        bump()
    }

    fun getResumePosition(ctx: Context, mediaId: Int, episodeLabel: String? = null): Long =
        if (mediaId == 0) 0L else prefs(ctx).getLong(posKey(mediaId, episodeLabel), 0L)

    fun saveProgress(
        ctx: Context,
        mediaId: Int,
        title: String,
        episodeLabel: String?,
        positionMs: Long,
        durationMs: Long,
        url: String = "",
        apiName: String = "",
        posterUrl: String? = null,
        isSeries: Boolean = false
    ) {
        if (mediaId == 0) return
        val ratio = if (durationMs > 0L) positionMs.toFloat() / durationMs.toFloat() else 0f
        if (durationMs > 0L && ratio < 0.93f && positionMs < 5_000L) return
        if (durationMs <= 0L && positionMs < 5_000L) return

        val name = prefName()
        val key = posKey(mediaId, episodeLabel)
        synchronized(lock) {
            ensureLoadedLocked(ctx, name)
            val p = prefs(ctx, name)
            if (durationMs > 0L && ratio >= 0.93f) {
                val finalList = cachedContinue.filterNot { it.mediaId == mediaId }
                cachedContinue = finalList
                p.edit().remove(key).putString(KEY_CONTINUE, encodeList(finalList)).apply()
            } else {
                val existing = cachedContinue.firstOrNull { it.mediaId == mediaId }
                val cleanTitle = title.substringBefore(" - S").substringBefore(" S").ifBlank { title }
                val entry = SavedMediaEntry(
                    mediaId = mediaId,
                    title = existing?.title?.takeIf { it.isNotBlank() } ?: cleanTitle,
                    url = url.ifBlank { existing?.url.orEmpty() },
                    apiName = apiName.ifBlank { existing?.apiName.orEmpty() },
                    posterUrl = posterUrl?.takeIf { it.isNotBlank() } ?: existing?.posterUrl,
                    isSeries = isSeries || (existing?.isSeries == true),
                    episodeLabel = episodeLabel?.takeIf { it.isNotBlank() },
                    positionMs = positionMs,
                    durationMs = durationMs,
                    updatedAt = System.currentTimeMillis()
                )
                val updated = cachedContinue.filterNot { it.mediaId == mediaId }.toMutableList()
                updated.add(0, entry)
                val finalList = updated.take(MAX_CONTINUE)
                cachedContinue = finalList
                p.edit().putLong(key, positionMs).putString(KEY_CONTINUE, encodeList(finalList)).apply()
            }
        }
        bump()
    }

    fun formatTime(ms: Long): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        val hrs = totalSec / 3600L
        val mins = (totalSec % 3600L) / 60L
        val secs = totalSec % 60L
        return if (hrs > 0L) String.format("%d:%02d:%02d", hrs, mins, secs)
        else String.format("%02d:%02d", mins, secs)
    }

    private fun posKey(mediaId: Int, episodeLabel: String?): String =
        "$KEY_POS_PREFIX${mediaId}_${episodeLabel.orEmpty().trim()}"

    private fun encodeList(items: List<SavedMediaEntry>): String {
        val arr = JSONArray()
        items.forEach { e ->
            arr.put(JSONObject().apply {
                put("id", e.mediaId); put("t", e.title); put("u", e.url); put("a", e.apiName)
                put("p", e.posterUrl.orEmpty()); put("s", e.isSeries); put("ep", e.episodeLabel.orEmpty())
                put("pos", e.positionMs); put("dur", e.durationMs); put("ts", e.updatedAt)
            })
        }
        return arr.toString()
    }

    private fun decodeList(raw: String?): List<SavedMediaEntry> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optInt("id", 0); if (id == 0) continue
                    add(SavedMediaEntry(
                        id, o.optString("t", ""), o.optString("u", ""), o.optString("a", ""),
                        o.optString("p", "").ifBlank { null }, o.optBoolean("s", false),
                        o.optString("ep", "").ifBlank { null }, o.optLong("pos", 0L),
                        o.optLong("dur", 0L), o.optLong("ts", 0L)
                    ))
                }
            }
        }.getOrDefault(emptyList())
    }
}

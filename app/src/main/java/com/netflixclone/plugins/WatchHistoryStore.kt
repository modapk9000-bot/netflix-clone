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

    private val mainHandler = Handler(Looper.getMainLooper())
    var version by mutableStateOf(0); private set

    private fun bump() {
        if (Looper.myLooper() == Looper.getMainLooper()) version++
        else mainHandler.post { version++ }
    }

    private fun prefs(ctx: Context): android.content.SharedPreferences {
        val pid = ProfileStore.activeProfile.id.trim()
        val name = if (pid.isBlank() || pid == "1") PREFS else "${PREFS}_$pid"
        return ctx.applicationContext.getSharedPreferences(name, Context.MODE_PRIVATE)
    }

    fun clearActiveProfileHistory(ctx: Context) {
        val p = prefs(ctx)
        val ed = p.edit().remove(KEY_CONTINUE)
        p.all.keys.filter { it.startsWith(KEY_POS_PREFIX) }.forEach { ed.remove(it) }
        ed.commit()
        bump()
    }

    fun getMyList(ctx: Context): List<SavedMediaEntry> =
        decodeList(prefs(ctx).getString(KEY_MY_LIST, null)).sortedByDescending { it.updatedAt }

    fun isInMyList(ctx: Context, mediaId: Int): Boolean =
        mediaId != 0 && getMyList(ctx).any { it.mediaId == mediaId }

    fun toggleMyList(ctx: Context, entry: SavedMediaEntry): Boolean {
        if (entry.mediaId == 0) return false
        val list = getMyList(ctx).toMutableList()
        val existed = list.removeAll { it.mediaId == entry.mediaId }
        if (!existed) list.add(0, entry.copy(updatedAt = System.currentTimeMillis()))
        prefs(ctx).edit().putString(KEY_MY_LIST, encodeList(list.take(MAX_ITEMS))).apply()
        bump()
        return !existed
    }

    fun getRating(ctx: Context, mediaId: Int): Int =
        if (mediaId == 0) RATING_NONE else prefs(ctx).getInt("$KEY_RATE_PREFIX$mediaId", RATING_NONE)

    fun setRating(ctx: Context, entry: SavedMediaEntry, rating: Int): Int {
        if (entry.mediaId == 0) return RATING_NONE
        val cur = getRating(ctx, entry.mediaId)
        val next = if (cur == rating) RATING_NONE else rating
        val p = prefs(ctx)
        if (next == RATING_NONE) p.edit().remove("$KEY_RATE_PREFIX${entry.mediaId}").apply()
        else p.edit().putInt("$KEY_RATE_PREFIX${entry.mediaId}", next).apply()

        val liked = getLikedList(ctx).filterNot { it.mediaId == entry.mediaId }.toMutableList()
        if (next == RATING_LIKE || next == RATING_LOVE) {
            liked.add(0, entry.copy(updatedAt = System.currentTimeMillis()))
        }
        p.edit().putString(KEY_LIKED, encodeList(liked.take(MAX_ITEMS))).apply()
        bump()
        return next
    }

    fun getLikedList(ctx: Context): List<SavedMediaEntry> =
        decodeList(prefs(ctx).getString(KEY_LIKED, null)).sortedByDescending { it.updatedAt }

    fun getContinueWatching(ctx: Context): List<SavedMediaEntry> =
        decodeList(prefs(ctx).getString(KEY_CONTINUE, null)).sortedByDescending { it.updatedAt }

    fun getContinueEntry(ctx: Context, mediaId: Int): SavedMediaEntry? =
        getContinueWatching(ctx).firstOrNull { it.mediaId == mediaId }

    fun removeContinueWatching(ctx: Context, mediaId: Int) {
        val list = getContinueWatching(ctx).filterNot { it.mediaId == mediaId }
        prefs(ctx).edit().putString(KEY_CONTINUE, encodeList(list)).commit()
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
        val p = prefs(ctx)
        val key = posKey(mediaId, episodeLabel)
        val ratio = if (durationMs > 0L) positionMs.toFloat() / durationMs.toFloat() else 0f

        if (durationMs > 0L && ratio >= 0.93f) {
            p.edit().remove(key).commit()
            removeContinueWatching(ctx, mediaId)
            return
        }
        if (positionMs < 5_000L) return

        p.edit().putLong(key, positionMs).commit()

        val existing = getContinueEntry(ctx, mediaId)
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
        val updated = getContinueWatching(ctx).filterNot { it.mediaId == mediaId }.toMutableList()
        updated.add(0, entry)
        p.edit().putString(KEY_CONTINUE, encodeList(updated.take(20))).commit()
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

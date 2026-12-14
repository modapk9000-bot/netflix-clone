package com.netflixclone.plugins

import android.content.Context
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
    private const val PREFS = "nightflix_user_library"
    private const val KEY_MY_LIST = "my_list_v1"
    private const val KEY_CONTINUE = "continue_watching_v1"
    private const val KEY_POS_PREFIX = "pos_"
    private const val MAX_ITEMS = 30

    private fun prefs(ctx: Context) =
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun getMyList(ctx: Context): List<SavedMediaEntry> =
        decodeList(prefs(ctx).getString(KEY_MY_LIST, null)).sortedByDescending { it.updatedAt }

    fun isInMyList(ctx: Context, mediaId: Int): Boolean =
        mediaId != 0 && getMyList(ctx).any { it.mediaId == mediaId }

    fun toggleMyList(ctx: Context, entry: SavedMediaEntry): Boolean {
        if (entry.mediaId == 0) return false
        val list = getMyList(ctx).toMutableList()
        val existed = list.removeAll { it.mediaId == entry.mediaId }
        if (!existed) {
            list.add(0, entry.copy(updatedAt = System.currentTimeMillis()))
        }
        prefs(ctx).edit().putString(KEY_MY_LIST, encodeList(list.take(MAX_ITEMS))).apply()
        return !existed
    }

    fun getContinueWatching(ctx: Context): List<SavedMediaEntry> =
        decodeList(prefs(ctx).getString(KEY_CONTINUE, null)).sortedByDescending { it.updatedAt }

    fun getContinueEntry(ctx: Context, mediaId: Int): SavedMediaEntry? =
        getContinueWatching(ctx).firstOrNull { it.mediaId == mediaId }

    fun removeContinueWatching(ctx: Context, mediaId: Int) {
        val list = getContinueWatching(ctx).filterNot { it.mediaId == mediaId }
        prefs(ctx).edit().putString(KEY_CONTINUE, encodeList(list)).apply()
    }

    fun getResumePosition(ctx: Context, mediaId: Int, episodeLabel: String? = null): Long {
        if (mediaId == 0) return 0L
        return prefs(ctx).getLong(posKey(mediaId, episodeLabel), 0L)
    }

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
            p.edit().remove(key).apply()
            removeContinueWatching(ctx, mediaId)
            return
        }
        if (positionMs < 5_000L) return

        p.edit().putLong(key, positionMs).apply()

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
        p.edit().putString(KEY_CONTINUE, encodeList(updated.take(20))).apply()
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
                put("id", e.mediaId)
                put("t", e.title)
                put("u", e.url)
                put("a", e.apiName)
                put("p", e.posterUrl.orEmpty())
                put("s", e.isSeries)
                put("ep", e.episodeLabel.orEmpty())
                put("pos", e.positionMs)
                put("dur", e.durationMs)
                put("ts", e.updatedAt)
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
                    val id = o.optInt("id", 0)
                    if (id == 0) continue
                    add(SavedMediaEntry(
                        mediaId = id,
                        title = o.optString("t", ""),
                        url = o.optString("u", ""),
                        apiName = o.optString("a", ""),
                        posterUrl = o.optString("p", "").ifBlank { null },
                        isSeries = o.optBoolean("s", false),
                        episodeLabel = o.optString("ep", "").ifBlank { null },
                        positionMs = o.optLong("pos", 0L),
                        durationMs = o.optLong("dur", 0L),
                        updatedAt = o.optLong("ts", 0L)
                    ))
                }
            }
        }.getOrDefault(emptyList())
    }
}

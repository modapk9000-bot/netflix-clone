package com.netflixclone.screens

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.appcompat.app.AppCompatActivity
import androidx.media3.common.*
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.netflixclone.plugins.CloudStreamNetwork
import com.netflixclone.plugins.DownloadStore
import com.netflixclone.plugins.PluginRepository
import com.netflixclone.plugins.ProfileStore
import java.util.concurrent.TimeUnit

@OptIn(UnstableApi::class)
internal object PlayerTrackPrefs {
    private val NUM_PREFIX = Regex("^\\d+\\.\\s*")
    private val DUP_SUFFIX = Regex("\\s*\\(\\d+\\)$")

    private const val PREF_BASE = "nightflix_player_tracks"
    private const val K_AUD_LBL = "aud_lbl"
    private const val K_AUD_LANG = "aud_lang"
    private const val K_SUB_MODE = "sub_mode"
    private const val K_SUB_LBL = "sub_lbl"
    private const val K_SUB_LANG = "sub_lang"

    private val LANG_ALIASES = mapOf(
        "en" to "english", "hi" to "hindi", "es" to "spanish", "ja" to "japanese", "ko" to "korean",
        "ta" to "tamil", "te" to "telugu", "ml" to "malayalam", "bn" to "bengali", "fr" to "french",
        "de" to "german", "it" to "italian", "pt" to "portuguese", "ru" to "russian", "zh" to "chinese",
        "ar" to "arabic", "tr" to "turkish", "id" to "indonesian", "th" to "thai", "vi" to "vietnamese"
    )

    private fun prefs(ctx: Context): android.content.SharedPreferences {
        val pid = ProfileStore.activeProfile.id.trim()
        val name = if (pid.isBlank() || pid == "1") PREF_BASE else "${PREF_BASE}_$pid"
        return ctx.applicationContext.getSharedPreferences(name, Context.MODE_PRIVATE)
    }

    fun cleanTrackLabel(f: Format): String {
        val raw = f.label?.takeIf { it.isNotBlank() }
            ?: f.language?.takeIf { it.isNotBlank() && it != "und" }?.let { code ->
                LANG_ALIASES[code.lowercase().substringBefore('-')]?.replaceFirstChar { it.uppercase() } ?: code.uppercase()
            } ?: return ""
        return raw.replace(NUM_PREFIX, "").replace(DUP_SUFFIX, "").trim()
    }

    fun save(ctx: Context, type: Int, label: String?, lang: String?) {
        val ed = prefs(ctx).edit()
        if (type == C.TRACK_TYPE_AUDIO) {
            ed.putString(K_AUD_LBL, label.orEmpty()).putString(K_AUD_LANG, lang.orEmpty())
        } else if (type == C.TRACK_TYPE_TEXT) {
            if (label == null) ed.putString(K_SUB_MODE, "off").remove(K_SUB_LBL).remove(K_SUB_LANG)
            else ed.putString(K_SUB_MODE, "on").putString(K_SUB_LBL, label).putString(K_SUB_LANG, lang.orEmpty())
        }
        ed.apply()
    }

    fun applyInitialHints(ctx: Context, player: ExoPlayer) {
        val p = prefs(ctx)
        val b = player.trackSelectionParameters.buildUpon()
        val audLang = p.getString(K_AUD_LANG, "").orEmpty().trim()
        val audLbl = p.getString(K_AUD_LBL, "").orEmpty().lowercase()
        val audHint = audLang.takeIf { it.isNotEmpty() && !it.equals("und", true) }
            ?: LANG_ALIASES.entries.firstOrNull { audLbl.contains(it.value) }?.key
        if (!audHint.isNullOrBlank()) b.setPreferredAudioLanguage(audHint)

        when (p.getString(K_SUB_MODE, "")) {
            "off" -> b.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            "on" -> {
                b.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                val subLang = p.getString(K_SUB_LANG, "").orEmpty().trim()
                val subLbl = p.getString(K_SUB_LBL, "").orEmpty().lowercase()
                val subHint = subLang.takeIf { it.isNotEmpty() && !it.equals("und", true) }
                    ?: LANG_ALIASES.entries.firstOrNull { subLbl.contains(it.value) }?.key
                if (!subHint.isNullOrBlank()) b.setPreferredTextLanguage(subHint)
            }
        }
        player.trackSelectionParameters = b.build()
    }

    fun applyOnTracksReady(
        ctx: Context, player: ExoPlayer, tracks: Tracks, audioDone: Boolean, subDone: Boolean
    ): Pair<Boolean, Boolean> {
        val p = prefs(ctx)
        val b = player.trackSelectionParameters.buildUpon()
        var changed = false
        var aDone = audioDone
        var sDone = subDone

        if (!aDone) {
            val wantLbl = p.getString(K_AUD_LBL, "").orEmpty().trim()
            val wantLang = p.getString(K_AUD_LANG, "").orEmpty().trim()
            val hasAudio = tracks.groups.any { it.type == C.TRACK_TYPE_AUDIO && it.length > 0 }
            if (wantLbl.isEmpty() && wantLang.isEmpty()) {
                aDone = true
            } else if (hasAudio) {
                val match = findBestTrack(tracks, C.TRACK_TYPE_AUDIO, wantLbl, wantLang)
                if (match != null) {
                    val (g, idx, _) = match
                    if (!g.isTrackSelected(idx)) {
                        b.clearOverridesOfType(C.TRACK_TYPE_AUDIO).setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                            .addOverride(TrackSelectionOverride(g.mediaTrackGroup, idx))
                        changed = true
                    }
                    aDone = true
                }
            }
        }

        if (!sDone) {
            val mode = p.getString(K_SUB_MODE, "").orEmpty()
            val hasSub = tracks.groups.any { it.type == C.TRACK_TYPE_TEXT && it.length > 0 }
            when (mode) {
                "" -> sDone = true
                "off" -> {
                    b.clearOverridesOfType(C.TRACK_TYPE_TEXT).setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                    changed = true; sDone = true
                }
                "on" -> if (hasSub) {
                    val wantLbl = p.getString(K_SUB_LBL, "").orEmpty().trim()
                    val wantLang = p.getString(K_SUB_LANG, "").orEmpty().trim()
                    val match = findBestTrack(tracks, C.TRACK_TYPE_TEXT, wantLbl, wantLang)
                    if (match != null) {
                        val (g, idx, score) = match
                        if (!g.isTrackSelected(idx)) {
                            b.clearOverridesOfType(C.TRACK_TYPE_TEXT).setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                .addOverride(TrackSelectionOverride(g.mediaTrackGroup, idx))
                            changed = true
                        }
                        if (score >= 70) sDone = true
                    }
                }
            }
        }

        if (changed) player.trackSelectionParameters = b.build()
        return aDone to sDone
    }

    private fun findBestTrack(tracks: Tracks, type: Int, wantLbl: String, wantLang: String): Triple<Tracks.Group, Int, Int>? {
        val wl = wantLbl.lowercase(); val wc = wantLang.lowercase().substringBefore('-').substringBefore('_')
        val wAlias = LANG_ALIASES[wc] ?: LANG_ALIASES.entries.firstOrNull { wl.contains(it.value) }?.value.orEmpty()
        val wCode = wc.ifBlank { LANG_ALIASES.entries.firstOrNull { wl.contains(it.value) }?.key.orEmpty() }
        var best: Triple<Tracks.Group, Int, Int>? = null
        var bestScore = 0
        tracks.groups.filter { it.type == type }.forEach { grp ->
            for (i in 0 until grp.length) {
                if (!grp.isTrackSupported(i)) continue
                val f = grp.getTrackFormat(i)
                val cl = cleanTrackLabel(f).lowercase()
                val cc = f.language.orEmpty().lowercase().substringBefore('-').substringBefore('_')
                val score = when {
                    wl.isNotEmpty() && cl == wl -> 100
                    wl.isNotEmpty() && (cl.startsWith(wl) || wl.startsWith(cl)) && cl.length >= 2 -> 80
                    wCode.isNotEmpty() && cc == wCode -> 70
                    wAlias.isNotEmpty() && cl.contains(wAlias) -> 60
                    wl.length >= 3 && cl.contains(wl) -> 50
                    else -> 0
                }
                if (score > bestScore) { bestScore = score; best = Triple(grp, i, score) }
            }
        }
        return best
    }

    fun buildMediaItem(act: AppCompatActivity, url: String, hls: Boolean, isOffline: Boolean): MediaItem {
        val b = MediaItem.Builder().setUri(url); if (hls) b.setMimeType(MimeTypes.APPLICATION_M3U8)
        val tp = prefs(act); val subMode = tp.getString(K_SUB_MODE, "").orEmpty()
        val wantSub = tp.getString(K_SUB_LBL, "").orEmpty().lowercase()
        val wantCode = tp.getString(K_SUB_LANG, "").orEmpty().lowercase().substringBefore('-')
        var def = false
        val subPairs = if (isOffline) DownloadStore.getLocalSubtitles(act, url)
        else PluginRepository.lastSubtitles.filter { it.url.startsWith("http", true) }.map { it.lang to it.url }
        val subs = subPairs.map { (lang, subUri) ->
            val lLow = lang.lowercase()
            val pickDef = !def && subMode != "off" && when {
                subMode == "on" && wantSub.isNotEmpty() -> lLow.contains(wantSub) || (wantCode.isNotEmpty() && lLow.startsWith(wantCode))
                subMode == "" -> lLow.contains("en")
                else -> false
            }
            if (pickDef) def = true
            val mime = when {
                subUri.substringBefore('?').endsWith(".srt", true) -> MimeTypes.APPLICATION_SUBRIP
                subUri.substringBefore('?').endsWith(".ass", true) || subUri.substringBefore('?').endsWith(".ssa", true) -> MimeTypes.TEXT_SSA
                subUri.substringBefore('?').endsWith(".ttml", true) || subUri.substringBefore('?').endsWith(".xml", true) -> MimeTypes.APPLICATION_TTML
                else -> MimeTypes.TEXT_VTT
            }
            MediaItem.SubtitleConfiguration.Builder(Uri.parse(subUri)).setMimeType(mime).setLanguage(lang).setLabel(lang)
                .setSelectionFlags(if (pickDef) C.SELECTION_FLAG_DEFAULT else 0).build()
        }
        if (subs.isNotEmpty()) b.setSubtitleConfigurations(subs)
        return b.build()
    }

    fun createExoPlayer(act: AppCompatActivity, extraUa: String?, extraRef: String?, isOffline: Boolean = false): ExoPlayer {
        val hdrs = mutableMapOf<String, String>()
        PluginRepository.lastStreamHeaders.forEach { (k, v) -> if (k.isNotBlank() && v.isNotBlank() && !k.equals("Host", true)) hdrs[k] = v }
        val uaKey = hdrs.keys.firstOrNull { it.equals("User-Agent", true) }
        val ua = extraUa?.takeIf { it.isNotBlank() } ?: uaKey?.let { hdrs.remove(it) }?.takeIf { it.isNotBlank() }
            ?: "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
        extraRef?.takeIf { it.isNotBlank() }?.let { hdrs["Referer"] = it }

        val clientBuilder = CloudStreamNetwork.getClient(act).newBuilder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
        if (!isOffline) PluginRepository.lastVideoInterceptor?.let { clientBuilder.addInterceptor(it) }
        val okFactory = OkHttpDataSource.Factory(clientBuilder.build()).setUserAgent(ua)
        if (hdrs.isNotEmpty()) okFactory.setDefaultRequestProperties(hdrs)
        return ExoPlayer.Builder(act).setMediaSourceFactory(DefaultMediaSourceFactory(DefaultDataSource.Factory(act, okFactory)))
            .setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(15000, 30000, 2500, 5000).build()).build()
    }

    fun toEpisodeItems(raw: List<com.lagradost.cloudstream3.Episode>): List<PlayerEpItem> =
        raw.groupBy { it.season ?: 1 }.toSortedMap().flatMap { (s, list) ->
            list.mapIndexed { i, ep -> val n = ep.episode ?: (i + 1); PlayerEpItem(s, n, "S$s E$n", ep.name?.ifBlank { null }, ep.data) }
        }

    private val EP_TAG_RX = Regex("S(\\d+)\\s*E(\\d+)", RegexOption.IGNORE_CASE)

    fun findNextEpisode(queue: List<PlayerEpItem>, currentTag: String?): PlayerEpItem? {
        if (queue.isEmpty() || currentTag.isNullOrBlank()) return null
        val m = EP_TAG_RX.find(currentTag)
        val idx = if (m != null) queue.indexOfFirst { it.s == m.groupValues[1].toIntOrNull() && it.e == m.groupValues[2].toIntOrNull() }
        else queue.indexOfFirst { it.tag.equals(currentTag, true) }
        return if (idx >= 0) queue.getOrNull(idx + 1) else null
    }

    fun hideSystemBars(act: AppCompatActivity) {
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(act.window, false)
        androidx.core.view.WindowInsetsControllerCompat(act.window, act.window.decorView).apply {
            hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }
}

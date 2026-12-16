package com.netflixclone.screens

import android.app.Dialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.Window
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.C
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(UnstableApi::class)
internal object PlayerTrackDialogs {
    private val NUM_PREFIX = Regex("^\\d+\\.\\s*")
    private val DUP_SUFFIX = Regex("\\s*\\(\\d+\\)$")
    private val SPEEDS = floatArrayOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)

    fun formatResolution(height: Int): String = when {
        height >= 2160 -> "${height}p 4K"
        height >= 1440 -> "${height}p 2K"
        height >= 1080 -> "${height}p Full HD"
        height >= 720 -> "${height}p HD"
        height > 0 -> "${height}p"
        else -> "Auto"
    }

    fun activeVideoHeight(player: ExoPlayer?): Int {
        val p = player ?: return 0
        val fmtH = p.videoFormat?.height ?: 0
        if (fmtH > 0) return fmtH
        p.currentTracks.groups.filter { it.type == C.TRACK_TYPE_VIDEO }.forEach { grp ->
            for (i in 0 until grp.length) {
                if (grp.isTrackSelected(i)) {
                    val h = grp.getTrackFormat(i).height
                    if (h > 0) return h
                }
            }
        }
        return 0
    }

    fun showQuality(act: AppCompatActivity, player: ExoPlayer?, onSelected: (chipLabel: String, hudMsg: String) -> Unit) {
        val p = player ?: return
        val byHeight = linkedMapOf<Int, Triple<Tracks.Group, Int, Int>>()
        p.currentTracks.groups.filter { it.type == C.TRACK_TYPE_VIDEO }.forEach { grp ->
            for (i in 0 until grp.length) {
                if (!grp.isTrackSupported(i)) continue
                val f = grp.getTrackFormat(i)
                val h = f.height; if (h <= 0) continue
                val br = f.bitrate.coerceAtLeast(0)
                val prev = byHeight[h]
                if (prev == null || br > prev.third) byHeight[h] = Triple(grp, i, br)
            }
        }
        val sorted = byHeight.entries.sortedByDescending { it.key }
        if (sorted.isEmpty()) {
            val activeH = activeVideoHeight(p)
            Toast.makeText(act, if (activeH > 0) "Playing in ${formatResolution(activeH)}" else "Only default quality available", Toast.LENGTH_SHORT).show()
            return
        }
        if (sorted.size == 1) {
            val h = sorted.first().key
            showList(act, "Video Quality", listOf("${formatResolution(h)} (Only available)"), 0) {
                onSelected("${h}p", "Quality: ${formatResolution(h)}")
            }
            return
        }
        val labels = mutableListOf("Auto (Best)")
        val opts = mutableListOf<Pair<Tracks.Group, Int>?>(null)
        val hasOverride = p.trackSelectionParameters.overrides.values.any { it.type == C.TRACK_TYPE_VIDEO }
        var cur = 0
        sorted.forEach { (h, tr) ->
            if (hasOverride && tr.first.isTrackSelected(tr.second)) cur = labels.size
            labels.add(formatResolution(h)); opts.add(tr.first to tr.second)
        }
        showList(act, "Video Quality", labels, cur) { idx ->
            val sel = opts[idx]
            val b = p.trackSelectionParameters.buildUpon().clearOverridesOfType(C.TRACK_TYPE_VIDEO)
            if (sel != null) b.addOverride(TrackSelectionOverride(sel.first.mediaTrackGroup, sel.second))
            p.trackSelectionParameters = b.build()
            onSelected(if (idx == 0) "Auto" else "${sorted[idx - 1].key}p", "Quality: ${labels[idx]}")
        }
    }

    fun showSpeed(act: AppCompatActivity, player: ExoPlayer?, currentSpeed: Float, onSelected: (Float, String) -> Unit) {
        val labels = SPEEDS.map { "${it}x" }
        val cur = SPEEDS.indexOfFirst { abs(it - currentSpeed) < 0.01f }.coerceAtLeast(0)
        showList(act, "Playback Speed", labels, cur) { i ->
            val sp = SPEEDS[i]; player?.setPlaybackSpeed(sp); onSelected(sp, labels[i])
        }
    }

    private fun collectTracks(p: ExoPlayer, type: Int): Pair<List<Pair<String, Pair<Tracks.Group, Int>?>>, Int> {
        val list = mutableListOf<Pair<String, Pair<Tracks.Group, Int>?>>()
        val seen = HashSet<String>()
        var cur = 0
        if (type == C.TRACK_TYPE_TEXT) list.add("Off" to null)
        p.currentTracks.groups.filter { it.type == type }.forEach { grp ->
            for (i in 0 until grp.length) {
                if (!grp.isTrackSupported(i)) continue
                val f = grp.getTrackFormat(i)
                val raw = f.label?.takeIf { it.isNotBlank() }
                    ?: f.language?.takeIf { it.isNotBlank() && it != "und" }?.uppercase()
                    ?: continue
                val clean = raw.replace(NUM_PREFIX, "").replace(DUP_SUFFIX, "").trim()
                if (clean.isBlank() || clean.equals("Unknown", true) || !seen.add(clean.lowercase())) continue
                if (grp.isTrackSelected(i)) cur = list.size
                list.add(clean to (grp to i))
            }
        }
        return list to cur
    }

    private fun applyTrack(p: ExoPlayer, type: Int, sel: Pair<Tracks.Group, Int>?) {
        val b = p.trackSelectionParameters.buildUpon().clearOverridesOfType(type)
        if (sel == null) b.setTrackTypeDisabled(type, true)
        else b.setTrackTypeDisabled(type, false).addOverride(TrackSelectionOverride(sel.first.mediaTrackGroup, sel.second))
        p.trackSelectionParameters = b.build()
    }

    fun showAudioAndSubtitles(act: AppCompatActivity, player: ExoPlayer?, onPicked: (String) -> Unit) {
        val p = player ?: return
        val (audios, curA) = collectTracks(p, C.TRACK_TYPE_AUDIO)
        val (subs, curS) = collectTracks(p, C.TRACK_TYPE_TEXT)
        if (audios.isEmpty() && subs.size <= 1) {
            Toast.makeText(act, "No alternate audio or subtitle tracks", Toast.LENGTH_SHORT).show()
            return
        }
        fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), act.resources.displayMetrics).roundToInt()
        val dm = act.resources.displayMetrics
        val dlgW = minOf((dm.widthPixels * 0.80f).toInt(), dp(540))
        val maxH = (dm.heightPixels * 0.80f).toInt()
        val dlg = Dialog(act).apply { requestWindowFeature(Window.FEATURE_NO_TITLE) }

        val card = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply { setColor(0xF514141A.toInt()); cornerRadius = dp(14).toFloat(); setStroke(dp(1), 0x2EFFFFFF) }
            setPadding(dp(18), dp(14), dp(18), dp(14))
        }
        val cols = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }

        fun buildCol(title: String, items: List<Pair<String, Pair<Tracks.Group, Int>?>>, cur: Int, type: Int): LinearLayout {
            val col = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
            col.addView(TextView(act).apply {
                text = title; setTextColor(Color.WHITE); setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
                setTypeface(typeface, Typeface.BOLD); setPadding(dp(4), 0, dp(4), dp(8))
            })
            val box = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
            if (items.isEmpty()) {
                box.addView(TextView(act).apply { text = "Default"; setTextColor(0xFF8E8E98.toInt()); setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f); setPadding(dp(10), dp(8), dp(10), dp(8)) })
            } else {
                items.forEachIndexed { idx, (lbl, target) ->
                    box.addView(optionRow(act, lbl, idx == cur) {
                        applyTrack(p, type, target); onPicked("$title: $lbl"); dlg.dismiss()
                    }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(2) })
                }
            }
            val sc = ScrollView(act).apply { isVerticalScrollBarEnabled = true; addView(box) }
            col.addView(sc, LinearLayout.LayoutParams(-1, minOf((items.size.coerceAtLeast(1) * dp(44) + dp(8)), (maxH - dp(72)).coerceAtLeast(dp(110)))))
            return col
        }

        cols.addView(buildCol("Audio", audios, curA, C.TRACK_TYPE_AUDIO), LinearLayout.LayoutParams(0, -2, 1f))
        cols.addView(View(act).apply { setBackgroundColor(0x22FFFFFF) }, LinearLayout.LayoutParams(dp(1), -1).apply { setMargins(dp(12), dp(4), dp(12), dp(4)) })
        cols.addView(buildCol("Subtitles", subs, curS, C.TRACK_TYPE_TEXT), LinearLayout.LayoutParams(0, -2, 1f))
        card.addView(cols)
        presentDialog(act, dlg, card, dlgW)
    }

    fun showEpisodes(act: AppCompatActivity, episodes: List<PlayerEpItem>, currentTag: String?, onPick: (PlayerEpItem) -> Unit) {
        if (episodes.isEmpty()) { Toast.makeText(act, "Episodes not loaded yet", Toast.LENGTH_SHORT).show(); return }
        val labels = episodes.map { ep ->
            if (ep.tag.equals(currentTag, true)) "${ep.label}  (Playing)" else ep.label
        }
        val cur = episodes.indexOfFirst { it.tag.equals(currentTag, true) }.coerceAtLeast(0)
        showList(act, "Episodes", labels, cur) { idx ->
            val picked = episodes[idx]
            if (!picked.tag.equals(currentTag, true)) onPick(picked)
        }
    }

    private fun showList(act: AppCompatActivity, title: String, items: List<String>, cur: Int, onPick: (Int) -> Unit) {
        fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), act.resources.displayMetrics).roundToInt()
        val dm = act.resources.displayMetrics
        val maxW = minOf((dm.widthPixels * 0.72f).toInt(), dp(380))
        val maxH = (dm.heightPixels * 0.78f).toInt()
        val dlg = Dialog(act).apply { requestWindowFeature(Window.FEATURE_NO_TITLE) }

        val card = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply { setColor(0xF514141A.toInt()); cornerRadius = dp(14).toFloat(); setStroke(dp(1), 0x2EFFFFFF) }
            setPadding(dp(16), dp(14), dp(16), dp(10))
        }
        card.addView(TextView(act).apply {
            text = title; setTextColor(Color.WHITE); setTextSize(TypedValue.COMPLEX_UNIT_SP, 16.5f)
            setTypeface(typeface, Typeface.BOLD); setPadding(dp(4), 0, dp(4), dp(10))
        })

        val listBox = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        items.forEachIndexed { idx, label ->
            listBox.addView(optionRow(act, label, idx == cur) { onPick(idx); dlg.dismiss() }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(2) })
        }
        val scroll = ScrollView(act).apply { isVerticalScrollBarEnabled = true; addView(listBox) }
        card.addView(scroll, LinearLayout.LayoutParams(-1, minOf(items.size * dp(44) + dp(8), (maxH - dp(66)).coerceAtLeast(dp(120)))))
        presentDialog(act, dlg, card, maxW)
    }

    private fun optionRow(act: AppCompatActivity, label: String, sel: Boolean, onClick: () -> Unit): LinearLayout {
        fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), act.resources.displayMetrics).roundToInt()
        return LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = GradientDrawable().apply { setColor(if (sel) 0x28E50914 else Color.TRANSPARENT); cornerRadius = dp(8).toFloat() }
            isFocusable = true; setOnClickListener { onClick() }
            addView(TextView(act).apply {
                text = label; setTextColor(if (sel) Color.WHITE else 0xFFC8C8D4.toInt())
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f); if (sel) setTypeface(typeface, Typeface.BOLD)
                maxLines = 1; ellipsize = TextUtils.TruncateAt.END
            }, LinearLayout.LayoutParams(0, -2, 1f))
            if (sel) addView(TextView(act).apply {
                text = "✓"; setTextColor(0xFFE50914.toInt()); setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f); setTypeface(typeface, Typeface.BOLD)
            })
        }
    }

    private fun presentDialog(act: AppCompatActivity, dlg: Dialog, content: View, widthPx: Int) {
        dlg.setContentView(content)
        dlg.window?.apply { setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT)); setLayout(widthPx, LinearLayout.LayoutParams.WRAP_CONTENT); setGravity(Gravity.CENTER) }
        dlg.setOnDismissListener {
            WindowInsetsControllerCompat(act.window, act.window.decorView).apply {
                hide(WindowInsetsCompat.Type.systemBars()); systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        }
        dlg.show()
    }

    fun buildMediaItem(act: AppCompatActivity, url: String, hls: Boolean, isOffline: Boolean): androidx.media3.common.MediaItem {
        val b = androidx.media3.common.MediaItem.Builder().setUri(url)
        if (hls) b.setMimeType(androidx.media3.common.MimeTypes.APPLICATION_M3U8)
        var def = false
        val subPairs = if (isOffline) com.netflixclone.plugins.DownloadStore.getLocalSubtitles(act, url)
        else com.netflixclone.plugins.PluginRepository.lastSubtitles.filter { it.url.startsWith("http", true) }.map { it.lang to it.url }
        val subs = subPairs.map { (lang, subUri) ->
            val d = !def && lang.contains("en", true); if (d) def = true
            val mime = when {
                subUri.substringBefore('?').endsWith(".srt", true) -> androidx.media3.common.MimeTypes.APPLICATION_SUBRIP
                subUri.substringBefore('?').endsWith(".ass", true) || subUri.substringBefore('?').endsWith(".ssa", true) -> androidx.media3.common.MimeTypes.TEXT_SSA
                subUri.substringBefore('?').endsWith(".ttml", true) || subUri.substringBefore('?').endsWith(".xml", true) -> androidx.media3.common.MimeTypes.APPLICATION_TTML
                else -> androidx.media3.common.MimeTypes.TEXT_VTT
            }
            androidx.media3.common.MediaItem.SubtitleConfiguration.Builder(android.net.Uri.parse(subUri))
                .setMimeType(mime).setLanguage(lang).setLabel(lang)
                .setSelectionFlags(if (d) C.SELECTION_FLAG_DEFAULT else 0).build()
        }
        if (subs.isNotEmpty()) b.setSubtitleConfigurations(subs)
        return b.build()
    }

    fun createExoPlayer(act: AppCompatActivity, extraUa: String?, extraRef: String?): ExoPlayer {
        val hdrs = mutableMapOf<String, String>()
        com.netflixclone.plugins.PluginRepository.lastStreamHeaders.forEach { (k, v) ->
            if (k.isNotBlank() && v.isNotBlank() && !k.equals("Host", true)) hdrs[k] = v
        }
        val uaKey = hdrs.keys.firstOrNull { it.equals("User-Agent", true) }
        val ua = extraUa?.takeIf { it.isNotBlank() } ?: uaKey?.let { hdrs.remove(it) }?.takeIf { it.isNotBlank() }
            ?: "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
        extraRef?.takeIf { it.isNotBlank() }?.let { hdrs["Referer"] = it }
        val http = androidx.media3.datasource.DefaultHttpDataSource.Factory()
            .setUserAgent(ua).setAllowCrossProtocolRedirects(true).setConnectTimeoutMs(15000).setReadTimeoutMs(20000)
        if (hdrs.isNotEmpty()) http.setDefaultRequestProperties(hdrs)
        return ExoPlayer.Builder(act)
            .setMediaSourceFactory(androidx.media3.exoplayer.source.DefaultMediaSourceFactory(androidx.media3.datasource.DefaultDataSource.Factory(act, http)))
            .setLoadControl(androidx.media3.exoplayer.DefaultLoadControl.Builder().setBufferDurationsMs(15000, 30000, 2500, 5000).build())
            .build()
    }
}

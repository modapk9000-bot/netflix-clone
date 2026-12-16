package com.netflixclone.screens

import android.app.Dialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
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
                val h = f.height
                if (h <= 0) continue
                val br = f.bitrate.coerceAtLeast(0)
                val prev = byHeight[h]
                if (prev == null || br > prev.third) byHeight[h] = Triple(grp, i, br)
            }
        }
        val sorted = byHeight.entries.sortedByDescending { it.key }
        if (sorted.isEmpty()) {
            val activeH = activeVideoHeight(p)
            val msg = if (activeH > 0) "Playing in ${formatResolution(activeH)}" else "Only default quality available"
            Toast.makeText(act, msg, Toast.LENGTH_SHORT).show()
            return
        }
        if (sorted.size == 1) {
            val h = sorted.first().key
            val tag = "${formatResolution(h)} (Only available)"
            showList(act, "Video Quality", listOf(tag), 0) {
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
            labels.add(formatResolution(h))
            opts.add(tr.first to tr.second)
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
            val sp = SPEEDS[i]
            player?.setPlaybackSpeed(sp)
            onSelected(sp, labels[i])
        }
    }

    fun showTracks(act: AppCompatActivity, player: ExoPlayer?, type: Int, title: String, onPicked: (String) -> Unit) {
        val p = player ?: return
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
        if (list.isEmpty()) {
            Toast.makeText(act, "No $title tracks available", Toast.LENGTH_SHORT).show()
            return
        }
        showList(act, title, list.map { it.first }, cur) { idx ->
            val sel = list[idx].second
            val b = p.trackSelectionParameters.buildUpon().clearOverridesOfType(type)
            if (sel == null) b.setTrackTypeDisabled(type, true)
            else b.setTrackTypeDisabled(type, false).addOverride(TrackSelectionOverride(sel.first.mediaTrackGroup, sel.second))
            p.trackSelectionParameters = b.build()
            onPicked("$title: ${list[idx].first}")
        }
    }

    private fun showList(act: AppCompatActivity, title: String, items: List<String>, cur: Int, onPick: (Int) -> Unit) {
        fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), act.resources.displayMetrics).roundToInt()
        val dm = act.resources.displayMetrics
        val maxW = minOf((dm.widthPixels * 0.72f).toInt(), dp(360))
        val maxH = (dm.heightPixels * 0.78f).toInt()

        val dlg = Dialog(act)
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE)

        val card = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(0xF514141A.toInt())
                cornerRadius = dp(14).toFloat()
                setStroke(dp(1), 0x2EFFFFFF)
            }
            setPadding(dp(16), dp(14), dp(16), dp(10))
        }

        val header = TextView(act).apply {
            text = title; setTextColor(Color.WHITE); setTextSize(TypedValue.COMPLEX_UNIT_SP, 16.5f)
            setTypeface(typeface, Typeface.BOLD); setPadding(dp(4), 0, dp(4), dp(10))
        }
        card.addView(header)

        val listBox = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        items.forEachIndexed { idx, label ->
            val sel = idx == cur
            val row = LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(12), dp(10), dp(12), dp(10))
                background = GradientDrawable().apply {
                    setColor(if (sel) 0x28E50914 else Color.TRANSPARENT)
                    cornerRadius = dp(8).toFloat()
                }
                isFocusable = true
                setOnClickListener { onPick(idx); dlg.dismiss() }
            }
            val txt = TextView(act).apply {
                text = label; setTextColor(if (sel) Color.WHITE else 0xFFC8C8D4.toInt())
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                if (sel) setTypeface(typeface, Typeface.BOLD)
                maxLines = 1; ellipsize = TextUtils.TruncateAt.END
            }
            row.addView(txt, LinearLayout.LayoutParams(0, -2, 1f))
            if (sel) {
                val chk = TextView(act).apply {
                    text = "✓"; setTextColor(0xFFE50914.toInt())
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f); setTypeface(typeface, Typeface.BOLD)
                }
                row.addView(chk)
            }
            listBox.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(2) })
        }

        val scroll = ScrollView(act).apply { isVerticalScrollBarEnabled = true; addView(listBox) }
        val scrollMaxH = (maxH - dp(66)).coerceAtLeast(dp(120))
        val approxContentH = items.size * dp(44) + dp(8)
        card.addView(scroll, LinearLayout.LayoutParams(-1, minOf(approxContentH, scrollMaxH)))

        dlg.setContentView(card)
        dlg.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(maxW, LinearLayout.LayoutParams.WRAP_CONTENT)
            setGravity(Gravity.CENTER)
        }
        dlg.setOnDismissListener {
            WindowInsetsControllerCompat(act.window, act.window.decorView).apply {
                hide(WindowInsetsCompat.Type.systemBars())
                systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        }
        dlg.show()
    }
}

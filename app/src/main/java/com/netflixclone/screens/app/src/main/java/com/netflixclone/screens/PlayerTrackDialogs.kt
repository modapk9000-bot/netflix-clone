package com.netflixclone.screens

import android.app.Dialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.C
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import kotlin.math.roundToInt

@OptIn(UnstableApi::class)
internal object PlayerTrackDialogs {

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
            for (i in 0 until grp.length) if (grp.isTrackSelected(i)) grp.getTrackFormat(i).height.takeIf { it > 0 }?.let { return it }
        }
        return 0
    }

    fun showQuality(act: AppCompatActivity, player: ExoPlayer?, onSelected: (String, String) -> Unit) {
        val p = player ?: return
        val byHeight = linkedMapOf<Int, Triple<Tracks.Group, Int, Int>>()
        p.currentTracks.groups.filter { it.type == C.TRACK_TYPE_VIDEO }.forEach { grp ->
            for (i in 0 until grp.length) {
                if (!grp.isTrackSupported(i)) continue
                val f = grp.getTrackFormat(i); val h = f.height; if (h <= 0) continue
                val br = f.bitrate.coerceAtLeast(0); val prev = byHeight[h]
                if (prev == null || br > prev.third) byHeight[h] = Triple(grp, i, br)
            }
        }
        val sorted = byHeight.entries.sortedByDescending { it.key }
        if (sorted.isEmpty()) {
            val h = activeVideoHeight(p)
            Toast.makeText(act, if (h > 0) "Playing in ${formatResolution(h)}" else "Only default quality available", Toast.LENGTH_SHORT).show()
            return
        }
        if (sorted.size == 1) {
            val h = sorted.first().key
            showList(act, "Video Quality", listOf("${formatResolution(h)} (Only available)"), 0) { onSelected("${h}p", "Quality: ${formatResolution(h)}") }
            return
        }
        val labels = mutableListOf("Auto (Best)"); val opts = mutableListOf<Pair<Tracks.Group, Int>?>(null)
        val hasOv = p.trackSelectionParameters.overrides.values.any { it.type == C.TRACK_TYPE_VIDEO }; var cur = 0
        sorted.forEach { (h, tr) -> if (hasOv && tr.first.isTrackSelected(tr.second)) cur = labels.size; labels.add(formatResolution(h)); opts.add(tr.first to tr.second) }
        showList(act, "Video Quality", labels, cur) { idx ->
            val sel = opts[idx]
            val b = p.trackSelectionParameters.buildUpon().clearOverridesOfType(C.TRACK_TYPE_VIDEO)
            if (sel != null) b.addOverride(TrackSelectionOverride(sel.first.mediaTrackGroup, sel.second))
            p.trackSelectionParameters = b.build()
            onSelected(if (idx == 0) "Auto" else "${sorted[idx - 1].key}p", "Quality: ${labels[idx]}")
        }
    }

    private fun collectTracks(p: ExoPlayer, type: Int): Pair<List<Triple<String, Pair<Tracks.Group, Int>?, String?>>, Int> {
        val list = mutableListOf<Triple<String, Pair<Tracks.Group, Int>?, String?>>()
        val seen = HashSet<String>(); var cur = 0
        if (type == C.TRACK_TYPE_TEXT) list.add(Triple("Off", null, null))
        p.currentTracks.groups.filter { it.type == type }.forEach { grp ->
            for (i in 0 until grp.length) {
                if (!grp.isTrackSupported(i)) continue
                val f = grp.getTrackFormat(i); val clean = PlayerTrackPrefs.cleanTrackLabel(f)
                if (clean.isBlank() || clean.equals("Unknown", true) || !seen.add(clean.lowercase())) continue
                if (grp.isTrackSelected(i)) cur = list.size
                list.add(Triple(clean, grp to i, f.language))
            }
        }
        return list to cur
    }

    fun showAudioAndSubtitles(act: AppCompatActivity, player: ExoPlayer?, onPicked: (Int, String) -> Unit) {
        val p = player ?: return
        val (audios, curA) = collectTracks(p, C.TRACK_TYPE_AUDIO)
        val (subs, curS) = collectTracks(p, C.TRACK_TYPE_TEXT)
        if (audios.isEmpty() && subs.size <= 1) { Toast.makeText(act, "No alternate audio or subtitle tracks", Toast.LENGTH_SHORT).show(); return }
        fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), act.resources.displayMetrics).roundToInt()
        val dm = act.resources.displayMetrics
        val dlg = Dialog(act).apply { requestWindowFeature(Window.FEATURE_NO_TITLE) }
        val card = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply { setColor(0xF714141C.toInt()); cornerRadius = dp(16).toFloat(); setStroke(dp(1), 0x33FFFFFF) }
            setPadding(dp(18), dp(14), dp(18), dp(14))
        }
        card.addView(headerRow(act, "Audio & Subtitles") { dlg.dismiss() })
        val cols = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
        val maxScrollH = ((dm.heightPixels * 0.72f).toInt() - dp(86)).coerceAtLeast(dp(104))

        fun buildCol(title: String, items: List<Triple<String, Pair<Tracks.Group, Int>?, String?>>, cur: Int, type: Int): LinearLayout {
            val col = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
            col.addView(TextView(act).apply { text = title; setTextColor(0xFFB4B4C2.toInt()); setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f); setTypeface(typeface, Typeface.BOLD); setPadding(dp(4), 0, dp(4), dp(6)) })
            val box = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
            if (items.isEmpty()) box.addView(TextView(act).apply { text = "Default"; setTextColor(0xFF8E8E98.toInt()); setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f); setPadding(dp(10), dp(8), dp(10), dp(8)) })
            else items.forEachIndexed { idx, (lbl, target, lang) ->
                box.addView(optionRow(act, lbl, idx == cur) {
                    val b = p.trackSelectionParameters.buildUpon().clearOverridesOfType(type)
                    if (target == null) b.setTrackTypeDisabled(type, true)
                    else b.setTrackTypeDisabled(type, false).addOverride(TrackSelectionOverride(target.first.mediaTrackGroup, target.second))
                    p.trackSelectionParameters = b.build()
                    PlayerTrackPrefs.save(act, type, if (target == null) null else lbl, lang)
                    onPicked(type, "$title: $lbl"); dlg.dismiss()
                }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(2) })
            }
            col.addView(ScrollView(act).apply { isVerticalScrollBarEnabled = true; addView(box) }, LinearLayout.LayoutParams(-1, minOf(items.size.coerceAtLeast(1) * dp(44) + dp(8), maxScrollH)))
            return col
        }

        cols.addView(buildCol("Audio", audios, curA, C.TRACK_TYPE_AUDIO), LinearLayout.LayoutParams(0, -2, 1f))
        cols.addView(View(act).apply { setBackgroundColor(0x22FFFFFF) }, LinearLayout.LayoutParams(dp(1), -1).apply { setMargins(dp(12), dp(4), dp(12), dp(4)) })
        cols.addView(buildCol("Subtitles", subs, curS, C.TRACK_TYPE_TEXT), LinearLayout.LayoutParams(0, -2, 1f))
        card.addView(cols)
        presentDialog(act, dlg, card, minOf((dm.widthPixels * 0.78f).toInt(), dp(540)))
    }

    fun showEpisodes(act: AppCompatActivity, episodes: List<PlayerEpItem>, currentTag: String?, onPick: (PlayerEpItem) -> Unit) {
        if (episodes.isEmpty()) { Toast.makeText(act, "Episodes not loaded yet", Toast.LENGTH_SHORT).show(); return }
        val labels = episodes.map { if (it.tag.equals(currentTag, true)) "${it.label}  (Playing)" else it.label }
        val cur = episodes.indexOfFirst { it.tag.equals(currentTag, true) }.coerceAtLeast(0)
        showList(act, "Episodes", labels, cur) { idx -> episodes[idx].takeUnless { it.tag.equals(currentTag, true) }?.let(onPick) }
    }

    private fun showList(act: AppCompatActivity, title: String, items: List<String>, cur: Int, onPick: (Int) -> Unit) {
        fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), act.resources.displayMetrics).roundToInt()
        val dm = act.resources.displayMetrics; val dlg = Dialog(act).apply { requestWindowFeature(Window.FEATURE_NO_TITLE) }
        val card = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply { setColor(0xF714141C.toInt()); cornerRadius = dp(16).toFloat(); setStroke(dp(1), 0x33FFFFFF) }
            setPadding(dp(16), dp(14), dp(16), dp(12))
        }
        card.addView(headerRow(act, title) { dlg.dismiss() })
        val listBox = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        items.forEachIndexed { idx, label -> listBox.addView(optionRow(act, label, idx == cur) { onPick(idx); dlg.dismiss() }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(2) }) }
        val maxH = ((dm.heightPixels * 0.72f).toInt() - dp(72)).coerceAtLeast(dp(112))
        card.addView(ScrollView(act).apply { isVerticalScrollBarEnabled = true; addView(listBox) }, LinearLayout.LayoutParams(-1, minOf(items.size * dp(44) + dp(8), maxH)))
        presentDialog(act, dlg, card, minOf((dm.widthPixels * 0.70f).toInt(), dp(400)))
    }

    private fun headerRow(act: AppCompatActivity, title: String, onClose: () -> Unit): LinearLayout {
        fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), act.resources.displayMetrics).roundToInt()
        return LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), 0, 0, dp(10))
            addView(TextView(act).apply {
                text = title; setTextColor(Color.WHITE); setTextSize(TypedValue.COMPLEX_UNIT_SP, 16.5f)
                setTypeface(typeface, Typeface.BOLD); maxLines = 1; ellipsize = TextUtils.TruncateAt.END
            }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(TextView(act).apply {
                text = "✕"; setTextColor(0xFFA8A8B6.toInt()); setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                gravity = Gravity.CENTER; setPadding(dp(10), dp(4), dp(6), dp(4))
                isFocusable = true; setOnClickListener { onClose() }
            })
        }
    }

    private fun optionRow(act: AppCompatActivity, label: String, sel: Boolean, onClick: () -> Unit): LinearLayout {
        fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), act.resources.displayMetrics).roundToInt()
        return LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(12), dp(10), dp(12), dp(10))
            background = GradientDrawable().apply { setColor(if (sel) 0x2AE50914 else Color.TRANSPARENT); cornerRadius = dp(8).toFloat() }
            isFocusable = true; setOnClickListener { onClick() }
            addView(TextView(act).apply { text = label; setTextColor(if (sel) Color.WHITE else 0xFFC8C8D4.toInt()); setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f); if (sel) setTypeface(typeface, Typeface.BOLD); maxLines = 1; ellipsize = TextUtils.TruncateAt.END }, LinearLayout.LayoutParams(0, -2, 1f))
            if (sel) addView(TextView(act).apply { text = "✓"; setTextColor(0xFFE50914.toInt()); setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f); setTypeface(typeface, Typeface.BOLD) })
        }
    }

    private fun presentDialog(act: AppCompatActivity, dlg: Dialog, content: View, widthPx: Int) {
        dlg.setContentView(content)
        dlg.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(widthPx, LinearLayout.LayoutParams.WRAP_CONTENT)
            setGravity(Gravity.CENTER)
            setFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                attributes = attributes.apply { layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES }
            }
            WindowCompat.setDecorFitsSystemWindows(this, false)
            WindowInsetsControllerCompat(this, decorView).apply {
                hide(WindowInsetsCompat.Type.systemBars())
                systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        }
        dlg.setOnDismissListener { PlayerTrackPrefs.hideSystemBars(act) }
        dlg.show()
        dlg.window?.clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
    }
}

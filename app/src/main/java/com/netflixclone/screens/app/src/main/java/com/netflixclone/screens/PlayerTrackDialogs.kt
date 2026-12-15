package com.netflixclone.screens

import android.app.AlertDialog
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.appcompat.app.AppCompatActivity
import androidx.media3.common.C
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import kotlin.math.abs

@OptIn(UnstableApi::class)
internal object PlayerTrackDialogs {
    private val NUM_PREFIX = Regex("^\\d+\\.\\s*")
    private val DUP_SUFFIX = Regex("\\s*\\(\\d+\\)$")
    private val SPEEDS = floatArrayOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)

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
            Toast.makeText(act, "Only default quality available for this stream", Toast.LENGTH_SHORT).show()
            return
        }
        val labels = mutableListOf("Auto (Best)")
        val opts = mutableListOf<Pair<Tracks.Group, Int>?>(null)
        val hasOverride = p.trackSelectionParameters.overrides.values.any { it.type == C.TRACK_TYPE_VIDEO }
        var cur = 0
        sorted.forEach { (h, tr) ->
            val tag = when {
                h >= 2160 -> "${h}p 4K"
                h >= 1080 -> "${h}p Full HD"
                h >= 720 -> "${h}p HD"
                else -> "${h}p"
            }
            if (hasOverride && tr.first.isTrackSelected(tr.second)) cur = labels.size
            labels.add(tag)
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
        AlertDialog.Builder(act, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(title)
            .setSingleChoiceItems(items.toTypedArray(), cur) { d, i -> onPick(i); d.dismiss() }
            .show()
    }
}

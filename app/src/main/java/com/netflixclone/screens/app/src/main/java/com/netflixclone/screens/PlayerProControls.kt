package com.netflixclone.screens

import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.*
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.appcompat.app.AppCompatActivity
import androidx.media3.common.C
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.netflixclone.plugins.WatchHistoryStore
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(UnstableApi::class)
class PlayerProControls(
    private val act: AppCompatActivity,
    private val playerView: PlayerView,
    private val titleBar: View,
    private val getPlayer: () -> ExoPlayer?
) {
    private val audio = act.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val handler = Handler(Looper.getMainLooper())

    private lateinit var hudText: TextView
    private lateinit var proBar: LinearLayout
    private lateinit var unlockBtn: TextView
    private lateinit var speedBtn: TextView
    private lateinit var resizeBtn: TextView

    var isLocked = false
        private set
    var currentSpeed = 1.0f
        private set
    private var resizeIdx = 0
    private var tapAccSec = 0
    private var lastTapAt = 0L

    private val resizeModes = intArrayOf(
        AspectRatioFrameLayout.RESIZE_MODE_FIT,
        AspectRatioFrameLayout.RESIZE_MODE_ZOOM,
        AspectRatioFrameLayout.RESIZE_MODE_FILL
    )
    private val resizeNames = arrayOf("Fit", "Zoom", "Fill")
    private val speedValues = floatArrayOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)

    private val hideHud = Runnable { hudText.visibility = View.GONE; tapAccSec = 0 }
    private val hideUnlock = Runnable { unlockBtn.visibility = View.GONE }

    fun attach(root: FrameLayout) {
        proBar = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            visibility = View.GONE
        }
        val gap = dp(8)
        fun add(v: View) {
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.setMargins(gap / 2, 0, gap / 2, 0)
            proBar.addView(v, lp)
        }
        speedBtn = chip("1.0x") { showSpeedPicker() }
        resizeBtn = chip("Fit") { cycleResize() }
        add(chip("Lock") { setLocked(true) })
        add(speedBtn)
        add(chip("Audio") { showTrackPicker(C.TRACK_TYPE_AUDIO, "Audio") })
        add(chip("Subtitles") { showTrackPicker(C.TRACK_TYPE_TEXT, "Subtitles") })
        add(resizeBtn)

        root.addView(proBar, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.TOP or Gravity.CENTER_HORIZONTAL
        ).apply { topMargin = dp(52) })

        hudText = TextView(act).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            background = pill(0xCC0C0C12.toInt(), 0x55FFFFFF)
            setPadding(dp(18), dp(10), dp(18), dp(10))
            visibility = View.GONE
        }
        root.addView(hudText, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER
        ))

        unlockBtn = TextView(act).apply {
            text = "Screen Locked  •  Tap to Unlock"
            setTextColor(Color.BLACK)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            background = pill(Color.WHITE, Color.WHITE)
            setPadding(dp(18), dp(9), dp(18), dp(9))
            visibility = View.GONE
            setOnClickListener { setLocked(false) }
        }
        root.addView(unlockBtn, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        ).apply { bottomMargin = dp(28) })

        playerView.setShowSubtitleButton(false)
        playerView.setControllerVisibilityListener(
            PlayerView.ControllerVisibilityListener { vis ->
                val show = if (isLocked) View.GONE else vis
                titleBar.visibility = show
                proBar.visibility = show
            }
        )
        setupGestures()
    }

    fun applyToPlayer(player: ExoPlayer) {
        player.setPlaybackSpeed(currentSpeed)
        playerView.resizeMode = resizeModes[resizeIdx]
    }

    fun showHud(msg: String, ms: Long = 900L) {
        hudText.text = msg
        hudText.visibility = View.VISIBLE
        handler.removeCallbacks(hideHud)
        if (ms > 0L) handler.postDelayed(hideHud, ms)
    }

    fun showUnlockPill() {
        unlockBtn.visibility = View.VISIBLE
        handler.removeCallbacks(hideUnlock)
        handler.postDelayed(hideUnlock, 3000L)
    }

    fun destroy() {
        handler.removeCallbacksAndMessages(null)
    }

    private fun setLocked(lock: Boolean) {
        isLocked = lock
        playerView.useController = !lock
        if (lock) {
            playerView.hideController()
            titleBar.visibility = View.GONE
            proBar.visibility = View.GONE
            showUnlockPill()
        } else {
            handler.removeCallbacks(hideUnlock)
            unlockBtn.visibility = View.GONE
            playerView.showController()
            showHud("Unlocked", 900L)
        }
    }

    private fun cycleResize() {
        resizeIdx = (resizeIdx + 1) % resizeModes.size
        playerView.resizeMode = resizeModes[resizeIdx]
        resizeBtn.text = resizeNames[resizeIdx]
        showHud("Screen: ${resizeNames[resizeIdx]}")
    }

    private fun showSpeedPicker() {
        val labels = speedValues.map { "${it}x" }.toTypedArray()
        val cur = speedValues.indexOfFirst { abs(it - currentSpeed) < 0.01f }.coerceAtLeast(0)
        AlertDialog.Builder(act, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Playback Speed")
            .setSingleChoiceItems(labels, cur) { dlg, i ->
                currentSpeed = speedValues[i]
                getPlayer()?.setPlaybackSpeed(currentSpeed)
                speedBtn.text = labels[i]
                showHud("Speed ${labels[i]}")
                dlg.dismiss()
            }.show()
    }

    private fun showTrackPicker(type: Int, title: String) {
        val p = getPlayer() ?: return
        val list = mutableListOf<Pair<String, Pair<Tracks.Group, Int>?>>()
        var cur = 0
        if (type == C.TRACK_TYPE_TEXT) list.add("Off" to null)
        p.currentTracks.groups.filter { it.type == type }.forEach { grp ->
            for (i in 0 until grp.length) {
                if (!grp.isTrackSupported(i)) continue
                val f = grp.getTrackFormat(i)
                val name = f.label?.takeIf { it.isNotBlank() }
                    ?: f.language?.takeIf { it.isNotBlank() && it != "und" }?.uppercase()
                    ?: "Track ${list.size + 1}"
                if (grp.isTrackSelected(i)) cur = list.size
                list.add(name to (grp to i))
            }
        }
        if (list.isEmpty()) {
            Toast.makeText(act, "No $title tracks available", Toast.LENGTH_SHORT).show()
            return
        }
        AlertDialog.Builder(act, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(title)
            .setSingleChoiceItems(list.map { it.first }.toTypedArray(), cur) { dlg, idx ->
                val sel = list[idx].second
                val b = p.trackSelectionParameters.buildUpon().clearOverridesOfType(type)
                if (sel == null) b.setTrackTypeDisabled(type, true)
                else b.setTrackTypeDisabled(type, false).addOverride(TrackSelectionOverride(sel.first.mediaTrackGroup, sel.second))
                p.trackSelectionParameters = b.build()
                showHud("$title: ${list[idx].first}")
                dlg.dismiss()
            }.show()
    }

    private fun setupGestures() {
        val slop = ViewConfiguration.get(act).scaledTouchSlop
        val edge = dp(56).toFloat()
        var downX = 0f; var downY = 0f
        var mode = 0 // 0=none, 1=bright, 2=vol, 3=seek
        var sBright = 0.5f; var sVol = 0; var sPos = 0L; var seekTo = -1L

        val detector = GestureDetector(act, object : GestureDetector.SimpleOnGestureListener() {
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                if (isLocked) showUnlockPill()
                else if (playerView.isControllerFullyVisible) playerView.hideController()
                else playerView.showController()
                return true
            }

            override fun onDoubleTap(e: MotionEvent): Boolean {
                if (isLocked) return true
                val p = getPlayer() ?: return true
                val fwd = e.x >= playerView.width / 2f
                val step = if (fwd) 10_000L else -10_000L
                val dur = p.duration.takeIf { it > 0L } ?: Long.MAX_VALUE
                p.seekTo((p.currentPosition + step).coerceIn(0L, dur))
                val now = System.currentTimeMillis()
                tapAccSec = if (now - lastTapAt < 1000L && ((fwd && tapAccSec > 0) || (!fwd && tapAccSec < 0))) {
                    tapAccSec + if (fwd) 10 else -10
                } else if (fwd) 10 else -10
                lastTapAt = now
                showHud(if (tapAccSec > 0) "+${tapAccSec}s »" else "« ${tapAccSec}s", 850L)
                return true
            }
        })

        playerView.setOnTouchListener { v, ev ->
            val w = v.width.coerceAtLeast(1).toFloat()
            val h = v.height.coerceAtLeast(1).toFloat()
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = ev.x; downY = ev.y; mode = 0; seekTo = -1L
                    sBright = act.window.attributes.screenBrightness.let { if (it in 0f..1f) it else 0.5f }
                    sVol = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
                    sPos = getPlayer()?.currentPosition ?: 0L
                    detector.onTouchEvent(ev)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (isLocked) return@setOnTouchListener true
                    val dx = ev.x - downX; val dy = ev.y - downY
                    if (mode == 0 && (abs(dx) > slop || abs(dy) > slop) && downY > edge && downY < h - edge) {
                        mode = when {
                            abs(dx) > abs(dy) * 1.25f -> 3
                            downX < w / 2f -> 1
                            else -> 2
                        }
                    }
                    when (mode) {
                        1 -> {
                            val nb = (sBright - dy / (h * 0.65f)).coerceIn(0.02f, 1f)
                            act.window.attributes = act.window.attributes.apply { screenBrightness = nb }
                            showHud("Brightness ${(nb * 100).roundToInt()}%", 0L)
                        }
                        2 -> {
                            val maxV = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                            val nv = (sVol - (dy / (h * 0.65f)) * maxV).roundToInt().coerceIn(0, maxV)
                            audio.setStreamVolume(AudioManager.STREAM_MUSIC, nv, 0)
                            showHud("Volume ${(nv * 100 / maxV)}%", 0L)
                        }
                        3 -> {
                            val dur = getPlayer()?.duration?.takeIf { it > 0L } ?: 0L
                            val delta = ((dx / w) * 90_000f).toLong()
                            seekTo = (sPos + delta).coerceIn(0L, if (dur > 0L) dur else Long.MAX_VALUE)
                            val sign = if (delta >= 0L) "+" else "-"
                            showHud("$sign${WatchHistoryStore.formatTime(abs(delta))}  •  ${WatchHistoryStore.formatTime(seekTo)}", 0L)
                        }
                        else -> detector.onTouchEvent(ev)
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (mode == 3 && seekTo >= 0L) {
                        getPlayer()?.seekTo(seekTo); handler.postDelayed(hideHud, 500L)
                    } else if (mode == 1 || mode == 2) {
                        handler.postDelayed(hideHud, 500L)
                    } else detector.onTouchEvent(ev)
                    mode = 0; seekTo = -1L
                    true
                }
                else -> detector.onTouchEvent(ev)
            }
        }
    }

    private fun dp(v: Int): Int = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), act.resources.displayMetrics
    ).roundToInt()

    private fun pill(bg: Int, stroke: Int = 0x44FFFFFF): GradientDrawable = GradientDrawable().apply {
        setColor(bg); cornerRadius = dp(18).toFloat(); setStroke(dp(1), stroke)
    }

    private fun chip(label: String, onClick: () -> Unit): TextView = TextView(act).apply {
        text = label
        setTextColor(Color.WHITE)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
        background = pill(0xAA14141C.toInt())
        setPadding(dp(12), dp(6), dp(12), dp(6))
        setOnClickListener { onClick(); playerView.showController() }
    }
}

package com.netflixclone.screens

import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.TypedValue
import android.view.*
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.appcompat.app.AppCompatActivity
import androidx.media3.common.*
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
    private val getPlayer: () -> ExoPlayer?,
    private val onNextEpisode: () -> Unit = {}
) {
    private val audio = act.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val handler = Handler(Looper.getMainLooper())

    private lateinit var hudText: TextView
    private lateinit var proBar: LinearLayout
    private lateinit var unlockBtn: TextView
    private lateinit var speedBtn: TextView
    private lateinit var resizeBtn: TextView
    private lateinit var nextChip: TextView
    private lateinit var nextCard: LinearLayout
    private lateinit var nextSub: TextView
    private lateinit var nextPlayBtn: TextView

    var isLocked = false; private set
    var currentSpeed = 1.0f; private set
    private var resizeIdx = 0; private var tapSec = 0; private var lastTap = 0L
    private var nextLabel: String? = null; private var nextDismissed = false
    private var cdSec = 0; private var cdRunning = false

    private val resizeModes = intArrayOf(AspectRatioFrameLayout.RESIZE_MODE_FIT, AspectRatioFrameLayout.RESIZE_MODE_ZOOM, AspectRatioFrameLayout.RESIZE_MODE_FILL)
    private val resizeNames = arrayOf("Fit", "Zoom", "Fill")
    private val speeds = floatArrayOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)

    private val hideHud = Runnable { hudText.visibility = View.GONE; tapSec = 0 }
    private val hideUnlock = Runnable { unlockBtn.visibility = View.GONE }

    private val cdTick = object : Runnable {
        override fun run() {
            if (!cdRunning || nextLabel == null) return
            if (cdSec <= 0) { cancelNextCountdown(false); onNextEpisode(); return }
            nextPlayBtn.text = "▶  Next (${cdSec}s)"; cdSec--
            handler.postDelayed(this, 1000L)
        }
    }

    private val creditsWatcher = object : Runnable {
        override fun run() {
            val p = getPlayer()
            if (p != null && nextLabel != null && !isLocked && !nextDismissed && !cdRunning) {
                val dur = p.duration; val pos = p.currentPosition
                if (dur > 60_000L && pos > 0L && (dur - pos) in 1L..20_000L) showNextPrompt(false)
                else if (nextCard.visibility == View.VISIBLE && dur > 60_000L && (dur - pos) > 22_000L) nextCard.visibility = View.GONE
            }
            handler.postDelayed(this, 1000L)
        }
    }

    fun attach(root: FrameLayout) {
        proBar = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; visibility = View.GONE }
        val g = dp(6)
        fun add(v: View) { proBar.addView(v, LinearLayout.LayoutParams(-2, -2).apply { setMargins(g / 2, 0, g / 2, 0) }) }
        speedBtn = chip("1.0x") { showSpeedPicker() }
        resizeBtn = chip("Fit") { cycleResize() }
        nextChip = chip("Next Ep »") { cancelNextCountdown(false); onNextEpisode() }.apply { visibility = View.GONE; background = pill(0xCCE50914.toInt(), 0x66FFFFFF) }
        add(chip("Lock") { setLocked(true) }); add(speedBtn); add(chip("Audio") { showTrackPicker(C.TRACK_TYPE_AUDIO, "Audio") })
        add(chip("Subtitles") { showTrackPicker(C.TRACK_TYPE_TEXT, "Subtitles") }); add(resizeBtn); add(nextChip)
        root.addView(proBar, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = dp(50) })

        hudText = tv("", 16f, Color.WHITE).apply { background = pill(0xCC0C0C12.toInt(), 0x55FFFFFF); setPadding(dp(18), dp(10), dp(18), dp(10)); visibility = View.GONE }
        root.addView(hudText, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))

        unlockBtn = tv("Screen Locked  •  Tap to Unlock", 13.5f, Color.BLACK).apply {
            background = pill(Color.WHITE, Color.WHITE); setPadding(dp(18), dp(9), dp(18), dp(9)); visibility = View.GONE; setOnClickListener { setLocked(false) }
        }
        root.addView(unlockBtn, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = dp(28) })

        buildNextCard(root)
        playerView.setShowSubtitleButton(false)
        playerView.setControllerVisibilityListener(PlayerView.ControllerVisibilityListener { vis ->
            val s = if (isLocked) View.GONE else vis; titleBar.visibility = s; proBar.visibility = s
        })
        setupGestures(); handler.postDelayed(creditsWatcher, 1000L)
    }

    private fun buildNextCard(root: FrameLayout) {
        nextCard = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; background = pill(0xE612121A.toInt(), 0x44FFFFFF, 12); setPadding(dp(14), dp(12), dp(14), dp(12)); visibility = View.GONE }
        nextSub = tv("", 13.5f, Color.WHITE, true).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END; setPadding(0, dp(2), 0, dp(10)) }
        nextPlayBtn = tv("▶  Next Episode", 13f, Color.BLACK, true).apply {
            background = pill(Color.WHITE, Color.WHITE, 8); setPadding(dp(14), dp(8), dp(14), dp(8)); isFocusable = true; setOnClickListener { cancelNextCountdown(false); onNextEpisode() }
        }
        val cancelBtn = tv("Cancel", 12.5f, Color.WHITE).apply {
            background = pill(0xFF282834.toInt(), 0x33FFFFFF, 8); setPadding(dp(12), dp(8), dp(12), dp(8)); isFocusable = true; setOnClickListener { cancelNextCountdown(true) }
        }
        val row = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; addView(nextPlayBtn); addView(cancelBtn, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dp(8) }) }
        nextCard.addView(tv("UP NEXT", 10.5f, 0xFFE50914.toInt(), true)); nextCard.addView(nextSub); nextCard.addView(row)
        root.addView(nextCard, FrameLayout.LayoutParams(dp(250), -2, Gravity.BOTTOM or Gravity.END).apply { rightMargin = dp(20); bottomMargin = dp(76) })
    }

    fun isNextCardVisible() = ::nextCard.isInitialized && nextCard.visibility == View.VISIBLE

    fun setNextEpisodeLabel(label: String?) {
        nextLabel = label?.takeIf { it.isNotBlank() }; nextDismissed = false; cancelNextCountdown(false)
        nextChip.visibility = if (nextLabel != null) View.VISIBLE else View.GONE
        nextSub.text = nextLabel.orEmpty()
    }

    fun onPlaybackEnded() {
        if (nextLabel == null) return
        if (isLocked) setLocked(false)
        nextDismissed = false; showNextPrompt(true)
    }

    private fun showNextPrompt(countdown: Boolean) {
        nextSub.text = nextLabel ?: return; nextCard.visibility = View.VISIBLE
        if (countdown) { cdRunning = true; cdSec = 5; handler.removeCallbacks(cdTick); handler.post(cdTick) }
        else nextPlayBtn.text = "▶  Next Episode"
    }

    fun cancelNextCountdown(dismiss: Boolean) {
        cdRunning = false; handler.removeCallbacks(cdTick)
        if (::nextCard.isInitialized) nextCard.visibility = View.GONE
        if (dismiss) nextDismissed = true
    }

    fun applyToPlayer(p: ExoPlayer) { p.setPlaybackSpeed(currentSpeed); playerView.resizeMode = resizeModes[resizeIdx] }
    fun showHud(msg: String, ms: Long = 900L) { hudText.text = msg; hudText.visibility = View.VISIBLE; handler.removeCallbacks(hideHud); if (ms > 0L) handler.postDelayed(hideHud, ms) }
    fun showUnlockPill() { unlockBtn.visibility = View.VISIBLE; handler.removeCallbacks(hideUnlock); handler.postDelayed(hideUnlock, 3000L) }
    fun destroy() { cdRunning = false; handler.removeCallbacksAndMessages(null) }

    private fun setLocked(lock: Boolean) {
        isLocked = lock; playerView.useController = !lock
        if (lock) { playerView.hideController(); titleBar.visibility = View.GONE; proBar.visibility = View.GONE; nextCard.visibility = View.GONE; showUnlockPill() }
        else { handler.removeCallbacks(hideUnlock); unlockBtn.visibility = View.GONE; playerView.showController(); showHud("Unlocked", 900L) }
    }

    private fun cycleResize() { resizeIdx = (resizeIdx + 1) % resizeModes.size; playerView.resizeMode = resizeModes[resizeIdx]; resizeBtn.text = resizeNames[resizeIdx]; showHud("Screen: ${resizeNames[resizeIdx]}") }

    private fun showSpeedPicker() {
        val labels = speeds.map { "${it}x" }.toTypedArray()
        val cur = speeds.indexOfFirst { abs(it - currentSpeed) < 0.01f }.coerceAtLeast(0)
        AlertDialog.Builder(act, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle("Playback Speed")
            .setSingleChoiceItems(labels, cur) { d, i -> currentSpeed = speeds[i]; getPlayer()?.setPlaybackSpeed(currentSpeed); speedBtn.text = labels[i]; showHud("Speed ${labels[i]}"); d.dismiss() }.show()
    }

    private fun showTrackPicker(type: Int, title: String) {
        val p = getPlayer() ?: return
        val list = mutableListOf<Pair<String, Pair<Tracks.Group, Int>?>>(); var cur = 0
        if (type == C.TRACK_TYPE_TEXT) list.add("Off" to null)
        p.currentTracks.groups.filter { it.type == type }.forEach { grp ->
            for (i in 0 until grp.length) {
                if (!grp.isTrackSupported(i)) continue
                val f = grp.getTrackFormat(i)
                val name = f.label?.takeIf { it.isNotBlank() } ?: f.language?.takeIf { it.isNotBlank() && it != "und" }?.uppercase() ?: "Track ${list.size + 1}"
                if (grp.isTrackSelected(i)) cur = list.size
                list.add(name to (grp to i))
            }
        }
        if (list.isEmpty()) { Toast.makeText(act, "No $title tracks available", Toast.LENGTH_SHORT).show(); return }
        AlertDialog.Builder(act, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle(title)
            .setSingleChoiceItems(list.map { it.first }.toTypedArray(), cur) { d, idx ->
                val sel = list[idx].second; val b = p.trackSelectionParameters.buildUpon().clearOverridesOfType(type)
                if (sel == null) b.setTrackTypeDisabled(type, true) else b.setTrackTypeDisabled(type, false).addOverride(TrackSelectionOverride(sel.first.mediaTrackGroup, sel.second))
                p.trackSelectionParameters = b.build(); showHud("$title: ${list[idx].first}"); d.dismiss()
            }.show()
    }

    private fun setupGestures() {
        val slop = ViewConfiguration.get(act).scaledTouchSlop; val edge = dp(56).toFloat()
        var downX = 0f; var downY = 0f; var mode = 0; var sBright = 0.5f; var sVol = 0; var sPos = 0L; var seekTo = -1L

        val det = GestureDetector(act, object : GestureDetector.SimpleOnGestureListener() {
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                if (isLocked) showUnlockPill() else if (playerView.isControllerFullyVisible) playerView.hideController() else playerView.showController(); return true
            }
            override fun onDoubleTap(e: MotionEvent): Boolean {
                if (isLocked) return true; val p = getPlayer() ?: return true
                val fwd = e.x >= playerView.width / 2f; val dur = p.duration.takeIf { it > 0L } ?: Long.MAX_VALUE
                p.seekTo((p.currentPosition + if (fwd) 10_000L else -10_000L).coerceIn(0L, dur))
                val now = System.currentTimeMillis()
                tapSec = if (now - lastTap < 1000L && ((fwd && tapSec > 0) || (!fwd && tapSec < 0))) tapSec + if (fwd) 10 else -10 else if (fwd) 10 else -10
                lastTap = now; showHud(if (tapSec > 0) "+${tapSec}s »" else "« ${tapSec}s", 850L); return true
            }
        })

        playerView.setOnTouchListener { v, ev ->
            val w = v.width.coerceAtLeast(1).toFloat(); val h = v.height.coerceAtLeast(1).toFloat()
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = ev.x; downY = ev.y; mode = 0; seekTo = -1L
                    sBright = act.window.attributes.screenBrightness.let { if (it in 0f..1f) it else 0.5f }
                    sVol = audio.getStreamVolume(AudioManager.STREAM_MUSIC); sPos = getPlayer()?.currentPosition ?: 0L; det.onTouchEvent(ev); true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (isLocked) return@setOnTouchListener true
                    val dx = ev.x - downX; val dy = ev.y - downY
                    if (mode == 0 && (abs(dx) > slop || abs(dy) > slop) && downY > edge && downY < h - edge) mode = when { abs(dx) > abs(dy) * 1.25f -> 3; downX < w / 2f -> 1; else -> 2 }
                    when (mode) {
                        1 -> { val nb = (sBright - dy / (h * 0.65f)).coerceIn(0.02f, 1f); act.window.attributes = act.window.attributes.apply { screenBrightness = nb }; showHud("Brightness ${(nb * 100).roundToInt()}%", 0L) }
                        2 -> { val maxV = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1); val nv = (sVol - (dy / (h * 0.65f)) * maxV).roundToInt().coerceIn(0, maxV); audio.setStreamVolume(AudioManager.STREAM_MUSIC, nv, 0); showHud("Volume ${(nv * 100 / maxV)}%", 0L) }
                        3 -> { val dur = getPlayer()?.duration?.takeIf { it > 0L } ?: 0L; val d = ((dx / w) * 90_000f).toLong(); seekTo = (sPos + d).coerceIn(0L, if (dur > 0L) dur else Long.MAX_VALUE); showHud("${if (d >= 0L) "+" else "-"}${WatchHistoryStore.formatTime(abs(d))}  •  ${WatchHistoryStore.formatTime(seekTo)}", 0L) }
                        else -> det.onTouchEvent(ev)
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (mode == 3 && seekTo >= 0L) { getPlayer()?.seekTo(seekTo); handler.postDelayed(hideHud, 500L) }
                    else if (mode == 1 || mode == 2) handler.postDelayed(hideHud, 500L) else det.onTouchEvent(ev)
                    mode = 0; seekTo = -1L; true
                }
                else -> det.onTouchEvent(ev)
            }
        }
    }

    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), act.resources.displayMetrics).roundToInt()
    private fun pill(bg: Int, stroke: Int = 0x44FFFFFF, rDp: Int = 18) = GradientDrawable().apply { setColor(bg); cornerRadius = dp(rDp).toFloat(); setStroke(dp(1), stroke) }
    private fun tv(txt: String, sp: Float, col: Int, bold: Boolean = false) = TextView(act).apply { text = txt; setTextColor(col); setTextSize(TypedValue.COMPLEX_UNIT_SP, sp); if (bold) setTypeface(typeface, Typeface.BOLD) }
    private fun chip(label: String, onClick: () -> Unit) = tv(label, 12.5f, Color.WHITE).apply { background = pill(0xAA14141C.toInt()); setPadding(dp(11), dp(6), dp(11), dp(6)); setOnClickListener { onClick(); playerView.showController() } }
}

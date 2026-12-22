package com.netflixclone.plugins

import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import com.netflixclone.data.DemoData
import com.netflixclone.data_models.Media
import com.netflixclone.extensions.toMediaBsData
import com.netflixclone.screens.MediaDetailsBottomSheet
import com.netflixclone.screens.PlayerActivity
import com.netflixclone.screens.PluginDetailsActivity
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

private val FEED_PLAY_BUSY = AtomicBoolean(false)
private val EP_TAG_RX = Regex("S(\\d+)\\s*E(\\d+)", RegexOption.IGNORE_CASE)

private fun mediaTriple(media: Media): Triple<Int, String, String?> = when (media) {
    is Media.Movie -> Triple(media.id, media.title, media.posterPath)
    is Media.Tv -> Triple(media.id, media.name, media.posterPath)
    else -> Triple(0, "", null)
}

fun handleFeedPlayClick(activity: FragmentActivity, media: Media) {
    val (id, rawTitle, rawPoster) = mediaTriple(media)
    val apiName = PluginRepository.getCachedItem(id)?.apiName
    val safeTitle = rawTitle.takeIf { PluginRepository.isRealTitle(it, apiName) } ?: "Nightflix"

    if (id == 0 || !PluginRepository.isPluginMedia(id)) {
        PlayerActivity.start(activity, title = safeTitle, streamUrl = DemoData.getStreamUrlForMedia(id, safeTitle))
        return
    }

    // Play local completed download immediately when offline
    if (!PluginRepository.isDeviceOnline(activity)) {
        val local = DownloadStore.getCompleted(activity).firstOrNull { it.mediaId == id }
        if (local != null) {
            val lbl = if (!local.episodeLabel.isNullOrBlank()) "${local.title} ${local.episodeLabel}" else local.title
            PlayerActivity.start(
                activity, lbl, Uri.fromFile(File(local.localPath)).toString(),
                mediaId = local.mediaId, episodeLabel = local.episodeLabel,
                posterUrl = local.posterUrl, isSeries = local.isSeries
            )
        } else {
            Toast.makeText(activity, "You're offline — connect to stream or check Downloads", Toast.LENGTH_SHORT).show()
        }
        return
    }

    if (!FEED_PLAY_BUSY.compareAndSet(false, true)) return
    Toast.makeText(activity, "Starting $safeTitle...", Toast.LENGTH_SHORT).show()

    activity.lifecycleScope.launch {
        try {
            val det = PluginRepository.getCachedDetailsOrDisk(activity, id)
                ?: PluginRepository.loadMediaDetails(activity, id, true).getOrNull()
            if (det == null) {
                Toast.makeText(activity, "Couldn't load details", Toast.LENGTH_SHORT).show()
                PluginDetailsActivity.start(activity, id, safeTitle, rawPoster)
                return@launch
            }

            val resumeEp = WatchHistoryStore.getContinueEntry(activity, id)?.episodeLabel
            val chosenEp = if (det.isSeries && det.episodes.isNotEmpty()) {
                val match = resumeEp?.let { EP_TAG_RX.find(it) }
                val resumed = if (match != null) {
                    val rs = match.groupValues[1].toIntOrNull()
                    val re = match.groupValues[2].toIntOrNull()
                    det.episodes.firstOrNull { (it.season ?: 1) == rs && it.episode == re }
                } else null
                resumed ?: det.episodes.minWithOrNull(compareBy({ it.season ?: 1 }, { it.episode ?: Int.MAX_VALUE }))
            } else null

            val targetUrl = if (det.isSeries) chosenEp?.data else det.movieDataUrl
            if (targetUrl.isNullOrBlank()) {
                PluginDetailsActivity.start(activity, id, det.title.ifBlank { safeTitle }, det.posterUrl ?: rawPoster)
                return@launch
            }

            val epTag = chosenEp?.let { "S${it.season ?: 1} E${it.episode ?: 1}" }
            val resolvedTitle = det.title.takeIf { PluginRepository.isRealTitle(it, apiName) } ?: safeTitle
            val playTitle = if (epTag != null) "$resolvedTitle $epTag" else resolvedTitle
            val posterSave = det.posterUrl ?: rawPoster

            PluginRepository.extractPlayableLinks(activity, id, targetUrl).onSuccess { links ->
                val best = links.first()
                PlayerActivity.start(
                    activity, playTitle, best.url,
                    mediaId = id, episodeLabel = epTag, posterUrl = posterSave, isSeries = det.isSeries
                )
            }.onFailure { err ->
                Toast.makeText(activity, err.message ?: "No stream found", Toast.LENGTH_SHORT).show()
                PluginDetailsActivity.start(activity, id, resolvedTitle, posterSave)
            }
        } finally {
            FEED_PLAY_BUSY.set(false)
        }
    }
}

fun handleFeedItemClick(activity: FragmentActivity, media: Media) {
    val (id, rawTitle, rawPoster) = mediaTriple(media)
    if (id != 0 && PluginRepository.isPluginMedia(id)) {
        val apiName = PluginRepository.getCachedItem(id)?.apiName
        val safeTitle = rawTitle.takeIf { PluginRepository.isRealTitle(it, apiName) }.orEmpty()
        PluginDetailsActivity.start(activity, id, safeTitle, rawPoster)
        return
    }
    val bsData = when (media) {
        is Media.Movie -> media.toMediaBsData()
        is Media.Tv -> media.toMediaBsData()
        else -> null
    }
    if (bsData != null) {
        MediaDetailsBottomSheet.newInstance(bsData)
            .show(activity.supportFragmentManager, id.toString())
    }
}

fun showProviderPickerDialog(
    activity: FragmentActivity,
    providers: List<String>,
    selectedProvider: String?,
    onProviderSelected: (String) -> Unit
) {
    val labels = providers.map { name ->
        if (name.equals(selectedProvider, ignoreCase = true)) "$name  ✓" else name
    } + "Manage Extensions..."
    AlertDialog.Builder(activity, android.R.style.Theme_DeviceDefault_Dialog_Alert)
        .setTitle("Switch Source")
        .setItems(labels.toTypedArray()) { _, which ->
            if (which == providers.size) activity.startActivity(Intent(activity, PluginsActivity::class.java))
            else providers.getOrNull(which)?.let(onProviderSelected)
        }
        .setNegativeButton("Cancel", null)
        .show()
}

@Composable
fun BoxScope.PluginFeedOverlay(
    activity: FragmentActivity,
    isTv: Boolean,
    isLoading: Boolean,
    errorMessage: String?,
    providers: List<String>,
    selectedProvider: String?,
    onProviderSelected: (String) -> Unit
) {
    if (isLoading && providers.isNotEmpty()) {
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 14.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(Color(0xE014141C))
                .border(0.6.dp, Color(0x28FFFFFF), RoundedCornerShape(20.dp))
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CircularProgressIndicator(modifier = Modifier.size(14.dp), color = Color(0xFFE50914), strokeWidth = 2.dp)
            Text("Loading ${selectedProvider ?: "catalog"}...", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        }
    } else if (!errorMessage.isNullOrBlank()) {
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 14.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(Color(0xEE2B1418))
                .border(1.dp, Color(0xFFE50914), RoundedCornerShape(20.dp))
                .clickable {
                    AlertDialog.Builder(activity, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                        .setTitle("Source Error")
                        .setMessage(errorMessage)
                        .setPositiveButton("Close", null)
                        .show()
                }
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Source Error (Tap to view)", color = Color(0xFFFF8A8A), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}


package com.netflixclone.plugins

import android.app.AlertDialog
import android.content.Intent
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
import com.netflixclone.data.DemoData
import com.netflixclone.data_models.Media
import com.netflixclone.extensions.toMediaBsData
import com.netflixclone.screens.MediaDetailsBottomSheet
import com.netflixclone.screens.PlayerActivity

fun handleFeedPlayClick(activity: FragmentActivity, media: Media) {
    val (id, title) = when (media) {
        is Media.Movie -> media.id to media.title
        is Media.Tv -> media.id to media.name
        else -> 0 to "Nightflix"
    }
    if (PluginRepository.isPluginMedia(id)) {
        val bsData = when (media) {
            is Media.Movie -> media.toMediaBsData()
            is Media.Tv -> media.toMediaBsData()
            else -> null
        }
        if (bsData != null) {
            MediaDetailsBottomSheet.newInstance(bsData, autoPlay = true)
                .show(activity.supportFragmentManager, id.toString())
        }
    } else {
        PlayerActivity.start(activity, title = title, streamUrl = DemoData.getStreamUrlForMedia(id, title))
    }
}

fun handleFeedItemClick(activity: FragmentActivity, media: Media) {
    val bsData = when (media) {
        is Media.Movie -> media.toMediaBsData()
        is Media.Tv -> media.toMediaBsData()
        else -> null
    }
    val id = when (media) {
        is Media.Movie -> media.id
        is Media.Tv -> media.id
        else -> 0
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


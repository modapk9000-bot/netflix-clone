package com.netflixclone.plugins

import android.app.AlertDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.List
import androidx.compose.material.ripple.rememberRipple
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
    var switcherFocused by remember { mutableStateOf(false) }

    if (isLoading && providers.isNotEmpty()) {
        Row(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = if (isTv) 36.dp else 16.dp, bottom = 18.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xDD181822))
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CircularProgressIndicator(modifier = Modifier.size(14.dp), color = Color(0xFFE50914), strokeWidth = 2.dp)
            Text("Loading ${selectedProvider ?: "plugin"}...", color = Color.White, fontSize = 12.sp)
        }
    } else if (!errorMessage.isNullOrBlank()) {
        Row(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = if (isTv) 36.dp else 16.dp, bottom = 18.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xEE2B1418))
                .border(1.dp, Color(0xFFE50914), RoundedCornerShape(14.dp))
                .clickable {
                    AlertDialog.Builder(activity, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                        .setTitle("Plugin Load Details")
                        .setMessage(errorMessage)
                        .setPositiveButton("Close", null)
                        .show()
                }
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Plugin Error (Tap to view)", color = Color(0xFFFF8A8A), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
    }

    if (providers.isNotEmpty()) {
        Row(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = if (isTv) 36.dp else 16.dp, bottom = 16.dp)
                .height(44.dp)
                .graphicsLayer {
                    val scale = if (switcherFocused) 1.06f else 1f
                    scaleX = scale
                    scaleY = scale
                }
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xF01C1C26))
                .border(
                    width = if (switcherFocused) 2.dp else 1.dp,
                    color = if (switcherFocused) Color.White else Color.White.copy(alpha = 0.22f),
                    shape = RoundedCornerShape(14.dp)
                )
                .onFocusChanged { switcherFocused = it.isFocused }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = if (isTv) null else rememberRipple(bounded = true),
                    onClick = {
                        val labels = providers.map { name ->
                            if (name.equals(selectedProvider, ignoreCase = true)) "$name (Active)" else name
                        }.toTypedArray()
                        AlertDialog.Builder(activity, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                            .setTitle("Select Source Provider")
                            .setItems(labels) { _, which ->
                                providers.getOrNull(which)?.let(onProviderSelected)
                            }
                            .setNegativeButton("Cancel", null)
                            .show()
                    }
                )
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(Icons.Filled.List, contentDescription = "Switch Provider", tint = Color.White, modifier = Modifier.size(18.dp))
            Text(
                text = selectedProvider ?: providers.first(),
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

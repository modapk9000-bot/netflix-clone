package com.netflixclone.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import coil.compose.AsyncImage
import com.netflixclone.data_models.Media
import com.netflixclone.plugins.*

@Composable
internal fun NotificationsSheet(act: FragmentActivity, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val items = remember { PluginRepository.getPopularCachedItems(14) }
    val itemIds = remember(items) {
        items.mapNotNull { m -> when (m) { is Media.Movie -> m.id; is Media.Tv -> m.id; else -> null }?.takeIf { it != 0 } }
    }
    val metaVer = PluginRepository.metaVersion
    val readVer = NotificationReadStore.version
    val profileId = ProfileStore.activeProfile.id
    val unreadCnt = remember(itemIds, readVer, profileId) { NotificationReadStore.unreadCount(act, itemIds) }

    LaunchedEffect(itemIds) {
        if (itemIds.isNotEmpty()) PluginRepository.prefillMissingMeta(act, itemIds)
    }

    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 14.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(38.dp).clip(CircleShape).clickable(onClick = onClose), Alignment.Center) {
                    Icon(Icons.Filled.ArrowBack, "Back", tint = Color.White, modifier = Modifier.size(22.dp))
                }
                Spacer(Modifier.width(10.dp))
                Text("Notifications", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                if (unreadCnt > 0) {
                    Text(
                        "$unreadCnt new", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(start = 10.dp).clip(RoundedCornerShape(10.dp)).background(NightflixColors.Accent).padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
            }
            if (unreadCnt > 0) {
                Text(
                    "Mark all read", color = Color(0xFFD0D0DC), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { NotificationReadStore.markAllRead(act, itemIds) }.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }

        if (items.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(32.dp), Alignment.Center) {
                Text("No titles cached yet. Browse Home to load updates.", color = Color(0xFF8E8E9A), fontSize = 14.sp)
            }
        } else {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(items, key = { m -> "nt_${when (m) { is Media.Movie -> m.id; is Media.Tv -> m.id; else -> 0 }}" }) { m ->
                    val (id, rawT, poster) = when (m) {
                        is Media.Movie -> Triple(m.id, m.title, m.posterPath)
                        is Media.Tv -> Triple(m.id, m.name, m.posterPath)
                        else -> Triple(0, "", null)
                    }
                    val apiName = remember(id) { PluginRepository.getCachedItem(id)?.apiName }
                    val qm = remember(id, metaVer) { PluginRepository.getQuickMeta(act, id) }
                    val isRead = remember(id, readVer, profileId) { NotificationReadStore.isRead(act, id) }
                    val realTitle = qm?.title?.takeIf { PluginRepository.isRealTitle(it, apiName) }
                        ?: rawT.takeIf { PluginRepository.isRealTitle(it, apiName) }
                    val thumb = PluginRepository.toBackdropUrl(qm?.backdropUrl ?: poster) ?: poster
                    val isSeries = qm?.isSeries ?: (m is Media.Tv)
                    val metaLine = listOfNotNull(
                        if (isSeries) "SERIES" else "FILM",
                        qm?.year?.toString(),
                        qm?.ratingText?.let { "★ $it" },
                        apiName?.takeIf { it.isNotBlank() }
                    ).joinToString("  •  ")
                    var f by remember { mutableStateOf(false) }

                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                            .background(if (isRead) NightflixColors.Surface else NightflixColors.SurfaceElevated)
                            .border(if (f) 1.5.dp else 0.6.dp, if (f) Color.White else if (isRead) Color(0x14FFFFFF) else Color(0x28FFFFFF), RoundedCornerShape(10.dp))
                            .onFocusChanged { f = it.isFocused }
                            .clickable {
                                NotificationReadStore.markRead(act, id)
                                onClose()
                                PluginDetailsActivity.start(act, id, realTitle.orEmpty(), poster)
                            }.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(Modifier.size(7.dp).clip(CircleShape).background(if (isRead) Color.Transparent else NightflixColors.Accent))
                        Spacer(Modifier.width(8.dp))
                        AsyncImage(
                            rememberSizedImageReq(thumb, 114.dp, 64.dp, allowRgb565 = true, crossfadeMs = 100),
                            realTitle ?: "Catalog update",
                            Modifier.width(114.dp).height(64.dp).clip(RoundedCornerShape(NightflixRadii.Poster)).background(NightflixColors.Control),
                            contentScale = ContentScale.Crop, alignment = BiasAlignment(0f, -0.35f)
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                metaLine, color = if (isRead) Color(0xFF7A7A88) else Color(0xFFB4B4C2),
                                fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                            if (!realTitle.isNullOrBlank()) {
                                Text(
                                    realTitle, color = if (isRead) Color(0xFFB8B8C4) else Color.White,
                                    fontSize = 14.5.sp, fontWeight = if (isRead) FontWeight.Medium else FontWeight.Bold,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp)
                                )
                            } else {
                                Box(Modifier.padding(top = 6.dp, bottom = 2.dp).fillMaxWidth(0.7f).height(13.dp).clip(RoundedCornerShape(4.dp)).background(Color(0xFF262632)))
                            }
                            qm?.plot?.takeIf { it.isNotBlank() }?.let {
                                Text(it, color = Color(0xFF8A8A96), fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

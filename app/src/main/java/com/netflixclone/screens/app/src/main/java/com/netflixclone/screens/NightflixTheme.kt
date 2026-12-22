package com.netflixclone.screens

import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Divider
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

object NightflixColors {
    val Canvas = Color(0xFF000000)
    val Surface = Color(0xFF111116)
    val SurfaceElevated = Color(0xFF171720)
    val Sheet = Color(0xFF15151E)
    val Control = Color(0xFF23232D)
    val Accent = Color(0xFFE50914)
    val AccentDeep = Color(0xFFA80710)
    val Positive = Color(0xFF46D369)
    val Danger = Color(0xFFFF6B6B)
    val TextPrimary = Color(0xFFFFFFFF)
    val TextSecondary = Color(0xFFB4B4C2)
    val TextMuted = Color(0xFF8C8C9A)
    val BorderSubtle = Color(0x1EFFFFFF)
    val BorderStrong = Color(0x36FFFFFF)
    val Scrim = Color(0xBA000000)
}

object NightflixRadii {
    val Poster = 6.dp
    val Card = 10.dp
    val Control = 8.dp
    val SheetTop = 20.dp
    val Dialog = 16.dp
}

@Composable
fun NightflixOptionSheet(
    title: String,
    options: List<String>,
    selectedIndex: Int = -1,
    subtitle: String? = null,
    onDismiss: () -> Unit,
    onSelect: (Int) -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(dismissOnBackPress = true, dismissOnClickOutside = true, usePlatformDefaultWidth = false)
    ) {
        Box(
            Modifier.fillMaxSize()
                .background(NightflixColors.Scrim)
                .clickable(remember { MutableInteractionSource() }, null, onClick = onDismiss),
            Alignment.BottomCenter
        ) {
            Column(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(topStart = NightflixRadii.SheetTop, topEnd = NightflixRadii.SheetTop))
                    .background(NightflixColors.Sheet)
                    .border(0.8.dp, NightflixColors.BorderStrong, RoundedCornerShape(topStart = NightflixRadii.SheetTop, topEnd = NightflixRadii.SheetTop))
                    .clickable(remember { MutableInteractionSource() }, null) {}
                    .navigationBarsPadding()
                    .padding(horizontal = 18.dp, vertical = 14.dp)
            ) {
                Box(
                    Modifier.align(Alignment.CenterHorizontally)
                        .width(40.dp).height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Color(0x44FFFFFF))
                )
                Spacer(Modifier.height(14.dp))
                Text(title, color = NightflixColors.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                if (!subtitle.isNullOrBlank()) {
                    Text(subtitle, color = NightflixColors.TextMuted, fontSize = 12.5.sp, modifier = Modifier.padding(top = 3.dp))
                }
                Spacer(Modifier.height(10.dp))
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    itemsIndexed(options) { idx, label ->
                        val active = idx == selectedIndex
                        Row(
                            Modifier.fillMaxWidth()
                                .clip(RoundedCornerShape(NightflixRadii.Card))
                                .background(if (active) Color(0x1EFFFFFF) else Color.Transparent)
                                .clickable { onSelect(idx) }
                                .padding(horizontal = 12.dp, vertical = 13.dp),
                            Arrangement.SpaceBetween,
                            Alignment.CenterVertically
                        ) {
                            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    Modifier.size(7.dp).clip(CircleShape)
                                        .background(if (active) NightflixColors.Accent else Color(0x33FFFFFF))
                                )
                                Spacer(Modifier.width(12.dp))
                                Text(
                                    label,
                                    color = if (active) NightflixColors.TextPrimary else NightflixColors.TextSecondary,
                                    fontSize = 15.sp,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (active) {
                                Icon(Icons.Filled.Check, "Selected", tint = NightflixColors.Accent, modifier = Modifier.size(19.dp))
                            }
                        }
                        if (idx < options.lastIndex) {
                            Divider(color = Color(0x12FFFFFF), thickness = 0.5.dp)
                        }
                    }
                }
            }
        }
    }
}


package com.netflixclone.screens

import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay

object NightflixDevice {
    @Volatile private var cachedTv: Boolean? = null

    fun isTv(ctx: Context): Boolean {
        cachedTv?.let { return it }
        val app = ctx.applicationContext ?: ctx
        val uiMode = app.resources.configuration.uiMode and Configuration.UI_MODE_TYPE_MASK
        val pm = app.packageManager
        val detected = uiMode == Configuration.UI_MODE_TYPE_TELEVISION ||
            pm.hasSystemFeature(PackageManager.FEATURE_LEANBACK) ||
            pm.hasSystemFeature("amazon.hardware.fire_tv") ||
            (Build.MANUFACTURER.equals("Amazon", ignoreCase = true) && Build.MODEL.startsWith("AFT", ignoreCase = true)) ||
            !pm.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN)
        cachedTv = detected
        return detected
    }
}

@Composable
fun rememberIsTv(): Boolean {
    val ctx = LocalContext.current
    return remember(ctx) { NightflixDevice.isTv(ctx) }
}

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
    val isTv = rememberIsTv()
    val targetIdx = remember(options.size, selectedIndex) {
        if (options.isEmpty()) -1 else selectedIndex.takeIf { it in options.indices } ?: 0
    }
    val initialFocus = remember { FocusRequester() }

    LaunchedEffect(options.size, targetIdx) {
        if (targetIdx >= 0) {
            delay(80L)
            runCatching { initialFocus.requestFocus() }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(dismissOnBackPress = true, dismissOnClickOutside = true, usePlatformDefaultWidth = false)
    ) {
        val sheetShape = if (isTv) RoundedCornerShape(18.dp)
        else RoundedCornerShape(topStart = NightflixRadii.SheetTop, topEnd = NightflixRadii.SheetTop)

        Box(
            Modifier.fillMaxSize()
                .background(NightflixColors.Scrim)
                .pointerInput(Unit) { detectTapGestures { onDismiss() } },
            if (isTv) Alignment.Center else Alignment.BottomCenter
        ) {
            Column(
                Modifier
                    .then(if (isTv) Modifier.widthIn(min = 320.dp, max = 460.dp).padding(24.dp) else Modifier.fillMaxWidth())
                    .clip(sheetShape)
                    .background(NightflixColors.Sheet)
                    .border(0.9.dp, NightflixColors.BorderStrong, sheetShape)
                    .pointerInput(Unit) { detectTapGestures { /* consume touch inside sheet */ } }
                    .navigationBarsPadding()
                    .padding(horizontal = 18.dp, vertical = 14.dp)
            ) {
                if (!isTv) {
                    Box(
                        Modifier.align(Alignment.CenterHorizontally)
                            .width(40.dp).height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(Color(0x44FFFFFF))
                    )
                    Spacer(Modifier.height(14.dp))
                }
                Text(title, color = NightflixColors.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                if (!subtitle.isNullOrBlank()) {
                    Text(subtitle, color = NightflixColors.TextMuted, fontSize = 12.5.sp, modifier = Modifier.padding(top = 3.dp))
                }
                Spacer(Modifier.height(10.dp))
                LazyColumn(Modifier.heightIn(max = if (isTv) 380.dp else 360.dp)) {
                    itemsIndexed(options) { idx, label ->
                        val active = idx == selectedIndex
                        var focused by remember { mutableStateOf(false) }
                        val rowMod = Modifier.fillMaxWidth()
                            .graphicsLayer { val s = if (focused) 1.02f else 1f; scaleX = s; scaleY = s }
                            .clip(RoundedCornerShape(NightflixRadii.Card))
                            .background(
                                when {
                                    focused -> Color(0x30FFFFFF)
                                    active -> Color(0x1EFFFFFF)
                                    else -> Color.Transparent
                                }
                            )
                            .border(
                                if (focused) 2.dp else 0.dp,
                                if (focused) Color.White else Color.Transparent,
                                RoundedCornerShape(NightflixRadii.Card)
                            )
                            .then(if (idx == targetIdx) Modifier.focusRequester(initialFocus) else Modifier)
                            .onFocusChanged { focused = it.isFocused || it.hasFocus }
                            .clickable { onSelect(idx) }
                            .padding(horizontal = 12.dp, vertical = 13.dp)

                        Row(rowMod, Arrangement.SpaceBetween, Alignment.CenterVertically) {
                            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    Modifier.size(7.dp).clip(CircleShape)
                                        .background(if (active || focused) NightflixColors.Accent else Color(0x33FFFFFF))
                                )
                                Spacer(Modifier.width(12.dp))
                                Text(
                                    label,
                                    color = if (active || focused) NightflixColors.TextPrimary else NightflixColors.TextSecondary,
                                    fontSize = 15.sp,
                                    fontWeight = if (active || focused) FontWeight.Bold else FontWeight.Medium,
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


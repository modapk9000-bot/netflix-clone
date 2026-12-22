package com.netflixclone.screens

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import coil.compose.AsyncImage
import com.lagradost.cloudstream3.Episode
import com.netflixclone.data_models.Media
import com.netflixclone.plugins.*

@Composable
fun NetflixSharePlaneIcon(modifier: Modifier = Modifier.size(22.dp)) {
    Canvas(modifier) {
        val w = size.width; val h = size.height
        val p = Path().apply { moveTo(w * 0.08f, h * 0.22f); lineTo(w * 0.92f, h * 0.22f); lineTo(w * 0.44f, h * 0.90f); lineTo(w * 0.36f, h * 0.50f); close() }
        drawPath(p, Color.White, style = Stroke(1.7.dp.toPx(), join = StrokeJoin.Round))
        drawLine(Color.White, Offset(w * 0.36f, h * 0.50f), Offset(w * 0.90f, h * 0.23f), 1.6.dp.toPx(), StrokeCap.Round)
    }
}

@Composable
internal fun DetailsHeroBanner(
    hero: String?, title: String, hasData: Boolean,
    onBack: () -> Unit, onCast: () -> Unit, onPickServer: () -> Unit, onPlay: () -> Unit
) {
    Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color(0xFF121218))) {
        AsyncImage(rememberSizedImageReq(hero, 480.dp, 270.dp, allowRgb565 = true, crossfadeMs = 140), title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = BiasAlignment(0f, -0.35f))
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x78000000), Color.Transparent, Color(0xBB000000), Color.Black))))
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 10.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            HeroCircleBtn(true, onBack) { Icon(Icons.Default.ArrowBack, "Back", tint = Color.White, modifier = Modifier.size(20.dp)) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                HeroCircleBtn(hasData, onPickServer, Modifier.alpha(if (hasData) 1f else 0.35f)) { Icon(Icons.Default.Menu, "Servers", tint = Color.White, modifier = Modifier.size(19.dp)) }
                HeroCircleBtn(true, onCast) { NetflixCastIcon(Modifier.size(18.dp)) }
            }
        }
        if (hasData) {
            var cf by remember { mutableStateOf(false) }
            Box(Modifier.align(Alignment.Center).size(56.dp).graphicsLayer { val s = if (cf) 1.08f else 1f; scaleX = s; scaleY = s }.clip(CircleShape).background(Color(0xAA000000)).border(1.8.dp, if (cf) Color(0xFFE50914) else Color.White, CircleShape).onFocusChanged { cf = it.isFocused }.clickable(onClick = onPlay), Alignment.Center) {
                Icon(Icons.Default.PlayArrow, "Play", tint = Color.White, modifier = Modifier.size(32.dp))
            }
        }
    }
}

@Composable
private fun HeroCircleBtn(enabled: Boolean, onClick: () -> Unit, mod: Modifier = Modifier, content: @Composable () -> Unit) {
    var f by remember { mutableStateOf(false) }
    Box(mod.size(36.dp).graphicsLayer { val s = if (f) 1.08f else 1f; scaleX = s; scaleY = s }.clip(CircleShape).background(Color(0xAA101014)).border(if (f) 1.8.dp else 0.dp, if (f) Color.White else Color.Transparent, CircleShape).onFocusChanged { f = it.isFocused }.clickable(enabled = enabled, onClick = onClick), Alignment.Center) { content() }
}

@Composable
internal fun DetailsSkeletonBlock() {
    val shift by rememberInfiniteTransition().animateFloat(0f, 1000f, infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Restart))
    val shimmer = Brush.linearGradient(listOf(Color(0xFF1D1D25), Color(0xFF323240), Color(0xFF1D1D25)), Offset(shift - 320f, 0f), Offset(shift, 220f))
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(5.dp)).background(shimmer))
        Box(Modifier.fillMaxWidth().height(42.dp).clip(RoundedCornerShape(5.dp)).background(shimmer))
        Spacer(Modifier.height(4.dp))
        Box(Modifier.fillMaxWidth(0.92f).height(14.dp).clip(RoundedCornerShape(4.dp)).background(shimmer))
        Box(Modifier.fillMaxWidth(0.75f).height(14.dp).clip(RoundedCornerShape(4.dp)).background(shimmer))
        Box(Modifier.fillMaxWidth(0.52f).height(14.dp).clip(RoundedCornerShape(4.dp)).background(shimmer))
        Spacer(Modifier.height(10.dp))
        repeat(2) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(124.dp).height(70.dp).clip(RoundedCornerShape(5.dp)).background(shimmer))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.fillMaxWidth(0.7f).height(14.dp).clip(RoundedCornerShape(4.dp)).background(shimmer))
                    Box(Modifier.fillMaxWidth(0.45f).height(12.dp).clip(RoundedCornerShape(4.dp)).background(shimmer))
                }
            }
        }
    }
}

@Composable
internal fun DetailsPlayButtons(
    playText: String, dlText: String, dlState: DownloadState, dlPct: Int, progress: Float?, busy: Boolean,
    onPlay: () -> Unit, onDownload: () -> Unit
) {
    var pf by remember { mutableStateOf(false) }; var df by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(5.dp)).background(Color.White).border(if (pf) 2.5.dp else 0.dp, if (pf) Color(0xFFE50914) else Color.Transparent, RoundedCornerShape(5.dp)).onFocusChanged { pf = it.isFocused }.clickable(enabled = !busy, onClick = onPlay), Arrangement.Center, Alignment.CenterVertically) {
        Icon(Icons.Default.PlayArrow, null, tint = Color.Black, modifier = Modifier.size(23.dp)); Text(playText, color = Color.Black, fontSize = 15.sp, fontWeight = FontWeight.Bold)
    }
    if (progress != null && progress > 0f) Box(Modifier.fillMaxWidth().padding(top = 6.dp).height(3.dp).clip(RoundedCornerShape(2.dp)).background(Color(0xFF2E2E38))) { Box(Modifier.fillMaxHeight().fillMaxWidth(progress).background(Color(0xFFE50914))) }
    Spacer(Modifier.height(8.dp))
    val dlBg = when (dlState) { DownloadState.COMPLETED -> Color(0xFF1E2B22); DownloadState.DOWNLOADING, DownloadState.QUEUED -> Color(0xFF241B22); else -> Color(0xFF26262E) }
    val animPct by animateFloatAsState(if (dlState == DownloadState.DOWNLOADING) (dlPct / 100f).coerceIn(0f, 1f) else 0f, tween(280))
    Box(Modifier.fillMaxWidth().height(42.dp).clip(RoundedCornerShape(5.dp)).background(dlBg).border(if (df) 2.dp else 0.dp, if (df) Color.White else Color.Transparent, RoundedCornerShape(5.dp)).onFocusChanged { df = it.isFocused }.clickable(enabled = !busy, onClick = onDownload)) {
        if (dlState == DownloadState.DOWNLOADING && animPct > 0.01f) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(animPct).background(Color(0x38E50914)))
        }
        Row(Modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterVertically) {
            DlStateIcon(dlState, 19.dp, dlPct); Spacer(Modifier.width(8.dp))
            Text(dlText, color = if (dlState == DownloadState.COMPLETED) Color(0xFF46D369) else Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
internal fun DlStateIcon(st: DownloadState, sz: Dp, pct: Int = 0) {
    when (st) {
        DownloadState.COMPLETED -> {
            var popped by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { popped = true }
            val sc by animateFloatAsState(if (popped) 1f else 0.6f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium))
            Box(Modifier.size(sz + 3.dp).graphicsLayer { scaleX = sc; scaleY = sc }.clip(CircleShape).background(Color(0x2846D369)).border(1.4.dp, Color(0xFF46D369), CircleShape), Alignment.Center) {
                Icon(Icons.Default.Check, "Downloaded", tint = Color(0xFF46D369), modifier = Modifier.size(sz - 4.dp))
            }
        }
        DownloadState.QUEUED -> {
            val pulse by rememberInfiniteTransition().animateFloat(0.35f, 0.95f, infiniteRepeatable(tween(850, easing = FastOutSlowInEasing), RepeatMode.Reverse))
            Canvas(Modifier.size(sz + 2.dp)) {
                val sw = 1.9.dp.toPx(); val pad = sw / 2f
                drawCircle(Color(0xFF9A9AA8).copy(alpha = pulse), style = Stroke(sw), radius = size.minDimension / 2f - pad)
                val r = 1.6.dp.toPx(); val cy = size.height / 2f
                drawCircle(Color.White.copy(alpha = pulse), r, Offset(size.width * 0.30f, cy))
                drawCircle(Color.White.copy(alpha = pulse), r, Offset(size.width * 0.50f, cy))
                drawCircle(Color.White.copy(alpha = pulse), r, Offset(size.width * 0.70f, cy))
            }
        }
        DownloadState.DOWNLOADING -> {
            val sweep by animateFloatAsState((pct / 100f).coerceIn(0f, 1f) * 360f, tween(300, easing = FastOutSlowInEasing))
            val rot by rememberInfiniteTransition().animateFloat(0f, 360f, infiniteRepeatable(tween(950, easing = LinearEasing)))
            Canvas(Modifier.size(sz + 3.dp)) {
                val sw = 2.2.dp.toPx(); val pad = sw / 2f
                val arcSz = Size(size.width - sw, size.height - sw)
                drawArc(Color(0x36FFFFFF), 0f, 360f, false, Offset(pad, pad), arcSz, style = Stroke(sw))
                if (pct <= 0) drawArc(Color(0xFFE50914), rot, 110f, false, Offset(pad, pad), arcSz, style = Stroke(sw, cap = StrokeCap.Round))
                else drawArc(Color(0xFFE50914), -90f, sweep.coerceAtLeast(12f), false, Offset(pad, pad), arcSz, style = Stroke(sw, cap = StrokeCap.Round))
                val sq = size.minDimension * 0.28f
                drawRoundRect(Color.White, Offset((size.width - sq) / 2f, (size.height - sq) / 2f), Size(sq, sq), CornerRadius(1.5.dp.toPx()))
            }
        }
        DownloadState.FAILED -> {
            Box(Modifier.size(sz + 3.dp).clip(CircleShape).background(Color(0x28FF6B6B)).border(1.3.dp, Color(0xFFFF6B6B), CircleShape), Alignment.Center) {
                Icon(Icons.Default.Refresh, "Retry", tint = Color(0xFFFF6B6B), modifier = Modifier.size(sz - 4.dp))
            }
        }
        DownloadState.NONE -> NetflixDownloadIcon(Modifier.size(sz))
    }
}

@Composable
internal fun SeasonDownloadBanner(season: Int, summary: SeasonDownloadSummary, onCancel: () -> Unit) {
    AnimatedVisibility(
        visible = summary.isBusy,
        enter = expandVertically(tween(240)) + fadeIn(tween(220)),
        exit = shrinkVertically(tween(220)) + fadeOut(tween(180))
    ) {
        val animProg by animateFloatAsState(summary.progress.coerceIn(0.02f, 1f), tween(340, easing = FastOutSlowInEasing))
        val pulse by rememberInfiniteTransition().animateFloat(0.35f, 1f, infiniteRepeatable(tween(750), RepeatMode.Reverse))
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
                .clip(RoundedCornerShape(10.dp)).background(Color(0xFF15151E))
                .border(0.8.dp, Color(0x2EFFFFFF), RoundedCornerShape(10.dp))
                .padding(horizontal = 14.dp, vertical = 11.dp)
        ) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(Color(0xFFE50914).copy(alpha = pulse)))
                    Spacer(Modifier.width(9.dp))
                    Column {
                        Text("Downloading Season $season  •  ${summary.completed}/${summary.total}", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val sub = listOfNotNull(summary.activeLabel, summary.activeStatus).joinToString(" • ").ifBlank { "${summary.queued} episodes queued" }
                        Text(sub, color = Color(0xFFA0A0AE), fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 1.dp))
                    }
                }
                Spacer(Modifier.width(8.dp))
                Box(Modifier.clip(RoundedCornerShape(6.dp)).background(Color(0xFF282834)).clickable(onClick = onCancel).padding(horizontal = 10.dp, vertical = 5.dp)) {
                    Text("Cancel", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            Spacer(Modifier.height(9.dp))
            Box(Modifier.fillMaxWidth().height(3.5.dp).clip(RoundedCornerShape(2.dp)).background(Color(0xFF282834))) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(animProg).background(Color(0xFFE50914)))
            }
        }
    }
}

@Composable
internal fun DetailsActionSection(
    inMyList: Boolean, rating: Int, showRateMenu: Boolean, dlLabel: String, dlState: DownloadState, dlPct: Int,
    onToggleList: () -> Unit, onToggleRateMenu: () -> Unit, onDismissRate: () -> Unit,
    onSelectRate: (Int) -> Unit, onShare: () -> Unit, onDownload: () -> Unit
) {
    val density = LocalDensity.current
    val popupY = remember(density) { -with(density) { 88.dp.roundToPx() } }

    Box(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 10.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly, Alignment.Top) {
            Box(Modifier.weight(1f).alpha(if (showRateMenu) 0.35f else 1f), Alignment.Center) {
                ActionBtn("My List", inMyList, onToggleList) { Icon(if (inMyList) Icons.Default.Check else Icons.Default.Add, null, tint = Color.White, modifier = Modifier.size(24.dp)) }
            }
            Box(Modifier.weight(1f), Alignment.Center) {
                if (showRateMenu) {
                    Box(Modifier.padding(top = 2.dp).size(42.dp).clip(CircleShape).background(Color(0xFF2B2B33)).border(1.dp, Color(0x38FFFFFF), CircleShape).clickable(onClick = onDismissRate), Alignment.Center) {
                        Icon(Icons.Filled.Close, "Close rating", tint = Color.White, modifier = Modifier.size(21.dp))
                    }
                } else {
                    val rLbl = if (rating != WatchHistoryStore.RATING_NONE) "Rated" else "Rate"
                    ActionBtn(rLbl, rating != WatchHistoryStore.RATING_NONE, onToggleRateMenu) {
                        when (rating) {
                            WatchHistoryStore.RATING_LOVE -> DoubleThumbIcon(true, Color.White, Color.Black)
                            WatchHistoryStore.RATING_LIKE -> Icon(Icons.Filled.ThumbUp, null, tint = Color.White, modifier = Modifier.size(22.dp))
                            WatchHistoryStore.RATING_DISLIKE -> Icon(Icons.Filled.ThumbUp, null, tint = Color.White, modifier = Modifier.size(22.dp).graphicsLayer { rotationZ = 180f })
                            else -> Icon(Icons.Outlined.ThumbUp, null, tint = Color.White, modifier = Modifier.size(22.dp))
                        }
                    }
                }
            }
            Box(Modifier.weight(1f).alpha(if (showRateMenu) 0.35f else 1f), Alignment.Center) {
                ActionBtn("Share", false, onShare) { NetflixSharePlaneIcon(Modifier.size(22.dp)) }
            }
            Box(Modifier.weight(1f).alpha(if (showRateMenu) 0.35f else 1f), Alignment.Center) {
                ActionBtn(dlLabel, dlState == DownloadState.COMPLETED || dlState == DownloadState.DOWNLOADING, onDownload) { DlStateIcon(dlState, 21.dp, dlPct) }
            }
        }

        if (showRateMenu) {
            Popup(Alignment.TopCenter, IntOffset(0, popupY), onDismissRate, PopupProperties(focusable = true)) {
                Row(
                    Modifier.shadow(18.dp, RoundedCornerShape(36.dp)).clip(RoundedCornerShape(36.dp))
                        .background(Color(0xFA23232B)).border(0.9.dp, Color(0x38FFFFFF), RoundedCornerShape(36.dp))
                        .padding(horizontal = 18.dp, vertical = 11.dp),
                    horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically
                ) {
                    val dis = rating == WatchHistoryStore.RATING_DISLIKE
                    val lik = rating == WatchHistoryStore.RATING_LIKE
                    val lov = rating == WatchHistoryStore.RATING_LOVE
                    RatePillOpt("Not for me", dis, { onSelectRate(WatchHistoryStore.RATING_DISLIKE) }) { Icon(if (dis) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp, null, tint = Color.White, modifier = Modifier.size(24.dp).graphicsLayer { rotationZ = 180f }) }
                    RatePillOpt("I like this", lik, { onSelectRate(WatchHistoryStore.RATING_LIKE) }) { Icon(if (lik) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp, null, tint = Color.White, modifier = Modifier.size(24.dp)) }
                    RatePillOpt("Love this!", lov, { onSelectRate(WatchHistoryStore.RATING_LOVE) }) { DoubleThumbIcon(lov, Color.White, Color(0xFF23232B)) }
                }
            }
        }
    }
}

@Composable
private fun DoubleThumbIcon(filled: Boolean, tint: Color, cutout: Color) {
    val vec = if (filled) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp
    Box(Modifier.size(30.dp, 24.dp)) {
        Icon(vec, null, tint = tint, modifier = Modifier.size(19.dp).align(Alignment.BottomStart))
        Icon(Icons.Filled.ThumbUp, null, tint = cutout, modifier = Modifier.size(20.dp).align(Alignment.TopEnd).offset(y = (-1).dp))
        Icon(vec, null, tint = tint, modifier = Modifier.size(19.dp).align(Alignment.TopEnd).offset(x = 1.dp, y = (-1).dp))
    }
}

@Composable
private fun ActionBtn(lbl: String, hi: Boolean, onClick: () -> Unit, icon: @Composable () -> Unit) {
    var f by remember { mutableStateOf(false) }
    Column(Modifier.graphicsLayer { val s = if (f) 1.07f else 1f; scaleX = s; scaleY = s }.clip(RoundedCornerShape(8.dp)).border(if (f) 1.5.dp else 0.dp, if (f) Color.White else Color.Transparent, RoundedCornerShape(8.dp)).onFocusChanged { f = it.isFocused }.clickable(onClick = onClick).padding(horizontal = 6.dp, vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.height(26.dp), Alignment.Center) { icon() }
        Spacer(Modifier.height(5.dp))
        Text(lbl, color = if (hi) Color.White else Color(0xFFB8B8C4), fontSize = 11.sp, fontWeight = if (hi) FontWeight.SemiBold else FontWeight.Normal, textAlign = TextAlign.Center, lineHeight = 13.5.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun RatePillOpt(lbl: String, active: Boolean, onClick: () -> Unit, icon: @Composable () -> Unit) {
    Column(Modifier.clip(RoundedCornerShape(18.dp)).background(if (active) Color(0x28FFFFFF) else Color.Transparent).clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.height(26.dp), Alignment.Center) { icon() }
        Spacer(Modifier.height(5.dp))
        Text(lbl, color = Color.White, fontSize = 11.5.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium, maxLines = 1)
    }
}

@Composable
internal fun DetailsTabBtn(lbl: String, sel: Boolean, onClick: () -> Unit) {
    var f by remember { mutableStateOf(false) }
    Column(Modifier.width(IntrinsicSize.Max).graphicsLayer { val s = if (f) 1.04f else 1f; scaleX = s; scaleY = s }.onFocusChanged { f = it.isFocused }.clickable(onClick = onClick).padding(bottom = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().height(3.5.dp).background(if (sel) Color(0xFFE50914) else Color.Transparent))
        Spacer(Modifier.height(10.dp))
        Text(lbl, color = if (sel || f) Color.White else Color(0xFF8C8C96), fontSize = 15.sp, fontWeight = if (sel) FontWeight.ExtraBold else FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
internal fun DetailsEpRow(idx: Int, ep: Episode, fb: String?, dlState: DownloadState, dlPct: Int, onPlay: () -> Unit, onDownload: () -> Unit) {
    var rf by remember { mutableStateOf(false) }; var df by remember { mutableStateOf(false) }
    val num = ep.episode ?: (idx + 1); val name = ep.name?.takeIf { it.isNotBlank() } ?: "Episode $num"
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(if (rf) Color(0x1EFFFFFF) else Color.Transparent).border(if (rf) 1.5.dp else 0.dp, if (rf) Color.White else Color.Transparent, RoundedCornerShape(8.dp)).onFocusChanged { rf = it.isFocused }.clickable(onClick = onPlay).padding(horizontal = 16.dp, vertical = 10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(126.dp).height(71.dp).clip(RoundedCornerShape(5.dp)).background(Color(0xFF1D1D24))) {
                AsyncImage(rememberSizedImageReq(ep.posterUrl?.takeIf { it.isNotBlank() } ?: fb, 126.dp, 71.dp, allowRgb565 = true, crossfadeMs = 100), name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                Box(Modifier.align(Alignment.Center).size(32.dp).clip(CircleShape).background(Color(0xAA000000)).border(1.2.dp, Color.White, CircleShape), Alignment.Center) { Icon(Icons.Default.PlayArrow, null, tint = Color.White, modifier = Modifier.size(18.dp)) }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("$num. $name", color = Color.White, fontSize = 14.5.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                ep.runTime?.takeIf { it > 0 }?.let { Text("${it}m", color = Color(0xFF9696A0), fontSize = 12.sp, modifier = Modifier.padding(top = 3.dp)) }
            }
            Column(Modifier.widthIn(min = 44.dp).graphicsLayer { val s = if (df) 1.08f else 1f; scaleX = s; scaleY = s }.clip(RoundedCornerShape(10.dp)).border(if (df) 1.5.dp else 0.dp, if (df) Color.White else Color.Transparent, RoundedCornerShape(10.dp)).onFocusChanged { df = it.isFocused }.clickable(onClick = onDownload).padding(vertical = 4.dp, horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                DlStateIcon(dlState, 20.dp, dlPct)
                if (dlState == DownloadState.DOWNLOADING && dlPct > 0) Text("$dlPct%", color = Color(0xFFD0D0DC), fontSize = 9.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 2.dp))
                else if (dlState == DownloadState.QUEUED) Text("Queued", color = Color(0xFF9A9AA8), fontSize = 8.5.sp, modifier = Modifier.padding(top = 2.dp))
            }
        }
        ep.description?.takeIf { it.isNotBlank() }?.let { Text(it, color = Color(0xFF9E9EA8), fontSize = 12.5.sp, lineHeight = 17.5.sp, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp)) }
    }
}

@Composable
internal fun DetailsRecRow(row: List<Media>, onOpen: (Int, String, String?) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        row.forEach { m ->
            val (rid, rt, rp) = when (m) { is Media.Movie -> Triple(m.id, m.title, m.posterPath); is Media.Tv -> Triple(m.id, m.name, m.posterPath); else -> Triple(0, "", null) }
            val src = PluginRepository.getCachedItem(rid)?.apiName
            val title = rt.takeIf { PluginRepository.isRealTitle(it, src) }.orEmpty()
            var f by remember { mutableStateOf(false) }
            Box(Modifier.weight(1f).aspectRatio(0.67f).graphicsLayer { val s = if (f) 1.05f else 1f; scaleX = s; scaleY = s }.clip(RoundedCornerShape(5.dp)).background(Color(0xFF1A1A22)).border(if (f) 2.dp else 0.dp, if (f) Color.White else Color.Transparent, RoundedCornerShape(5.dp)).onFocusChanged { f = it.isFocused }.clickable { if (rid != 0) onOpen(rid, title, rp) }, Alignment.Center) {
                if (title.isNotBlank()) Text(title, color = Color(0xFF70707E), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(8.dp))
                AsyncImage(rememberSizedImageReq(rp, 128.dp, 192.dp, allowRgb565 = true, crossfadeMs = 100), rt, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            }
        }
        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
    }
}

package com.netflixclone.plugins

import android.content.Context
import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.size.Precision
import kotlin.math.roundToInt

@Composable
internal fun NetflixProfileEditorScreen(
    ctx: Context, existing: UserProfile?, canDelete: Boolean, defaultIconId: Int, onClose: () -> Unit
) {
    val kb = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    val baseColor = (existing?.colorIdx ?: defaultIconId).coerceIn(0, ProfileStore.AVATARS.lastIndex)
    val initKids = existing?.isKids == true || (existing?.iconId == 8 && existing.explicitIcon)
    val initIcon = when {
        existing == null -> defaultIconId.coerceIn(0, 7)
        else -> resolveClassicPreset(existing).id
    }

    var name by remember(existing?.id) { mutableStateOf(existing?.name.orEmpty()) }
    var iconId by remember(existing?.id) { mutableStateOf(initIcon) }
    var avatarUrl by remember(existing?.id) { mutableStateOf(existing?.avatarUrl) }
    var isKids by remember(existing?.id) { mutableStateOf(initKids) }
    var explicitIcon by remember(existing?.id) { mutableStateOf(existing?.explicitIcon == true) }
    var savedColorIdx by remember(existing?.id) { mutableStateOf(baseColor) }
    var nonKidsIconId by remember(existing?.id) { mutableStateOf(if (initIcon in 0..7) initIcon else baseColor) }
    var nonKidsUrl by remember(existing?.id) { mutableStateOf(if (initKids) null else existing?.avatarUrl) }
    var picking by remember { mutableStateOf(false) }
    var confirmDel by remember { mutableStateOf(false) }
    val canSave = name.trim().isNotEmpty()

    fun toggleKids(nextKids: Boolean) {
        if (nextKids == isKids) return
        if (nextKids) {
            if (iconId in 0..7) nonKidsIconId = iconId
            nonKidsUrl = avatarUrl
            isKids = true; avatarUrl = null; iconId = 8; explicitIcon = false
        } else {
            isKids = false
            iconId = nonKidsIconId.coerceIn(0, 7)
            avatarUrl = nonKidsUrl
            explicitIcon = (nonKidsUrl != null) || (iconId != savedColorIdx)
        }
    }

    fun saveAndClose() {
        if (!canSave) return
        focus.clearFocus(); kb?.hide()
        val persistColor = if (iconId in 0..7) iconId % ProfileStore.AVATARS.size else savedColorIdx
        if (existing == null) ProfileStore.addProfile(ctx, name.trim(), persistColor, isKids, iconId, avatarUrl, explicitIcon)
        else ProfileStore.updateProfile(ctx, existing.id, name.trim(), persistColor, isKids, iconId, avatarUrl, explicitIcon)
        onClose()
    }

    BackHandler(true) {
        when {
            confirmDel -> confirmDel = false
            picking -> picking = false
            else -> { focus.clearFocus(); kb?.hide(); onClose() }
        }
    }

    if (picking) {
        NetflixChooseIconScreen(
            ctx, if (avatarUrl == null) iconId else -1, avatarUrl,
            onBack = { picking = false },
            onPickClassic = { p ->
                iconId = p.id; avatarUrl = null; explicitIcon = true
                if (p.isKids) isKids = true else { savedColorIdx = p.id % ProfileStore.AVATARS.size; nonKidsIconId = p.id; nonKidsUrl = null }
                picking = false
            },
            onPickShowIcon = { item ->
                avatarUrl = item.url; explicitIcon = true
                if (!isKids) nonKidsUrl = item.url
                picking = false
            }
        )
        return
    }

    val preview = UserProfile(existing?.id ?: "pv", name.ifBlank { "Profile" }, savedColorIdx, isKids, iconId, avatarUrl, explicitIcon)

    Box(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding().imePadding()) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 14.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(38.dp).clip(CircleShape).clickable { focus.clearFocus(); kb?.hide(); onClose() }, Alignment.Center) { Icon(Icons.Filled.ArrowBack, "Back", tint = Color.White, modifier = Modifier.size(22.dp)) }
                    Spacer(Modifier.width(10.dp))
                    Text(if (existing == null) "Add Profile" else "Edit Profile", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                }
                Text(
                    "Save",
                    color = if (canSave) Color.White else Color(0xFF6A6A76),
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(enabled = canSave) { saveAndClose() }.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }

            Spacer(Modifier.height(22.dp))
            Box(Modifier.size(122.dp).clickable { focus.clearFocus(); kb?.hide(); picking = true }, Alignment.Center) {
                RenderProfileAvatar(preview, 108.dp, false, 10.dp)
                Box(Modifier.align(Alignment.BottomEnd).size(32.dp).clip(CircleShape).background(Color.White).border(2.dp, Color.Black, CircleShape), Alignment.Center) {
                    Icon(Icons.Filled.Edit, "Choose Icon", tint = Color.Black, modifier = Modifier.size(16.dp))
                }
            }
            Spacer(Modifier.height(8.dp))
            Text("Tap icon to change", color = Color(0xFF9E9EA8), fontSize = 12.5.sp)

            Spacer(Modifier.height(20.dp))
            OutlinedTextField(
                value = name, onValueChange = { if (it.length <= 24) name = it }, singleLine = true,
                placeholder = { Text("Profile Name", color = Color(0xFF8E8E98), fontSize = 15.sp) },
                textStyle = TextStyle(color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium),
                shape = RoundedCornerShape(6.dp),
                colors = TextFieldDefaults.outlinedTextFieldColors(textColor = Color.White, cursorColor = Color.White, focusedBorderColor = Color(0xCCFFFFFF), unfocusedBorderColor = Color(0x33FFFFFF), backgroundColor = Color(0xFF222228)),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { saveAndClose() }),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp)
            )

            Spacer(Modifier.height(22.dp))
            Divider(color = Color(0x1EFFFFFF), thickness = 0.6.dp, modifier = Modifier.padding(horizontal = 20.dp))
            Row(
                Modifier.fillMaxWidth().clickable { toggleKids(!isKids) }.padding(horizontal = 24.dp, vertical = 16.dp),
                Arrangement.SpaceBetween, Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text("Kids Profile", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Text("Made for kids 12 and under", color = Color(0xFF8E8E98), fontSize = 12.5.sp, modifier = Modifier.padding(top = 2.dp))
                }
                Switch(
                    checked = isKids, onCheckedChange = { toggleKids(it) },
                    colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = Color(0xFFE50914), uncheckedThumbColor = Color(0xFF9E9EA8), uncheckedTrackColor = Color(0xFF2E2E36))
                )
            }
            Divider(color = Color(0x1EFFFFFF), thickness = 0.6.dp, modifier = Modifier.padding(horizontal = 20.dp))

            if (existing != null && canDelete) {
                Spacer(Modifier.height(22.dp))
                Row(Modifier.clip(RoundedCornerShape(8.dp)).clickable { confirmDel = true }.padding(horizontal = 18.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Outlined.Delete, "Delete Profile", tint = Color(0xFFB8B8C4), modifier = Modifier.size(20.dp))
                    Text("Delete Profile", color = Color(0xFFB8B8C4), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            Spacer(Modifier.height(32.dp))
        }

        if (confirmDel && existing != null) {
            Dialog({ confirmDel = false }, DialogProperties(usePlatformDefaultWidth = false)) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 26.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFF16161B)).border(0.7.dp, Color(0x26FFFFFF), RoundedCornerShape(14.dp)).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text("Delete Profile?", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                    Text("This profile's history and settings will be removed from this device.", color = Color(0xFFA0A0AC), fontSize = 13.5.sp, lineHeight = 19.sp)
                    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
                        Box(Modifier.weight(1f).height(42.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF282830)).clickable { confirmDel = false }, Alignment.Center) { Text("Cancel", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
                        Box(Modifier.weight(1f).height(42.dp).clip(RoundedCornerShape(8.dp)).background(Color.White).clickable { confirmDel = false; ProfileStore.deleteProfile(ctx, existing.id); onClose() }, Alignment.Center) { Text("Delete", color = Color.Black, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
                    }
                }
            }
        }
    }
}

@Composable
private fun NetflixChooseIconScreen(
    ctx: Context, selectedClassicId: Int, selectedUrl: String?,
    onBack: () -> Unit, onPickClassic: (ClassicAvatarPreset) -> Unit, onPickShowIcon: (NetflixShowIcon) -> Unit
) {
    val cfg = LocalConfiguration.current
    val isTv = remember(cfg) { (cfg.uiMode and Configuration.UI_MODE_TYPE_MASK) == Configuration.UI_MODE_TYPE_TELEVISION || cfg.screenWidthDp > cfg.screenHeightDp }
    val padX = if (isTv) 28.dp else 16.dp
    val tileDp = if (isTv) 96.dp else 86.dp
    val kb = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current

    var query by remember { mutableStateOf("") }
    var groups by remember { mutableStateOf(NetflixIconCatalog.getCachedInstant(ctx)) }
    var loadingAll by remember { mutableStateOf(groups.size <= 20) }

    LaunchedEffect(Unit) { groups = NetflixIconCatalog.loadFullCatalog(ctx); loadingAll = false }

    val q = query.trim().lowercase()
    val shown = remember(groups, q) {
        if (q.isEmpty()) groups else groups.mapNotNull { g ->
            if (g.title.lowercase().contains(q)) g else g.icons.filter { it.name.lowercase().contains(q) }.takeIf { it.isNotEmpty() }?.let { g.copy(icons = it) }
        }
    }

    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = padX), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(38.dp).clip(CircleShape).clickable { focus.clearFocus(); kb?.hide(); onBack() }, Alignment.Center) { Icon(Icons.Filled.ArrowBack, "Back", tint = Color.White, modifier = Modifier.size(22.dp)) }
                Spacer(Modifier.width(10.dp))
                Text("Choose Icon", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }
            if (loadingAll) CircularProgressIndicator(color = Color(0xFFE50914), strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
        }

        Row(Modifier.fillMaxWidth().padding(horizontal = padX, vertical = 4.dp).height(42.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF1C1C22)).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Search, null, tint = Color(0xFF8E8E98), modifier = Modifier.size(19.dp))
            Spacer(Modifier.width(10.dp))
            Box(Modifier.weight(1f).fillMaxHeight(), Alignment.CenterStart) {
                if (query.isEmpty()) Text("Search shows or characters...", color = Color(0xFF8E8E98), fontSize = 14.sp, maxLines = 1)
                BasicTextField(
                    value = query, onValueChange = { query = it }, singleLine = true,
                    textStyle = TextStyle(color = Color.White, fontSize = 14.5.sp), cursorBrush = SolidColor(Color.White),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { focus.clearFocus(); kb?.hide() }),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (query.isNotEmpty()) Icon(Icons.Filled.Close, "Clear", tint = Color(0xFFB8B8C2), modifier = Modifier.size(18.dp).clickable { query = "" })
        }

        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(top = 12.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(22.dp)) {
            if (q.isEmpty() || "the classics".contains(q) || "kids".contains(q)) {
                item(key = "cat_classics") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("The Classics", color = Color.White, fontSize = 16.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = padX))
                        LazyRow(contentPadding = PaddingValues(horizontal = padX), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(CLASSIC_PRESETS, key = { "cl_${it.id}" }) { preset ->
                                val sel = selectedUrl == null && preset.id == selectedClassicId
                                var f by remember { mutableStateOf(false) }
                                Box(Modifier.graphicsLayer { val s = if (f) 1.07f else 1f; scaleX = s; scaleY = s }.onFocusChanged { f = it.isFocused }.clickable { onPickClassic(preset) }) {
                                    RenderClassicAvatar(preset, tileDp, sel || f, 8.dp)
                                    if (sel) IconCheckBadge(Modifier.align(Alignment.BottomEnd))
                                }
                            }
                        }
                    }
                }
            }

            items(shown, key = { "grp_${it.title}" }) { group ->
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(group.title, color = Color.White, fontSize = 16.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = padX))
                    LazyRow(contentPadding = PaddingValues(horizontal = padX), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(group.icons, key = { "${group.title}_${it.name}_${it.url}" }) { icon ->
                            val sel = selectedUrl == icon.url
                            var f by remember { mutableStateOf(false) }
                            Column(Modifier.width(tileDp).graphicsLayer { val s = if (f) 1.06f else 1f; scaleX = s; scaleY = s }.onFocusChanged { f = it.isFocused }.clickable { focus.clearFocus(); kb?.hide(); onPickShowIcon(icon) }, horizontalAlignment = Alignment.CenterHorizontally) {
                                Box(Modifier.size(tileDp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF1A1A22)).border(if (sel || f) 2.dp else 0.dp, if (sel || f) Color.White else Color.Transparent, RoundedCornerShape(8.dp)), Alignment.Center) {
                                    Text(icon.name.take(2).uppercase(), color = Color(0xFF5A5A68), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                                    val icCtx = LocalContext.current; val icDen = LocalDensity.current; val icPx = remember(tileDp, icDen) { with(icDen) { tileDp.toPx() }.roundToInt().coerceIn(64, 360) }; val icReq = remember(icon.url, icPx) { ImageRequest.Builder(icCtx).data(icon.url).size(icPx, icPx).precision(Precision.INEXACT).allowRgb565(false).memoryCachePolicy(CachePolicy.ENABLED).diskCachePolicy(CachePolicy.ENABLED).crossfade(100).build() }; AsyncImage(icReq, icon.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                                    if (sel) IconCheckBadge(Modifier.align(Alignment.BottomEnd))
                                }
                                Text(icon.name, color = Color(0xFFB4B4C0), fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 5.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun IconCheckBadge(modifier: Modifier) {
    Box(modifier.padding(5.dp).size(22.dp).clip(CircleShape).background(Color.White), Alignment.Center) {
        Icon(Icons.Filled.Check, "Selected", tint = Color.Black, modifier = Modifier.size(14.dp))
    }
}

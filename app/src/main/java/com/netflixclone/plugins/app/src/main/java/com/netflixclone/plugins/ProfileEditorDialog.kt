package com.netflixclone.plugins

import android.content.Context
import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

@Composable
internal fun NetflixProfileEditorScreen(
    ctx: Context,
    existing: UserProfile?,
    canDelete: Boolean,
    defaultIconId: Int,
    onClose: () -> Unit
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    var name by remember(existing) { mutableStateOf(existing?.name.orEmpty()) }
    var iconId by remember(existing) {
        mutableStateOf(
            if (existing != null) resolvePreset(existing).id
            else defaultIconId.coerceIn(0, PROFILE_ICON_PRESETS.lastIndex)
        )
    }
    var isKids by remember(existing) { mutableStateOf(existing?.isKids ?: false) }
    var pickingIcon by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    fun saveAndClose() {
        focus.clearFocus(); keyboard?.hide()
        val preset = PROFILE_ICON_PRESETS.getOrNull(iconId) ?: PROFILE_ICON_PRESETS[0]
        if (existing == null) ProfileStore.addProfile(ctx, name, preset.id % ProfileStore.AVATARS.size, isKids, preset.id)
        else ProfileStore.updateProfile(ctx, existing.id, name, preset.id % ProfileStore.AVATARS.size, isKids, preset.id)
        onClose()
    }

    BackHandler(enabled = true) {
        when {
            confirmDelete -> confirmDelete = false
            pickingIcon -> pickingIcon = false
            else -> { focus.clearFocus(); keyboard?.hide(); onClose() }
        }
    }

    if (pickingIcon) {
        NetflixChooseIconScreen(selectedId = iconId, onBack = { pickingIcon = false }) { picked ->
            iconId = picked.id
            if (picked.art == AvatarArt.KIDS_RAINBOW) isKids = true
            pickingIcon = false
        }
        return
    }

    val previewPreset = PROFILE_ICON_PRESETS.getOrNull(iconId) ?: PROFILE_ICON_PRESETS[0]

    Box(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding()) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 14.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(38.dp).clip(CircleShape).clickable { focus.clearFocus(); keyboard?.hide(); onClose() }, Alignment.Center) {
                        Icon(Icons.Filled.ArrowBack, "Back", tint = Color.White, modifier = Modifier.size(22.dp))
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(if (existing == null) "Add Profile" else "Edit Profile", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                }
                Text(
                    "Save", color = Color.White, fontSize = 15.5.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { saveAndClose() }.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }

            Spacer(Modifier.height(26.dp))
            Box(Modifier.clickable { focus.clearFocus(); keyboard?.hide(); pickingIcon = true }) {
                RenderPresetAvatar(previewPreset, 108.dp, bordered = false, radiusDp = 10.dp)
                Box(
                    Modifier.align(Alignment.BottomEnd).offset(x = 6.dp, y = 6.dp).size(32.dp)
                        .clip(CircleShape).background(Color.White).border(2.dp, Color.Black, CircleShape),
                    Alignment.Center
                ) { Icon(Icons.Filled.Edit, "Choose Icon", tint = Color.Black, modifier = Modifier.size(16.dp)) }
            }
            Spacer(Modifier.height(10.dp))
            Text("Tap icon to change", color = Color(0xFF9E9EA8), fontSize = 12.5.sp)

            Spacer(Modifier.height(22.dp))
            OutlinedTextField(
                value = name,
                onValueChange = { if (it.length <= 24) name = it },
                singleLine = true,
                placeholder = { Text("Profile Name", color = Color(0xFF8E8E98), fontSize = 15.sp) },
                textStyle = TextStyle(color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium),
                shape = RoundedCornerShape(6.dp),
                colors = TextFieldDefaults.outlinedTextFieldColors(
                    textColor = Color.White, cursorColor = Color.White,
                    focusedBorderColor = Color(0xCCFFFFFF), unfocusedBorderColor = Color(0x33FFFFFF),
                    backgroundColor = Color(0xFF222228)
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { saveAndClose() }),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp)
            )

            Spacer(Modifier.height(24.dp))
            Divider(color = Color(0x1EFFFFFF), thickness = 0.6.dp, modifier = Modifier.padding(horizontal = 20.dp))
            Row(
                Modifier.fillMaxWidth().clickable {
                    isKids = !isKids
                    if (isKids && previewPreset.category != "Kids") iconId = 14
                    else if (!isKids && previewPreset.art == AvatarArt.KIDS_RAINBOW) iconId = (existing?.colorIdx ?: 0).coerceIn(0, 7)
                }.padding(horizontal = 24.dp, vertical = 16.dp),
                Arrangement.SpaceBetween, Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text("Kids Profile", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Text("Made for kids 12 and under", color = Color(0xFF8E8E98), fontSize = 12.5.sp, modifier = Modifier.padding(top = 2.dp))
                }
                Switch(
                    checked = isKids,
                    onCheckedChange = { checked ->
                        isKids = checked
                        if (checked && previewPreset.category != "Kids") iconId = 14
                        else if (!checked && previewPreset.art == AvatarArt.KIDS_RAINBOW) iconId = (existing?.colorIdx ?: 0).coerceIn(0, 7)
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White, checkedTrackColor = Color(0xFFE50914),
                        uncheckedThumbColor = Color(0xFF9E9EA8), uncheckedTrackColor = Color(0xFF2E2E36)
                    )
                )
            }
            Divider(color = Color(0x1EFFFFFF), thickness = 0.6.dp, modifier = Modifier.padding(horizontal = 20.dp))

            if (existing != null && canDelete) {
                Spacer(Modifier.height(24.dp))
                Row(
                    Modifier.clip(RoundedCornerShape(8.dp)).clickable { confirmDelete = true }.padding(horizontal = 18.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Outlined.Delete, "Delete Profile", tint = Color(0xFFB8B8C4), modifier = Modifier.size(20.dp))
                    Text("Delete Profile", color = Color(0xFFB8B8C4), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            Spacer(Modifier.height(36.dp))
        }

        if (confirmDelete && existing != null) {
            Dialog({ confirmDelete = false }, DialogProperties(usePlatformDefaultWidth = false)) {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 26.dp).clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF16161B)).border(0.7.dp, Color(0x26FFFFFF), RoundedCornerShape(14.dp)).padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text("Delete Profile?", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                    Text("This profile's history and settings will be removed from this device.", color = Color(0xFFA0A0AC), fontSize = 13.5.sp, lineHeight = 19.sp)
                    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
                        Box(Modifier.weight(1f).height(42.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF282830)).clickable { confirmDelete = false }, Alignment.Center) {
                            Text("Cancel", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Box(Modifier.weight(1f).height(42.dp).clip(RoundedCornerShape(8.dp)).background(Color.White).clickable {
                            confirmDelete = false; ProfileStore.deleteProfile(ctx, existing.id); onClose()
                        }, Alignment.Center) {
                            Text("Delete", color = Color.Black, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NetflixChooseIconScreen(selectedId: Int, onBack: () -> Unit, onPick: (AvatarPreset) -> Unit) {
    val cfg = LocalConfiguration.current
    val isTv = remember(cfg) { (cfg.uiMode and Configuration.UI_MODE_TYPE_MASK) == Configuration.UI_MODE_TYPE_TELEVISION || cfg.screenWidthDp > cfg.screenHeightDp }
    val groups = remember { PROFILE_ICON_PRESETS.groupBy { it.category }.entries.toList() }
    val padX = if (isTv) 28.dp else 16.dp

    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = padX), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(38.dp).clip(CircleShape).clickable(onClick = onBack), Alignment.Center) {
                Icon(Icons.Filled.ArrowBack, "Back", tint = Color.White, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.width(10.dp))
            Text("Choose Icon", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(22.dp)) {
            groups.forEach { (cat, icons) ->
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(cat, color = Color.White, fontSize = 16.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = padX))
                    LazyRow(contentPadding = PaddingValues(horizontal = padX), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(icons, key = { it.id }) { preset ->
                            val sel = preset.id == selectedId
                            var f by remember { mutableStateOf(false) }
                            Box(
                                Modifier.graphicsLayer { val s = if (f) 1.07f else 1f; scaleX = s; scaleY = s }
                                    .onFocusChanged { f = it.isFocused }.clickable { onPick(preset) }
                            ) {
                                RenderPresetAvatar(preset, if (isTv) 92.dp else 82.dp, bordered = sel || f, radiusDp = 8.dp)
                                if (sel) {
                                    Box(Modifier.align(Alignment.BottomEnd).padding(5.dp).size(22.dp).clip(CircleShape).background(Color.White), Alignment.Center) {
                                        Icon(Icons.Filled.Check, "Selected", tint = Color.Black, modifier = Modifier.size(14.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

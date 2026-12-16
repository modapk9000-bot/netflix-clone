package com.netflixclone.plugins

import android.content.Context
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch

@Composable
internal fun ProfileEditorDialog(
    ctx: Context,
    existing: UserProfile?,
    canDelete: Boolean,
    defaultColorIdx: Int,
    onDismiss: () -> Unit,
    onSaved: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var name by remember(existing) { mutableStateOf(existing?.name.orEmpty()) }
    var colorIdx by remember(existing) { mutableStateOf(existing?.colorIdx ?: (defaultColorIdx % ProfileStore.AVATARS.size)) }
    var photoPath by remember(existing) { mutableStateOf(existing?.imagePath) }
    var createdTempPath by remember { mutableStateOf<String?>(null) }
    var savingImg by remember { mutableStateOf(false) }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        savingImg = true
        scope.launch {
            val saved = ProfileStore.saveAvatarFromUri(ctx, uri)
            savingImg = false
            if (saved != null) {
                createdTempPath?.takeIf { it != existing?.imagePath }?.let { ProfileStore.deleteAvatarFile(it) }
                createdTempPath = saved
                photoPath = saved
            } else {
                Toast.makeText(ctx, "Could not load selected photo", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun pickPhoto() {
        val ok = runCatching { imagePicker.launch("image/*") }.isSuccess
        if (!ok) Toast.makeText(ctx, "No photo picker available on this device", Toast.LENGTH_SHORT).show()
    }

    fun cancelDialog() {
        createdTempPath?.takeIf { it != existing?.imagePath }?.let { ProfileStore.deleteAvatarFile(it) }
        onDismiss()
    }

    fun saveDialog() {
        val oldPath = existing?.imagePath
        if (existing == null) {
            ProfileStore.addProfile(ctx, name, colorIdx, isKids = false, imagePath = photoPath)
        } else {
            ProfileStore.updateProfile(ctx, existing.id, name, colorIdx, imagePath = photoPath)
        }
        if (oldPath != null && oldPath != photoPath) ProfileStore.deleteAvatarFile(oldPath)
        createdTempPath = null
        onSaved()
    }

    val preview = UserProfile(existing?.id ?: "preview", name.ifBlank { "Profile" }, colorIdx, existing?.isKids ?: false, photoPath)

    Dialog(::cancelDialog, DialogProperties(dismissOnBackPress = true, dismissOnClickOutside = true, usePlatformDefaultWidth = false)) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 22.dp).clip(RoundedCornerShape(18.dp))
                .background(Color(0xFF16161B)).border(0.7.dp, Color(0x28FFFFFF), RoundedCornerShape(18.dp))
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text(if (existing == null) "Add Profile" else "Edit Profile", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Box(Modifier.size(32.dp).clip(CircleShape).clickable { cancelDialog() }, Alignment.Center) {
                    Icon(Icons.Filled.Close, "Close", tint = Color(0xFFA0A0AC), modifier = Modifier.size(20.dp))
                }
            }

            Box(Modifier.clickable(enabled = !savingImg) { pickPhoto() }) {
                ProfileAvatarBox(preview, 90.dp, bordered = true, radiusDp = 10.dp)
                if (savingImg) {
                    Box(Modifier.matchParentSize().clip(RoundedCornerShape(10.dp)).background(Color(0x99000000)), Alignment.Center) {
                        CircularProgressIndicator(color = Color(0xFFE50914), strokeWidth = 2.5.dp, modifier = Modifier.size(26.dp))
                    }
                } else {
                    Box(
                        Modifier.align(Alignment.BottomEnd).offset(x = 4.dp, y = 4.dp).size(30.dp)
                            .clip(CircleShape).background(Color.White).border(1.5.dp, Color(0xFF16161B), CircleShape),
                        Alignment.Center
                    ) {
                        Icon(Icons.Filled.Edit, "Change Photo", tint = Color.Black, modifier = Modifier.size(16.dp))
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.height(34.dp).clip(RoundedCornerShape(17.dp)).background(Color(0x24FFFFFF))
                        .border(0.7.dp, Color(0x38FFFFFF), RoundedCornerShape(17.dp))
                        .clickable(enabled = !savingImg) { pickPhoto() }.padding(horizontal = 14.dp),
                    Alignment.Center
                ) {
                    Text(if (photoPath == null) "Choose Photo" else "Change Photo", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                }
                if (photoPath != null) {
                    Box(
                        Modifier.height(34.dp).clip(RoundedCornerShape(17.dp)).background(Color(0x1EE50914))
                            .border(0.7.dp, Color(0x55E50914), RoundedCornerShape(17.dp))
                            .clickable(enabled = !savingImg) { photoPath = null }.padding(horizontal = 12.dp),
                        Alignment.Center
                    ) {
                        Text("Remove", color = Color(0xFFFF6B6B), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            OutlinedTextField(
                value = name,
                onValueChange = { if (it.length <= 24) name = it },
                singleLine = true,
                placeholder = { Text("Profile Name", color = Color(0xFF8E8E98), fontSize = 14.5.sp) },
                textStyle = TextStyle(color = Color.White, fontSize = 15.sp),
                shape = RoundedCornerShape(10.dp),
                colors = TextFieldDefaults.outlinedTextFieldColors(
                    textColor = Color.White, cursorColor = Color.White,
                    focusedBorderColor = Color(0xCCFFFFFF), unfocusedBorderColor = Color(0x33FFFFFF),
                    placeholderColor = Color(0xFF8E8E98), backgroundColor = Color(0xFF0C0C10)
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { saveDialog() }),
                modifier = Modifier.fillMaxWidth()
            )

            Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
                ProfileStore.AVATARS.forEachIndexed { idx, (top, bot) ->
                    val sel = colorIdx == idx
                    Box(
                        Modifier.size(32.dp).clip(CircleShape).background(Brush.linearGradient(listOf(top, bot)))
                            .border(if (sel) 2.2.dp else 0.8.dp, if (sel) Color.White else Color(0x44FFFFFF), CircleShape)
                            .clickable { colorIdx = idx },
                        Alignment.Center
                    ) {
                        if (sel) Icon(Icons.Filled.Check, null, tint = Color.White, modifier = Modifier.size(16.dp))
                    }
                }
            }

            Row(Modifier.fillMaxWidth().padding(top = 4.dp), Arrangement.spacedBy(10.dp)) {
                if (existing != null && canDelete) {
                    Box(
                        Modifier.weight(1f).height(42.dp).clip(RoundedCornerShape(8.dp))
                            .background(Color(0x26E50914)).border(0.8.dp, Color(0x66E50914), RoundedCornerShape(8.dp))
                            .clickable {
                                createdTempPath?.takeIf { it != existing.imagePath }?.let { ProfileStore.deleteAvatarFile(it) }
                                ProfileStore.deleteProfile(ctx, existing.id)
                                onSaved()
                            },
                        Alignment.Center
                    ) { Text("Delete", color = Color(0xFFFF6B6B), fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
                } else {
                    Box(
                        Modifier.weight(1f).height(42.dp).clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF282830)).clickable { cancelDialog() },
                        Alignment.Center
                    ) { Text("Cancel", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
                }
                Box(
                    Modifier.weight(1f).height(42.dp).clip(RoundedCornerShape(8.dp))
                        .background(Color.White).clickable(enabled = !savingImg) { saveDialog() },
                    Alignment.Center
                ) { Text("Save", color = Color.Black, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
            }
        }
    }
}

package com.netflixclone.plugins

import android.app.AlertDialog
import android.content.Context
import android.content.res.Configuration
import android.widget.EditText
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.fragment.app.FragmentActivity
import coil.compose.AsyncImage
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject

data class UserProfile(val id: String, val name: String, val colorIdx: Int, val isKids: Boolean = false, val avatarUrl: String = "")

object ProfileStore {
    private const val PREFS = "netflix_profiles_v3"
    private const val BASE = "https://occ-0-2430-2433.1.nflxso.net/dnm/api/v6/vN7bi_My87NPKvsBoib006Llxzg/"
    val AVATAR_URLS = listOf(
        "${BASE}AAAABfnZLmfujuhA1nXtX4UoO77cH0CJNAFRN7-s4R92qiPUQqUgHh_Q_YscfkNEZNVc_0UAyoytd8gY4USUO7VSbKB0Zl806PdA3J6F.png?r=f4c",
        "${BASE}AAAABUA9QLiVGC4PuLGarV3oGLJhrOoIewsw54mdcsVtROUf1TRm69Wzoio5Ml2Vc09n4_MvJMUpo_FzjkVbnPBrFaZLHcKVgTt9lcBZ.png?r=508",
        "${BASE}AAAABZumJ3wvSKM7od-r3UjhVF9j3yteWlQYA-51F3SNoI682llhul1Xf_CUkMnfP_17Md2lpOOhbwHeGufvo8kOTjptoS_bcwtniHKz.png?r=e6e",
        "${BASE}AAAABfBs_RmrXu6XN02hkLZzUgrqSOMFIx6LUk_-T4dG4Vgr7rwnmYyejpUUebFqmVDbnrwxESqJu6ml0q-G6KQVzRqKA42KmNEPkDmn.png?r=f55"
    )
    val AVATARS = listOf(Color(0xFF2B88D8) to Color(0xFF145299), Color(0xFFE50914) to Color(0xFF8B0000), Color(0xFFE67E22) to Color(0xFF9C4A08), Color(0xFF22A06B) to Color(0xFF0E5E3C))

    var profiles by mutableStateOf<List<UserProfile>>(emptyList()); private set
    var activeProfile by mutableStateOf(UserProfile("1", "Main", 0, false, AVATAR_URLS[0])); private set

    fun init(ctx: Context) {
        val p = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val loaded = decode(p.getString("profiles", null)).ifEmpty {
            listOf(
                UserProfile("1", "Main", 0, false, AVATAR_URLS[0]),
                UserProfile("2", "Guest", 1, false, AVATAR_URLS[1]),
                UserProfile("3", "Family", 2, false, AVATAR_URLS[2]),
                UserProfile("4", "Kids", 3, true, AVATAR_URLS[3])
            ).also { save(ctx, it) }
        }
        profiles = loaded
        val savedId = p.getString("active_id", null)
        activeProfile = loaded.firstOrNull { it.id == savedId } ?: loaded.first()
    }

    fun select(ctx: Context, profile: UserProfile) {
        activeProfile = profile
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("active_id", profile.id).apply()
    }

    fun addProfile(ctx: Context, name: String, colorIdx: Int) {
        val idx = colorIdx % AVATARS.size
        val item = UserProfile("p_${System.currentTimeMillis()}", name.trim().ifBlank { "Profile ${profiles.size + 1}" }, idx, false, AVATAR_URLS[idx])
        val next = profiles + item; profiles = next; save(ctx, next); select(ctx, item)
    }

    fun updateProfile(ctx: Context, id: String, name: String, colorIdx: Int) {
        val idx = colorIdx % AVATARS.size; val clean = name.trim().ifBlank { "Profile" }
        val next = profiles.map { if (it.id == id) it.copy(name = clean, colorIdx = idx, avatarUrl = AVATAR_URLS[idx]) else it }
        profiles = next; save(ctx, next)
        if (activeProfile.id == id) activeProfile = next.first { it.id == id }
    }

    fun deleteProfile(ctx: Context, id: String) {
        if (profiles.size <= 1) return
        val next = profiles.filterNot { it.id == id }; profiles = next; save(ctx, next)
        if (activeProfile.id == id) select(ctx, next.first())
    }

    fun avatarColors(profile: UserProfile) = AVATARS[profile.colorIdx.coerceIn(0, AVATARS.lastIndex)]
    fun avatarUrl(profile: UserProfile) = profile.avatarUrl.ifBlank { AVATAR_URLS[profile.colorIdx.coerceIn(0, AVATAR_URLS.lastIndex)] }

    private fun save(ctx: Context, list: List<UserProfile>) {
        val arr = JSONArray()
        list.forEach { arr.put(JSONObject().put("id", it.id).put("n", it.name).put("c", it.colorIdx).put("k", it.isKids).put("a", it.avatarUrl)) }
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("profiles", arr.toString()).apply()
    }

    private fun decode(raw: String?): List<UserProfile> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i); val c = o.optInt("c", i % AVATARS.size)
                UserProfile(o.optString("id", "p$i"), o.optString("n", "Profile"), c, o.optBoolean("k", false), o.optString("a", AVATAR_URLS[c % AVATAR_URLS.size]))
            }
        }.getOrDefault(emptyList())
    }
}

@Composable
fun ProfileAvatarBox(profile: UserProfile, sizeDp: Dp, bordered: Boolean = false, radiusDp: Dp? = null) {
    val (top, bot) = ProfileStore.avatarColors(profile)
    val rad = radiusDp ?: if (sizeDp > 40.dp) 8.dp else if (sizeDp > 26.dp) 6.dp else 5.dp
    Box(
        Modifier.size(sizeDp).clip(RoundedCornerShape(rad)).background(Brush.linearGradient(listOf(top, bot)))
            .border(if (bordered) 2.dp else 0.dp, if (bordered) Color.White else Color.Transparent, RoundedCornerShape(rad)),
        Alignment.Center
    ) { AsyncImage(ProfileStore.avatarUrl(profile), profile.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
}

@Composable
fun WhoIsWatchingOverlay(act: FragmentActivity, onSelected: () -> Unit) {
    val cfg = LocalConfiguration.current; val density = LocalDensity.current
    val isTv = remember(cfg) { (cfg.uiMode and Configuration.UI_MODE_TYPE_MASK) == Configuration.UI_MODE_TYPE_TELEVISION || cfg.screenWidthDp > cfg.screenHeightDp }
    val screenW = with(density) { cfg.screenWidthDp.dp.toPx() }; val screenH = with(density) { cfg.screenHeightDp.dp.toPx() }
    val avatarDp = if (isTv) 104.dp else 96.dp; val avatarPx = with(density) { avatarDp.toPx() }
    val list = ProfileStore.profiles

    var editMode by remember { mutableStateOf(false) }
    var picked by remember { mutableStateOf<UserProfile?>(null) }
    var stage by remember { mutableStateOf(0) }
    val posMap = remember { mutableStateMapOf<String, Offset>() }

    val animX = remember { Animatable(0f) }; val animY = remember { Animatable(0f) }; val animSize = remember { Animatable(avatarPx) }
    val gridAlpha by animateFloatAsState(if (stage >= 1) 0f else 1f, tween(450))
    val gridScale by animateFloatAsState(if (stage >= 1) 0.9f else 1f, tween(600))
    val bgAlpha by animateFloatAsState(if (stage >= 3) 0f else 1f, tween(320))
    val spinAlpha by animateFloatAsState(if (stage == 2) 1f else 0f, tween(250))
    val spinDeg by rememberInfiniteTransition().animateFloat(0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing)))

    LaunchedEffect(picked) {
        val prof = picked ?: return@LaunchedEffect
        val start = posMap[prof.id] ?: Offset((screenW - avatarPx) / 2f, (screenH - avatarPx) / 2f)
        animX.snapTo(start.x); animY.snapTo(start.y); animSize.snapTo(avatarPx); stage = 1
        val big = (screenW * if (isTv) 0.22f else 0.44f).coerceAtLeast(avatarPx * 1.4f)
        val cx = (screenW - big) / 2f; val cy = (screenH - big) / 2f - with(density) { 42.dp.toPx() }
        val sp = spring<Float>(0.72f, 140f)
        coroutineScope {
            launch { animX.animateTo(cx, sp) }; launch { animY.animateTo(cy, sp) }
            launch { animSize.animateTo(big, sp) }; launch { delay(550L); stage = 2 }
        }
        delay(950L); stage = 3
        val mini = with(density) { 24.dp.toPx() }
        val tx = screenW - with(density) { if (isTv) 220.dp.toPx() else 74.dp.toPx() }
        val ty = screenH - with(density) { 64.dp.toPx() }
        val fly = spring<Float>(0.82f, 170f)
        coroutineScope { launch { animX.animateTo(tx, fly) }; launch { animY.animateTo(ty, fly) }; launch { animSize.animateTo(mini, fly) } }
        delay(80L); onSelected()
    }

    fun openDialog(existing: UserProfile?) {
        val input = EditText(act).apply { setText(existing?.name.orEmpty()); hint = "Profile Name"; setTextColor(android.graphics.Color.WHITE); setHintTextColor(android.graphics.Color.GRAY); setPadding(48, 28, 48, 28) }
        var cIdx = existing?.colorIdx ?: (list.size % ProfileStore.AVATARS.size)
        AlertDialog.Builder(act, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(if (existing == null) "Add Profile" else "Edit Profile").setView(input)
            .setPositiveButton("Save") { _, _ -> if (existing == null) ProfileStore.addProfile(act, input.text.toString(), cIdx) else ProfileStore.updateProfile(act, existing.id, input.text.toString(), cIdx) }
            .setNeutralButton("Next Avatar") { _, _ -> cIdx = (cIdx + 1) % ProfileStore.AVATARS.size; if (existing != null) ProfileStore.updateProfile(act, existing.id, input.text.toString().ifBlank { existing.name }, cIdx) else ProfileStore.addProfile(act, input.text.toString(), cIdx) }
            .setNegativeButton(if (existing != null && list.size > 1) "Delete" else "Cancel") { _, _ -> if (existing != null && list.size > 1) ProfileStore.deleteProfile(act, existing.id) }.show()
    }

    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = bgAlpha))) {
        Column(Modifier.fillMaxSize().alpha(gridAlpha).graphicsLayer { scaleX = gridScale; scaleY = gridScale }.statusBarsPadding().navigationBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 20.dp)) {
                Text(if (editMode) "Manage Profiles" else "Who's Watching?", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.Center))
                Text(if (editMode) "Done" else "Edit", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.align(Alignment.CenterEnd).clip(RoundedCornerShape(8.dp)).clickable { editMode = !editMode }.padding(horizontal = 10.dp, vertical = 6.dp))
            }
            Spacer(Modifier.weight(0.45f))
            LazyVerticalGrid(GridCells.Fixed(if (isTv) 4 else 2), Modifier.widthIn(max = if (isTv) 620.dp else 280.dp), horizontalArrangement = Arrangement.spacedBy(22.dp), verticalArrangement = Arrangement.spacedBy(24.dp), contentPadding = PaddingValues(10.dp)) {
                items(list, key = { it.id }) { prof ->
                    var foc by remember { mutableStateOf(false) }
                    Column(Modifier.graphicsLayer { val s = if (foc) 1.07f else 1f; scaleX = s; scaleY = s }.onFocusChanged { foc = it.isFocused }.clickable(enabled = picked == null) { if (editMode) openDialog(prof) else { ProfileStore.select(act, prof); picked = prof } }, horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.onGloballyPositioned { posMap[prof.id] = it.positionInRoot() }, Alignment.Center) {
                            ProfileAvatarBox(prof, avatarDp, bordered = foc)
                            if (editMode) Box(Modifier.matchParentSize().clip(RoundedCornerShape(8.dp)).background(Color(0x99000000)), Alignment.Center) { Icon(Icons.Filled.Edit, "Edit", tint = Color.White, modifier = Modifier.size(28.dp)) }
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(prof.name, color = Color(0xFFE6E6EE), fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (list.size < 5) {
                    item(key = "add_prof") {
                        var foc by remember { mutableStateOf(false) }
                        Column(Modifier.graphicsLayer { val s = if (foc) 1.07f else 1f; scaleX = s; scaleY = s }.onFocusChanged { foc = it.isFocused }.clickable(enabled = picked == null) { openDialog(null) }, horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.size(avatarDp).clip(RoundedCornerShape(8.dp)).border(if (foc) 2.dp else 1.5.dp, if (foc) Color.White else Color(0xFF424242), RoundedCornerShape(8.dp)), Alignment.Center) { Icon(Icons.Filled.Add, "Add Profile", tint = Color.White, modifier = Modifier.size(42.dp)) }
                            Spacer(Modifier.height(8.dp)); Text("Add Profile", color = Color(0xFFE6E6EE), fontSize = 15.sp)
                        }
                    }
                }
            }
            Spacer(Modifier.weight(1f))
        }

        picked?.let { prof ->
            Box(Modifier.offset { IntOffset(animX.value.toInt(), animY.value.toInt()) }) { ProfileAvatarBox(prof, with(density) { animSize.value.toDp() }, radiusDp = if (stage >= 3) 5.dp else 12.dp) }
            if (spinAlpha > 0.01f) Canvas(Modifier.align(Alignment.Center).offset(y = 115.dp).size(56.dp).alpha(spinAlpha).graphicsLayer { rotationZ = spinDeg }) {
                drawArc(Color(0xFFE50914), 0f, 250f, false, style = Stroke(width = 5.dp.toPx(), cap = StrokeCap.Round))
            }
        }
    }
}


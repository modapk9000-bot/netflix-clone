package com.netflixclone.plugins

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.fragment.app.FragmentActivity
import com.netflixclone.screens.NightflixDevice
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject

data class UserProfile(
    val id: String,
    val name: String,
    val colorIdx: Int,
    val isKids: Boolean = false,
    val iconId: Int = -1,
    val avatarUrl: String? = null,
    val explicitIcon: Boolean = false
)

object ProfileStore {
    private const val PREFS = "netflix_profiles_v4"

    val AVATARS = listOf(
        Color(0xFF2B88D8) to Color(0xFF104B8F), Color(0xFFE50914) to Color(0xFF8E000A),
        Color(0xFFF39C12) to Color(0xFFB85B00), Color(0xFF22A06B) to Color(0xFF0E5E3C),
        Color(0xFF9B59B6) to Color(0xFF51236B), Color(0xFF00ACC1) to Color(0xFF005C6B)
    )

    var profiles by mutableStateOf<List<UserProfile>>(emptyList()); private set
    var activeProfile by mutableStateOf(UserProfile("1", "Main", 0, false, 0)); private set

    private fun safeColorIdx(raw: Int) = ((raw % AVATARS.size) + AVATARS.size) % AVATARS.size

    fun init(ctx: Context) {
        val p = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val loaded = decode(p.getString("profiles", null)).ifEmpty {
            listOf(
                UserProfile("1", "Main", 0, false, 0),
                UserProfile("2", "Guest", 1, false, 1),
                UserProfile("3", "Family", 2, false, 2),
                UserProfile("4", "Kids", 3, true, 8)
            ).also { save(ctx, it) }
        }
        profiles = loaded
        activeProfile = loaded.firstOrNull { it.id == p.getString("active_id", null) } ?: loaded.first()
        preloadProfileAvatars(ctx, loaded)
    }

    fun preloadAvatars(ctx: Context) {
        preloadProfileAvatars(ctx, profiles)
    }

    fun select(ctx: Context, profile: UserProfile) {
        activeProfile = profile
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("active_id", profile.id).apply()
    }

    fun addProfile(
        ctx: Context, name: String, colorIdx: Int, isKids: Boolean = false,
        iconId: Int = -1, avatarUrl: String? = null, explicitIcon: Boolean = false
    ) {
        val cIdx = safeColorIdx(colorIdx)
        val resolvedIcon = if (iconId in CLASSIC_PRESETS.indices) iconId else if (isKids) 8 else cIdx
        val item = UserProfile(
            "p_${System.currentTimeMillis()}",
            name.trim().ifBlank { "Profile ${profiles.size + 1}" },
            cIdx, isKids, resolvedIcon, avatarUrl, explicitIcon
        )
        val next = profiles + item; profiles = next; save(ctx, next); select(ctx, item)
        preloadProfileAvatars(ctx, next)
    }

    fun updateProfile(
        ctx: Context, id: String, name: String, colorIdx: Int, isKids: Boolean? = null,
        iconId: Int? = null, avatarUrl: String? = null, explicitIcon: Boolean? = null
    ) {
        val cIdx = safeColorIdx(colorIdx)
        val next = profiles.map {
            if (it.id == id) {
                val clean = name.trim().ifBlank { it.name.ifBlank { "Profile" } }
                it.copy(
                    name = clean, colorIdx = cIdx, isKids = isKids ?: it.isKids,
                    iconId = iconId ?: it.iconId, avatarUrl = avatarUrl,
                    explicitIcon = explicitIcon ?: it.explicitIcon
                )
            } else it
        }
        profiles = next; save(ctx, next)
        if (activeProfile.id == id) next.firstOrNull { it.id == id }?.let { activeProfile = it }
        preloadProfileAvatars(ctx, next)
    }

    fun deleteProfile(ctx: Context, id: String) {
        if (profiles.size <= 1) return
        val app = ctx.applicationContext
        val next = profiles.filterNot { it.id == id }; profiles = next; save(app, next)
        clearProfileStorage(app, id)
        if (activeProfile.id == id) select(app, next.first())
    }

    private fun clearProfileStorage(app: Context, pid: String) {
        val suf = if (pid.isBlank() || pid == "1") "" else "_$pid"
        listOf("nightflix_user_library", "nightflix_player_tracks", "nightflix_search_history").forEach { base ->
            val prefName = "$base$suf"
            runCatching {
                if (suf.isEmpty()) app.getSharedPreferences(prefName, Context.MODE_PRIVATE).edit().clear().apply()
                else app.deleteSharedPreferences(prefName)
            }
        }
        NotificationReadStore.clearForProfile(app, pid)
        WatchHistoryStore.invalidateCache()
    }

    fun avatarColors(profile: UserProfile): Pair<Color, Color> = resolveClassicPreset(profile).let { it.top to it.bot }

    private fun save(ctx: Context, list: List<UserProfile>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(
                JSONObject().put("id", it.id).put("n", it.name).put("c", safeColorIdx(it.colorIdx))
                    .put("k", it.isKids).put("ic", it.iconId).put("url", it.avatarUrl.orEmpty())
                    .put("ice", it.explicitIcon)
            )
        }
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("profiles", arr.toString()).apply()
    }

    private fun decode(raw: String?): List<UserProfile> = if (raw.isNullOrBlank()) emptyList() else runCatching {
        val arr = JSONArray(raw)
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            val kids = o.optBoolean("k", false)
            val c = safeColorIdx(o.optInt("c", i))
            val u = o.optString("url", "").ifBlank { null }
            val explicit = o.optBoolean("ice", u != null)
            val ic = when {
                !o.has("ic") -> if (kids) 8 else c
                kids && !explicit && u == null -> 8
                else -> o.optInt("ic", if (kids) 8 else c)
            }
            UserProfile(o.optString("id", "p$i"), o.optString("n", "Profile").ifBlank { "Profile" }, c, kids, ic, u, explicit)
        }
    }.getOrDefault(emptyList())
}

@Composable
fun ProfileAvatarBox(profile: UserProfile, sizeDp: Dp, bordered: Boolean = false, radiusDp: Dp? = null) {
    RenderProfileAvatar(profile, sizeDp, bordered, radiusDp)
}

@Composable
fun WhoIsWatchingOverlay(
    act: FragmentActivity,
    targetCenter: Offset? = null,
    targetSizePx: Float = 0f,
    onManage: (() -> Unit)? = null,
    onSelected: () -> Unit
) {
    val cfg = LocalConfiguration.current; val d = LocalDensity.current
    val isTv = remember(act) { NightflixDevice.isTv(act) }
    val avDp = if (isTv) 114.dp else 102.dp; val avPx = with(d) { avDp.toPx() }
    val zoomScale = if (isTv) 1.28f else 1.44f
    val zoomShiftUpDp = if (isTv) 26.dp else 32.dp
    val spinnerOffsetDp = (avDp * zoomScale) / 2f - zoomShiftUpDp + 26.dp
    val list = ProfileStore.profiles

    val focusRequesters = remember(list.size) { List(list.size) { FocusRequester() } }
    val initialIdx = remember(list) {
        list.indexOfFirst { it.id == ProfileStore.activeProfile.id }.takeIf { it >= 0 } ?: 0
    }

    var rootPos by remember { mutableStateOf(Offset.Zero) }
    var ovW by remember { mutableStateOf(with(d) { cfg.screenWidthDp.dp.toPx() }) }
    var ovH by remember { mutableStateOf(with(d) { cfg.screenHeightDp.dp.toPx() }) }
    val posMap = remember { mutableStateMapOf<String, Offset>() }

    val latestRootPos by rememberUpdatedState(rootPos)
    val latestW by rememberUpdatedState(ovW)
    val latestH by rememberUpdatedState(ovH)
    val latestOnSelected by rememberUpdatedState(onSelected)

    var picked by remember { mutableStateOf<UserProfile?>(null) }
    var animReady by remember { mutableStateOf(false) }
    var stage by remember { mutableStateOf(0) }

    val enterAlpha = remember { Animatable(0f) }
    val enterScale = remember { Animatable(0.96f) }

    LaunchedEffect(Unit) {
        ProfileStore.preloadAvatars(act)
        delay(60L)
        coroutineScope {
            launch { enterAlpha.animateTo(1f, tween(220, easing = FastOutSlowInEasing)) }
            launch { enterScale.animateTo(1f, tween(240, easing = FastOutSlowInEasing)) }
        }
    }

    LaunchedEffect(list.size, initialIdx, picked) {
        if (picked == null && list.isNotEmpty() && initialIdx in focusRequesters.indices) {
            delay(130L)
            runCatching { focusRequesters[initialIdx].requestFocus() }
        }
    }

    val tx = remember { Animatable(0f) }; val ty = remember { Animatable(0f) }
    val sc = remember { Animatable(1f) }; val avAlpha = remember { Animatable(1f) }
    val gridAlpha by animateFloatAsState(if (stage >= 1) 0f else 1f, tween(140, easing = FastOutSlowInEasing))
    val gridScale by animateFloatAsState(if (stage >= 1) 0.90f else 1f, tween(160, easing = FastOutSlowInEasing))
    val bgAlpha by animateFloatAsState(if (stage >= 3) 0f else 1f, tween(220, easing = FastOutSlowInEasing))
    val spinAlpha by animateFloatAsState(if (stage == 2) 1f else 0f, tween(140))
    val spinDeg by rememberInfiniteTransition().animateFloat(0f, 360f, infiniteRepeatable(tween(720, easing = LinearEasing)))

    LaunchedEffect(picked) {
        val prof = picked ?: return@LaunchedEffect
        val rp0 = latestRootPos; val w0 = latestW.coerceAtLeast(1f); val h0 = latestH.coerceAtLeast(1f)
        val raw = posMap[prof.id]
        val sx = if (raw != null) raw.x - rp0.x else (w0 - avPx) / 2f
        val sy = if (raw != null) raw.y - rp0.y else (h0 - avPx) / 2f
        tx.snapTo(sx); ty.snapTo(sy); sc.snapTo(1f); avAlpha.snapTo(1f)
        animReady = true; stage = 1

        val cx = (w0 - avPx) / 2f; val cy = (h0 - avPx) / 2f - with(d) { zoomShiftUpDp.toPx() }
        val zoom = tween<Float>(220, easing = FastOutSlowInEasing)
        coroutineScope {
            launch { tx.animateTo(cx, zoom) }
            launch { ty.animateTo(cy, zoom) }
            launch { sc.animateTo(zoomScale, zoom) }
        }
        stage = 2
        delay(240L)
        stage = 3

        val exitSpec = tween<Float>(220, easing = FastOutSlowInEasing)
        coroutineScope {
            launch { sc.animateTo(zoomScale * 0.86f, exitSpec) }
            launch { avAlpha.animateTo(0f, exitSpec) }
        }
        latestOnSelected()
    }

    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = bgAlpha)).onGloballyPositioned { c ->
        rootPos = c.positionInWindow(); if (c.size.width > 0) ovW = c.size.width.toFloat(); if (c.size.height > 0) ovH = c.size.height.toFloat()
    }) {
        if (gridAlpha > 0.01f) {
            Column(
                Modifier.fillMaxSize()
                    .graphicsLayer {
                        alpha = enterAlpha.value * gridAlpha
                        val s = enterScale.value * gridScale
                        scaleX = s; scaleY = s
                    }
                    .statusBarsPadding().navigationBarsPadding(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(Modifier.fillMaxWidth().height(if (isTv) 76.dp else 62.dp).padding(horizontal = 16.dp), Alignment.Center) {
                    Text("Who's Watching?", color = Color.White, fontSize = if (isTv) 26.sp else 21.sp, fontWeight = FontWeight.Bold)
                    if (!isTv && onManage != null) {
                        Box(
                            Modifier.align(Alignment.CenterEnd).size(38.dp).clip(CircleShape).clickable { onManage() },
                            Alignment.Center
                        ) {
                            Icon(Icons.Filled.Edit, "Manage Profiles", tint = Color(0xFFD0D0DC), modifier = Modifier.size(20.dp))
                        }
                    }
                }
                Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        LazyVerticalGrid(
                            GridCells.Fixed(if (isTv) list.size.coerceIn(1, 5) else 2),
                            Modifier.widthIn(max = if (isTv) 760.dp else 300.dp),
                            horizontalArrangement = Arrangement.spacedBy(if (isTv) 28.dp else 26.dp),
                            verticalArrangement = Arrangement.spacedBy(26.dp),
                            contentPadding = PaddingValues(14.dp)
                        ) {
                            itemsIndexed(list, key = { _, it -> it.id }) { idx, prof ->
                                var f by remember { mutableStateOf(false) }
                                val hide = animReady && picked?.id == prof.id
                                fun choose() {
                                    if (picked == null) { ProfileStore.select(act, prof); picked = prof }
                                }
                                Column(
                                    Modifier
                                        .graphicsLayer { val s = if (f) 1.09f else 1f; scaleX = s; scaleY = s; alpha = if (hide) 0f else 1f }
                                        .focusRequester(focusRequesters[idx])
                                        .onFocusChanged { f = it.isFocused || it.hasFocus }
                                        .onPreviewKeyEvent { ev ->
                                            if (ev.type == KeyEventType.KeyDown && (ev.key == Key.DirectionCenter || ev.key == Key.Enter || ev.key == Key.NumPadEnter)) {
                                                choose(); true
                                            } else false
                                        }
                                        .clickable(enabled = picked == null, onClick = ::choose)
                                        .padding(4.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Box(
                                        Modifier.onGloballyPositioned { posMap[prof.id] = it.positionInWindow() }
                                            .clip(RoundedCornerShape(10.dp))
                                            .border(if (f) 3.dp else 0.dp, if (f) Color.White else Color.Transparent, RoundedCornerShape(10.dp))
                                    ) {
                                        ProfileAvatarBox(prof, avDp, bordered = f, radiusDp = 10.dp)
                                        if (prof.isKids && prof.avatarUrl != null) {
                                            Text("KIDS", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Black, modifier = Modifier.align(Alignment.TopStart).padding(5.dp).clip(RoundedCornerShape(4.dp)).background(Color(0xD9E50914)).padding(horizontal = 5.dp, vertical = 1.dp))
                                        }
                                    }
                                    Spacer(Modifier.height(10.dp))
                                    Text(
                                        prof.name,
                                        color = if (f) Color.White else Color(0xFFD6D6E2),
                                        fontSize = if (isTv) 16.sp else 15.sp,
                                        fontWeight = if (f) FontWeight.ExtraBold else FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        if (isTv && onManage != null) {
                            Spacer(Modifier.height(22.dp))
                            var mf by remember { mutableStateOf(false) }
                            Row(
                                Modifier
                                    .graphicsLayer { val s = if (mf) 1.06f else 1f; scaleX = s; scaleY = s }
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (mf) Color.White else Color(0x22FFFFFF))
                                    .border(if (mf) 2.dp else 1.dp, if (mf) Color.White else Color(0x44FFFFFF), RoundedCornerShape(8.dp))
                                    .onFocusChanged { mf = it.isFocused || it.hasFocus }
                                    .clickable { onManage() }
                                    .padding(horizontal = 20.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Filled.Edit, null, tint = if (mf) Color.Black else Color.White, modifier = Modifier.size(16.dp))
                                Text("Manage Profiles", color = if (mf) Color.Black else Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
        if (animReady) picked?.let { prof ->
            Box(Modifier.graphicsLayer { translationX = tx.value; translationY = ty.value; scaleX = sc.value; scaleY = sc.value; alpha = avAlpha.value; transformOrigin = TransformOrigin.Center }) {
                ProfileAvatarBox(prof, avDp, radiusDp = 10.dp)
            }
            if (spinAlpha > 0.01f) Canvas(Modifier.align(Alignment.Center).offset(y = spinnerOffsetDp).size(40.dp).graphicsLayer { alpha = spinAlpha; rotationZ = spinDeg }) {
                drawArc(Color(0xFFE50914), 0f, 250f, false, style = Stroke(3.8.dp.toPx(), cap = StrokeCap.Round))
            }
        }
    }
}

@Composable
fun ManageProfilesOverlay(act: FragmentActivity, onClose: () -> Unit) {
    val isTv = remember(act) { NightflixDevice.isTv(act) }
    val avDp = if (isTv) 110.dp else 96.dp; val list = ProfileStore.profiles
    var editingProfile by remember { mutableStateOf<UserProfile?>(null) }
    var showEditor by remember { mutableStateOf(false) }
    val firstFocus = remember { FocusRequester() }

    BackHandler(enabled = !showEditor) { onClose() }

    LaunchedEffect(showEditor, list.size) {
        if (!showEditor && list.isNotEmpty()) {
            delay(100L)
            runCatching { firstFocus.requestFocus() }
        }
    }

    if (showEditor) {
        NetflixProfileEditorScreen(act, editingProfile, list.size > 1, list.size % 8) { showEditor = false }
        return
    }

    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            var bf by remember { mutableStateOf(false) }
            Box(
                Modifier.size(38.dp).clip(CircleShape)
                    .background(if (bf) Color(0x36FFFFFF) else Color.Transparent)
                    .border(if (bf) 2.dp else 0.dp, if (bf) Color.White else Color.Transparent, CircleShape)
                    .onFocusChanged { bf = it.isFocused || it.hasFocus }
                    .clickable(onClick = onClose),
                Alignment.Center
            ) { Icon(Icons.Filled.ArrowBack, "Back", tint = Color.White, modifier = Modifier.size(22.dp)) }
            Spacer(Modifier.width(10.dp)); Text("Manage Profiles", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
        Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
            LazyVerticalGrid(
                GridCells.Fixed(if (isTv) (list.size + if (list.size < 5) 1 else 0).coerceIn(1, 5) else 2),
                Modifier.widthIn(max = if (isTv) 760.dp else 284.dp),
                horizontalArrangement = Arrangement.spacedBy(24.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp),
                contentPadding = PaddingValues(14.dp)
            ) {
                itemsIndexed(list, key = { _, it -> it.id }) { idx, prof ->
                    var f by remember { mutableStateOf(false) }
                    Column(
                        Modifier
                            .graphicsLayer { val s = if (f) 1.08f else 1f; scaleX = s; scaleY = s }
                            .then(if (idx == 0) Modifier.focusRequester(firstFocus) else Modifier)
                            .onFocusChanged { f = it.isFocused || it.hasFocus }
                            .clickable { editingProfile = prof; showEditor = true }
                            .padding(4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            Modifier.size(avDp)
                                .clip(RoundedCornerShape(10.dp))
                                .border(if (f) 3.dp else 0.dp, if (f) Color.White else Color.Transparent, RoundedCornerShape(10.dp)),
                            Alignment.Center
                        ) {
                            ProfileAvatarBox(prof, avDp, bordered = f, radiusDp = 10.dp)
                            Box(Modifier.fillMaxSize().clip(RoundedCornerShape(10.dp)).background(Color(0x78000000)), Alignment.Center) {
                                Icon(Icons.Filled.Edit, "Edit ${prof.name}", tint = Color.White, modifier = Modifier.size(28.dp))
                            }
                        }
                        Spacer(Modifier.height(8.dp)); Text(prof.name, color = if (f) Color.White else Color(0xFFB4B4C2), fontSize = 15.sp, fontWeight = if (f) FontWeight.Bold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (list.size < 5) item(key = "add_prof") {
                    var f by remember { mutableStateOf(false) }
                    Column(
                        Modifier
                            .graphicsLayer { val s = if (f) 1.08f else 1f; scaleX = s; scaleY = s }
                            .onFocusChanged { f = it.isFocused || it.hasFocus }
                            .clickable { editingProfile = null; showEditor = true }
                            .padding(4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(Modifier.size(avDp).clip(RoundedCornerShape(10.dp)).border(if (f) 3.dp else 1.5.dp, if (f) Color.White else Color(0xFF424242), RoundedCornerShape(10.dp)), Alignment.Center) { Icon(Icons.Filled.Add, "Add Profile", tint = Color.White, modifier = Modifier.size(38.dp)) }
                        Spacer(Modifier.height(8.dp)); Text("Add Profile", color = if (f) Color.White else Color(0xFFB4B4C2), fontSize = 15.sp, fontWeight = if (f) FontWeight.Bold else FontWeight.Normal)
                    }
                }
            }
        }
    }
}

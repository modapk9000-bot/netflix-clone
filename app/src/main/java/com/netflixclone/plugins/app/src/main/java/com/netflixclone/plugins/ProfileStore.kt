package com.netflixclone.plugins

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap

data class UserProfile(
    val id: String,
    val name: String,
    val colorIdx: Int,
    val isKids: Boolean = false,
    val imagePath: String? = null
)

object ProfileStore {
    private const val PREFS = "netflix_profiles_v4"
    private val bitmapCache = ConcurrentHashMap<String, ImageBitmap>()

    val AVATARS = listOf(
        Color(0xFF2B88D8) to Color(0xFF104B8F), Color(0xFFE50914) to Color(0xFF8E000A),
        Color(0xFFF39C12) to Color(0xFFB85B00), Color(0xFF22A06B) to Color(0xFF0E5E3C),
        Color(0xFF9B59B6) to Color(0xFF51236B), Color(0xFF00ACC1) to Color(0xFF005C6B)
    )

    var profiles by mutableStateOf<List<UserProfile>>(emptyList()); private set
    var activeProfile by mutableStateOf(UserProfile("1", "Main", 0)); private set

    fun init(ctx: Context) {
        val p = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val loaded = decode(p.getString("profiles", null)).ifEmpty {
            listOf(UserProfile("1", "Main", 0), UserProfile("2", "Guest", 1), UserProfile("3", "Family", 2), UserProfile("4", "Kids", 3, true)).also { save(ctx, it) }
        }
        loaded.forEach { it.imagePath?.let(::loadAvatarBitmap) }
        profiles = loaded
        activeProfile = loaded.firstOrNull { it.id == p.getString("active_id", null) } ?: loaded.first()
    }

    fun select(ctx: Context, profile: UserProfile) {
        activeProfile = profile
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("active_id", profile.id).apply()
    }

    fun addProfile(ctx: Context, name: String, colorIdx: Int, isKids: Boolean = false, imagePath: String? = null) {
        val item = UserProfile("p_${System.currentTimeMillis()}", name.trim().ifBlank { "Profile ${profiles.size + 1}" }, colorIdx % AVATARS.size, isKids, imagePath)
        val next = profiles + item; profiles = next; save(ctx, next); select(ctx, item)
    }

    fun updateProfile(ctx: Context, id: String, name: String, colorIdx: Int, imagePath: String? = null) {
        val idx = colorIdx % AVATARS.size; val clean = name.trim().ifBlank { "Profile" }
        val next = profiles.map { if (it.id == id) it.copy(name = clean, colorIdx = idx, imagePath = imagePath) else it }
        profiles = next; save(ctx, next); if (activeProfile.id == id) activeProfile = next.first { it.id == id }
    }

    fun deleteProfile(ctx: Context, id: String) {
        if (profiles.size <= 1) return
        profiles.firstOrNull { it.id == id }?.imagePath?.let(::deleteAvatarFile)
        val next = profiles.filterNot { it.id == id }; profiles = next; save(ctx, next)
        if (activeProfile.id == id) select(ctx, next.first())
    }

    fun avatarColors(profile: UserProfile) = AVATARS[profile.colorIdx.coerceIn(0, AVATARS.lastIndex)]

    fun loadAvatarBitmap(path: String?): ImageBitmap? {
        if (path.isNullOrBlank()) return null
        bitmapCache[path]?.let { return it }
        val f = File(path).takeIf { it.exists() && it.length() > 0L } ?: return null
        return runCatching { BitmapFactory.decodeFile(f.absolutePath)?.asImageBitmap() }.getOrNull()?.also { bitmapCache[path] = it }
    }

    fun deleteAvatarFile(path: String?) {
        if (path.isNullOrBlank()) return
        bitmapCache.remove(path)
        runCatching { File(path).delete() }
    }

    suspend fun saveAvatarFromUri(ctx: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            val cr = ctx.applicationContext.contentResolver
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            val maxDim = maxOf(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
            var sample = 1
            while (maxDim / (sample * 2) >= 512) sample *= 2

            val raw = cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
                ?: return@withContext null

            val deg = runCatching {
                cr.openInputStream(uri)?.use { inp ->
                    when (ExifInterface(inp).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                        ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                        ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                        ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                        else -> 0f
                    }
                } ?: 0f
            }.getOrDefault(0f)

            val rotated = if (deg != 0f) {
                val m = Matrix().apply { postRotate(deg) }
                Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true).also { if (it !== raw) raw.recycle() }
            } else raw

            val side = minOf(rotated.width, rotated.height)
            val cropped = Bitmap.createBitmap(rotated, (rotated.width - side) / 2, (rotated.height - side) / 2, side, side)
            if (cropped !== rotated) rotated.recycle()

            val finalBmp = if (side > 384) Bitmap.createScaledBitmap(cropped, 384, 384, true).also { if (it !== cropped) cropped.recycle() } else cropped
            val dir = File(ctx.applicationContext.filesDir, "profile_avatars").apply { if (!exists()) mkdirs() }
            val out = File(dir, "av_${System.currentTimeMillis()}.jpg")
            FileOutputStream(out).use { finalBmp.compress(Bitmap.CompressFormat.JPEG, 88, it) }
            bitmapCache[out.absolutePath] = finalBmp.asImageBitmap()
            out.absolutePath
        }.getOrNull()
    }

    private fun save(ctx: Context, list: List<UserProfile>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().put("id", it.id).put("n", it.name).put("c", it.colorIdx).put("k", it.isKids).put("img", it.imagePath.orEmpty()))
        }
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("profiles", arr.toString()).apply()
    }

    private fun decode(raw: String?): List<UserProfile> = if (raw.isNullOrBlank()) emptyList() else runCatching {
        val arr = JSONArray(raw)
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            UserProfile(o.optString("id", "p$i"), o.optString("n", "Profile"), o.optInt("c", i % AVATARS.size), o.optBoolean("k", false), o.optString("img").ifBlank { null })
        }
    }.getOrDefault(emptyList())
}

private val KIDS_STRIPES = listOf(Color(0xFF43B54A), Color(0xFF91D04F), Color(0xFFFFD43B), Color(0xFFFF6B9D), Color(0xFF8C52FF), Color(0xFF38B6FF))

@Composable
fun ProfileAvatarBox(profile: UserProfile, sizeDp: Dp, bordered: Boolean = false, radiusDp: Dp? = null) {
    val (top, bot) = ProfileStore.avatarColors(profile)
    val rad = radiusDp ?: if (sizeDp > 40.dp) 8.dp else if (sizeDp > 26.dp) 6.dp else 5.dp
    val customBmp = remember(profile.imagePath) { ProfileStore.loadAvatarBitmap(profile.imagePath) }
    Box(
        Modifier.size(sizeDp).clip(RoundedCornerShape(rad)).background(Brush.linearGradient(listOf(top, bot)))
            .border(if (bordered) 2.dp else 0.dp, if (bordered) Color.White else Color.Transparent, RoundedCornerShape(rad)),
        Alignment.Center
    ) {
        when {
            customBmp != null -> Image(customBmp, profile.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            profile.isKids -> {
                Row(Modifier.fillMaxSize()) { KIDS_STRIPES.forEach { Box(Modifier.weight(1f).fillMaxHeight().background(it)) } }
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x22000000), Color(0x44000000)))))
                Text("kids", color = Color.White, fontSize = (sizeDp.value * 0.30f).sp, fontWeight = FontWeight.Black, letterSpacing = (-0.5).sp)
            }
            else -> Canvas(Modifier.fillMaxSize()) {
                val w = size.width; val h = size.height
                drawRect(Brush.verticalGradient(listOf(Color(0x2EFFFFFF), Color.Transparent), 0f, h * 0.45f))
                drawCircle(Color.White, w * 0.072f, Offset(w * 0.30f, h * 0.37f))
                drawCircle(Color.White, w * 0.072f, Offset(w * 0.70f, h * 0.37f))
                drawArc(Color.White, 14f, 148f, false, Offset(w * 0.21f, h * 0.42f), Size(w * 0.58f, h * 0.32f), style = Stroke((w * 0.078f).coerceAtLeast(1.8f), cap = StrokeCap.Round))
            }
        }
    }
}

@Composable
fun WhoIsWatchingOverlay(act: FragmentActivity, targetCenter: Offset? = null, targetSizePx: Float = 0f, onSelected: () -> Unit) {
    val cfg = LocalConfiguration.current; val d = LocalDensity.current
    val isTv = remember(cfg) { (cfg.uiMode and Configuration.UI_MODE_TYPE_MASK) == Configuration.UI_MODE_TYPE_TELEVISION || cfg.screenWidthDp > cfg.screenHeightDp }
    val avDp = if (isTv) 104.dp else 98.dp; val avPx = with(d) { avDp.toPx() }
    val list = ProfileStore.profiles

    var rootPos by remember { mutableStateOf(Offset.Zero) }
    var ovW by remember { mutableStateOf(with(d) { cfg.screenWidthDp.dp.toPx() }) }
    var ovH by remember { mutableStateOf(with(d) { cfg.screenHeightDp.dp.toPx() }) }
    val posMap = remember { mutableStateMapOf<String, Offset>() }

    var picked by remember { mutableStateOf<UserProfile?>(null) }
    var animReady by remember { mutableStateOf(false) }
    var stage by remember { mutableStateOf(0) }

    val tx = remember { Animatable(0f) }; val ty = remember { Animatable(0f) }
    val sc = remember { Animatable(1f) }; val avAlpha = remember { Animatable(1f) }
    val gridAlpha by animateFloatAsState(if (stage >= 1) 0f else 1f, tween(240, easing = FastOutSlowInEasing))
    val gridScale by animateFloatAsState(if (stage >= 1) 0.92f else 1f, tween(260, easing = FastOutSlowInEasing))
    val bgAlpha by animateFloatAsState(if (stage >= 3) 0f else 1f, tween(280, easing = FastOutSlowInEasing))
    val spinAlpha by animateFloatAsState(if (stage == 2) 1f else 0f, tween(160))
    val spinDeg by rememberInfiniteTransition().animateFloat(0f, 360f, infiniteRepeatable(tween(720, easing = LinearEasing)))

    LaunchedEffect(picked) {
        val prof = picked ?: return@LaunchedEffect
        val raw = posMap[prof.id]
        val sx = if (raw != null) raw.x - rootPos.x else (ovW - avPx) / 2f
        val sy = if (raw != null) raw.y - rootPos.y else (ovH - avPx) / 2f
        tx.snapTo(sx); ty.snapTo(sy); sc.snapTo(1f); avAlpha.snapTo(1f)
        animReady = true; stage = 1

        val cx = (ovW - avPx) / 2f; val cy = (ovH - avPx) / 2f - with(d) { 42.dp.toPx() }
        val zoom = tween<Float>(320, easing = FastOutSlowInEasing)
        coroutineScope { launch { tx.animateTo(cx, zoom) }; launch { ty.animateTo(cy, zoom) }; launch { sc.animateTo(if (isTv) 1.45f else 1.72f, zoom) } }
        stage = 2; delay(380L); stage = 3

        val dest = if (targetCenter != null) Offset(targetCenter.x - rootPos.x, targetCenter.y - rootPos.y)
        else Offset(ovW - with(d) { if (isTv) 210.dp.toPx() else 68.dp.toPx() }, ovH - with(d) { 52.dp.toPx() })
        val fSz = if (targetSizePx > 4f) targetSizePx else with(d) { 22.dp.toPx() }
        val fly = tween<Float>(310, easing = FastOutSlowInEasing)
        coroutineScope {
            launch { tx.animateTo(dest.x - avPx / 2f, fly) }; launch { ty.animateTo(dest.y - avPx / 2f, fly) }
            launch { sc.animateTo((fSz / avPx).coerceIn(0.15f, 0.5f), fly) }; launch { delay(230L); avAlpha.animateTo(0f, tween(80)) }
        }
        onSelected()
    }

    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = bgAlpha)).onGloballyPositioned { c ->
        rootPos = c.positionInWindow(); if (c.size.width > 0) ovW = c.size.width.toFloat(); if (c.size.height > 0) ovH = c.size.height.toFloat()
    }) {
        if (gridAlpha > 0.01f) {
            Column(Modifier.fillMaxSize().graphicsLayer { alpha = gridAlpha; scaleX = gridScale; scaleY = gridScale }.statusBarsPadding().navigationBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.fillMaxWidth().height(56.dp), Alignment.Center) { Text("Who's Watching?", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold) }
                Spacer(Modifier.weight(0.55f))
                LazyVerticalGrid(GridCells.Fixed(if (isTv) 4 else 2), Modifier.widthIn(max = if (isTv) 620.dp else 284.dp), horizontalArrangement = Arrangement.spacedBy(24.dp), verticalArrangement = Arrangement.spacedBy(26.dp), contentPadding = PaddingValues(10.dp)) {
                    items(list, key = { it.id }) { prof ->
                        var f by remember { mutableStateOf(false) }; val hide = animReady && picked?.id == prof.id
                        Column(Modifier.graphicsLayer { val s = if (f) 1.07f else 1f; scaleX = s; scaleY = s; alpha = if (hide) 0f else 1f }.onFocusChanged { f = it.isFocused }.clickable(enabled = picked == null) { ProfileStore.select(act, prof); picked = prof }, horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.onGloballyPositioned { posMap[prof.id] = it.positionInWindow() }) { ProfileAvatarBox(prof, avDp, bordered = f) }
                            Spacer(Modifier.height(9.dp)); Text(prof.name, color = Color(0xFFE6E6EE), fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
            }
        }
        if (animReady) picked?.let { prof ->
            Box(Modifier.graphicsLayer { translationX = tx.value; translationY = ty.value; scaleX = sc.value; scaleY = sc.value; alpha = avAlpha.value; transformOrigin = TransformOrigin.Center }) { ProfileAvatarBox(prof, avDp, radiusDp = 8.dp) }
            if (spinAlpha > 0.01f) Canvas(Modifier.align(Alignment.Center).offset(y = 112.dp).size(46.dp).graphicsLayer { alpha = spinAlpha; rotationZ = spinDeg }) { drawArc(Color(0xFFE50914), 0f, 250f, false, style = Stroke(4.5.dp.toPx(), cap = StrokeCap.Round)) }
        }
    }
}

@Composable
fun ManageProfilesOverlay(act: FragmentActivity, onClose: () -> Unit) {
    val cfg = LocalConfiguration.current
    val isTv = remember(cfg) { (cfg.uiMode and Configuration.UI_MODE_TYPE_MASK) == Configuration.UI_MODE_TYPE_TELEVISION || cfg.screenWidthDp > cfg.screenHeightDp }
    val avDp = if (isTv) 104.dp else 96.dp; val list = ProfileStore.profiles
    var editingProfile by remember { mutableStateOf<UserProfile?>(null) }
    var showEditor by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(38.dp).clip(CircleShape).clickable(onClick = onClose), Alignment.Center) { Icon(Icons.Filled.ArrowBack, "Back", tint = Color.White, modifier = Modifier.size(22.dp)) }
                Spacer(Modifier.width(10.dp)); Text("Manage Profiles", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.weight(0.45f))
            LazyVerticalGrid(GridCells.Fixed(if (isTv) 4 else 2), Modifier.widthIn(max = if (isTv) 620.dp else 284.dp), horizontalArrangement = Arrangement.spacedBy(24.dp), verticalArrangement = Arrangement.spacedBy(24.dp), contentPadding = PaddingValues(10.dp)) {
                items(list, key = { it.id }) { prof ->
                    var f by remember { mutableStateOf(false) }
                    Column(Modifier.graphicsLayer { val s = if (f) 1.07f else 1f; scaleX = s; scaleY = s }.onFocusChanged { f = it.isFocused }.clickable { editingProfile = prof; showEditor = true }, horizontalAlignment = Alignment.CenterHorizontally) {
                        Box {
                            ProfileAvatarBox(prof, avDp, bordered = f)
                            Box(Modifier.matchParentSize().clip(RoundedCornerShape(8.dp)).background(Color(0x4D000000)))
                            Box(Modifier.align(Alignment.TopEnd).padding(6.dp).size(28.dp).clip(CircleShape).background(Color(0xCC14141C)).border(1.dp, Color(0x66FFFFFF), CircleShape), Alignment.Center) { Icon(Icons.Filled.Edit, "Edit", tint = Color.White, modifier = Modifier.size(15.dp)) }
                        }
                        Spacer(Modifier.height(8.dp)); Text(prof.name, color = Color(0xFFE6E6EE), fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (list.size < 5) item(key = "add_prof") {
                    var f by remember { mutableStateOf(false) }
                    Column(Modifier.graphicsLayer { val s = if (f) 1.07f else 1f; scaleX = s; scaleY = s }.onFocusChanged { f = it.isFocused }.clickable { editingProfile = null; showEditor = true }, horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.size(avDp).clip(RoundedCornerShape(8.dp)).border(if (f) 2.dp else 1.5.dp, if (f) Color.White else Color(0xFF424242), RoundedCornerShape(8.dp)), Alignment.Center) { Icon(Icons.Filled.Add, "Add Profile", tint = Color.White, modifier = Modifier.size(40.dp)) }
                        Spacer(Modifier.height(8.dp)); Text("Add Profile", color = Color(0xFFE6E6EE), fontSize = 15.sp)
                    }
                }
            }
            Spacer(Modifier.weight(1f))
        }

        if (showEditor) {
            ProfileEditorDialog(
                ctx = act,
                existing = editingProfile,
                canDelete = list.size > 1,
                defaultColorIdx = list.size,
                onDismiss = { showEditor = false },
                onSaved = { showEditor = false }
            )
        }
    }
}

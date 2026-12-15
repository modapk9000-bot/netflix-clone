package com.netflixclone.plugins

import android.app.AlertDialog
import android.content.Context
import android.content.res.Configuration
import android.net.Uri
import android.widget.EditText
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class UserProfile(val id: String, val name: String, val colorIdx: Int, val isKids: Boolean = false)

object NetflixBootstrapper {
    private const val FALLBACK_REPO = "https://raw.githubusercontent.com/RVRBEAST76/allforu-repo/builds/repo.json"
    private val lock = Mutex()

    suspend fun ensureNetflixReady(context: Context): Boolean = withContext(Dispatchers.IO) {
        val ctx = context.applicationContext
        lock.withLock {
            val pm = PluginManager.getInstance(ctx)
            if (pm.getInstalledPlugins().isNotEmpty()) {
                val nf = pm.getInstalledPlugins().firstOrNull { it.name.equals("Netflix", true) }
                if (nf != null) {
                    if (!nf.enabled) pm.setPluginEnabled(nf.id, true)
                    if (pm.getSelectedProviderName().isNullOrBlank()) pm.setSelectedProviderName(nf.name)
                }
                return@withLock pm.getInstalledPlugins().any { it.enabled }
            }
            var ok = false
            val assetCs3 = runCatching { ctx.assets.list("")?.firstOrNull { it.endsWith(".cs3", true) } }.getOrNull()
            if (assetCs3 != null) {
                ok = runCatching {
                    val out = File(ctx.cacheDir, "builtin_netflix.cs3")
                    ctx.assets.open(assetCs3).use { inp -> out.outputStream().use { inp.copyTo(it) } }
                    pm.installFromUri(Uri.fromFile(out)).isSuccess
                }.getOrDefault(false)
            }
            if (!ok) {
                val repo = withTimeoutOrNull(14_000L) { pm.fetchRepoPlugins(FALLBACK_REPO) }
                val target = repo?.getOrNull()?.firstOrNull { it.name.contains("allott", true) || it.name.contains("netflix", true) }
                if (target != null) ok = withTimeoutOrNull(20_000L) { pm.installSinglePluginFromUrl(target.url) }?.isSuccess == true
            }
            if (ok) {
                val all = pm.getInstalledPlugins()
                val nf = all.firstOrNull { it.name.equals("Netflix", true) }
                if (nf != null) {
                    all.forEach { p -> if (!p.name.equals("Netflix", true)) pm.setPluginEnabled(p.id, false) }
                    pm.setPluginEnabled(nf.id, true)
                    pm.setSelectedProviderName(nf.name)
                }
            }
            pm.getInstalledPlugins().any { it.enabled }
        }
    }
}

object ProfileStore {
    private const val PREFS = "netflix_profiles_v2"
    private const val KEY_LIST = "profiles"
    private const val KEY_ACTIVE = "active_id"

    val AVATARS = listOf(
        Color(0xFF2B88D8) to Color(0xFF145299),
        Color(0xFFE50914) to Color(0xFF8B0000),
        Color(0xFF22A06B) to Color(0xFF0E5E3C),
        Color(0xFFE67E22) to Color(0xFF9C4A08),
        Color(0xFF8E44AD) to Color(0xFF4A1B66),
        Color(0xFF00ACC1) to Color(0xFF006064)
    )

    var profiles by mutableStateOf<List<UserProfile>>(emptyList()); private set
    var activeProfile by mutableStateOf(UserProfile("p1", "Profile 1", 0)); private set

    fun init(ctx: Context) {
        val p = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val loaded = decode(p.getString(KEY_LIST, null)).ifEmpty {
            listOf(UserProfile("p1", "Main", 0), UserProfile("p2", "Kids", 2, isKids = true)).also { save(ctx, it) }
        }
        profiles = loaded
        val savedId = p.getString(KEY_ACTIVE, null)
        activeProfile = loaded.firstOrNull { it.id == savedId } ?: loaded.first()
    }

    fun select(ctx: Context, profile: UserProfile) {
        activeProfile = profile
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_ACTIVE, profile.id).apply()
    }

    fun addProfile(ctx: Context, name: String, colorIdx: Int) {
        val item = UserProfile("p_${System.currentTimeMillis()}", name.trim().ifBlank { "Profile ${profiles.size + 1}" }, colorIdx % AVATARS.size)
        val next = profiles + item; profiles = next; save(ctx, next); select(ctx, item)
    }

    fun updateProfile(ctx: Context, id: String, name: String, colorIdx: Int) {
        val clean = name.trim().ifBlank { "Profile" }
        val next = profiles.map { if (it.id == id) it.copy(name = clean, colorIdx = colorIdx % AVATARS.size) else it }
        profiles = next; save(ctx, next)
        if (activeProfile.id == id) activeProfile = next.first { it.id == id }
    }

    fun deleteProfile(ctx: Context, id: String) {
        if (profiles.size <= 1) return
        val next = profiles.filterNot { it.id == id }; profiles = next; save(ctx, next)
        if (activeProfile.id == id) select(ctx, next.first())
    }

    fun avatarColors(profile: UserProfile) = AVATARS[profile.colorIdx.coerceIn(0, AVATARS.lastIndex)]

    private fun save(ctx: Context, list: List<UserProfile>) {
        val arr = JSONArray()
        list.forEach { arr.put(JSONObject().put("id", it.id).put("n", it.name).put("c", it.colorIdx).put("k", it.isKids)) }
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_LIST, arr.toString()).apply()
    }

    private fun decode(raw: String?): List<UserProfile> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            List(arr.length()) { i -> val o = arr.getJSONObject(i); UserProfile(o.optString("id", "p$i"), o.optString("n", "Profile"), o.optInt("c", 0), o.optBoolean("k", false)) }
        }.getOrDefault(emptyList())
    }
}

@Composable
fun ProfileAvatarBox(profile: UserProfile, sizeDp: Dp, bordered: Boolean = false) {
    val (top, bot) = ProfileStore.avatarColors(profile)
    val rad = if (sizeDp > 40.dp) 10.dp else if (sizeDp > 26.dp) 7.dp else 5.dp
    Box(
        Modifier.size(sizeDp).clip(RoundedCornerShape(rad)).background(Brush.linearGradient(listOf(top, bot)))
            .border(if (bordered) 2.dp else 0.dp, if (bordered) Color.White else Color.Transparent, RoundedCornerShape(rad)),
        Alignment.Center
    ) {
        if (profile.isKids) Text("kids", color = Color.White, fontSize = (sizeDp.value * 0.30f).sp, fontWeight = FontWeight.Black)
        else Canvas(Modifier.fillMaxSize().padding(sizeDp * 0.18f)) {
            drawCircle(Color.White, size.width * 0.11f, Offset(size.width * 0.28f, size.height * 0.34f))
            drawCircle(Color.White, size.width * 0.11f, Offset(size.width * 0.72f, size.height * 0.34f))
            drawArc(Color.White, 15f, 150f, false, Offset(size.width * 0.14f, size.height * 0.34f), Size(size.width * 0.72f, size.height * 0.44f), style = Stroke(size.width * 0.14f, cap = StrokeCap.Round))
        }
    }
}

@Composable
fun WhoIsWatchingOverlay(act: FragmentActivity, onSelected: () -> Unit) {
    val cfg = LocalConfiguration.current
    val isTv = remember(cfg) { (cfg.uiMode and Configuration.UI_MODE_TYPE_MASK) == Configuration.UI_MODE_TYPE_TELEVISION || cfg.screenWidthDp > cfg.screenHeightDp }
    var editMode by remember { mutableStateOf(false) }
    var pickingId by remember { mutableStateOf<String?>(null) }
    val list = ProfileStore.profiles
    val fadeAlpha by animateFloatAsState(if (pickingId != null) 0f else 1f, tween(260))
    LaunchedEffect(pickingId) { if (pickingId != null) { delay(260L); onSelected() } }

    fun openDialog(existing: UserProfile?) {
        val input = EditText(act).apply { setText(existing?.name.orEmpty()); hint = "Profile Name"; setTextColor(android.graphics.Color.WHITE); setHintTextColor(android.graphics.Color.GRAY); setPadding(48, 28, 48, 28) }
        var cIdx = existing?.colorIdx ?: (list.size % ProfileStore.AVATARS.size)
        AlertDialog.Builder(act, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(if (existing == null) "Add Profile" else "Edit Profile").setView(input)
            .setPositiveButton("Save") { _, _ -> if (existing == null) ProfileStore.addProfile(act, input.text.toString(), cIdx) else ProfileStore.updateProfile(act, existing.id, input.text.toString(), cIdx) }
            .setNeutralButton("Next Color") { _, _ -> cIdx = (cIdx + 1) % ProfileStore.AVATARS.size; if (existing != null) ProfileStore.updateProfile(act, existing.id, input.text.toString().ifBlank { existing.name }, cIdx) else ProfileStore.addProfile(act, input.text.toString(), cIdx) }
            .setNegativeButton(if (existing != null && list.size > 1) "Delete" else "Cancel") { _, _ -> if (existing != null && list.size > 1) ProfileStore.deleteProfile(act, existing.id) }.show()
    }

    Column(Modifier.fillMaxSize().alpha(fadeAlpha).background(Color.Black).statusBarsPadding().navigationBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 20.dp)) {
            Text(if (editMode) "Manage Profiles" else "Who's Watching?", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.Center))
            Text(if (editMode) "Done" else "Edit", color = Color.White, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.align(Alignment.CenterEnd).clip(RoundedCornerShape(8.dp)).clickable { editMode = !editMode }.padding(horizontal = 10.dp, vertical = 6.dp))
        }
        Spacer(Modifier.weight(0.55f))
        LazyVerticalGrid(GridCells.Fixed(if (isTv) 4 else 2), Modifier.widthIn(max = if (isTv) 620.dp else 290.dp), horizontalArrangement = Arrangement.spacedBy(24.dp), verticalArrangement = Arrangement.spacedBy(24.dp), contentPadding = PaddingValues(12.dp)) {
            items(list, key = { it.id }) { prof ->
                var foc by remember { mutableStateOf(false) }
                val picked = pickingId == prof.id
                val sc by animateFloatAsState(if (picked) 1.20f else if (foc) 1.08f else 1f, tween(200))
                Column(Modifier.graphicsLayer { scaleX = sc; scaleY = sc }.onFocusChanged { foc = it.isFocused }.clickable { if (editMode) openDialog(prof) else { ProfileStore.select(act, prof); pickingId = prof.id } }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(contentAlignment = Alignment.Center) {
                        ProfileAvatarBox(prof, if (isTv) 104.dp else 98.dp, bordered = foc || picked)
                        if (editMode) Box(Modifier.matchParentSize().clip(RoundedCornerShape(10.dp)).background(Color(0x99000000)), Alignment.Center) { Icon(Icons.Filled.Edit, "Edit", tint = Color.White, modifier = Modifier.size(28.dp)) }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(prof.name, color = Color(0xFFE6E6EE), fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (list.size < 5) {
                item(key = "add_prof") {
                    var foc by remember { mutableStateOf(false) }
                    Column(Modifier.graphicsLayer { val s = if (foc) 1.08f else 1f; scaleX = s; scaleY = s }.onFocusChanged { foc = it.isFocused }.clickable { openDialog(null) }, horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.size(if (isTv) 104.dp else 98.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF0E0E14)).border(if (foc) 2.dp else 1.dp, if (foc) Color.White else Color(0x44FFFFFF), RoundedCornerShape(10.dp)), Alignment.Center) {
                            Icon(Icons.Filled.Add, "Add Profile", tint = Color.White, modifier = Modifier.size(38.dp))
                        }
                        Spacer(Modifier.height(8.dp))
                        Text("Add Profile", color = Color(0xFFE6E6EE), fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
        Spacer(Modifier.weight(1f))
    }
}

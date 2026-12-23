package com.netflixclone.plugins

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.size.Precision
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.roundToInt

internal data class ClassicAvatarPreset(
    val id: Int,
    val top: Color,
    val bot: Color,
    val isKids: Boolean = false
)

internal data class NetflixShowIcon(val name: String, val url: String)
internal data class NetflixIconGroup(val title: String, val icons: List<NetflixShowIcon>)

private val KIDS_STRIPES = listOf(
    Color(0xFF43B54A), Color(0xFF91D04F), Color(0xFFFFD43B),
    Color(0xFFFF6B9D), Color(0xFF8C52FF), Color(0xFF38B6FF)
)

internal val CLASSIC_PRESETS = listOf(
    ClassicAvatarPreset(0, Color(0xFF2B88D8), Color(0xFF104B8F)),
    ClassicAvatarPreset(1, Color(0xFFE50914), Color(0xFF8E000A)),
    ClassicAvatarPreset(2, Color(0xFFF39C12), Color(0xFFB85B00)),
    ClassicAvatarPreset(3, Color(0xFF22A06B), Color(0xFF0E5E3C)),
    ClassicAvatarPreset(4, Color(0xFF9B59B6), Color(0xFF51236B)),
    ClassicAvatarPreset(5, Color(0xFF00ACC1), Color(0xFF005C6B)),
    ClassicAvatarPreset(6, Color(0xFFE91E63), Color(0xFF880E4F)),
    ClassicAvatarPreset(7, Color(0xFF546E7A), Color(0xFF263238)),
    ClassicAvatarPreset(8, Color(0xFF43B54A), Color(0xFF38B6FF), isKids = true)
)

internal fun resolveClassicPreset(profile: UserProfile): ClassicAvatarPreset {
    val idx = if (profile.iconId in CLASSIC_PRESETS.indices) profile.iconId
    else if (profile.isKids) 8
    else profile.colorIdx.coerceIn(0, 7)
    return CLASSIC_PRESETS[idx]
}

@Composable
internal fun RenderClassicAvatar(preset: ClassicAvatarPreset, sizeDp: Dp, bordered: Boolean = false, radiusDp: Dp? = null) {
    val rad = radiusDp ?: if (sizeDp > 40.dp) 8.dp else if (sizeDp > 26.dp) 6.dp else 5.dp
    Box(
        Modifier.size(sizeDp).clip(RoundedCornerShape(rad))
            .background(Brush.linearGradient(listOf(preset.top, preset.bot)))
            .border(if (bordered) 2.dp else 0.dp, if (bordered) Color.White else Color.Transparent, RoundedCornerShape(rad)),
        Alignment.Center
    ) {
        if (preset.isKids) {
            Row(Modifier.fillMaxSize()) { KIDS_STRIPES.forEach { Box(Modifier.weight(1f).fillMaxHeight().background(it)) } }
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x22000000), Color(0x44000000)))))
            Text("kids", color = Color.White, fontSize = (sizeDp.value * 0.30f).sp, fontWeight = FontWeight.Black, letterSpacing = (-0.5).sp)
        } else {
            Canvas(Modifier.fillMaxSize()) {
                val w = size.width; val h = size.height
                drawRect(Brush.verticalGradient(listOf(Color(0x2EFFFFFF), Color.Transparent), 0f, h * 0.45f))
                drawCircle(Color.White, w * 0.072f, Offset(w * 0.30f, h * 0.37f))
                drawCircle(Color.White, w * 0.072f, Offset(w * 0.70f, h * 0.37f))
                drawArc(Color.White, 14f, 148f, false, Offset(w * 0.21f, h * 0.42f), Size(w * 0.58f, h * 0.32f), style = Stroke((w * 0.078f).coerceAtLeast(1.8f), cap = StrokeCap.Round))
            }
        }
    }
}

internal fun preloadProfileAvatars(ctx: Context, list: List<UserProfile>) {
    val app = ctx.applicationContext ?: ctx
    val loader = app.imageLoader
    list.forEach { prof ->
        val url = prof.avatarUrl?.trim()?.takeIf { it.startsWith("http", true) } ?: return@forEach
        runCatching {
            val req = ImageRequest.Builder(app)
                .data(url)
                .size(256, 256)
                .precision(Precision.INEXACT)
                .allowRgb565(false)
                .memoryCachePolicy(CachePolicy.ENABLED)
                .diskCachePolicy(CachePolicy.ENABLED)
                .build()
            loader.enqueue(req)
        }
    }
}

@Composable
internal fun RenderProfileAvatar(profile: UserProfile, sizeDp: Dp, bordered: Boolean = false, radiusDp: Dp? = null) {
    val classic = resolveClassicPreset(profile)
    val rad = radiusDp ?: if (sizeDp > 40.dp) 10.dp else if (sizeDp > 26.dp) 6.dp else 5.dp
    val url = profile.avatarUrl?.trim()?.takeIf { it.startsWith("http", true) }
    if (url == null) {
        RenderClassicAvatar(classic, sizeDp, bordered, rad)
    } else {
        Box(
            Modifier.size(sizeDp).clip(RoundedCornerShape(rad))
                .background(Color(0xFF1A1A22))
                .border(if (bordered) 2.dp else 0.dp, if (bordered) Color.White else Color.Transparent, RoundedCornerShape(rad)),
            Alignment.Center
        ) {
            val ctx = LocalContext.current
            val den = LocalDensity.current
            val px = remember(url, sizeDp, den) {
                val raw = with(den) { sizeDp.toPx() }.roundToInt()
                if (raw > 120) 256 else raw.coerceIn(64, 256)
            }
            val req = remember(url, px) {
                ImageRequest.Builder(ctx).data(url).size(px, px).precision(Precision.INEXACT)
                    .allowRgb565(false).memoryCachePolicy(CachePolicy.ENABLED).diskCachePolicy(CachePolicy.ENABLED)
                    .crossfade(false).build()
            }
            AsyncImage(
                model = req,
                contentDescription = profile.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

internal object NetflixIconCatalog {
    private const val SOURCE_URL =
        "https://raw.githubusercontent.com/Angel2mp3/Bring-Back-Netflix-Icons/main/Bring-Back-Netflix-Icons.user.js"
    private const val CACHE_FILE = "netflix_icons_catalog_v1.json"

    private val PINNED_ORDER = listOf(
        "Stranger Things S5", "Stranger Things S4", "Squid Game", "Wednesday S2", "Wednesday S1",
        "Money Heist (La Casa de Papel)", "One Piece", "Heeramandi: The Diamond Bazaar",
        "The Witcher", "Arcane: League of Legends", "Alice in Borderland", "Bridgerton",
        "Cobra Kai", "Dark", "Lucifer", "Lupin", "Netflix Classic Icons",
        "Pokémon Concierge", "Sonic Prime", "The Boss Baby: Back in Business"
    )

    private const val CDN1 = "https://occ-0-8782-2219.1.nflxso.net/dnm/api/v6/vN7bi_My87NPKvsBoib006Llxzg/"
    private const val CDN2 = "https://occ-0-3933-116.1.nflxso.net/dnm/api/v6/vN7bi_My87NPKvsBoib006Llxzg/"

    @Volatile
    private var memCache: List<NetflixIconGroup>? = null

    val FEATURED_FALLBACK: List<NetflixIconGroup> = listOf(
        NetflixIconGroup("Stranger Things S5", listOf(
            NetflixShowIcon("S5 Eleven", "${CDN1}AAAABSo-jdQDT6VMJr7_VaLxXSAWiaDwya15Zpqe7r5_zIwc8Y70d2p3aRC-rKkLCxgakAKf-ljVW1Uma__fxR06esJPHmSeVaJdiQ.png?r=a02"),
            NetflixShowIcon("S5 Mike", "${CDN1}AAAABXhHduGbLlqdYUSrcfLTCBgoL3N75A3EA38LKGaR7Mrh_nrLXXuodshYn-jU521mqgEtFR-nZeoxJ3ALgtk4emnnveAjH3r5QA.png?r=2e3"),
            NetflixShowIcon("S5 Will", "${CDN1}AAAABULytB835457fm5Y0T4E52fujCDjIMKzkqrkT9vUXgAvxqLXz26tCtDJGG5KMCpeUFcIJcBDhPlVKawsZXiSInO5zTfgkscnUg.png?r=e23"),
            NetflixShowIcon("S5 Lucas", "${CDN1}AAAABbyCFMxHiQFnFlrHYnwmJcamLTSWqzM8W_-r1tSg1NL51mCu8v_mGIJLmdjN3gW_6SN3Fi8lYlXlZHY83wQ9HFsxHZpVda4n-g.png?r=104"),
            NetflixShowIcon("S5 Max", "${CDN1}AAAABZ2uHKJ7jzOTfrFYOWVfEC8IXjWNv_eiS3yRVLk1E0oEhpmn5suWICGlpPI-E_f6OAXtsueAFGR8n9cL-PE506DXh_NXcse-zw.png?r=88c")
        )),
        NetflixIconGroup("Squid Game", listOf(
            NetflixShowIcon("Young-hee Doll", "${CDN1}AAAABWVoYzlSivjXDh16yJtaZ2BJ11T4Tnjuu2ODGqzGHaMvGliRQgaQrroMgVMDfXtlp9QKPYSKIWHIGjU83kcCpksI43rFWcus8g.png?r=83b"),
            NetflixShowIcon("Front Man", "${CDN1}AAAABYi8u2Nz9dp3EF_xcUQoW4TbnDi672S6usNUHhola5qHBSVEhNnIG8FadHiWs_L985TvUX7ST9m7CijuBJqeoO5oHirnkPkNYw.png?r=66c"),
            NetflixShowIcon("Masked Manager", "${CDN1}AAAABfPu2f1oZJ0FZdVC4ZppMaGFIZb1ACzzzlfHVDL_mt7IL6CIXRBkG25MwaF0odM6YCMBU8YVV_NAT9dP-r9Wv_3ttFb3hEAJvQ.png?r=d38"),
            NetflixShowIcon("Masked Soldier", "${CDN1}AAAABVAT9O2xslNGonW6i6hvuphcgvqG5pWL0pPTNGmI-aBBq9xpfcWRUwqPYd4W1EOycE6VhKEZAGmKU1miGeUG9toxfuwwG2Grig.png?r=0b0")
        )),
        NetflixIconGroup("Wednesday S2", listOf(
            NetflixShowIcon("Wednesday", "${CDN1}AAAABTpyNg1QfvqAIgYguOhPG0cRU6lxsycIkZuS_AuR2W2MexhWJ-vSw02aoqMG2BXQPQTwS5oMF0l5bSVS_TAvfKdC59srxV5wTA.png?r=4a6"),
            NetflixShowIcon("Thing", "${CDN1}AAAABUhjP3-tij2B6zDSwxOw2hkGygAp8WjokRSWy01aFyrF6xuwwdnYbPFIwEY-F1Xda_LQdubtyu1NrCvDWXOT3mDfgdaJU1Wsqw.png?r=81c"),
            NetflixShowIcon("Enid", "${CDN1}AAAABTBFsQ2EagzwrzGDmdvSDD7nmfWJSXhoavkHv0gq4V5yCkk_FL2eNG1ss6LykQYOq4-8RpWQpVPHlAnhtXKlHr2HQoFd21W6-w.png?r=955"),
            NetflixShowIcon("Morticia", "${CDN1}AAAABS3BFf6F1iep7G4KuEWs4jYsKLPWvT2v5aHBntZyoZqK6XZDTnouxzH27dg6zZvvXJlNRcyLBog7gwpNWSoBfkAz9-RFNRopFg.png?r=321")
        )),
        NetflixIconGroup("Money Heist (La Casa de Papel)", listOf(
            NetflixShowIcon("Professor", "${CDN1}AAAABYqQWXH98Pzf8msDpV2poLCKqSG4BOt4NoHMH-R6s0HYdbbXbUelr9AjwvYRiLT6p9bNQQNeIICa3d-Hsgyr663l-9aQaR1VTg.png?r=b38"),
            NetflixShowIcon("Tokio", "${CDN1}AAAABZIN5ALWTmxTEQzWlyqBhHzRBeBtVN-FpWudf6fgrghnio_-XZIbS3jdQ0abnzMFN1VwaKHm8j4Wj3G7iw-_s2VOuzI0rmTfig.png?r=852"),
            NetflixShowIcon("Mask", "${CDN1}AAAABQPQcU0ckecAwbr6vEDlu2l5UawW6M82K7Sgx2dgpj9XIUW9sSJosAXvp2l_1hTdCxCEs9uFwyfYXgW-BrN-qDBNtTND3rmrlw.png?r=d0a"),
            NetflixShowIcon("Nairobi", "${CDN1}AAAABWrhs_UHEmhWXUmtn2KzQ_ILxSeBreYN0kRAb-A5KNC0vzzOO7LEBUUx0AtTDHmr3hHTxKGWb4bmZ9CP0_iWzyFsQA0Tx-FSig.png?r=d19")
        )),
        NetflixIconGroup("One Piece", listOf(
            NetflixShowIcon("Luffy", "${CDN1}AAAABc-963K_PIXK-o0mRr2QiuMS8-Q8HQZWqaRGwtx3mrzM-p23gjyOD-QRxjXtQWgxM2yVp0eKnTKRIW-8J43NWL0xzlEDsoxqOQ.png?r=0a4"),
            NetflixShowIcon("Zoro", "${CDN1}AAAABfsL-kSoIj-SCrh3uYYPjMyJEsf9kwnmCWxaTndO5Cm97v8elwFytcnsD0456DWfD1oNgKawnJhpC8iUisCC8lCgUr1vXMNS5w.png?r=3fc"),
            NetflixShowIcon("Nami", "${CDN1}AAAABW_3K6JepGxR9Z4R-9XgZDVsgYs7PsTdUHrIsoaB6fuy5EexRESHHvNbMykFjYTzDm_DaIg67Fajuls2Eykp8BF4_fNAXk9B9Q.png?r=396"),
            NetflixShowIcon("Sanji", "${CDN1}AAAABQRMMX8X7qxycyP5fYtSokmaEUcHp4ZmNzS1qtG4_eSqgoDZuK6MRFyjA-CeXUgxe4flp2ibjdPaBWr5zi01qQP1ElUStZNsEQ.png?r=be0")
        )),
        NetflixIconGroup("Heeramandi: The Diamond Bazaar", listOf(
            NetflixShowIcon("Mallikajaan", "${CDN2}AAAABQvfzVdDMocA4KTWn6QsplNcQvihrqdS5NKfeJXevTT4ERYUXBWeIHXKYjaEeNBQJqTlDtxZlM65MIYhpozPsZkzXp8Q_AcKqg.png?r=57f"),
            NetflixShowIcon("Fareedan", "${CDN2}AAAABah7o8hseN3Mn1FJK0xXriS1jkjpR2K57pvpMme4Yj5MTn7m7-iG1tYOZZMP3xVoJyJtsaM5gaZfxqIfRvkgjWcTSFSpmBB1-w.png?r=aa3"),
            NetflixShowIcon("Bibbojaan", "${CDN2}AAAABRccGbDbyvw5n7bKKwCibrnGyzLcy811TauNcABWYlqRFwh6JXL4GSch-EcpGSW-kuZVmOLb2WsLL8RYayUFvvoBH8uRBjOyJQ.png?r=786")
        )),
        NetflixIconGroup("Arcane: League of Legends", listOf(
            NetflixShowIcon("Jinx", "${CDN1}AAAABaSX2NqfYXqDB_Z33yOHnpIiTcBqMDAEzIl4lYXzhlFB16oLyY4P0Vy0IdAZgSH926Z7vwuXhWa3U2ZeutsSPpEYfX2LyyGtOg.png?r=87b"),
            NetflixShowIcon("Vi", "${CDN1}AAAABQvEeRlO6uh4Ltrr6A88A1_ZzmDYXBpNLQtrfaC_JerFQ1EyU0r_swymIEoF1U6dZIBepb1_y1qvlWG7jPmzdORFh1w6mSYkPQ.png?r=e31"),
            NetflixShowIcon("Ekko", "${CDN1}AAAABQMIrtIGZuK6nd_xSsq_VisWrmiP3JY5og-IUazwMvBYuWFdiJXPZnbVLjyQ-mn3KjjaYwzBgOJLPTSqg9d-OwQPBKBTyMuHrQ.png?r=2da")
        ))
    )

    fun getCachedInstant(ctx: Context): List<NetflixIconGroup> {
        memCache?.let { return it }
        val file = File(ctx.applicationContext.filesDir, CACHE_FILE)
        if (file.exists()) {
            val loaded = runCatching { decodeJson(file.readText()) }.getOrNull()
            if (!loaded.isNullOrEmpty()) { memCache = loaded; return loaded }
        }
        return FEATURED_FALLBACK
    }

    suspend fun loadFullCatalog(ctx: Context): List<NetflixIconGroup> = withContext(Dispatchers.IO) {
        val file = File(ctx.applicationContext.filesDir, CACHE_FILE)
        memCache?.takeIf { it.size > 20 }?.let { return@withContext it }
        if (file.exists()) {
            val cached = runCatching { decodeJson(file.readText()) }.getOrNull()
            if (!cached.isNullOrEmpty() && cached.size > 20) { memCache = cached; return@withContext cached }
        }
        val parsed = runCatching {
            val js = CloudStreamNetwork.fetchTextWithFallback(ctx, SOURCE_URL)
            parseUserscript(js)
        }.getOrDefault(emptyList())
        if (parsed.size > 10) {
            val ordered = sortGroups(parsed)
            memCache = ordered
            runCatching { file.writeText(encodeJson(ordered)) }
            return@withContext ordered
        }
        getCachedInstant(ctx)
    }

    private fun sortGroups(raw: List<NetflixIconGroup>): List<NetflixIconGroup> {
        val rank = PINNED_ORDER.withIndex().associate { (i, t) -> t.lowercase() to i }
        return raw.sortedWith(compareBy({ rank[it.title.lowercase()] ?: 999 }, { it.title.lowercase() }))
    }

    private fun parseUserscript(js: String): List<NetflixIconGroup> {
        val dbIdx = js.indexOf("const ICON_DATABASE")
        val urlIdx = js.indexOf("const AVATAR_IMAGE_URLS")
        if (dbIdx < 0 || urlIdx <= dbIdx) return emptyList()
        val endIdx = js.indexOf("const ICON_COLORS", urlIdx).let { if (it > urlIdx) it else js.length }
        val dbBlock = js.substring(dbIdx, urlIdx)
        val urlBlock = js.substring(urlIdx, endIdx)

        val urlMap = HashMap<String, String>(1200)
        Regex("\"([^\"]+)\"\\s*:\\s*\"(https://[^\"]+)\"").findAll(urlBlock).forEach { m ->
            urlMap[m.groupValues[1]] = m.groupValues[2]
        }

        val catRx = Regex("^\\s*\"([^\"]+)\"\\s*:\\s*\\[")
        val itemRx = Regex("name:\\s*\"([^\"]+)\"\\s*,\\s*key:\\s*\"AVATAR\\|([^|\"]+)")
        val groups = mutableListOf<NetflixIconGroup>()
        var curTitle: String? = null
        var curItems = mutableListOf<NetflixShowIcon>()

        for (line in dbBlock.lineSequence()) {
            val cm = catRx.find(line)
            if (cm != null) {
                if (curTitle != null && curItems.isNotEmpty()) groups.add(NetflixIconGroup(curTitle, curItems))
                curTitle = cm.groupValues[1]; curItems = mutableListOf(); continue
            }
            val im = itemRx.find(line)
            if (im != null && curTitle != null) {
                val u = urlMap[im.groupValues[2]]
                if (!u.isNullOrBlank()) curItems.add(NetflixShowIcon(im.groupValues[1], u))
            }
        }
        if (curTitle != null && curItems.isNotEmpty()) groups.add(NetflixIconGroup(curTitle, curItems))
        return groups
    }

    private fun encodeJson(groups: List<NetflixIconGroup>): String {
        val arr = JSONArray()
        groups.forEach { g ->
            val ia = JSONArray()
            g.icons.forEach { ic -> ia.put(JSONObject().put("n", ic.name).put("u", ic.url)) }
            arr.put(JSONObject().put("t", g.title).put("i", ia))
        }
        return arr.toString()
    }

    private fun decodeJson(raw: String): List<NetflixIconGroup> {
        val arr = JSONArray(raw)
        return List(arr.length()) { i ->
            val o = arr.getJSONObject(i); val ia = o.getJSONArray("i")
            NetflixIconGroup(o.getString("t"), List(ia.length()) { j -> val x = ia.getJSONObject(j); NetflixShowIcon(x.getString("n"), x.getString("u")) })
        }
    }
}


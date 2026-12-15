package com.netflixclone.screens

import android.content.res.Configuration
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import coil.compose.AsyncImage
import com.netflixclone.data_models.Media
import com.netflixclone.plugins.PluginManager
import com.netflixclone.plugins.PluginRepository
import kotlinx.coroutines.delay

class SearchActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        PluginRepository.init(this)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        window.navigationBarColor = android.graphics.Color.BLACK
        setContentView(ComposeView(this).apply {
            setContent {
                NetflixSearchScreen(this@SearchActivity) { media ->
                    val (id, title, poster) = mediaInfo(media)
                    if (id != 0) PluginDetailsActivity.start(this@SearchActivity, id, title, poster)
                }
            }
        })
    }
}

private fun mediaInfo(media: Media): Triple<Int, String, String?> = when (media) {
    is Media.Movie -> Triple(media.id, media.title, media.posterPath)
    is Media.Tv -> Triple(media.id, media.name, media.posterPath)
    else -> Triple(0, "", null)
}

@Composable
private fun NetflixSearchScreen(act: AppCompatActivity, onOpen: (Media) -> Unit) {
    val focus = LocalFocusManager.current
    val cfg = LocalConfiguration.current
    val isTv = remember(cfg) {
        (cfg.uiMode and Configuration.UI_MODE_TYPE_MASK) == Configuration.UI_MODE_TYPE_TELEVISION ||
            cfg.screenWidthDp > cfg.screenHeightDp
    }
    val cols = if (isTv) 5 else 3
    val padX = if (isTv) 24.dp else 14.dp

    val providers = remember {
        listOf("All") + PluginManager.getInstance(act).getActiveApis().map { it.name }.distinct().sorted()
    }
    val topItems = remember { PluginRepository.getPopularCachedItems(limit = 24) }
    var query by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf("All") }
    var results by remember { mutableStateOf<List<Media>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }

    LaunchedEffect(query, selected) {
        val clean = query.trim()
        if (clean.isEmpty()) { results = emptyList(); searching = false; return@LaunchedEffect }
        searching = true
        delay(350L)
        results = PluginRepository.searchAllPlugins(act, clean, if (selected == "All") null else selected)
        searching = false
    }

    fun realTitle(id: Int, raw: String, src: String?): String {
        val qm = PluginRepository.getQuickMeta(act, id)?.title?.takeIf { it.isNotBlank() }
        if (qm != null && !qm.equals(src, true)) return qm
        return if (raw.isNotBlank() && !raw.equals(src, true)) raw else ""
    }

    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = padX, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            var backF by remember { mutableStateOf(false) }
            Box(
                Modifier.size(38.dp).graphicsLayer { val s = if (backF) 1.08f else 1f; scaleX = s; scaleY = s }
                    .clip(CircleShape).background(if (backF) Color(0x36FFFFFF) else Color.Transparent)
                    .border(if (backF) 1.6.dp else 0.dp, if (backF) Color.White else Color.Transparent, CircleShape)
                    .onFocusChanged { backF = it.isFocused }.clickable { act.finish() },
                Alignment.Center
            ) { Icon(Icons.Default.ArrowBack, "Back", tint = Color.White, modifier = Modifier.size(22.dp)) }

            Spacer(Modifier.width(8.dp))
            Row(
                Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF1C1C24)).border(0.8.dp, Color(0x28FFFFFF), RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.Search, null, tint = Color(0xFF9A9AA8), modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Box(Modifier.weight(1f), Alignment.CenterStart) {
                    if (query.isEmpty()) Text("Search games, shows, movies...", color = Color(0xFF8C8C98), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    BasicTextField(
                        value = query, onValueChange = { query = it }, singleLine = true,
                        textStyle = TextStyle(color = Color.White, fontSize = 14.5.sp),
                        cursorBrush = SolidColor(Color(0xFFE50914)),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (query.isNotEmpty()) {
                    Icon(Icons.Default.Close, "Clear", tint = Color(0xFFB8B8C2), modifier = Modifier.size(20.dp).clickable { query = "" })
                }
            }
        }

        if (providers.size > 1) {
            LazyRow(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = padX, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(providers) { p ->
                    val active = p == selected
                    var foc by remember { mutableStateOf(false) }
                    Box(
                        Modifier.height(34.dp).graphicsLayer { val s = if (foc) 1.06f else 1f; scaleX = s; scaleY = s }
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (active) Color.White else Color(0x26FFFFFF))
                            .border(if (foc) 1.8.dp else 0.5.dp, if (foc) Color.White else Color(0x1EFFFFFF), RoundedCornerShape(10.dp))
                            .onFocusChanged { foc = it.isFocused }.clickable { selected = p }
                            .padding(horizontal = 14.dp),
                        Alignment.Center
                    ) { Text(p, color = if (active) Color.Black else Color.White, fontSize = 13.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold) }
                }
            }
        }
        Spacer(Modifier.height(6.dp))

        when {
            query.trim().isEmpty() -> {
                Text("Recommended Shows & Movies", color = Color.White, fontSize = 17.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = padX, vertical = 8.dp))
                if (topItems.isEmpty()) {
                    Box(Modifier.fillMaxSize(), Alignment.Center) {
                        Text("Type a title to search across your extensions", color = Color(0xFF8C8C98), fontSize = 14.sp)
                    }
                } else {
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = padX, end = padX, bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(topItems.chunked(cols)) { row ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                row.forEach { media ->
                                    val (id, rawT, poster) = mediaInfo(media)
                                    val src = PluginRepository.getCachedItem(id)?.apiName
                                    val title = realTitle(id, rawT, src)
                                    SearchPosterCard(title, poster, null) { focus.clearFocus(); onOpen(media) }
                                }
                                repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
            }
            searching -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = Color(0xFFE50914), strokeWidth = 2.5.dp)
                    Spacer(Modifier.height(10.dp))
                    Text("Searching ${if (selected == "All") "all sources" else selected}...", color = Color(0xFF9A9AA8), fontSize = 13.sp)
                }
            }
            results.isEmpty() -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                Text("No results found for \"${query.trim()}\"", color = Color(0xFF9A9AA8), fontSize = 14.sp)
            }
            else -> {
                Text("Top Results (${results.size})", color = Color.White, fontSize = 16.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = padX, vertical = 6.dp))
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = padX, end = padX, bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(results.chunked(cols)) { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { media ->
                                val (id, rawT, poster) = mediaInfo(media)
                                val src = PluginRepository.getCachedItem(id)?.apiName
                                val title = realTitle(id, rawT, src)
                                SearchPosterCard(title, poster, if (selected == "All") src else null) { focus.clearFocus(); onOpen(media) }
                            }
                            repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RowScope.SearchPosterCard(title: String, poster: String?, badge: String?, onClick: () -> Unit) {
    var foc by remember { mutableStateOf(false) }
    Box(
        Modifier.weight(1f).aspectRatio(0.67f)
            .graphicsLayer { val s = if (foc) 1.05f else 1f; scaleX = s; scaleY = s }
            .clip(RoundedCornerShape(8.dp)).background(Color(0xFF17171F))
            .border(if (foc) 2.dp else 0.dp, if (foc) Color.White else Color.Transparent, RoundedCornerShape(8.dp))
            .onFocusChanged { foc = it.isFocused }.clickable(onClick = onClick)
    ) {
        AsyncImage(poster, title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        if (!badge.isNullOrBlank()) {
            Text(
                badge, color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.TopEnd).padding(5.dp).clip(RoundedCornerShape(4.dp)).background(Color(0xB3000000)).padding(horizontal = 5.dp, vertical = 2.dp)
            )
        }
        if (title.isNotBlank()) {
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xE608080D)))).padding(horizontal = 6.dp, vertical = 6.dp)) {
                Text(title, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}


package com.netflixclone.screens

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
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
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.netflixclone.data_models.Media
import com.netflixclone.plugins.PluginManager
import com.netflixclone.plugins.PluginRepository
import kotlinx.coroutines.delay

class SearchActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        PluginRepository.init(this)
        window.statusBarColor = android.graphics.Color.BLACK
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
private fun NetflixSearchScreen(activity: AppCompatActivity, onOpen: (Media) -> Unit) {
    val focus = LocalFocusManager.current
    val providers = remember {
        listOf("All") + PluginManager.getInstance(activity).getActiveApis().map { it.name }.distinct().sorted()
    }
    val topItems = remember { PluginRepository.getPopularCachedItems(limit = 20) }
    var query by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf("All") }
    var results by remember { mutableStateOf<List<Media>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }

    LaunchedEffect(query, selected) {
        val clean = query.trim()
        if (clean.isEmpty()) {
            results = emptyList(); searching = false; return@LaunchedEffect
        }
        searching = true
        delay(380L)
        results = PluginRepository.searchAllPlugins(activity, clean, if (selected == "All") null else selected)
        searching = false
    }

    Column(Modifier.fillMaxSize().background(Color.Black)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(38.dp).clip(CircleShape).clickable { activity.finish() }, Alignment.Center) {
                Icon(Icons.Default.ArrowBack, "Back", tint = Color.White, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.width(6.dp))
            Row(Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF26262E)).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Search, null, tint = Color(0xFF9A9AA6), modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Box(Modifier.weight(1f), Alignment.CenterStart) {
                    if (query.isEmpty()) Text("Search movies, shows, anime...", color = Color(0xFF8C8C96), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
            LazyRow(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(providers) { p ->
                    val active = p == selected
                    Text(
                        p, color = if (active) Color.Black else Color(0xFFDADAE0), fontSize = 12.5.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        modifier = Modifier.clip(RoundedCornerShape(18.dp)).background(if (active) Color.White else Color(0xFF1A1A22))
                            .border(1.dp, if (active) Color.White else Color(0xFF32323D), RoundedCornerShape(18.dp))
                            .clickable { selected = p }.padding(horizontal = 14.dp, vertical = 7.dp)
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))

        when {
            query.trim().isEmpty() -> {
                Text("Top Searches", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp))
                if (topItems.isEmpty()) {
                    Box(Modifier.fillMaxSize(), Alignment.Center) {
                        Text("Type a title to search across installed plugins", color = Color(0xFF8C8C96), fontSize = 14.sp)
                    }
                } else {
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                        items(topItems) { media ->
                            val (id, title, poster) = mediaInfo(media)
                            val src = PluginRepository.getCachedItem(id)?.apiName
                            Row(Modifier.fillMaxWidth().clickable { focus.clearFocus(); onOpen(media) }.padding(horizontal = 14.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                AsyncImage(poster, title, Modifier.width(116.dp).height(66.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xFF1A1A22)), contentScale = ContentScale.Crop)
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    if (!src.isNullOrBlank()) Text(src, color = Color(0xFF8C8C96), fontSize = 11.5.sp, modifier = Modifier.padding(top = 3.dp))
                                }
                                Box(Modifier.size(34.dp).clip(CircleShape).border(1.2.dp, Color.White.copy(alpha = 0.7f), CircleShape), Alignment.Center) {
                                    Icon(Icons.Default.PlayArrow, null, tint = Color.White, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
            searching -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = Color(0xFFE50914), strokeWidth = 2.5.dp)
                    Spacer(Modifier.height(10.dp))
                    Text("Searching ${if (selected == "All") "all providers" else selected}...", color = Color(0xFF9A9AA6), fontSize = 13.sp)
                }
            }
            results.isEmpty() -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                Text("No results found for \"${query.trim()}\"", color = Color(0xFF9A9AA6), fontSize = 14.sp)
            }
            else -> {
                Text("Results (${results.size})", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp))
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 28.dp)) {
                    items(results.chunked(3)) { row ->
                        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { media ->
                                val (id, title, poster) = mediaInfo(media)
                                val src = PluginRepository.getCachedItem(id)?.apiName
                                Box(Modifier.weight(1f).aspectRatio(0.66f).clip(RoundedCornerShape(6.dp)).background(Color(0xFF1A1A22)).clickable { focus.clearFocus(); onOpen(media) }) {
                                    AsyncImage(poster, title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                                    if (!src.isNullOrBlank()) {
                                        Text(src, color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.align(Alignment.TopStart).padding(4.dp).clip(RoundedCornerShape(4.dp)).background(Color(0xBB000000)).padding(horizontal = 5.dp, vertical = 2.dp))
                                    }
                                    Text(title, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Color(0xCC0A0A0E)).padding(horizontal = 6.dp, vertical = 4.dp))
                                }
                            }
                            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
    }
}


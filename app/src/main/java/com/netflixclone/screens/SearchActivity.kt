package com.netflixclone.screens

import android.graphics.Color as AndroidColor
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
        window.statusBarColor = AndroidColor.BLACK
        window.navigationBarColor = AndroidColor.BLACK

        setContentView(
            ComposeView(this).apply {
                setContent {
                    NetflixSearchScreen(
                        activity = this@SearchActivity,
                        onBack = { finish() },
                        onOpenMedia = { media ->
                            val (id, title, poster) = when (media) {
                                is Media.Movie -> Triple(media.id, media.title, media.posterPath)
                                is Media.Tv -> Triple(media.id, media.name, media.posterPath)
                                is Media.Person -> Triple(media.id, media.name, media.profilePath)
                            }
                            PluginDetailsActivity.start(this@SearchActivity, id, title, poster)
                        }
                    )
                }
            }
        )
    }
}

@Composable
private fun NetflixSearchScreen(
    activity: AppCompatActivity,
    onBack: () -> Unit,
    onOpenMedia: (Media) -> Unit
) {
    val focusManager = LocalFocusManager.current
    val providerNames = remember {
        val active = PluginManager.getInstance(activity).getActiveApis().map { it.name }.distinct().sorted()
        listOf("All") + active
    }
    val topSearches = remember { PluginRepository.getPopularCachedItems(limit = 20) }

    var query by remember { mutableStateOf("") }
    var selectedProvider by remember { mutableStateOf("All") }
    var results by remember { mutableStateOf<List<Media>>(emptyList()) }
    var isSearching by remember { mutableStateOf(false) }

    LaunchedEffect(query, selectedProvider) {
        val clean = query.trim()
        if (clean.isEmpty()) {
            results = emptyList()
            isSearching = false
            return@LaunchedEffect
        }
        isSearching = true
        delay(380L)
        val filter = if (selectedProvider == "All") null else selectedProvider
        results = PluginRepository.searchAllPlugins(activity, clean, filter)
        isSearching = false
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        // Netflix Search Bar Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .clickable { onBack() },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = Color.White, modifier = Modifier.size(22.dp))
            }

            Spacer(modifier = Modifier.width(6.dp))

            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF26262E))
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.Search, contentDescription = null, tint = Color(0xFF9A9AA6), modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) {
                        Text(
                            text = "Search movies, shows, anime...",
                            color = Color(0xFF8C8C96),
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        textStyle = TextStyle(color = Color.White, fontSize = 14.5.sp),
                        cursorBrush = SolidColor(Color(0xFFE50914)),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (query.isNotEmpty()) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Clear",
                        tint = Color(0xFFB8B8C2),
                        modifier = Modifier
                            .size(20.dp)
                            .clickable { query = "" }
                    )
                }
            }
        }

        // Provider Filter Chips
        if (providerNames.size > 1) {
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(providerNames) { provider ->
                    val active = provider == selectedProvider
                    Text(
                        text = provider,
                        color = if (active) Color.Black else Color(0xFFDADAE0),
                        fontSize = 12.5.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        modifier = Modifier
                            .clip(RoundedCornerShape(18.dp))
                            .background(if (active) Color.White else Color(0xFF1A1A22))
                            .border(
                                width = 1.dp,
                                color = if (active) Color.White else Color(0xFF32323D),
                                shape = RoundedCornerShape(18.dp)
                            )
                            .clickable { selectedProvider = provider }
                            .padding(horizontal = 14.dp, vertical = 7.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        if (query.trim().isEmpty()) {
            Text(
                text = "Top Searches",
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
            )

            if (topSearches.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Type a title to search across your installed plugins",
                        color = Color(0xFF8C8C96),
                        fontSize = 14.sp
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    items(topSearches) { media ->
                        val (id, title, poster) = when (media) {
                            is Media.Movie -> Triple(media.id, media.title, media.posterPath)
                            is Media.Tv -> Triple(media.id, media.name, media.posterPath)
                            is Media.Person -> Triple(media.id, media.name, media.profilePath)
                        }
                        val sourceName = PluginRepository.getCachedItem(id)?.apiName
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    focusManager.clearFocus()
                                    onOpenMedia(media)
                                }
                                .padding(horizontal = 14.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AsyncImage(
                                model = poster,
                                contentDescription = title,
                                modifier = Modifier
                                    .width(116.dp)
                                    .height(66.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color(0xFF1A1A22)),
                                contentScale = ContentScale.Crop
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = title,
                                    color = Color.White,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (!sourceName.isNullOrBlank()) {
                                    Spacer(modifier = Modifier.height(3.dp))
                                    Text(text = sourceName, color = Color(0xFF8C8C96), fontSize = 11.5.sp)
                                }
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .border(1.2.dp, Color.White.copy(alpha = 0.7f), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = "Open", tint = Color.White, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        } else if (isSearching) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = Color(0xFFE50914), strokeWidth = 2.5.dp)
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "Searching ${if (selectedProvider == "All") "all providers" else selectedProvider}...",
                        color = Color(0xFF9A9AA6),
                        fontSize = 13.sp
                    )
                }
            }
        } else if (results.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "No results found for \"${query.trim()}\"",
                    color = Color(0xFF9A9AA6),
                    fontSize = 14.sp
                )
            }
        } else {
            Text(
                text = "Results (${results.size})",
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
            )
            val rows = results.chunked(3)
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 28.dp)
            ) {
                items(rows) { rowItems ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 5.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowItems.forEach { media ->
                            val (id, title, poster) = when (media) {
                                is Media.Movie -> Triple(media.id, media.title, media.posterPath)
                                is Media.Tv -> Triple(media.id, media.name, media.posterPath)
                                is Media.Person -> Triple(media.id, media.name, media.profilePath)
                            }
                            val sourceName = PluginRepository.getCachedItem(id)?.apiName
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .aspectRatio(0.66f)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color(0xFF1A1A22))
                                    .clickable {
                                        focusManager.clearFocus()
                                        onOpenMedia(media)
                                    }
                            ) {
                                AsyncImage(
                                    model = poster,
                                    contentDescription = title,
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Crop
                                )
                                if (!sourceName.isNullOrBlank()) {
                                    Text(
                                        text = sourceName,
                                        color = Color.White,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier
                                            .align(Alignment.TopStart)
                                            .padding(4.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(Color(0xBB000000))
                                            .padding(horizontal = 5.dp, vertical = 2.dp)
                                    )
                                }
                                Text(
                                    text = title,
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .fillMaxWidth()
                                        .background(Color(0xCC0A0A0E))
                                        .padding(horizontal = 6.dp, vertical = 4.dp)
                                )
                            }
                        }
                        repeat(3 - rowItems.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

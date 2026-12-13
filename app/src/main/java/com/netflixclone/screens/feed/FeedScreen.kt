package com.netflixclone.screens.feed

import android.content.Intent
import android.content.res.Configuration
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.ripple.rememberRipple
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.viewmodel.compose.viewModel
import com.netflixclone.R
import com.netflixclone.data.DemoData
import com.netflixclone.data.FeedItem
import com.netflixclone.data.FeedViewModel
import com.netflixclone.data_models.Media
import com.netflixclone.extensions.toMediaBsData
import com.netflixclone.plugins.PluginManager
import com.netflixclone.plugins.PluginRepository
import com.netflixclone.plugins.PluginsActivity
import com.netflixclone.screens.MediaDetailsBottomSheet
import com.netflixclone.screens.PlayerActivity
import com.netflixclone.screens.PopularMoviesActivity
import com.netflixclone.screens.PopularTvActivity
import com.netflixclone.screens.SearchActivity

object Tab {
    const val TV_SHOWS = "TV Shows"
    const val MOVIES = "Movies"
    const val CATEGORIES = "Categories"
}

val TABS = listOf(Tab.TV_SHOWS, Tab.MOVIES, Tab.CATEGORIES)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FeedScreen(feedViewModel: FeedViewModel = viewModel()) {
    val feedList = feedViewModel.feedList.value
    val isLoadingPluginFeed = feedViewModel.isLoadingPluginFeed.value
    val pluginErrorMessage = feedViewModel.pluginErrorMessage.value

    val configuration = LocalConfiguration.current
    val isTv = remember(configuration) {
        (configuration.uiMode and Configuration.UI_MODE_TYPE_MASK) == Configuration.UI_MODE_TYPE_TELEVISION ||
            configuration.screenWidthDp > configuration.screenHeightDp
    }

    val activity = LocalContext.current as FragmentActivity
    val lifecycleOwner = LocalLifecycleOwner.current
    val pluginManager = remember { PluginManager.getInstance(activity) }

    var activeProviderNames by remember { mutableStateOf<List<String>>(emptyList()) }
    var selectedProvider by remember { mutableStateOf<String?>(null) }
    var showProviderDialog by remember { mutableStateOf(false) }
    var showErrorDialog by remember { mutableStateOf(false) }

    fun syncAndFetch() {
        PluginRepository.init(activity)
        activeProviderNames = pluginManager.getInstalledPlugins().filter { it.enabled }.map { it.name }
        val currentSelection = pluginManager.getSelectedProviderName()
        selectedProvider = currentSelection
        feedViewModel.fetchData(currentSelection)
    }

    LaunchedEffect(Unit) { syncAndFetch() }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) syncAndFetch()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val listState = rememberLazyListState()
    val playFocusRequester = remember { FocusRequester() }
    var pluginsFocused by remember { mutableStateOf(false) }
    var searchFocused by remember { mutableStateOf(false) }
    var switcherFocused by remember { mutableStateOf(false) }
    val safeHorizontalPadding = if (isTv) 24.dp else 0.dp

    val handlePlayClick: (Media) -> Unit = remember {
        { media ->
            val (id, title) = when (media) {
                is Media.Movie -> media.id to media.title
                is Media.Tv -> media.id to media.name
                else -> 0 to "Nightflix"
            }
            if (PluginRepository.isPluginMedia(id)) {
                val bsData = when (media) {
                    is Media.Movie -> media.toMediaBsData()
                    is Media.Tv -> media.toMediaBsData()
                    else -> null
                }
                if (bsData != null) {
                    MediaDetailsBottomSheet.newInstance(bsData, autoPlay = true)
                        .show(activity.supportFragmentManager, id.toString())
                }
            } else {
                PlayerActivity.start(activity, title = title, streamUrl = DemoData.getStreamUrlForMedia(id, title))
            }
        }
    }

    val handleItemClick: (Media) -> Unit = remember {
        { media ->
            val bsData = when (media) {
                is Media.Movie -> media.toMediaBsData()
                is Media.Tv -> media.toMediaBsData()
                else -> null
            }
            val id = when (media) {
                is Media.Movie -> media.id
                is Media.Tv -> media.id
                else -> 0
            }
            if (bsData != null) {
                MediaDetailsBottomSheet.newInstance(bsData)
                    .show(activity.supportFragmentManager, id.toString())
            }
        }
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection)
    ) { _ ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(colorResource(R.color.black))
        ) {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(
                    start = safeHorizontalPadding,
                    end = safeHorizontalPadding,
                    bottom = 72.dp
                )
            ) {
                val itemsList = feedList.data
                if (itemsList != null) {
                    items(
                        items = itemsList,
                        key = { item ->
                            when (item) {
                                is FeedItem.Header -> "header_${selectedProvider ?: "default"}"
                                is FeedItem.HorizontalList -> "${selectedProvider ?: "default"}_${item.title}"
                            }
                        },
                        contentType = { item ->
                            when (item) {
                                is FeedItem.Header -> 1
                                is FeedItem.HorizontalList -> 2
                            }
                        }
                    ) { item ->
                        when (item) {
                            is FeedItem.Header -> FeedHeader(
                                data = item.data,
                                playFocusRequester = playFocusRequester,
                                onPlayClick = handlePlayClick,
                                onInfoClick = handleItemClick
                            )
                            is FeedItem.HorizontalList -> FeedHorizontalList(
                                item.title,
                                item.data,
                                item.isLarge,
                                handleItemClick
                            )
                        }
                    }
                }
            }

            MediumTopAppBar(
                title = {},
                modifier = Modifier.padding(horizontal = safeHorizontalPadding),
                navigationIcon = {
                    Image(
                        painter = painterResource(R.drawable.ic_netflix_short_logo),
                        contentDescription = null,
                        modifier = Modifier.size(32.dp)
                    )
                },
                actions = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .height(36.dp)
                                .graphicsLayer {
                                    val scale = if (pluginsFocused) 1.05f else 1f
                                    scaleX = scale
                                    scaleY = scale
                                }
                                .clip(RoundedCornerShape(18.dp))
                                .background(if (pluginsFocused) Color.White.copy(alpha = 0.25f) else Color.Black.copy(alpha = 0.65f))
                                .border(
                                    width = if (pluginsFocused) 2.dp else 1.dp,
                                    color = if (pluginsFocused) Color.White else Color.White.copy(alpha = 0.25f),
                                    shape = RoundedCornerShape(18.dp)
                                )
                                .onPreviewKeyEvent { e ->
                                    if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionDown) {
                                        runCatching { playFocusRequester.requestFocus() }.isSuccess
                                    } else false
                                }
                                .onFocusChanged { pluginsFocused = it.isFocused }
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = if (isTv) null else rememberRipple(bounded = true),
                                    onClick = { activity.startActivity(Intent(activity, PluginsActivity::class.java)) }
                                )
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = "Plugins", modifier = Modifier.size(18.dp), tint = Color.White)
                            Text("Plugins", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }

                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .graphicsLayer {
                                    val scale = if (searchFocused) 1.05f else 1f
                                    scaleX = scale
                                    scaleY = scale
                                }
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (searchFocused) Color.White.copy(alpha = 0.22f) else Color.Black.copy(alpha = 0.55f))
                                .border(
                                    width = if (searchFocused) 2.dp else 0.dp,
                                    color = if (searchFocused) Color.White else Color.Transparent,
                                    shape = RoundedCornerShape(8.dp)
                                )
                                .onPreviewKeyEvent { e ->
                                    if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionDown) {
                                        runCatching { playFocusRequester.requestFocus() }.isSuccess
                                    } else false
                                }
                                .onFocusChanged { searchFocused = it.isFocused }
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = if (isTv) null else rememberRipple(bounded = true),
                                    onClick = { activity.startActivity(Intent(activity, SearchActivity::class.java)) }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Filled.Search, contentDescription = "Search", modifier = Modifier.size(24.dp), tint = Color.White)
                        }
                    }
                },
                colors = TopAppBarDefaults.mediumTopAppBarColors(
                    containerColor = Color.Transparent,
                    scrolledContainerColor = colorResource(R.color.black_transparent),
                    titleContentColor = colorResource(R.color.text_primary)
                ),
                scrollBehavior = scrollBehavior
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = safeHorizontalPadding,
                        end = safeHorizontalPadding,
                        top = if (isTv) 56.dp else 96.dp
                    )
                    .height(((1 - scrollBehavior.state.collapsedFraction) * 44).dp)
            ) {
                TABS.forEach { tab ->
                    var tabFocused by remember { mutableStateOf(false) }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .padding(horizontal = 4.dp, vertical = 4.dp)
                            .graphicsLayer {
                                val scale = if (tabFocused) 1.05f else 1f
                                scaleX = scale
                                scaleY = scale
                            }
                            .clip(RoundedCornerShape(8.dp))
                            .border(
                                width = if (tabFocused) 2.dp else 0.dp,
                                color = if (tabFocused) Color.White else Color.Transparent,
                                shape = RoundedCornerShape(8.dp)
                            )
                            .onPreviewKeyEvent { e ->
                                if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionDown) {
                                    runCatching { playFocusRequester.requestFocus() }.isSuccess
                                } else false
                            }
                            .onFocusChanged { tabFocused = it.isFocused }
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = if (isTv) null else rememberRipple(bounded = true),
                                onClick = {
                                    when (tab) {
                                        Tab.TV_SHOWS -> activity.startActivity(Intent(activity, PopularTvActivity::class.java))
                                        Tab.MOVIES -> activity.startActivity(Intent(activity, PopularMoviesActivity::class.java))
                                    }
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = tab,
                            color = colorResource(R.color.text_primary),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            if (isLoadingPluginFeed && activeProviderNames.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = if (isTv) 36.dp else 16.dp, bottom = 18.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xDD181822))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(14.dp), color = Color(0xFFE50914), strokeWidth = 2.dp)
                    Text("Loading ${selectedProvider ?: "plugin"}...", color = Color.White, fontSize = 12.sp)
                }
            } else if (!pluginErrorMessage.isNullOrBlank()) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = if (isTv) 36.dp else 16.dp, bottom = 18.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xEE2B1418))
                        .border(1.dp, Color(0xFFE50914), RoundedCornerShape(14.dp))
                        .clickable { showErrorDialog = true }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Plugin Error (Tap to view)", color = Color(0xFFFF8A8A), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            if (activeProviderNames.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = if (isTv) 36.dp else 16.dp, bottom = 16.dp)
                        .height(44.dp)
                        .graphicsLayer {
                            val scale = if (switcherFocused) 1.06f else 1f
                            scaleX = scale
                            scaleY = scale
                        }
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xF01C1C26))
                        .border(
                            width = if (switcherFocused) 2.dp else 1.dp,
                            color = if (switcherFocused) Color.White else Color.White.copy(alpha = 0.22f),
                            shape = RoundedCornerShape(14.dp)
                        )
                        .onFocusChanged { switcherFocused = it.isFocused }
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = if (isTv) null else rememberRipple(bounded = true),
     

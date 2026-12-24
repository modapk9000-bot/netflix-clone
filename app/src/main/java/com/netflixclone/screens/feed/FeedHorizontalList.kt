package com.netflixclone.screens.feed

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netflixclone.data_models.Media
import com.netflixclone.extensions.getId
import com.netflixclone.extensions.getPosterUrl

@Composable
fun FeedHorizontalList(
    title: String,
    data: List<Media>,
    isLarge: Boolean,
    onItemClick: (Media) -> Unit,
) {
    val listState = rememberLazyListState()
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 20.dp)
    ) {
        Text(
            text = title,
            modifier = Modifier.padding(bottom = 10.dp, start = 16.dp, end = 16.dp),
            color = Color.White,
            fontSize = 18.5.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.2).sp
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(9.dp),
            state = listState
        ) {
            items(data, { it.getId() }) { media ->
                val posterUrl = when (media) {
                    is Media.Movie -> media.getPosterUrl()
                    is Media.Tv -> media.getPosterUrl()
                    else -> null
                }
                Poster(url = posterUrl, isLarge) { onItemClick(media) }
            }
        }
    }
}

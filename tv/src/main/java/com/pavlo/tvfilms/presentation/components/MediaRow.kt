package com.pavlo.tvfilms.presentation.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.foundation.lazy.list.TvLazyRow
import androidx.tv.foundation.lazy.list.items
import androidx.tv.foundation.lazy.list.rememberTvLazyListState
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.pavlo.tvfilms.domain.model.HomeSection
import com.pavlo.tvfilms.domain.model.MediaItem

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun MediaRow(
    section: HomeSection,
    onItemClick: (MediaItem) -> Unit,
    modifier: Modifier = Modifier,
    focusedItemId: String? = null,
    focusRequester: FocusRequester? = null,
) {
    val rowState = rememberTvLazyListState()
    val targetIndex = remember(section.items, focusedItemId) {
        if (focusedItemId != null) {
            section.items.indexOfFirst { it.id == focusedItemId }
        } else {
            -1
        }
    }

    LaunchedEffect(targetIndex) {
        if (targetIndex >= 0 && focusRequester != null) {
            rowState.scrollToItem(targetIndex)
            withFrameNanos { }
            runCatching { focusRequester.requestFocus() }
        }
    }

    Column(modifier = modifier.padding(vertical = 6.dp)) {
        Text(
            text = section.title,
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                color = Color(0xFFDDDDDD)
            ),
            modifier = Modifier.padding(start = 32.dp, bottom = 6.dp)
        )

        TvLazyRow(
            state = rowState,
            contentPadding = PaddingValues(horizontal = 32.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(
                items = section.items,
                key = { it.id }
            ) { item ->
                val isTarget = focusedItemId != null && item.id == focusedItemId && focusRequester != null
                MediaCard(
                    item = item,
                    modifier = if (isTarget) Modifier.focusRequester(focusRequester!!) else Modifier,
                    onClick = { onItemClick(item) }
                )
            }
        }
    }
}
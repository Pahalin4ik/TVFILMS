package com.pavlo.tvfilms.presentation.home

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.foundation.lazy.list.TvLazyColumn
import androidx.tv.foundation.lazy.list.TvLazyRow
import androidx.tv.foundation.lazy.list.items
import androidx.tv.foundation.lazy.list.rememberTvLazyListState
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.pavlo.tvfilms.domain.model.ContinueWatchingItem
import com.pavlo.tvfilms.domain.model.MediaItem
import com.pavlo.tvfilms.presentation.components.MediaRow
import com.pavlo.tvfilms.presentation.settings.ApiKeyDialog
import java.util.Locale
import kotlinx.coroutines.yield

private const val SECTION_HEADER = "header"
private const val SECTION_CONTINUE = "continue_watching"
private const val ITEM_SEARCH_BTN = "search_btn"

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onMediaClick: (MediaItem) -> Unit,
    onContinueWatchingClick: (ContinueWatchingItem) -> Unit,
    onSearchClick: () -> Unit,
    currentApiKey: String?,
    onSaveApiKey: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsState()
    var isApiKeyDialogOpen by remember { mutableStateOf(value = false) }
    val retryFocusRequester = remember { FocusRequester() }
    val restoreFocusRequester = remember { FocusRequester() }
    val columnState = rememberTvLazyListState()

    val isInvalidKey = (uiState as? HomeUiState.Success)?.isInvalidApiKey == true
    LaunchedEffect(isInvalidKey) {
        if (isInvalidKey) {
            isApiKeyDialogOpen = true
            viewModel.consumeInvalidApiKeyFlag()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF0E0E10))
    ) {
        when (val state = uiState) {
            is HomeUiState.Loading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = "Завантаження каталогу...",
                        style = MaterialTheme.typography.titleMedium.copy(color = Color.LightGray)
                    )
                }
            }

            is HomeUiState.Error -> {
                LaunchedEffect(Unit) {
                    yield()
                    runCatching { retryFocusRequester.requestFocus() }
                }

                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = state.message,
                            color = Color(0xFFFF5252),
                            modifier = Modifier.padding(bottom = 12.dp)
                        )
                        FastPillButton(
                            text = "Спробувати знову",
                            containerColor = Color(0xFF222226),
                            isBold = true,
                            fontSize = 13,
                            modifier = Modifier.focusRequester(retryFocusRequester),
                            onClick = { viewModel.loadHomeData() }
                        )
                    }
                }
            }

            is HomeUiState.Success -> {
                val savedFocus = viewModel.lastFocusTarget

                // Обчислюємо вертикальний індекс елемента у TvLazyColumn для прокрутки до потрібного ряду
                val targetColumnIndex = remember(savedFocus, state.continueWatching.isNotEmpty(), state.sections) {
                    if (savedFocus == null) return@remember -1
                    val hasContinue = state.continueWatching.isNotEmpty()
                    when (savedFocus.sectionKey) {
                        SECTION_HEADER -> 0
                        SECTION_CONTINUE -> if (hasContinue) 1 else 0
                        else -> {
                            val sectionIdx = state.sections.indexOfFirst { it.title == savedFocus.sectionKey }
                            if (sectionIdx >= 0) {
                                1 + (if (hasContinue) 1 else 0) + sectionIdx
                            } else {
                                -1
                            }
                        }
                    }
                }

                LaunchedEffect(targetColumnIndex, savedFocus) {
                    if (savedFocus != null && targetColumnIndex >= 0) {
                        columnState.scrollToItem(targetColumnIndex)
                        withFrameNanos { }
                        runCatching { restoreFocusRequester.requestFocus() }
                    }
                }

                TvLazyColumn(
                    state = columnState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = 20.dp, bottom = 24.dp)
                ) {
                    item(key = SECTION_HEADER) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 32.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "UAFILMS",
                                style = MaterialTheme.typography.titleLarge.copy(
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFFE50914),
                                    fontSize = 22.sp
                                )
                            )

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val isSearchRestored = savedFocus?.sectionKey == SECTION_HEADER &&
                                        savedFocus.itemId == ITEM_SEARCH_BTN

                                FastCircleIconButton(
                                    icon = Icons.Rounded.Search,
                                    contentDescription = "Пошук",
                                    size = 40.dp,
                                    iconSize = 20.dp,
                                    modifier = if (isSearchRestored) {
                                        Modifier.focusRequester(restoreFocusRequester)
                                    } else {
                                        Modifier
                                    },
                                    onClick = {
                                        viewModel.saveFocusTarget(SECTION_HEADER, ITEM_SEARCH_BTN)
                                        onSearchClick()
                                    }
                                )

                                val hasKey = !currentApiKey.isNullOrBlank()
                                FastPillButton(
                                    text = if (hasKey) "✓ Ключ підключено" else "Ввести API-ключ",
                                    containerColor = if (hasKey) Color(0xFF1E3A20) else Color(0xFF222226),
                                    isBold = false,
                                    fontSize = 11,
                                    onClick = { isApiKeyDialogOpen = true }
                                )
                            }
                        }
                    }

                    if (state.continueWatching.isNotEmpty()) {
                        item(key = SECTION_CONTINUE) {
                            val focusedCwId = if (savedFocus?.sectionKey == SECTION_CONTINUE) {
                                savedFocus.itemId
                            } else {
                                null
                            }

                            ContinueWatchingRow(
                                items = state.continueWatching,
                                focusedItemId = focusedCwId,
                                restoreFocusRequester = restoreFocusRequester,
                                onItemClick = { cwItem ->
                                    viewModel.saveFocusTarget(SECTION_CONTINUE, cwItem.movieId)
                                    onContinueWatchingClick(cwItem)
                                }
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                        }
                    }

                    items(state.sections, key = { it.title }) { section ->
                        val isTargetSection = savedFocus?.sectionKey == section.title

                        MediaRow(
                            section = section,
                            focusedItemId = if (isTargetSection) savedFocus?.itemId else null,
                            focusRequester = if (isTargetSection) restoreFocusRequester else null,
                            onItemClick = { mediaItem ->
                                viewModel.saveFocusTarget(section.title, mediaItem.id)
                                onMediaClick(mediaItem)
                            }
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                    }
                }
            }
        }

        if (isApiKeyDialogOpen) {
            ApiKeyDialog(
                currentKey = currentApiKey,
                onSave = { key ->
                    onSaveApiKey(key)
                    viewModel.loadHomeData()
                },
                onDismiss = { isApiKeyDialogOpen = false },
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ContinueWatchingRow(
    items: List<ContinueWatchingItem>,
    onItemClick: (ContinueWatchingItem) -> Unit,
    modifier: Modifier = Modifier,
    focusedItemId: String? = null,
    restoreFocusRequester: FocusRequester? = null
) {
    val rowState = rememberTvLazyListState()
    val targetIndex = remember(items, focusedItemId) {
        if (focusedItemId != null) {
            items.indexOfFirst { it.movieId == focusedItemId }
        } else {
            -1
        }
    }

    LaunchedEffect(targetIndex) {
        if (targetIndex >= 0 && restoreFocusRequester != null) {
            rowState.scrollToItem(targetIndex)
            withFrameNanos { }
            runCatching { restoreFocusRequester.requestFocus() }
        }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = "Продовжити перегляд",
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.Bold,
                color = Color.White,
                fontSize = 18.sp
            ),
            modifier = Modifier.padding(horizontal = 32.dp, vertical = 8.dp)
        )

        TvLazyRow(
            state = rowState,
            contentPadding = PaddingValues(horizontal = 32.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            items(items, key = { it.movieId }) { item ->
                val isTarget = focusedItemId != null && item.movieId == focusedItemId && restoreFocusRequester != null
                ContinueWatchingCard(
                    item = item,
                    modifier = if (isTarget) Modifier.focusRequester(restoreFocusRequester!!) else Modifier,
                    onClick = { onItemClick(item) }
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ContinueWatchingCard(
    item: ContinueWatchingItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isFocused by remember { mutableStateOf(false) }

    val subtitleText = remember(item) {
        val timeLabel = if (item.positionMs > 0L) " (${formatShortTime(item.positionMs)})" else ""
        if (item.isSeries && item.seasonNumber != null && item.episodeNumber != null) {
            "S${item.seasonNumber} • E${item.episodeNumber}$timeLabel"
        } else {
            "Зупинено на ${formatShortTime(item.positionMs)}"
        }
    }

    Column(
        modifier = modifier
            .width(136.dp)
            .onFocusChanged { isFocused = it.isFocused }
            .onPreviewKeyEvent { event ->
                val isDown = event.nativeKeyEvent.action == KeyEvent.ACTION_DOWN
                val isEnter = event.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
                        event.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER
                if (isDown && isEnter) {
                    onClick()
                    true
                } else {
                    false
                }
            }
            .clickable(indication = null, interactionSource = null, onClick = onClick)
            .focusable()
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .background(Color(0xFF1E1E1E))
                .border(
                    width = if (isFocused) 2.5.dp else 1.dp,
                    color = if (isFocused) Color.White else Color(0x33FFFFFF)
                )
        ) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(item.posterUrl)
                    .size(240, 360)
                    .crossfade(false)
                    .build(),
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )

            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(4.dp)
                    .background(Color(0xAA000000))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(item.progressFraction.coerceIn(0.03f, 1f))
                        .fillMaxHeight()
                        .background(Color(0xFFE50914))
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = item.title,
            color = if (isFocused) Color.White else Color(0xFFE0E0E0),
            fontWeight = if (isFocused) FontWeight.Bold else FontWeight.Medium,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        Text(
            text = subtitleText,
            color = if (isFocused) Color(0xFFFF6B6B) else Color.Gray,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun formatShortTime(ms: Long): String {
    val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun FastCircleIconButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    iconSize: Dp = 20.dp,
) {
    var isFocused by remember { mutableStateOf(value = false) }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(if (isFocused) Color.White else Color(0xFF222226))
            .border(
                width = if (isFocused) 2.5.dp else 1.5.dp,
                color = if (isFocused) Color.White else Color(0x66FFFFFF),
                shape = CircleShape,
            )
            .onFocusChanged { isFocused = it.isFocused }
            .onPreviewKeyEvent { event ->
                val isDown = event.nativeKeyEvent.action == KeyEvent.ACTION_DOWN
                val isEnter = event.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
                        event.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER
                if (isDown && isEnter) {
                    onClick()
                    true
                } else {
                    false
                }
            }
            .clickable(indication = null, interactionSource = null, onClick = onClick)
            .focusable(),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (isFocused) Color.Black else Color.White,
            modifier = Modifier.size(iconSize),
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun FastPillButton(
    text: String,
    containerColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isBold: Boolean = false,
    fontSize: Int = 11,
) {
    var isFocused by remember { mutableStateOf(value = false) }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .height(40.dp)
            .clip(CircleShape)
            .background(if (isFocused) Color.White else containerColor)
            .border(
                width = if (isFocused) 2.5.dp else 1.5.dp,
                color = if (isFocused) Color.White else Color(0x66FFFFFF),
                shape = CircleShape,
            )
            .onFocusChanged { isFocused = it.isFocused }
            .onPreviewKeyEvent { event ->
                val isDown = event.nativeKeyEvent.action == KeyEvent.ACTION_DOWN
                val isEnter = event.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
                        event.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER
                if (isDown && isEnter) {
                    onClick()
                    true
                } else {
                    false
                }
            }
            .clickable(indication = null, interactionSource = null, onClick = onClick)
            .focusable()
            .padding(horizontal = 16.dp),
    ) {
        Text(
            text = text,
            color = if (isFocused) Color.Black else Color.White,
            fontSize = fontSize.sp,
            fontWeight = if (isBold || isFocused) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
        )
    }
}
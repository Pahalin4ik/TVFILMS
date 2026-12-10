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
import androidx.compose.material.icons.rounded.Settings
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
import java.util.Locale
import kotlinx.coroutines.yield

private const val SECTION_HEADER = "header"
private const val SECTION_CONTINUE = "continue_watching"
private const val ITEM_SEARCH_BTN = "search_btn"
private const val ITEM_SETTINGS_BTN = "settings_btn"
private val HOME_TABS = listOf(
    "Головна" to "home",
    "Фільми" to "movies",
    "Серіали" to "series",
    "Мультфільми" to "cartoons",
    "Аніме" to "anime"
)

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onMediaClick: (MediaItem) -> Unit,
    onContinueWatchingClick: (ContinueWatchingItem) -> Unit,
    onSearchClick: () -> Unit,
    onSettingsClick: () -> Unit,
    isApiServerConfigured: Boolean,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsState()
    val retryFocusRequester = remember { FocusRequester() }
    val restoreFocusRequester = remember { FocusRequester() }
    val columnState = rememberTvLazyListState()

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
                            text = if (isApiServerConfigured) {
                                state.message
                            } else {
                                "Вкажіть адресу API-сервера в налаштуваннях"
                            },
                            color = Color(0xFFFF5252),
                            modifier = Modifier.padding(bottom = 12.dp)
                        )
                        FastPillButton(
                            text = if (isApiServerConfigured) "Спробувати знову" else "Відкрити налаштування",
                            containerColor = Color(0xFF222226),
                            isBold = true,
                            fontSize = 13,
                            modifier = Modifier.focusRequester(retryFocusRequester),
                            onClick = {
                                if (isApiServerConfigured) {
                                    viewModel.loadHomeData()
                                } else {
                                    onSettingsClick()
                                }
                            }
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
                        val selectedTab by viewModel.selectedTabFlow.collectAsState()
                        val selectedTabFocusRequester = remember { FocusRequester() }
                        LaunchedEffect(selectedTab, savedFocus) {
                            if (savedFocus == null) {
                                yield()
                                runCatching { selectedTabFocusRequester.requestFocus() }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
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
                            HOME_TABS.forEach { (label, key) ->
                                val active = selectedTab == key
                                var tabFocused by remember(key) { mutableStateOf(false) }
                                Text(
                                    text = label,
                                    color = if (active) Color.White else Color(0xFFAAAAAA),
                                    fontSize = 14.sp,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                    modifier = Modifier
                                        .then(if (active) Modifier.focusRequester(selectedTabFocusRequester) else Modifier)
                                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(6.dp))
                                        .background(if (tabFocused) Color(0xFF44444A) else if (active) Color(0xFF25252A) else Color.Transparent)
                                        .border(if (tabFocused) 2.dp else 0.dp, if (tabFocused) Color.White else Color.Transparent)
                                        .padding(horizontal = 10.dp, vertical = 8.dp)
                                        .onFocusChanged { tabFocused = it.isFocused }
                                        .focusable()
                                        .clickable(indication = null, interactionSource = null) { viewModel.selectTab(key) }
                                )
                            }
                            Spacer(modifier = Modifier.weight(1f))
                            val isSearchRestored = savedFocus?.sectionKey == SECTION_HEADER &&
                                savedFocus.itemId == ITEM_SEARCH_BTN
                            FastCircleIconButton(
                                icon = Icons.Rounded.Search,
                                contentDescription = "Пошук",
                                size = 40.dp,
                                iconSize = 20.dp,
                                modifier = if (isSearchRestored) Modifier.focusRequester(restoreFocusRequester) else Modifier,
                                onClick = {
                                    viewModel.saveFocusTarget(SECTION_HEADER, ITEM_SEARCH_BTN)
                                    onSearchClick()
                                }
                            )
                            val isSettingsRestored = savedFocus?.sectionKey == SECTION_HEADER &&
                                savedFocus.itemId == ITEM_SETTINGS_BTN
                            FastCircleIconButton(
                                icon = Icons.Rounded.Settings,
                                contentDescription = "Налаштування",
                                size = 40.dp,
                                iconSize = 20.dp,
                                modifier = if (isSettingsRestored) Modifier.focusRequester(restoreFocusRequester) else Modifier,
                                onClick = {
                                    viewModel.saveFocusTarget(SECTION_HEADER, ITEM_SETTINGS_BTN)
                                    onSettingsClick()
                                }
                            )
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

                    if (state.recommendationTitle != null && state.recommendations.isNotEmpty()) {
                        item(key = "recommendations_since") {
                            MediaRow(
                                section = com.pavlo.tvfilms.domain.model.HomeSection(
                                    title = "Оскільки ви подивилися ${state.recommendationTitle}",
                                    items = state.recommendations
                                ),
                                onItemClick = { mediaItem ->
                                    viewModel.saveFocusTarget("recommendations_since", mediaItem.id)
                                    onMediaClick(mediaItem)
                                }
                            )
                            Spacer(modifier = Modifier.height(6.dp))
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
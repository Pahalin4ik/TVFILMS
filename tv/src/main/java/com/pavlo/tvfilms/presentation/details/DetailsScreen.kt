package com.pavlo.tvfilms.presentation.details

import android.view.KeyEvent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.foundation.lazy.list.TvLazyColumn
import androidx.tv.foundation.lazy.list.TvLazyRow
import androidx.tv.foundation.lazy.list.items
import androidx.tv.foundation.lazy.list.itemsIndexed
import androidx.tv.foundation.lazy.list.rememberTvLazyListState
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.pavlo.tvfilms.domain.model.Comment
import com.pavlo.tvfilms.domain.model.Episode
import com.pavlo.tvfilms.domain.model.MediaItem
import com.pavlo.tvfilms.presentation.components.MediaCard
import com.pavlo.tvfilms.presentation.navigation.Screen
import com.pavlo.tvfilms.presentation.player.ProviderOption
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.yield
import kotlinx.coroutines.launch

@OptIn(ExperimentalFoundationApi::class)
private val NoBringIntoViewSpec = object : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = 0f
}

@OptIn(ExperimentalFoundationApi::class)
private val DefaultBringIntoViewSpec = object : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val trailingEdge = offset + size
        return when {
            offset >= 0f && trailingEdge <= containerSize -> 0f
            offset < 0f && trailingEdge > containerSize -> 0f
            abs(offset) < abs(trailingEdge - containerSize) -> offset
            else -> trailingEdge - containerSize
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun DetailsScreen(
    viewModel: DetailsViewModel,
    onPlayClick: (Screen.Player) -> Unit,
    onBackClick: () -> Unit,
    onRecommendationClick: (MediaItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsState()
    val playButtonFocusRequester = remember { FocusRequester() }
    val selectedEpisodeFocusRequester = remember { FocusRequester() }
    val retryButtonFocusRequester = remember { FocusRequester() }
    val listState = rememberTvLazyListState()
    val seasonsRowState = rememberTvLazyListState()
    val episodesRowState = rememberTvLazyListState()
    val scrollScope = rememberCoroutineScope()
    val keepAtTop = remember(listState, scrollScope) {
        {
            scrollScope.launch {
                withFrameNanos { }
                listState.scrollToItem(0, 0)
            }
            Unit
        }
    }
    val revealItem: (Int) -> Unit = remember(listState, scrollScope) {
        { index ->
            scrollScope.launch {
                val viewportHeight = listState.layoutInfo.viewportSize.height
                val targetOffset = -(viewportHeight * 0.6f).toInt()
                val visibleItem = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
                if (visibleItem == null || abs(visibleItem.offset - targetOffset) > 32) {
                    listState.animateScrollToItem(index, targetOffset)
                }
            }
            Unit
        }
    }
    val handleBack: () -> Unit = remember(viewModel, onBackClick) {
        {
            viewModel.cancelStreams()
            onBackClick()
        }
    }

    DisposableEffect(viewModel) {
        onDispose {
            viewModel.cancelStreams()
        }
    }

    LaunchedEffect(uiState.isLoading, uiState.details != null, uiState.errorMessage != null) {
        if (!uiState.isLoading) {
            yield()
            runCatching {
                if (uiState.details != null) {
                    val details = uiState.details
                    val currentSeason = details?.seasons?.getOrNull(uiState.selectedSeasonIndex)
                    val selectedEpisodeIndex = currentSeason?.episodes
                        ?.indexOfFirst { it.episodeNumber == uiState.selectedEpisodeNumber }
                        ?.takeIf { it >= 0 }

                    if (details?.isSeries == true && selectedEpisodeIndex != null) {
                        episodesRowState.scrollToItem(selectedEpisodeIndex)
                        withFrameNanos { }
                        selectedEpisodeFocusRequester.requestFocus()
                    } else {
                        playButtonFocusRequester.requestFocus()
                    }
                } else if (uiState.errorMessage != null) {
                    retryButtonFocusRequester.requestFocus()
                }
            }
        }
    }
    CompositionLocalProvider(LocalBringIntoViewSpec provides NoBringIntoViewSpec) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF0E0E10))
            .onPreviewKeyEvent { keyEvent ->
                val isDown = keyEvent.nativeKeyEvent.action == KeyEvent.ACTION_DOWN
                val isBack = keyEvent.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_BACK
                if (isDown && isBack) {
                    handleBack()
                    true
                } else {
                    false
                }
            }
    ) {
        if (uiState.isLoading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = "Завантаження...",
                    style = MaterialTheme.typography.titleMedium.copy(color = Color.White)
                )
            }
        } else if (uiState.errorMessage != null && uiState.details == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 40.dp, vertical = 24.dp)
            ) {
                FastCircleBackButton(
                    onClick = handleBack,
                    modifier = Modifier.align(Alignment.TopStart)
                )

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.align(Alignment.Center)
                ) {
                    Text(
                        text = uiState.errorMessage ?: "Помилка завантаження",
                        color = Color(0xFFFF5252),
                        modifier = Modifier.padding(bottom = 12.dp)
                    )
                    FastRectButton(
                        text = "Повторити",
                        containerColor = Color(0xFF222226),
                        isBold = true,
                        modifier = Modifier.focusRequester(retryButtonFocusRequester),
                        onClick = { viewModel.loadDetails() }
                    )
                }
            }
        } else if (uiState.details != null) {
            val details = uiState.details!!

            val hasSeriesControls = details.isSeries && details.seasons.isNotEmpty()
            val hasRecommendationsItem =
                uiState.recommendations.isNotEmpty() || uiState.recommendationsError != null
            val recommendationsIndex = if (hasSeriesControls) 2 else 1
            val commentsIndex = 1 +
                (if (hasSeriesControls) 1 else 0) +
                (if (hasRecommendationsItem) 1 else 0)

            TvLazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .onFocusChanged { focusState ->
                        if (focusState.hasFocus && listState.firstVisibleItemIndex == 0 &&
                            listState.firstVisibleItemScrollOffset != 0
                        ) {
                            keepAtTop()
                        }
                    },
                contentPadding = PaddingValues(horizontal = 40.dp, vertical = 24.dp)
            ) {
                item(key = "header") {
                    FastCircleBackButton(
                        onClick = handleBack,
                        modifier = Modifier.padding(bottom = 16.dp),
                        onFocused = keepAtTop
                    )

                    Row(modifier = Modifier.fillMaxWidth()) {
                        AsyncImage(
                            model = ImageRequest.Builder(LocalContext.current)
                                .data(details.posterUrl)
                                .size(240, 360)
                                .crossfade(enable = false)
                                .build(),
                            contentDescription = details.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .width(170.dp)
                                .aspectRatio(2f / 3f)
                                .background(Color(0xFF1E1E1E))
                        )

                        Spacer(modifier = Modifier.width(28.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = details.title,
                                style = MaterialTheme.typography.headlineMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    fontSize = 26.sp
                                )
                            )

                            if (!details.originalTitle.isNullOrBlank()) {
                                Text(
                                    text = details.originalTitle,
                                    color = Color.Gray,
                                    fontSize = 13.sp,
                                    modifier = Modifier.padding(top = 2.dp)
                                )
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(top = 10.dp)
                            ) {
                                if (details.year != null) {
                                    Text(
                                        text = details.year.toString(),
                                        color = Color.LightGray,
                                        fontSize = 13.sp
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                }

                                if (details.rating != null && details.rating > 0.0) {
                                    Box(
                                        modifier = Modifier
                                            .background(Color(0xFFE50914))
                                            .padding(horizontal = 5.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = "★ ${String.format(Locale.US, "%.1f", details.rating)}",
                                            color = Color.White,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(10.dp))
                                }

                                val effectiveRuntime = details.runtimeMinutes ?: uiState.streamRuntimeMinutes
                                if (effectiveRuntime != null && effectiveRuntime > 0) {
                                    Text(
                                        text = formatRuntime(effectiveRuntime),
                                        color = Color.LightGray,
                                        fontSize = 13.sp
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                }

                                if (details.genres.isNotEmpty()) {
                                    Text(
                                        text = details.genres.asSequence().take(3).joinToString(" • "),
                                        color = Color.Gray,
                                        fontSize = 13.sp
                                    )
                                }
                            }

                            if (!details.description.isNullOrBlank()) {
                                Text(
                                    text = details.description,
                                    color = Color(0xFFCCCCCC),
                                    fontSize = 13.sp,
                                    lineHeight = 18.sp,
                                    maxLines = 4,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(top = 12.dp)
                                )
                            }

                            if (!details.isSeries) {
                                VoiceoverSection(
                                    isStreamsLoading = uiState.isStreamsLoading,
                                    availableVoices = uiState.availableVoices,
                                    selectedVoice = uiState.selectedVoice,
                                    onSelectVoice = { viewModel.selectVoice(it) },
                                    onOptionFocused = keepAtTop,
                                    streamsError = uiState.streamsError
                                )

                                val isMovieReady = uiState.selectedVoice != null
                                val playLabel = when {
                                    uiState.selectedVoice != null -> {
                                        if (uiState.savedPositionMs > 0L) {
                                            "▶ Продовжити (${formatResumeTime(uiState.savedPositionMs)})"
                                        } else {
                                            "▶ Дивитись"
                                        }
                                    }
                                    uiState.isStreamsLoading -> "Пошук озвучок..."
                                    else -> "Немає джерел"
                                }

                                FastRectButton(
                                    text = playLabel,
                                    containerColor = if (isMovieReady) Color(0xFFE50914) else Color(0xFF333338),
                                    isBold = true,
                                    modifier = Modifier
                                        .padding(top = 16.dp)
                                        .focusRequester(playButtonFocusRequester),
                                    onFocused = keepAtTop,
                                    onClick = {
                                        if (!isMovieReady) return@FastRectButton
                                        viewModel.cancelStreams()
                                        onPlayClick(
                                            Screen.Player(
                                                movieId = details.id,
                                                title = details.title,
                                                posterUrl = details.posterUrl,
                                                isSeries = false,
                                                initialSource = uiState.selectedVoice?.source,
                                                initialAudioTrackName = uiState.selectedVoice?.selectedAudioTrackName,
                                                initialPositionMs = uiState.savedPositionMs
                                            )
                                        )
                                    }
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(24.dp))
                }

                if (details.isSeries && details.seasons.isNotEmpty()) {
                    item(key = "series_controls") {
                        val currentSeason = details.seasons.getOrNull(uiState.selectedSeasonIndex)
                        val selectedEpisodeIndex = currentSeason?.episodes
                            ?.indexOfFirst { it.episodeNumber == uiState.selectedEpisodeNumber }
                            ?.takeIf { it >= 0 }

                        Text(
                            text = "Сезони",
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            fontSize = 16.sp,
                            modifier = Modifier.padding(bottom = 8.dp)
                        )

                        TvLazyRow(
                            state = seasonsRowState,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(bottom = 16.dp)
                        ) {
                            itemsIndexed(details.seasons) { index, season ->
                                val isSelected = index == uiState.selectedSeasonIndex
                                FastRectButton(
                                    text = season.title,
                                    containerColor = if (isSelected) Color(0xFFE50914) else Color(0xFF222222),
                                    isBold = isSelected,
                                    fontSize = 12,
                                    onFocused = {
                                        keepAtTop()
                                        if (seasonsRowState.layoutInfo.visibleItemsInfo.none { it.index == index }) {
                                            scrollScope.launch { seasonsRowState.scrollToItem(index) }
                                        }
                                    },
                                    onDpadDown = if (selectedEpisodeIndex != null) {
                                        {
                                            scrollScope.launch {
                                                if (episodesRowState.layoutInfo.visibleItemsInfo.none {
                                                        it.index == selectedEpisodeIndex
                                                    }
                                                ) {
                                                    episodesRowState.scrollToItem(selectedEpisodeIndex)
                                                }
                                                withFrameNanos { }
                                                selectedEpisodeFocusRequester.requestFocus()
                                            }
                                        }
                                    } else {
                                        null
                                    },
                                    onClick = { viewModel.selectSeason(index) }
                                )
                            }
                        }

                        if (currentSeason != null) {
                            Text(
                                text = "Серії",
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                fontSize = 16.sp,
                                modifier = Modifier.padding(bottom = 8.dp)
                            )

                            TvLazyRow(
                                state = episodesRowState,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(bottom = 16.dp)
                            ) {
                                itemsIndexed(
                                    items = currentSeason.episodes,
                                    key = { _, episode -> episode.episodeNumber }
                                ) { index, episode ->
                                    val isSelected = episode.episodeNumber == uiState.selectedEpisodeNumber
                                    FastEpisodeCard(
                                        episode = episode,
                                        isSelected = isSelected,
                                        modifier = if (episode.episodeNumber == uiState.selectedEpisodeNumber) {
                                            Modifier.focusRequester(selectedEpisodeFocusRequester)
                                        } else {
                                            Modifier
                                        },
                                        onFocused = {
                                            keepAtTop()
                                            if (episodesRowState.layoutInfo.visibleItemsInfo.none { it.index == index }) {
                                                scrollScope.launch { episodesRowState.scrollToItem(index) }
                                            }
                                        },
                                        onClick = {
                                            if (!isSelected) {
                                                viewModel.selectEpisode(episode.episodeNumber)
                                            }
                                        }
                                    )
                                }
                            }

                            VoiceoverSection(
                                isStreamsLoading = uiState.isStreamsLoading,
                                availableVoices = uiState.availableVoices,
                                selectedVoice = uiState.selectedVoice,
                                onSelectVoice = { viewModel.selectVoice(it) },
                                onOptionFocused = keepAtTop,
                                streamsError = uiState.streamsError,
                                modifier = Modifier.padding(bottom = 16.dp)
                            )

                            val activeEp = uiState.selectedEpisodeNumber ?: 1
                            val seasonLabel = if (currentSeason.title.startsWith("Сезон", ignoreCase = true)) {
                                "S${currentSeason.seasonNumber}"
                            } else {
                                currentSeason.title
                            }
                            val isReadyToPlay = uiState.selectedVoice != null
                            val seriesButtonText = when {
                                uiState.selectedVoice != null -> {
                                    if (uiState.savedPositionMs > 0L) {
                                        "▶ Продовжити $seasonLabel • E$activeEp (${formatResumeTime(uiState.savedPositionMs)})"
                                    } else {
                                        "▶ Дивитись $seasonLabel • E$activeEp"
                                    }
                                }
                                uiState.isStreamsLoading -> "Пошук озвучок..."
                                else -> "Немає джерел для цієї серії"
                            }
                            val lastSeasonNum = details.lastSeason
                                ?: details.seasons.maxOfOrNull { it.seasonNumber }
                            val lastEpisodeNum = details.lastEpisode
                                ?: currentSeason.episodes.maxOfOrNull { it.episodeNumber }
                                ?: currentSeason.episodes.size
                            FastRectButton(
                                text = seriesButtonText,
                                containerColor = if (isReadyToPlay) Color(0xFFE50914) else Color(0xFF333338),
                                isBold = true,
                                modifier = Modifier
                                    .padding(top = 4.dp, bottom = 16.dp)
                                    .focusRequester(playButtonFocusRequester),
                                onFocused = keepAtTop,
                                onClick = {
                                    if (!isReadyToPlay) return@FastRectButton
                                    viewModel.cancelStreams()
                                    val (apiSeason, apiEpisode) = viewModel.getPlayCoordinates(
                                        currentSeason.seasonNumber,
                                        activeEp
                                    )
                                    onPlayClick(
                                        Screen.Player(
                                            movieId = details.id,
                                            title = details.title,
                                            posterUrl = details.posterUrl,
                                            isSeries = true,
                                            originalSeason = currentSeason.seasonNumber,
                                            originalEpisode = activeEp,
                                            season = apiSeason,
                                            episode = apiEpisode,
                                            lastSeason = lastSeasonNum,
                                            lastEpisode = lastEpisodeNum,
                                            initialSource = uiState.selectedVoice?.source,
                                            initialAudioTrackName = uiState.selectedVoice?.selectedAudioTrackName,
                                            initialPositionMs = uiState.savedPositionMs
                                        )
                                    )
                                }
                            )
                        }
                    }
                }

                if (uiState.recommendations.isNotEmpty()) {
                    item(
                        key = "recommendations",
                        contentType = "recommendations"
                    ) {
                        Text(
                            text = "Рекомендації",
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            fontSize = 16.sp,
                            modifier = Modifier.padding(bottom = 8.dp)
                        )
                        CompositionLocalProvider(LocalBringIntoViewSpec provides DefaultBringIntoViewSpec) {
                            TvLazyRow(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(bottom = 16.dp)
                            ) {
                                items(
                                    items = uiState.recommendations,
                                    key = { item -> "${item.mediaType ?: if (item.isSeries) "tv" else "movie"}_${item.id}" }
                                ) { item ->
                                    MediaCard(
                                        item = item,
                                        onClick = { onRecommendationClick(item) },
                                        onFocused = { revealItem(recommendationsIndex) }
                                    )
                                }
                            }
                        }
                    }
                } else if (uiState.recommendationsError != null) {
                    item(key = "recommendations_error") {
                        Text(
                            text = uiState.recommendationsError.orEmpty(),
                            color = Color(0xFFFF6B6B),
                            fontSize = 12.sp,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    }
                }

                    item(key = "comments_header") {
                        Text(
                            text = "Коментарі глядачів",
                            color = Color.White,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .padding(top = 8.dp, bottom = 8.dp)
                                .onFocusChanged { state ->
                                    if (state.isFocused) revealItem(commentsIndex)
                                }
                        )
                    }

                    if (uiState.comments.isNotEmpty()) {
                        itemsIndexed(
                            items = uiState.comments,
                            key = { index, comment ->
                                comment.id?.toString() ?: "${index}_${comment.author}_${comment.date}"
                            }
                        ) { index, comment ->
                            CommentCard(
                                comment = comment,
                                modifier = Modifier
                                    .padding(bottom = 10.dp)
                                    .onFocusChanged { state ->
                                        if (state.isFocused) revealItem(commentsIndex + 1 + index)
                                    }
                            )
                        }
                    }

                    if (uiState.isCommentsLoading && uiState.comments.isEmpty()) {
                        item(key = "comments_loading") {
                            Text(
                                text = "Завантаження коментарів...",
                                color = Color.Gray,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(vertical = 8.dp)
                            )
                        }
                    } else if (uiState.commentsError != null) {
                        item(key = "comments_error") {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.padding(vertical = 8.dp)
                            ) {
                                Text(
                                    text = uiState.commentsError.orEmpty(),
                                    color = Color(0xFFFF6B6B),
                                    fontSize = 13.sp
                                )
                                FastRectButton(
                                    text = "Повторити",
                                    containerColor = Color(0xFF222226),
                                    fontSize = 12,
                                    onFocused = { revealItem(commentsIndex + 1) },
                                    onClick = { viewModel.retryComments() }
                                )
                            }
                        }
                    } else if (uiState.comments.isEmpty() && !uiState.isCommentsLoading) {
                        item(key = "comments_empty") {
                            Text(
                                text = "Коментарів поки немає",
                                color = Color.Gray,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(vertical = 8.dp)
                            )
                        }
                    }

                    if (uiState.hasMoreComments || (uiState.isCommentsLoading && uiState.comments.isNotEmpty())) {
                        item(key = "comments_load_more") {
                            Box(modifier = Modifier.padding(top = 6.dp, bottom = 16.dp)) {
                                if (uiState.isCommentsLoading) {
                                    Text(
                                        text = "Завантаження...",
                                        color = Color.Gray,
                                        fontSize = 13.sp
                                    )
                                } else {
                                    FastRectButton(
                                        text = "Завантажити ще 5 коментарів",
                                        containerColor = Color(0xFF222226),
                                        isBold = true,
                                        fontSize = 12,
                                        onFocused = { revealItem(commentsIndex + 1 + uiState.comments.size) },
                                        onClick = { viewModel.loadMoreComments() }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatRuntime(minutes: Int): String {
    val hours = minutes / 60
    val mins = minutes % 60
    return when {
        hours > 0 && mins > 0 -> "$hours год $mins хв"
        hours > 0 -> "$hours год"
        else -> "$mins хв"
    }
}

private fun formatResumeTime(ms: Long): String {
    val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
}

@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun VoiceoverSection(
    isStreamsLoading: Boolean,
    availableVoices: List<ProviderOption>,
    selectedVoice: ProviderOption?,
    onSelectVoice: (ProviderOption) -> Unit,
    onOptionFocused: () -> Unit,
    modifier: Modifier = Modifier,
    streamsError: String? = null
) {
    Column(modifier = modifier.padding(top = 4.dp)) {
        val statusText = when {
            isStreamsLoading -> if (availableVoices.isEmpty()) "Балансери: пошук джерел..." else "Балансери й озвучення (пошук триває):"
            availableVoices.isNotEmpty() -> "Балансери й озвучення:"
            !streamsError.isNullOrBlank() -> streamsError
            else -> "Балансери: джерел не знайдено"
        }
        val statusColor = if (!isStreamsLoading && availableVoices.isEmpty() && !streamsError.isNullOrBlank()) {
            Color(0xFFFF6B6B)
        } else {
            Color.LightGray
        }

        Text(
            text = statusText,
            color = statusColor,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(bottom = 6.dp)
        )

        if (availableVoices.isNotEmpty()) {
            val voicesRowState = rememberTvLazyListState()
            val scrollScope = rememberCoroutineScope()
            TvLazyRow(
                state = voicesRowState,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(availableVoices) { index, option ->
                    val isSelected = option.source.url == selectedVoice?.source?.url &&
                        option.source.balancer == selectedVoice.source.balancer &&
                        option.providerName == selectedVoice.providerName &&
                        option.selectedAudioTrackName == selectedVoice.selectedAudioTrackName
                    FastRectButton(
                        text = option.getDisplayName(),
                        containerColor = if (isSelected) Color(0xFFE50914) else Color(0xFF222226),
                        isBold = isSelected,
                        fontSize = 11,
                        onFocused = {
                            onOptionFocused()
                            if (voicesRowState.layoutInfo.visibleItemsInfo.none { it.index == index }) {
                                scrollScope.launch { voicesRowState.scrollToItem(index) }
                            }
                        },
                        onClick = { onSelectVoice(option) }
                    )
                }
            }
        }
    }
}

private fun ProviderOption.getDisplayName(): String {
    return if (voiceName.equals(balancerName, ignoreCase = true)) {
        voiceName
    } else {
        "$voiceName ($balancerName)"
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun FastCircleBackButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onFocused: () -> Unit = {}
) {
    var isFocused by remember { mutableStateOf(false) }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(if (isFocused) Color.White else Color(0xFF222226))
            .border(
                width = if (isFocused) 2.5.dp else 1.5.dp,
                color = if (isFocused) Color.White else Color(0x66FFFFFF),
                shape = CircleShape
            )
            .onFocusChanged {
                isFocused = it.isFocused
                if (it.isFocused) onFocused()
            }
            .onPreviewKeyEvent { event ->
                if (event.nativeKeyEvent.action == KeyEvent.ACTION_DOWN &&
                    (event.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
                            event.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)
                ) {
                    onClick()
                    true
                } else {
                    false
                }
            }
            .clickable(indication = null, interactionSource = null, onClick = onClick)
            .focusable()
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
            contentDescription = "Назад",
            tint = if (isFocused) Color.Black else Color.White,
            modifier = Modifier.size(22.dp)
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun FastRectButton(
    text: String,
    containerColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isBold: Boolean = false,
    fontSize: Int = 13,
    onFocused: () -> Unit = {},
    onDpadDown: (() -> Unit)? = null
) {
    var isFocused by remember { mutableStateOf(false) }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .background(if (isFocused) Color.White else containerColor)
            .border(
                width = 2.dp,
                color = if (isFocused) Color.White else Color.Transparent
            )
            .onFocusChanged {
                isFocused = it.isFocused
                if (it.isFocused) onFocused()
            }
            .onPreviewKeyEvent { event ->
                if (event.nativeKeyEvent.action == KeyEvent.ACTION_DOWN &&
                    (event.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
                            event.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)
                ) {
                    onClick()
                    true
                } else if (
                    event.nativeKeyEvent.action == KeyEvent.ACTION_DOWN &&
                    event.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_DOWN &&
                    onDpadDown != null
                ) {
                    onDpadDown()
                    true
                } else {
                    false
                }
            }
            .clickable(indication = null, interactionSource = null, onClick = onClick)
            .focusable()
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Text(
            text = text,
            color = if (isFocused) Color.Black else Color.White,
            fontWeight = if (isBold || isFocused) FontWeight.Bold else FontWeight.Normal,
            fontSize = fontSize.sp,
            maxLines = 1
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun FastEpisodeCard(
    episode: Episode,
    isSelected: Boolean,
    onFocused: () -> Unit = {},
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isFocused by remember { mutableStateOf(false) }

    val bgColor = when {
        isFocused -> Color.White
        isSelected -> Color(0xFFE50914)
        else -> Color(0xFF1E1E1E)
    }
    val textColor = if (isFocused) Color.Black else Color.White
    val defaultHeader = "Серія ${episode.episodeNumber}"
    val episodeTitle = episode.title
        .takeIf { it.isNotBlank() && !it.equals(defaultHeader, ignoreCase = true) }
    val runtimeText = episode.runtime
        ?.takeIf { it > 0 }
        ?.let(::formatRuntime)

    Column(
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .width(160.dp)
            .height(68.dp)
            .background(bgColor)
            .border(
                width = 2.dp,
                color = if (isFocused) Color.White else Color.Transparent
            )
            .onFocusChanged {
                isFocused = it.isFocused
                if (it.isFocused) onFocused()
            }
            .onPreviewKeyEvent { event ->
                if (event.nativeKeyEvent.action == KeyEvent.ACTION_DOWN &&
                    (event.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
                            event.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)
                ) {
                    onClick()
                    true
                } else {
                    false
                }
            }
            .clickable(indication = null, interactionSource = null, onClick = onClick)
            .focusable()
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Text(
            text = defaultHeader,
            color = textColor,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp,
            maxLines = 1
        )
        if (!episodeTitle.isNullOrBlank()) {
            Text(
                text = episodeTitle,
                color = if (isFocused) Color.DarkGray else Color.LightGray,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (runtimeText != null) {
            Text(
                text = runtimeText,
                color = if (isFocused) Color.DarkGray else Color(0xFFAAAAAA),
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun CommentCard(
    comment: Comment,
    modifier: Modifier = Modifier
) {
    var isFocused by remember { mutableStateOf(false) }
    var isExpanded by remember { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.Top,
            modifier = Modifier
                .fillMaxWidth()
                .background(if (isFocused) Color(0xFF242429) else Color(0xFF18181C))
                .border(
                    width = if (isFocused) 2.dp else 1.dp,
                    color = if (isFocused) Color.White else Color(0xFF2A2A30)
                )
                .onFocusChanged { isFocused = it.isFocused }
                .onPreviewKeyEvent { event ->
                    if (event.nativeKeyEvent.action == KeyEvent.ACTION_DOWN &&
                        (event.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
                                event.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)
                    ) {
                        isExpanded = !isExpanded
                        true
                    } else {
                        false
                    }
                }
                .clickable(indication = null, interactionSource = null) {
                    isExpanded = !isExpanded
                }
                .focusable()
                .padding(12.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF2C2C32))
            ) {
                if (!comment.avatarUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = ImageRequest.Builder(LocalContext.current)
                            .data(comment.avatarUrl)
                            .crossfade(true)
                            .build(),
                        contentDescription = comment.author,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Text(
                        text = comment.author.firstOrNull()?.uppercase() ?: "?",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = comment.author,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (comment.date.isNotBlank()) {
                        Text(
                            text = comment.date,
                            color = Color.Gray,
                            fontSize = 11.sp,
                            maxLines = 1
                        )
                    }
                }

                Text(
                    text = comment.text,
                    color = Color(0xFFDDDDDD),
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    maxLines = if (isExpanded) Int.MAX_VALUE else 4,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }

        if (comment.replies.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .padding(start = 32.dp, top = 8.dp)
                    .border(
                        width = 1.dp,
                        color = Color(0xFF2A2A30)
                    )
                    .padding(start = 8.dp)
            ) {
                comment.replies.forEach { reply ->
                    CommentCard(comment = reply)
                }
            }
        }
    }
}
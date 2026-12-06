package com.pavlo.tvfilms.presentation.player

import android.annotation.SuppressLint
import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.pavlo.tvfilms.core.player.TrackInfo

private val QUALITIES = listOf(
    "Авто" to 1080,
    "4K (2160p)" to 2160,
    "2K (1440p)" to 1440,
    "FHD (1080p)" to 1080,
    "HD (720p)" to 720,
    "SD (480p)" to 480,
)

// Стан підменю: 0 - головні 2 рядки, 1 - вибір якості, 2 - вибір мови субтитрів
private const val SUBMENU_ROOT = 0
private const val SUBMENU_QUALITY = 1
private const val SUBMENU_SUBTITLES = 2

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun PlayerControls(
    uiState: PlayerUiState,
    onBack: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekBackward: () -> Unit,
    onSeekForward: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSkipNext: () -> Unit,
    onTimelineFocusChanged: (Boolean) -> Unit,
    onOpenMenu: (PlayerMenuType) -> Unit,
    @Suppress("UNUSED_PARAMETER") onCloseMenu: () -> Unit,
    onSelectQuality: (label: String, maxHeight: Int) -> Unit,
    onDisableSubtitles: () -> Unit,
    onSelectSubtitleTrack: (TrackInfo) -> Unit,
    modifier: Modifier = Modifier,
) {
    val backButtonFocusRequester = remember { FocusRequester() }
    val timelineFocusRequester = remember { FocusRequester() }
    val playButtonFocusRequester = remember { FocusRequester() }
    val settingsButtonFocusRequester = remember { FocusRequester() }
    val menuFirstFocusRequester = remember { FocusRequester() }

    val isMenuOpen = uiState.activeMenu != PlayerMenuType.NONE
    var subMenuState by remember(isMenuOpen) { mutableIntStateOf(SUBMENU_ROOT) }

    LaunchedEffect(uiState.isControlsVisible, isMenuOpen, subMenuState) {
        if (!uiState.isControlsVisible) return@LaunchedEffect
        withFrameNanos { }
        runCatching {
            if (isMenuOpen) {
                menuFirstFocusRequester.requestFocus()
            } else {
                playButtonFocusRequester.requestFocus()
            }
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        if (!isMenuOpen) {
            // Верхня кнопка "Назад" та назва фільму/серіалу
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(32.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FastCircleButton(
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Назад",
                    size = 46.dp,
                    modifier = Modifier
                        .focusRequester(backButtonFocusRequester)
                        .focusProperties { down = timelineFocusRequester },
                    onClick = onBack
                )

                if (uiState.title.isNotBlank()) {
                    val formattedTitle = buildString {
                        append(uiState.title)
                        if (uiState.isSeries && uiState.seasonNumber != null && uiState.episodeNumber != null) {
                            append(" (S${uiState.seasonNumber} • E${uiState.episodeNumber})")
                        }
                    }

                    Spacer(modifier = Modifier.width(16.dp))

                    Text(
                        text = formattedTitle,
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Нижня панель керування
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Color(0xB8000000))
                    .padding(horizontal = 48.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                val isTimelineFocused = uiState.isTimelineFocused
                val progressFraction = if (uiState.durationMs > 0L) {
                    (uiState.currentPositionMs.toFloat() / uiState.durationMs.toFloat()).coerceIn(0f, 1f)
                } else {
                    0f
                }

                // Смуга прогресу
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(timelineFocusRequester)
                        .focusProperties {
                            up = backButtonFocusRequester
                            down = playButtonFocusRequester
                        }
                        .onFocusChanged { onTimelineFocusChanged(it.isFocused) }
                        .onKeyEvent { event ->
                            if (event.nativeKeyEvent.action == KeyEvent.ACTION_DOWN) {
                                when (event.nativeKeyEvent.keyCode) {
                                    KeyEvent.KEYCODE_DPAD_LEFT -> {
                                        onSeekBackward()
                                        true
                                    }
                                    KeyEvent.KEYCODE_DPAD_RIGHT -> {
                                        onSeekForward()
                                        true
                                    }
                                    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                                        onTogglePlayPause()
                                        true
                                    }
                                    else -> false
                                }
                            } else false
                        }
                        .focusable()
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(if (isTimelineFocused) 8.dp else 4.dp)
                            .background(
                                if (isTimelineFocused) Color(0x73FFFFFF) else Color(0x40FFFFFF)
                            )
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(progressFraction)
                                .fillMaxHeight()
                                .background(if (isTimelineFocused) Color.White else Color(0xFFE50914))
                        )
                    }

                    if (isTimelineFocused) {
                        Text(
                            text = "◀ -15с   |   +15с ▶",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Ряд кнопок: центральна група строго по центру екрана, шестерня — справа
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FastCircleButton(
                            icon = Icons.Rounded.SkipPrevious,
                            contentDescription = "На початок / попередня серія",
                            upFocusRequester = timelineFocusRequester,
                            onClick = onSkipPrevious
                        )

                        FastCircleButton(
                            icon = Icons.Rounded.Replay,
                            contentDescription = "Назад на 15 секунд",
                            upFocusRequester = timelineFocusRequester,
                            onClick = onSeekBackward
                        )

                        Spacer(modifier = Modifier.width(4.dp))

                        FastCircleButton(
                            icon = if (uiState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (uiState.isPlaying) "Пауза" else "Відтворити",
                            size = 60.dp,
                            iconSize = 32.dp,
                            upFocusRequester = timelineFocusRequester,
                            modifier = Modifier.focusRequester(playButtonFocusRequester),
                            onClick = onTogglePlayPause
                        )

                        Spacer(modifier = Modifier.width(4.dp))

                        FastCircleButton(
                            icon = Icons.Rounded.Refresh,
                            contentDescription = "Вперед на 15 секунд",
                            upFocusRequester = timelineFocusRequester,
                            onClick = onSeekForward
                        )

                        FastCircleButton(
                            icon = Icons.Rounded.SkipNext,
                            contentDescription = "У кінець / наступна серія",
                            upFocusRequester = timelineFocusRequester,
                            modifier = Modifier.focusProperties { right = settingsButtonFocusRequester },
                            onClick = onSkipNext
                        )
                    }

                    FastCircleButton(
                        icon = Icons.Rounded.Settings,
                        contentDescription = "Налаштування",
                        upFocusRequester = timelineFocusRequester,
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .focusRequester(settingsButtonFocusRequester),
                        onClick = { onOpenMenu(PlayerMenuType.QUALITY) }
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = "${formatTime(uiState.currentPositionMs)} / ${formatTime(uiState.durationMs)}",
                    color = Color(0xD9FFFFFF),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        // Бокове меню налаштувань (оптимізоване для 1 ГБ ОЗП: без анімацій та LazyList)
        if (isMenuOpen) {
            Column(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .width(300.dp)
                    .fillMaxHeight()
                    .background(Color(0xF2101014))
                    .onPreviewKeyEvent { event ->
                        if (event.nativeKeyEvent.action == KeyEvent.ACTION_DOWN &&
                            (event.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_BACK ||
                                    event.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ESCAPE)
                        ) {
                            if (subMenuState != SUBMENU_ROOT) {
                                subMenuState = SUBMENU_ROOT
                            } else {
                                onCloseMenu()
                            }
                            true
                        } else {
                            false
                        }
                    }
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                when (subMenuState) {
                    // 1. ГОЛОВНЕ МЕНЮ: 2 РЯДКИ (Якість, Субтитри)
                    SUBMENU_ROOT -> {
                        Text(
                            text = "Налаштування",
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            fontSize = 16.sp,
                            modifier = Modifier.padding(bottom = 6.dp)
                        )

                        val activeSubName = if (!uiState.areSubtitlesEnabled) {
                            "Вимк."
                        } else {
                            uiState.subtitleTracks.firstOrNull { it.isSelected }?.name ?: "Увімк."
                        }

                        // Рядок 1: Якість (завжди отримує фокус при вході в корінь меню)
                        FastSettingRow(
                            title = "Якість",
                            value = uiState.currentQualityLabel,
                            modifier = Modifier.focusRequester(menuFirstFocusRequester),
                            onClick = { subMenuState = SUBMENU_QUALITY }
                        )

                        // Рядок 2: Субтитри
                        FastSettingRow(
                            title = "Субтитри",
                            value = if (uiState.hasSubtitles) activeSubName else "Немає",
                            enabled = uiState.hasSubtitles,
                            onClick = { subMenuState = SUBMENU_SUBTITLES }
                        )
                    }

                    // 2. ПІДМЕНЮ: ВИБІР ЯКОСТІ
                    SUBMENU_QUALITY -> {
                        Text(
                            text = "Якість відео",
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            fontSize = 16.sp,
                            modifier = Modifier.padding(bottom = 6.dp)
                        )

                        FastMenuItem(
                            label = "◀ Назад",
                            isSelected = false,
                            onClick = { subMenuState = SUBMENU_ROOT }
                        )

                        val selectedIndex = QUALITIES
                            .indexOfFirst { it.first == uiState.currentQualityLabel }
                            .coerceAtLeast(0)

                        QUALITIES.forEachIndexed { index, (label, maxHeight) ->
                            val isSelected = uiState.currentQualityLabel == label
                            FastMenuItem(
                                label = label,
                                isSelected = isSelected,
                                modifier = if (index == selectedIndex) {
                                    Modifier.focusRequester(menuFirstFocusRequester)
                                } else {
                                    Modifier
                                },
                                onClick = {
                                    subMenuState = SUBMENU_ROOT
                                    onSelectQuality(label, maxHeight)
                                }
                            )
                        }
                    }

                    // 3. ПІДМЕНЮ: ВИБІР МОВИ СУБТИТРІВ
                    SUBMENU_SUBTITLES -> {
                        Text(
                            text = "Мова субтитрів",
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            fontSize = 16.sp,
                            modifier = Modifier.padding(bottom = 6.dp)
                        )

                        FastMenuItem(
                            label = "◀ Назад",
                            isSelected = false,
                            onClick = { subMenuState = SUBMENU_ROOT }
                        )

                        // Гарантуємо, що focusRequester повіситься рівно на ОДИН елемент
                        val selectedTrackIndex = if (uiState.areSubtitlesEnabled) {
                            uiState.subtitleTracks.indexOfFirst { it.isSelected }
                        } else {
                            -1
                        }
                        val focusOnOff = !uiState.areSubtitlesEnabled || selectedTrackIndex == -1

                        // Пункт вимкнення субтитрів
                        FastMenuItem(
                            label = "Вимкнено",
                            isSelected = !uiState.areSubtitlesEnabled,
                            modifier = if (focusOnOff) {
                                Modifier.focusRequester(menuFirstFocusRequester)
                            } else {
                                Modifier
                            },
                            onClick = {
                                subMenuState = SUBMENU_ROOT
                                onDisableSubtitles()
                            }
                        )

                        // Список доступних доріжок субтитрів
                        uiState.subtitleTracks.forEachIndexed { index, track ->
                            val isTrackSelected = uiState.areSubtitlesEnabled && index == selectedTrackIndex
                            FastMenuItem(
                                label = track.name,
                                isSelected = isTrackSelected,
                                modifier = if (isTrackSelected) {
                                    Modifier.focusRequester(menuFirstFocusRequester)
                                } else {
                                    Modifier
                                },
                                onClick = {
                                    subMenuState = SUBMENU_ROOT
                                    onSelectSubtitleTrack(track)
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun FastSettingRow(
    title: String,
    value: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    var isFocused by remember { mutableStateOf(false) }

    val bgColor = when {
        !enabled -> Color(0xFF18181C)
        isFocused -> Color.White
        else -> Color(0xFF222226)
    }
    val titleColor = when {
        !enabled -> Color(0xFF666666)
        isFocused -> Color.Black
        else -> Color.White
    }
    val valueColor = when {
        !enabled -> Color(0xFF555555)
        isFocused -> Color(0xFF333333)
        else -> Color(0xFFAAAAAA)
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .background(bgColor)
            .then(if (isFocused) Modifier.border(2.dp, Color.White) else Modifier)
            .onFocusChanged { isFocused = it.isFocused }
            .onKeyEvent { event ->
                if (enabled && event.nativeKeyEvent.action == KeyEvent.ACTION_DOWN &&
                    (event.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
                            event.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)
                ) {
                    onClick()
                    true
                } else {
                    false
                }
            }
            .clickable(enabled = enabled, indication = null, interactionSource = null, onClick = onClick)
            .focusable(enabled = enabled)
            .padding(horizontal = 14.dp)
    ) {
        Text(
            text = title,
            color = titleColor,
            fontSize = 14.sp,
            fontWeight = if (isFocused) FontWeight.Bold else FontWeight.Medium
        )
        Text(
            text = "$value ›",
            color = valueColor,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 8.dp)
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun FastCircleButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    upFocusRequester: FocusRequester? = null,
    text: String? = null,
    icon: ImageVector? = null,
    contentDescription: String? = null,
    fontSize: TextUnit = 13.sp,
    size: androidx.compose.ui.unit.Dp = 48.dp,
    iconSize: androidx.compose.ui.unit.Dp = 22.dp,
    enabled: Boolean = true,
) {
    var isFocused by remember { mutableStateOf(value = false) }

    val bgColor = when {
        !enabled -> Color.Transparent
        isFocused -> Color.White
        else -> Color(0x73000000)
    }
    val contentColor = when {
        !enabled -> Color(0x59888888)
        isFocused -> Color.Black
        else -> Color.White
    }
    val borderColor = when {
        !enabled -> Color(0x33888888)
        isFocused -> Color.White
        else -> Color(0x80FFFFFF)
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(bgColor)
            .border(if (isFocused) 2.5.dp else 1.5.dp, borderColor, CircleShape)
            .then(
                if (upFocusRequester != null) {
                    Modifier.focusProperties { up = upFocusRequester }
                } else {
                    Modifier
                }
            )
            .onFocusChanged { isFocused = it.isFocused }
            .onKeyEvent { event ->
                val isDown = event.nativeKeyEvent.action == KeyEvent.ACTION_DOWN
                val isEnter = event.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
                        event.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER
                if (enabled && isDown && isEnter) {
                    onClick()
                    true
                } else {
                    false
                }
            }
            .clickable(enabled = enabled, indication = null, interactionSource = null, onClick = onClick)
            .focusable(enabled = enabled),
    ) {
        when {
            icon != null -> {
                Icon(
                    imageVector = icon,
                    contentDescription = contentDescription,
                    tint = contentColor,
                    modifier = Modifier.size(iconSize),
                )
            }
            text != null -> {
                Text(
                    text = text,
                    color = contentColor,
                    fontSize = fontSize,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun FastMenuItem(
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var isFocused by remember { mutableStateOf(value = false) }

    val bgColor = when {
        isFocused -> Color.White
        isSelected -> Color(0xFFE50914)
        else -> Color(0xFF222226)
    }
    val textColor = if (isFocused) Color.Black else Color.White

    Box(
        contentAlignment = Alignment.CenterStart,
        modifier = modifier
            .fillMaxWidth()
            .height(44.dp)
            .background(bgColor)
            .then(
                if (isFocused) Modifier.border(2.dp, Color.White) else Modifier
            )
            .onFocusChanged { isFocused = it.isFocused }
            .onKeyEvent { event ->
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
            .padding(horizontal = 14.dp)
    ) {
        Text(
            text = label,
            color = textColor,
            fontSize = 14.sp,
            fontWeight = if (isSelected || isFocused) FontWeight.Bold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@SuppressLint("DefaultLocale")
private fun formatTime(millis: Long): String {
    val totalSeconds = (millis / 1000L).coerceAtLeast(0L)
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        String.format("%02d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format("%02d:%02d", minutes, seconds)
    }
}
package com.pavlo.tvfilms.presentation.player

import android.view.KeyEvent
import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import androidx.compose.foundation.layout.size
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text

@kotlin.OptIn(ExperimentalTvMaterial3Api::class)
@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    viewModel: PlayerViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsState()
    val rootFocusRequester = remember { FocusRequester() }
    val lifecycleOwner = LocalLifecycleOwner.current
    val isMenuOpen = uiState.activeMenu != PlayerMenuType.NONE
    var consumeNextKeyUp by remember { mutableStateOf(false) }
    var isExiting by remember { mutableStateOf(false) }

    val handleBack: () -> Unit = {
        viewModel.releasePlayer()
        onBack() // сюди прийде { activePlayer = null } із MainActivity
    }

    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                viewModel.releasePlayer()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    DisposableEffect(viewModel) {
        onDispose {
            viewModel.releasePlayer()
        }
    }

    LaunchedEffect(Unit) {
        runCatching { rootFocusRequester.requestFocus() }
    }

    LaunchedEffect(uiState.isControlsVisible) {
        if (!uiState.isControlsVisible) {
            runCatching { rootFocusRequester.requestFocus() }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(rootFocusRequester)
            .focusable()
            .onPreviewKeyEvent { keyEvent ->
                val action = keyEvent.nativeKeyEvent.action
                val keyCode = keyEvent.nativeKeyEvent.keyCode

                // Перехоплення BACK / ESCAPE з пульта за 1 натискання

                if (action == KeyEvent.ACTION_UP) {
                    if (consumeNextKeyUp) {
                        consumeNextKeyUp = false
                        return@onPreviewKeyEvent true
                    }
                    if (uiState.isControlsVisible) {
                        viewModel.showControls()
                    }
                    return@onPreviewKeyEvent false
                }

                if (action != KeyEvent.ACTION_DOWN) {
                    return@onPreviewKeyEvent false
                }

                if (isMenuOpen) {
                    return@onPreviewKeyEvent false
                }

                when (keyCode) {
                    KeyEvent.KEYCODE_MEDIA_REWIND -> {
                        viewModel.seekBy(-15_000L)
                        return@onPreviewKeyEvent true
                    }
                    KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                        viewModel.seekBy(15_000L)
                        return@onPreviewKeyEvent true
                    }
                    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                        viewModel.togglePlayPause()
                        return@onPreviewKeyEvent true
                    }
                }

                if (!uiState.isControlsVisible) {
                    return@onPreviewKeyEvent when (keyCode) {
                        KeyEvent.KEYCODE_DPAD_UP,
                        KeyEvent.KEYCODE_DPAD_DOWN,
                        KeyEvent.KEYCODE_DPAD_LEFT,
                        KeyEvent.KEYCODE_DPAD_RIGHT,
                        KeyEvent.KEYCODE_DPAD_CENTER,
                        KeyEvent.KEYCODE_ENTER -> {
                            consumeNextKeyUp = true
                            viewModel.showControls()
                            true
                        }
                        else -> false
                    }
                }

                viewModel.showControls()
                false
            }
    ) {
        AndroidView(
            factory = { context ->
                PlayerView(context).apply {
                    player = viewModel.exoPlayer
                    useController = false
                    keepScreenOn = true
                    isFocusable = false
                    isFocusableInTouchMode = false
                    descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                }
            },
            update = { playerView ->
                if (playerView.player !== viewModel.exoPlayer) {
                    playerView.player = viewModel.exoPlayer
                }
                if (uiState.activeSource != null && !uiState.isLoading) {
                    playerView.requestLayout()
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .focusProperties { canFocus = false }
        )

        // Кружок завантаження при старті або буферизації відео (без зайвих бібліотек, оптимально для 1 ГБ ОЗП)
        if (uiState.isLoading && uiState.errorMessage == null) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.Center)
                    .background(Color(0x99000000), androidx.compose.foundation.shape.CircleShape)
                    .padding(14.dp)
            ) {
                AndroidView(
                    factory = { ctx ->
                        android.widget.ProgressBar(ctx).apply {
                            isIndeterminate = true
                            indeterminateTintList = android.content.res.ColorStateList.valueOf(android.graphics.Color.WHITE)
                        }
                    },
                    modifier = Modifier.size(42.dp)
                )
            }
        }

        if (uiState.errorMessage != null && uiState.activeSource == null) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .background(Color(0xCC000000))
                    .padding(20.dp)
            ) {
                Text(
                    text = uiState.errorMessage ?: "Помилка відтворення",
                    color = Color(0xFFFF5252),
                    fontSize = 14.sp
                )
            }
        }

        if (uiState.isControlsVisible) {
            PlayerControls(
                uiState = uiState,
                onBack = handleBack,
                onTogglePlayPause = { viewModel.togglePlayPause() },
                onSeekBackward = { viewModel.seekBy(-15_000L) },
                onSeekForward = { viewModel.seekBy(15_000L) },
                onSkipPrevious = { viewModel.skipPrevious() },
                onSkipNext = { viewModel.skipNext() },
                onTimelineFocusChanged = { viewModel.setTimelineFocused(it) },
                onOpenMenu = { menu -> viewModel.openMenu(menu) },
                onCloseMenu = { viewModel.closeMenu() },
                onSelectQuality = { label, maxHeight -> viewModel.selectQuality(label, maxHeight) },
                onDisableSubtitles = { viewModel.disableSubtitles() },
                onSelectSubtitleTrack = { track -> viewModel.selectSubtitleTrack(track) }
            )
        }
    }
}
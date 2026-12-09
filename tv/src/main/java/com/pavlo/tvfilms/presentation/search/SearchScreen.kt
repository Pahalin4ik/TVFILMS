package com.pavlo.tvfilms.presentation.search

import android.graphics.Color as AndroidColor
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.TypedValue
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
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
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.getSystemService
import androidx.tv.foundation.lazy.grid.TvGridCells
import androidx.tv.foundation.lazy.grid.TvLazyVerticalGrid
import androidx.tv.foundation.lazy.grid.itemsIndexed
import androidx.tv.foundation.lazy.grid.rememberTvLazyGridState
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.pavlo.tvfilms.domain.model.MediaItem
import com.pavlo.tvfilms.presentation.components.MediaCard
import kotlinx.coroutines.yield

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun SearchScreen(
    viewModel: SearchViewModel,
    onMediaClick: (MediaItem) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsState()
    val backButtonFocusRequester = remember { FocusRequester() }
    val searchInputFocusRequester = remember { FocusRequester() }
    val targetResultFocusRequester = remember { FocusRequester() }
    val gridState = rememberTvLazyGridState()
    var isInputFocused by remember { mutableStateOf(value = false) }

    val targetIndex = remember(uiState.results, viewModel.lastSelectedMediaId) {
        val savedId = viewModel.lastSelectedMediaId
        if (savedId != null) {
            uiState.results.indexOfFirst { it.id == savedId }.takeIf { it >= 0 } ?: 0
        } else {
            0
        }
    }

    // Фокусуємо інпут ТІЛЬКИ якщо пошук порожній (перший вхід).
    // Якщо повернулися назад і вже є результати — прокручуємо до збереженої картки й ставимо на неї фокус.
    LaunchedEffect(Unit) {
        if (uiState.query.isEmpty() && uiState.results.isEmpty()) {
            yield()
            runCatching { searchInputFocusRequester.requestFocus() }
        } else if (uiState.results.isNotEmpty()) {
            gridState.scrollToItem(targetIndex)
            withFrameNanos { }
            runCatching { targetResultFocusRequester.requestFocus() }
        }
    }

    LaunchedEffect(
        gridState.layoutInfo.visibleItemsInfo,
        gridState.layoutInfo.totalItemsCount,
        uiState.isLoadingMore
    ) {
        val lastVisibleIndex = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index
            ?: return@LaunchedEffect
        val totalItems = gridState.layoutInfo.totalItemsCount
        if (totalItems > 0 && lastVisibleIndex >= totalItems - 4) {
            viewModel.loadNextPage()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF0E0E10))
            .padding(horizontal = 32.dp, vertical = 20.dp)
    ) {
        // Рядок пошуку
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FastBackButton(
                onClick = onBack,
                modifier = Modifier
                    .focusRequester(backButtonFocusRequester)
                    .focusProperties {
                        right = searchInputFocusRequester
                    }
            )

            Spacer(modifier = Modifier.width(16.dp))

            Box(
                modifier = Modifier
                    .weight(1f)
                    .background(Color(0xFF1E1E24))
                    .border(
                        width = if (isInputFocused) 2.dp else 1.dp,
                        color = if (isInputFocused) Color.White else Color(0xFF2E2E36)
                    )
                    .padding(horizontal = 14.dp, vertical = 6.dp)
                    .focusRequester(searchInputFocusRequester)
                    .focusProperties {
                        left = backButtonFocusRequester
                    }
                    .onFocusChanged { isInputFocused = it.isFocused }
            ) {
                AndroidView(
                    factory = { context ->
                        EditText(context).apply {
                            setText(uiState.query)
                            setSelection(text.length)
                            hint = "Введіть назву фільму або серіалу..."
                            setHintTextColor(AndroidColor.GRAY)
                            setTextColor(AndroidColor.WHITE)
                            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                            background = null
                            isSingleLine = true
                            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                            imeOptions = EditorInfo.IME_ACTION_SEARCH or EditorInfo.IME_FLAG_NO_EXTRACT_UI

                            setOnFocusChangeListener { v, hasFocus ->
                                isInputFocused = hasFocus
                                // Піднімаємо клавіатуру при фокусі тільки якщо поле ще порожнє
                                if (hasFocus && (v as EditText).text.isEmpty()) {
                                    v.post {
                                        val imm = context.getSystemService<InputMethodManager>()
                                        imm?.showSoftInput(v, InputMethodManager.SHOW_IMPLICIT)
                                    }
                                }
                            }

                            setOnKeyListener { v, keyCode, event ->
                                if (event.action == KeyEvent.ACTION_DOWN) {
                                    when (keyCode) {
                                        KeyEvent.KEYCODE_DPAD_CENTER,
                                        KeyEvent.KEYCODE_ENTER,
                                            -> {
                                            val imm = context.getSystemService<InputMethodManager>()
                                            imm?.showSoftInput(v, InputMethodManager.SHOW_IMPLICIT)
                                            true
                                        }
                                        KeyEvent.KEYCODE_DPAD_LEFT -> {
                                            if ((v as EditText).selectionStart == 0) {
                                                runCatching { backButtonFocusRequester.requestFocus() }
                                                true
                                            } else {
                                                false
                                            }
                                        }
                                        else -> false
                                    }
                                } else {
                                    false
                                }
                            }

                            setOnEditorActionListener { v, actionId, event ->
                                val isSearchOrDone = actionId == EditorInfo.IME_ACTION_SEARCH ||
                                        actionId == EditorInfo.IME_ACTION_DONE
                                val isEnterDown = event != null &&
                                        event.keyCode == KeyEvent.KEYCODE_ENTER &&
                                        event.action == KeyEvent.ACTION_DOWN
                                if (isSearchOrDone || isEnterDown) {
                                    val imm = context.getSystemService<InputMethodManager>()
                                    imm?.hideSoftInputFromWindow(v.windowToken, 0)
                                    viewModel.onSearchSubmit()
                                    true
                                } else {
                                    false
                                }
                            }

                            addTextChangedListener(object : TextWatcher {
                                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                                    viewModel.onQueryChange(s?.toString() ?: "")
                                }
                                override fun afterTextChanged(s: Editable?) {}
                            })
                        }
                    },
                    update = { editText ->
                        if (editText.text.toString() != uiState.query) {
                            editText.setText(uiState.query)
                            editText.setSelection(editText.text.length)
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Стан завантаження / результати
        if (uiState.isLoading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = "Шукаємо...",
                    color = Color.LightGray,
                    style = MaterialTheme.typography.titleMedium,
                )
            }
        } else if (uiState.results.isEmpty() && uiState.query.isNotBlank()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = "За запитом «${uiState.query.trim()}» нічого не знайдено",
                    color = Color.Gray,
                    fontSize = 14.sp,
                )
            }
        } else {
            TvLazyVerticalGrid(
                state = gridState,
                columns = TvGridCells.Adaptive(130.dp),
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                itemsIndexed(uiState.results, key = { _, item -> item.id }) { index, item ->
                    MediaCard(
                        item = item,
                        onClick = {
                            viewModel.saveSelectedMediaId(item.id)
                            onMediaClick(item)
                        },
                        modifier = if (index == targetIndex) {
                            Modifier.focusRequester(targetResultFocusRequester)
                        } else {
                            Modifier
                        },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun FastBackButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var isFocused by remember { mutableStateOf(value = false) }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(44.dp)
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
            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
            contentDescription = "Назад",
            tint = if (isFocused) Color.Black else Color.White,
            modifier = Modifier.size(22.dp),
        )
    }
}
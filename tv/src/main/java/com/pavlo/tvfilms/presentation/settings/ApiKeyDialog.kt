package com.pavlo.tvfilms.presentation.settings

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import kotlinx.coroutines.yield

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun ApiKeyDialog(
    currentKey: String?,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var keyText by remember { mutableStateOf(currentKey ?: "") }
    var isInputFocused by remember { mutableStateOf(value = false) }

    val inputFocusRequester = remember { FocusRequester() }
    val cancelFocusRequester = remember { FocusRequester() }
    val saveFocusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current

    // Одразу ставимо фокус на інпут при відкритті
    LaunchedEffect(Unit) {
        yield()
        runCatching { inputFocusRequester.requestFocus() }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .width(520.dp)
                .background(Color(0xFF16161A))
                .border(1.dp, Color(0xFF2C2C34))
                .padding(24.dp)
                .focusGroup()
        ) {
            Text(
                text = "Налаштування API-ключа UAFilms",
                fontWeight = FontWeight.Bold,
                color = Color.White,
                fontSize = 18.sp
            )

            Text(
                text = "Введіть ваш ключ формату uaf_live_... з сайту films.aartzz.pp.ua для доступу без капчі та обмежень.",
                color = Color.LightGray,
                fontSize = 12.sp,
                modifier = Modifier.padding(top = 8.dp, bottom = 16.dp)
            )

            // Поле введення
            BasicTextField(
                value = keyText,
                onValueChange = { keyText = it },
                textStyle = TextStyle(color = Color.White, fontSize = 14.sp),
                cursorBrush = SolidColor(Color.White),
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(
                    onDone = {
                        keyboardController?.hide()
                        saveFocusRequester.requestFocus()
                    }
                ),
                decorationBox = { innerTextField ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (keyText.isEmpty()) {
                            Text(
                                text = "uaf_live_...",
                                color = Color.Gray,
                                fontSize = 14.sp
                            )
                        }
                        innerTextField()
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF222228))
                    .border(
                        width = if (isInputFocused) 2.dp else 1.dp,
                        color = if (isInputFocused) Color.White else Color(0xFF3A3A44)
                    )
                    .padding(12.dp)
                    .focusRequester(inputFocusRequester)
                    .focusProperties {
                        up = inputFocusRequester
                        down = saveFocusRequester
                        left = inputFocusRequester
                        right = inputFocusRequester
                    }
                    .onFocusChanged { isInputFocused = it.isFocused }
                    .onPreviewKeyEvent { event ->
                        if (event.nativeKeyEvent.action == KeyEvent.ACTION_DOWN) {
                            when (event.nativeKeyEvent.keyCode) {
                                KeyEvent.KEYCODE_DPAD_CENTER,
                                KeyEvent.KEYCODE_ENTER -> {
                                    keyboardController?.show()
                                    true
                                }
                                KeyEvent.KEYCODE_DPAD_DOWN -> {
                                    saveFocusRequester.requestFocus()
                                    true
                                }
                                else -> false
                            }
                        } else false
                    }
            )

            Spacer(modifier = Modifier.height(20.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                FastDialogButton(
                    text = "Скасувати",
                    containerColor = Color(0xFF333338),
                    contentColor = Color.White,
                    modifier = Modifier
                        .focusRequester(cancelFocusRequester)
                        .focusProperties {
                            up = inputFocusRequester
                            down = cancelFocusRequester
                            left = cancelFocusRequester
                            right = saveFocusRequester
                        },
                    onClick = onDismiss
                )

                Spacer(modifier = Modifier.width(12.dp))

                FastDialogButton(
                    text = "Зберегти ключ",
                    containerColor = Color(0xFFE50914),
                    contentColor = Color.White,
                    isBold = true,
                    modifier = Modifier
                        .focusRequester(saveFocusRequester)
                        .focusProperties {
                            up = inputFocusRequester
                            down = saveFocusRequester
                            left = cancelFocusRequester
                            right = saveFocusRequester
                        },
                    onClick = {
                        onSave(keyText)
                        onDismiss()
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun FastDialogButton(
    text: String,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isBold: Boolean = false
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
            .onFocusChanged { isFocused = it.isFocused }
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
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Text(
            text = text,
            color = if (isFocused) Color.Black else contentColor,
            fontWeight = if (isBold || isFocused) FontWeight.Bold else FontWeight.Normal,
            fontSize = 12.sp
        )
    }
}
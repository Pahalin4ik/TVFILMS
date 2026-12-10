package com.pavlo.tvfilms.presentation.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.pavlo.tvfilms.core.config.ApiBaseUrl
import com.pavlo.tvfilms.core.storage.AppPreferences
import java.io.IOException
import kotlinx.coroutines.launch

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun SettingsScreen(
    appPreferences: AppPreferences,
    onSaveApiBaseUrl: suspend (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val adultEnabled by appPreferences.adultContentEnabledFlow.collectAsState(initial = false)
    val savedApiBaseUrl by appPreferences.apiBaseUrlFlow.collectAsState(initial = "")
    val scope = rememberCoroutineScope()
    var apiBaseUrl by remember { mutableStateOf("") }
    var apiBaseUrlFocused by remember { mutableStateOf(false) }
    var apiBaseUrlError by remember { mutableStateOf<String?>(null) }
    var apiBaseUrlSaved by remember { mutableStateOf(false) }

    LaunchedEffect(savedApiBaseUrl) {
        apiBaseUrl = savedApiBaseUrl
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF0E0E10))
            .padding(horizontal = 48.dp, vertical = 32.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Text(
            text = "Налаштування",
            style = MaterialTheme.typography.headlineSmall.copy(
                color = Color.White,
                fontWeight = FontWeight.Bold
            )
        )

        SettingsToggleRow(
            title = "18+",
            subtitle = "Показувати контент для дорослих",
            enabled = adultEnabled,
            onToggle = { scope.launch { appPreferences.setAdultContentEnabled(!adultEnabled) } }
        )

        Text(
            text = "Адреса API-сервера",
            style = MaterialTheme.typography.titleMedium.copy(color = Color.White)
        )
        Text(
            text = "Введіть HTTPS-адресу власного сервера, наприклад https://server.example/api/",
            color = Color(0xFFBBBBBB),
            fontSize = 13.sp
        )
        BasicTextField(
            value = apiBaseUrl,
            onValueChange = {
                apiBaseUrl = it
                apiBaseUrlError = null
                apiBaseUrlSaved = false
            },
            singleLine = true,
            textStyle = TextStyle(color = Color.White, fontSize = 16.sp),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Uri,
                imeAction = ImeAction.Done
            ),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFF1A1A1E))
                .border(
                    if (apiBaseUrlFocused) 2.dp else 1.dp,
                    if (apiBaseUrlFocused) Color.White else Color(0xFF55555D),
                    RoundedCornerShape(8.dp)
                )
                .onFocusChanged { apiBaseUrlFocused = it.isFocused }
                .padding(horizontal = 18.dp, vertical = 14.dp)
        )
        apiBaseUrlError?.let { message ->
            Text(text = message, color = Color(0xFFFF7777), fontSize = 13.sp)
        }
        if (apiBaseUrlSaved) {
            Text(text = "Адресу збережено", color = Color(0xFF75D98B), fontSize = 13.sp)
        }
        SettingsActionRow(
            title = "Зберегти адресу сервера",
            onClick = {
                val normalizedUrl = ApiBaseUrl.normalize(apiBaseUrl)
                if (normalizedUrl == null) {
                    apiBaseUrlError =
                        "Введіть коректну HTTPS-адресу без параметрів, наприклад https://server.example/api/"
                    apiBaseUrlSaved = false
                } else {
                    scope.launch {
                        try {
                            onSaveApiBaseUrl(normalizedUrl)
                            apiBaseUrl = normalizedUrl
                            apiBaseUrlSaved = true
                            apiBaseUrlError = null
                        } catch (error: IOException) {
                            apiBaseUrlError =
                                "Не вдалося зберегти адресу: ${error.message ?: "помилка сховища"}"
                        }
                    }
                }
            }
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SettingsActionRow(
    title: String,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(if (focused) Color(0xFF303036) else Color(0xFF1A1A1E))
            .border(if (focused) 2.dp else 0.dp, if (focused) Color.White else Color.Transparent)
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .clickable(indication = null, interactionSource = null, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    enabled: Boolean,
    onToggle: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(if (focused) Color(0xFF303036) else Color(0xFF1A1A1E))
            .border(if (focused) 2.dp else 0.dp, if (focused) Color.White else Color.Transparent)
            .padding(horizontal = 18.dp, vertical = 14.dp)
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .clickable(indication = null, interactionSource = null, onClick = onToggle),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column {
            Text(text = title, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text(text = subtitle, color = Color(0xFFBBBBBB), fontSize = 13.sp)
        }
        Text(
            text = if (enabled) "УВІМКНЕНО" else "ВИМКНЕНО",
            color = if (enabled) Color(0xFF75D98B) else Color(0xFFAAAAAA),
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

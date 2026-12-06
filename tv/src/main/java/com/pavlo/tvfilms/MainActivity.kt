package com.pavlo.tvfilms

import android.os.Bundle
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface
import com.pavlo.tvfilms.presentation.details.DetailsScreen
import com.pavlo.tvfilms.presentation.details.DetailsViewModel
import com.pavlo.tvfilms.presentation.home.HomeScreen
import com.pavlo.tvfilms.presentation.home.HomeViewModel
import com.pavlo.tvfilms.presentation.navigation.Screen
import com.pavlo.tvfilms.presentation.player.PlayerScreen
import com.pavlo.tvfilms.presentation.player.PlayerViewModel
import com.pavlo.tvfilms.presentation.search.SearchScreen
import com.pavlo.tvfilms.presentation.search.SearchViewModel
import com.pavlo.tvfilms.ui.theme.TVFILMSTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val homeViewModel: HomeViewModel by viewModels {
        val app = application as UaFilmsApplication
        HomeViewModel.provideFactory(
            catalogRepository = app.container.catalogRepository,
            appPreferences = app.container.appPreferences
        )
    }

    @OptIn(ExperimentalTvMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as UaFilmsApplication

        setContent {
            TVFILMSTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    shape = RectangleShape,
                ) {
                    val scope = rememberCoroutineScope()
                    val apiKey by app.container.appPreferences.apiKeyFlow.collectAsState(initial = null)

                    // Стек екранів каталогу: Home -> Search -> Details
                    val backStack = remember { mutableStateListOf<Screen>(Screen.Home) }
                    var lastSelectedMediaType by remember { mutableStateOf<String?>(null) }

                    // Окремий стан для плеєра поверх усього інтерфейсу
                    var activePlayer by remember { mutableStateOf<Screen.Player?>(null) }
                    var currentPlayerViewModel by remember { mutableStateOf<PlayerViewModel?>(null) }
                    // Таймер для блокування подвійного натискання/спрацьовування Back за один клік
                    var lastBackTimeMs by remember { mutableLongStateOf(0L) }

                    val currentScreen = backStack.lastOrNull() ?: Screen.Home

                    val navigateTo: (Screen) -> Unit = { next ->
                        if (next is Screen.Player) {
                            activePlayer = next
                        } else if (backStack.lastOrNull() != next) {
                            backStack.add(next)
                        }
                    }

                    val navigateBack: () -> Unit = {
                        val now = SystemClock.elapsedRealtime()
                        if (now - lastBackTimeMs > 300L) {
                            lastBackTimeMs = now
                            val playerVm = currentPlayerViewModel
                            if (activePlayer != null) {
                                if (playerVm != null && playerVm.uiState.value.activeMenu != com.pavlo.tvfilms.presentation.player.PlayerMenuType.NONE) {
                                    playerVm.closeMenu()
                                } else {
                                    activePlayer = null
                                }
                            } else if (backStack.size > 1) {
                                backStack.removeAt(backStack.lastIndex)
                            }
                        }
                    }

                    // Єдиний BackHandler: закриває плеєр або повертає по стеку каталогу
                    BackHandler(enabled = activePlayer != null || backStack.size > 1) {
                        navigateBack()
                    }

                    val playerScreenData = activePlayer
                    if (playerScreenData != null) {
                        val playerViewModel: PlayerViewModel = viewModel(
                            key = "${playerScreenData.movieId}_${playerScreenData.season}_${playerScreenData.episode}_${playerScreenData.initialSource?.url}_${playerScreenData.initialAudioTrackName}_${playerScreenData.initialPositionMs}",
                            factory = PlayerViewModel.provideFactory(
                                playerManager = app.container.createPlayerManager(),
                                sseClient = app.container.sseClient,
                                appPreferences = app.container.appPreferences,
                                movieId = playerScreenData.movieId,
                                title = playerScreenData.title,
                                posterUrl = playerScreenData.posterUrl,
                                isSeries = playerScreenData.isSeries,
                                originalSeason = playerScreenData.originalSeason,
                                originalEpisode = playerScreenData.originalEpisode,
                                season = playerScreenData.season,
                                episode = playerScreenData.episode,
                                lastSeason = playerScreenData.lastSeason,
                                lastEpisode = playerScreenData.lastEpisode,
                                initialSource = playerScreenData.initialSource,
                                initialAudioTrackName = playerScreenData.initialAudioTrackName,
                                initialPositionMs = playerScreenData.initialPositionMs,
                            ),
                        )
                        currentPlayerViewModel = playerViewModel
                        PlayerScreen(
                            viewModel = playerViewModel,
                            onBack = navigateBack,
                        )
                    } else {
                        when (currentScreen) {
                            is Screen.Home -> {
                                HomeScreen(
                                    viewModel = homeViewModel,
                                    onMediaClick = { item ->
                                        lastSelectedMediaType = if (item.isSeries) "tv" else "movie"
                                        navigateTo(Screen.Details(item.id))
                                    },
                                    onContinueWatchingClick = { savedItem ->
                                        lastSelectedMediaType = if (savedItem.isSeries) "tv" else "movie"
                                        navigateTo(Screen.Details(savedItem.movieId))
                                    },
                                    onSearchClick = {
                                        navigateTo(Screen.Search)
                                    },
                                    currentApiKey = apiKey,
                                    onSaveApiKey = { newKey ->
                                        scope.launch {
                                            app.container.appPreferences.saveApiKey(newKey)
                                            Toast.makeText(this@MainActivity, "Ключ збережено", Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                )
                            }

                            is Screen.Search -> {
                                val searchViewModel: SearchViewModel = viewModel(
                                    factory = SearchViewModel.provideFactory(app.container.catalogRepository),
                                )

                                SearchScreen(
                                    viewModel = searchViewModel,
                                    onMediaClick = { item ->
                                        lastSelectedMediaType = if (item.isSeries) "tv" else "movie"
                                        navigateTo(Screen.Details(item.id))
                                    },
                                    onBack = navigateBack,
                                )
                            }

                            is Screen.Details -> {
                                val detailsViewModel: DetailsViewModel = viewModel(
                                    key = currentScreen.movieId,
                                    factory = DetailsViewModel.provideFactory(
                                        catalogRepository = app.container.catalogRepository,
                                        sseClient = app.container.sseClient,
                                        appPreferences = app.container.appPreferences,
                                        mediaId = currentScreen.movieId,
                                        mediaType = lastSelectedMediaType,
                                    ),
                                )

                                DetailsScreen(
                                    viewModel = detailsViewModel,
                                    onPlayClick = { playerScreen ->
                                        activePlayer = playerScreen
                                    },
                                    onBackClick = navigateBack,
                                )
                            }

                            is Screen.Player -> {
                                // Обробляється через activePlayer вище
                            }
                        }
                    }
                }
            }
        }
    }
}
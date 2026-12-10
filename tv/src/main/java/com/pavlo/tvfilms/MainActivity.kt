package com.pavlo.tvfilms

import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.pavlo.tvfilms.presentation.settings.SettingsScreen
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
                val apiBaseUrl by app.container.appPreferences.apiBaseUrlFlow.collectAsState(initial = "")
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    shape = RectangleShape,
                ) {
                    // Стек екранів каталогу: Home -> Search -> Details
                    val backStack = remember { mutableStateListOf<Screen>(Screen.Home) }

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
                                val returningFrom = backStack.lastOrNull()
                                backStack.removeAt(backStack.lastIndex)
                                if (returningFrom is Screen.Details) {
                                    homeViewModel.loadHomeData()
                                }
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
                                    isApiServerConfigured = apiBaseUrl.isNotBlank(),
                                    onMediaClick = { item ->
                                        navigateTo(
                                            Screen.Details(
                                                movieId = item.id,
                                                mediaType = item.mediaType ?: if (item.isSeries) "tv" else "movie"
                                            )
                                        )
                                    },
                                    onContinueWatchingClick = { savedItem ->
                                        navigateTo(
                                            Screen.Details(
                                                movieId = savedItem.movieId,
                                                mediaType = if (savedItem.isSeries) "tv" else "movie"
                                            )
                                        )
                                    },
                                    onSearchClick = {
                                        navigateTo(Screen.Search)
                                    },
                                    onSettingsClick = {
                                        navigateTo(Screen.Settings)
                                    },
                                )
                            }

                            is Screen.Settings -> {
                                SettingsScreen(
                                    appPreferences = app.container.appPreferences,
                                    onSaveApiBaseUrl = { baseUrl ->
                                        app.container.setApiBaseUrl(baseUrl)
                                        homeViewModel.onApiBaseUrlChanged()
                                    },
                                    onBack = navigateBack
                                )
                            }

                            is Screen.Search -> {
                                val searchViewModel: SearchViewModel = viewModel(
                                    factory = SearchViewModel.provideFactory(
                                        app.container.catalogRepository,
                                        app.container.appPreferences
                                    ),
                                )

                                SearchScreen(
                                    viewModel = searchViewModel,
                                    onMediaClick = { item ->
                                        navigateTo(
                                            Screen.Details(
                                                movieId = item.id,
                                                mediaType = item.mediaType ?: if (item.isSeries) "tv" else "movie"
                                            )
                                        )
                                    },
                                    onBack = navigateBack,
                                )
                            }

                            is Screen.Details -> {
                                val detailsViewModel: DetailsViewModel = viewModel(
                                    key = "${currentScreen.mediaType}:${currentScreen.movieId}",
                                    factory = DetailsViewModel.provideFactory(
                                        catalogRepository = app.container.catalogRepository,
                                        sseClient = app.container.sseClient,
                                        appPreferences = app.container.appPreferences,
                                        mediaId = currentScreen.movieId,
                                        mediaType = currentScreen.mediaType,
                                    ),
                                )

                                DetailsScreen(
                                    viewModel = detailsViewModel,
                                    onPlayClick = { playerScreen ->
                                        activePlayer = playerScreen
                                    },
                                    onBackClick = navigateBack,
                                    onRecommendationClick = { item ->
                                        navigateTo(
                                            Screen.Details(
                                                movieId = item.id,
                                                mediaType = item.mediaType ?: if (item.isSeries) "tv" else "movie"
                                            )
                                        )
                                    }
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
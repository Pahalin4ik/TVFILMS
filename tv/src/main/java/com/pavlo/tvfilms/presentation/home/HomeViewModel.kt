package com.pavlo.tvfilms.presentation.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.pavlo.tvfilms.core.network.toUserFriendlyMessage
import com.pavlo.tvfilms.core.storage.AppPreferences
import com.pavlo.tvfilms.domain.model.ContinueWatchingItem
import com.pavlo.tvfilms.domain.model.HomeSection
import com.pavlo.tvfilms.domain.repository.CatalogRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import retrofit2.HttpException

data class HomeFocusTarget(
    val sectionKey: String,
    val itemId: String
)

class HomeViewModel(
    private val catalogRepository: CatalogRepository,
    private val appPreferences: AppPreferences
) : ViewModel() {

    private val _uiState = MutableStateFlow<HomeUiState>(HomeUiState.Loading)
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    private var cachedSections: List<HomeSection> = emptyList()
    private var cachedContinueWatching: List<ContinueWatchingItem> = emptyList()
    private var invalidKeyDetected = false

    var lastFocusTarget: HomeFocusTarget? = null
        private set

    fun saveFocusTarget(sectionKey: String, itemId: String) {
        lastFocusTarget = HomeFocusTarget(sectionKey, itemId)
    }

    init {
        observeContinueWatching()
        loadHomeData()
    }

    private fun observeContinueWatching() {
        viewModelScope.launch {
            appPreferences.continueWatchingFlow.collect { items ->
                cachedContinueWatching = items.filterNot { it.isFinished }
                if (cachedSections.isNotEmpty()) {
                    _uiState.value = HomeUiState.Success(
                        sections = cachedSections,
                        continueWatching = cachedContinueWatching,
                        isInvalidApiKey = invalidKeyDetected
                    )
                }
            }
        }
    }

    fun loadHomeData() {
        viewModelScope.launch {
            if (cachedSections.isEmpty()) {
                _uiState.value = HomeUiState.Loading
            }
            catalogRepository.getHomeSections()
                .onSuccess { sections ->
                    cachedSections = sections
                    _uiState.value = HomeUiState.Success(
                        sections = sections,
                        continueWatching = cachedContinueWatching,
                        isInvalidApiKey = invalidKeyDetected
                    )
                }
                .onFailure { throwable ->
                    val isUnauthorized = (throwable as? HttpException)?.code() == 401 ||
                            throwable.message?.contains("401") == true
                    val currentKey = appPreferences.apiKeyFlow.firstOrNull()

                    if (isUnauthorized && !currentKey.isNullOrBlank()) {
                        appPreferences.saveApiKey("")
                        invalidKeyDetected = true
                        catalogRepository.getHomeSections()
                            .onSuccess { sections ->
                                cachedSections = sections
                                _uiState.value = HomeUiState.Success(
                                    sections = sections,
                                    continueWatching = cachedContinueWatching,
                                    isInvalidApiKey = true
                                )
                            }
                            .onFailure { fallbackError ->
                                if (cachedSections.isEmpty()) {
                                    _uiState.value = HomeUiState.Error(
                                        fallbackError.toUserFriendlyMessage("Не вдалося завантажити каталог")
                                    )
                                }
                            }
                    } else if (cachedSections.isEmpty()) {
                        _uiState.value = HomeUiState.Error(
                            throwable.toUserFriendlyMessage("Не вдалося завантажити каталог")
                        )
                    }
                }
        }
    }

    fun consumeInvalidApiKeyFlag() {
        invalidKeyDetected = false
        val current = _uiState.value
        if (current is HomeUiState.Success && current.isInvalidApiKey) {
            _uiState.value = current.copy(isInvalidApiKey = false)
        }
    }

    companion object {
        fun provideFactory(
            catalogRepository: CatalogRepository,
            appPreferences: AppPreferences
        ): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return HomeViewModel(catalogRepository, appPreferences) as T
                }
            }
    }
}
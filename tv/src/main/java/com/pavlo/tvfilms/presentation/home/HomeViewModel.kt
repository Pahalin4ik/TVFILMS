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
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import java.util.LinkedHashMap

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
    private var selectedTab: String = "home"
    private val _selectedTab = MutableStateFlow("home")
    val selectedTabFlow: StateFlow<String> = _selectedTab.asStateFlow()
    private var adultEnabled: Boolean = false
    private var loadJob: Job? = null
    private var cachedLastWatched: com.pavlo.tvfilms.core.storage.LastWatchedItem? = null
    private var settingsLoaded = false
    private val sectionCache = object : LinkedHashMap<String, SectionCacheEntry>(
        CACHE_INITIAL_CAPACITY,
        0.75f,
        true
    ) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, SectionCacheEntry>?): Boolean =
            size > CACHE_MAX_ENTRIES
    }

    private data class SectionCacheEntry(
        val sections: List<HomeSection>,
        val continueWatching: List<ContinueWatchingItem>,
        val recommendationTitle: String?,
        val recommendations: List<com.pavlo.tvfilms.domain.model.MediaItem>,
        val timestampMs: Long
    )

    var lastFocusTarget: HomeFocusTarget? = null
        private set

    fun saveFocusTarget(sectionKey: String, itemId: String) {
        lastFocusTarget = HomeFocusTarget(sectionKey, itemId)
    }

    init {
        observeContinueWatching()
        observeSettings()
    }

    fun selectTab(tab: String) {
        if (selectedTab == tab) return
        selectedTab = tab
        _selectedTab.value = tab
        lastFocusTarget = null
        loadHomeData()
    }

    fun onApiBaseUrlChanged() {
        sectionCache.clear()
        cachedSections = emptyList()
        loadHomeData()
    }

    private fun observeSettings() {
        viewModelScope.launch {
            combine(
                appPreferences.adultContentEnabledFlow,
                appPreferences.lastWatchedFlow
            ) { adult, last ->
                adult to last
            }.collect { (adult, last) ->
                val changed = adultEnabled != adult || cachedLastWatched?.id != last?.id
                adultEnabled = adult
                cachedLastWatched = last
                if (changed || !settingsLoaded) {
                    settingsLoaded = true
                    loadHomeData()
                }
            }
        }
    }

    private fun observeContinueWatching() {
        viewModelScope.launch {
            appPreferences.continueWatchingFlow.collect { items ->
                cachedContinueWatching = items.filterNot { it.isFinished }
                val currentState = _uiState.value
                if (currentState is HomeUiState.Success) {
                    _uiState.value = HomeUiState.Success(
                        sections = currentState.sections,
                        continueWatching = if (selectedTab == "home") cachedContinueWatching else emptyList(),
                        recommendationTitle = currentState.recommendationTitle,
                        recommendations = currentState.recommendations
                    )
                }
            }
        }
    }

    fun loadHomeData() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            val interests = appPreferences.topInterests()
            val lastWatched = cachedLastWatched
            val cacheKey = buildCacheKey(
                section = selectedTab,
                adult = adultEnabled,
                favGenres = interests.first,
                favTags = interests.second,
                lastWatched = lastWatched
            )
            val cached = sectionCache[cacheKey]
            if (cached != null &&
                System.currentTimeMillis() - cached.timestampMs < CACHE_TTL_MS
            ) {
                cachedSections = cached.sections
                _uiState.value = HomeUiState.Success(
                    sections = cached.sections,
                    continueWatching = if (selectedTab == "home") cachedContinueWatching else emptyList(),
                    recommendationTitle = cached.recommendationTitle,
                    recommendations = cached.recommendations
                )
                return@launch
            }

            sectionCache.remove(cacheKey)
            _uiState.value = HomeUiState.Loading
            catalogRepository.getFeed(
                section = selectedTab,
                favGenres = interests.first,
                favTags = interests.second,
                includeAdult = adultEnabled
            )
                .onSuccess { sections ->
                    cachedSections = sections
                    var recommendationTitle: String? = null
                    var recommendations = emptyList<com.pavlo.tvfilms.domain.model.MediaItem>()
                    if (selectedTab == "home" && lastWatched != null) {
                        recommendationTitle = lastWatched.title
                        catalogRepository.getRecommendations(
                            type = lastWatched.mediaType,
                            id = lastWatched.id,
                            adult = adultEnabled
                        ).onSuccess { items ->
                            recommendations = items.filterNot { it.id == lastWatched.id }.take(12)
                        }
                    }
                    sectionCache[cacheKey] = SectionCacheEntry(
                        sections = sections,
                        continueWatching = if (selectedTab == "home") cachedContinueWatching else emptyList(),
                        recommendationTitle = recommendationTitle,
                        recommendations = recommendations,
                        timestampMs = System.currentTimeMillis()
                    )
                    _uiState.value = HomeUiState.Success(
                        sections = sections,
                        continueWatching = if (selectedTab == "home") cachedContinueWatching else emptyList(),
                        recommendationTitle = recommendationTitle,
                        recommendations = recommendations
                    )
                }
                .onFailure { throwable ->
                    if (cachedSections.isEmpty()) {
                        _uiState.value = HomeUiState.Error(
                            throwable.toUserFriendlyMessage("Не вдалося завантажити каталог")
                        )
                    }
                }
        }
    }

    private fun buildCacheKey(
        section: String,
        adult: Boolean,
        favGenres: List<String>,
        favTags: List<String>,
        lastWatched: com.pavlo.tvfilms.core.storage.LastWatchedItem?
    ): String {
        val lastWatchedKey = if (section == "home" && lastWatched != null) {
            "${lastWatched.mediaType}:${lastWatched.id}"
        } else {
            "-"
        }
        return listOf(
            section,
            adult,
            favGenres.joinToString(","),
            favTags.joinToString(","),
            lastWatchedKey
        ).joinToString("|")
    }


    companion object {
        private const val CACHE_MAX_ENTRIES = 4
        private const val CACHE_INITIAL_CAPACITY = 4
        private const val CACHE_TTL_MS = 10 * 60 * 1000L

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
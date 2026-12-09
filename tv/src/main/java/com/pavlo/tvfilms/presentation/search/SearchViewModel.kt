package com.pavlo.tvfilms.presentation.search

import android.util.LruCache
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.pavlo.tvfilms.domain.model.MediaItem
import com.pavlo.tvfilms.domain.repository.CatalogRepository
import com.pavlo.tvfilms.core.storage.AppPreferences
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale
import kotlinx.coroutines.FlowPreview

data class SearchUiState(
    val query: String = "",
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val results: List<MediaItem> = emptyList(),
    val errorMessage: String? = null,
    val currentPage: Int = 1,
    val totalPages: Int = 1
)

@OptIn(FlowPreview::class)
class SearchViewModel(
    private val catalogRepository: CatalogRepository,
    private val appPreferences: AppPreferences
) : ViewModel() {

    private val _uiState = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    private val queryState = MutableStateFlow("")
    private var searchJob: Job? = null
    private var moreJob: Job? = null
    private var lastSearchedQuery: String = ""
    private val searchCache = LruCache<String, CacheEntry>(20)
    private var adultEnabled = false

    var lastSelectedMediaId: String? = null
        private set

    init {
        viewModelScope.launch {
            appPreferences.adultContentEnabledFlow.collectLatest { enabled ->
                if (adultEnabled != enabled) {
                    adultEnabled = enabled
                    searchCache.evictAll()
                    val query = normalizeQuery(_uiState.value.query)
                    if (query.length >= 2) {
                        searchJob?.cancel()
                        searchJob = viewModelScope.launch { executeSearch(query) }
                    }
                }
            }
        }
        viewModelScope.launch {
            queryState
                .map(::normalizeQuery)
                .distinctUntilChanged()
                .debounce(450L)
                .collectLatest { canonical ->
                    if (canonical.length < 2) {
                        clearSearch()
                    } else {
                        searchJob?.cancel()
                        searchJob = viewModelScope.launch {
                            executeSearch(canonical)
                        }
                    }
                }
        }
    }

    fun saveSelectedMediaId(mediaId: String) {
        lastSelectedMediaId = mediaId
    }

    fun onQueryChange(newQuery: String) {
        _uiState.update { it.copy(query = newQuery) }
        val normalized = normalizeQuery(newQuery)
        if (normalized.length < 2) {
            searchJob?.cancel()
            moreJob?.cancel()
            clearSearch()
        } else if (normalized != lastSearchedQuery) {
            searchJob?.cancel()
            moreJob?.cancel()
        }
        queryState.value = normalized
    }

    fun onSearchSubmit() {
        val canonical = normalizeQuery(_uiState.value.query)
        if (canonical.length < 2) {
            searchJob?.cancel()
            moreJob?.cancel()
            clearSearch()
            return
        }
        searchJob?.cancel()
        moreJob?.cancel()
        searchJob = viewModelScope.launch {
            executeSearch(canonical)
        }
    }

    fun loadNextPage() {
        val state = _uiState.value
        val canonical = normalizeQuery(state.query)
        if (canonical.length < 2 ||
            state.isLoading ||
            state.isLoadingMore ||
            state.currentPage >= state.totalPages
        ) return

        val nextPage = state.currentPage + 1
        moreJob?.cancel()
        moreJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingMore = true) }
            val cacheKey = "$canonical:$nextPage"
            val cached = searchCache.get(cacheKey)
            val now = System.currentTimeMillis()

            if (cached != null && now - cached.timestampMs < CACHE_TTL_MS) {
                appendPage(cached.items, cached.page, cached.totalPages)
                return@launch
            }

            catalogRepository.search(canonical, nextPage, adultEnabled)
                .onSuccess { page ->
                    searchCache.put(
                        cacheKey,
                        CacheEntry(page.items, page.page, page.totalPages, System.currentTimeMillis())
                    )
                    appendPage(page.items, page.page, page.totalPages)
                }
                .onFailure { throwable ->
                    _uiState.update {
                        it.copy(
                            isLoadingMore = false,
                            errorMessage = throwable.localizedMessage ?: "Помилка завантаження сторінки"
                        )
                    }
                }
        }
    }

    private suspend fun executeSearch(canonicalQuery: String) {
        lastSearchedQuery = canonicalQuery
        val cacheKey = "$canonicalQuery:${adultEnabled}:1"
        val cached = searchCache.get(cacheKey)
        val now = System.currentTimeMillis()
        if (cached != null && now - cached.timestampMs < CACHE_TTL_MS) {
            _uiState.update {
                it.copy(
                    results = cached.items,
                    isLoading = false,
                    isLoadingMore = false,
                    errorMessage = null,
                    currentPage = cached.page,
                    totalPages = cached.totalPages
                )
            }
            return
        }

        _uiState.update { it.copy(isLoading = true, isLoadingMore = false, errorMessage = null) }
        catalogRepository.search(canonicalQuery, 1, adultEnabled)
            .onSuccess { page ->
                searchCache.put(
                    cacheKey,
                    CacheEntry(page.items, page.page, page.totalPages, System.currentTimeMillis())
                )
                _uiState.update {
                    it.copy(
                        results = page.items,
                        isLoading = false,
                        isLoadingMore = false,
                        errorMessage = null,
                        currentPage = page.page,
                        totalPages = page.totalPages
                    )
                }
            }
            .onFailure { throwable ->
                if (canonicalQuery == normalizeQuery(_uiState.value.query)) {
                    lastSearchedQuery = ""
                    _uiState.update {
                        it.copy(
                            results = emptyList(),
                            isLoading = false,
                            isLoadingMore = false,
                            errorMessage = throwable.localizedMessage ?: "Помилка пошуку"
                        )
                    }
                }
            }
    }

    private fun appendPage(items: List<MediaItem>, page: Int, totalPages: Int) {
        _uiState.update { state ->
            val existingIds = state.results.mapTo(HashSet()) { it.id }
            val unique = items.filter { existingIds.add(it.id) }
            state.copy(
                results = state.results + unique,
                isLoading = false,
                isLoadingMore = false,
                errorMessage = null,
                currentPage = page,
                totalPages = totalPages
            )
        }
    }

    private fun clearSearch() {
        moreJob?.cancel()
        lastSearchedQuery = ""
        _uiState.update {
            it.copy(
                results = emptyList(),
                isLoading = false,
                isLoadingMore = false,
                errorMessage = null,
                currentPage = 1,
                totalPages = 1
            )
        }
    }

    private fun normalizeQuery(query: String): String =
        query.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")

    override fun onCleared() {
        searchJob?.cancel()
        moreJob?.cancel()
        searchCache.evictAll()
        super.onCleared()
    }

    private data class CacheEntry(
        val items: List<MediaItem>,
        val page: Int,
        val totalPages: Int,
        val timestampMs: Long
    )

    companion object {
        private const val CACHE_TTL_MS = 5 * 60 * 1000L

        fun provideFactory(
            catalogRepository: CatalogRepository,
            appPreferences: AppPreferences
        ): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return SearchViewModel(catalogRepository, appPreferences) as T
                }
            }
    }
}

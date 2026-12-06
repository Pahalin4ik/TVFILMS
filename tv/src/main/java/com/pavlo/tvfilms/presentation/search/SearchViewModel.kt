package com.pavlo.tvfilms.presentation.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.pavlo.tvfilms.domain.model.MediaItem
import com.pavlo.tvfilms.domain.repository.CatalogRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SearchUiState(
    val query: String = "",
    val isLoading: Boolean = false,
    val results: List<MediaItem> = emptyList(),
    val errorMessage: String? = null
)

class SearchViewModel(
    private val catalogRepository: CatalogRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    private var searchJob: Job? = null
    private var lastSearchedQuery: String = ""

    var lastSelectedMediaId: String? = null
        private set

    fun saveSelectedMediaId(mediaId: String) {
        lastSelectedMediaId = mediaId
    }
    fun onQueryChange(newQuery: String) {
        _uiState.update { it.copy(query = newQuery) }
        searchJob?.cancel()

        val trimmed = newQuery.trim()
        if (trimmed.isEmpty()) {
            lastSearchedQuery = ""
            _uiState.update { it.copy(results = emptyList(), isLoading = false, errorMessage = null) }
            return
        }

        val endsWithSpace = newQuery.endsWith(' ')
        searchJob = viewModelScope.launch {
            if (!endsWithSpace) {
                delay(2000L) // Чекаємо 2 секунди, якщо не введено пробіл
            }
            executeSearch(trimmed)
        }
    }

    fun onSearchSubmit() {
        val trimmed = _uiState.value.query.trim()
        if (trimmed.isEmpty()) return
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            executeSearch(trimmed)
        }
    }

    private suspend fun executeSearch(trimmedQuery: String) {
        if (trimmedQuery == lastSearchedQuery) return
        lastSearchedQuery = trimmedQuery

        _uiState.update { it.copy(isLoading = true, errorMessage = null) }
        catalogRepository.search(trimmedQuery)
            .onSuccess { list ->
                _uiState.update { it.copy(results = list, isLoading = false) }
            }
            .onFailure { t ->
                lastSearchedQuery = ""
                _uiState.update {
                    it.copy(
                        errorMessage = t.localizedMessage ?: "Помилка пошуку",
                        isLoading = false
                    )
                }
            }
    }

    companion object {
        fun provideFactory(catalogRepository: CatalogRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return SearchViewModel(catalogRepository) as T
                }
            }
    }
}
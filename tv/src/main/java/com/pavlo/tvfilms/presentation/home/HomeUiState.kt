package com.pavlo.tvfilms.presentation.home

import com.pavlo.tvfilms.domain.model.ContinueWatchingItem
import com.pavlo.tvfilms.domain.model.HomeSection

sealed interface HomeUiState {
    object Loading : HomeUiState
    data class Success(
        val sections: List<HomeSection>,
        val continueWatching: List<ContinueWatchingItem> = emptyList(),
        val isInvalidApiKey: Boolean = false
    ) : HomeUiState
    data class Error(val message: String) : HomeUiState
}
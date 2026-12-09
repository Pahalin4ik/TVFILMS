package com.pavlo.tvfilms.presentation.home

import com.pavlo.tvfilms.domain.model.ContinueWatchingItem
import com.pavlo.tvfilms.domain.model.HomeSection
import com.pavlo.tvfilms.domain.model.MediaItem

sealed interface HomeUiState {
    object Loading : HomeUiState
    data class Success(
        val sections: List<HomeSection>,
        val continueWatching: List<ContinueWatchingItem> = emptyList(),
        val recommendationTitle: String? = null,
        val recommendations: List<MediaItem> = emptyList()
    ) : HomeUiState
    data class Error(val message: String) : HomeUiState
}
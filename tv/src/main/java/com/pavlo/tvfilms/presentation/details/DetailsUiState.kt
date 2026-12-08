package com.pavlo.tvfilms.presentation.details

import androidx.compose.runtime.Immutable
import com.pavlo.tvfilms.domain.model.Comment
import com.pavlo.tvfilms.domain.model.MediaDetails
import com.pavlo.tvfilms.domain.model.MediaItem
import com.pavlo.tvfilms.presentation.player.ProviderOption

@Immutable
data class DetailsUiState(
    val isLoading: Boolean = true,
    val details: MediaDetails? = null,
    val streamRuntimeMinutes: Int? = null,
    val selectedSeasonIndex: Int = 0,
    val selectedEpisodeNumber: Int? = 1,
    val availableVoices: List<ProviderOption> = emptyList(),
    val selectedVoice: ProviderOption? = null,
    val savedPositionMs: Long = 0L,
    val isStreamsLoading: Boolean = false,
    val streamsError: String? = null,
    val comments: List<Comment> = emptyList(),
    val recommendations: List<MediaItem> = emptyList(),
    val recommendationsError: String? = null,
    val isCommentsLoading: Boolean = false,
    val commentsError: String? = null,
    val hasMoreComments: Boolean = false,
    val errorMessage: String? = null
)
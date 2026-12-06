package com.pavlo.tvfilms.presentation.player

import com.pavlo.tvfilms.core.player.TrackInfo
import com.pavlo.tvfilms.data.remote.dto.OmssSubtitleDto
import com.pavlo.tvfilms.data.remote.dto.StreamSourceDto

data class ProviderOption(
    val providerName: String,
    val source: StreamSourceDto,
    val selectedAudioTrackName: String? = null
) {
    val displayTitle: String
        get() = selectedAudioTrackName
            ?: source.studio?.name
            ?: source.voice
            ?: source.audioTracks.firstOrNull()
            ?: providerName
}

enum class PlayerMenuType {
    NONE,
    SETTINGS,
    QUALITY,
    SUBTITLES
}

data class PlayerUiState(
    val title: String = "",
    val isSeries: Boolean = false,
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    val isLoading: Boolean = false,
    val isMuted: Boolean = false,
    val isPlaying: Boolean = true,
    val isControlsVisible: Boolean = false,
    val isTimelineFocused: Boolean = false,
    val activeMenu: PlayerMenuType = PlayerMenuType.NONE,
    val currentPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val activeSource: StreamSourceDto? = null,
    val availableSources: List<ProviderOption> = emptyList(),
    val apiSubtitles: List<OmssSubtitleDto> = emptyList(),
    val audioTracks: List<TrackInfo> = emptyList(),
    val subtitleTracks: List<TrackInfo> = emptyList(),
    val areSubtitlesEnabled: Boolean = false,
    val hasSubtitles: Boolean = false,
    val currentQualityLabel: String = "Авто",
    val errorMessage: String? = null
)
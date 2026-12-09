package com.pavlo.tvfilms.presentation.navigation

import com.pavlo.tvfilms.data.remote.dto.StreamSourceDto

sealed class Screen {
    object Home : Screen()
    object Search : Screen()
    object Settings : Screen()
    data class Details(val movieId: String, val mediaType: String? = null) : Screen()
    data class Player(
        val movieId: String,
        val title: String = "",
        val posterUrl: String? = null,
        val isSeries: Boolean = false,
        val originalSeason: Int? = null,
        val originalEpisode: Int? = null,
        val season: Int? = null,
        val episode: Int? = null,
        val lastSeason: Int? = null,
        val lastEpisode: Int? = null,
        val initialSource: StreamSourceDto? = null,
        val initialAudioTrackName: String? = null,
        val initialPositionMs: Long = 0L
    ) : Screen()
}
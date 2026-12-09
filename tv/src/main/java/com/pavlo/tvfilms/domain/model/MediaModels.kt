package com.pavlo.tvfilms.domain.model

data class MediaItem(
    val id: String,
    val title: String,
    val posterUrl: String?,
    val year: Int?,
    val rating: Double?,
    val quality: String?,
    val isSeries: Boolean,
    val originalTitle: String? = null,
    val mediaType: String? = null
)

data class HomeSection(
    val title: String,
    val items: List<MediaItem>
)

data class Episode(
    val episodeNumber: Int,
    val title: String,
    val runtime: Int? = null
)

data class Season(
    val seasonNumber: Int,
    val title: String,
    val episodes: List<Episode>
)

data class Comment(
    val id: Long? = null,
    val author: String,
    val date: String,
    val text: String,
    val avatarUrl: String?,
    val rating: Int = 0,
    val replies: List<Comment> = emptyList()
)

data class MediaDetails(
    val id: String,
    val imdbId: String? = null,
    val title: String,
    val originalTitle: String?,
    val description: String?,
    val posterUrl: String?,
    val backdropUrl: String?,
    val year: Int?,
    val runtimeMinutes: Int? = null,
    val rating: Double?,
    val genres: List<String>,
    val genreIds: List<Int> = emptyList(),
    val isSeries: Boolean,
    val lastSeason: Int? = null,
    val lastEpisode: Int? = null,
    val seasons: List<Season>
)
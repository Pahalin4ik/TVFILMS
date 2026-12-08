package com.pavlo.tvfilms.domain.model

data class MediaSearchQuery(
    val tmdbId: String,
    val imdbId: String? = null,
    val title: String,
    val originalTitle: String? = null,
    val year: Int? = null,
    val isSeries: Boolean = false,
    val season: Int? = null,
    val episode: Int? = null
)

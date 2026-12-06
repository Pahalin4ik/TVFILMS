package com.pavlo.tvfilms.domain.model

import kotlinx.serialization.Serializable

@Serializable
data class ContinueWatchingItem(
    val movieId: String,
    val title: String,
    val posterUrl: String?,
    val isSeries: Boolean = false,
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val studioName: String? = null,
    val providerName: String? = null,
    val updatedAt: Long = System.currentTimeMillis()
) {
    val progressFraction: Float
        get() = if (durationMs > 0L) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f

    val isFinished: Boolean
        get() = durationMs > 0L && positionMs >= (durationMs * 95L) / 100L
}
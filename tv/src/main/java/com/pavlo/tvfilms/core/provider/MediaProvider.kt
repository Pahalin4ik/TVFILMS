package com.pavlo.tvfilms.core.provider

import com.pavlo.tvfilms.data.remote.dto.StreamSourceDto
import com.pavlo.tvfilms.domain.model.MediaSearchQuery
import okhttp3.OkHttpClient

interface MediaProvider {
    val name: String
    val baseUrl: String
    suspend fun searchAndExtract(
        query: MediaSearchQuery,
        client: OkHttpClient
    ): List<StreamSourceDto>
}

internal fun <T> MediaSearchQuery.searchResults(
    search: (String) -> List<T>,
    releaseYear: (T) -> Int?
): List<T> {
    val primaryResults = search(title)
    val alternateTitle = originalTitle?.trim()
    if (alternateTitle.isNullOrEmpty() || alternateTitle.equals(title.trim(), ignoreCase = true)) {
        return primaryResults
    }

    val hasGoodMatch = primaryResults.isNotEmpty() &&
        (year == null || primaryResults.any { releaseYear(it) == year })
    return if (hasGoodMatch) primaryResults else (primaryResults + search(alternateTitle)).distinct()
}

internal fun <T> List<T>.bestYearMatch(
    year: Int?,
    releaseYear: (T) -> Int?
): T? {
    return firstOrNull { year != null && releaseYear(it) == year }
        ?: firstOrNull { year == null || releaseYear(it) == null }
        ?: firstOrNull()
}

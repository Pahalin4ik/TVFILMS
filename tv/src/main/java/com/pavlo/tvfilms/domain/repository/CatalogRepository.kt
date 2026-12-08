package com.pavlo.tvfilms.domain.repository

import com.pavlo.tvfilms.domain.model.Comment
import com.pavlo.tvfilms.domain.model.HomeSection
import com.pavlo.tvfilms.domain.model.MediaDetails
import com.pavlo.tvfilms.domain.model.MediaItem

data class SearchPage(
    val items: List<MediaItem>,
    val page: Int,
    val totalPages: Int
)

interface CatalogRepository {
    suspend fun getFeed(
        section: String,
        favGenres: List<String> = emptyList(),
        favTags: List<String> = emptyList(),
        includeAdult: Boolean = false
    ): Result<List<HomeSection>>
    suspend fun getHomeSections(
        watchedIds: List<String> = emptyList(),
        tab: String = "all",
        adult: Boolean = false
    ): Result<List<HomeSection>>
    suspend fun search(query: String, page: Int = 1, adult: Boolean = false): Result<SearchPage>
    suspend fun getDetails(id: String, type: String? = null): Result<MediaDetails>
    suspend fun getRecommendations(
        type: String,
        id: String,
        page: Int = 1,
        language: String? = null,
        adult: Boolean = false
    ): Result<List<MediaItem>>
    suspend fun getComments(
        imdbId: String?,
        title: String?,
        originalTitle: String?,
        page: Int = 1
    ): Result<List<Comment>>
}
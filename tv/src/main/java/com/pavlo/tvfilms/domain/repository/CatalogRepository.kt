package com.pavlo.tvfilms.domain.repository

import com.pavlo.tvfilms.domain.model.Comment
import com.pavlo.tvfilms.domain.model.HomeSection
import com.pavlo.tvfilms.domain.model.MediaDetails
import com.pavlo.tvfilms.domain.model.MediaItem

interface CatalogRepository {
    suspend fun getHomeSections(): Result<List<HomeSection>>
    suspend fun search(query: String, page: Int = 1): Result<List<MediaItem>>
    suspend fun getDetails(id: String, type: String? = null): Result<MediaDetails>
    suspend fun getComments(imdbId: String, page: Int = 1): Result<List<Comment>>
}
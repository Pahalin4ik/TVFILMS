package com.pavlo.tvfilms.data.remote

import com.pavlo.tvfilms.data.remote.dto.CommentDto
import com.pavlo.tvfilms.data.remote.dto.HomeResponseDto
import com.pavlo.tvfilms.data.remote.dto.MediaDetailsDto
import com.pavlo.tvfilms.data.remote.dto.SearchResponseDto
import com.pavlo.tvfilms.data.remote.dto.SeasonResponseDto
import retrofit2.http.GET
import retrofit2.http.Query

interface UaFilmsApi {

    @GET("api/home")
    suspend fun getHome(
        @Query("adult") adult: Boolean = false
    ): HomeResponseDto

    @GET("api/search")
    suspend fun search(
        @Query("q") query: String,
        @Query("page") page: Int = 1,
        @Query("adult") adult: Boolean = false
    ): SearchResponseDto

    @GET("api/details")
    suspend fun getDetails(
        @Query("id") id: String,
        @Query("type") type: String? = null
    ): MediaDetailsDto

    @GET("api/season")
    suspend fun getSeasonEpisodes(
        @Query("id") id: String,
        @Query("season") season: Int
    ): SeasonResponseDto

    @GET("api/comments")
    suspend fun getComments(
        @Query("imdb_id") imdbId: String,
        @Query("page") page: Int = 1
    ): List<CommentDto>
}
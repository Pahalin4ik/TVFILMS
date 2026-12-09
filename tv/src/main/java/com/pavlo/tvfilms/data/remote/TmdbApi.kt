package com.pavlo.tvfilms.data.remote

import com.pavlo.tvfilms.data.remote.dto.HomeRequestDto
import com.pavlo.tvfilms.data.remote.dto.HomeResponseDto
import com.pavlo.tvfilms.data.remote.dto.FeedResponseDto
import com.pavlo.tvfilms.data.remote.dto.MediaDetailsDto
import com.pavlo.tvfilms.data.remote.dto.MovieShortDto
import com.pavlo.tvfilms.data.remote.dto.SearchResponseDto
import com.pavlo.tvfilms.data.remote.dto.SeasonResponseDto
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

interface TmdbApi {
    @GET("feed/{section}")
    suspend fun getFeed(
        @Path("section") section: String,
        @Query("favGenres") favGenres: String? = null,
        @Query("favTags") favTags: String? = null,
        @Query("includeAdult") includeAdult: Boolean = false,
        @Query("language") language: String = "uk-UA"
    ): FeedResponseDto

    @POST("home")
    suspend fun getHome(
        @Body request: HomeRequestDto
    ): HomeResponseDto

    @GET("search")
    suspend fun search(
        @Query("q") query: String,
        @Query("type") type: String = "all",
        @Query("page") page: Int = 1,
        @Query("adult") adult: Boolean = false
    ): SearchResponseDto

    @GET("details/{type}/{id}")
    suspend fun getDetails(
        @Path("type") type: String,
        @Path("id") id: String
    ): MediaDetailsDto

    @GET("tv/{id}/seasons/{season}")
    suspend fun getSeasonEpisodes(
        @Path("id") id: String,
        @Path("season") season: Int
    ): SeasonResponseDto

    @GET("recommendations/{type}/{id}")
    suspend fun getRecommendations(
        @Path("type") type: String,
        @Path("id") id: String,
        @Query("page") page: Int = 1,
        @Query("language") language: String? = null,
        @Query("adult") adult: Boolean = false
    ): List<MovieShortDto>
}

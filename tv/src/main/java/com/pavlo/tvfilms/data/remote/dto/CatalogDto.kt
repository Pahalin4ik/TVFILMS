package com.pavlo.tvfilms.data.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

@Serializable
data class MovieShortDto(
    @SerialName("id") val id: Long,
    @SerialName("title") val title: String? = null,
    @SerialName("name") val name: String? = null,
    @SerialName("original_title") val originalTitle: String? = null,
    @SerialName("original_name") val originalName: String? = null,
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("backdrop_path") val backdropPath: String? = null,
    @SerialName("vote_average") val voteAverage: Double? = null,
    @SerialName("release_date") val releaseDate: String? = null,
    @SerialName("first_air_date") val firstAirDate: String? = null,
    @SerialName("media_type") val mediaType: String? = null,
    @SerialName("adult") val adult: Boolean = false
)

@Serializable
data class HomeResponseDto(
    @SerialName("trending") val trending: List<MovieShortDto> = emptyList(),
    @SerialName("recommended") val recommended: List<MovieShortDto> = emptyList(),
    @SerialName("ukrainian") val ukrainian: List<MovieShortDto> = emptyList(),
    @SerialName("cartoons") val cartoons: List<MovieShortDto> = emptyList(),
    @SerialName("anime") val anime: List<MovieShortDto> = emptyList()
)

@Serializable
data class SearchResponseDto(
    @SerialName("page") val page: Int? = null,
    @SerialName("results") val results: List<MovieShortDto> = emptyList(),
    @SerialName("total_pages") val totalPages: Int? = null,
    @SerialName("total_results") val totalResults: Int? = null
)

@Serializable
data class SeasonMetaDto(
    @SerialName("seasonNumber") val seasonNumber: Int,
    @SerialName("title") val title: String? = null,
    @SerialName("name") val name: String? = null,
    @SerialName("episodeCount") val episodeCount: Int? = null,
    @SerialName("posterUrl") val posterUrl: String? = null
)

@Serializable
data class MediaDetailsDto(
    @SerialName("id") val id: JsonPrimitive,
    @SerialName("imdbId") val imdbId: String? = null,
    @SerialName("type") val type: String? = null, // movie, tv
    @SerialName("title") val title: String? = null,
    @SerialName("originalTitle") val originalTitle: String? = null,
    @SerialName("year") val year: Int? = null,
    @SerialName("runtime") val runtime: Int? = null,
    @SerialName("duration") val duration: Int? = null,
    @SerialName("episode_run_time") val episodeRunTime: List<Int>? = null,
    @SerialName("posterUrl") val posterUrl: String? = null,
    @SerialName("backdropUrl") val backdropUrl: String? = null,
    @SerialName("overview") val overview: String? = null,
    @SerialName("genres") val genres: List<String> = emptyList(),
    @SerialName("rating") val rating: Double? = null,
    @SerialName("totalSeasons") val totalSeasons: Int? = null,
    @SerialName("numberOfEpisodes") val numberOfEpisodes: Int? = null,
    @SerialName("seasons") val seasons: List<SeasonMetaDto>? = null
) {
    val idString: String
        get() = id.contentOrNull ?: id.toString().trim('"')
}

@Serializable
data class EpisodeItemDto(
    @SerialName("episodeNumber") val episodeNumber: Int,
    @SerialName("seasonNumber") val seasonNumber: Int? = null,
    @SerialName("title") val title: String? = null,
    @SerialName("overview") val overview: String? = null,
    @SerialName("runtime") val runtime: Int? = null,
    @SerialName("stillUrl") val stillUrl: String? = null,
    @SerialName("airDate") val airDate: String? = null
)

@Serializable
data class SeasonResponseDto(
    @SerialName("seasonNumber") val seasonNumber: Int? = null,
    @SerialName("title") val title: String? = null,
    @SerialName("overview") val overview: String? = null,
    @SerialName("episodes") val episodes: List<EpisodeItemDto> = emptyList()
)

@Serializable
data class CommentDto(
    @SerialName("id") val id: JsonPrimitive? = null,
    @SerialName("author") val author: JsonElement? = null,
    @SerialName("date") val date: String? = null,
    @SerialName("text") val text: String? = null,
    @SerialName("avatar") val avatar: String? = null
)
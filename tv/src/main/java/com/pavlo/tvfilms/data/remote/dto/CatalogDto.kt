package com.pavlo.tvfilms.data.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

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
    @SerialName("shelves") val shelves: List<HomeShelfDto> = emptyList()
)

@Serializable
data class HomeShelfDto(
    @SerialName("id") val id: String,
    @SerialName("title") val title: String,
    @SerialName("items") val items: List<MovieShortDto> = emptyList()
)

@Serializable
data class FeedResponseDto(
    @SerialName("rows") val rows: List<FeedRowDto> = emptyList()
)

@Serializable
data class FeedRowDto(
    @SerialName("id") val id: String,
    @SerialName("title") val title: String,
    @SerialName("items") val items: List<FeedMediaDto> = emptyList()
)

@Serializable
data class FeedMediaDto(
    @SerialName("id") val id: Int,
    @SerialName("title") val title: String,
    @SerialName("originalTitle") val originalTitle: String? = null,
    @SerialName("mediaType") val mediaType: String,
    @SerialName("posterPath") val posterPath: String? = null,
    @SerialName("backdropPath") val backdropPath: String? = null,
    @SerialName("voteAverage") val voteAverage: Double? = null,
    @SerialName("year") val year: Int? = null,
    @SerialName("overview") val overview: String? = null
)

@Serializable
data class HomeRequestDto(
    @SerialName("watchedIds") val watchedIds: List<String> = emptyList(),
    @SerialName("tab") val tab: String = "all",
    @SerialName("adult") val adult: Boolean = false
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
    @SerialName("season_number") val seasonNumber: Int,
    @SerialName("name") val name: String? = null,
    @SerialName("episode_count") val episodeCount: Int? = null,
    @SerialName("poster_path") val posterPath: String? = null
)

@Serializable
data class MediaDetailsDto(
    @SerialName("id") val id: Int,
    @SerialName("imdb_id") val imdbId: String? = null,
    @SerialName("media_type") val mediaType: String,
    @SerialName("title") val title: String? = null,
    @SerialName("original_title") val originalTitle: String? = null,
    @SerialName("year") val year: Int? = null,
    @SerialName("runtime") val runtime: Int? = null,
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("backdrop_path") val backdropPath: String? = null,
    @SerialName("overview") val overview: String? = null,
    @SerialName("genres") val genres: List<GenreDto> = emptyList(),
    @SerialName("vote_average") val rating: Double? = null,
    @SerialName("number_of_seasons") val totalSeasons: Int? = null,
    @SerialName("number_of_episodes") val numberOfEpisodes: Int? = null,
    @SerialName("last_season") val lastSeason: Int? = null,
    @SerialName("last_episode") val lastEpisode: Int? = null,
    @SerialName("seasons") val seasons: List<SeasonMetaDto>? = null
)

@Serializable
data class GenreDto(
    @SerialName("id") val id: Int,
    @SerialName("name") val name: String
)

@Serializable
data class EpisodeItemDto(
    @SerialName("episode_number") val episodeNumber: Int,
    @SerialName("season_number") val seasonNumber: Int? = null,
    @SerialName("name") val title: String? = null,
    @SerialName("overview") val overview: String? = null,
    @SerialName("runtime") val runtime: Int? = null,
    @SerialName("still_path") val stillPath: String? = null,
    @SerialName("air_date") val airDate: String? = null
)

@Serializable
data class SeasonResponseDto(
    @SerialName("id") val id: Int? = null,
    @SerialName("season_number") val seasonNumber: Int? = null,
    @SerialName("episodes") val episodes: List<EpisodeItemDto> = emptyList()
)
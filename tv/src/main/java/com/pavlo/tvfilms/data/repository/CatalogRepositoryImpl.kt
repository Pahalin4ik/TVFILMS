package com.pavlo.tvfilms.data.repository

import com.pavlo.tvfilms.data.remote.UaFilmsApi
import com.pavlo.tvfilms.data.remote.dto.EpisodeItemDto
import com.pavlo.tvfilms.data.remote.dto.MovieShortDto
import com.pavlo.tvfilms.domain.model.Comment
import com.pavlo.tvfilms.domain.model.Episode
import com.pavlo.tvfilms.domain.model.HomeSection
import com.pavlo.tvfilms.domain.model.MediaDetails
import com.pavlo.tvfilms.domain.model.MediaItem
import com.pavlo.tvfilms.domain.model.Season
import com.pavlo.tvfilms.domain.repository.CatalogRepository
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import retrofit2.HttpException

class CatalogRepositoryImpl(
    private val api: UaFilmsApi
) : CatalogRepository {

    override suspend fun getHomeSections(): Result<List<HomeSection>> = runCatching {
        val home = api.getHome()
        val sections = mutableListOf<HomeSection>()

        if (home.trending.isNotEmpty()) {
            sections.add(HomeSection("Тренди тижня", home.trending.map { it.toDomain() }))
        }
        if (home.recommended.isNotEmpty()) {
            sections.add(HomeSection("Рекомендації", home.recommended.map { it.toDomain() }))
        }
        if (home.ukrainian.isNotEmpty()) {
            sections.add(HomeSection("Українське кіно", home.ukrainian.map { it.toDomain() }))
        }
        if (home.cartoons.isNotEmpty()) {
            sections.add(HomeSection("Мультфільми", home.cartoons.map { it.toDomain() }))
        }
        if (home.anime.isNotEmpty()) {
            sections.add(HomeSection("Аніме", home.anime.map { it.toDomain() }))
        }

        sections
    }

    override suspend fun search(query: String, page: Int): Result<List<MediaItem>> = runCatching {
        if (query.isBlank()) return@runCatching emptyList()
        val response = api.search(query = query, page = page)
        response.results.map { it.toDomain() }
    }

    override suspend fun getDetails(id: String, type: String?): Result<MediaDetails> = runCatching {
        val resolvedType = type ?: when {
            id.startsWith("tv_") -> "tv"
            id.startsWith("movie_") -> "movie"
            else -> null
        }
        val cleanId = id.removePrefix("tv_").removePrefix("movie_")

        val dto = when (resolvedType) {
            "tv" -> try {
                api.getDetails(id = cleanId, type = "tv")
            } catch (e: HttpException) {
                if (e.code() == 404) api.getDetails(id = cleanId, type = "movie") else throw e
            }
            "movie" -> try {
                api.getDetails(id = cleanId, type = "movie")
            } catch (e: HttpException) {
                if (e.code() == 404) api.getDetails(id = cleanId, type = "tv") else throw e
            }
            else -> try {
                api.getDetails(id = cleanId, type = "movie")
            } catch (e: HttpException) {
                if (e.code() == 404) api.getDetails(id = cleanId, type = "tv") else throw e
            }
        }

        val isSeries = dto.type == "tv" || (dto.totalSeasons ?: 0) > 0 || !dto.seasons.isNullOrEmpty()

        val seasons = if (isSeries) {
            val seasonMetaMap = dto.seasons?.associateBy { it.seasonNumber }.orEmpty()
            val seasonNumbers = seasonMetaMap.keys
                .filter { it > 0 }
                .sorted()
                .takeIf { it.isNotEmpty() }
                ?: (1..(dto.totalSeasons ?: 1)).toList()

            coroutineScope {
                seasonNumbers.map { seasonNum ->
                    async {
                        val sMeta = seasonMetaMap[seasonNum]
                        val fallbackTitle = sMeta?.title ?: sMeta?.name ?: "Сезон $seasonNum"
                        try {
                            val seasonDetails = api.getSeasonEpisodes(cleanId, seasonNum)
                            Season(
                                seasonNumber = seasonNum,
                                title = seasonDetails.title ?: fallbackTitle,
                                episodes = seasonDetails.episodes.map { it.toDomain() }
                            )
                        } catch (e: Exception) {
                            Season(
                                seasonNumber = seasonNum,
                                title = fallbackTitle,
                                episodes = (1..(sMeta?.episodeCount ?: 1)).map { epNum ->
                                    Episode(epNum, "Серія $epNum", null)
                                }
                            )
                        }
                    }
                }.awaitAll()
            }
        } else {
            emptyList()
        }

        val resolvedRuntime = (dto.runtime ?: dto.duration ?: dto.episodeRunTime?.firstOrNull())
            ?.takeIf { it > 0 }

        MediaDetails(
            id = dto.idString,
            imdbId = dto.imdbId,
            title = dto.title ?: "Без назви",
            originalTitle = dto.originalTitle,
            description = dto.overview,
            posterUrl = dto.posterUrl,
            backdropUrl = dto.backdropUrl,
            year = dto.year,
            runtimeMinutes = resolvedRuntime,
            rating = dto.rating,
            genres = dto.genres,
            isSeries = isSeries,
            seasons = seasons
        )
    }

    override suspend fun getComments(imdbId: String, page: Int): Result<List<Comment>> = runCatching {
        if (imdbId.isBlank()) return@runCatching emptyList()
        api.getComments(imdbId = imdbId, page = page)
            .mapNotNull { dto ->
                val cleanText = dto.text?.trim().orEmpty()
                if (cleanText.isEmpty()) return@mapNotNull null

                val authorObj = dto.author as? JsonObject
                val authorName = (
                        authorObj?.get("name")?.jsonPrimitive?.contentOrNull
                            ?: (dto.author as? JsonPrimitive)?.contentOrNull
                        )?.trim()?.takeIf { it.isNotEmpty() } ?: "Глядач"

                val rawAvatar = (
                        authorObj?.get("avatar")?.jsonPrimitive?.contentOrNull
                            ?: dto.avatar
                        )?.trim()?.takeIf { it.isNotEmpty() }

                val resolvedAvatar = when {
                    rawAvatar == null -> null
                    rawAvatar.startsWith("http") -> rawAvatar
                    rawAvatar.startsWith("//") -> "https:$rawAvatar"
                    else -> "https://uakino.best$rawAvatar"
                }

                Comment(
                    author = authorName,
                    date = dto.date?.trim().orEmpty(),
                    text = cleanText,
                    avatarUrl = resolvedAvatar
                )
            }
    }

    private fun MovieShortDto.toDomain(): MediaItem {
        val displayTitle = title ?: name ?: "Без назви"
        val yearStr = (releaseDate ?: firstAirDate)?.take(4)
        return MediaItem(
            id = id.toString(),
            title = displayTitle,
            posterUrl = tmdbImageUrl(posterPath, "w342"),
            year = yearStr?.toIntOrNull(),
            rating = voteAverage,
            quality = null,
            isSeries = mediaType == "tv" || (!firstAirDate.isNullOrBlank() && releaseDate.isNullOrBlank())
        )
    }

    private fun EpisodeItemDto.toDomain(): Episode {
        return Episode(
            episodeNumber = episodeNumber,
            title = title ?: "Серія $episodeNumber",
            duration = runtime?.let { "$it хв" }
        )
    }

    private fun tmdbImageUrl(path: String?, size: String): String? {
        if (path.isNullOrBlank()) return null
        return if (path.startsWith("http")) path else "https://image.tmdb.org/t/p/$size$path"
    }
}
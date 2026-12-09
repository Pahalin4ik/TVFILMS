package com.pavlo.tvfilms.data.repository

import com.pavlo.tvfilms.data.remote.TmdbApi
import com.pavlo.tvfilms.data.remote.dto.HomeRequestDto
import com.pavlo.tvfilms.data.remote.dto.EpisodeItemDto
import com.pavlo.tvfilms.data.remote.dto.MovieShortDto
import com.pavlo.tvfilms.data.remote.dto.FeedMediaDto
import com.pavlo.tvfilms.core.network.NativeCommentsScraper
import com.pavlo.tvfilms.domain.model.Comment
import com.pavlo.tvfilms.domain.model.Episode
import com.pavlo.tvfilms.domain.model.HomeSection
import com.pavlo.tvfilms.domain.model.MediaDetails
import com.pavlo.tvfilms.domain.model.MediaItem
import com.pavlo.tvfilms.domain.model.Season
import com.pavlo.tvfilms.domain.repository.CatalogRepository
import com.pavlo.tvfilms.domain.repository.SearchPage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
class CatalogRepositoryImpl(
    private val api: TmdbApi,
    private val commentsScraper: NativeCommentsScraper
) : CatalogRepository {

    override suspend fun getFeed(
        section: String,
        favGenres: List<String>,
        favTags: List<String>,
        includeAdult: Boolean
    ): Result<List<HomeSection>> = runCatching {
        api.getFeed(
            section = section,
            favGenres = favGenres.joinToString(",").ifBlank { null },
            favTags = favTags.joinToString(",").ifBlank { null },
            includeAdult = includeAdult
        ).rows.map { row ->
            HomeSection(row.title, row.items.map { it.toDomain() })
        }
    }

    override suspend fun getHomeSections(
        watchedIds: List<String>,
        tab: String,
        adult: Boolean
    ): Result<List<HomeSection>> = runCatching {
        val home = api.getHome(HomeRequestDto(watchedIds, tab, adult))
        home.shelves.map { shelf ->
            HomeSection(shelf.title, shelf.items.map { it.toDomain() })
        }
    }

    override suspend fun search(query: String, page: Int, adult: Boolean): Result<SearchPage> = runCatching {
        if (query.isBlank()) return@runCatching SearchPage(emptyList(), page, 0)
        val response = api.search(query = query, page = page, adult = adult)
        SearchPage(
            items = response.results.map { it.toDomain() },
            page = response.page ?: page,
            totalPages = response.totalPages ?: page
        )
    }

    override suspend fun getDetails(id: String, type: String?): Result<MediaDetails> = runCatching {
        val resolvedType = type ?: when {
            id.startsWith("tv_") -> "tv"
            id.startsWith("movie_") -> "movie"
            else -> null
        }
        val cleanId = id.removePrefix("tv_").removePrefix("movie_")

        val resolved = resolvedType ?: "movie"
        val dto = try {
            api.getDetails(type = resolved, id = cleanId)
        } catch (e: retrofit2.HttpException) {
            if (e.code() != 404) throw e
            api.getDetails(type = if (resolved == "tv") "movie" else "tv", id = cleanId)
        }

        val isSeries = dto.mediaType == "tv" || (dto.totalSeasons ?: 0) > 0 || !dto.seasons.isNullOrEmpty()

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
                        val fallbackTitle = sMeta?.name ?: "Сезон $seasonNum"
                        try {
                            val seasonDetails = api.getSeasonEpisodes(cleanId, seasonNum)
                            Season(
                                seasonNumber = seasonNum,
                                title = fallbackTitle,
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

        val resolvedRuntime = dto.runtime?.takeIf { it > 0 }

        MediaDetails(
            id = dto.id.toString(),
            imdbId = dto.imdbId,
            title = dto.title ?: "Без назви",
            originalTitle = dto.originalTitle,
            description = dto.overview,
            posterUrl = tmdbImageUrl(dto.posterPath, "w500"),
            backdropUrl = tmdbImageUrl(dto.backdropPath, "w1280"),
            year = dto.year,
            runtimeMinutes = resolvedRuntime,
            rating = dto.rating,
            genres = dto.genres.map { it.name },
            genreIds = dto.genres.map { it.id },
            isSeries = isSeries,
            lastSeason = dto.lastSeason,
            lastEpisode = dto.lastEpisode,
            seasons = seasons
        )
    }

    override suspend fun getComments(
        imdbId: String?,
        title: String?,
        originalTitle: String?,
        page: Int
    ): Result<List<Comment>> = runCatching {
        commentsScraper.getComments(
            imdbId = imdbId,
            title = title,
            originalTitle = originalTitle,
            page = page
        )
    }

    override suspend fun getRecommendations(
        type: String,
        id: String,
        page: Int,
        language: String?,
        adult: Boolean
    ): Result<List<MediaItem>> = try {
        Result.success(
            api.getRecommendations(
                type = type,
                id = id,
                page = page,
                language = language,
                adult = adult
            ).map { it.toDomain() }
        )
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        Result.failure(error)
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
            isSeries = mediaType == "tv" || (!firstAirDate.isNullOrBlank() && releaseDate.isNullOrBlank()),
            originalTitle = originalTitle ?: originalName,
            mediaType = mediaType ?: if (!firstAirDate.isNullOrBlank() && releaseDate.isNullOrBlank()) "tv" else "movie"
        )
    }

    private fun FeedMediaDto.toDomain(): MediaItem =
        MediaItem(
            id = id.toString(),
            title = title,
            posterUrl = tmdbImageUrl(posterPath, "w342"),
            year = year,
            rating = voteAverage,
            quality = null,
            isSeries = mediaType == "tv",
            originalTitle = originalTitle,
            mediaType = mediaType
        )

    private fun EpisodeItemDto.toDomain(): Episode {
        return Episode(
            episodeNumber = episodeNumber,
            title = title ?: "Серія $episodeNumber",
            runtime = runtime
        )
    }

    private fun tmdbImageUrl(path: String?, size: String): String? {
        if (path.isNullOrBlank()) return null
        return if (path.startsWith("http")) path else "https://image.tmdb.org/t/p/$size$path"
    }
}
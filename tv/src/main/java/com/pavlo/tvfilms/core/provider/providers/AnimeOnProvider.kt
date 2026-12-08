package com.pavlo.tvfilms.core.provider.providers

import android.util.Log
import com.pavlo.tvfilms.core.provider.MediaProvider
import com.pavlo.tvfilms.core.provider.PlayerJsExtractor
import com.pavlo.tvfilms.core.provider.StreamBalancer
import com.pavlo.tvfilms.core.provider.bestYearMatch
import com.pavlo.tvfilms.data.remote.dto.StreamSourceDto
import com.pavlo.tvfilms.data.remote.dto.StreamSourceProviderDto
import com.pavlo.tvfilms.data.remote.dto.StreamSourceStudioDto
import com.pavlo.tvfilms.domain.model.MediaSearchQuery
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.Locale
import kotlin.math.abs

class AnimeOnProvider : MediaProvider {
    override val name: String = "AnimeOn"
    override val baseUrl: String = "https://animeon.club"

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val headers = mapOf(
        "Referer" to "$baseUrl/",
        "User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/138.0.0.0 Safari/537.36",
        "Accept" to "application/json, text/plain, */*"
    )

    override suspend fun searchAndExtract(
        query: MediaSearchQuery,
        client: OkHttpClient
    ): List<StreamSourceDto> {
        val searchResults = listOfNotNull(query.title, query.originalTitle)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { normalizeTitle(it) }
            .flatMap { search(it, client) }
            .distinctBy { it.id }
        val matchedResults = searchResults.filter { result ->
            val wantedTitles = listOfNotNull(query.title, query.originalTitle)
                .map(::normalizeTitle)
                .filter { it.isNotBlank() }
            val wantedBaseTitles = listOfNotNull(query.title, query.originalTitle)
                .map { normalizeTitle(baseTitle(it)) }
                .filter { it.isNotBlank() }
            val titleMatches = result.titles.any { title ->
                val normalized = normalizeTitle(title)
                normalized in wantedTitles || normalizeTitle(baseTitle(title)) in wantedBaseTitles
            }
            val yearMatches = query.year == null || result.year == null ||
                abs(result.year - query.year) <= 1
            val resultType = result.type.orEmpty()
            val typeMatches = !query.isSeries ||
                (!resultType.contains("movie", ignoreCase = true) &&
                    !resultType.contains("фільм", ignoreCase = true))
            titleMatches && yearMatches && typeMatches
        }
        if (matchedResults.isEmpty()) {
            Log.d(
                TAG,
                "provider_match name=$name matched=0 searchResults=${searchResults.size} " +
                    "title=${query.title} originalTitle=${query.originalTitle} year=${query.year}"
            )
            return emptyList()
        }

        val anime = matchedResults.bestYearMatch(query.year) { it.year } ?: return emptyList()
        val animeId = anime.id
        Log.d(
            TAG,
            "provider_match name=$name matched=${matchedResults.size} selectedId=$animeId " +
                "selectedTitle=${anime.title} selectedYear=${anime.year} " +
                "mediaType=${if (query.isSeries) "series" else "movie"}"
        )

        val translations = fetchTranslations(animeId, client)
        if (translations.isEmpty()) return emptyList()

        val targetEp = query.episode ?: 1
        val sources = mutableListOf<StreamSourceDto>()
        var episodeCandidates = 0
        var matchedEpisodes = 0
        var unnumberedEpisodes = 0

        for (trans in translations) {
            val transName = trans.name
            for (player in trans.players) {
                val episodes = fetchEpisodes(animeId, trans.id, player.id, client)
                episodeCandidates += episodes.size
                for (ep in episodes) {
                    if (
                        (ep.episodeNum == null || ep.episodeNum == targetEp) &&
                        (query.season == null || ep.seasonNum == null || ep.seasonNum == query.season)
                    ) {
                        if (ep.episodeNum == null) unnumberedEpisodes++
                        matchedEpisodes++
                        val videoUrl = fetchEpisodeVideoUrl(ep.id, client) ?: continue
                        val playerHeaders = mapOf(
                            "Referer" to "$baseUrl/",
                            "Origin" to baseUrl,
                            "User-Agent" to headers.getValue("User-Agent")
                        )
                        val extracted = if (
                            player.name.equals("Ashdi", ignoreCase = true) || isAshdiUrl(videoUrl)
                        ) {
                            PlayerJsExtractor.extractAshdiPlayerUrl(
                                playerUrl = videoUrl,
                                sourcePageUrl = "$baseUrl/",
                                defaultTitle = transName,
                                providerName = name,
                                client = client,
                                targetSeason = query.season,
                                targetEpisode = ep.episodeNum ?: targetEp,
                                headers = playerHeaders
                            )
                        } else {
                            listOf(
                                StreamSourceDto(
                                    id = "$name-${sources.size}",
                                    quality = "1080p",
                                    url = videoUrl,
                                    headers = headers,
                                    voice = transName,
                                    audioTracks = listOf(transName),
                                    studio = StreamSourceStudioDto(name = transName),
                                    provider = StreamSourceProviderDto(id = "animeon", name = name),
                                    balancer = player.name
                                        .takeUnless { it.equals(name, ignoreCase = true) }
                                        ?.let(StreamBalancer::normalize)
                                        ?: StreamBalancer.detect(videoUrl),
                                    type = "hls"
                                )
                            )
                        }
                        sources.addAll(
                            extracted.mapIndexed { index, source ->
                                source.copy(
                                    id = "$name-${sources.size + index}",
                                    voice = transName,
                                    audioTracks = listOf(transName),
                                    studio = StreamSourceStudioDto(name = transName),
                                    provider = StreamSourceProviderDto(id = "animeon", name = name),
                                    balancer = source.balancer
                                        ?: player.name
                                            .takeUnless { it.equals(name, ignoreCase = true) }
                                            ?.let(StreamBalancer::normalize)
                                        ?: StreamBalancer.detect(source.url)
                                )
                            }
                        )
                    }
                }
            }
        }

        Log.d(
            "NativeStreamAggregator",
            "provider_episode_filter name=$name season=${query.season} episode=$targetEp " +
                "rawEpisodes=$episodeCandidates matchedEpisodes=$matchedEpisodes " +
                "unnumberedEpisodes=$unnumberedEpisodes sources=${sources.size}"
        )
        return sources
    }

    private data class AnimeOnSearchResult(
        val id: String,
        val titles: List<String>,
        val year: Int?,
        val type: String?
    ) {
        val title: String get() = titles.firstOrNull().orEmpty()
    }
    private data class PlayerInfo(val id: Int, val name: String)
    private data class TranslationInfo(val id: Int, val name: String, val players: List<PlayerInfo>)
    private data class EpisodeInfo(val id: Int, val episodeNum: Int?, val seasonNum: Int?)

    private fun search(queryStr: String, client: OkHttpClient): MutableList<AnimeOnSearchResult> {
        val encodedQuery = URLEncoder.encode(queryStr, "UTF-8")
        val urls = listOf(
            "$baseUrl/api/anime/search?text=$encodedQuery",
            "$baseUrl/api/anime?search=$encodedQuery"
        )
        for (url in urls) {
            val results = mutableListOf<AnimeOnSearchResult>()
            val request = Request.Builder()
                .url(url)
                .headers(okhttp3.Headers.headersOf(*headers.flatMap { listOf(it.key, it.value) }.toTypedArray()))
                .build()

            runCatching {
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        Log.w(TAG, "search_http status=${response.code} query=$queryStr")
                        return@use
                    }
                    val raw = response.body?.string() ?: return@use
                    val root = json.parseToJsonElement(raw).jsonObject
                    val items = root["result"]?.jsonArray ?: root["results"]?.jsonArray ?: return@use

                    for (item in items) {
                        val obj = item.jsonObject
                        val id = obj["id"]?.jsonPrimitive?.content ?: continue
                        val searchTitles = listOf(
                            "titleUa",
                            "titleEn",
                            "title",
                            "originalTitle",
                            "name"
                        ).mapNotNull { key ->
                            obj[key]?.jsonPrimitive?.content?.trim()?.takeIf { it.isNotEmpty() }
                        }
                        val synonyms: List<String> = obj["synonyms"]?.let { value ->
                            runCatching { value.jsonArray.map { it.jsonPrimitive.content.trim() } }
                                .getOrNull()
                        } ?: emptyList()
                        val titles = (searchTitles + synonyms).distinct()
                        val year = obj["year"]?.jsonPrimitive?.content?.toIntOrNull()
                            ?: obj["releaseDate"]?.jsonPrimitive?.content?.take(4)?.toIntOrNull()
                        val type = obj["type"]?.let { value ->
                            runCatching { value.jsonPrimitive.content }.getOrNull()
                                ?: runCatching { value.jsonObject["name"]?.jsonPrimitive?.content }.getOrNull()
                        }
                        results.add(AnimeOnSearchResult(id, titles, year, type))
                    }
                }
            }
            if (results.isNotEmpty()) return results
        }
        return mutableListOf()
    }

    private fun fetchTranslations(animeId: String, client: OkHttpClient): List<TranslationInfo> {
        val url = "$baseUrl/api/player/$animeId/translations"
        val request = Request.Builder()
            .url(url)
            .headers(okhttp3.Headers.headersOf(*headers.flatMap { listOf(it.key, it.value) }.toTypedArray()))
            .build()

        val results = mutableListOf<TranslationInfo>()

        runCatching {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return emptyList()
                val raw = response.body?.string() ?: return emptyList()
                val root = json.parseToJsonElement(raw).jsonObject
                val translations = root["translations"]?.jsonArray ?: return emptyList()

                for (t in translations) {
                    val tObj = t.jsonObject
                    val transObj = tObj["translation"]?.jsonObject ?: continue
                    val transId = transObj["id"]?.jsonPrimitive?.content?.toIntOrNull() ?: continue
                    val transName = transObj["name"]?.jsonPrimitive?.content ?: "AnimeOn"

                    val players = mutableListOf<PlayerInfo>()
                    tObj["player"]?.jsonArray?.forEach { p ->
                        val pObj = p.jsonObject
                        val pId = pObj["id"]?.jsonPrimitive?.content?.toIntOrNull() ?: return@forEach
                        val pName = pObj["name"]?.jsonPrimitive?.content ?: "Player"
                        players.add(PlayerInfo(pId, pName))
                    }

                    results.add(TranslationInfo(transId, transName, players))
                }
            }
        }
        return results
    }

    private fun fetchEpisodes(animeId: String, translationId: Int, playerId: Int, client: OkHttpClient): List<EpisodeInfo> {
        val url = "$baseUrl/api/player/$animeId/episodes?take=2000&skip=0&playerId=$playerId&translationId=$translationId&includeAlternative=true"
        val request = Request.Builder()
            .url(url)
            .headers(okhttp3.Headers.headersOf(*headers.flatMap { listOf(it.key, it.value) }.toTypedArray()))
            .build()

        val results = mutableListOf<EpisodeInfo>()

        runCatching {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return emptyList()
                val raw = response.body?.string() ?: return emptyList()
                val root = json.parseToJsonElement(raw).jsonObject
                val episodes = root["episodes"]?.jsonArray ?: return emptyList()

                for (ep in episodes) {
                    val epObj = ep.jsonObject
                    val epId = epObj["id"]?.jsonPrimitive?.content?.toIntOrNull() ?: continue
                    val epNum = epObj["episode"]?.jsonPrimitive?.content?.toIntOrNull()
                    val seasonNum = epObj["season"]?.jsonPrimitive?.content?.toIntOrNull()
                        ?: epObj["seasonNumber"]?.jsonPrimitive?.content?.toIntOrNull()
                        ?: epObj["season_number"]?.jsonPrimitive?.content?.toIntOrNull()
                    results.add(EpisodeInfo(epId, epNum, seasonNum))
                }
            }
        }
        return results
    }

    private fun fetchEpisodeVideoUrl(episodeId: Int, client: OkHttpClient): String? {
        val url = "$baseUrl/api/player/$episodeId/episode"
        val request = Request.Builder()
            .url(url)
            .headers(okhttp3.Headers.headersOf(*headers.flatMap { listOf(it.key, it.value) }.toTypedArray()))
            .build()

        return runCatching {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    Log.w(TAG, "episode_video_http status=${response.code} episodeId=$episodeId")
                    return null
                }
                val raw = response.body?.string() ?: return null
                val root = json.parseToJsonElement(raw).jsonObject
                root["videoUrl"]?.jsonPrimitive?.content
            }
        }.onFailure { error ->
            Log.w(TAG, "episode_video_error episodeId=$episodeId error=${error.javaClass.simpleName}")
        }.getOrNull()
    }

    private fun isAshdiUrl(value: String): Boolean {
        val host = value.toHttpUrlOrNull()?.host?.lowercase().orEmpty()
        return host.contains("ashdi") || value.contains("0yql3tj", ignoreCase = true) ||
            value.contains("oyql3tj", ignoreCase = true)
    }

    private fun normalizeTitle(value: String): String =
        value.lowercase(Locale.ROOT).replace(Regex("[^\\p{L}\\p{N}]"), "")

    private fun baseTitle(value: String): String =
        value.replace(Regex("(?:сезон|season)\\s*\\d+.*$", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\d+\\s*(?:й\\s*)?(?:сезон|season).*$", RegexOption.IGNORE_CASE), "")
            .replace(Regex("[:,]?\\s*(?:частина|часть|part)\\s*\\d+.*$", RegexOption.IGNORE_CASE), "")
            .trim()

    private companion object {
        const val TAG = "NativeStreamAggregator"
    }
}

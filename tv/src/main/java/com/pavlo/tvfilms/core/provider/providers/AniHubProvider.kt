package com.pavlo.tvfilms.core.provider.providers

import android.util.Log
import com.pavlo.tvfilms.core.provider.MediaProvider
import com.pavlo.tvfilms.core.provider.PlayerJsExtractor
import com.pavlo.tvfilms.core.provider.bestYearMatch
import com.pavlo.tvfilms.data.remote.dto.StreamSourceDto
import com.pavlo.tvfilms.data.remote.dto.StreamSourceProviderDto
import com.pavlo.tvfilms.data.remote.dto.StreamSourceStudioDto
import com.pavlo.tvfilms.domain.model.MediaSearchQuery
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.regex.Pattern
import kotlin.math.abs

class AniHubProvider : MediaProvider {
    override val name: String = "AniHub"
    override val baseUrl: String = "https://anihub.in.ua"

    private val apiBaseUrl = "https://api.anihub.in.ua"
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val apiUserAgent =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/138.0.0.0 Safari/537.36"

    private data class AnimeSearchResult(
        val id: String,
        val titleUkrainian: String?,
        val titleOriginal: String?,
        val titleEnglish: String?,
        val slug: String?,
        val year: Int?,
        val type: String?
    ) {
        val titles: List<String>
            get() = listOfNotNull(titleUkrainian, titleOriginal, titleEnglish, slug)
    }

    override suspend fun searchAndExtract(
        query: MediaSearchQuery,
        client: OkHttpClient
    ): List<StreamSourceDto> {
        val titleResults = listOfNotNull(query.title, query.originalTitle)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy(::normalizeTitle)
            .flatMap { search(it, client) }
            .distinctBy { it.id }
        val imdbResults = query.imdbId
            ?.takeIf { it.startsWith("tt", ignoreCase = true) }
            ?.let { search("", client, imdbId = it) }
            .orEmpty()
        val matchedTitleResults = titleResults.filter { candidate ->
            val yearMatches = query.year == null || candidate.year == null ||
                abs(candidate.year - query.year) <= 1
            val typeMatches = !query.isSeries || !candidate.type.equals("movie", ignoreCase = true)
            candidateMatchesTitle(candidate, query) && yearMatches && typeMatches
        }
        val candidates = (imdbResults + matchedTitleResults).distinctBy { it.id }
        if (candidates.isEmpty()) {
            Log.d(
                TAG,
                "provider_match name=$name matched=0 imdbResults=${imdbResults.size} " +
                    "titleResults=${titleResults.size} title=${query.title} " +
                    "originalTitle=${query.originalTitle} year=${query.year}"
            )
            return emptyList()
        }

        val anime = candidates.maxByOrNull { candidateScore(it, query) } ?: return emptyList()
        val season = query.season ?: 1
        val episode = query.episode ?: 1
        val sourceUrl = "$baseUrl/api/anime/${anime.id}/episode-sources?season=$season"
        val apiRequest = requestBuilder(sourceUrl).build()
        val sourceHeaders = mapOf(
            "Referer" to "https://ashdi.vip/",
            "User-Agent" to apiUserAgent
        )
        val sources = mutableListOf<StreamSourceDto>()
        var episodeCandidates = 0
        var matchedEpisodes = 0

        runCatching {
            client.newCall(apiRequest).execute().use { response ->
                if (!response.isSuccessful) return emptyList()
                val body = response.body?.string() ?: return emptyList()
                val root = json.parseToJsonElement(body).jsonObject
                val ashdiStudios = root["ashdi"] as? JsonArray ?: return emptyList()

                for (studioElement in ashdiStudios) {
                    val studio = studioElement.jsonObject
                    val studioName = studio.text("studio_name")
                        ?: studio.text("display_name")
                        ?: "Ashdi"
                    val episodes = studio["episodes"] as? JsonArray ?: continue
                    episodeCandidates += episodes.size

                    for (episodeElement in episodes) {
                        val episodeData = episodeElement.jsonObject
                        val episodeNumber = episodeData.int("episode_number")
                            ?: episodeData.int("display_episode_number")
                        if (episodeNumber != null && episodeNumber != episode) continue

                        val directUrl = episodeData.text("url")
                        val ashdiId = episodeData.text("ashdi_episode_id")
                            ?: directUrl?.let(::extractAshdiVodId)
                            ?: continue
                        matchedEpisodes++
                        sources += extractAshdiSource(
                            ashdiId = ashdiId,
                            studioName = studioName,
                            client = client,
                            headers = sourceHeaders,
                            targetSeason = query.season,
                            targetEpisode = query.episode
                        )
                    }
                }
            }
        }

        Log.d(
            TAG,
            "provider_episode_filter name=$name selectedId=${anime.id} season=$season episode=$episode " +
                "candidateEpisodes=$episodeCandidates matchedEpisodes=$matchedEpisodes sources=${sources.size}"
        )
        return sources
    }

    private fun search(
        query: String,
        client: OkHttpClient,
        imdbId: String? = null
    ): List<AnimeSearchResult> {
        val url = "$apiBaseUrl/anime/".toHttpUrlOrNull()?.newBuilder()?.apply {
            if (imdbId != null) {
                addQueryParameter("imdb_id", imdbId)
            } else if (query.isNotBlank()) {
                addQueryParameter("search", query)
            }
            addQueryParameter("page_size", "20")
        }?.build()?.toString() ?: return emptyList()

        return runCatching {
            client.newCall(requestBuilder(url).build()).execute().use { response ->
                if (!response.isSuccessful) return emptyList()
                val body = response.body?.string() ?: return emptyList()
                val items = json.parseToJsonElement(body).jsonObject["items"]?.jsonArray ?: return emptyList()
                items.mapNotNull { item ->
                    val obj = item.jsonObject
                    val id = obj.text("id") ?: return@mapNotNull null
                    AnimeSearchResult(
                        id = id,
                        titleUkrainian = obj.text("title_ukrainian"),
                        titleOriginal = obj.text("title_original"),
                        titleEnglish = obj.text("title_english"),
                        slug = obj.text("slug"),
                        year = obj.int("year"),
                        type = obj.text("type")
                    )
                }
            }
        }.getOrElse { error ->
            Log.w(TAG, "search_error query=${query.ifBlank { imdbId.orEmpty() }} error=${error.javaClass.simpleName}")
            emptyList()
        }
    }

    private fun extractAshdiSource(
        ashdiId: String,
        studioName: String,
        client: OkHttpClient,
        headers: Map<String, String>,
        targetSeason: Int?,
        targetEpisode: Int?
    ): List<StreamSourceDto> {
        val pageUrl = "$ASHDI_BASE_URL/vod/$ashdiId"
        val playerHeaders = mapOf("Referer" to "$ASHDI_BASE_URL/", "User-Agent" to apiUserAgent)
        val request = Request.Builder()
            .url(pageUrl)
            .headers(okhttp3.Headers.headersOf(*playerHeaders.flatMap { listOf(it.key, it.value) }.toTypedArray()))
            .build()

        val extracted = runCatching {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use emptyList()
                val html = response.body?.string() ?: return@use emptyList()
                PlayerJsExtractor.parsePlayerHtmlPayload(
                    html = html,
                    defaultTitle = studioName,
                    providerName = name,
                    targetSeason = targetSeason,
                    targetEpisode = targetEpisode,
                    headers = headers,
                    normalizeUrl = ::normalizeAshdiUrl,
                    balancerName = "Ashdi"
                )
            }
        }.getOrElse { error ->
            Log.w(TAG, "ashdi_extract_error id=$ashdiId error=${error.javaClass.simpleName}")
            emptyList()
        }

        if (extracted.isNotEmpty()) {
            return extracted.map { source ->
                source.copy(
                    voice = studioName,
                    audioTracks = listOf(studioName),
                    studio = StreamSourceStudioDto(name = studioName),
                    provider = StreamSourceProviderDto(id = "anihub", name = name),
                    balancer = "Ashdi"
                )
            }
        }

        Log.w(TAG, "ashdi_extract_empty id=$ashdiId studio=$studioName")
        return emptyList()
    }

    private fun requestBuilder(url: String): Request.Builder = Request.Builder()
        .url(url)
        .header("Accept", "application/json")
        .header("Referer", "$baseUrl/")
        .header("User-Agent", apiUserAgent)
        .header("X-API-Key", anihubApiKey())

    private fun candidateScore(candidate: AnimeSearchResult, query: MediaSearchQuery): Int {
        val wanted = listOfNotNull(query.title, query.originalTitle)
            .map(::normalizeTitle)
            .filter { it.isNotBlank() }
        val names = candidate.titles.map(::normalizeTitle)
        val wantedBase = listOfNotNull(query.title, query.originalTitle)
            .map { normalizeTitle(candidateBaseTitle(it)) }
        val nameBases = candidate.titles.map { normalizeTitle(candidateBaseTitle(it)) }
        val titleScore = when {
            names.any { it in wanted } -> 500
            nameBases.any { it in wantedBase } -> 300
            else -> 0
        }
        val yearScore = when {
            query.year == null || candidate.year == null -> 0
            query.year == candidate.year -> 100
            else -> -500
        }
        val wantedSeason = query.season ?: 1
        val candidateSeason = candidate.titles.firstNotNullOfOrNull(::seasonNumber)
        val seasonScore = when {
            candidateSeason == null -> 0
            candidateSeason == wantedSeason -> 50
            else -> -100
        }
        val typeScore = if (query.isSeries && candidate.type == "movie") -200 else 0
        return titleScore + yearScore + seasonScore + typeScore
    }

    private fun normalizeTitle(value: String): String =
        value.lowercase(Locale.ROOT).replace(Regex("[^\\p{L}\\p{N}]"), "")

    private fun candidateMatchesTitle(candidate: AnimeSearchResult, query: MediaSearchQuery): Boolean {
        val wanted = listOfNotNull(query.title, query.originalTitle)
            .map(::normalizeTitle)
            .filter { it.isNotBlank() }
        val wantedBase = listOfNotNull(query.title, query.originalTitle)
            .map { normalizeTitle(candidateBaseTitle(it)) }
            .filter { it.isNotBlank() }
        return candidate.titles.any { title ->
            val normalized = normalizeTitle(title)
            normalized in wanted || normalizeTitle(candidateBaseTitle(title)) in wantedBase
        }
    }

    private fun candidateBaseTitle(value: String): String =
        value.replace(Regex("(?:сезон|season)\\s*\\d+.*$", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\d+\\s*(?:й\\s*)?(?:сезон|season).*$", RegexOption.IGNORE_CASE), "")
            .replace(Regex("[:,]?\\s*(?:частина|часть|part)\\s*\\d+.*$", RegexOption.IGNORE_CASE), "")
            .trim()

    private fun seasonNumber(value: String): Int? {
        val matcher = Pattern.compile(
            "(?:сезон|season)\\s*(\\d+)|(\\d+)\\s*(?:й\\s*)?(?:сезон|season)",
            Pattern.CASE_INSENSITIVE
        ).matcher(value)
        if (!matcher.find()) return null
        return (matcher.group(1) ?: matcher.group(2))?.toIntOrNull()
    }

    private fun normalizeAshdiUrl(value: String): String {
        val corrected = value.replace("0yql3tj", "oyql3tj", ignoreCase = true)
        val url = corrected.toHttpUrlOrNull() ?: return corrected
        return url.newBuilder()
            .removeAllQueryParameters("geoblock")
            .build()
            .toString()
    }

    private fun extractAshdiVodId(value: String): String? =
        Regex("""ashdi\.(?:vip|site)/vod/([A-Za-z0-9_-]+)""", RegexOption.IGNORE_CASE)
            .find(value)
            ?.groupValues
            ?.getOrNull(1)

    private fun anihubApiKey(): String {
        val formatter = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val input = "Ukr@in1anAn1me-S3curity-Key-2025_${formatter.format(Date())}"
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { byte ->
            String.format(Locale.US, "%02x", byte.toInt() and 0xff)
        }
    }

    private fun JsonObject.text(name: String): String? =
        this[name]?.jsonPrimitive?.contentOrNull

    private fun JsonObject.int(name: String): Int? =
        text(name)?.toIntOrNull()

    private companion object {
        const val TAG = "NativeStreamAggregator"
        const val ASHDI_BASE_URL = "https://ashdi.vip"
    }
}

package com.pavlo.tvfilms.core.provider.providers

import android.util.Log
import com.pavlo.tvfilms.core.provider.MediaProvider
import com.pavlo.tvfilms.core.provider.StreamBalancer
import com.pavlo.tvfilms.core.provider.bestYearMatch
import com.pavlo.tvfilms.core.provider.searchResults
import com.pavlo.tvfilms.data.remote.dto.StreamSourceDto
import com.pavlo.tvfilms.data.remote.dto.StreamSourceProviderDto
import com.pavlo.tvfilms.data.remote.dto.StreamSourceStudioDto
import com.pavlo.tvfilms.domain.model.MediaSearchQuery
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder

class AniWorldProvider : MediaProvider {
    override val name: String = "AniWorld"
    override val baseUrl: String = "https://aniworldua.com"

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val headers = mapOf("Referer" to "$baseUrl/", "User-Agent" to "Mozilla/5.0")

    override suspend fun searchAndExtract(
        query: MediaSearchQuery,
        client: OkHttpClient
    ): List<StreamSourceDto> {
        val searchResults = query.searchResults(
            search = { search(it, client) },
            releaseYear = { it.year }
        )
        if (searchResults.isEmpty()) return emptyList()

        val animeId = searchResults.bestYearMatch(query.year) { it.year }?.id ?: return emptyList()

        val detailUrl = "$baseUrl/api/catalog/$animeId/detail"
        val request = Request.Builder()
            .url(detailUrl)
            .header("Referer", "$baseUrl/")
            .header("User-Agent", "Mozilla/5.0")
            .build()

        val sources = mutableListOf<StreamSourceDto>()
        var episodeCandidates = 0
        var matchedEpisodes = 0
        var unnumberedEpisodes = 0

        runCatching {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return emptyList()
                val raw = response.body?.string() ?: return emptyList()
                val root = json.parseToJsonElement(raw).jsonObject
                val episodes = root["episodes"]?.jsonArray ?: return emptyList()
                episodeCandidates = episodes.size

                val targetEp = query.episode ?: 1
                for (ep in episodes) {
                    val epObj = ep.jsonObject
                    val epNum = epObj["episode"]?.jsonPrimitive?.content?.toIntOrNull()
                    val episodeSeason = epObj["season"]?.jsonPrimitive?.content?.toIntOrNull()
                        ?: epObj["season_number"]?.jsonPrimitive?.content?.toIntOrNull()
                    if (
                        (epNum == null || epNum == targetEp) &&
                        (query.season == null || episodeSeason == null || episodeSeason == query.season)
                    ) {
                        if (epNum == null) unnumberedEpisodes++
                        matchedEpisodes++
                        val videoUrl = epObj["video_url"]?.jsonPrimitive?.content ?: epObj["url"]?.jsonPrimitive?.content
                        if (!videoUrl.isNullOrBlank()) {
                            sources.add(
                                StreamSourceDto(
                                    id = "$name-${sources.size}",
                                    quality = "1080p",
                                    url = videoUrl,
                                    headers = headers,
                                    voice = "AniWorld UA",
                                    audioTracks = listOf("AniWorld UA"),
                                    studio = StreamSourceStudioDto(name = "AniWorld UA"),
                                    provider = StreamSourceProviderDto(id = "aniworld", name = name),
                                    balancer = StreamBalancer.detect(videoUrl) ?: "AniWorld",
                                    type = "hls"
                                )
                            )
                        }
                    }
                }
            }
        }
        Log.d(
            "NativeStreamAggregator",
            "provider_episode_filter name=$name season=${query.season} episode=${query.episode ?: 1} " +
                "rawEpisodes=$episodeCandidates matchedEpisodes=$matchedEpisodes " +
                "unnumberedEpisodes=$unnumberedEpisodes sources=${sources.size}"
        )
        return sources
    }

    private data class AniWorldSearchResult(val id: String, val title: String, val year: Int?)

    private fun search(queryStr: String, client: OkHttpClient): MutableList<AniWorldSearchResult> {
        val results = mutableListOf<AniWorldSearchResult>()
        val url = "$baseUrl/api/catalog/list?search=${URLEncoder.encode(queryStr, "UTF-8")}"
        val request = Request.Builder()
            .url(url)
            .header("Referer", "$baseUrl/")
            .header("User-Agent", "Mozilla/5.0")
            .build()

        runCatching {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return results
                val raw = response.body?.string() ?: return results
                val root = json.parseToJsonElement(raw).jsonObject
                val items = root["results"]?.jsonArray ?: return results

                for (item in items) {
                    val obj = item.jsonObject
                    val id = obj["id"]?.jsonPrimitive?.content ?: continue
                    val title = obj["title"]?.jsonPrimitive?.content ?: ""
                    val year = obj["release_year"]?.jsonPrimitive?.content?.toIntOrNull()
                    results.add(AniWorldSearchResult(id, title, year))
                }
            }
        }
        return results
    }
}

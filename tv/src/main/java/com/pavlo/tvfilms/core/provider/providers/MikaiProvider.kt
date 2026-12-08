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

class MikaiProvider : MediaProvider {
    override val name: String = "Mikai"
    override val baseUrl: String = "https://api.mikai.me/public/v1"

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val headers = mapOf("Referer" to "https://mikai.me/", "User-Agent" to "Mozilla/5.0")

    override suspend fun searchAndExtract(
        query: MediaSearchQuery,
        client: OkHttpClient
    ): List<StreamSourceDto> {
        val searchResults = query.searchResults(
            search = { search(it, client) },
            releaseYear = { it.year }
        )
        if (searchResults.isEmpty()) return emptyList()

        val animeRef = searchResults.bestYearMatch(query.year) { it.year }?.id ?: return emptyList()

        val playerUrl = "$baseUrl/anime/$animeRef/player"
        val request = Request.Builder()
            .url(playerUrl)
            .header("Referer", "https://mikai.me/")
            .header("User-Agent", "Mozilla/5.0")
            .build()

        val sources = mutableListOf<StreamSourceDto>()
        var episodeCandidates = 0
        var matchedEpisodes = 0
        var unnumberedEpisodes = 0
        val targetEp = query.episode ?: 1

        runCatching {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return emptyList()
                val raw = response.body?.string() ?: return emptyList()
                val root = json.parseToJsonElement(raw).jsonObject
                val resultObj = root["result"]?.jsonObject ?: return emptyList()
                val releases = resultObj["releases"]?.jsonArray ?: return emptyList()

                for (rel in releases) {
                    val relObj = rel.jsonObject
                    val titleObj = relObj["titles"]?.jsonObject
                    val trackTitle = titleObj?.get("ua")?.jsonPrimitive?.content
                        ?: titleObj?.get("original")?.jsonPrimitive?.content ?: "Mikai Voice"
                    val episodes = relObj["episodes"]?.jsonArray ?: continue
                    episodeCandidates += episodes.size

                    for (ep in episodes) {
                        val epObj = ep.jsonObject
                        val epNum = epObj["number"]?.jsonPrimitive?.content?.toIntOrNull()
                        val seasonNum = epObj["season"]?.jsonPrimitive?.content?.toIntOrNull()
                            ?: epObj["seasonNumber"]?.jsonPrimitive?.content?.toIntOrNull()
                            ?: epObj["season_number"]?.jsonPrimitive?.content?.toIntOrNull()

                        if (
                            (epNum == null || epNum == targetEp) &&
                            (query.season == null || seasonNum == null || seasonNum == query.season)
                        ) {
                            if (epNum == null) unnumberedEpisodes++
                            matchedEpisodes++
                            val srcList = epObj["sources"]?.jsonArray ?: continue
                            for (src in srcList) {
                                val srcObj = src.jsonObject
                                val embedUrl = srcObj["embedUrl"]?.jsonPrimitive?.content ?: continue
                                val finalUrl = if (embedUrl.startsWith("//")) "https:$embedUrl" else embedUrl
                                val pName = srcObj["provider"]?.jsonPrimitive?.content
                                    ?.takeIf { it.isNotBlank() }

                                sources.add(
                                    StreamSourceDto(
                                        id = "$name-${sources.size}",
                                        quality = "1080p",
                                        url = finalUrl,
                                        headers = headers,
                                        voice = "$trackTitle [${pName ?: name}]",
                                        audioTracks = listOf(trackTitle),
                                        studio = StreamSourceStudioDto(name = trackTitle),
                                        provider = StreamSourceProviderDto(id = "mikai", name = name),
                                        balancer = StreamBalancer.detect(finalUrl)
                                            ?: pName
                                                ?.takeUnless { it.equals(name, ignoreCase = true) }
                                                ?.let(StreamBalancer::normalize),
                                        type = "hls"
                                    )
                                )
                            }
                        }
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

    private data class MikaiSearchResult(val id: String, val title: String, val year: Int?)

    private fun search(queryStr: String, client: OkHttpClient): MutableList<MikaiSearchResult> {
        val results = mutableListOf<MikaiSearchResult>()
        val url = "$baseUrl/anime?search=${URLEncoder.encode(queryStr, "UTF-8")}&limit=20"
        val request = Request.Builder()
            .url(url)
            .header("Referer", "https://mikai.me/")
            .header("User-Agent", "Mozilla/5.0")
            .build()

        runCatching {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return results
                val raw = response.body?.string() ?: return results
                val root = json.parseToJsonElement(raw).jsonObject
                val items = root["result"]?.jsonArray ?: return results

                for (item in items) {
                    val obj = item.jsonObject
                    val idsObj = obj["ids"]?.jsonObject
                    val mikaiId = idsObj?.get("slug")?.jsonPrimitive?.content ?: idsObj?.get("mikai")?.jsonPrimitive?.content ?: continue
                    val titlesObj = obj["titles"]?.jsonObject
                    val title = titlesObj?.get("ua")?.jsonPrimitive?.content ?: titlesObj?.get("original")?.jsonPrimitive?.content ?: ""
                    val year = obj["year"]?.jsonPrimitive?.content?.toIntOrNull()

                    results.add(MikaiSearchResult(mikaiId, title, year))
                }
            }
        }
        return results
    }
}

package com.pavlo.tvfilms.core.provider.providers

import com.pavlo.tvfilms.core.provider.MediaProvider
import com.pavlo.tvfilms.core.provider.bestYearMatch
import com.pavlo.tvfilms.core.provider.searchResults
import com.pavlo.tvfilms.core.provider.PlayerJsExtractor
import com.pavlo.tvfilms.data.remote.dto.StreamSourceDto
import com.pavlo.tvfilms.domain.model.MediaSearchQuery
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder

class UnimayProvider : MediaProvider {
    override val name: String = "Unimay"
    override val baseUrl: String = "https://unimay.media"

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    override suspend fun searchAndExtract(
        query: MediaSearchQuery,
        client: OkHttpClient
    ): List<StreamSourceDto> {
        val searchResults = query.searchResults(
            search = { search(it, client) },
            releaseYear = { it.year }
        )
        if (searchResults.isEmpty()) return emptyList()

        val code = searchResults.bestYearMatch(query.year) { it.year }?.code ?: return emptyList()

        val pageUrl = "$baseUrl/projects/$code"
        val request = Request.Builder()
            .url(pageUrl)
            .header("Referer", "$baseUrl/")
            .header("User-Agent", "Mozilla/5.0")
            .build()

        val sources = mutableListOf<StreamSourceDto>()

        runCatching {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return emptyList()
                val html = response.body?.string() ?: return emptyList()
                val headers = mapOf("Referer" to "$baseUrl/", "User-Agent" to "UAFilms-TV/1.0")

                val extracted = PlayerJsExtractor.parsePlayerHtmlPayloadWithCdnEmbeds(
                    html = html,
                    pageUrl = pageUrl,
                    defaultTitle = "Unimay",
                    providerName = name,
                    client = client,
                    targetSeason = query.season,
                    targetEpisode = query.episode,
                    headers = headers
                )
                sources.addAll(extracted)
            }
        }
        return sources
    }

    private data class UnimaySearchResult(val code: String, val title: String, val year: Int?)

    private fun search(queryStr: String, client: OkHttpClient): MutableList<UnimaySearchResult> {
        val results = mutableListOf<UnimaySearchResult>()
        val url = "https://api.unimay.media/api/v1/release/search?title=${URLEncoder.encode(queryStr, "UTF-8")}&page=0&page_size=20"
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
                val items = root["content"]?.jsonArray ?: return results

                for (item in items) {
                    val obj = item.jsonObject
                    val code = obj["code"]?.jsonPrimitive?.content ?: continue
                    val namesObj = obj["names"]?.jsonObject
                    val title = namesObj?.get("ukr")?.jsonPrimitive?.content ?: namesObj?.get("eng")?.jsonPrimitive?.content ?: ""
                    val year = obj["year"]?.jsonPrimitive?.content?.toIntOrNull()

                    results.add(UnimaySearchResult(code, title, year))
                }
            }
        }
        return results
    }
}

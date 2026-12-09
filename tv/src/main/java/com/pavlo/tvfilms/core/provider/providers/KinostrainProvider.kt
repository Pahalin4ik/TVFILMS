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

class KinostrainProvider : MediaProvider {
    override val name: String = "Kinostrain"
    override val baseUrl: String = "https://kinostrain.com"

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

        val slug = searchResults.bestYearMatch(query.year) { it.year }?.slug ?: return emptyList()

        val pagePath = if (query.isSeries) "serials" else "movies"
        val pageUrl = "$baseUrl/$pagePath/$slug"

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
                    defaultTitle = "Kinostrain",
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

    private data class KinostrainSearchResult(val slug: String, val title: String, val year: Int?)

    private fun search(queryStr: String, client: OkHttpClient): MutableList<KinostrainSearchResult> {
        val results = mutableListOf<KinostrainSearchResult>()
        val url = "https://api.kinostrain.com/api/search?q=${URLEncoder.encode(queryStr, "UTF-8")}&limit=20"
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
                val data = root["data"]?.jsonArray ?: return results

                for (item in data) {
                    val obj = item.jsonObject
                    val slug = obj["slug"]?.jsonPrimitive?.content ?: continue
                    val name = obj["name"]?.jsonPrimitive?.content ?: ""
                    val year = obj["yearStart"]?.jsonPrimitive?.content?.toIntOrNull()
                    results.add(KinostrainSearchResult(slug, name, year))
                }
            }
        }
        return results
    }
}

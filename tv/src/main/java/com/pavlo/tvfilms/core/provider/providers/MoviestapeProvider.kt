package com.pavlo.tvfilms.core.provider.providers

import com.pavlo.tvfilms.core.provider.MediaProvider
import com.pavlo.tvfilms.core.provider.bestYearMatch
import com.pavlo.tvfilms.core.provider.searchResults
import com.pavlo.tvfilms.core.provider.PlayerJsExtractor
import com.pavlo.tvfilms.data.remote.dto.StreamSourceDto
import com.pavlo.tvfilms.domain.model.MediaSearchQuery
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.regex.Pattern

class MoviestapeProvider : MediaProvider {
    override val name: String = "Moviestape"
    override val baseUrl: String = "https://moviestape.lat"

    override suspend fun searchAndExtract(
        query: MediaSearchQuery,
        client: OkHttpClient
    ): List<StreamSourceDto> {
        val searchResults = query.searchResults(
            search = { search(it, client) },
            releaseYear = { it.year }
        )
        if (searchResults.isEmpty()) return emptyList()

        val matchedUrl = searchResults.bestYearMatch(query.year) { it.year }?.url ?: return emptyList()

        val html = fetchPageHtml(matchedUrl, client) ?: return emptyList()
        val headers = mapOf("Referer" to "$baseUrl/", "User-Agent" to "UAFilms-TV/1.0")

        return PlayerJsExtractor.parsePlayerHtmlPayloadWithCdnEmbeds(
            html = html,
            pageUrl = matchedUrl,
            defaultTitle = "Moviestape",
            providerName = name,
            client = client,
            targetSeason = query.season,
            targetEpisode = query.episode,
            headers = headers
        )
    }

    private data class MoviestapeResult(val url: String, val title: String, val year: Int?)

    private fun search(queryStr: String, client: OkHttpClient): MutableList<MoviestapeResult> {
        val results = mutableListOf<MoviestapeResult>()
        val formBody = FormBody.Builder()
            .add("do", "search")
            .add("subaction", "search")
            .add("story", queryStr)
            .add("titleonly", "3")
            .build()

        val request = Request.Builder()
            .url("$baseUrl/index.php?do=search")
            .post(formBody)
            .header("Content-Type", "application/x-www-form-urlencoded")
            .header("Referer", "$baseUrl/")
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
            .build()

        runCatching {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return results
                val html = response.body?.string() ?: return results

                val matcher = Pattern.compile("<a[^>]+href=[\"']([^\"']+)[\"'][^>]*>(.*?)</a>", Pattern.DOTALL or Pattern.CASE_INSENSITIVE).matcher(html)
                while (matcher.find()) {
                    var href = matcher.group(1) ?: continue
                    if (!href.contains("/katalog_") && !href.contains("/anime/")) continue
                    if (!href.startsWith("http")) href = "$baseUrl$href"
                    val title = matcher.group(2)?.trim() ?: ""
                    val yearMatch = Pattern.compile("\\((\\d{4})\\)").matcher(title)
                    val year = if (yearMatch.find()) yearMatch.group(1)?.toIntOrNull() else null

                    results.add(MoviestapeResult(href, title, year))
                }
            }
        }
        return results
    }

    private fun fetchPageHtml(pageUrl: String, client: OkHttpClient): String? {
        val request = Request.Builder()
            .url(pageUrl)
            .header("Referer", "$baseUrl/")
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
            .build()

        return runCatching {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                response.body?.string()
            }
        }.getOrNull()
    }
}

package com.pavlo.tvfilms.core.provider.providers

import com.pavlo.tvfilms.core.provider.MediaProvider
import com.pavlo.tvfilms.core.provider.bestYearMatch
import com.pavlo.tvfilms.core.provider.searchResults
import com.pavlo.tvfilms.core.provider.PlayerJsExtractor
import com.pavlo.tvfilms.core.provider.StreamBalancer
import com.pavlo.tvfilms.data.remote.dto.StreamSourceDto
import com.pavlo.tvfilms.data.remote.dto.StreamSourceProviderDto
import com.pavlo.tvfilms.data.remote.dto.StreamSourceStudioDto
import com.pavlo.tvfilms.domain.model.MediaSearchQuery
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.regex.Pattern

class EneyidaProvider : MediaProvider {
    override val name: String = "Eneyida"
    override val baseUrl: String = "https://eneyida.tv"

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

        val iframePattern = Pattern.compile("iframe[^>]+(?:src|data-src)=[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE)
        val matcher = iframePattern.matcher(html)
        val sources = mutableListOf<StreamSourceDto>()

        while (matcher.find()) {
            var src = matcher.group(1) ?: continue
            if (src.contains("trailer", ignoreCase = true) || src.contains("tr=1", ignoreCase = true)) continue
            if (src.startsWith("//")) src = "https:$src"
            if (src.contains("ashdi", ignoreCase = true) || src.contains("tortuga", ignoreCase = true)) continue

            if (src.contains("hdvb") || src.contains("vidcache") || src.contains("vid/") || src.contains("embed/")) {
                sources.add(
                    StreamSourceDto(
                        id = "$name-hdvb-${sources.size}",
                        quality = "1080p",
                        url = src,
                        headers = headers,
                        voice = "HDVB",
                        audioTracks = listOf("HDVB"),
                        studio = StreamSourceStudioDto(name = "HDVB"),
                        provider = StreamSourceProviderDto(id = "eneyida", name = name),
                        balancer = StreamBalancer.detect(src) ?: "HDVBua",
                        type = "hls"
                    )
                )
            }
        }

        sources.addAll(
            PlayerJsExtractor.parsePlayerHtmlPayloadWithCdnEmbeds(
                html = html,
                pageUrl = matchedUrl,
                defaultTitle = "Eneyida",
                providerName = name,
                client = client,
                targetSeason = query.season,
                targetEpisode = query.episode,
                headers = headers
            )
        )

        return sources
    }

    private data class EneyidaResult(val url: String, val title: String, val year: Int?)

    private fun search(queryStr: String, client: OkHttpClient): MutableList<EneyidaResult> {
        val results = mutableListOf<EneyidaResult>()
        val formBody = FormBody.Builder()
            .add("do", "search")
            .add("subaction", "search")
            .add("story", queryStr)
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

                val articlePattern = Pattern.compile("<article[^>]*>(.*?)</article>", Pattern.DOTALL or Pattern.CASE_INSENSITIVE)
                val matcher = articlePattern.matcher(html)

                while (matcher.find()) {
                    val block = matcher.group(1) ?: continue
                    val linkMatch = Pattern.compile("<a[^>]+href=[\"']([^\"']+)[\"'][^>]*class=[\"'][^\"']*short_title[^\"']*[\"'][^>]*>(.*?)</a>", Pattern.CASE_INSENSITIVE).matcher(block)
                    if (linkMatch.find()) {
                        var href = linkMatch.group(1) ?: continue
                        if (!href.startsWith("http")) href = "$baseUrl$href"
                        val title = linkMatch.group(2)?.trim() ?: ""
                        val yearMatch = Pattern.compile("\\b(19\\d\\d|20\\d\\d)\\b").matcher(block)
                        val year = if (yearMatch.find()) yearMatch.group(1)?.toIntOrNull() else null

                        results.add(EneyidaResult(href, title, year))
                    }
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

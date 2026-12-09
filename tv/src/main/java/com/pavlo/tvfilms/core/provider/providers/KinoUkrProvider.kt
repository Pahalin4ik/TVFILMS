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
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.regex.Pattern

class KinoUkrProvider : MediaProvider {
    override val name: String = "KinoUkr"
    override val baseUrl: String = "https://kinoukr.tv"

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private var dleHashCache: String? = null
    private var lastHashTime: Long = 0L

    override suspend fun searchAndExtract(
        query: MediaSearchQuery,
        client: OkHttpClient
    ): List<StreamSourceDto> {
        val dleHash = getDleHash(client) ?: return emptyList()
        val searchResults = query.searchResults(
            search = { search(it, dleHash, client) },
            releaseYear = { it.year }
        )
        if (searchResults.isEmpty()) return emptyList()

        val matchedUrl = searchResults.bestYearMatch(query.year) { it.year }?.url ?: return emptyList()

        val html = fetchPageHtml(matchedUrl, client) ?: return emptyList()
        val headers = mapOf("Referer" to "$baseUrl/", "User-Agent" to "UAFilms-TV/1.0")

        val iframePattern = Pattern.compile("iframe[^>]+src=[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE)
        val matcher = iframePattern.matcher(html)
        val sources = mutableListOf<StreamSourceDto>()

        while (matcher.find()) {
            var src = matcher.group(1) ?: continue
            if (src.startsWith("//")) src = "https:$src"
            if (src.contains("youtube.com") || src.contains("youtu.be")) continue

            if (src.contains("hdvb")) {
                sources.add(
                    StreamSourceDto(
                        id = "$name-hdvb-${sources.size}",
                        quality = "1080p",
                        url = src,
                        headers = headers,
                        voice = "HDVB",
                        audioTracks = listOf("HDVB"),
                        studio = StreamSourceStudioDto(name = "HDVB"),
                        provider = StreamSourceProviderDto(id = "kinoukr", name = name),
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
                defaultTitle = "KinoUkr",
                providerName = name,
                client = client,
                targetSeason = query.season,
                targetEpisode = query.episode,
                headers = headers
            )
        )

        return sources
    }

    private data class KinoUkrSearchResult(
        val url: String,
        val title: String,
        val year: Int?
    )

    private fun getDleHash(client: OkHttpClient): String? {
        val now = System.currentTimeMillis()
        if (dleHashCache != null && (now - lastHashTime) < 20 * 60 * 1000) {
            return dleHashCache
        }
        val request = Request.Builder()
            .url("$baseUrl/watch/")
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) Gecko/20100101 Firefox/149.0")
            .header("Cookie", "onlyforkinoukr=1; lampac-off=1")
            .build()

        runCatching {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                val html = response.body?.string() ?: return null
                val match = Pattern.compile("dle_login_hash\\s*=\\s*'([^']+)'").matcher(html)
                if (match.find()) {
                    dleHashCache = match.group(1)
                    lastHashTime = now
                    return dleHashCache
                }
            }
        }
        return null
    }

    private fun search(queryStr: String, dleHash: String, client: OkHttpClient): MutableList<KinoUkrSearchResult> {
        val results = mutableListOf<KinoUkrSearchResult>()
        val formBody = FormBody.Builder()
            .add("story", queryStr)
            .add("dle_hash", dleHash)
            .add("thisUrl", "/watch/")
            .build()

        val request = Request.Builder()
            .url("$baseUrl/engine/lazydev/dle_search/ajax.php")
            .post(formBody)
            .header("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
            .header("X-Requested-With", "XMLHttpRequest")
            .header("Referer", "$baseUrl/watch/")
            .header("Cookie", "onlyforkinoukr=1; lampac-off=1")
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) Gecko/20100101 Firefox/149.0")
            .build()

        runCatching {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return results
                val raw = response.body?.string() ?: return results
                val htmlContent = runCatching {
                    json.parseToJsonElement(raw).jsonObject["content"]?.jsonPrimitive?.content ?: raw
                }.getOrDefault(raw)

                val matcher = Pattern.compile("<a[^>]+href=[\"']([^\"']+)[\"'][^>]*class=[\"'][^\"']*searchheading[^\"']*[\"'][^>]*>(.*?)</a>", Pattern.DOTALL or Pattern.CASE_INSENSITIVE).matcher(htmlContent)
                while (matcher.find()) {
                    var href = matcher.group(1) ?: continue
                    if (href.startsWith("/")) href = "$baseUrl$href"
                    val block = matcher.group(2) ?: ""
                    val titleMatch = Pattern.compile("class=[\"']searchtitle[\"'][^>]*>(.*?)<").matcher(block)
                    val title = if (titleMatch.find()) titleMatch.group(1)?.trim() ?: "" else ""
                    val yearMatch = Pattern.compile("\\b(19\\d\\d|20\\d\\d)\\b").matcher(block)
                    val year = if (yearMatch.find()) yearMatch.group(1)?.toIntOrNull() else null

                    results.add(KinoUkrSearchResult(href, title, year))
                }
            }
        }
        return results
    }

    private fun fetchPageHtml(pageUrl: String, client: OkHttpClient): String? {
        val request = Request.Builder()
            .url(pageUrl)
            .header("Referer", "$baseUrl/")
            .header("Cookie", "onlyforkinoukr=1; lampac-off=1")
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) Gecko/20100101 Firefox/149.0")
            .build()

        return runCatching {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                response.body?.string()
            }
        }.getOrNull()
    }
}

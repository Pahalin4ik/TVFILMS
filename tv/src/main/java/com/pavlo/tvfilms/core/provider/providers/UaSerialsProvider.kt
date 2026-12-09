package com.pavlo.tvfilms.core.provider.providers

import android.util.Base64
import android.util.Log
import com.pavlo.tvfilms.core.provider.MediaProvider
import com.pavlo.tvfilms.core.provider.PlayerJsExtractor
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
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.regex.Pattern
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

class UaSerialsProvider : MediaProvider {
    override val name: String = "UASerials"
    override val baseUrl: String = "https://uaserials.com"

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val defaultKey = "297796CCB81D255125"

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
        val headers = mapOf("Referer" to matchedUrl, "User-Agent" to "UAFilms-TV/1.0")

        val tagMatcher = Pattern.compile("data-tag\\d+='(\\{[^']+\\})'").matcher(html)
        val sources = mutableListOf<StreamSourceDto>()
        var encryptedTags = 0
        var decodedTags = 0
        var playerItems = 0

        while (tagMatcher.find()) {
            encryptedTags++
            val tagJson = tagMatcher.group(1) ?: continue
            val decrypted = decryptDataTag(tagJson)
            if (decrypted == null) {
                Log.w(TAG, "data_tag_decrypt_failed url=${safeUrlForLog(matchedUrl)}")
                continue
            }
            decodedTags++
            val parsedArray = runCatching { json.parseToJsonElement(decrypted).jsonArray }.getOrNull() ?: continue

            for (item in parsedArray) {
                val itemObj = item.jsonObject
                var url = itemObj["url"]?.jsonPrimitive?.content ?: continue
                val tabName = itemObj["tabName"]?.jsonPrimitive?.content ?: "Плеєр"
                val itemSeason = itemObj["season"]?.jsonPrimitive?.content?.toIntOrNull()
                val itemEpisode = itemObj["episode"]?.jsonPrimitive?.content?.toIntOrNull()

                if (tabName.contains("трейлер", ignoreCase = true)) continue
                if (query.season != null && itemSeason != null && itemSeason != query.season) continue
                if (query.episode != null && itemEpisode != null && itemEpisode != query.episode) continue
                url = url.replace("/usp/", "/vod/")
                url = when {
                    url.startsWith("//") -> "https:$url"
                    url.startsWith("/") -> matchedUrl.toHttpUrlOrNull()?.resolve(url)?.toString() ?: "$baseUrl$url"
                    else -> url
                }
                playerItems++

                val host = url.toHttpUrlOrNull()?.host?.lowercase().orEmpty()
                val extracted = when {
                    host.contains("ashdi") || url.contains("oyql3tj", ignoreCase = true) ||
                        url.contains("0yql3tj", ignoreCase = true) ->
                        PlayerJsExtractor.extractAshdiPlayerUrl(
                            playerUrl = url,
                            sourcePageUrl = matchedUrl,
                            defaultTitle = tabName,
                            providerName = name,
                            client = client,
                            targetSeason = query.season,
                            targetEpisode = query.episode,
                            headers = headers
                        )
                    host.contains("tortuga") ->
                        PlayerJsExtractor.extractTortugaPlayerUrl(
                            playerUrl = url,
                            sourcePageUrl = matchedUrl,
                            defaultTitle = tabName,
                            providerName = name,
                            client = client,
                            targetSeason = query.season,
                            targetEpisode = query.episode,
                            headers = headers
                        )
                    else -> null
                }

                if (extracted != null) {
                    sources.addAll(extracted)
                } else {
                    sources.add(
                        StreamSourceDto(
                            id = "$name-${sources.size}",
                            quality = "1080p",
                            url = url,
                            headers = headers,
                            voice = tabName,
                            audioTracks = listOf(tabName),
                            studio = StreamSourceStudioDto(name = tabName),
                            provider = StreamSourceProviderDto(id = "uaserials", name = name),
                            balancer = StreamBalancer.detect(url),
                            type = "hls"
                        )
                    )
                }
            }
        }
        Log.d(
            TAG,
            "page_result url=${safeUrlForLog(matchedUrl)} encryptedTags=$encryptedTags " +
                "decodedTags=$decodedTags playerItems=$playerItems sources=${sources.size} " +
                "m3u8=${sources.count { it.url.contains(".m3u8", ignoreCase = true) }} " +
                "season=${query.season} episode=${query.episode}"
        )
        return sources
    }

    private data class UaSerialsSearchResult(
        val url: String,
        val title: String,
        val year: Int?
    )

    private fun search(queryStr: String, client: OkHttpClient): MutableList<UaSerialsSearchResult> {
        val results = mutableListOf<UaSerialsSearchResult>()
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
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) Gecko/20100101 Firefox/149.0")
            .build()

        runCatching {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return results
                val html = response.body?.string() ?: return results

                val matcher = Pattern.compile(
                    "<a\\b(?=[^>]*\\bhref=[\"']([^\"']+)[\"'])" +
                        "(?=[^>]*\\bclass=[\"'][^\"']*\\buas-card\\b[^\"']*[\"'])[^>]*>(.*?)</a>",
                    Pattern.DOTALL or Pattern.CASE_INSENSITIVE
                ).matcher(html)
                while (matcher.find()) {
                    var href = matcher.group(1) ?: continue
                    if (!href.startsWith("http")) href = "$baseUrl$href"
                    val block = matcher.group(2) ?: ""
                    val titleMatch = Pattern.compile("class=[\"']uas-card__title[\"'][^>]*>(.*?)<").matcher(block)
                    val title = if (titleMatch.find()) titleMatch.group(1)?.trim() ?: "" else ""
                    val yearMatch = Pattern.compile("class=[\"']uas-card__year[\"'][^>]*>(\\d{4})<").matcher(block)
                    val year = if (yearMatch.find()) yearMatch.group(1)?.toIntOrNull() else null

                    results.add(UaSerialsSearchResult(href, title, year))
                }
            }
        }
        return results
    }

    private fun fetchPageHtml(pageUrl: String, client: OkHttpClient): String? {
        val request = Request.Builder()
            .url(pageUrl)
            .header("Referer", "$baseUrl/")
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) Gecko/20100101 Firefox/149.0")
            .build()

        return runCatching {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                response.body?.string()
            }
        }.getOrNull()
    }

    private fun decryptDataTag(dataTagJson: String): String? {
        return runCatching {
            val root = json.parseToJsonElement(dataTagJson).jsonObject
            val saltHex = root["salt"]?.jsonPrimitive?.content ?: return null
            val ivHex = root["iv"]?.jsonPrimitive?.content ?: return null
            val ciphertextBase64 = root["ciphertext"]?.jsonPrimitive?.content ?: return null

            val salt = hexToBytes(saltHex)
            val iv = hexToBytes(ivHex)
            val ciphertext = Base64.decode(ciphertextBase64, Base64.DEFAULT)

            val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA512")
            val spec = PBEKeySpec(defaultKey.toCharArray(), salt, 999, 256)
            val secretKey = factory.generateSecret(spec)
            val keySpec = SecretKeySpec(secretKey.encoded, "AES")
            val ivSpec = IvParameterSpec(iv)

            val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
            cipher.init(Cipher.DECRYPT_MODE, keySpec, ivSpec)
            val decryptedBytes = cipher.doFinal(ciphertext)
            String(decryptedBytes, Charsets.UTF_8).replace("\\", "")
        }.getOrNull()
    }

    private fun hexToBytes(hex: String): ByteArray {
        val len = hex.length
        val data = ByteArray(len / 2)
        var i = 0
        while (i < len) {
            data[i / 2] = ((Character.digit(hex[i], 16) shl 4) + Character.digit(hex[i + 1], 16)).toByte()
            i += 2
        }
        return data
    }

    private fun safeUrlForLog(value: String): String {
        val url = value.toHttpUrlOrNull() ?: return value.substringBefore('?')
        return "${url.scheme}://${url.host}${url.encodedPath}"
    }

    private companion object {
        const val TAG = "UaSerialsProvider"
    }
}

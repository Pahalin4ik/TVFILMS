package com.pavlo.tvfilms.core.network

import android.util.LruCache
import com.pavlo.tvfilms.core.provider.NativeStreamAggregator
import com.pavlo.tvfilms.data.remote.dto.StreamEvent
import com.pavlo.tvfilms.domain.model.MediaDetails
import com.pavlo.tvfilms.domain.model.MediaSearchQuery
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedReader
class SseClient(
    baseOkHttpClient: OkHttpClient,
    val nativeStreamAggregator: NativeStreamAggregator = NativeStreamAggregator(baseOkHttpClient)
) {
    private val httpClient: OkHttpClient = baseOkHttpClient
    private val detailsCache = LruCache<String, MediaDetails>(20)

    fun cacheDetails(details: MediaDetails) {
        val cleanId = details.id.removePrefix("tv_").removePrefix("movie_")
        detailsCache.put(details.id, details)
        detailsCache.put(cleanId, details)
    }

    fun getCachedDetails(movieId: String): MediaDetails? {
        val cleanId = movieId.removePrefix("tv_").removePrefix("movie_")
        return detailsCache.get(movieId) ?: detailsCache.get(cleanId)
    }

    suspend fun fetchHlsDurationMinutes(
        streamUrl: String,
        headers: Map<String, String>? = null
    ): Int? = withContext(Dispatchers.IO) {
        runCatching {
            parsePlaylistDurationSeconds(streamUrl, headers, depth = 0)
                ?.takeIf { it > 60.0 }
                ?.let { (it / 60.0).toInt() }
        }.getOrNull()
    }

    private fun parsePlaylistDurationSeconds(
        url: String,
        headers: Map<String, String>?,
        depth: Int
    ): Double? {
        if (depth > 2) return null

        val reqBuilder = Request.Builder().url(url)
        headers?.forEach { (key, value) ->
            reqBuilder.header(key, value)
        }

        httpClient.newCall(reqBuilder.build()).execute().use { response ->
            if (!response.isSuccessful) return null
            val body = response.body ?: return null
            val reader = BufferedReader(body.charStream(), 4096)

            var totalSeconds = 0.0
            var variantUrl: String? = null
            var expectVariantUri = false

            var line = reader.readLine()
            while (line != null) {
                val trimmed = line.trim()
                if (trimmed.isNotEmpty()) {
                    when {
                        trimmed.startsWith("#EXTINF:") -> {
                            val numPart = trimmed.substringAfter("#EXTINF:")
                                .substringBefore(',')
                                .trim()
                            totalSeconds += numPart.toDoubleOrNull() ?: 0.0
                        }
                        trimmed.startsWith("#EXT-X-STREAM-INF:") -> {
                            expectVariantUri = true
                        }
                        expectVariantUri && !trimmed.startsWith("#") -> {
                            variantUrl = resolveRelativeUrl(url, trimmed)
                            break
                        }
                    }
                }
                line = reader.readLine()
            }

            if (totalSeconds > 0.0) return totalSeconds
            if (variantUrl != null) {
                return parsePlaylistDurationSeconds(variantUrl, headers, depth + 1)
            }
            return null
        }
    }

    private fun resolveRelativeUrl(baseUrl: String, relative: String): String? {
        if (relative.startsWith("http://") || relative.startsWith("https://")) return relative
        return baseUrl.toHttpUrlOrNull()?.resolve(relative)?.toString()
    }

    fun streamSources(query: MediaSearchQuery): Flow<StreamEvent> {
        return nativeStreamAggregator.streamSources(query)
    }

    fun streamSources(
        movieId: String,
        season: Int? = null,
        episode: Int? = null,
        provider: String? = null
    ): Flow<StreamEvent> {
        val cached = getCachedDetails(movieId)
        val query = if (cached != null) {
            MediaSearchQuery(
                tmdbId = cached.id,
                imdbId = cached.imdbId,
                title = cached.title,
                originalTitle = cached.originalTitle,
                year = cached.year,
                isSeries = cached.isSeries,
                season = season,
                episode = episode
            )
        } else {
            MediaSearchQuery(
                tmdbId = movieId,
                title = movieId,
                isSeries = (season != null || episode != null),
                season = season,
                episode = episode
            )
        }
        return nativeStreamAggregator.streamSources(query)
    }
}

package com.pavlo.tvfilms.core.network

import com.pavlo.tvfilms.core.storage.AppPreferences
import com.pavlo.tvfilms.data.remote.dto.ProviderEventDto
import com.pavlo.tvfilms.data.remote.dto.StreamEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.sse.EventSource
import okhttp3.sse.EventSourceListener
import okhttp3.sse.EventSources
import java.io.BufferedReader
import java.util.concurrent.TimeUnit

class SseClient(
    baseOkHttpClient: OkHttpClient,
    private val appPreferences: AppPreferences,
    private val json: Json = Json { ignoreUnknownKeys = true }
) {
    private val httpClient: OkHttpClient = baseOkHttpClient

    private val sseOkHttpClient: OkHttpClient = baseOkHttpClient.newBuilder()
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()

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

    fun streamSources(
        movieId: String,
        season: Int? = null,
        episode: Int? = null,
        provider: String? = null
    ): Flow<StreamEvent> = callbackFlow {
        var eventSource: EventSource? = null

        val job = launch {
            val apiKey = appPreferences.apiKeyFlow.firstOrNull()?.trim()

            val path = if (season != null && episode != null) {
                "v1/tv/$movieId/seasons/$season/episodes/$episode"
            } else {
                "v1/movies/$movieId"
            }

            val urlBuilder = "https://films.aartzz.pp.ua/$path".toHttpUrl().newBuilder()
                .addQueryParameter("sse", "1")
                .addQueryParameter("platform", "tv")

            if (!provider.isNullOrBlank()) {
                urlBuilder.addQueryParameter("provider", provider)
            }

            val requestBuilder = Request.Builder()
                .url(urlBuilder.build())
                .header("Accept", "text/event-stream")

            if (!apiKey.isNullOrEmpty()) {
                requestBuilder.header("x-api-key", apiKey)
            }

            val factory = EventSources.createFactory(sseOkHttpClient)
            eventSource = factory.newEventSource(
                requestBuilder.build(),
                object : EventSourceListener() {
                    override fun onEvent(
                        eventSource: EventSource,
                        id: String?,
                        type: String?,
                        data: String
                    ) {
                        when (type) {
                            "provider" -> {
                                // Швидка перевірка сирого JSON до парсингу, щоб не витрачати RAM/CPU на Fenix
                                if (id?.contains("fenix", ignoreCase = true) == true ||
                                    data.contains("\"fenix\"", ignoreCase = true)
                                ) {
                                    return
                                }

                                try {
                                    val providerData = json.decodeFromString<ProviderEventDto>(data)
                                    if (providerData.name.contains("fenix", ignoreCase = true)) {
                                        return
                                    }

                                    val filteredSources = providerData.sources.filterNot { source ->
                                        source.provider?.name?.contains("fenix", ignoreCase = true) == true ||
                                                source.provider?.id?.contains("fenix", ignoreCase = true) == true
                                    }

                                    if (filteredSources.isNotEmpty()) {
                                        trySend(
                                            StreamEvent.Provider(
                                                providerData.copy(sources = filteredSources)
                                            )
                                        )
                                    }
                                } catch (e: Exception) {
                                    trySend(StreamEvent.Error(e))
                                }
                            }
                            "complete" -> {
                                trySend(StreamEvent.Complete)
                                channel.close()
                            }
                            "error" -> {
                                trySend(StreamEvent.Error(Exception(data)))
                            }
                        }
                    }

                    override fun onFailure(
                        eventSource: EventSource,
                        t: Throwable?,
                        response: Response?
                    ) {
                        val code = response?.code
                        val error = when (code) {
                            429 -> Exception("Перевищено ліміт запитів (10/хв). Додайте API-ключ або зачекайте хвилину.")
                            401 -> Exception("Недійсний API-ключ.")
                            403 -> Exception("Доступ заборонено. Перевірте API-ключ.")
                            else -> t ?: Exception("SSE failure (HTTP ${code ?: "unknown"})")
                        }
                        trySend(StreamEvent.Error(error))
                        channel.close()
                    }

                    override fun onClosed(eventSource: EventSource) {
                        channel.close()
                    }
                }
            )
        }

        awaitClose {
            job.cancel()
            eventSource?.cancel()
        }
    }
}
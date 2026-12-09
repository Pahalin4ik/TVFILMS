package com.pavlo.tvfilms.core.provider.providers

import android.util.Log
import com.pavlo.tvfilms.core.provider.MediaProvider
import com.pavlo.tvfilms.core.provider.PlayerJsExtractor
import com.pavlo.tvfilms.data.remote.dto.StreamSourceProviderDto
import com.pavlo.tvfilms.data.remote.dto.StreamSourceDto
import com.pavlo.tvfilms.domain.model.MediaSearchQuery
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

class WormholeProvider : MediaProvider {
    override val name: String = "Wormhole"
    override val baseUrl: String = "https://makhno.shares.zrok.io"
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    override suspend fun searchAndExtract(
        query: MediaSearchQuery,
        client: OkHttpClient
    ): List<StreamSourceDto> {
        val imdbId = query.imdbId?.takeIf { it.startsWith("tt", ignoreCase = true) }
            ?: return emptyList()
        val url = "$baseUrl/".toHttpUrlOrNull()?.newBuilder()?.apply {
            addQueryParameter("imdb_id", imdbId)
        }?.build()?.toString() ?: return emptyList()
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("skip_zrok_interstitial", "1")
            .build()

        val ashdiUrl = try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    Log.w(TAG, "wormhole_http status=${response.code} imdbId=$imdbId")
                    return emptyList()
                }
                val body = response.body?.string().orEmpty()
                val playUrl = runCatching {
                    json.parseToJsonElement(body).jsonObject["play"]?.jsonPrimitive?.content
                }.getOrNull()
                if (playUrl.isNullOrBlank()) {
                    Log.w(TAG, "wormhole_play_missing imdbId=$imdbId")
                    return emptyList()
                }
                if (!playUrl.contains("ashdi", ignoreCase = true)) {
                    Log.w(TAG, "wormhole_unexpected_balancer imdbId=$imdbId")
                    return emptyList()
                }
                playUrl
            }
        } catch (error: Exception) {
            Log.w(TAG, "wormhole_request_error imdbId=$imdbId error=${error.javaClass.simpleName}")
            return emptyList()
        }

        val headers = mapOf(
            "Referer" to "$baseUrl/",
            "Origin" to baseUrl,
            "User-Agent" to USER_AGENT
        )
        val sources = PlayerJsExtractor.extractAshdiPlayerUrl(
            playerUrl = ashdiUrl,
            sourcePageUrl = "$baseUrl/",
            defaultTitle = "Ashdi",
            providerName = name,
            client = client,
            targetSeason = query.season,
            targetEpisode = query.episode,
            headers = headers
        )
        if (sources.isEmpty()) {
            Log.w(TAG, "wormhole_ashdi_extraction_empty imdbId=$imdbId")
            return emptyList()
        }
        Log.d(TAG, "wormhole_ashdi_extraction imdbId=$imdbId sources=${sources.size}")
        return sources.map { source ->
            source.copy(
                provider = StreamSourceProviderDto(id = "wormhole", name = name),
                balancer = "Ashdi"
            )
        }
    }

    companion object {
        private const val TAG = "NativeStreamAggregator"
        private const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36"
    }
}

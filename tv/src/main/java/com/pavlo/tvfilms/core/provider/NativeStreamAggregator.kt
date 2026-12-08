package com.pavlo.tvfilms.core.provider

import android.util.Log
import com.pavlo.tvfilms.core.provider.providers.AniHubProvider
import com.pavlo.tvfilms.core.provider.providers.AniWorldProvider
import com.pavlo.tvfilms.core.provider.providers.AnimeOnProvider
import com.pavlo.tvfilms.core.provider.providers.BambooUaProvider
import com.pavlo.tvfilms.core.provider.providers.EneyidaProvider
import com.pavlo.tvfilms.core.provider.providers.KinoUkrProvider
import com.pavlo.tvfilms.core.provider.providers.KinostrainProvider
import com.pavlo.tvfilms.core.provider.providers.KlonProvider
import com.pavlo.tvfilms.core.provider.providers.MikaiProvider
import com.pavlo.tvfilms.core.provider.providers.MoviestapeProvider
import com.pavlo.tvfilms.core.provider.providers.SerialnoProvider
import com.pavlo.tvfilms.core.provider.providers.UaSerialsFmProvider
import com.pavlo.tvfilms.core.provider.providers.UaSerialsMyProvider
import com.pavlo.tvfilms.core.provider.providers.UaSerialsProvider
import com.pavlo.tvfilms.core.provider.providers.UaflixProvider
import com.pavlo.tvfilms.core.provider.providers.UfdubProvider
import com.pavlo.tvfilms.core.provider.providers.UnimayProvider
import com.pavlo.tvfilms.core.provider.providers.WormholeProvider
import com.pavlo.tvfilms.data.remote.dto.ProviderEventDto
import com.pavlo.tvfilms.data.remote.dto.StreamEvent
import com.pavlo.tvfilms.data.remote.dto.StreamSourceDto
import com.pavlo.tvfilms.domain.model.MediaSearchQuery
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

class NativeStreamAggregator(
    private val okHttpClient: OkHttpClient
) {
    private data class SourceKey(
        val providerId: String?,
        val providerName: String,
        val id: String?,
        val url: String,
        val balancer: String?,
        val voice: String?,
        val studio: String?,
        val audioTracks: List<String>,
        val quality: String?,
        val type: String?,
        val season: Int?,
        val episode: Int?,
        val headers: Map<String, String>?
    )

    val providers: List<MediaProvider> = listOf(
        KinoUkrProvider(),
        UaSerialsProvider(),
        UaSerialsMyProvider(),
        EneyidaProvider(),
        BambooUaProvider(),
        AniHubProvider(),
        AnimeOnProvider(),
        AniWorldProvider(),
        UaflixProvider(),
        MikaiProvider(),
        SerialnoProvider(),
        KinostrainProvider(),
        UfdubProvider(),
        KlonProvider(),
        UnimayProvider(),
        UaSerialsFmProvider(),
        MoviestapeProvider(),
        WormholeProvider()
    )

    fun streamSources(query: MediaSearchQuery): Flow<StreamEvent> = channelFlow {
        val semaphore = Semaphore(3)
        val seenKeys = Collections.newSetFromMap(ConcurrentHashMap<SourceKey, Boolean>())

        Log.d(
            TAG,
            "search_start imdbId=${query.imdbId} title=${query.title} originalTitle=${query.originalTitle} " +
                "year=${query.year} mediaType=${if (query.isSeries) "series" else "movie"} " +
                "season=${query.season} episode=${query.episode} providers=${providers.size} concurrency=3"
        )

        coroutineScope {
            val jobs = providers.map { provider ->
                async(Dispatchers.IO) {
                    semaphore.withPermit {
                        ensureActive()
                        val startedAt = System.nanoTime()
                        Log.d(
                            TAG,
                            "provider_start name=${provider.name} imdbId=${query.imdbId} title=${query.title} " +
                                "originalTitle=${query.originalTitle} year=${query.year} " +
                                "mediaType=${if (query.isSeries) "series" else "movie"} " +
                                "season=${query.season} episode=${query.episode}"
                        )

                        try {
                            val providerClient = okHttpClient.newBuilder()
                                .addInterceptor(providerLoggingInterceptor(provider.name))
                                .build()
                            val sources = provider.searchAndExtract(query, providerClient)
                            ensureActive()

                            val resolvedSources = sources.map { source ->
                                source.copy(
                                    balancer = StreamBalancer.normalize(source.balancer)
                                        ?: StreamBalancer.detect(source.url),
                                    season = source.season ?: query.season,
                                    episode = source.episode ?: query.episode
                                )
                            }
                            val validSources = resolvedSources.filter { source ->
                                source.url.toHttpUrlOrNull() != null
                            }
                            val filtered = validSources.filter { source ->
                                val key = SourceKey(
                                    providerId = source.provider?.id,
                                    providerName = source.provider?.name ?: provider.name,
                                    id = source.id,
                                    url = source.url,
                                    balancer = source.balancer,
                                    voice = source.voice,
                                    studio = source.studio?.name,
                                    audioTracks = source.audioTracks,
                                    quality = source.quality,
                                    type = source.type,
                                    season = source.season,
                                    episode = source.episode,
                                    headers = source.headers?.toSortedMap()
                                )
                                seenKeys.add(key)
                            }
                            val orderedSources = filtered.sortedWith(
                                compareBy<StreamSourceDto>(
                                    { StreamBalancer.sortKey(it.balancer) },
                                    { it.season ?: Int.MIN_VALUE },
                                    { it.episode ?: Int.MIN_VALUE },
                                    { (it.voice ?: it.studio?.name).orEmpty().lowercase() },
                                    { (it.provider?.name ?: provider.name).lowercase() },
                                    { it.url }
                                )
                            )
                            val m3u8Sources = orderedSources.count {
                                it.url.contains(".m3u8", ignoreCase = true)
                            }
                            val balancerCounts = orderedSources
                                .groupingBy { it.balancer ?: "unknown" }
                                .eachCount()
                            val m3u8ByBalancer = orderedSources
                                .filter { it.url.contains(".m3u8", ignoreCase = true) }
                                .groupingBy { it.balancer ?: "unknown" }
                                .eachCount()

                            Log.d(
                                TAG,
                                "provider_result name=${provider.name} raw=${sources.size} " +
                                    "validUrl=${validSources.size} afterDedup=${filtered.size} " +
                                    "m3u8=$m3u8Sources balancers=$balancerCounts " +
                                    "m3u8ByBalancer=$m3u8ByBalancer " +
                                    "season=${query.season} episode=${query.episode} " +
                                    "elapsedMs=${(System.nanoTime() - startedAt) / 1_000_000}"
                            )
                            if (filtered.isEmpty()) {
                                val status = if (sources.isEmpty()) "empty" else "no_usable_sources"
                                Log.w(
                                    TAG,
                                    "provider_$status name=${provider.name} raw=${sources.size} " +
                                        "validUrl=${validSources.size} season=${query.season} episode=${query.episode}"
                                )
                            }

                            if (filtered.isNotEmpty()) {
                                val event = StreamEvent.Provider(
                                    ProviderEventDto(
                                        name = provider.name,
                                        sources = orderedSources
                                    )
                                )
                                send(event)
                            }
                        } catch (cancelled: kotlinx.coroutines.CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            val timeout = error is SocketTimeoutException
                            Log.w(
                                TAG,
                                "provider_error name=${provider.name} timeout=$timeout " +
                                    "error=${error.javaClass.simpleName} message=${error.message?.take(160)}"
                            )
                        }
                    }
                }
            }
            jobs.awaitAll()
        }

        send(StreamEvent.Complete)
    }

    private fun providerLoggingInterceptor(providerName: String) = Interceptor { chain ->
        val request = chain.request()
        val startedAt = System.nanoTime()
        try {
            val response = chain.proceed(request)
            val elapsedMs = (System.nanoTime() - startedAt) / 1_000_000
            val level = if (response.isSuccessful) Log.DEBUG else Log.WARN
            Log.println(
                level,
                TAG,
                "provider_http name=$providerName method=${request.method} host=${request.url.host} " +
                    "status=${response.code} elapsedMs=$elapsedMs"
            )
            response
        } catch (error: IOException) {
            val timeout = error is SocketTimeoutException
            Log.w(
                TAG,
                "provider_http_error name=$providerName method=${request.method} host=${request.url.host} " +
                    "timeout=$timeout error=${error.javaClass.simpleName}"
            )
            throw error
        }
    }

    private companion object {
        const val TAG = "NativeStreamAggregator"
    }
}

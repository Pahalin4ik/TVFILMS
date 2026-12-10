package com.pavlo.tvfilms.di

import android.content.Context
import com.jakewharton.retrofit2.converter.kotlinx.serialization.asConverterFactory
import com.pavlo.tvfilms.core.config.ApiBaseUrl
import com.pavlo.tvfilms.core.network.SseClient
import com.pavlo.tvfilms.core.player.TvPlayerManager
import com.pavlo.tvfilms.core.storage.AppPreferences
import com.pavlo.tvfilms.data.remote.TmdbApi
import com.pavlo.tvfilms.data.repository.CatalogRepositoryImpl
import com.pavlo.tvfilms.domain.repository.CatalogRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.Interceptor
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

class AppContainer(private val context: Context) {

    val appPreferences by lazy {
        AppPreferences(context)
    }

    private val apiBaseUrl = AtomicReference<HttpUrl?>()

    private val json by lazy {
        Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
        }
    }

    private val okHttpClient by lazy {
        OkHttpClient.Builder()
            .addInterceptor { chain -> routeApiRequest(chain) }
            .addInterceptor(HttpLoggingInterceptor().apply {
                level = HttpLoggingInterceptor.Level.BASIC
            })
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    val sseClient by lazy {
        SseClient(
            baseOkHttpClient = okHttpClient
        )
    }

    val retrofit: Retrofit by lazy {
        val contentType = "application/json".toMediaType()
        Retrofit.Builder()
            .baseUrl("https://api.invalid/")
            .client(okHttpClient)
            .addConverterFactory(json.asConverterFactory(contentType))
            .build()
    }

    suspend fun setApiBaseUrl(baseUrl: String) {
        val normalizedUrl = ApiBaseUrl.normalize(baseUrl)
            ?: throw IllegalArgumentException("Invalid API base URL")
        appPreferences.setApiBaseUrl(normalizedUrl)
        apiBaseUrl.set(normalizedUrl.toHttpUrl())
    }

    private fun routeApiRequest(chain: Interceptor.Chain): okhttp3.Response {
        val request = chain.request()
        if (request.url.host != "api.invalid") {
            return chain.proceed(request)
        }

        val configuredBaseUrl = apiBaseUrl.get() ?: runBlocking(Dispatchers.IO) {
            val savedUrl = appPreferences.apiBaseUrlFlow.first()
            ApiBaseUrl.normalize(savedUrl)
                ?.toHttpUrl()
                ?.also(apiBaseUrl::set)
        } ?: throw IOException("API server is not configured. Set its HTTPS address in Settings.")

        val originalUrl = request.url
        val routedUrl = originalUrl.newBuilder()
            .scheme(configuredBaseUrl.scheme)
            .host(configuredBaseUrl.host)
            .port(configuredBaseUrl.port)
            .encodedPath(configuredBaseUrl.encodedPath + originalUrl.encodedPath.removePrefix("/"))
            .build()
        return chain.proceed(request.newBuilder().url(routedUrl).build())
    }

    val api: TmdbApi by lazy {
        retrofit.create(TmdbApi::class.java)
    }

    val nativeCommentsScraper by lazy {
        com.pavlo.tvfilms.core.network.NativeCommentsScraper(okHttpClient)
    }

    val catalogRepository: CatalogRepository by lazy {
        CatalogRepositoryImpl(api, nativeCommentsScraper)
    }

    fun createPlayerManager(): TvPlayerManager {
        return TvPlayerManager(context)
    }
}

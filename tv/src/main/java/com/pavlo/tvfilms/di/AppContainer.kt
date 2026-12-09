package com.pavlo.tvfilms.di

import android.content.Context
import com.jakewharton.retrofit2.converter.kotlinx.serialization.asConverterFactory
import com.pavlo.tvfilms.core.config.AppConfig
import com.pavlo.tvfilms.core.network.SseClient
import com.pavlo.tvfilms.core.player.TvPlayerManager
import com.pavlo.tvfilms.core.storage.AppPreferences
import com.pavlo.tvfilms.data.remote.TmdbApi
import com.pavlo.tvfilms.data.repository.CatalogRepositoryImpl
import com.pavlo.tvfilms.domain.repository.CatalogRepository
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import java.util.concurrent.TimeUnit

class AppContainer(private val context: Context) {

    val appPreferences by lazy {
        AppPreferences(context)
    }

    private val json by lazy {
        Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
        }
    }

    private val okHttpClient by lazy {
        OkHttpClient.Builder()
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
            .baseUrl(AppConfig.TMDB_API_BASE_URL)
            .client(okHttpClient)
            .addConverterFactory(json.asConverterFactory(contentType))
            .build()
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

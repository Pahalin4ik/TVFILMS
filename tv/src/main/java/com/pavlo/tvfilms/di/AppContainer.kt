package com.pavlo.tvfilms.di

import android.content.Context
import com.jakewharton.retrofit2.converter.kotlinx.serialization.asConverterFactory
import com.pavlo.tvfilms.core.network.AuthInterceptor
import com.pavlo.tvfilms.core.network.SseClient
import com.pavlo.tvfilms.core.player.TvPlayerManager
import com.pavlo.tvfilms.core.storage.AppPreferences
import com.pavlo.tvfilms.data.remote.UaFilmsApi
import com.pavlo.tvfilms.data.repository.CatalogRepositoryImpl
import com.pavlo.tvfilms.domain.repository.CatalogRepository
import kotlinx.serialization.json.Json
import okhttp3.Cache
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import java.io.File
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
        val cacheDir = File(context.cacheDir, "http_cache")
        val cache = Cache(cacheDir, 20L * 1024 * 1024) // 20 MB HTTP кешу

        OkHttpClient.Builder()
            .cache(cache)
            .addInterceptor(AuthInterceptor(appPreferences))
            .addInterceptor(HttpLoggingInterceptor().apply {
                level = HttpLoggingInterceptor.Level.BASIC
            })
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    val sseClient by lazy {
        SseClient(
            baseOkHttpClient = okHttpClient,
            appPreferences = appPreferences,
            json = json
        )
    }

    val retrofit: Retrofit by lazy {
        val contentType = "application/json".toMediaType()
        Retrofit.Builder()
            .baseUrl("https://films.aartzz.pp.ua/")
            .client(okHttpClient)
            .addConverterFactory(json.asConverterFactory(contentType))
            .build()
    }

    val api: UaFilmsApi by lazy {
        retrofit.create(UaFilmsApi::class.java)
    }

    val catalogRepository: CatalogRepository by lazy {
        CatalogRepositoryImpl(api)
    }

    fun createPlayerManager(): TvPlayerManager {
        return TvPlayerManager(context)
    }
}

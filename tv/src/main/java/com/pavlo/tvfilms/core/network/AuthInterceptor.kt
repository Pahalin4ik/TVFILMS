package com.pavlo.tvfilms.core.network

import com.pavlo.tvfilms.core.storage.AppPreferences
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.Response

class AuthInterceptor(
    private val appPreferences: AppPreferences
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val originalRequest = chain.request()

        val apiKey = runBlocking {
            appPreferences.apiKeyFlow.firstOrNull()
        }

        val requestBuilder = originalRequest.newBuilder()

        if (!apiKey.isNullOrBlank()) {
            requestBuilder.header("x-api-key", apiKey)
        }

        // Завжди передаємо коректний User-Agent
        requestBuilder.header("User-Agent", "UAFilms-AndroidTV/1.0")

        return chain.proceed(requestBuilder.build())
    }
}

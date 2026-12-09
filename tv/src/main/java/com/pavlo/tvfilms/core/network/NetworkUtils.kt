package com.pavlo.tvfilms.core.network

import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import retrofit2.HttpException

fun Throwable.toUserFriendlyMessage(fallback: String = "Не вдалося завантажити дані"): String {
    return when (this) {
        is UnknownHostException -> "Відсутнє підключення до інтернету або сервер недоступний"
        is ConnectException -> "Не вдалося з'єднатися з сервером. Перевірте мережеве з'єднання"
        is SocketTimeoutException -> "Час очікування відповіді від сервера вичерпано. Спробуйте ще раз"
        is IOException -> "Помилка мережі. Перевірте підключення до інтернету"
        is HttpException -> when (code()) {
            429 -> "Сервер тимчасово обмежує запити. Спробуйте пізніше"
            500, 502, 503, 504 -> "Сервер тимчасово недоступний (HTTP ${code()}). Спробуйте ще раз"
            else -> "Помилка сервера (HTTP ${code()})"
        }
        else -> localizedMessage?.ifBlank { null } ?: fallback
    }
}

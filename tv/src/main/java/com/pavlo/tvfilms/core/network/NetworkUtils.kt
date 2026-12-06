package com.pavlo.tvfilms.core.network

import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

fun Throwable.toUserFriendlyMessage(fallback: String = "Не вдалося завантажити дані"): String {
    return when (this) {
        is UnknownHostException -> "Відсутнє підключення до інтернету або сервер недоступний"
        is ConnectException -> "Не вдалося з'єднатися з сервером. Перевірте мережеве з'єднання"
        is SocketTimeoutException -> "Час очікування відповіді від сервера вичерпано. Спробуйте ще раз"
        is IOException -> "Помилка мережі. Перевірте підключення до інтернету"
        else -> localizedMessage?.ifBlank { null } ?: fallback
    }
}

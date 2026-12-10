package com.pavlo.tvfilms.core.config

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

object ApiBaseUrl {
    fun normalize(value: String): String? {
        val input = value.trim()
        if (input.length > 2048) return null
        val url = input.toHttpUrlOrNull() ?: return null
        if (url.scheme != "https" || url.host.isBlank()) return null
        if (url.username.isNotEmpty() || url.password.isNotEmpty()) return null
        if (url.query != null || url.fragment != null) return null

        val path = url.encodedPath.trimEnd('/') + "/"
        return url.newBuilder().encodedPath(path).build().toString()
    }
}

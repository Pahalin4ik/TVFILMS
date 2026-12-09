package com.pavlo.tvfilms.core.provider

import java.util.Locale

object StreamBalancer {
    private val displayNames = mapOf(
        "ashdi" to "Ashdi",
        "tortuga" to "Tortuga",
        "wormhole" to "Wormhole",
        "hdvb" to "HDVBua",
        "hdvbua" to "HDVBua",
        "moon" to "MoonAnime",
        "moonanime" to "MoonAnime",
        "dawn" to "MoonAnime",
        "franko" to "Franko",
        "bamboo" to "BambooUA",
        "bambooua" to "BambooUA",
        "bunny" to "BunnyCDN",
        "bunnycdn" to "BunnyCDN",
        "aniworld" to "AniWorld",
        "zetvideo" to "ZetVideo",
        "uakino-ax" to "UaKinoAX",
        "ufdub" to "UFDUB",
        "unimay" to "Unimay",
        "sniplyo" to "Sniplyo"
    )

    fun normalize(name: String?): String? {
        val value = name?.trim()?.takeIf(String::isNotEmpty) ?: return null
        val key = value.lowercase(Locale.ROOT)
        if (key == "fenix") return null
        displayNames[key]?.let { return it }
        if (key.startsWith("uakino-ax-")) return "UaKinoAX"
        return value.replaceFirstChar { it.titlecase(Locale.ROOT) }
    }

    fun detect(url: String): String? {
        val value = url.lowercase(Locale.ROOT)
        return when {
            "hdvb" in value || "vidcache" in value -> "HDVBua"
            "ashdi" in value || "0yql3tj" in value || "oyql3tj" in value -> "Ashdi"
            "tortuga" in value -> "Tortuga"
            "wormhole" in value -> "Wormhole"
            "moonanime" in value || "mooncdn" in value || "s.moonanime" in value -> "MoonAnime"
            "franko" in value || "factorios.live" in value || "uacdn.online" in value -> "Franko"
            "bamboo" in value || "bambooua" in value -> "BambooUA"
            "bunny" in value || "b-cdn.net" in value || "mediadelivery.net" in value -> "BunnyCDN"
            "aniworld" in value || "/catalog/episode/" in value -> "AniWorld"
            "zetvideo" in value -> "ZetVideo"
            "ufdub" in value -> "UFDUB"
            "unimay" in value -> "Unimay"
            "sniplyo" in value || "creavio" in value -> "Sniplyo"
            else -> null
        }
    }

    fun sortKey(name: String?): String =
        normalize(name)?.lowercase(Locale.ROOT) ?: "\uFFFF"
}

package com.pavlo.tvfilms.data.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class StreamSourceStudioDto(
    @SerialName("name") val name: String? = null,
    @SerialName("logoUrl") val logoUrl: String? = null
)

@Serializable
data class StreamSourceProviderDto(
    @SerialName("id") val id: String? = null,
    @SerialName("name") val name: String? = null
)

@Serializable
data class OmssSubtitleDto(
    @SerialName("id") val id: String? = null,
    @SerialName("label") val label: String? = null,
    @SerialName("language") val language: String? = null,
    @SerialName("format") val format: String? = null, // vtt, srt, ass
    @SerialName("url") val url: String? = null
)

@Serializable
data class StreamSourceDto(
    @SerialName("id") val id: String? = null,
    @SerialName("quality") val quality: String? = null,
    @SerialName("url") val url: String,
    @SerialName("headers") val headers: Map<String, String>? = null,
    @SerialName("voice") val voice: String? = null,
    @SerialName("audioTracks") val audioTracks: List<String> = emptyList(),
    @SerialName("sharedVideo") val sharedVideo: Boolean = false,
    @SerialName("studio") val studio: StreamSourceStudioDto? = null,
    @SerialName("provider") val provider: StreamSourceProviderDto? = null,
    @SerialName("balancer") val balancer: String? = null,
    @SerialName("season") val season: Int? = null,
    @SerialName("episode") val episode: Int? = null,
    @SerialName("type") val type: String? = null
)

@Serializable
data class ProviderEventDto(
    @SerialName("name") val name: String,
    @SerialName("sources") val sources: List<StreamSourceDto> = emptyList(),
    @SerialName("subtitles") val subtitles: List<OmssSubtitleDto> = emptyList(),
    @SerialName("duration") val duration: Long? = null
)

sealed interface StreamEvent {
    data class Provider(val data: ProviderEventDto) : StreamEvent
    object Complete : StreamEvent
    data class Error(val throwable: Throwable) : StreamEvent
}

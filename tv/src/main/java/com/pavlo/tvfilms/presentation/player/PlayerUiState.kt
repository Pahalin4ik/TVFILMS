package com.pavlo.tvfilms.presentation.player

import com.pavlo.tvfilms.core.provider.StreamBalancer
import com.pavlo.tvfilms.core.player.TrackInfo
import com.pavlo.tvfilms.data.remote.dto.OmssSubtitleDto
import com.pavlo.tvfilms.data.remote.dto.StreamSourceDto

data class ProviderOption(
    val providerName: String,
    val source: StreamSourceDto,
    val selectedAudioTrackName: String? = null
) {
    val balancerName: String
        get() = StreamBalancer.normalize(source.balancer)
            ?: StreamBalancer.detect(source.url)
            ?: "Прямий потік"

    val voiceName: String
        get() {
            val rawName = (if (source.sharedVideo) selectedAudioTrackName else null)
                ?: source.studio?.name
                ?: source.audioTracks.firstOrNull()
                ?: source.voice
            return cleanStudioName(rawName)
        }

    val displayTitle: String
        get() = voiceName
}

private fun cleanStudioName(rawName: String?): String {
    if (rawName.isNullOrBlank()) return "Озвучення"
    var cleaned = rawName.trim()
        .replace("&#124;", "|")
        .replace("&amp;", "&", ignoreCase = true)
        .replace("&quot;", "\"", ignoreCase = true)
        .replace(Regex("&#0?39;"), "'")
        .replace("&nbsp;", " ", ignoreCase = true)
        .trim()

    Regex("^Ukrainian\\s*\\((.*)\\)$", RegexOption.IGNORE_CASE)
        .matchEntire(cleaned)
        ?.groupValues
        ?.getOrNull(1)
        ?.let { cleaned = it.trim() }

    cleaned = cleaned.replace(Regex("\\[[^\\]]+\\]"), "").trim()
    if ('|' in cleaned) cleaned = cleaned.substringAfterLast('|').trim()
    cleaned = cleaned.replace(
        Regex(
            "^(багатоголосий|двоголосий|одноголосий|професійний|аматорський)\\s+" +
                "(закадровий|дубльований|дубляж)?\\s*[:-]?\\s*",
            RegexOption.IGNORE_CASE
        ),
        ""
    ).trim()
    if (
        cleaned.matches(Regex("^\\d+\\s*(?:-?(?:й|ий|ій)?\\s*)?сезон.*$", RegexOption.IGNORE_CASE)) ||
        cleaned.matches(Regex("^сезон\\s*\\d+.*$", RegexOption.IGNORE_CASE))
    ) {
        return "Озвучення"
    }
    if (cleaned.isBlank() || cleaned.equals("не визначено", ignoreCase = true) ||
        cleaned.equals("default", ignoreCase = true)
    ) {
        return "Невідома студія"
    }
    return cleaned
}

enum class PlayerMenuType {
    NONE,
    SETTINGS,
    QUALITY,
    SUBTITLES
}

data class PlayerUiState(
    val title: String = "",
    val isSeries: Boolean = false,
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    val isLoading: Boolean = false,
    val isMuted: Boolean = false,
    val isPlaying: Boolean = true,
    val isControlsVisible: Boolean = false,
    val isTimelineFocused: Boolean = false,
    val activeMenu: PlayerMenuType = PlayerMenuType.NONE,
    val currentPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val activeSource: StreamSourceDto? = null,
    val availableSources: List<ProviderOption> = emptyList(),
    val apiSubtitles: List<OmssSubtitleDto> = emptyList(),
    val audioTracks: List<TrackInfo> = emptyList(),
    val subtitleTracks: List<TrackInfo> = emptyList(),
    val areSubtitlesEnabled: Boolean = false,
    val hasSubtitles: Boolean = false,
    val currentQualityLabel: String = "Авто",
    val errorMessage: String? = null
)
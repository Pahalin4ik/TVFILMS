package com.pavlo.tvfilms.core.player

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import com.pavlo.tvfilms.data.remote.dto.OmssSubtitleDto

data class TrackInfo(
    val id: String,
    val name: String,
    val language: String? = null,
    val isSelected: Boolean = false,
    val trackGroupIndex: Int = 0,
    val trackIndex: Int = 0
)

@OptIn(UnstableApi::class)
class TvPlayerManager(
    private val context: Context
) {
    private var exoPlayer: ExoPlayer? = null
    private val trackSelector = DefaultTrackSelector(context)

    fun getPlayer(): ExoPlayer {
        return exoPlayer ?: createPlayer().also { exoPlayer = it }
    }

    private fun createPlayer(): ExoPlayer {
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ 15_000,
                /* maxBufferMs = */ 60_000,
                /* bufferForPlaybackMs = */ 2_500,
                /* bufferForPlaybackAfterRebufferMs = */ 5_000
            )
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

        trackSelector.setParameters(
            trackSelector.buildUponParameters()
                .setPreferredAudioLanguage("uk")
                .setPreferredTextLanguage("uk")
                .setSelectUndeterminedTextLanguage(false)
        )

        return ExoPlayer.Builder(context)
            .setTrackSelector(trackSelector)
            .setLoadControl(loadControl)
            .setSeekForwardIncrementMs(15_000)
            .setSeekBackIncrementMs(15_000)
            .build()
    }

    fun playStream(
        url: String,
        headers: Map<String, String>? = null,
        subtitles: List<OmssSubtitleDto> = emptyList(),
        startPositionMs: Long = 0L
    ) {
        val player = getPlayer()

        val httpDataSourceFactory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setUserAgent("UAFilms-Player/1.0")

        if (!headers.isNullOrEmpty()) {
            httpDataSourceFactory.setDefaultRequestProperties(headers)
        }

        val subtitleConfigs = subtitles.map { sub ->
            val mimeType = when (sub.format?.lowercase()) {
                "vtt" -> MimeTypes.TEXT_VTT
                "ass", "ssa" -> MimeTypes.TEXT_SSA
                else -> MimeTypes.APPLICATION_SUBRIP
            }
            MediaItem.SubtitleConfiguration.Builder(Uri.parse(sub.url))
                .setMimeType(mimeType)
                .setLanguage(sub.language?.ifBlank { "uk" })
                .setLabel(sub.label?.ifBlank { sub.language })
                .build()
        }

        val mediaItem = MediaItem.Builder()
            .setUri(url)
            .setSubtitleConfigurations(subtitleConfigs)
            .build()

        val mediaSource = HlsMediaSource.Factory(httpDataSourceFactory)
            .createMediaSource(mediaItem)

        player.setMediaSource(mediaSource)
        if (startPositionMs > 0L) {
            player.seekTo(startPositionMs)
        }
        player.prepare()
        player.playWhenReady = true
    }

    // Отримання доступних аудіодоріжок
    fun getAudioTracks(): List<TrackInfo> {
        val player = getPlayer()
        val currentTracks = player.currentTracks
        val result = mutableListOf<TrackInfo>()

        for (groupIndex in 0 until currentTracks.groups.size) {
            val group = currentTracks.groups[groupIndex]
            if (group.type == C.TRACK_TYPE_AUDIO) {
                for (trackIndex in 0 until group.length) {
                    val format = group.getTrackFormat(trackIndex)
                    val isSelected = group.isTrackSelected(trackIndex)
                    val label = format.label ?: format.language ?: "Доріжка ${trackIndex + 1}"
                    result.add(
                        TrackInfo(
                            id = "$groupIndex-$trackIndex",
                            name = label,
                            language = format.language,
                            isSelected = isSelected,
                            trackGroupIndex = groupIndex,
                            trackIndex = trackIndex
                        )
                    )
                }
            }
        }
        return result
    }

    // Вибір аудіодоріжки за об'єктом TrackInfo
    fun selectAudioTrack(track: TrackInfo) {
        val player = getPlayer()
        val currentTracks = player.currentTracks
        if (track.trackGroupIndex < currentTracks.groups.size) {
            val group = currentTracks.groups[track.trackGroupIndex]
            player.trackSelectionParameters = player.trackSelectionParameters
                .buildUpon()
                .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, track.trackIndex))
                .build()
        }
    }

    // Вибір аудіодоріжки за назвою озвучки (для sharedVideo = true, наприклад Fenix)
    fun selectAudioTrackByName(voiceName: String): Boolean {
        val match = getAudioTracks().firstOrNull {
            it.name.equals(voiceName, ignoreCase = true)
        } ?: return false
        selectAudioTrack(match)
        return true
    }

    // Отримання субтитрів
    fun getSubtitleTracks(): List<TrackInfo> {
        val player = getPlayer()
        val currentTracks = player.currentTracks
        val result = mutableListOf<TrackInfo>()

        for (groupIndex in 0 until currentTracks.groups.size) {
            val group = currentTracks.groups[groupIndex]
            if (group.type == C.TRACK_TYPE_TEXT) {
                for (trackIndex in 0 until group.length) {
                    val format = group.getTrackFormat(trackIndex)
                    val isSelected = group.isTrackSelected(trackIndex)
                    val label = format.label ?: format.language ?: "Субтитри ${trackIndex + 1}"
                    result.add(
                        TrackInfo(
                            id = "$groupIndex-$trackIndex",
                            name = label,
                            language = format.language,
                            isSelected = isSelected,
                            trackGroupIndex = groupIndex,
                            trackIndex = trackIndex
                        )
                    )
                }
            }
        }
        return result
    }

    // Увімкнення / вимкнення субтитрів
    fun setSubtitlesEnabled(enabled: Boolean, track: TrackInfo? = null) {
        val player = getPlayer()
        val builder = player.trackSelectionParameters.buildUpon()

        if (!enabled) {
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
        } else {
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            if (track != null) {
                val group = player.currentTracks.groups.getOrNull(track.trackGroupIndex)
                if (group != null) {
                    builder.setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, track.trackIndex))
                }
            }
        }
        player.trackSelectionParameters = builder.build()
    }

    // Вибір якості відео (за максимальною висотою, напр. 1080, 720 або Int.MAX_VALUE для Auto)
    fun setVideoQuality(maxHeight: Int) {
        val player = getPlayer()
        val builder = player.trackSelectionParameters.buildUpon()
        if (maxHeight == Int.MAX_VALUE) {
            builder.clearVideoSizeConstraints()
        } else {
            builder.setMaxVideoSize(Int.MAX_VALUE, maxHeight)
        }
        player.trackSelectionParameters = builder.build()
    }

    private var previousVolume: Float = 1.0f

    fun mute() {
        val player = getPlayer()
        if (player.volume > 0f) {
            previousVolume = player.volume
        }
        player.volume = 0f
    }

    fun unmute() {
        val player = getPlayer()
        player.volume = if (previousVolume > 0f) previousVolume else 1.0f
    }

    fun toggleMute() {
        val player = getPlayer()
        if (player.volume > 0f) {
            mute()
        } else {
            unmute()
        }
    }
    // Додайте цей метод у TvPlayerManager.kt поруч із setSubtitlesEnabled:
    // 2. У TvPlayerManager.kt (applySavedSubtitlePreference):
    fun applySavedSubtitlePreference(pref: String?) {
        val player = getPlayer()
        val builder = player.trackSelectionParameters.buildUpon()

        when {
            pref == "off" -> {
                builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            }
            pref == "on" -> {
                // Користувач вмикав субтитри без коду мови — дозволяємо плеєру обрати першу доступну доріжку (пріоритет uk)
                builder
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                    .setPreferredTextLanguage("uk")
                    .setSelectUndeterminedTextLanguage(true)
            }
            !pref.isNullOrBlank() -> {
                builder
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                    .setPreferredTextLanguage(pref)
                    .setSelectUndeterminedTextLanguage(true)
            }
        }

        player.trackSelectionParameters = builder.build()
    }
    fun release() {
        exoPlayer?.stop()
        exoPlayer?.release()
        exoPlayer = null
    }
}
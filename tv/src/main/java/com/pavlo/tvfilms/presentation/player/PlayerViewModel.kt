package com.pavlo.tvfilms.presentation.player

import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import com.pavlo.tvfilms.core.network.SseClient
import com.pavlo.tvfilms.core.player.TrackInfo
import com.pavlo.tvfilms.core.player.TvPlayerManager
import com.pavlo.tvfilms.core.storage.AppPreferences
import com.pavlo.tvfilms.data.remote.dto.StreamEvent
import com.pavlo.tvfilms.data.remote.dto.StreamSourceDto
import com.pavlo.tvfilms.domain.model.ContinueWatchingItem
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.firstOrNull

class PlayerViewModel(
    private val playerManager: TvPlayerManager,
    private val sseClient: SseClient,
    private val appPreferences: AppPreferences,
    private val movieId: String,
    private val title: String = "",
    private val posterUrl: String? = null,
    private val isSeries: Boolean = false,
    private val originalSeason: Int? = null,
    private val originalEpisode: Int? = null,
    private val season: Int? = null,
    private val episode: Int? = null,
    private val lastSeason: Int? = null,
    private val lastEpisode: Int? = null,
    private val initialSource: StreamSourceDto? = null,
    private val initialAudioTrackName: String? = null,
    private val initialPositionMs: Long = 0L
) : ViewModel() {

    private val _uiState = MutableStateFlow(PlayerUiState())
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    val exoPlayer = playerManager.getPlayer()
    private var progressJob: Job? = null
    private var hideControlsJob: Job? = null
    private var seekDebounceJob: Job? = null
    private var sseJob: Job? = null
    private var pendingAudioTrackName: String? = initialAudioTrackName
    private var currentAudioTrackName: String? = initialAudioTrackName
    private var pendingSeekPositionMs: Long? = null
    private var isReleased = false
    private var ticksCounter = 0
    private var lastSeekTimestampMs = 0L
    private var currentOriginalSeason: Int? = originalSeason ?: season
    private var currentOriginalEpisode: Int? = originalEpisode ?: episode
    private var currentLastEpisode: Int? = lastEpisode

    init {
        _uiState.update {
            it.copy(
                title = title,
                isSeries = isSeries,
                seasonNumber = currentOriginalSeason,
                episodeNumber = currentOriginalEpisode
            )
        }
        viewModelScope.launch {
            val savedSubPref = appPreferences.subtitlePreferenceFlow.firstOrNull()
            playerManager.applySavedSubtitlePreference(savedSubPref)
        }
        setupPlayerListener()
        initialSource?.let {
            playSource(it, initialStartPositionMs = initialPositionMs)
        }
        if (initialSource == null) {
            startSseStream()
        }
        startProgressTracker()
    }

    private fun resolveNextEpisodeCoordinates(
        currentSeason: Int,
        currentEpisode: Int
    ): Pair<Int, Int>? {
        val maxEp = currentLastEpisode
        if (maxEp != null && maxEp > 0) {
            if (currentEpisode < maxEp) {
                return currentSeason to (currentEpisode + 1)
            }
            val nextSeason = currentSeason + 1
            return if (lastSeason != null && nextSeason <= lastSeason) {
                nextSeason to 1
            } else {
                null
            }
        }
        return currentSeason to (currentEpisode + 1)
    }

    private fun setupPlayerListener() {
        exoPlayer.addListener(
            object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    if (isReleased) return
                    _uiState.update { it.copy(isPlaying = isPlaying) }
                    if (isPlaying && _uiState.value.isControlsVisible) {
                        scheduleHideControls()
                    } else if (!isPlaying) {
                        hideControlsJob?.cancel()
                        persistProgress()
                    }
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (isReleased) return
                    val isLoading = playbackState == Player.STATE_BUFFERING
                    val duration = if (exoPlayer.duration > 0) exoPlayer.duration else 0L
                    _uiState.update {
                        it.copy(isLoading = isLoading, durationMs = duration)
                    }
                    if (playbackState == Player.STATE_ENDED) {
                        persistProgress()
                        if (isSeries) {
                            skipNext()
                        }
                    }
                }

                override fun onTracksChanged(tracks: Tracks) {
                    if (isReleased) return
                    val targetAudio = pendingAudioTrackName
                    if (!targetAudio.isNullOrBlank()) {
                        if (playerManager.selectAudioTrackByName(targetAudio)) {
                            pendingAudioTrackName = null
                        }
                    }

                    val audios = playerManager.getAudioTracks()
                    val subs = playerManager.getSubtitleTracks()
                    val hasActiveSub = subs.any { it.isSelected }
                    val hasAnySub = subs.isNotEmpty() || _uiState.value.apiSubtitles.isNotEmpty()
                    _uiState.update {
                        it.copy(
                            audioTracks = audios,
                            subtitleTracks = subs,
                            areSubtitlesEnabled = hasActiveSub,
                            hasSubtitles = hasAnySub,
                        )
                    }
                }
            },
        )
    }

    private fun startSseStream(
        targetSeason: Int? = season,
        targetEpisode: Int? = episode,
        overrideInitialSource: Boolean = false
    ) {
        val cleanId = movieId.removePrefix("tv_").removePrefix("movie_")
        sseJob?.cancel()
        sseJob = viewModelScope.launch {
            val hasInitSource = if (overrideInitialSource) false else (initialSource != null)
            if (!hasInitSource) {
                _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            }
            var isFirstSourceStarted = hasInitSource

            sseClient.streamSources(cleanId, targetSeason, targetEpisode)
                .catch { throwable ->
                    if (!isFirstSourceStarted) {
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                errorMessage = throwable.localizedMessage ?: "Помилка завантаження джерел",
                            )
                        }
                    }
                }
                .collect { event ->
                    if (isReleased) return@collect
                    when (event) {
                        is StreamEvent.Provider -> {
                            val provider = event.data
                            val newOptions = provider.sources.flatMap { source ->
                                val resolvedProviderName = source.provider?.name?.takeIf { it.isNotBlank() }
                                    ?: provider.name
                                if (source.sharedVideo && source.audioTracks.isNotEmpty()) {
                                    source.audioTracks.map { trackName ->
                                        ProviderOption(
                                            providerName = resolvedProviderName,
                                            source = source,
                                            selectedAudioTrackName = trackName,
                                        )
                                    }
                                } else {
                                    listOf(
                                        ProviderOption(
                                            providerName = resolvedProviderName,
                                            source = source,
                                            selectedAudioTrackName = source.audioTracks.firstOrNull()
                                        ),
                                    )
                                }
                            }

                            _uiState.update { current ->
                                val updatedSubs = current.apiSubtitles + provider.subtitles
                                val hasAnySub = updatedSubs.isNotEmpty() || current.subtitleTracks.isNotEmpty()
                                current.copy(
                                    availableSources = current.availableSources + newOptions,
                                    apiSubtitles = updatedSubs,
                                    hasSubtitles = hasAnySub,
                                )
                            }

                            if (!isFirstSourceStarted && provider.sources.isNotEmpty()) {
                                val firstSource = provider.sources.first()
                                isFirstSourceStarted = true
                                playSource(
                                    firstSource,
                                    initialStartPositionMs = if (overrideInitialSource) 0L else initialPositionMs
                                )
                            }
                        }

                        is StreamEvent.Complete -> {
                            if (!isFirstSourceStarted) {
                                _uiState.update {
                                    it.copy(
                                        isLoading = false,
                                        errorMessage = "Джерел для відтворення не знайдено",
                                    )
                                }
                            }
                        }

                        is StreamEvent.Error -> {
                            if (!isFirstSourceStarted) {
                                _uiState.update {
                                    it.copy(
                                        isLoading = false,
                                        errorMessage = event.throwable.localizedMessage ?: "Помилка завантаження джерел",
                                    )
                                }
                            }
                        }
                    }
                }
        }
    }

    fun playSource(
        source: StreamSourceDto,
        keepPosition: Boolean = false,
        audioTrackName: String? = null,
        initialStartPositionMs: Long = 0L
    ) {
        if (isReleased) return
        sseJob?.cancel()
        sseJob = null
        seekDebounceJob?.cancel()
        pendingSeekPositionMs = null
        val startPos = when {
            keepPosition -> exoPlayer.currentPosition.coerceAtLeast(0L)
            initialStartPositionMs > 0L -> initialStartPositionMs
            else -> 0L
        }
        if (audioTrackName != null) {
            pendingAudioTrackName = audioTrackName
            currentAudioTrackName = audioTrackName
        } else if (!keepPosition) {
            currentAudioTrackName = source.audioTracks.firstOrNull()
        }
        _uiState.update {
            it.copy(
                activeSource = source,
                isLoading = true,
                activeMenu = PlayerMenuType.NONE
            )
        }
        playerManager.playStream(
            url = source.url,
            headers = source.headers,
            subtitles = _uiState.value.apiSubtitles,
            startPositionMs = startPos
        )
    }

    fun togglePlayPause() {
        if (isReleased) return
        if (exoPlayer.isPlaying) {
            exoPlayer.pause()
        } else {
            exoPlayer.play()
        }
        showControls()
    }

    fun seekBy(deltaMs: Long) {
        if (isReleased) return
        lastSeekTimestampMs = SystemClock.elapsedRealtime()
        val duration = if (exoPlayer.duration > 0) exoPlayer.duration else Long.MAX_VALUE
        val basePosition = pendingSeekPositionMs ?: exoPlayer.currentPosition
        val target = (basePosition + deltaMs).coerceIn(0L, duration)
        pendingSeekPositionMs = target

        _uiState.update { it.copy(currentPositionMs = target, isControlsVisible = true) }
        scheduleHideControls()

        seekDebounceJob?.cancel()
        seekDebounceJob = viewModelScope.launch {
            delay(350L)
            val finalTarget = pendingSeekPositionMs ?: return@launch
            pendingSeekPositionMs = null
            lastSeekTimestampMs = SystemClock.elapsedRealtime()
            exoPlayer.seekTo(finalTarget)
            scheduleHideControls()
        }
    }

    fun skipPrevious() {
        if (isReleased) return
        seekDebounceJob?.cancel()
        pendingSeekPositionMs = null
        val position = exoPlayer.currentPosition.coerceAtLeast(0L)

        val currentEp = currentOriginalEpisode ?: 1
        val hasPreviousEpisode = isSeries && currentEp > 1

        if (position < 5_000L && hasPreviousEpisode) {
            val prevEp = currentEp - 1
            playEpisode(currentOriginalSeason ?: 1, prevEp)
        } else {
            lastSeekTimestampMs = SystemClock.elapsedRealtime()
            exoPlayer.seekTo(0L)
            _uiState.update { it.copy(currentPositionMs = 0L) }
            showControls()
        }
    }

    fun skipNext() {
        if (isReleased) return
        seekDebounceJob?.cancel()
        pendingSeekPositionMs = null
        val duration = if (exoPlayer.duration > 0) exoPlayer.duration else 0L

        if (isSeries) {
            val currentSeason = currentOriginalSeason ?: 1
            val currentEp = currentOriginalEpisode ?: 1
            val nextCoords = resolveNextEpisodeCoordinates(currentSeason, currentEp)
            if (nextCoords != null) {
                playEpisode(nextCoords.first, nextCoords.second)
                return
            }
        }

        lastSeekTimestampMs = SystemClock.elapsedRealtime()
        if (duration > 0L) {
            exoPlayer.seekTo(duration)
            _uiState.update { it.copy(currentPositionMs = duration) }
        } else {
            exoPlayer.seekTo(0L)
            _uiState.update { it.copy(currentPositionMs = 0L) }
        }
        showControls()
    }

    private fun playEpisode(seasonNum: Int, epNum: Int) {
        if (isReleased) return

        if (seasonNum != currentOriginalSeason) {
            currentLastEpisode = null
        }
        currentOriginalSeason = seasonNum
        currentOriginalEpisode = epNum

        val (apiSeason, apiEpisode) = resolveStreamCoordinates(movieId, seasonNum, epNum)

        sseJob?.cancel()
        seekDebounceJob?.cancel()
        pendingSeekPositionMs = null
        runCatching {
            exoPlayer.playWhenReady = false
            exoPlayer.stop()
            exoPlayer.clearMediaItems()
            exoPlayer.seekTo(0L)
        }

        _uiState.update {
            it.copy(
                title = title,
                isSeries = isSeries,
                seasonNumber = currentOriginalSeason,
                episodeNumber = currentOriginalEpisode,
                activeSource = null,
                availableSources = emptyList(),
                isLoading = true,
                currentPositionMs = 0L,
                durationMs = 0L,
                errorMessage = null,
                activeMenu = PlayerMenuType.NONE
            )
        }

        persistProgress()

        startSseStream(targetSeason = apiSeason, targetEpisode = apiEpisode, overrideInitialSource = true)
        showControls()
    }

    private fun resolveStreamCoordinates(
        rawMediaId: String,
        season: Int?,
        episode: Int?
    ): Pair<Int?, Int?> {
        val cleanId = rawMediaId.removePrefix("tv_").removePrefix("movie_")
        if (cleanId != "45790" || season == null || episode == null) {
            return season to episode
        }

        return when {
            season == 2 && episode > 24 -> 3 to (episode - 24)
            season >= 3 -> (season + 1) to episode
            else -> season to episode
        }
    }

    fun setTimelineFocused(focused: Boolean) {
        _uiState.update { it.copy(isTimelineFocused = focused) }
        if (focused) {
            hideControlsJob?.cancel()
            _uiState.update { it.copy(isControlsVisible = true) }
        } else {
            scheduleHideControls()
        }
    }

    private fun scheduleHideControls() {
        hideControlsJob?.cancel()
        if (isReleased || !exoPlayer.isPlaying) return
        if (_uiState.value.isTimelineFocused || _uiState.value.activeMenu != PlayerMenuType.NONE || pendingSeekPositionMs != null) return

        hideControlsJob = viewModelScope.launch {
            delay(5.seconds)
            val elapsedSinceSeek = SystemClock.elapsedRealtime() - lastSeekTimestampMs
            if (
                !isReleased &&
                _uiState.value.activeMenu == PlayerMenuType.NONE &&
                !_uiState.value.isTimelineFocused &&
                pendingSeekPositionMs == null &&
                exoPlayer.isPlaying &&
                elapsedSinceSeek >= 4_800L
            ) {
                _uiState.update {
                    it.copy(
                        isControlsVisible = false,
                        isTimelineFocused = false
                    )
                }
            }
        }
    }

    fun selectQuality(label: String, maxHeight: Int) {
        if (isReleased) return
        playerManager.setVideoQuality(maxHeight)
        _uiState.update { it.copy(currentQualityLabel = label, activeMenu = PlayerMenuType.NONE) }
        showControls()
    }

    fun toggleSubtitles() {
        if (isReleased || !_uiState.value.hasSubtitles) return
        val willEnable = !_uiState.value.areSubtitlesEnabled
        playerManager.setSubtitlesEnabled(willEnable)
        _uiState.update { it.copy(areSubtitlesEnabled = willEnable) }
        showControls()
    }

    @Suppress("unused")
    fun toggleMute() {
        if (isReleased) return
        playerManager.toggleMute()
        _uiState.update { it.copy(isMuted = !it.isMuted) }
    }

    fun selectSubtitleTrack(track: TrackInfo) {
        if (isReleased) return
        playerManager.setSubtitlesEnabled(enabled = true, track = track)
        _uiState.update { it.copy(areSubtitlesEnabled = true, activeMenu = PlayerMenuType.NONE) }
        viewModelScope.launch {
            val langToSave = track.language?.takeIf { it.isNotBlank() } ?: "on"
            appPreferences.saveSubtitlePreference(langToSave)
        }
        showControls()
    }

    fun openMenu(menu: PlayerMenuType) {
        _uiState.update { current ->
            current.copy(activeMenu = if (current.activeMenu == menu) PlayerMenuType.NONE else menu)
        }
        showControls()
    }

    fun closeMenu() {
        _uiState.update { it.copy(activeMenu = PlayerMenuType.NONE) }
        showControls()
    }

    fun showControls() {
        if (isReleased) return
        _uiState.update { it.copy(isControlsVisible = true) }
        scheduleHideControls()
    }

    fun hideControls() {
        hideControlsJob?.cancel()
        _uiState.update {
            it.copy(
                isControlsVisible = false,
                activeMenu = PlayerMenuType.NONE,
                isTimelineFocused = false
            )
        }
    }

    private fun startProgressTracker() {
        progressJob?.cancel()
        progressJob = viewModelScope.launch {
            while (isActive && !isReleased) {
                if (exoPlayer.isPlaying && pendingSeekPositionMs == null) {
                    val current = exoPlayer.currentPosition.coerceAtLeast(0L)
                    val duration = if (exoPlayer.duration > 0) exoPlayer.duration else 0L
                    _uiState.update {
                        it.copy(currentPositionMs = current, durationMs = duration)
                    }
                    ticksCounter++
                    if (ticksCounter >= 15) {
                        ticksCounter = 0
                        persistProgress()
                    }
                }
                delay(1.seconds)
            }
        }
    }

    private fun persistProgress() {
        if (title.isBlank()) return
        val duration = if (exoPlayer.duration > 0L) exoPlayer.duration else _uiState.value.durationMs
        val position = (pendingSeekPositionMs ?: exoPlayer.currentPosition).coerceAtLeast(0L)
        if (duration <= 0L) return

        val activeSource = _uiState.value.activeSource
        val activeOption = activeSource?.let { selectedSource ->
            val selectedSite = selectedSource.provider?.id ?: selectedSource.provider?.name
            _uiState.value.availableSources.firstOrNull { option ->
                option.source.url == selectedSource.url &&
                    (selectedSource.balancer.isNullOrBlank() ||
                        option.source.balancer.equals(selectedSource.balancer, ignoreCase = true)) &&
                    (selectedSite.isNullOrBlank() ||
                        (option.source.provider?.id ?: option.source.provider?.name)
                            .equals(selectedSite, ignoreCase = true)) &&
                    (currentAudioTrackName == null ||
                        option.selectedAudioTrackName == currentAudioTrackName)
            }
        }
        val studio = currentAudioTrackName
            ?: activeOption?.selectedAudioTrackName
            ?: activeSource?.studio?.name
            ?: activeSource?.audioTracks?.firstOrNull()
        val provider = activeSource?.provider?.name
            ?: activeOption?.providerName

        var targetSeason = currentOriginalSeason
        var targetEpisode = currentOriginalEpisode
        var targetPosition = position

        val progressRatio = position.toDouble() / duration.toDouble()
        val shouldAdvanceToNext = isSeries && progressRatio > 0.95

        if (shouldAdvanceToNext && targetSeason != null && targetEpisode != null) {
            val nextCoords = resolveNextEpisodeCoordinates(targetSeason, targetEpisode)
            if (nextCoords != null) {
                targetSeason = nextCoords.first
                targetEpisode = nextCoords.second
                targetPosition = 0L
            }
        }

        viewModelScope.launch {
            withContext(NonCancellable) {
                appPreferences.saveWatchProgress(
                    ContinueWatchingItem(
                        movieId = movieId,
                        title = title,
                        posterUrl = posterUrl,
                        isSeries = isSeries,
                        seasonNumber = targetSeason,
                        episodeNumber = targetEpisode,
                        positionMs = targetPosition,
                        durationMs = duration,
                        studioName = studio,
                        providerName = provider
                    )
                )
                val progressRatio = if (duration > 0L) targetPosition.toDouble() / duration.toDouble() else 0.0
                appPreferences.recordInterests(
                    genreIds = emptyList(),
                    genreNames = emptyList(),
                    tags = emptyList(),
                    points = if (progressRatio > 0.90) 5 else 3
                )
            }
        }
    }

    fun releasePlayer() {
        if (isReleased) return
        persistProgress()
        isReleased = true
        sseJob?.cancel()
        progressJob?.cancel()
        hideControlsJob?.cancel()
        seekDebounceJob?.cancel()
        pendingSeekPositionMs = null
        runCatching {
            exoPlayer.playWhenReady = false
            exoPlayer.stop()
            exoPlayer.clearMediaItems()
        }
        playerManager.release()
    }

    override fun onCleared() {
        releasePlayer()
        super.onCleared()
    }
    fun disableSubtitles() {
        if (isReleased) return
        playerManager.setSubtitlesEnabled(enabled = false)
        _uiState.update {
            it.copy(
                areSubtitlesEnabled = false,
                activeMenu = PlayerMenuType.NONE
            )
        }
        viewModelScope.launch {
            appPreferences.saveSubtitlePreference(AppPreferences.SUBTITLES_OFF)
        }
        showControls()
    }


    companion object {
        fun provideFactory(
            playerManager: TvPlayerManager,
            sseClient: SseClient,
            appPreferences: AppPreferences,
            movieId: String,
            title: String = "",
            posterUrl: String? = null,
            isSeries: Boolean = false,
            originalSeason: Int? = null,
            originalEpisode: Int? = null,
            season: Int? = null,
            episode: Int? = null,
            lastSeason: Int? = null,
            lastEpisode: Int? = null,
            initialSource: StreamSourceDto? = null,
            initialAudioTrackName: String? = null,
            initialPositionMs: Long = 0L
        ): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return PlayerViewModel(
                        playerManager = playerManager,
                        sseClient = sseClient,
                        appPreferences = appPreferences,
                        movieId = movieId,
                        title = title,
                        posterUrl = posterUrl,
                        isSeries = isSeries,
                        originalSeason = originalSeason,
                        originalEpisode = originalEpisode,
                        season = season,
                        episode = episode,
                        lastSeason = lastSeason,
                        lastEpisode = lastEpisode,
                        initialSource = initialSource,
                        initialAudioTrackName = initialAudioTrackName,
                        initialPositionMs = initialPositionMs
                    ) as T
                }
            }
    }
}
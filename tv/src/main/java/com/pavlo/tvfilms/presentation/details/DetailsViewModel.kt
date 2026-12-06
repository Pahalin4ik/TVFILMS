package com.pavlo.tvfilms.presentation.details

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.pavlo.tvfilms.core.network.SseClient
import com.pavlo.tvfilms.core.network.toUserFriendlyMessage
import com.pavlo.tvfilms.core.storage.AppPreferences
import com.pavlo.tvfilms.data.remote.dto.StreamEvent
import com.pavlo.tvfilms.domain.model.Comment
import com.pavlo.tvfilms.domain.repository.CatalogRepository
import com.pavlo.tvfilms.presentation.player.ProviderOption
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class DetailsViewModel(
    private val catalogRepository: CatalogRepository,
    private val sseClient: SseClient,
    private val appPreferences: AppPreferences,
    private val mediaId: String,
    private val mediaType: String? = null
) : ViewModel() {

    private val _uiState = MutableStateFlow(DetailsUiState())
    val uiState: StateFlow<DetailsUiState> = _uiState.asStateFlow()

    private var streamsJob: Job? = null
    private var commentsJob: Job? = null
    private var runtimeJob: Job? = null

    private val allFetchedComments = mutableListOf<Comment>()
    private var visibleCommentsCount = 0
    private var currentApiCommentsPage = 1
    private var canFetchMoreFromApi = true

    init {
        observeSavedProgress()
        loadDetails()
    }

    private fun normalizeId(id: String): String =
        id.removePrefix("tv_").removePrefix("movie_")

    private fun observeSavedProgress() {
        val cleanTargetId = normalizeId(mediaId)
        viewModelScope.launch {
            combine(
                appPreferences.continueWatchingFlow,
                uiState.map { it.details }.filterNotNull().distinctUntilChanged()
            ) { list, details ->
                list to details
            }.collect { (list, details) ->
                val saved = list.firstOrNull {
                    normalizeId(it.movieId) == cleanTargetId && !it.isFinished
                }

                if (!details.isSeries) {
                    _uiState.update { it.copy(savedPositionMs = saved?.positionMs ?: 0L) }
                } else {
                    if (saved != null && saved.seasonNumber != null && saved.episodeNumber != null) {
                        val seasonIndex = details.seasons.indexOfFirst { it.seasonNumber == saved.seasonNumber }
                            .takeIf { it >= 0 } ?: 0
                        val targetSeason = details.seasons.getOrNull(seasonIndex)
                        val epExists = targetSeason?.episodes?.any { it.episodeNumber == saved.episodeNumber } == true

                        if (epExists) {
                            val currentSeasonIndex = _uiState.value.selectedSeasonIndex
                            val currentEpNumber = _uiState.value.selectedEpisodeNumber

                            if (currentSeasonIndex != seasonIndex || currentEpNumber != saved.episodeNumber) {
                                _uiState.update {
                                    it.copy(
                                        selectedSeasonIndex = seasonIndex,
                                        selectedEpisodeNumber = saved.episodeNumber,
                                        savedPositionMs = saved.positionMs
                                    )
                                }
                                loadStreams(
                                    season = saved.seasonNumber,
                                    episode = saved.episodeNumber,
                                    preferredVoice = null,
                                    preferredStudioName = saved.studioName,
                                    preferredProviderName = saved.providerName,
                                    debounceMs = 0L
                                )
                            } else {
                                _uiState.update { it.copy(savedPositionMs = saved.positionMs) }
                            }
                        }
                    } else {
                        _uiState.update { it.copy(savedPositionMs = 0L) }
                    }
                }
            }
        }
    }

    fun loadDetails() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            val cleanTargetId = normalizeId(mediaId)
            val savedProgress = appPreferences.continueWatchingFlow.firstOrNull()
                ?.firstOrNull { normalizeId(it.movieId) == cleanTargetId && !it.isFinished }

            catalogRepository.getDetails(mediaId, mediaType)
                .onSuccess { details ->
                    loadComments(imdbId = details.imdbId, reset = true)

                    if (!details.isSeries) {
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                details = details,
                                savedPositionMs = savedProgress?.positionMs ?: 0L
                            )
                        }
                        loadStreams(
                            season = null,
                            episode = null,
                            preferredVoice = null,
                            preferredStudioName = savedProgress?.studioName,
                            preferredProviderName = savedProgress?.providerName,
                            debounceMs = 0L
                        )
                    } else {
                        val targetSeasonIndex = if (savedProgress?.seasonNumber != null) {
                            details.seasons.indexOfFirst { it.seasonNumber == savedProgress.seasonNumber }
                                .takeIf { it >= 0 } ?: 0
                        } else {
                            0
                        }
                        val targetSeason = details.seasons.getOrNull(targetSeasonIndex)
                        val targetEpisode = savedProgress?.episodeNumber
                            ?.takeIf { ep -> targetSeason?.episodes?.any { it.episodeNumber == ep } == true }
                            ?: targetSeason?.episodes?.firstOrNull()?.episodeNumber
                            ?: 1
                        val targetSeasonNum = targetSeason?.seasonNumber ?: 1

                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                details = details,
                                selectedSeasonIndex = targetSeasonIndex,
                                selectedEpisodeNumber = targetEpisode,
                                savedPositionMs = savedProgress?.positionMs ?: 0L,
                                availableVoices = emptyList(),
                                selectedVoice = null,
                                streamsError = null
                            )
                        }
                        loadStreams(
                            season = targetSeasonNum,
                            episode = targetEpisode,
                            preferredVoice = null,
                            preferredStudioName = savedProgress?.studioName,
                            preferredProviderName = savedProgress?.providerName,
                            debounceMs = 0L
                        )
                    }
                }
                .onFailure { throwable ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = throwable.toUserFriendlyMessage("Не вдалося завантажити деталі")
                        )
                    }
                }
        }
    }

    fun loadMoreComments() {
        val imdbId = _uiState.value.details?.imdbId ?: return
        if (_uiState.value.isCommentsLoading || !_uiState.value.hasMoreComments) return

        if (visibleCommentsCount < allFetchedComments.size) {
            visibleCommentsCount = (visibleCommentsCount + COMMENTS_PAGE_SIZE)
                .coerceAtMost(allFetchedComments.size)
            publishCommentsState()
        } else if (canFetchMoreFromApi) {
            loadComments(imdbId = imdbId, reset = false)
        }
    }

    fun retryComments() {
        val imdbId = _uiState.value.details?.imdbId ?: return
        loadComments(imdbId = imdbId, reset = allFetchedComments.isEmpty())
    }

    private fun loadComments(imdbId: String?, reset: Boolean) {
        if (imdbId.isNullOrBlank()) {
            allFetchedComments.clear()
            visibleCommentsCount = 0
            canFetchMoreFromApi = false
            _uiState.update {
                it.copy(
                    comments = emptyList(),
                    isCommentsLoading = false,
                    commentsError = null,
                    hasMoreComments = false
                )
            }
            return
        }

        if (reset) {
            allFetchedComments.clear()
            visibleCommentsCount = 0
            currentApiCommentsPage = 1
            canFetchMoreFromApi = true
        } else {
            currentApiCommentsPage += 1
        }

        val targetPage = currentApiCommentsPage
        commentsJob?.cancel()
        commentsJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isCommentsLoading = true,
                    commentsError = null,
                    comments = if (reset) emptyList() else it.comments
                )
            }
            catalogRepository.getComments(imdbId = imdbId, page = targetPage)
                .onSuccess { fetched ->
                    val existingKeys = allFetchedComments.mapTo(HashSet()) {
                        "${it.author}|${it.date}|${it.text.hashCode()}"
                    }
                    val uniqueNew = fetched.filter {
                        existingKeys.add("${it.author}|${it.date}|${it.text.hashCode()}")
                    }

                    if (uniqueNew.isEmpty()) {
                        canFetchMoreFromApi = false
                    } else {
                        allFetchedComments.addAll(uniqueNew)
                        visibleCommentsCount = (visibleCommentsCount + COMMENTS_PAGE_SIZE)
                            .coerceAtMost(allFetchedComments.size)
                    }
                    publishCommentsState()
                }
                .onFailure { throwable ->
                    if (!reset) {
                        currentApiCommentsPage = (currentApiCommentsPage - 1).coerceAtLeast(1)
                    }
                    _uiState.update {
                        it.copy(
                            isCommentsLoading = false,
                            commentsError = throwable.toUserFriendlyMessage("Не вдалося завантажити коментарі")
                        )
                    }
                }
        }
    }

    private fun publishCommentsState() {
        val visibleSlice = allFetchedComments.take(visibleCommentsCount)
        val hasMore = visibleCommentsCount < allFetchedComments.size || canFetchMoreFromApi
        _uiState.update {
            it.copy(
                comments = visibleSlice,
                isCommentsLoading = false,
                commentsError = null,
                hasMoreComments = hasMore
            )
        }
    }

    fun selectSeason(seasonIndex: Int) {
        val details = _uiState.value.details ?: return
        val season = details.seasons.getOrNull(seasonIndex) ?: return
        val firstEp = season.episodes.firstOrNull()?.episodeNumber ?: 1
        val previousVoice = _uiState.value.selectedVoice

        _uiState.update {
            it.copy(
                selectedSeasonIndex = seasonIndex,
                selectedEpisodeNumber = firstEp,
                savedPositionMs = 0L,
                isStreamsLoading = true,
                availableVoices = emptyList(),
                selectedVoice = null,
                streamsError = null,
                streamRuntimeMinutes = null,
            )
        }
        loadStreams(
            season = season.seasonNumber,
            episode = firstEp,
            preferredVoice = previousVoice,
            debounceMs = 350L
        )
    }

    fun selectVoice(option: ProviderOption) {
        _uiState.update { it.copy(selectedVoice = option) }
    }

    fun selectEpisode(episodeNumber: Int) {
        val details = _uiState.value.details ?: return
        val season = details.seasons.getOrNull(_uiState.value.selectedSeasonIndex) ?: return
        val currentVoice = _uiState.value.selectedVoice

        _uiState.update {
            it.copy(
                selectedEpisodeNumber = episodeNumber,
                savedPositionMs = 0L,
                isStreamsLoading = true,
                availableVoices = emptyList(),
                selectedVoice = null,
                streamRuntimeMinutes = null,
                streamsError = null

            )
        }
        loadStreams(
            season = season.seasonNumber,
            episode = episodeNumber,
            preferredVoice = currentVoice,
            debounceMs = 350L
        )
    }

    fun getPlayCoordinates(season: Int?, episode: Int?): Pair<Int?, Int?> {
        return resolveStreamCoordinates(mediaId, season, episode)
    }

    private fun resolveStreamCoordinates(
        rawMediaId: String,
        season: Int?,
        episode: Int?
    ): Pair<Int?, Int?> {
        val cleanId = normalizeId(rawMediaId)
        if (cleanId != "45790" || season == null || episode == null) {
            return season to episode
        }

        return when {
            season == 2 && episode > 24 -> 3 to (episode - 24)
            season >= 3 -> (season + 1) to episode
            else -> season to episode
        }
    }

    private fun loadStreams(
        season: Int?,
        episode: Int?,
        preferredVoice: ProviderOption?,
        preferredStudioName: String? = null,
        preferredProviderName: String? = null,
        debounceMs: Long
    ) {
        val cleanId = normalizeId(mediaId)
        val (apiSeason, apiEpisode) = resolveStreamCoordinates(cleanId, season, episode)

        streamsJob?.cancel()
        streamsJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isStreamsLoading = true,
                    availableVoices = emptyList(),
                    selectedVoice = null,
                    streamsError = null
                )
            }

            if (debounceMs > 0L) {
                delay(debounceMs)
            }
            sseClient.streamSources(cleanId, apiSeason, apiEpisode)
                .catch { throwable ->
                    _uiState.update {
                        it.copy(
                            isStreamsLoading = false,
                            streamsError = throwable.localizedMessage ?: "Помилка завантаження озвучок"
                        )
                    }
                }
                .collect { event ->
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
                                            selectedAudioTrackName = trackName
                                        )
                                    }
                                } else {
                                    listOf(
                                        ProviderOption(
                                            providerName = resolvedProviderName,
                                            source = source,
                                            selectedAudioTrackName = source.audioTracks.firstOrNull()
                                        )
                                    )
                                }
                            }
                            _uiState.update { current ->
                                val updated = current.availableVoices + newOptions
                                val matchedVoice = when {
                                    preferredVoice != null -> updated.firstOrNull { isSameStudio(it, preferredVoice) }
                                    !preferredStudioName.isNullOrBlank() -> updated.firstOrNull {
                                        matchesSavedNames(it, preferredStudioName, preferredProviderName)
                                    }
                                    else -> null
                                }
                                current.copy(
                                    availableVoices = updated,
                                    selectedVoice = matchedVoice
                                        ?: current.selectedVoice
                                        ?: updated.firstOrNull()
                                )
                            }
                            if (_uiState.value.streamRuntimeMinutes == null && runtimeJob?.isActive != true) {
                                val firstSource = newOptions.firstOrNull()?.source
                                if (firstSource != null) {
                                    runtimeJob = viewModelScope.launch {
                                        val mins = sseClient.fetchHlsDurationMinutes(
                                            streamUrl = firstSource.url,
                                            headers = firstSource.headers
                                        )
                                        if (mins != null && mins > 0) {
                                            _uiState.update { it.copy(streamRuntimeMinutes = mins) }
                                        }
                                    }
                                }
                            }
                        }
                        is StreamEvent.Complete -> {
                            _uiState.update { it.copy(isStreamsLoading = false) }
                        }
                        is StreamEvent.Error -> {
                            _uiState.update { current ->
                                current.copy(
                                    isStreamsLoading = false,
                                    streamsError = if (current.availableVoices.isEmpty()) {
                                        event.throwable.localizedMessage ?: "Помилка пошуку джерел"
                                    } else {
                                        null
                                    }
                                )
                            }
                        }
                    }
                }
        }
    }

    private fun isSameStudio(a: ProviderOption, b: ProviderOption): Boolean {
        val studioA = a.selectedAudioTrackName ?: a.source.studio?.name ?: a.source.audioTracks.firstOrNull()
        val studioB = b.selectedAudioTrackName ?: b.source.studio?.name ?: b.source.audioTracks.firstOrNull()
        val provA = a.source.provider?.id ?: a.source.provider?.name ?: a.providerName
        val provB = b.source.provider?.id ?: b.source.provider?.name ?: b.providerName
        return studioA.equals(studioB, ignoreCase = true) && provA.equals(provB, ignoreCase = true)
    }

    private fun matchesSavedNames(
        option: ProviderOption,
        savedStudio: String,
        savedProvider: String?
    ): Boolean {
        val studio = option.selectedAudioTrackName ?: option.source.studio?.name ?: option.source.audioTracks.firstOrNull()
        val prov = option.source.provider?.name ?: option.providerName
        val studioMatch = studio.equals(savedStudio, ignoreCase = true)
        val provMatch = savedProvider.isNullOrBlank() || prov.equals(savedProvider, ignoreCase = true)
        return studioMatch && provMatch
    }

    fun cancelStreams() {
        streamsJob?.cancel()
        streamsJob = null
        runtimeJob?.cancel()
        runtimeJob = null
    }

    override fun onCleared() {
        cancelStreams()
        commentsJob?.cancel()
        allFetchedComments.clear()
        super.onCleared()
    }

    companion object {
        private const val COMMENTS_PAGE_SIZE = 10

        fun provideFactory(
            catalogRepository: CatalogRepository,
            sseClient: SseClient,
            appPreferences: AppPreferences,
            mediaId: String,
            mediaType: String? = null
        ): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return DetailsViewModel(
                        catalogRepository = catalogRepository,
                        sseClient = sseClient,
                        appPreferences = appPreferences,
                        mediaId = mediaId,
                        mediaType = mediaType
                    ) as T
                }
            }
    }
}
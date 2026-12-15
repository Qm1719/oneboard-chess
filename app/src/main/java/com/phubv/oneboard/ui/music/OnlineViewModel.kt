package com.phubv.oneboard.ui.music

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.RadioStation
import com.phubv.oneboard.domain.model.Result
import com.phubv.oneboard.domain.model.Track
import com.phubv.oneboard.domain.usecase.music.PlayRadioStationUseCase
import com.phubv.oneboard.domain.usecase.music.PlayTrackUseCase
import com.phubv.oneboard.domain.usecase.music.SearchOnlineTracksUseCase
import com.phubv.oneboard.domain.usecase.music.SearchRadioStationsUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** S11 Songs states (api.md §6, screens.md S11). */
sealed interface SongsState {
    data object Idle : SongsState

    /** No Jamendo key in the build, or Jamendo refused it: no Retry; Radio keeps working (AC-27). */
    data object NotSetUp : SongsState
    data object Loading : SongsState
    data class Results(val tracks: List<Track>) : SongsState
    data object Empty : SongsState
    data class Error(val error: AppError) : SongsState
}

/** S11 Radio states. */
sealed interface RadioState {
    data object Idle : RadioState
    data object Loading : RadioState
    data class Results(val stations: List<RadioStation>) : RadioState
    data object Empty : RadioState
    data class Error(val error: AppError) : RadioState
}

/**
 * @property selectedTag the chosen Radio tag chip, or null when the list came from a name search.
 * @property selectedSongTag the chosen Songs suggestion chip, or null when the list came from a typed search.
 */
data class OnlineUiState(
    val songs: SongsState,
    val radio: RadioState = RadioState.Idle,
    val selectedTag: String? = null,
    val selectedSongTag: String? = null,
)

/** The suggestion each panel loads when the Online tab is first opened. */
internal const val SUGGESTED_TAG = "lofi"

sealed interface OnlineEvent {
    /** The Online tab was shown: each panel still Idle gets a suggested list, so it never opens blank. */
    data object Opened : OnlineEvent

    /** A blank query is ignored (the button is disabled for it, AC-27). */
    data class SearchSongs(val query: String) : OnlineEvent
    data class ChooseSongTag(val tag: String) : OnlineEvent
    data object RetrySongs : OnlineEvent
    data class SearchRadio(val name: String) : OnlineEvent
    data class ChooseTag(val tag: String) : OnlineEvent
    data object RetryRadio : OnlineEvent

    /** Tap on a result; the queue is the list as shown (AC-22). */
    data class PlaySong(val index: Int) : OnlineEvent
    data class PlayStation(val index: Int) : OnlineEvent
}

/**
 * S11 (AC-27, AC-39). Results live only here, in memory; nothing is saved for offline use. A new
 * search stops the one before it, so an old answer never replaces a newer one.
 */
@HiltViewModel
class OnlineViewModel @Inject constructor(
    private val searchSongs: SearchOnlineTracksUseCase,
    private val searchStations: SearchRadioStationsUseCase,
    private val playStation: PlayRadioStationUseCase,
    private val playTrack: PlayTrackUseCase,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        OnlineUiState(songs = if (searchSongs.isConfigured) SongsState.Idle else SongsState.NotSetUp),
    )
    val uiState: StateFlow<OnlineUiState> = _uiState.asStateFlow()

    private var songJob: Job? = null
    private var radioJob: Job? = null
    private var lastSongQuery: String? = null
    private var lastRadioName: String? = null

    fun onEvent(event: OnlineEvent) {
        when (event) {
            OnlineEvent.Opened -> {
                if (_uiState.value.songs == SongsState.Idle) findSongs(SUGGESTED_TAG, tag = SUGGESTED_TAG)
                if (_uiState.value.radio == RadioState.Idle) findStations(name = null, tag = SUGGESTED_TAG)
            }
            is OnlineEvent.SearchSongs -> findSongs(event.query, tag = null)
            is OnlineEvent.ChooseSongTag -> findSongs(event.tag, tag = event.tag)
            OnlineEvent.RetrySongs -> lastSongQuery?.let { findSongs(it, _uiState.value.selectedSongTag) }
            is OnlineEvent.SearchRadio -> findStations(name = event.name, tag = null)
            is OnlineEvent.ChooseTag -> findStations(name = null, tag = event.tag)
            OnlineEvent.RetryRadio -> findStations(name = lastRadioName, tag = _uiState.value.selectedTag)
            is OnlineEvent.PlaySong -> {
                val tracks = (_uiState.value.songs as? SongsState.Results)?.tracks ?: return
                playTrack(tracks, event.index)
            }
            is OnlineEvent.PlayStation -> {
                val stations = (_uiState.value.radio as? RadioState.Results)?.stations ?: return
                viewModelScope.launch { playStation(stations, event.index) }
            }
        }
    }

    private fun findSongs(rawQuery: String, tag: String?) {
        val query = rawQuery.trim()
        if (query.isEmpty() || _uiState.value.songs == SongsState.NotSetUp) return
        lastSongQuery = query
        songJob?.cancel()
        _uiState.update { it.copy(songs = SongsState.Loading, selectedSongTag = tag) }
        songJob = viewModelScope.launch {
            val next = when (val result = searchSongs(query)) {
                is Result.Ok -> if (result.value.isEmpty()) SongsState.Empty else SongsState.Results(result.value)
                is Result.Err -> when (result.error) {
                    AppError.ApiKeyMissing, AppError.ApiKeyRejected -> SongsState.NotSetUp
                    else -> SongsState.Error(result.error)
                }
            }
            _uiState.update { it.copy(songs = next) }
        }
    }

    private fun findStations(name: String?, tag: String?) {
        val cleanName = name?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanName == null && tag == null) return
        lastRadioName = cleanName
        radioJob?.cancel()
        _uiState.update { it.copy(radio = RadioState.Loading, selectedTag = tag) }
        radioJob = viewModelScope.launch {
            val next = when (val result = searchStations(cleanName, tag)) {
                is Result.Ok -> if (result.value.isEmpty()) RadioState.Empty else RadioState.Results(result.value)
                is Result.Err -> RadioState.Error(result.error)
            }
            _uiState.update { it.copy(radio = next) }
        }
    }
}

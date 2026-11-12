package com.phubv.oneboard.ui.music

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.PlaybackEvent
import com.phubv.oneboard.domain.model.Result
import com.phubv.oneboard.domain.model.Track
import com.phubv.oneboard.domain.usecase.music.ObserveLibraryUseCase
import com.phubv.oneboard.domain.usecase.music.ObservePlaybackStateUseCase
import com.phubv.oneboard.domain.usecase.music.PlayTrackUseCase
import com.phubv.oneboard.domain.usecase.music.RefreshLibraryUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * S08 (AC-20, AC-21, AC-22). The permission itself is asked by the screen; this class only turns
 * "what the screen saw" and "what the library says" into one [DeviceState]. The included tracks
 * never depend on the permission.
 */
@HiltViewModel
class MusicViewModel @Inject constructor(
    private val library: ObserveLibraryUseCase,
    private val refreshLibrary: RefreshLibraryUseCase,
    private val playTrack: PlayTrackUseCase,
    observePlayback: ObservePlaybackStateUseCase,
) : ViewModel() {

    private sealed interface Scan {
        data object Idle : Scan
        data object Running : Scan
        data object Done : Scan
        data class Failed(val error: AppError) : Scan
    }

    private val permission = MutableStateFlow(AudioPermission.NotAsked)
    private val scan = MutableStateFlow<Scan>(Scan.Idle)
    private var scanJob: Job? = null

    val uiState: StateFlow<MusicUiState> = combine(permission, scan, library.device()) { perm, scan, cached ->
        MusicUiState(included = library.bundled(), device = deviceState(perm, scan, cached))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), MusicUiState(included = library.bundled()))

    /** Snackbar events, e.g. an unreadable file that was skipped. */
    val playbackEvents: Flow<PlaybackEvent> = observePlayback.events

    fun onEvent(event: MusicEvent) {
        when (event) {
            is MusicEvent.PermissionChanged -> onPermission(event.permission)
            MusicEvent.Refresh -> if (permission.value == AudioPermission.Granted) startScan()
            is MusicEvent.PlayIncluded -> playTrack(library.bundled(), event.index)
            is MusicEvent.PlayDevice -> {
                val tracks = (uiState.value.device as? DeviceState.Content)?.tracks ?: return
                playTrack(tracks, event.index)
            }
        }
    }

    private fun onPermission(new: AudioPermission) {
        val old = permission.value
        permission.value = new
        // First time granted: list what is cached at once and refresh behind it (AC-21).
        if (new == AudioPermission.Granted && old != AudioPermission.Granted) startScan()
    }

    private fun startScan() {
        if (scan.value == Scan.Running) return
        scan.value = Scan.Running
        scanJob = viewModelScope.launch {
            scan.value = when (val result = refreshLibrary()) {
                is Result.Ok -> Scan.Done
                is Result.Err -> Scan.Failed(result.error)
            }
        }
    }

    private fun deviceState(perm: AudioPermission, scan: Scan, cached: List<Track>): DeviceState = when (perm) {
        AudioPermission.NotAsked -> DeviceState.NotAsked
        AudioPermission.Denied -> DeviceState.PermissionDenied(permanent = false)
        AudioPermission.PermanentlyDenied -> DeviceState.PermissionDenied(permanent = true)
        AudioPermission.Granted -> when {
            cached.isNotEmpty() -> DeviceState.Content(cached, refreshing = scan == Scan.Running, scanFailed = scan is Scan.Failed)
            scan is Scan.Failed -> DeviceState.Error(scan.error)
            scan == Scan.Done -> DeviceState.Empty
            else -> DeviceState.Loading
        }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}

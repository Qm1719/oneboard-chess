package com.phubv.oneboard.ui.music

import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.Track

/** Audio permission as the screen last saw it (AC-21). The system never says "denied for good"; the screen works that out. */
enum class AudioPermission { NotAsked, Granted, Denied, PermanentlyDenied }

/** "On this device" states (screens.md S08, api.md §6). */
sealed interface DeviceState {
    data object NotAsked : DeviceState
    data class PermissionDenied(val permanent: Boolean) : DeviceState

    /** Granted, nothing cached yet, scan running. */
    data object Loading : DeviceState

    /** [refreshing]: a scan is running behind the cached list. [scanFailed]: the last scan failed; the cached list still shows. */
    data class Content(
        val tracks: List<Track>,
        val refreshing: Boolean = false,
        val scanFailed: Boolean = false,
    ) : DeviceState

    data object Empty : DeviceState
    data class Error(val error: AppError) : DeviceState
}

data class MusicUiState(
    val included: List<Track> = emptyList(),
    val device: DeviceState = DeviceState.NotAsked,
)

sealed interface MusicEvent {
    /** The screen read the permission (on show, on resume, after the system dialog). */
    data class PermissionChanged(val permission: AudioPermission) : MusicEvent

    /** Retry after a scan error, or pull a fresh scan. */
    data object Refresh : MusicEvent

    /** Tap on a row; the queue is the list as shown (AC-22). */
    data class PlayIncluded(val index: Int) : MusicEvent
    data class PlayDevice(val index: Int) : MusicEvent
}

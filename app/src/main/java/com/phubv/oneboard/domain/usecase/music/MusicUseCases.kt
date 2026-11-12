package com.phubv.oneboard.domain.usecase.music

import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.PlaybackEvent
import com.phubv.oneboard.domain.model.PlayerState
import com.phubv.oneboard.domain.model.RepeatMode
import com.phubv.oneboard.domain.model.Result
import com.phubv.oneboard.domain.model.Track
import com.phubv.oneboard.domain.repo.LibraryRepository
import com.phubv.oneboard.domain.repo.PlaybackController
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

/** Included tracks, then device tracks (architecture.md §2.2 `ObserveLibraryUseCase`). */
class ObserveLibraryUseCase @Inject constructor(private val library: LibraryRepository) {
    fun bundled(): List<Track> = library.bundledTracks()
    fun device(): Flow<List<Track>> = library.observeDeviceTracks()
}

class RefreshLibraryUseCase @Inject constructor(private val library: LibraryRepository) {
    suspend operator fun invoke(): Result<Unit, AppError> = library.refreshDeviceTracks()
}

/** AC-22: a tap plays the track and queues the visible list in its order. */
class PlayTrackUseCase @Inject constructor(private val player: PlaybackController) {
    operator fun invoke(queue: List<Track>, index: Int) {
        if (index !in queue.indices) return
        player.play(queue, index)
    }
}

class ObservePlaybackStateUseCase @Inject constructor(private val player: PlaybackController) {
    val state: StateFlow<PlayerState> get() = player.state
    val events: Flow<PlaybackEvent> get() = player.events
}

/** Play/pause, skip and seek (architecture.md §2.2 `ControlPlaybackUseCase`). */
class ControlPlaybackUseCase @Inject constructor(private val player: PlaybackController) {
    fun togglePlayPause() {
        if (player.state.value.isPlaying) player.pause() else player.resume()
    }

    fun next() = player.next()
    fun previous() = player.previous()
    fun seekTo(positionMs: Long) = player.seekTo(positionMs.coerceAtLeast(0))
}

class SetShuffleRepeatUseCase @Inject constructor(private val player: PlaybackController) {
    fun toggleShuffle() = player.setShuffle(!player.state.value.shuffle)

    /** Off → all → one → off (OneScreen S03). */
    fun cycleRepeat() = player.setRepeat(
        when (player.state.value.repeat) {
            RepeatMode.OFF -> RepeatMode.ALL
            RepeatMode.ALL -> RepeatMode.ONE
            RepeatMode.ONE -> RepeatMode.OFF
        },
    )
}

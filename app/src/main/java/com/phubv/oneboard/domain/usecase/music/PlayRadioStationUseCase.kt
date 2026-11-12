package com.phubv.oneboard.domain.usecase.music

import com.phubv.oneboard.domain.model.RadioStation
import com.phubv.oneboard.domain.model.toTrack
import com.phubv.oneboard.domain.repo.OnlineMusicRepository
import com.phubv.oneboard.domain.repo.PlaybackController
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

/**
 * AC-39: plays the tapped station with the visible list as the queue (next and previous move
 * through it), then reports the start to Radio Browser once. The report is sent only after the
 * stream really plays (not while it is still buffering); a station that never starts is not reported.
 */
class PlayRadioStationUseCase @Inject constructor(
    private val player: PlaybackController,
    private val repository: OnlineMusicRepository,
) {
    suspend operator fun invoke(stations: List<RadioStation>, index: Int) {
        val station = stations.getOrNull(index) ?: return
        val queue = stations.map { it.toTrack() }
        val id = queue[index].id
        player.play(queue, index)
        val started = withTimeoutOrNull(START_WAIT_MS) {
            player.state.first { it.isPlaying && !it.isBuffering && it.track?.id == id }
        }
        if (started != null) {
            // Leaving the screen right now must not lose the one report this start is owed.
            withContext(NonCancellable) { repository.reportStationStart(station) }
        }
    }

    companion object {
        /** The same 10 s the player allows a stream to start (NFR-N1). */
        const val START_WAIT_MS = 10_000L
    }
}

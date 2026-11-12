package com.phubv.oneboard.domain.repo

import com.phubv.oneboard.domain.model.PlaybackEvent
import com.phubv.oneboard.domain.model.PlayerState
import com.phubv.oneboard.domain.model.RepeatMode
import com.phubv.oneboard.domain.model.Track
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * The app's only handle on music playback (OneScreen api.md §1.5). It talks to `PlaybackService`,
 * so audio continues in the background. Calls return at once; the result shows in [state].
 */
interface PlaybackController {
    val state: StateFlow<PlayerState>

    /** Hot, no replay: only a screen that is showing gets an event. */
    val events: Flow<PlaybackEvent>

    /** Queue order equals [queue] order (AC-22); starts playing [startIndex]. */
    fun play(queue: List<Track>, startIndex: Int)

    fun pause()
    fun resume()
    fun next()
    fun previous()
    fun seekTo(positionMs: Long)
    fun setShuffle(enabled: Boolean)
    fun setRepeat(mode: RepeatMode)
}

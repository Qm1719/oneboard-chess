package com.phubv.oneboard.fakes

import com.phubv.oneboard.domain.model.PlaybackEvent
import com.phubv.oneboard.domain.model.PlayerState
import com.phubv.oneboard.domain.model.RepeatMode
import com.phubv.oneboard.domain.model.Track
import com.phubv.oneboard.domain.repo.PlaybackController
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Records what the UI asked the player to do; [state] can be set by the test. */
class FakePlaybackController : PlaybackController {
    val mutableState = MutableStateFlow(PlayerState())
    val mutableEvents = MutableSharedFlow<PlaybackEvent>(extraBufferCapacity = 8)
    override val state: StateFlow<PlayerState> = mutableState
    override val events: Flow<PlaybackEvent> = mutableEvents

    /** Commands in the order they arrived, e.g. `play(3, 1)`, `pause`, `seek(500)`. */
    val calls = mutableListOf<String>()
    var lastQueue: List<Track> = emptyList()
        private set

    override fun play(queue: List<Track>, startIndex: Int) {
        lastQueue = queue
        calls += "play(${queue.size}, $startIndex)"
        mutableState.value = mutableState.value.copy(track = queue[startIndex], isPlaying = true, queueIndex = startIndex, queueSize = queue.size)
    }

    override fun pause() {
        calls += "pause"
        mutableState.value = mutableState.value.copy(isPlaying = false)
    }

    override fun resume() {
        calls += "resume"
        mutableState.value = mutableState.value.copy(isPlaying = true)
    }

    override fun next() { calls += "next" }
    override fun previous() { calls += "previous" }
    override fun seekTo(positionMs: Long) { calls += "seek($positionMs)" }

    override fun setShuffle(enabled: Boolean) {
        calls += "shuffle($enabled)"
        mutableState.value = mutableState.value.copy(shuffle = enabled)
    }

    override fun setRepeat(mode: RepeatMode) {
        calls += "repeat($mode)"
        mutableState.value = mutableState.value.copy(repeat = mode)
    }
}

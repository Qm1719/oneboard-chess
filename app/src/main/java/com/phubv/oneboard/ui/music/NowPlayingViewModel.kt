package com.phubv.oneboard.ui.music

import androidx.lifecycle.ViewModel
import com.phubv.oneboard.domain.model.PlaybackEvent
import com.phubv.oneboard.domain.model.PlayerState
import com.phubv.oneboard.domain.usecase.music.ControlPlaybackUseCase
import com.phubv.oneboard.domain.usecase.music.ObservePlaybackStateUseCase
import com.phubv.oneboard.domain.usecase.music.SetShuffleRepeatUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

/** S09: the full player. State comes from the one player; every tap is a command to it (AC-22, AC-24). */
@HiltViewModel
class NowPlayingViewModel @Inject constructor(
    observePlayback: ObservePlaybackStateUseCase,
    private val control: ControlPlaybackUseCase,
    private val shuffleRepeat: SetShuffleRepeatUseCase,
) : ViewModel() {
    val state: StateFlow<PlayerState> = observePlayback.state
    val events: Flow<PlaybackEvent> = observePlayback.events

    fun togglePlayPause() = control.togglePlayPause()
    fun next() = control.next()
    fun previous() = control.previous()
    fun seekTo(positionMs: Long) = control.seekTo(positionMs)
    fun toggleShuffle() = shuffleRepeat.toggleShuffle()
    fun cycleRepeat() = shuffleRepeat.cycleRepeat()
}

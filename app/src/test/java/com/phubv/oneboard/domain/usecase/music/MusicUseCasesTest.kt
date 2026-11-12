package com.phubv.oneboard.domain.usecase.music

import com.phubv.oneboard.domain.model.RepeatMode
import com.phubv.oneboard.fakes.FakePlaybackController
import com.phubv.oneboard.fakes.testTrack
import org.junit.Assert.assertEquals
import org.junit.Test

// AC-22: queue order, play/pause, shuffle, repeat cycle.
class MusicUseCasesTest {
    private val player = FakePlaybackController()
    private val queue = listOf(testTrack(1), testTrack(2), testTrack(3))

    @Test
    fun playTrackQueuesTheListInOrderAndStartsAtTheTappedTrack() {
        PlayTrackUseCase(player)(queue, 2)
        assertEquals(listOf("play(3, 2)"), player.calls)
        assertEquals(queue, player.lastQueue)
        assertEquals(queue[2], player.state.value.track)
    }

    @Test
    fun playTrackIgnoresAnIndexOutsideTheList() {
        PlayTrackUseCase(player)(queue, 3)
        PlayTrackUseCase(player)(emptyList(), 0)
        assertEquals(emptyList<String>(), player.calls)
    }

    @Test
    fun togglePlayPauseFollowsTheCurrentState() {
        val control = ControlPlaybackUseCase(player)
        PlayTrackUseCase(player)(queue, 0)
        control.togglePlayPause()
        control.togglePlayPause()
        assertEquals(listOf("play(3, 0)", "pause", "resume"), player.calls)
    }

    @Test
    fun skipAndSeekAreForwardedAndSeekNeverGoesNegative() {
        val control = ControlPlaybackUseCase(player)
        control.next()
        control.previous()
        control.seekTo(1500)
        control.seekTo(-20)
        assertEquals(listOf("next", "previous", "seek(1500)", "seek(0)"), player.calls)
    }

    @Test
    fun shuffleToggles() {
        val useCase = SetShuffleRepeatUseCase(player)
        useCase.toggleShuffle()
        useCase.toggleShuffle()
        assertEquals(listOf("shuffle(true)", "shuffle(false)"), player.calls)
    }

    @Test
    fun repeatCyclesOffAllOneOff() {
        val useCase = SetShuffleRepeatUseCase(player)
        repeat(4) { useCase.cycleRepeat() }
        assertEquals(
            listOf("repeat(ALL)", "repeat(ONE)", "repeat(OFF)", "repeat(ALL)"),
            player.calls,
        )
        assertEquals(RepeatMode.ALL, player.state.value.repeat)
    }
}

package com.phubv.oneboard.domain.usecase.music

import com.phubv.oneboard.data.online.station
import com.phubv.oneboard.domain.model.PlayerState
import com.phubv.oneboard.domain.model.Result
import com.phubv.oneboard.domain.model.TrackIds
import com.phubv.oneboard.domain.model.TrackOrigin
import com.phubv.oneboard.fakes.FakeOnlineMusicRepository
import com.phubv.oneboard.fakes.FakePlaybackController
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

// AC-27, AC-39
@OptIn(ExperimentalCoroutinesApi::class)
class OnlineUseCasesTest {

    private val repo = FakeOnlineMusicRepository()

    @Test
    fun songSearch_blankQueryIsRejected_withoutARequest() = runTest {
        val search = SearchOnlineTracksUseCase(repo)

        assertEquals(Result.Ok(emptyList<Any>()), search("   "))
        assertEquals(emptyList<String>(), repo.songQueries)
    }

    @Test
    fun songSearch_sendsTheTrimmedQuery_andExposesTheKeyState() = runTest {
        val search = SearchOnlineTracksUseCase(repo)
        search("  piano  ")
        assertEquals(listOf("piano"), repo.songQueries)

        repo.songsConfigured = false
        assertEquals(false, search.isConfigured)
    }

    @Test
    fun stationSearch_needsANameOrATag() = runTest {
        val search = SearchRadioStationsUseCase(repo)

        search(name = " ", tag = null)
        search()
        assertEquals(emptyList<Pair<String?, String?>>(), repo.stationQueries)

        search(name = " lofi radio ")
        search(tag = "jazz")
        assertEquals(listOf("lofi radio" to null, null to "jazz"), repo.stationQueries)
    }

    private val stations = listOf(station("a", "A"), station("b", "B"), station("c", "C"))

    @Test
    fun playStation_queuesTheListAsLiveItems_andReportsTheStartOnce() = runTest {
        val player = FakePlaybackController()
        val play = PlayRadioStationUseCase(player, repo)

        play(stations, 1)

        assertEquals(listOf("play(3, 1)"), player.calls)
        assertEquals(listOf(TrackOrigin.RADIO), player.lastQueue.map { it.origin }.distinct())
        assertEquals(stations.map { TrackIds.radio(it.uuid) }, player.lastQueue.map { it.id })
        assertEquals(listOf("b"), repo.clicks)
    }

    @Test
    fun playStation_reportsOnlyAfterTheStreamStopsBuffering() = runTest {
        val player = FakePlaybackController()
        player.mutableState.value = PlayerState(isBuffering = true)
        val play = PlayRadioStationUseCase(player, repo)

        val job = launch { play(stations, 0) }
        runCurrent()
        assertTrue("still buffering: not reported yet", repo.clicks.isEmpty())

        player.mutableState.value = player.mutableState.value.copy(isBuffering = false)
        runCurrent()
        job.join()
        assertEquals(listOf("a"), repo.clicks)
    }

    @Test
    fun playStation_thatNeverStarts_isNeverReported() = runTest {
        val player = FakePlaybackController()
        player.mutableState.value = PlayerState(isBuffering = true)
        val play = PlayRadioStationUseCase(player, repo)

        val job = launch { play(stations, 0) }
        advanceTimeBy(PlayRadioStationUseCase.START_WAIT_MS + 1)
        runCurrent()
        job.join()

        assertTrue(repo.clicks.isEmpty())
    }

    @Test
    fun playStation_badIndex_doesNothing() = runTest {
        val player = FakePlaybackController()
        PlayRadioStationUseCase(player, repo)(stations, 7)
        assertTrue(player.calls.isEmpty())
        assertTrue(repo.clicks.isEmpty())
    }
}

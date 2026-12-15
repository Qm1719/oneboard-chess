package com.phubv.oneboard.ui.music

import com.phubv.oneboard.data.online.station
import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.Result
import com.phubv.oneboard.domain.model.Track
import com.phubv.oneboard.domain.model.TrackIds
import com.phubv.oneboard.domain.model.TrackOrigin
import com.phubv.oneboard.domain.usecase.music.PlayRadioStationUseCase
import com.phubv.oneboard.domain.usecase.music.PlayTrackUseCase
import com.phubv.oneboard.domain.usecase.music.SearchOnlineTracksUseCase
import com.phubv.oneboard.domain.usecase.music.SearchRadioStationsUseCase
import com.phubv.oneboard.fakes.FakeOnlineMusicRepository
import com.phubv.oneboard.fakes.FakePlaybackController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

// AC-27 (Songs states), AC-39 (Radio states)
@OptIn(ExperimentalCoroutinesApi::class)
class OnlineViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun test(block: suspend TestScope.() -> Unit) = runTest(dispatcher.scheduler) { block() }

    private val repo = FakeOnlineMusicRepository()
    private val player = FakePlaybackController()

    private fun viewModel() = OnlineViewModel(
        searchSongs = SearchOnlineTracksUseCase(repo),
        searchStations = SearchRadioStationsUseCase(repo),
        playStation = PlayRadioStationUseCase(player, repo),
        playTrack = PlayTrackUseCase(player),
    )

    private fun song(id: Long) = Track(
        id = TrackIds.online(id), uri = "https://a/$id", title = "Song $id", artist = "Artist", album = null,
        durationMs = 60_000, origin = TrackOrigin.ONLINE, creditLine = "Artist · Music from Jamendo",
        licenseUrl = "https://creativecommons.org/licenses/by/3.0/", pageUrl = "https://www.jamendo.com/track/$id",
    )

    // ---- Songs --------------------------------------------------------------------------------

    @Test
    fun withoutAKey_songsIsNotSetUp_andRadioStillWorks() = test {
        repo.songsConfigured = false
        repo.stationsResult = Result.Ok(listOf(station()))
        val vm = viewModel()
        assertEquals(SongsState.NotSetUp, vm.uiState.value.songs)

        vm.onEvent(OnlineEvent.SearchSongs("piano"))
        advanceUntilIdle()
        assertEquals("no request is made", emptyList<String>(), repo.songQueries)

        vm.onEvent(OnlineEvent.ChooseTag("jazz"))
        advanceUntilIdle()
        assertTrue(vm.uiState.value.radio is RadioState.Results)
    }

    @Test
    fun songSearch_goesIdleLoadingResults() = test {
        repo.songsResult = Result.Ok(listOf(song(1), song(2)))
        repo.songsDelayMs = { 100 } // so that the loading state can be seen
        val vm = viewModel()
        assertEquals(SongsState.Idle, vm.uiState.value.songs)

        vm.onEvent(OnlineEvent.SearchSongs("  piano "))
        runCurrent()
        assertEquals(SongsState.Loading, vm.uiState.value.songs)

        advanceUntilIdle()
        assertEquals(SongsState.Results(listOf(song(1), song(2))), vm.uiState.value.songs)
        assertEquals(listOf("piano"), repo.songQueries)
    }

    @Test
    fun blankQuery_cannotBeSubmitted() = test {
        val vm = viewModel()

        vm.onEvent(OnlineEvent.SearchSongs("   "))
        advanceUntilIdle()

        assertEquals(SongsState.Idle, vm.uiState.value.songs)
        assertTrue(repo.songQueries.isEmpty())
    }

    @Test
    fun noResults_isEmpty() = test {
        val vm = viewModel()
        vm.onEvent(OnlineEvent.SearchSongs("zzz"))
        advanceUntilIdle()
        assertEquals(SongsState.Empty, vm.uiState.value.songs)
    }

    @Test
    fun errors_showAndRetryRepeatsTheLastQuery() = test {
        repo.songsResult = Result.Err(AppError.Offline)
        val vm = viewModel()
        vm.onEvent(OnlineEvent.SearchSongs("piano"))
        advanceUntilIdle()
        assertEquals(SongsState.Error(AppError.Offline), vm.uiState.value.songs)

        repo.songsResult = Result.Ok(listOf(song(1)))
        vm.onEvent(OnlineEvent.RetrySongs) // the network is back
        advanceUntilIdle()

        assertEquals(SongsState.Results(listOf(song(1))), vm.uiState.value.songs)
        assertEquals(listOf("piano", "piano"), repo.songQueries)
    }

    @Test
    fun timeoutAndRateLimit_areErrorStates_notNotSetUp() = test {
        val vm = viewModel()
        for (error in listOf(AppError.Timeout, AppError.RateLimited, AppError.Service(500))) {
            repo.songsResult = Result.Err(error)
            vm.onEvent(OnlineEvent.SearchSongs("x"))
            advanceUntilIdle()
            assertEquals(SongsState.Error(error), vm.uiState.value.songs)
        }
    }

    @Test
    fun aRejectedKey_becomesNotSetUp() = test {
        repo.songsResult = Result.Err(AppError.ApiKeyRejected)
        val vm = viewModel()
        vm.onEvent(OnlineEvent.SearchSongs("piano"))
        advanceUntilIdle()
        assertEquals(SongsState.NotSetUp, vm.uiState.value.songs)
    }

    @Test
    fun aNewSearch_replacesAnOlderOneThatAnswersLate() = test {
        repo.songsDelayMs = { if (it == "slow") 5_000 else 100 }
        repo.songsResult = Result.Ok(listOf(song(1)))
        val vm = viewModel()

        vm.onEvent(OnlineEvent.SearchSongs("slow"))
        runCurrent()
        repo.songsResult = Result.Ok(listOf(song(2)))
        vm.onEvent(OnlineEvent.SearchSongs("fast"))
        advanceUntilIdle()

        assertEquals(SongsState.Results(listOf(song(2))), vm.uiState.value.songs)
    }

    @Test
    fun tappingASong_playsItWithTheVisibleListAsTheQueue() = test {
        repo.songsResult = Result.Ok(listOf(song(1), song(2), song(3)))
        val vm = viewModel()
        vm.onEvent(OnlineEvent.SearchSongs("piano"))
        advanceUntilIdle()

        vm.onEvent(OnlineEvent.PlaySong(1))

        assertEquals(listOf("play(3, 1)"), player.calls)
        assertEquals(listOf(1L, 2L, 3L).map { TrackIds.online(it) }, player.lastQueue.map { it.id })
    }

    // ---- Suggestions when the tab opens ------------------------------------------------------

    @Test
    fun opened_loadsASuggestionInBothPanels_once() = test {
        repo.songsResult = Result.Ok(listOf(song(1)))
        repo.stationsResult = Result.Ok(listOf(station()))
        val vm = viewModel()

        vm.onEvent(OnlineEvent.Opened)
        advanceUntilIdle()
        vm.onEvent(OnlineEvent.Opened) // shown again: the lists are kept, no new request
        advanceUntilIdle()

        assertEquals(listOf(SUGGESTED_TAG), repo.songQueries)
        assertEquals(listOf(null to SUGGESTED_TAG), repo.stationQueries)
        assertEquals(SUGGESTED_TAG, vm.uiState.value.selectedSongTag)
        assertEquals(SUGGESTED_TAG, vm.uiState.value.selectedTag)
        assertTrue(vm.uiState.value.songs is SongsState.Results)
        assertTrue(vm.uiState.value.radio is RadioState.Results)
    }

    @Test
    fun opened_withoutAKey_onlyLoadsRadio() = test {
        repo.songsConfigured = false
        repo.stationsResult = Result.Ok(listOf(station()))
        val vm = viewModel()

        vm.onEvent(OnlineEvent.Opened)
        advanceUntilIdle()

        assertEquals(SongsState.NotSetUp, vm.uiState.value.songs)
        assertTrue(repo.songQueries.isEmpty())
        assertTrue(vm.uiState.value.radio is RadioState.Results)
    }

    @Test
    fun songChip_searchesItsWord_andTypedSearchClearsTheChip() = test {
        repo.songsResult = Result.Ok(listOf(song(1)))
        val vm = viewModel()

        vm.onEvent(OnlineEvent.ChooseSongTag("jazz"))
        advanceUntilIdle()
        assertEquals("jazz", vm.uiState.value.selectedSongTag)

        vm.onEvent(OnlineEvent.SearchSongs("piano"))
        advanceUntilIdle()
        assertEquals(null, vm.uiState.value.selectedSongTag)
        assertEquals(listOf("jazz", "piano"), repo.songQueries)
    }

    // ---- Radio --------------------------------------------------------------------------------

    @Test
    fun tag_searchesByTag_andMarksTheChip() = test {
        repo.stationsResult = Result.Ok(listOf(station("a"), station("b")))
        repo.stationsDelayMs = 100
        val vm = viewModel()
        assertEquals(RadioState.Idle, vm.uiState.value.radio)

        vm.onEvent(OnlineEvent.ChooseTag("jazz"))
        runCurrent()
        assertEquals(RadioState.Loading, vm.uiState.value.radio)
        advanceUntilIdle()

        assertEquals(listOf(null to "jazz"), repo.stationQueries)
        assertEquals("jazz", vm.uiState.value.selectedTag)
        assertEquals(2, (vm.uiState.value.radio as RadioState.Results).stations.size)
    }

    @Test
    fun nameSearch_clearsTheTag() = test {
        repo.stationsResult = Result.Ok(listOf(station()))
        val vm = viewModel()
        vm.onEvent(OnlineEvent.ChooseTag("jazz"))
        advanceUntilIdle()

        vm.onEvent(OnlineEvent.SearchRadio(" lofi girl "))
        advanceUntilIdle()

        assertEquals("lofi girl" to null, repo.stationQueries.last())
        assertEquals(null, vm.uiState.value.selectedTag)
    }

    @Test
    fun radio_emptyAndErrorStates_andRetry() = test {
        val vm = viewModel()
        vm.onEvent(OnlineEvent.ChooseTag("piano"))
        advanceUntilIdle()
        assertEquals(RadioState.Empty, vm.uiState.value.radio)

        repo.stationsResult = Result.Err(AppError.Timeout)
        vm.onEvent(OnlineEvent.ChooseTag("piano"))
        advanceUntilIdle()
        assertEquals(RadioState.Error(AppError.Timeout), vm.uiState.value.radio)

        repo.stationsResult = Result.Ok(listOf(station()))
        vm.onEvent(OnlineEvent.RetryRadio)
        advanceUntilIdle()
        assertTrue(vm.uiState.value.radio is RadioState.Results)
        assertEquals("the same tag again", null to "piano", repo.stationQueries.last())
    }

    @Test
    fun tappingAStation_playsItLive_andReportsTheStartOnce() = test {
        repo.stationsResult = Result.Ok(listOf(station("a"), station("b")))
        val vm = viewModel()
        vm.onEvent(OnlineEvent.ChooseTag("jazz"))
        advanceUntilIdle()

        vm.onEvent(OnlineEvent.PlayStation(1))
        advanceUntilIdle()

        assertEquals(listOf("play(2, 1)"), player.calls)
        assertEquals(TrackOrigin.RADIO, player.mutableState.value.track?.origin)
        assertEquals(listOf("b"), repo.clicks)
    }
}

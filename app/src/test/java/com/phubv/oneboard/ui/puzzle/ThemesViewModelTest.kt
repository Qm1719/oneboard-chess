package com.phubv.oneboard.ui.puzzle

import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.AttemptOutcome
import com.phubv.oneboard.domain.model.PuzzleAttempt
import com.phubv.oneboard.domain.model.PuzzleProfile
import com.phubv.oneboard.domain.puzzle.puzzle
import com.phubv.oneboard.domain.usecase.puzzle.CountPuzzlesUseCase
import com.phubv.oneboard.domain.usecase.puzzle.ObservePuzzleProfileUseCase
import com.phubv.oneboard.domain.usecase.puzzle.ObservePuzzleStatsUseCase
import com.phubv.oneboard.domain.usecase.puzzle.PuzzleThemes
import com.phubv.oneboard.domain.usecase.puzzle.SetPuzzleThemeUseCase
import com.phubv.oneboard.fakes.FakePuzzleRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

// AC-18, AC-19 (UI part)
@OptIn(ExperimentalCoroutinesApi::class)
class ThemesViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun test(block: suspend TestScope.() -> Unit) = runTest(dispatcher.scheduler) { block() }

    private val repo = FakePuzzleRepository(
        listOf(
            puzzle("a", themes = listOf("fork", "pin")),
            puzzle("b", themes = listOf("fork")),
            puzzle("c", themes = listOf("mate")), // a key the app does not list
        ),
    )

    private fun viewModel() = ThemesViewModel(
        countPuzzles = CountPuzzlesUseCase(repo),
        setTheme = SetPuzzleThemeUseCase(repo),
        observeProfile = ObservePuzzleProfileUseCase(repo),
        observeStats = ObservePuzzleStatsUseCase(repo),
    )

    private fun TestScope.observe(vm: ThemesViewModel) {
        backgroundScope.launch { vm.uiState.collect { } }
    }

    private fun ThemesViewModel.content() = uiState.value as ThemesUiState.Content

    @Test
    fun loading_thenEveryThemeWithItsCount() = test {
        val vm = viewModel()
        observe(vm)
        assertEquals(ThemesUiState.Loading, vm.uiState.value)

        advanceUntilIdle()

        val content = vm.content()
        assertEquals(3, content.allCount)
        assertEquals(PuzzleThemes.keys, content.themes.map { it.key })
        assertEquals(15, content.themes.size)
        assertEquals(2, content.themes.first { it.key == "fork" }.count)
        assertEquals(1, content.themes.first { it.key == "pin" }.count)
        assertEquals(0, content.themes.first { it.key == "mateIn1" }.count)
        assertNull(content.selected) // "All themes" is checked
    }

    @Test
    fun choosingATheme_storesIt_andAllThemesRemovesIt() = test {
        val vm = viewModel()
        observe(vm)
        advanceUntilIdle()

        vm.choose("pin")
        advanceUntilIdle()
        assertEquals("pin", vm.content().selected)
        assertEquals("pin", repo.profile.value.themeFilter) // what survives a restart

        vm.choose(null)
        advanceUntilIdle()
        assertNull(vm.content().selected)
        assertNull(repo.profile.value.themeFilter)
    }

    @Test
    fun aStoredChoice_isShownWhenTheScreenOpens() = test {
        repo.profile.value = PuzzleProfile.NEW.copy(themeFilter = "fork")
        val vm = viewModel()
        observe(vm)
        advanceUntilIdle()

        assertEquals("fork", vm.content().selected)
    }

    @Test
    fun stats_emptyUntilAnAttemptExists_thenTheNumbers() = test {
        val vm = viewModel()
        observe(vm)
        advanceUntilIdle()
        assertFalse(vm.content().stats.hasAttempts)

        repo.recordAttempt(
            PuzzleAttempt("a", startedAt = 1, finishedAt = 2, outcome = AttemptOutcome.SOLVED_FIRST_TRY, ratingBefore = 1200, ratingAfter = 1216),
            PuzzleProfile(rating = 1216, ratedAttempts = 1, streak = 1, bestStreak = 1, themeFilter = null),
        )
        repo.recordAttempt(
            PuzzleAttempt("b", startedAt = 3, finishedAt = 4, outcome = AttemptOutcome.SOLVED_AFTER_ERROR, ratingBefore = 1216, ratingAfter = 1200),
            PuzzleProfile(rating = 1200, ratedAttempts = 2, streak = 0, bestStreak = 1, themeFilter = null),
        )
        advanceUntilIdle()

        val stats = vm.content().stats
        assertTrue(stats.hasAttempts)
        assertEquals(2, stats.puzzlesSolved)
        assertEquals(2, stats.attempts)
        assertEquals(50, stats.firstTryAccuracyPercent)
        assertEquals(1200, stats.rating)
        assertEquals(0, stats.streak)
        assertEquals(1, stats.bestStreak)
    }

    @Test
    fun countsThatCannotBeRead_showAsZero_andTheListStillWorks() = test {
        repo.failWith = AppError.Unknown
        val vm = viewModel()
        observe(vm)
        advanceUntilIdle()

        val content = vm.content()
        assertEquals(0, content.allCount)
        assertTrue(content.themes.all { it.count == 0 })
        assertEquals(15, content.themes.size)
    }
}

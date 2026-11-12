package com.phubv.oneboard.domain.usecase.puzzle

import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.AttemptOutcome
import com.phubv.oneboard.domain.model.PuzzleAttempt
import com.phubv.oneboard.domain.model.PuzzleProfile
import com.phubv.oneboard.domain.model.PuzzleStats
import com.phubv.oneboard.domain.model.Result
import com.phubv.oneboard.domain.puzzle.PuzzleSelector
import com.phubv.oneboard.domain.puzzle.puzzle
import com.phubv.oneboard.fakes.FakePuzzleRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.random.Random

// AC-12, AC-17, AC-19
class PuzzleUseCasesTest {

    private fun next(repo: FakePuzzleRepository) =
        runBlocking { NextPuzzleUseCase(repo, PuzzleSelector(repo)).invoke() }

    @Test
    fun import_returnsTheCountAndPassesErrorsOn() = runBlocking {
        val repo = FakePuzzleRepository(listOf(puzzle("a"), puzzle("b")))
        assertEquals(Result.Ok(2), ImportPuzzlesUseCase(repo)())
        assertEquals(1, repo.importCalls)

        repo.importResult = Result.Err(AppError.PuzzleImportFailed)
        assertEquals(Result.Err(AppError.PuzzleImportFailed), ImportPuzzlesUseCase(repo)())
        assertEquals(2, repo.importCalls) // Retry is another call
    }

    @Test
    fun next_usesTheStoredRatingAndThemeFilter() {
        val repo = FakePuzzleRepository(
            listOf(
                puzzle("fork-1200", 1200, listOf("fork")),
                puzzle("pin-1500", 1500, listOf("pin")),
                puzzle("pin-1900", 1900, listOf("pin")),
            ),
        )
        repo.profile.value = PuzzleProfile(rating = 1480, ratedAttempts = 3, streak = 0, bestStreak = 0, themeFilter = "pin")

        val result = next(repo) as Result.Ok

        assertEquals("pin-1500", result.value.puzzle.id)
        assertEquals(false, result.value.isRepeat)
    }

    @Test
    fun next_whenEverythingIsSolved_isARepeat() {
        val repo = FakePuzzleRepository(listOf(puzzle("only")))
        repo.attempts += PuzzleAttempt("only", 1, 6, AttemptOutcome.SOLVED_FIRST_TRY, 1200, 1210)

        val result = next(repo) as Result.Ok

        assertEquals(NextPuzzle(puzzle("only"), isRepeat = true), result.value)
    }

    @Test
    fun next_themeWithoutPuzzles_isNoPuzzleAvailable() {
        val repo = FakePuzzleRepository(listOf(puzzle("a", themes = listOf("fork"))))
        repo.profile.value = PuzzleProfile.NEW.copy(themeFilter = "skewer")

        assertEquals(Result.Err(AppError.NoPuzzleAvailable), next(repo))
    }

    @Test
    fun next_storageError_isPassedOn() {
        val repo = FakePuzzleRepository(listOf(puzzle("a")))
        repo.failWith = AppError.Unknown

        assertEquals(Result.Err(AppError.Unknown), next(repo))
    }

    @Test
    fun next_drawsWithTheInjectedRandomSource() {
        val repo = FakePuzzleRepository((0 until 30).map { puzzle("p$it") })
        fun pick(seed: Int) = runBlocking {
            (NextPuzzleUseCase(repo, PuzzleSelector(repo, Random(seed))).invoke() as Result.Ok).value.puzzle.id
        }
        assertEquals(pick(5), pick(5))
    }

    @Test
    fun stats_followTheRepository() = runBlocking {
        val repo = FakePuzzleRepository(listOf(puzzle("a")))
        val observe = ObservePuzzleStatsUseCase(repo)
        assertEquals(PuzzleStats(0, 0, 0, 1200, 0, 0), observe().first())

        repo.recordAttempt(
            PuzzleAttempt("a", 1, 2, AttemptOutcome.SOLVED_FIRST_TRY, 1200, 1216),
            PuzzleProfile(rating = 1216, ratedAttempts = 1, streak = 1, bestStreak = 1, themeFilter = null),
        )

        assertEquals(PuzzleStats(1, 1, 1, 1216, 1, 1), observe().first())
    }
}

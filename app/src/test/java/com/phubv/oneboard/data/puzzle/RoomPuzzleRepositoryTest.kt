package com.phubv.oneboard.data.puzzle

import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.AttemptOutcome
import com.phubv.oneboard.domain.model.PuzzleAttempt
import com.phubv.oneboard.domain.model.PuzzleProfile
import com.phubv.oneboard.domain.model.PuzzleStats
import com.phubv.oneboard.domain.model.Result
import com.phubv.oneboard.domain.model.UciMove
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// AC-12, AC-17 (query part), AC-19 (data part)
class RoomPuzzleRepositoryTest {
    private val dao = FakePuzzleDao()
    private val repo = RoomPuzzleRepository(dao, PuzzleImporter(dao, FakePuzzleSource()))

    private fun seed(vararg puzzles: PuzzleEntity) {
        dao.puzzles.value = puzzles.toList()
        dao.themes.value = puzzles.flatMap { p -> p.themes.split(' ').map { PuzzleThemeEntity(p.puzzleId, it) } }
    }

    private suspend fun ids(theme: String? = null, range: IntRange = 0..Int.MAX_VALUE, recent: Int = 50) =
        (repo.candidateIds(theme, range, recent) as Result.Ok).value

    private fun attempt(id: String, outcome: AttemptOutcome, startedAt: Long) = PuzzleAttempt(
        puzzleId = id,
        startedAt = startedAt,
        finishedAt = startedAt + 10,
        outcome = outcome,
        ratingBefore = 1200,
        ratingAfter = 1216,
    )

    // --- import ---

    @Test
    fun importIfNeededFillsTheDatabase() = runTest {
        assertEquals(Result.Ok(20), repo.importIfNeeded())
        assertEquals(Result.Ok(20), repo.count())
    }

    // --- count and get ---

    @Test
    fun countCanBeLimitedToATheme() = runTest {
        seed(puzzleEntity("a", themes = "fork pin"), puzzleEntity("b", themes = "pin"), puzzleEntity("c", themes = "fork"))
        assertEquals(Result.Ok(3), repo.count())
        assertEquals(Result.Ok(2), repo.count("pin"))
        assertEquals(Result.Ok(0), repo.count("skewer"))
    }

    @Test
    fun getPuzzleReturnsTheDomainModel() = runTest {
        seed(puzzleEntity("a", rating = 1500, themes = "fork pin").copy(gameUrl = "https://lichess.org/x"))
        val puzzle = (repo.getPuzzle("a") as Result.Ok).value!!
        assertEquals("a", puzzle.id)
        assertEquals(listOf(UciMove("e8d8"), UciMove("e2e4")), puzzle.moves)
        assertEquals(1500, puzzle.rating)
        assertEquals(listOf("fork", "pin"), puzzle.themes)
        assertEquals("https://lichess.org/x", puzzle.gameUrl)
        assertNull((repo.getPuzzle("zzz") as Result.Ok).value)
    }

    @Test
    fun anUnreadableStoredMoveLineIsAnErrorNotACrash() = runTest {
        seed(puzzleEntity("a").copy(moves = "e8d8 nonsense"))
        assertEquals(Result.Err(AppError.Unknown), repo.getPuzzle("a"))
    }

    // --- candidates (AC-17) ---

    @Test
    fun candidatesStayInsideTheRatingWindow() = runTest {
        seed(puzzleEntity("a", 1100), puzzleEntity("b", 1200), puzzleEntity("c", 1300), puzzleEntity("d", 1301))
        assertEquals(listOf("a", "b", "c"), ids(range = 1100..1300))
        assertEquals(listOf("a", "b", "c", "d"), ids())
    }

    @Test
    fun candidatesFollowTheThemeFilter() = runTest {
        seed(puzzleEntity("a", themes = "fork"), puzzleEntity("b", themes = "pin"), puzzleEntity("c", themes = "fork pin"))
        assertEquals(listOf("a", "c"), ids(theme = "fork"))
        assertEquals(emptyList<String>(), ids(theme = "skewer"))
    }

    @Test
    fun solvedPuzzlesAreNeverCandidatesButAbandonedOnesAre() = runTest {
        seed(puzzleEntity("first"), puzzleEntity("error"), puzzleEntity("help"), puzzleEntity("left"), puzzleEntity("new"))
        repo.recordAttempt(attempt("first", AttemptOutcome.SOLVED_FIRST_TRY, 1), PuzzleProfile.NEW)
        repo.recordAttempt(attempt("error", AttemptOutcome.SOLVED_AFTER_ERROR, 2), PuzzleProfile.NEW)
        repo.recordAttempt(attempt("help", AttemptOutcome.SOLVED_WITH_HELP, 3), PuzzleProfile.NEW)
        repo.recordAttempt(attempt("left", AttemptOutcome.ABANDONED, 4), PuzzleProfile.NEW)
        assertEquals(listOf("left", "new"), ids(recent = 0))
    }

    @Test
    fun theLastFiftyShownAreExcluded() = runTest {
        val all = (1..60).map { puzzleEntity("p%02d".format(it)) }
        seed(*all.toTypedArray())
        all.forEachIndexed { i, p -> repo.recordAttempt(attempt(p.puzzleId, AttemptOutcome.ABANDONED, i + 1L), PuzzleProfile.NEW) }
        // p11..p60 are the 50 most recent; p01..p10 are older and may come back.
        assertEquals((1..10).map { "p%02d".format(it) }, ids(recent = 50))
        assertEquals((1..60).map { "p%02d".format(it) }, ids(recent = 0))
    }

    @Test
    fun leastRecentlySolvedIsTheOldestLatestSolve() = runTest {
        seed(puzzleEntity("a", themes = "fork"), puzzleEntity("b", themes = "pin"), puzzleEntity("c", themes = "pin"))
        repo.recordAttempt(attempt("a", AttemptOutcome.SOLVED_FIRST_TRY, 100), PuzzleProfile.NEW)
        repo.recordAttempt(attempt("b", AttemptOutcome.SOLVED_FIRST_TRY, 200), PuzzleProfile.NEW)
        repo.recordAttempt(attempt("c", AttemptOutcome.ABANDONED, 5), PuzzleProfile.NEW)
        repo.recordAttempt(attempt("a", AttemptOutcome.SOLVED_FIRST_TRY, 300), PuzzleProfile.NEW) // a solved again, later
        assertEquals(Result.Ok("b"), repo.leastRecentlySolvedId(null))
        assertEquals(Result.Ok("a"), repo.leastRecentlySolvedId("fork"))
        assertEquals(Result.Ok<String?>(null), repo.leastRecentlySolvedId("skewer"))
    }

    // --- profile ---

    @Test
    fun aNewProfileHasRating1200() = runTest {
        assertEquals(Result.Ok(PuzzleProfile.NEW), repo.getProfile())
        assertEquals(1200, repo.observeProfile().first().rating)
    }

    @Test
    fun theThemeFilterIsStoredAndCanBeCleared() = runTest {
        repo.setThemeFilter("fork")
        assertEquals("fork", repo.observeProfile().first().themeFilter)
        repo.setThemeFilter(null)
        assertNull(repo.observeProfile().first().themeFilter)
    }

    @Test
    fun recordAttemptStoresAttemptAndProfileTogether() = runTest {
        val profile = PuzzleProfile(rating = 1216, ratedAttempts = 1, streak = 1, bestStreak = 1, themeFilter = null)
        val id = (repo.recordAttempt(attempt("a", AttemptOutcome.SOLVED_FIRST_TRY, 1), profile) as Result.Ok).value
        assertEquals(1L, id)
        assertEquals(profile, repo.observeProfile().first())
        assertEquals(1, dao.attempts.value.size)
    }

    @Test
    fun recordingAStoredAttemptAgainUpdatesItsRow() = runTest {
        val first = attempt("a", AttemptOutcome.ABANDONED, 1).copy(finishedAt = null)
        val id = (repo.recordAttempt(first, PuzzleProfile.NEW) as Result.Ok).value
        val done = first.copy(id = id, outcome = AttemptOutcome.SOLVED_AFTER_ERROR, finishedAt = 99)
        repo.recordAttempt(done, PuzzleProfile.NEW)
        assertEquals(1, dao.attempts.value.size)
        assertEquals("SOLVED_AFTER_ERROR", dao.attempts.value.single().outcome)
        assertEquals(99L, dao.attempts.value.single().finishedAt)
    }

    @Test
    fun updatingAnUnknownAttemptIsAnError() = runTest {
        val result = repo.recordAttempt(attempt("a", AttemptOutcome.SOLVED_FIRST_TRY, 1).copy(id = 42), PuzzleProfile.NEW)
        assertEquals(Result.Err(AppError.Unknown), result)
    }

    @Test
    fun theProfileSurvivesAReImportOfThePuzzles() = runTest {
        repo.importIfNeeded()
        val profile = PuzzleProfile(1500, 30, 4, 9, "pin")
        repo.recordAttempt(attempt("x", AttemptOutcome.SOLVED_FIRST_TRY, 1), profile)
        dao.profile.value = dao.profile.value!!.copy(puzzleSetVersion = 0) // pretend an older set is stored
        repo.importIfNeeded()
        assertEquals(profile, repo.observeProfile().first())
    }

    // --- stats (AC-19) ---

    @Test
    fun statsWithoutAttemptsAreEmpty() = runTest {
        val stats = repo.observeStats().first()
        assertEquals(PuzzleStats(0, 0, 0, 1200, 0, 0), stats)
        assertTrue(!stats.hasAttempts)
    }

    @Test
    fun statsCountSolvedPuzzlesAttemptsAndFirstTries() = runTest {
        val profile = PuzzleProfile(1250, 4, 2, 5, null)
        repo.recordAttempt(attempt("a", AttemptOutcome.SOLVED_FIRST_TRY, 1), profile)
        repo.recordAttempt(attempt("a", AttemptOutcome.SOLVED_FIRST_TRY, 2), profile) // same puzzle again
        repo.recordAttempt(attempt("b", AttemptOutcome.SOLVED_AFTER_ERROR, 3), profile)
        repo.recordAttempt(attempt("c", AttemptOutcome.ABANDONED, 4), profile)
        val stats = repo.observeStats().first()
        assertEquals(2, stats.puzzlesSolved)
        assertEquals(4, stats.attempts)
        assertEquals(2, stats.firstTrySolved)
        assertEquals(50, stats.firstTryAccuracyPercent)
        assertEquals(1250, stats.rating)
        assertEquals(2, stats.streak)
        assertEquals(5, stats.bestStreak)
    }

    // --- failures ---

    @Test
    fun storageFailuresBecomeErrorsNotExceptions() = runTest {
        dao.failWith = IllegalStateException("db closed")
        assertEquals(Result.Err(AppError.Unknown), repo.count())
        assertEquals(Result.Err(AppError.Unknown), repo.candidateIds(null, 0..10))
        assertEquals(Result.Err(AppError.Unknown), repo.leastRecentlySolvedId(null))
        assertEquals(Result.Err(AppError.Unknown), repo.getPuzzle("a"))
        assertEquals(Result.Err(AppError.Unknown), repo.getProfile())
        assertEquals(Result.Err(AppError.Unknown), repo.setThemeFilter("fork"))
        assertEquals(Result.Err(AppError.Unknown), repo.recordAttempt(attempt("a", AttemptOutcome.ABANDONED, 1), PuzzleProfile.NEW))
    }

    @Test
    fun observingDuringAFailureEmitsDefaults() = runTest {
        dao.failWith = IllegalStateException("db closed")
        assertEquals(PuzzleProfile.NEW, repo.observeProfile().first())
        assertEquals(PuzzleStats(0, 0, 0, 1200, 0, 0), repo.observeStats().first())
    }
}

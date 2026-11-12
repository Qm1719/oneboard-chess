package com.phubv.oneboard.domain.puzzle

import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.AttemptOutcome
import com.phubv.oneboard.domain.model.PuzzleAttempt
import com.phubv.oneboard.domain.model.Result
import com.phubv.oneboard.fakes.FakePuzzleRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

// AC-17
class PuzzleSelectorTest {

    private fun attempt(id: String, outcome: AttemptOutcome, startedAt: Long) = PuzzleAttempt(
        puzzleId = id,
        startedAt = startedAt,
        finishedAt = startedAt + 5,
        outcome = outcome,
        ratingBefore = 1200,
        ratingAfter = 1200,
    )

    private fun select(
        repo: FakePuzzleRepository,
        theme: String? = null,
        rating: Int = 1200,
        seed: Int = 1,
    ) = runBlocking { PuzzleSelector(repo, Random(seed)).select(theme, rating) }

    private fun chosen(result: Result<PuzzleChoice, AppError>) = (result as Result.Ok).value

    /** Every id the selector can return, seen over many seeds. */
    private fun picks(repo: FakePuzzleRepository, theme: String? = null, rating: Int = 1200) =
        (1..200).map { chosen(select(repo, theme, rating, seed = it)).puzzleId }.toSet()

    @Test
    fun staysInsideTheNarrowestWindowThatHasAPuzzle() {
        val repo = FakePuzzleRepository(
            listOf(
                puzzle("near-low", 1110), // within 100
                puzzle("near-high", 1295), // within 100
                puzzle("mid", 1390), // 190 away
                puzzle("far", 1500), // 300 away
            ),
        )
        assertEquals(setOf("near-low", "near-high"), picks(repo))
    }

    @Test
    fun widensByOneHundredAtATimeUpToFourHundred() {
        val repo = FakePuzzleRepository(listOf(puzzle("d190", 1390), puzzle("d300", 1500), puzzle("d400", 1600)))
        assertEquals(setOf("d190"), picks(repo))

        val repo300 = FakePuzzleRepository(listOf(puzzle("d300", 1500), puzzle("d400", 800)))
        assertEquals(setOf("d300"), picks(repo300))

        val repo400 = FakePuzzleRepository(listOf(puzzle("d400", 1600), puzzle("d900", 2100)))
        assertEquals(setOf("d400"), picks(repo400))
    }

    @Test
    fun afterFourHundredAnyRatingIsAllowed() {
        val repo = FakePuzzleRepository(listOf(puzzle("high", 2700), puzzle("low", 450)))
        assertEquals(setOf("high", "low"), picks(repo))
    }

    @Test
    fun windowBordersAreInclusive() {
        val repo = FakePuzzleRepository(listOf(puzzle("edge", 1300), puzzle("outside", 1301)))
        assertEquals(setOf("edge"), picks(repo))
    }

    @Test
    fun followsTheThemeFilter() {
        val repo = FakePuzzleRepository(
            listOf(
                puzzle("fork-near", 1200, listOf("fork")),
                puzzle("pin-near", 1200, listOf("pin")),
                puzzle("pin-far", 2000, listOf("pin", "endgame")),
            ),
        )
        assertEquals(setOf("pin-near", "fork-near"), picks(repo, theme = null))
        assertEquals(setOf("pin-near"), picks(repo, theme = "pin"))
        assertEquals(setOf("pin-far"), picks(repo, theme = "endgame"))
    }

    @Test
    fun neverOffersASolvedPuzzle() {
        val repo = FakePuzzleRepository(listOf(puzzle("solved", 1200), puzzle("open", 1250)))
        repo.attempts += attempt("solved", AttemptOutcome.SOLVED_FIRST_TRY, startedAt = 10)
        assertEquals(setOf("open"), picks(repo))
    }

    @Test
    fun solvedWithHelpAndAfterErrorCountAsSolved() {
        val repo = FakePuzzleRepository(
            listOf(puzzle("a", 1200), puzzle("b", 1200), puzzle("open", 1200)),
        )
        repo.attempts += attempt("a", AttemptOutcome.SOLVED_WITH_HELP, startedAt = 10)
        repo.attempts += attempt("b", AttemptOutcome.SOLVED_AFTER_ERROR, startedAt = 20)
        assertEquals(setOf("open"), picks(repo))
    }

    @Test
    fun excludesTheLastFiftyShownButNotOlderOnes() {
        val repo = FakePuzzleRepository((0 until 60).map { puzzle("p%02d".format(it), 1200) })
        // p00..p54 were shown and left unsolved, p54 last: the last 50 are p05..p54
        for (i in 0..54) repo.attempts += attempt("p%02d".format(i), AttemptOutcome.ABANDONED, startedAt = i * 10L)

        val expected = (0..4).map { "p%02d".format(it) } + (55..59).map { "p%02d".format(it) }
        assertEquals(expected.toSet(), picks(repo))
    }

    @Test
    fun everyMatchingPuzzleSolved_offersTheOneSolvedLongestAgoAsARepeat() {
        val repo = FakePuzzleRepository(listOf(puzzle("a"), puzzle("b"), puzzle("c")))
        repo.attempts += attempt("b", AttemptOutcome.SOLVED_FIRST_TRY, startedAt = 100)
        repo.attempts += attempt("a", AttemptOutcome.SOLVED_FIRST_TRY, startedAt = 300)
        repo.attempts += attempt("c", AttemptOutcome.SOLVED_AFTER_ERROR, startedAt = 200)

        assertEquals(PuzzleChoice("b", isRepeat = true), chosen(select(repo)))
    }

    @Test
    fun repeatIsLimitedToTheTheme() {
        val repo = FakePuzzleRepository(
            listOf(puzzle("fork-old", 1200, listOf("fork")), puzzle("pin-new", 1200, listOf("pin"))),
        )
        repo.attempts += attempt("fork-old", AttemptOutcome.SOLVED_FIRST_TRY, startedAt = 1)
        repo.attempts += attempt("pin-new", AttemptOutcome.SOLVED_FIRST_TRY, startedAt = 2)

        assertEquals(PuzzleChoice("pin-new", isRepeat = true), chosen(select(repo, theme = "pin")))
    }

    @Test
    fun themeWithoutPuzzles_isNoPuzzleAvailable() {
        val repo = FakePuzzleRepository(listOf(puzzle("a", 1200, listOf("fork"))))
        assertEquals(Result.Err(AppError.NoPuzzleAvailable), select(repo, theme = "skewer"))
        assertEquals(Result.Err(AppError.NoPuzzleAvailable), select(FakePuzzleRepository()))
    }

    // Not in AC-17: unsolved puzzles exist, but all of them are among the last 50 shown.
    @Test
    fun unsolvedPuzzlesAllRecentlyShown_areOfferedBeforeAnyRepeat() {
        val repo = FakePuzzleRepository(listOf(puzzle("solved"), puzzle("left1"), puzzle("left2")))
        repo.attempts += attempt("solved", AttemptOutcome.SOLVED_FIRST_TRY, startedAt = 1)
        for (i in 0 until 50) repo.attempts += attempt("left${1 + i % 2}", AttemptOutcome.ABANDONED, startedAt = 10L + i)

        val seen = (1..60).map { chosen(select(repo, seed = it)) }
        assertTrue(seen.none { it.isRepeat })
        assertEquals(setOf("left1", "left2"), seen.map { it.puzzleId }.toSet())
    }

    @Test
    fun theRandomSourceIsInjected() {
        val repo = FakePuzzleRepository((0 until 20).map { puzzle("p$it") })
        assertEquals(select(repo, seed = 7), select(repo, seed = 7))
        assertTrue(picks(repo).size > 1)
    }

    @Test
    fun repositoryErrorsArePassedOn() {
        val repo = FakePuzzleRepository(listOf(puzzle("a")))
        repo.failWith = AppError.Unknown
        assertEquals(Result.Err(AppError.Unknown), select(repo))
    }
}

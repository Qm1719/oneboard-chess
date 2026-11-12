package com.phubv.oneboard.fakes

import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.AttemptOutcome
import com.phubv.oneboard.domain.model.Puzzle
import com.phubv.oneboard.domain.model.PuzzleAttempt
import com.phubv.oneboard.domain.model.PuzzleProfile
import com.phubv.oneboard.domain.model.Result
import com.phubv.oneboard.domain.model.UciMove
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class FakePuzzleRepositoryTest {
    private fun puzzle(id: String, rating: Int, vararg themes: String) = Puzzle(
        id = id,
        fen = "4k3/8/8/8/8/8/4P3/4K3 b - - 0 1",
        moves = listOf(UciMove("e8d8"), UciMove("e2e4")),
        rating = rating,
        themes = themes.toList(),
        gameUrl = null,
    )

    private fun attempt(id: String, outcome: AttemptOutcome, at: Long) =
        PuzzleAttempt(id, at, at + 1, outcome, 1200, 1216)

    @Test
    fun candidatesFollowTheSameRulesAsTheRealRepository() = runTest {
        val repo = FakePuzzleRepository(listOf(puzzle("a", 1200, "fork"), puzzle("b", 1250, "pin"), puzzle("c", 1900, "fork")))
        repo.recordAttempt(attempt("a", AttemptOutcome.SOLVED_FIRST_TRY, 1), PuzzleProfile.NEW)
        assertEquals(Result.Ok(listOf("b")), repo.candidateIds(null, 1100..1300))
        assertEquals(Result.Ok(listOf("c")), repo.candidateIds("fork", 0..Int.MAX_VALUE))
        assertEquals(Result.Ok("a"), repo.leastRecentlySolvedId(null))
    }

    @Test
    fun failuresAreScripted() = runTest {
        val repo = FakePuzzleRepository().apply { failWith = AppError.Unknown }
        assertEquals(Result.Err(AppError.Unknown), repo.count())
        assertEquals(Result.Err(AppError.Unknown), repo.importIfNeeded())
        repo.failWith = null
        repo.importResult = Result.Err(AppError.PuzzleImportFailed)
        assertEquals(Result.Err(AppError.PuzzleImportFailed), repo.importIfNeeded())
        assertEquals(2, repo.importCalls)
    }
}

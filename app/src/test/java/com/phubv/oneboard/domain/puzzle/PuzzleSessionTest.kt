package com.phubv.oneboard.domain.puzzle

import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.AttemptOutcome
import com.phubv.oneboard.domain.model.GameStatus
import com.phubv.oneboard.domain.model.Puzzle
import com.phubv.oneboard.domain.model.PuzzleProfile
import com.phubv.oneboard.domain.model.Result
import com.phubv.oneboard.domain.model.Square
import com.phubv.oneboard.domain.model.UciMove
import com.phubv.oneboard.domain.puzzle.PuzzleFixtures.CASTLING
import com.phubv.oneboard.domain.puzzle.PuzzleFixtures.MULTI_MOVE
import com.phubv.oneboard.domain.puzzle.PuzzleFixtures.ONE_MOVE
import com.phubv.oneboard.domain.puzzle.PuzzleFixtures.PROMOTION
import com.phubv.oneboard.domain.puzzle.PuzzleFixtures.TWO_MATES
import com.phubv.oneboard.domain.puzzle.PuzzleFixtures.UNDER_PROMOTION
import com.phubv.oneboard.fakes.FakeChessEngine
import com.phubv.oneboard.fakes.FakePuzzleRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// AC-13, AC-14, AC-15, AC-16
class PuzzleSessionTest {

    private var now = 1_000L

    /** One session over a scripted engine and an in-memory repository; the clock advances 10 ms per read. */
    private inner class World(
        val puzzle: Puzzle,
        finalStatus: GameStatus = GameStatus.ONGOING,
        extraLegal: Map<Int, List<String>> = emptyMap(),
        startProfile: PuzzleProfile? = null,
        val repo: FakePuzzleRepository = FakePuzzleRepository(listOf(puzzle)),
    ) {
        val engine = FakeChessEngine().also { scriptLine(it, puzzle, finalStatus, extraLegal) }
        val session = PuzzleSession(puzzle, engine, repo) { now += 10; now }

        init {
            if (startProfile != null) repo.profile.value = startProfile
        }

        val profile get() = repo.profile.value
        val attempt get() = repo.attempts.single()
    }

    private fun <T> ok(result: Result<T, AppError>): T = (result as Result.Ok).value

    private fun fx(id: String) = PuzzleFixtures.get(id)

    /** A player rated close to fxMult (2043), so that a loss visibly lowers the rating. */
    private val STRONG = PuzzleProfile(rating = 2000, ratedAttempts = 0, streak = 0, bestStreak = 0, themeFilter = null)

    private fun lossFromStrong() = PuzzleRating.update(STRONG.rating, 2043, win = false, ratedAttempts = 0)

    // ---- start: AC-13 -------------------------------------------------------------------------

    @Test
    fun start_showsTheFenThenTheOpponentsFirstMove() = runBlocking {
        val w = World(fx(ONE_MOVE), GameStatus.CHECKMATE)

        val start = ok(w.session.start())

        assertEquals("fen-fxOne1-0", start.initial.fen)
        assertEquals("fen-fxOne1-1", start.state.snapshot.fen)
        assertEquals(listOf(record(w.puzzle, 0), record(w.puzzle, 1)), w.engine.snapshotCalls)
        assertTrue(start.state.userIsWhite) // Black moved first, so the user is White
        assertEquals(0, start.state.step)
        assertEquals(1, start.state.totalSteps)
        assertEquals(PuzzleFeedback.YOUR_TURN, start.state.feedback)
        assertNull(start.state.hintFrom)
        assertTrue("nothing is stored before the first outcome", w.repo.attempts.isEmpty())
        assertEquals(PuzzleProfile.NEW, w.profile)
    }

    @Test
    fun start_turnsTheBoardToTheUsersSide() = runBlocking {
        val whiteMovesFirst = Puzzle("blk", "4k3/8/8/8/8/8/8/4K3 w - - 0 1", uci("e1e2", "e8e7"), 1000, emptyList(), null)
        val w = World(whiteMovesFirst)

        assertFalse(ok(w.session.start()).state.userIsWhite)
    }

    @Test
    fun start_calledTwice_answersTheSameWithoutAskingTheEngineAgain() = runBlocking {
        val w = World(fx(ONE_MOVE), GameStatus.CHECKMATE)

        val first = ok(w.session.start())
        val second = ok(w.session.start())

        assertEquals(first, second)
        assertEquals(2, w.engine.snapshotCalls.size)
    }

    @Test
    fun start_refusesALineOfOddLengthOrTooShort() = runBlocking {
        val odd = Puzzle("odd", "4k3/8/8/8/8/8/8/4K3 w - - 0 1", uci("e1e2", "e8e7", "e2e3"), 1000, emptyList(), null)
        val none = odd.copy(id = "none", moves = emptyList())
        assertEquals(Result.Err(AppError.InvalidPosition), World(odd).session.start())
        assertEquals(Result.Err(AppError.InvalidPosition), World(none).session.start())
    }

    @Test
    fun start_opponentMoveNotLegal_isIllegalMove() = runBlocking {
        val w = World(fx(ONE_MOVE), GameStatus.CHECKMATE)
        w.engine.givenSnapshot(record(w.puzzle, 0), snapshot(w.puzzle, 0, listOf("a3c4"), GameStatus.ONGOING))

        assertEquals(Result.Err(AppError.IllegalMove(0)), w.session.start())
    }

    @Test
    fun start_engineFailure_isReturned() = runBlocking {
        val w = World(fx(ONE_MOVE), GameStatus.CHECKMATE)
        w.engine.givenSnapshotError(record(w.puzzle, 1), AppError.EngineFailure("bad"))

        assertEquals(Result.Err(AppError.EngineFailure("bad")), w.session.start())
    }

    @Test
    fun callsBeforeStart_areRejectedAndStoreNothing() = runBlocking {
        val w = World(fx(ONE_MOVE), GameStatus.CHECKMATE)

        assertEquals(Result.Err(AppError.Unknown), w.session.submit(UciMove("a1a8")))
        assertEquals(Result.Err(AppError.Unknown), w.session.hint())
        assertEquals(Result.Err(AppError.Unknown), w.session.showSolution())
        assertEquals(Result.Ok(Unit), w.session.abandon())
        assertTrue(w.repo.attempts.isEmpty())
    }

    // ---- correct moves: AC-13, AC-16 ----------------------------------------------------------

    @Test
    fun oneMovePuzzle_correctMoveSolvesOnTheFirstTry() = runBlocking {
        val w = World(fx(ONE_MOVE), GameStatus.CHECKMATE)
        ok(w.session.start())

        val finished = ok(w.session.submit(UciMove("a1a8"))) as PuzzleStep.Finished

        val rating = PuzzleRating.update(1200, 700, win = true, ratedAttempts = 0)
        assertEquals(AttemptOutcome.SOLVED_FIRST_TRY, finished.state.outcome)
        assertEquals(rating - 1200, finished.state.ratingDelta)
        assertTrue(finished.state.ratingDelta > 0)
        assertEquals("fen-fxOne1-2", finished.state.snapshot.fen)
        assertTrue(finished.state.userIsWhite)
        assertEquals(PuzzleProfile(rating, ratedAttempts = 1, streak = 1, bestStreak = 1, themeFilter = null), w.profile)
        with(w.attempt) {
            assertEquals("fxOne1", puzzleId)
            assertEquals(AttemptOutcome.SOLVED_FIRST_TRY, outcome)
            assertEquals(1200, ratingBefore)
            assertEquals(rating, ratingAfter)
            assertEquals(1_010L, startedAt) // the clock read in start()
            assertEquals(1_020L, finishedAt)
        }
    }

    @Test
    fun multiMovePuzzle_playsTheRepliesAutomaticallyAndSolvesAtTheLastMove() = runBlocking {
        val w = World(fx(MULTI_MOVE))
        val p = w.puzzle
        ok(w.session.start())

        val first = ok(w.session.submit(p.moves[1])) as PuzzleStep.Continue
        assertEquals("fen-fxMult-2", first.afterUser.fen) // the board with the user's move
        assertEquals("fen-fxMult-3", first.state.snapshot.fen) // after the automatic reply
        assertEquals(1, first.state.step)
        assertEquals(3, first.state.totalSteps)
        assertEquals(PuzzleFeedback.YOUR_TURN, first.state.feedback)
        assertTrue(w.repo.attempts.isEmpty())

        val second = ok(w.session.submit(p.moves[3])) as PuzzleStep.Continue
        assertEquals("fen-fxMult-5", second.state.snapshot.fen)
        assertEquals(2, second.state.step)
        assertTrue("still nothing stored before the first outcome", w.repo.attempts.isEmpty())

        val last = ok(w.session.submit(p.moves[5])) as PuzzleStep.Finished
        assertEquals(AttemptOutcome.SOLVED_FIRST_TRY, last.state.outcome)
        assertEquals(1, w.repo.attempts.size)
        assertTrue(record(p, 6) in w.engine.snapshotCalls)
    }

    @Test
    fun solvedSession_ignoresFurtherMoves() = runBlocking {
        val w = World(fx(ONE_MOVE), GameStatus.CHECKMATE)
        ok(w.session.start())
        val finished = ok(w.session.submit(UciMove("a1a8"))) as PuzzleStep.Finished
        val callsBefore = w.engine.snapshotCalls.size

        assertEquals(Result.Ok(PuzzleStep.Finished(finished.state)), w.session.submit(UciMove("a1a8")))
        assertEquals(Result.Ok(finished.state), w.session.hint())
        assertEquals(callsBefore, w.engine.snapshotCalls.size)
        assertEquals(1, w.repo.attempts.size)
    }

    // ---- wrong moves: AC-14, AC-16 -----------------------------------------------------------

    @Test
    fun wrongMove_restoresThePositionTakesTheRatingAndLetsTheUserRetry() = runBlocking {
        val w = World(fx(MULTI_MOVE), startProfile = STRONG, extraLegal = mapOf(1 to listOf("g4f4")))
        val p = w.puzzle
        scriptOffLine(w.engine, p, 1, "g4f4")
        ok(w.session.start())

        val wrong = ok(w.session.submit(UciMove("g4f4"))) as PuzzleStep.Wrong

        assertEquals(PuzzleFeedback.WRONG, wrong.state.feedback)
        assertEquals("fen-fxMult-1", wrong.state.snapshot.fen) // the position before the move
        assertEquals(0, wrong.state.step)
        val lost = lossFromStrong()
        assertTrue(lost < STRONG.rating)
        assertEquals(PuzzleProfile(lost, ratedAttempts = 1, streak = 0, bestStreak = 0, themeFilter = null), w.profile)
        with(w.attempt) { // written at the first outcome, unfinished
            assertEquals(AttemptOutcome.ABANDONED, outcome)
            assertNull(finishedAt)
            assertEquals(STRONG.rating, ratingBefore)
            assertEquals(lost, ratingAfter)
        }
        val rowId = w.attempt.id

        // the retry, then the rest of the line
        assertTrue(ok(w.session.submit(p.moves[1])) is PuzzleStep.Continue)
        assertTrue(ok(w.session.submit(p.moves[3])) is PuzzleStep.Continue)
        val last = ok(w.session.submit(p.moves[5])) as PuzzleStep.Finished

        assertEquals(AttemptOutcome.SOLVED_AFTER_ERROR, last.state.outcome)
        assertEquals(lost - STRONG.rating, last.state.ratingDelta)
        assertEquals("the rating is not paid twice", lost, w.profile.rating)
        assertEquals(1, w.profile.ratedAttempts)
        with(w.attempt) { // the same row, now finished
            assertEquals(rowId, id)
            assertEquals(AttemptOutcome.SOLVED_AFTER_ERROR, outcome)
            assertNotNull(finishedAt)
            assertEquals(lost, ratingAfter)
        }
    }

    @Test
    fun secondWrongMove_changesNothing() = runBlocking {
        val w = World(fx(MULTI_MOVE), extraLegal = mapOf(1 to listOf("g4f4", "g4g5")))
        scriptOffLine(w.engine, w.puzzle, 1, "g4f4")
        scriptOffLine(w.engine, w.puzzle, 1, "g4g5")
        ok(w.session.start())
        ok(w.session.submit(UciMove("g4f4")))
        val profileAfterFirst = w.profile
        val rowAfterFirst = w.attempt

        assertTrue(ok(w.session.submit(UciMove("g4g5"))) is PuzzleStep.Wrong)

        assertEquals(profileAfterFirst, w.profile)
        assertEquals(rowAfterFirst, w.attempt)
    }

    @Test
    fun anyCheckmate_isCorrectAndSolvesThePuzzle() = runBlocking {
        val w = World(fx(TWO_MATES), GameStatus.CHECKMATE, extraLegal = mapOf(1 to listOf("b1b8", "g1h1")))
        scriptOffLine(w.engine, w.puzzle, 1, "b1b8", GameStatus.CHECKMATE)
        scriptOffLine(w.engine, w.puzzle, 1, "g1h1", GameStatus.ONGOING)
        ok(w.session.start())

        val finished = ok(w.session.submit(UciMove("b1b8"))) as PuzzleStep.Finished

        assertEquals(AttemptOutcome.SOLVED_FIRST_TRY, finished.state.outcome)
        assertTrue(finished.state.ratingDelta > 0)
        assertEquals(AttemptOutcome.SOLVED_FIRST_TRY, w.attempt.outcome)
    }

    @Test
    fun aMoveThatIsNotMate_isStillWrongInThatPuzzle() = runBlocking {
        val w = World(fx(TWO_MATES), GameStatus.CHECKMATE, extraLegal = mapOf(1 to listOf("g1h1")))
        scriptOffLine(w.engine, w.puzzle, 1, "g1h1", GameStatus.ONGOING)
        ok(w.session.start())

        assertTrue(ok(w.session.submit(UciMove("g1h1"))) is PuzzleStep.Wrong)
    }

    @Test
    fun anyCheckmate_solvesEvenInTheMiddleOfALongerLine() = runBlocking {
        val w = World(fx(MULTI_MOVE), extraLegal = mapOf(1 to listOf("g4g7")))
        scriptOffLine(w.engine, w.puzzle, 1, "g4g7", GameStatus.CHECKMATE)
        ok(w.session.start())

        val finished = ok(w.session.submit(UciMove("g4g7"))) as PuzzleStep.Finished

        assertEquals(AttemptOutcome.SOLVED_FIRST_TRY, finished.state.outcome)
        assertEquals("fen-fxMult-1-g4g7", finished.state.snapshot.fen)
    }

    @Test
    fun aMoveThatIsNotLegal_isIllegalMoveAndChangesNothing() = runBlocking {
        val w = World(fx(MULTI_MOVE))
        ok(w.session.start())
        val callsBefore = w.engine.snapshotCalls.size

        assertEquals(Result.Err(AppError.IllegalMove(1)), w.session.submit(UciMove("h2h4")))

        assertEquals(callsBefore, w.engine.snapshotCalls.size)
        assertTrue(w.repo.attempts.isEmpty())
        assertEquals(PuzzleProfile.NEW, w.profile)
    }

    // ---- promotion, castling: test-strategy.md §3 ----------------------------------------------

    @Test
    fun queenPromotionExpected_otherPiecesAreWrong() = runBlocking {
        val w = World(fx(PROMOTION), extraLegal = mapOf(1 to listOf("a7a8n", "a7a8r")))
        for (m in listOf("a7a8n", "a7a8r")) scriptOffLine(w.engine, w.puzzle, 1, m)
        ok(w.session.start())

        assertTrue(ok(w.session.submit(UciMove("a7a8n"))) is PuzzleStep.Wrong)
        assertTrue(ok(w.session.submit(UciMove("a7a8r"))) is PuzzleStep.Wrong)
        val finished = ok(w.session.submit(UciMove("a7a8q"))) as PuzzleStep.Finished

        assertEquals(AttemptOutcome.SOLVED_AFTER_ERROR, finished.state.outcome)
    }

    @Test
    fun queenPromotionExpected_playedFirstTime_isAFirstTrySolve() = runBlocking {
        val w = World(fx(PROMOTION), extraLegal = mapOf(1 to listOf("a7a8n")))
        ok(w.session.start())

        val finished = ok(w.session.submit(UciMove("a7a8q"))) as PuzzleStep.Finished

        assertEquals(AttemptOutcome.SOLVED_FIRST_TRY, finished.state.outcome)
    }

    @Test
    fun underPromotionExpected_theQueenIsWrongTheKnightSolves() = runBlocking {
        val w = World(
            fx(UNDER_PROMOTION),
            GameStatus.CHECKMATE,
            extraLegal = mapOf(1 to listOf("g7g8q", "g7g8r", "g7g8b")),
        )
        scriptOffLine(w.engine, w.puzzle, 1, "g7g8q") // the queen does not mate here
        ok(w.session.start())

        assertTrue(ok(w.session.submit(UciMove("g7g8q"))) is PuzzleStep.Wrong)
        val finished = ok(w.session.submit(UciMove("g7g8n"))) as PuzzleStep.Finished

        assertEquals(AttemptOutcome.SOLVED_AFTER_ERROR, finished.state.outcome)
    }

    @Test
    fun underPromotionExpected_playedFirstTime_isAFirstTrySolve() = runBlocking {
        val w = World(fx(UNDER_PROMOTION), GameStatus.CHECKMATE, extraLegal = mapOf(1 to listOf("g7g8q")))
        ok(w.session.start())

        val finished = ok(w.session.submit(UciMove("g7g8n"))) as PuzzleStep.Finished

        assertEquals(AttemptOutcome.SOLVED_FIRST_TRY, finished.state.outcome)
    }

    @Test
    fun castlingInTheLine_isPlayedAsTheKingsTwoSquareMove() = runBlocking {
        val w = World(fx(CASTLING))
        val p = w.puzzle
        assertEquals(uci("e8c8", "e1g1", "d8d1", "f1d1"), p.moves)
        val start = ok(w.session.start()) // the opponent castles queenside
        assertEquals("fen-fxCast-1", start.state.snapshot.fen)

        val castle = ok(w.session.submit(UciMove("e1g1"))) as PuzzleStep.Continue
        assertEquals("fen-fxCast-3", castle.state.snapshot.fen) // the reply d8d1 was played
        val last = ok(w.session.submit(UciMove("f1d1"))) as PuzzleStep.Finished

        assertEquals(AttemptOutcome.SOLVED_FIRST_TRY, last.state.outcome)
    }

    // ---- hint and solution: AC-15 --------------------------------------------------------------

    @Test
    fun hint_highlightsTheFromSquareAndTheAttemptCannotRaiseTheRating() = runBlocking {
        val w = World(fx(MULTI_MOVE), startProfile = STRONG)
        val p = w.puzzle
        ok(w.session.start())

        val hinted = ok(w.session.hint()) as PuzzleSessionState.Solving

        assertEquals(Square.fromName("g4"), hinted.hintFrom)
        val lost = lossFromStrong()
        assertEquals(lost, w.profile.rating)
        assertEquals(AttemptOutcome.ABANDONED, w.attempt.outcome)
        assertNull(w.attempt.finishedAt)

        assertEquals("a second hint costs nothing more", hinted, ok(w.session.hint()))
        assertEquals(lost, w.profile.rating)

        val next = ok(w.session.submit(p.moves[1])) as PuzzleStep.Continue
        assertNull("the highlight is for one step", next.state.hintFrom)
        ok(w.session.submit(p.moves[3]))
        val last = ok(w.session.submit(p.moves[5])) as PuzzleStep.Finished

        assertEquals(AttemptOutcome.SOLVED_WITH_HELP, last.state.outcome)
        assertEquals(lost - STRONG.rating, last.state.ratingDelta)
        assertEquals(lost, w.profile.rating)
        assertEquals(AttemptOutcome.SOLVED_WITH_HELP, w.attempt.outcome)
        assertEquals(0, w.profile.streak)
    }

    @Test
    fun hintAfterAMistake_marksTheSolveAsHelped() = runBlocking {
        val w = World(fx(ONE_MOVE), GameStatus.CHECKMATE, extraLegal = mapOf(1 to listOf("g1h1")))
        scriptOffLine(w.engine, w.puzzle, 1, "g1h1")
        ok(w.session.start())
        ok(w.session.submit(UciMove("g1h1")))
        ok(w.session.hint())

        val finished = ok(w.session.submit(UciMove("a1a8"))) as PuzzleStep.Finished

        assertEquals(AttemptOutcome.SOLVED_WITH_HELP, finished.state.outcome)
        assertEquals(1, w.profile.ratedAttempts)
    }

    @Test
    fun showSolution_playsTheRestOfTheLineAndCannotRaiseTheRating() = runBlocking {
        val w = World(fx(MULTI_MOVE), startProfile = STRONG)
        val p = w.puzzle
        ok(w.session.start())
        ok(w.session.submit(p.moves[1])) // one correct step first

        val shown = ok(w.session.showSolution())

        assertEquals(p.moves.drop(3), shown.moves)
        assertEquals(listOf("fen-fxMult-4", "fen-fxMult-5", "fen-fxMult-6"), shown.snapshots.map { it.fen })
        assertEquals(AttemptOutcome.SOLVED_WITH_HELP, shown.state.outcome)
        assertEquals("fen-fxMult-6", shown.state.snapshot.fen)
        val lost = lossFromStrong()
        assertEquals(lost - STRONG.rating, shown.state.ratingDelta)
        assertEquals(PuzzleProfile(lost, ratedAttempts = 1, streak = 0, bestStreak = 0, themeFilter = null), w.profile)
        with(w.attempt) {
            assertEquals(AttemptOutcome.SOLVED_WITH_HELP, outcome)
            assertNotNull(finishedAt)
        }
    }

    @Test
    fun showSolution_fromTheStart_playsTheWholeUserLine() = runBlocking {
        val w = World(fx(MULTI_MOVE))
        ok(w.session.start())

        val shown = ok(w.session.showSolution())

        assertEquals(w.puzzle.moves.drop(1), shown.moves)
        assertEquals(5, shown.snapshots.size)
    }

    @Test
    fun afterTheSolutionIsShown_moreMovesChangeNothing() = runBlocking {
        val w = World(fx(MULTI_MOVE))
        ok(w.session.start())
        val shown = ok(w.session.showSolution())
        val row = w.attempt

        assertEquals(Result.Ok(PuzzleStep.Finished(shown.state)), w.session.submit(w.puzzle.moves[1]))
        assertEquals(Result.Ok(unitStep(shown.state)), w.session.showSolution())
        assertEquals(row, w.attempt)
    }

    private fun unitStep(state: PuzzleSessionState.Solved) = PuzzleStep.SolutionShown(emptyList(), emptyList(), state)

    // ---- leaving: AC-16 -------------------------------------------------------------------------

    @Test
    fun abandonUntouched_isALossAndTheRowIsFinished() = runBlocking {
        val w = World(fx(MULTI_MOVE), startProfile = STRONG)
        ok(w.session.start())

        assertEquals(Result.Ok(Unit), w.session.abandon())

        val lost = lossFromStrong()
        assertEquals(PuzzleProfile(lost, ratedAttempts = 1, streak = 0, bestStreak = 0, themeFilter = null), w.profile)
        with(w.attempt) {
            assertEquals(AttemptOutcome.ABANDONED, outcome)
            assertNotNull(finishedAt)
            assertEquals(lost, ratingAfter)
        }
        assertEquals(Result.Err(AppError.Unknown), w.session.submit(w.puzzle.moves[1]))
    }

    @Test
    fun abandonAfterAMistake_onlyClosesTheExistingRow() = runBlocking {
        val w = World(fx(MULTI_MOVE), extraLegal = mapOf(1 to listOf("g4f4")))
        scriptOffLine(w.engine, w.puzzle, 1, "g4f4")
        ok(w.session.start())
        ok(w.session.submit(UciMove("g4f4")))
        val profileBefore = w.profile
        val id = w.attempt.id

        assertEquals(Result.Ok(Unit), w.session.abandon())

        assertEquals(profileBefore, w.profile)
        with(w.attempt) {
            assertEquals(id, this.id)
            assertEquals(AttemptOutcome.ABANDONED, outcome)
            assertNotNull(finishedAt)
        }
    }

    @Test
    fun abandonAfterSolvingOrTwice_doesNothing() = runBlocking {
        val solved = World(fx(ONE_MOVE), GameStatus.CHECKMATE)
        ok(solved.session.start())
        ok(solved.session.submit(UciMove("a1a8")))
        val row = solved.attempt
        assertEquals(Result.Ok(Unit), solved.session.abandon())
        assertEquals(row, solved.attempt)

        val left = World(fx(MULTI_MOVE))
        ok(left.session.start())
        left.session.abandon()
        val leftRow = left.attempt
        assertEquals(Result.Ok(Unit), left.session.abandon())
        assertEquals(leftRow, left.attempt)
        assertEquals(1, left.profile.ratedAttempts)
    }

    // ---- rating details: AC-16 ----------------------------------------------------------------------

    @Test
    fun kFactorDropsAfterTwentyRatedAttempts() = runBlocking {
        val settled = PuzzleProfile(rating = 1200, ratedAttempts = 20, streak = 0, bestStreak = 0, themeFilter = null)
        val w = World(fx(ONE_MOVE), GameStatus.CHECKMATE, startProfile = settled)
        ok(w.session.start())

        ok(w.session.submit(UciMove("a1a8")))

        val withK16 = PuzzleRating.update(1200, 700, win = true, ratedAttempts = 20)
        assertEquals(withK16, w.profile.rating)
        assertNotEquals(PuzzleRating.update(1200, 700, win = true, ratedAttempts = 0), withK16)
        assertEquals(21, w.profile.ratedAttempts)
    }

    @Test
    fun streakCountsFirstTrySolvesInARowAndResetsOnAnythingElse() = runBlocking {
        val repo = FakePuzzleRepository(listOf(fx(ONE_MOVE), fx(TWO_MATES), fx(PROMOTION)))
        val a = World(fx(ONE_MOVE), GameStatus.CHECKMATE, repo = repo)
        ok(a.session.start())
        ok(a.session.submit(UciMove("a1a8")))
        assertEquals(1, repo.profile.value.streak)

        val b = World(fx(TWO_MATES), GameStatus.CHECKMATE, repo = repo)
        ok(b.session.start())
        ok(b.session.submit(UciMove("a1a8")))
        assertEquals(2, repo.profile.value.streak)
        assertEquals(2, repo.profile.value.bestStreak)

        val c = World(fx(PROMOTION), extraLegal = mapOf(1 to listOf("a7a8n")), repo = repo)
        scriptOffLine(c.engine, c.puzzle, 1, "a7a8n")
        ok(c.session.start())
        ok(c.session.submit(UciMove("a7a8n")))
        assertEquals(0, repo.profile.value.streak)
        assertEquals(2, repo.profile.value.bestStreak)
        ok(c.session.submit(UciMove("a7a8q")))
        assertEquals("solving it later does not restore the streak", 0, repo.profile.value.streak)
        assertEquals(3, repo.profile.value.ratedAttempts)
    }

    @Test
    fun aThemeChosenDuringThePuzzle_isNotOverwritten() = runBlocking {
        val w = World(fx(MULTI_MOVE), extraLegal = mapOf(1 to listOf("g4f4")))
        scriptOffLine(w.engine, w.puzzle, 1, "g4f4")
        ok(w.session.start())
        w.repo.setThemeFilter("pin")

        ok(w.session.submit(UciMove("g4f4")))

        assertEquals("pin", w.profile.themeFilter)
    }

    // ---- failures leave the session as it was -----------------------------------------------------------

    @Test
    fun engineFailureOnAMove_changesNothingAndTheMoveCanBeRepeated() = runBlocking {
        val w = World(fx(MULTI_MOVE), extraLegal = mapOf(1 to listOf("g4f4")))
        ok(w.session.start())

        // g4f4 was never scripted: the fake engine fails
        assertEquals(Result.Err(AppError.EngineFailure("unscripted")), w.session.submit(UciMove("g4f4")))
        assertTrue(w.repo.attempts.isEmpty())
        assertEquals(PuzzleProfile.NEW, w.profile)

        scriptOffLine(w.engine, w.puzzle, 1, "g4f4")
        assertTrue(ok(w.session.submit(UciMove("g4f4"))) is PuzzleStep.Wrong)
    }

    @Test
    fun engineFailureOnTheReply_doesNotAdvanceTheLine() = runBlocking {
        val w = World(fx(MULTI_MOVE))
        val p = w.puzzle
        ok(w.session.start())
        w.engine.givenSnapshotError(record(p, 3), AppError.EngineFailure("reply"))

        assertEquals(Result.Err(AppError.EngineFailure("reply")), w.session.submit(p.moves[1]))

        scriptLine(w.engine, p)
        val again = ok(w.session.submit(p.moves[1])) as PuzzleStep.Continue
        assertEquals(1, again.state.step)
    }

    @Test
    fun storageFailure_changesNothingAndTheCallCanBeRepeated() = runBlocking {
        val w = World(fx(ONE_MOVE), GameStatus.CHECKMATE, extraLegal = mapOf(1 to listOf("g1h1")))
        scriptOffLine(w.engine, w.puzzle, 1, "g1h1")
        ok(w.session.start())
        w.repo.failWith = AppError.Unknown

        assertEquals(Result.Err(AppError.Unknown), w.session.submit(UciMove("g1h1")))
        assertEquals(Result.Err(AppError.Unknown), w.session.submit(UciMove("a1a8")))
        assertEquals(Result.Err(AppError.Unknown), w.session.hint())
        assertEquals(Result.Err(AppError.Unknown), w.session.abandon())

        w.repo.failWith = null
        assertTrue(w.repo.attempts.isEmpty())
        assertEquals(PuzzleProfile.NEW, w.profile)
        val finished = ok(w.session.submit(UciMove("a1a8"))) as PuzzleStep.Finished
        assertEquals("nothing was marked by the failed calls", AttemptOutcome.SOLVED_FIRST_TRY, finished.state.outcome)
        assertEquals(1, w.repo.attempts.size)
    }
}

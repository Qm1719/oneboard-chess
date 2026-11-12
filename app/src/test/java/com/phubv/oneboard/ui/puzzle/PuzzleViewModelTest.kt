package com.phubv.oneboard.ui.puzzle

import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.AttemptOutcome
import com.phubv.oneboard.domain.model.GameStatus
import com.phubv.oneboard.domain.model.Piece
import com.phubv.oneboard.domain.model.PieceColor
import com.phubv.oneboard.domain.model.PieceType
import com.phubv.oneboard.domain.model.Puzzle
import com.phubv.oneboard.domain.model.PuzzleProfile
import com.phubv.oneboard.domain.model.Result
import com.phubv.oneboard.domain.model.Square
import com.phubv.oneboard.domain.puzzle.PuzzleFeedback
import com.phubv.oneboard.domain.puzzle.PuzzleFixtures
import com.phubv.oneboard.domain.puzzle.PuzzleFixtures.MULTI_MOVE
import com.phubv.oneboard.domain.puzzle.PuzzleFixtures.ONE_MOVE
import com.phubv.oneboard.domain.puzzle.PuzzleFixtures.PROMOTION
import com.phubv.oneboard.domain.puzzle.PuzzleFixtures.TWO_MATES
import com.phubv.oneboard.domain.puzzle.PuzzleSelector
import com.phubv.oneboard.domain.puzzle.PuzzleSessionFactory
import com.phubv.oneboard.domain.puzzle.record
import com.phubv.oneboard.domain.puzzle.scriptLine
import com.phubv.oneboard.domain.puzzle.scriptOffLine
import com.phubv.oneboard.domain.puzzle.snapshot
import com.phubv.oneboard.domain.repo.Sfx
import com.phubv.oneboard.domain.usecase.PlayMoveSoundUseCase
import com.phubv.oneboard.domain.usecase.puzzle.ImportPuzzlesUseCase
import com.phubv.oneboard.domain.usecase.puzzle.NextPuzzleUseCase
import com.phubv.oneboard.domain.usecase.puzzle.ObservePuzzleProfileUseCase
import com.phubv.oneboard.domain.usecase.puzzle.SetPuzzleThemeUseCase
import com.phubv.oneboard.fakes.FakeChessEngine
import com.phubv.oneboard.fakes.FakePuzzleRepository
import com.phubv.oneboard.fakes.FakeSettingsRepository
import com.phubv.oneboard.fakes.FakeSoundEffects
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

// AC-12, AC-13, AC-15, AC-17 (screen logic; the rules themselves are tested in PuzzleSessionTest)
@OptIn(ExperimentalCoroutinesApi::class)
class PuzzleViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun test(block: suspend TestScope.() -> Unit) = runTest(dispatcher.scheduler) { block() }

    private fun fx(id: String) = PuzzleFixtures.get(id)

    private fun sq(name: String) = Square.fromName(name)!!

    private fun tap(name: String) = PuzzleUiEvent.SquareTapped(sq(name))

    private val whiteRook = Piece(PieceColor.WHITE, PieceType.ROOK)

    private val sounds = FakeSoundEffects()

    private inner class World(puzzles: List<Puzzle>) {
        val repo = FakePuzzleRepository(puzzles)
        val engine = FakeChessEngine()
        private var now = 1_000L

        /**
         * Scripts [puzzle]'s line; [pieces] puts pieces on the board of the snapshot after k moves
         * (the fake engine's boards are empty, but the screen needs the user's pieces to select them).
         */
        fun script(
            puzzle: Puzzle,
            finalStatus: GameStatus = GameStatus.ONGOING,
            extraLegal: Map<Int, List<String>> = emptyMap(),
            pieces: Map<Int, Map<String, Piece>> = emptyMap(),
        ) {
            scriptLine(engine, puzzle, finalStatus, extraLegal)
            pieces.forEach { (k, onSquares) ->
                val legal = listOfNotNull(puzzle.moves.getOrNull(k)?.value) + extraLegal[k].orEmpty()
                val board = MutableList<Piece?>(64) { null }
                onSquares.forEach { (name, piece) -> board[sq(name).index] = piece }
                engine.givenSnapshot(record(puzzle, k), snapshot(puzzle, k, legal, GameStatus.ONGOING).copy(board = board))
            }
        }

        fun viewModel() = PuzzleViewModel(
            importPuzzles = ImportPuzzlesUseCase(repo),
            nextPuzzle = NextPuzzleUseCase(repo, PuzzleSelector(repo)),
            sessions = PuzzleSessionFactory(engine, repo) { now += 10; now },
            setTheme = SetPuzzleThemeUseCase(repo),
            observeProfile = ObservePuzzleProfileUseCase(repo),
            playMoveSound = PlayMoveSoundUseCase(sounds, FakeSettingsRepository()),
        )
    }

    private fun PuzzleViewModel.solving() = uiState.value as PuzzleUiState.Solving

    private fun oneMoveWorld(extraLegal: Map<Int, List<String>> = emptyMap()): World {
        val w = World(listOf(fx(ONE_MOVE)))
        w.script(fx(ONE_MOVE), GameStatus.CHECKMATE, extraLegal, pieces = mapOf(1 to mapOf("a1" to whiteRook)))
        return w
    }

    // ---- AC-12, AC-13: opening a puzzle ------------------------------------------------------

    @Test
    fun opening_importsThenShowsTheFenAndAfterWhileTheOpponentsMoveSlides() = test {
        val w = oneMoveWorld()
        val vm = w.viewModel()
        assertEquals(PuzzleUiState.Importing, vm.uiState.value)

        runCurrent()
        val first = vm.solving()
        assertEquals(1, w.repo.importCalls)
        assertEquals("fen-fxOne1-0", first.board.snapshot.fen) // the FEN, before the opponent's move
        assertTrue(first.busy)
        assertNull(first.feedback)
        assertTrue("turned to the user's side", first.board.userIsWhite)

        advanceTimeBy(PuzzleViewModel.OPPONENT_DELAY_MS - 1)
        runCurrent()
        assertEquals("fen-fxOne1-0", vm.solving().board.snapshot.fen)

        advanceTimeBy(1)
        runCurrent()
        val ready = vm.solving()
        assertEquals("fen-fxOne1-1", ready.board.snapshot.fen)
        assertEquals(PuzzleFeedback.YOUR_TURN, ready.feedback)
        assertFalse(ready.busy)
        assertFalse(ready.isRepeat)
    }

    @Test
    fun importFailure_showsTheErrorAndRetryWorks() = test {
        val w = oneMoveWorld()
        w.repo.importResult = Result.Err(AppError.PuzzleImportFailed)
        val vm = w.viewModel()
        advanceUntilIdle()
        assertEquals(PuzzleUiState.Error(AppError.PuzzleImportFailed), vm.uiState.value)

        w.repo.importResult = null
        vm.onEvent(PuzzleUiEvent.Retry)
        advanceUntilIdle()

        assertEquals(2, w.repo.importCalls)
        assertEquals("fen-fxOne1-1", vm.solving().board.snapshot.fen)
    }

    @Test
    fun engineUnavailable_whileStarting_isShownAsAnError() = test {
        val w = oneMoveWorld()
        w.engine.givenSnapshotError(record(fx(ONE_MOVE), 0), AppError.EngineUnavailable)
        val vm = w.viewModel()
        advanceUntilIdle()

        assertEquals(PuzzleUiState.Error(AppError.EngineUnavailable), vm.uiState.value)
    }

    // ---- AC-17: empty and repeat -------------------------------------------------------------

    @Test
    fun themeWithoutPuzzles_showsEmpty_andAllThemesLoadsAPuzzle() = test {
        val w = oneMoveWorld()
        w.repo.profile.value = PuzzleProfile.NEW.copy(themeFilter = "fork") // fxOne1 has no fork
        val vm = w.viewModel()
        advanceUntilIdle()
        assertEquals(PuzzleUiState.Empty(themeFilter = "fork"), vm.uiState.value)

        vm.onEvent(PuzzleUiEvent.AllThemes)
        advanceUntilIdle()

        assertNull(w.repo.profile.value.themeFilter)
        assertEquals("fen-fxOne1-1", vm.solving().board.snapshot.fen)
    }

    @Test
    fun themeChosenElsewhere_whileEmpty_loadsAPuzzle() = test {
        val w = oneMoveWorld()
        w.repo.profile.value = PuzzleProfile.NEW.copy(themeFilter = "fork")
        val vm = w.viewModel()
        advanceUntilIdle()

        w.repo.setThemeFilter("backRankMate") // what S07 does
        advanceUntilIdle()

        assertEquals("fen-fxOne1-1", vm.solving().board.snapshot.fen)
        assertEquals("backRankMate", vm.profile.value.themeFilter)
    }

    @Test
    fun everyPuzzleSolved_showsTheRepeatNote() = test {
        val w = oneMoveWorld()
        w.repo.attempts += com.phubv.oneboard.domain.model.PuzzleAttempt(
            puzzleId = ONE_MOVE, startedAt = 1, finishedAt = 2, outcome = AttemptOutcome.SOLVED_FIRST_TRY,
            ratingBefore = 1200, ratingAfter = 1210, id = 99,
        )
        val vm = w.viewModel()
        advanceUntilIdle()

        assertTrue(vm.solving().isRepeat)
    }

    // ---- AC-13, AC-14: moves -----------------------------------------------------------------

    @Test
    fun tapOwnPiece_showsTheEnginesTargets_andOtherTapsPlayNothing() = test {
        val w = oneMoveWorld()
        val vm = w.viewModel()
        advanceUntilIdle()

        vm.onEvent(tap("a1"))
        assertEquals(sq("a1"), vm.solving().board.selection)
        assertEquals(setOf(sq("a8")), vm.solving().board.targets)

        vm.onEvent(tap("h5")) // empty, not a target
        assertNull(vm.solving().board.selection)
        assertTrue(w.repo.attempts.isEmpty())
    }

    @Test
    fun lastCorrectMove_solvesWithATickAndTheRatingChange() = test {
        val w = oneMoveWorld()
        val vm = w.viewModel()
        advanceUntilIdle()

        vm.onEvent(tap("a1"))
        vm.onEvent(tap("a8"))
        advanceUntilIdle()

        val solved = vm.uiState.value as PuzzleUiState.Solved
        assertEquals(AttemptOutcome.SOLVED_FIRST_TRY, solved.outcome)
        assertTrue(solved.ratingDelta > 0)
        assertEquals(700, solved.puzzleRating)
        assertEquals(BoardMark(sq("a8"), MarkKind.CORRECT), solved.board.mark)
        assertEquals(1200 + solved.ratingDelta, vm.profile.value.rating)
        assertEquals(1, w.repo.attempts.size)
    }

    @Test
    fun correctMoveThatIsNotTheLast_showsATickThenPlaysTheReply() = test {
        val p = fx(MULTI_MOVE)
        val w = World(listOf(p))
        w.script(p, pieces = mapOf(1 to mapOf("g4" to Piece(PieceColor.WHITE, PieceType.QUEEN))))
        val vm = w.viewModel()
        advanceUntilIdle()

        vm.onEvent(tap("g4"))
        vm.onEvent(tap("e2"))
        runCurrent()
        val afterUser = vm.solving()
        assertEquals("fen-fxMult-2", afterUser.board.snapshot.fen)
        assertEquals(BoardMark(sq("e2"), MarkKind.CORRECT), afterUser.board.mark)
        assertTrue(afterUser.busy)

        advanceTimeBy(PuzzleViewModel.REPLY_DELAY_MS)
        runCurrent()
        val afterReply = vm.solving()
        assertEquals("fen-fxMult-3", afterReply.board.snapshot.fen)
        assertNull(afterReply.board.mark)
        assertEquals(PuzzleFeedback.YOUR_TURN, afterReply.feedback)
        assertFalse(afterReply.busy)
        assertTrue("nothing stored before the first outcome", w.repo.attempts.isEmpty())
    }

    @Test
    fun wrongMove_showsACrossAndTheSamePosition_andTheUserCanTryAgain() = test {
        val p = fx(ONE_MOVE)
        val w = oneMoveWorld(extraLegal = mapOf(1 to listOf("a1a7")))
        scriptOffLine(w.engine, p, 1, "a1a7")
        val vm = w.viewModel()
        advanceUntilIdle()
        val before = vm.solving().board.snapshot

        vm.onEvent(tap("a1"))
        vm.onEvent(tap("a7"))
        advanceUntilIdle()

        val wrong = vm.solving()
        assertEquals(PuzzleFeedback.WRONG, wrong.feedback)
        assertEquals(BoardMark(sq("a7"), MarkKind.WRONG), wrong.board.mark)
        assertEquals(before.fen, wrong.board.snapshot.fen) // the piece returned
        assertFalse(wrong.busy)

        vm.onEvent(tap("a1"))
        vm.onEvent(tap("a8"))
        advanceUntilIdle()
        assertEquals(AttemptOutcome.SOLVED_AFTER_ERROR, (vm.uiState.value as PuzzleUiState.Solved).outcome)
        assertEquals(listOf(Sfx.PUZZLE_WRONG, Sfx.PUZZLE_CORRECT), sounds.played) // AC-25
    }

    @Test
    fun promotion_opensThePickerOnTheBoard_andThePickedPieceIsPlayed() = test {
        val p = fx(PROMOTION)
        val w = World(listOf(p))
        w.script(
            p,
            extraLegal = mapOf(1 to listOf("a7a8r", "a7a8b", "a7a8n")),
            pieces = mapOf(1 to mapOf("a7" to Piece(PieceColor.WHITE, PieceType.PAWN))),
        )
        val vm = w.viewModel()
        advanceUntilIdle()

        vm.onEvent(tap("a7"))
        vm.onEvent(tap("a8"))
        assertEquals(4, vm.solving().board.promotion?.size)

        vm.onEvent(PuzzleUiEvent.PromotionDismissed) // no move
        assertNull(vm.solving().board.promotion)
        assertNull(vm.solving().board.selection)
        assertTrue(w.repo.attempts.isEmpty())

        vm.onEvent(tap("a7"))
        vm.onEvent(tap("a8"))
        vm.onEvent(PuzzleUiEvent.PromotionChosen(PieceType.QUEEN))
        advanceUntilIdle()

        assertEquals(AttemptOutcome.SOLVED_FIRST_TRY, (vm.uiState.value as PuzzleUiState.Solved).outcome)
    }

    @Test
    fun input_isIgnoredWhileTheOpponentsMoveIsComing() = test {
        val w = oneMoveWorld()
        val vm = w.viewModel()
        runCurrent() // FEN on screen, opponent's move not yet played

        vm.onEvent(PuzzleUiEvent.Hint)
        vm.onEvent(PuzzleUiEvent.ShowSolution)
        vm.onEvent(PuzzleUiEvent.Next)
        advanceUntilIdle()

        assertTrue(w.repo.attempts.isEmpty())
        assertNull(vm.solving().board.hintFrom)
        assertEquals("fen-fxOne1-1", vm.solving().board.snapshot.fen)
    }

    // ---- AC-15: hint and solution ------------------------------------------------------------

    @Test
    fun hint_highlightsTheFromSquare_andTheAttemptCannotRaiseTheRating() = test {
        val w = oneMoveWorld()
        val vm = w.viewModel()
        advanceUntilIdle()

        vm.onEvent(PuzzleUiEvent.Hint)
        advanceUntilIdle()
        assertEquals(sq("a1"), vm.solving().board.hintFrom)
        assertEquals(1, w.repo.attempts.size) // the help decided the attempt: a loss

        vm.onEvent(tap("a1"))
        vm.onEvent(tap("a8"))
        advanceUntilIdle()
        val solved = vm.uiState.value as PuzzleUiState.Solved
        assertEquals(AttemptOutcome.SOLVED_WITH_HELP, solved.outcome)
        assertTrue(solved.ratingDelta <= 0)
    }

    @Test
    fun showSolution_playsTheRestOfTheLine_thenSolvedWithHelp() = test {
        val w = oneMoveWorld()
        val vm = w.viewModel()
        advanceUntilIdle()

        vm.onEvent(PuzzleUiEvent.ShowSolution)
        runCurrent()
        val playing = vm.solving()
        assertTrue(playing.busy)
        assertEquals("fen-fxOne1-2", playing.board.snapshot.fen)

        advanceUntilIdle()
        val solved = vm.uiState.value as PuzzleUiState.Solved
        assertEquals(AttemptOutcome.SOLVED_WITH_HELP, solved.outcome)
        assertTrue(solved.ratingDelta <= 0)
        assertEquals(1, w.repo.attempts.size)
    }

    // ---- leaving a puzzle --------------------------------------------------------------------

    @Test
    fun next_closesTheUnsolvedPuzzleAsAbandoned_andShowsAnother() = test {
        val one = fx(ONE_MOVE)
        val two = fx(TWO_MATES)
        val w = World(listOf(one, two))
        w.script(one, GameStatus.CHECKMATE)
        w.script(two, GameStatus.CHECKMATE)
        val vm = w.viewModel()
        advanceUntilIdle()
        val firstFen = vm.solving().board.snapshot.fen

        vm.onEvent(PuzzleUiEvent.Next)
        advanceUntilIdle()

        val attempt = w.repo.attempts.single()
        assertEquals(AttemptOutcome.ABANDONED, attempt.outcome)
        assertTrue(vm.profile.value.rating < 1200) // a loss (AC-16)
        val secondFen = vm.solving().board.snapshot.fen
        assertTrue("another puzzle", secondFen.substringBeforeLast('-') != firstFen.substringBeforeLast('-'))
    }

    @Test
    fun leave_closesThePuzzleOnce_thenCallsBack() = test {
        val w = oneMoveWorld()
        val vm = w.viewModel()
        advanceUntilIdle()
        var done = 0

        vm.leave { done++ }
        vm.leave { done++ } // a second Back press
        advanceUntilIdle()

        assertEquals(1, done)
        assertEquals(AttemptOutcome.ABANDONED, w.repo.attempts.single().outcome)
    }

    @Test
    fun leave_afterSolving_storesNothingMore() = test {
        val w = oneMoveWorld()
        val vm = w.viewModel()
        advanceUntilIdle()
        vm.onEvent(tap("a1"))
        vm.onEvent(tap("a8"))
        advanceUntilIdle()
        var done = false

        vm.leave { done = true }
        advanceUntilIdle()

        assertTrue(done)
        assertEquals(AttemptOutcome.SOLVED_FIRST_TRY, w.repo.attempts.single().outcome)
        assertNotNull(vm.uiState.value as? PuzzleUiState.Solved)
    }
}

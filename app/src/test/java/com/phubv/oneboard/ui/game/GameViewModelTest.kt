package com.phubv.oneboard.ui.game

import androidx.lifecycle.ViewModelStore
import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.EndReason
import com.phubv.oneboard.domain.model.GameResult
import com.phubv.oneboard.domain.model.GameStatus
import com.phubv.oneboard.domain.model.PieceType
import com.phubv.oneboard.domain.model.Result
import com.phubv.oneboard.domain.model.StrongEval
import com.phubv.oneboard.domain.model.Square
import com.phubv.oneboard.domain.model.UciMove
import com.phubv.oneboard.domain.repo.Settings
import com.phubv.oneboard.domain.repo.Sfx
import com.phubv.oneboard.domain.usecase.PlayMoveSoundUseCase
import com.phubv.oneboard.domain.usecase.game.ColorChoice
import com.phubv.oneboard.domain.usecase.game.GameFixtures
import com.phubv.oneboard.domain.usecase.game.GameFixtures.World
import com.phubv.oneboard.domain.usecase.game.GameFixtures.rec
import com.phubv.oneboard.domain.usecase.game.GameFixtures.snap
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class GameViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun test(block: suspend TestScope.() -> Unit) = runTest(dispatcher.scheduler) { block() }

    private val sounds = FakeSoundEffects()
    private val settings = FakeSettingsRepository()

    private fun World.viewModel() =
        GameViewModel(start, load, play, engineMove, undo, resign, prepareStrong, continueAt, PlayMoveSoundUseCase(sounds, settings))

    private fun sq(name: String) = Square.fromName(name)!!

    private fun GameViewModel.playing() = uiState.value as GameUiState.Playing

    /** White: after e2e4 the engine answers e7e5 after [engineDelay] ms. */
    private fun World.scriptE4E5(engineDelay: Long = 1_000) {
        engine.givenSnapshot(rec("e2e4"), snap(whiteToMove = false))
        engine.givenBestMove(rec("e2e4"), UciMove("e7e5"))
        engine.givenSnapshot(rec("e2e4", "e7e5"), GameFixtures.START_SNAP.copy(fen = "after e5"))
        engine.bestMoveDelayMs = engineDelay
    }

    // AC-03: own piece → exactly its legal targets; other squares play nothing.
    @Test
    fun selection_showsEngineTargets_andOtherTapsPlayNothing() = test {
        val w = World()
        val vm = w.viewModel()
        vm.onEvent(GameUiEvent.Start(ColorChoice.WHITE, 3))
        runCurrent()
        val calls = w.engine.snapshotCalls.size

        vm.onEvent(GameUiEvent.SquareTapped(sq("e2")))
        assertEquals(sq("e2"), vm.playing().selection)
        assertEquals(setOf(sq("e3"), sq("e4")), vm.playing().targets)

        vm.onEvent(GameUiEvent.SquareTapped(sq("e7"))) // opponent's piece
        assertNull(vm.playing().selection)
        vm.onEvent(GameUiEvent.SquareTapped(sq("e2")))
        vm.onEvent(GameUiEvent.SquareTapped(sq("a5"))) // not a target
        assertNull(vm.playing().selection)
        runCurrent()
        assertEquals(calls, w.engine.snapshotCalls.size)
    }

    // AC-03, AC-06: a target plays the move; the engine thinks at once, input is locked, then it replies.
    @Test
    fun userMove_thenEngineReply_withLockedBoard() = test {
        val w = World().apply { scriptE4E5() }
        val vm = w.viewModel()
        vm.onEvent(GameUiEvent.Start(ColorChoice.WHITE, 3))
        runCurrent()

        vm.onEvent(GameUiEvent.SquareTapped(sq("e2")))
        vm.onEvent(GameUiEvent.SquareTapped(sq("e4")))
        runCurrent()
        assertTrue(vm.playing().thinking)
        assertTrue(vm.playing().canUndo)

        vm.onEvent(GameUiEvent.SquareTapped(sq("g1"))) // locked while thinking
        assertNull(vm.playing().selection)

        advanceUntilIdle()
        assertFalse(vm.playing().thinking)
        assertEquals(rec("e2e4", "e7e5"), vm.playing().game.record)
    }

    // AC-02: as Black, the engine makes the first move.
    @Test
    fun userBlack_engineMovesFirst() = test {
        val w = World()
        w.engine.givenBestMove(rec(), UciMove("e2e4"))
        w.engine.givenSnapshot(rec("e2e4"), snap(whiteToMove = false))
        val vm = w.viewModel()

        vm.onEvent(GameUiEvent.Start(ColorChoice.BLACK, 2))
        runCurrent()
        assertTrue(vm.playing().thinking)
        assertFalse(vm.playing().canUndo)

        advanceUntilIdle()
        assertFalse(vm.playing().thinking)
        assertEquals(rec("e2e4"), vm.playing().game.record)
    }

    // AC-04: several moves with the same from and to open the picker; dismiss plays nothing.
    @Test
    fun promotion_pickerAndDismiss() = test {
        val w = World()
        val promo = snap(
            whiteToMove = true,
            legal = listOf("e7e8q", "e7e8r", "e7e8b", "e7e8n"),
            pieces = mapOf("e7" to GameFixtures.WP),
        )
        w.engine.givenSnapshot(rec(), promo)
        w.engine.givenSnapshot(rec("e7e8n"), snap(whiteToMove = false))
        w.engine.bestMoveDelayMs = 10_000
        val vm = w.viewModel()
        vm.onEvent(GameUiEvent.Start(ColorChoice.WHITE, 3))
        runCurrent()

        vm.onEvent(GameUiEvent.SquareTapped(sq("e7")))
        vm.onEvent(GameUiEvent.SquareTapped(sq("e8")))
        val picker = vm.uiState.value as GameUiState.Promotion
        assertEquals(4, picker.choices.size)

        vm.onEvent(GameUiEvent.PromotionDismissed)
        runCurrent()
        assertEquals(rec(), vm.playing().game.record)

        vm.onEvent(GameUiEvent.SquareTapped(sq("e7")))
        vm.onEvent(GameUiEvent.SquareTapped(sq("e8")))
        vm.onEvent(GameUiEvent.PromotionChosen(PieceType.KNIGHT))
        runCurrent()
        assertEquals(rec("e7e8n"), vm.playing().game.record)
    }

    // AC-07: New game while thinking stops the search; its move is never applied.
    @Test
    fun newGame_whileThinking_dropsSearch() = test {
        val w = World().apply { scriptE4E5(engineDelay = 3_000) }
        val vm = w.viewModel()
        vm.onEvent(GameUiEvent.Start(ColorChoice.WHITE, 3))
        runCurrent()
        vm.onEvent(GameUiEvent.SquareTapped(sq("e2")))
        vm.onEvent(GameUiEvent.SquareTapped(sq("e4")))
        advanceTimeBy(1_000)

        vm.onEvent(GameUiEvent.Start(ColorChoice.WHITE, 4))
        advanceUntilIdle()

        assertEquals(1, w.engine.cancelledSearches)
        assertEquals(rec(), vm.playing().game.record)
        assertEquals(4, vm.playing().game.level)
        assertFalse(rec("e2e4", "e7e5") in w.engine.snapshotCalls)
        assertTrue(w.repo.games.none { it.record == rec("e2e4", "e7e5") })
    }

    // AC-07, AC-08: Undo while thinking stops the search and takes back only the user's move.
    @Test
    fun undo_whileThinking_takesBackUserMoveOnly() = test {
        val w = World().apply { scriptE4E5(engineDelay = 3_000) }
        val vm = w.viewModel()
        vm.onEvent(GameUiEvent.Start(ColorChoice.WHITE, 3))
        runCurrent()
        vm.onEvent(GameUiEvent.SquareTapped(sq("e2")))
        vm.onEvent(GameUiEvent.SquareTapped(sq("e4")))
        advanceTimeBy(500)

        vm.onEvent(GameUiEvent.Undo)
        advanceUntilIdle()

        assertEquals(1, w.engine.cancelledSearches)
        assertEquals(rec(), vm.playing().game.record)
        assertFalse(vm.playing().thinking)
        assertFalse(vm.playing().canUndo)
    }

    // AC-08: Undo on the user's turn takes back two half-moves.
    @Test
    fun undo_onUsersTurn_takesBackTwo() = test {
        val w = World().apply { scriptE4E5(engineDelay = 0) }
        val vm = w.viewModel()
        vm.onEvent(GameUiEvent.Start(ColorChoice.WHITE, 3))
        runCurrent()
        vm.onEvent(GameUiEvent.SquareTapped(sq("e2")))
        vm.onEvent(GameUiEvent.SquareTapped(sq("e4")))
        advanceUntilIdle()
        assertEquals(rec("e2e4", "e7e5"), vm.playing().game.record)

        vm.onEvent(GameUiEvent.Undo)
        advanceUntilIdle()
        assertEquals(rec(), vm.playing().game.record)
    }

    // AC-05, AC-07: Resign while thinking stops the search; the engine wins by resignation.
    @Test
    fun resign_whileThinking() = test {
        val w = World().apply { scriptE4E5(engineDelay = 3_000) }
        val vm = w.viewModel()
        vm.onEvent(GameUiEvent.Start(ColorChoice.WHITE, 3))
        runCurrent()
        vm.onEvent(GameUiEvent.SquareTapped(sq("e2")))
        vm.onEvent(GameUiEvent.SquareTapped(sq("e4")))
        advanceTimeBy(100)

        vm.onEvent(GameUiEvent.Resign)
        advanceUntilIdle()

        val finished = vm.uiState.value as GameUiState.Finished
        assertEquals(GameResult.BLACK_WINS, finished.result)
        assertEquals(EndReason.RESIGNATION, finished.reason)
        assertEquals(1, w.engine.cancelledSearches)
    }

    // AC-25: one sound for the user's move and one for the engine's reply; none for start or undo.
    @Test
    fun eachHalfMove_makesOneSound_startAndUndoAreSilent() = test {
        val w = World()
        w.scriptE4E5()
        val vm = w.viewModel()
        vm.onEvent(GameUiEvent.Start(ColorChoice.WHITE, 3))
        runCurrent()
        assertEquals(emptyList<Sfx>(), sounds.played)

        vm.onEvent(GameUiEvent.SquareTapped(sq("e2")))
        vm.onEvent(GameUiEvent.SquareTapped(sq("e4")))
        runCurrent()
        assertEquals(listOf(Sfx.MOVE), sounds.played)

        advanceUntilIdle()
        assertEquals(listOf(Sfx.MOVE, Sfx.MOVE), sounds.played)

        vm.onEvent(GameUiEvent.Undo)
        advanceUntilIdle()
        assertEquals(listOf(Sfx.MOVE, Sfx.MOVE), sounds.played)
    }

    // AC-25: the move that ends the game makes the game-end sound; with the setting off, nothing.
    @Test
    fun matingMove_makesTheGameEndSound_andSettingOffIsSilent() = test {
        val w = World()
        w.engine.givenSnapshot(rec("e2e4"), snap(whiteToMove = false, status = GameStatus.CHECKMATE))
        val vm = w.viewModel()
        vm.onEvent(GameUiEvent.Start(ColorChoice.WHITE, 3))
        runCurrent()
        vm.onEvent(GameUiEvent.SquareTapped(sq("e2")))
        vm.onEvent(GameUiEvent.SquareTapped(sq("e4")))
        advanceUntilIdle()
        assertEquals(listOf(Sfx.GAME_END), sounds.played)

        settings.current.value = Settings(moveSounds = false)
        sounds.played.clear()
        val vm2 = World().also { it.scriptE4E5() }.viewModel()
        vm2.onEvent(GameUiEvent.Start(ColorChoice.WHITE, 3))
        runCurrent()
        vm2.onEvent(GameUiEvent.SquareTapped(sq("e2")))
        vm2.onEvent(GameUiEvent.SquareTapped(sq("e4")))
        advanceUntilIdle()
        assertEquals(emptyList<Sfx>(), sounds.played)
    }

    // AC-05: the engine's status ends the game at once and the board is locked.
    @Test
    fun checkmate_finishes_andLocksBoard() = test {
        val w = World()
        w.engine.givenSnapshot(rec("e2e4"), snap(whiteToMove = false, status = GameStatus.CHECKMATE))
        val vm = w.viewModel()
        vm.onEvent(GameUiEvent.Start(ColorChoice.WHITE, 3))
        runCurrent()
        vm.onEvent(GameUiEvent.SquareTapped(sq("e2")))
        vm.onEvent(GameUiEvent.SquareTapped(sq("e4")))
        advanceUntilIdle()

        val finished = vm.uiState.value as GameUiState.Finished
        assertEquals(GameResult.WHITE_WINS, finished.result)
        assertEquals(EndReason.CHECKMATE, finished.reason)
        assertTrue(w.engine.bestMoveCalls.isEmpty())
        vm.onEvent(GameUiEvent.SquareTapped(sq("g1")))
        assertTrue(vm.uiState.value is GameUiState.Finished)
    }

    // AC-07: leaving the screen (ViewModel cleared) stops the search; nothing is saved after.
    @Test
    fun cleared_whileThinking_stopsSearch() = test {
        val w = World().apply { scriptE4E5(engineDelay = 3_000) }
        val vm = w.viewModel()
        val store = ViewModelStore().apply { put("game", vm) }
        vm.onEvent(GameUiEvent.Start(ColorChoice.WHITE, 3))
        runCurrent()
        vm.onEvent(GameUiEvent.SquareTapped(sq("e2")))
        vm.onEvent(GameUiEvent.SquareTapped(sq("e4")))
        advanceTimeBy(200)

        store.clear()
        advanceUntilIdle()
        assertEquals(1, w.engine.cancelledSearches)
        assertTrue(w.repo.games.none { it.record == rec("e2e4", "e7e5") })
    }

    // AC-29: an engine failure during its turn shows the error state.
    @Test
    fun engineFailure_showsError() = test {
        val w = World()
        w.engine.givenBestMoveError(rec(), AppError.EngineFailure("panic"))
        val vm = w.viewModel()
        vm.onEvent(GameUiEvent.Start(ColorChoice.BLACK, 3))
        advanceUntilIdle()
        assertEquals(GameUiState.Error(AppError.EngineFailure("panic")), vm.uiState.value)
    }

    // AC-10: resuming a game where the engine owes a move starts the search.
    @Test
    fun resume_engineToMove_startsSearch() = test {
        val w = World()
        w.start(ColorChoice.BLACK, 3)
        w.engine.givenBestMove(rec(), UciMove("e2e4"))
        w.engine.givenSnapshot(rec("e2e4"), snap(whiteToMove = false))
        val vm = w.viewModel()

        vm.onEvent(GameUiEvent.Resume)
        runCurrent()
        assertTrue(vm.playing().thinking)
        advanceUntilIdle()
        assertEquals(rec("e2e4"), vm.playing().game.record)
    }

    // AC-37: a level-7 game shows "Preparing engine" with progress, then starts once ready.
    @Test
    fun start_level7_preparesEngineFirst() = test {
        val w = World()
        w.engine.prepareDelayMs = 2_000
        val vm = w.viewModel()
        vm.onEvent(GameUiEvent.Start(ColorChoice.WHITE, 7))
        runCurrent()
        assertEquals(GameUiState.PreparingEngine(0f), vm.uiState.value)
        assertTrue(w.repo.games.isEmpty())

        advanceUntilIdle()
        assertEquals(7, vm.playing().game.level)
        assertEquals(StrongEval.READY, vm.engineCapabilities.value.strongEval)
        assertEquals(1, w.engine.prepareCalls)
    }

    // AC-37, NFR-P6: levels 1-6 never prepare the networks.
    @Test
    fun start_level6_neverPrepares() = test {
        val w = World()
        val vm = w.viewModel()
        vm.onEvent(GameUiEvent.Start(ColorChoice.WHITE, 6))
        advanceUntilIdle()
        assertEquals(6, vm.playing().game.level)
        assertEquals(0, w.engine.prepareCalls)
        assertEquals(StrongEval.NOT_PREPARED, vm.engineCapabilities.value.strongEval)
    }

    // AC-37: a failed set-up shows the reason and keeps the current game; levels 1-6 still start.
    @Test
    fun start_level8_notEnoughStorage_keepsCurrentGame() = test {
        val w = World()
        w.start(ColorChoice.WHITE, 3)
        w.engine.prepareStrongEvalResult = Result.Err(AppError.NotEnoughStorage)
        val vm = w.viewModel()

        vm.onEvent(GameUiEvent.Start(ColorChoice.WHITE, 8))
        advanceUntilIdle()
        assertEquals(GameUiState.Error(AppError.NotEnoughStorage), vm.uiState.value)
        assertEquals(StrongEval.UNAVAILABLE, vm.engineCapabilities.value.strongEval)
        assertEquals(AppError.NotEnoughStorage, vm.engineCapabilities.value.failure)
        assertEquals(1, w.repo.games.size)
        assertNull(w.repo.games.single().result)

        vm.onEvent(GameUiEvent.Start(ColorChoice.WHITE, 5))
        advanceUntilIdle()
        assertEquals(5, vm.playing().game.level)
    }

    // AC-37: a resumed level-7 game whose networks fail offers "Continue at level 6".
    @Test
    fun resume_level7_unavailable_continueAtLevel6() = test {
        val w = World()
        w.start(ColorChoice.WHITE, 7)
        w.engine.prepareStrongEvalResult = Result.Err(AppError.StrongEvalUnavailable)
        val vm = w.viewModel()

        vm.onEvent(GameUiEvent.Resume)
        advanceUntilIdle()
        assertEquals(GameUiState.StrongEvalFailed(AppError.StrongEvalUnavailable), vm.uiState.value)

        vm.onEvent(GameUiEvent.ContinueAtLevel6)
        advanceUntilIdle()
        assertEquals(6, vm.playing().game.level)
        assertEquals(6, w.repo.games.single().level)
        assertEquals(rec(), vm.playing().game.record)
    }

    // AC-37: "Try again" prepares again and opens the game when it works.
    @Test
    fun resume_level8_unavailable_tryAgainSucceeds() = test {
        val w = World()
        w.start(ColorChoice.WHITE, 8)
        w.engine.prepareStrongEvalResult = Result.Err(AppError.StrongEvalUnavailable)
        val vm = w.viewModel()
        vm.onEvent(GameUiEvent.Resume)
        advanceUntilIdle()
        assertTrue(vm.uiState.value is GameUiState.StrongEvalFailed)

        w.engine.prepareStrongEvalResult = Result.Ok(Unit)
        vm.onEvent(GameUiEvent.RetryStrongEval)
        advanceUntilIdle()
        assertEquals(8, vm.playing().game.level)
        assertEquals(2, w.engine.prepareCalls)
    }
}

package com.phubv.oneboard.domain.usecase.game

import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.EndReason
import com.phubv.oneboard.domain.model.GameResult
import com.phubv.oneboard.domain.model.GameStatus
import com.phubv.oneboard.domain.model.Result
import com.phubv.oneboard.domain.model.UciMove
import com.phubv.oneboard.domain.model.UserColor
import com.phubv.oneboard.domain.model.getOrNull
import com.phubv.oneboard.domain.usecase.game.GameFixtures.World
import com.phubv.oneboard.domain.usecase.game.GameFixtures.rec
import com.phubv.oneboard.domain.usecase.game.GameFixtures.snap
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GameUseCasesTest {

    private suspend fun World.started(color: ColorChoice) = start(color, 3).getOrNull()!!

    // AC-02
    @Test
    fun start_asWhite_isUsersTurn_asBlack_engineMovesFirst() = runTest {
        val w = World()
        val white = w.started(ColorChoice.WHITE)
        assertEquals(UserColor.WHITE, white.game.userColor)
        assertTrue(white.isUserTurn)
        assertEquals(rec(), white.game.record)

        val black = w.started(ColorChoice.BLACK)
        assertEquals(UserColor.BLACK, black.game.userColor)
        assertTrue(black.isEngineTurn)
        assertEquals(3, black.game.level)
    }

    // AC-02
    @Test
    fun start_random_usesInjectedRandom() = runTest {
        assertEquals(UserColor.BLACK, World().started(ColorChoice.RANDOM).game.userColor)
    }

    // AC-02, AC-29: an engine that cannot answer does not replace the unfinished game.
    @Test
    fun start_engineError_keepsCurrentGame() = runTest {
        val w = World()
        val first = w.started(ColorChoice.WHITE)
        w.engine.givenSnapshotError(rec(), AppError.EngineUnavailable)

        assertEquals(Result.Err(AppError.EngineUnavailable), w.start(ColorChoice.WHITE, 3))
        assertNull(w.repo.games.single { it.id == first.game.id }.result)
    }

    // AC-03: a move that is not listed is rejected with no engine call.
    @Test
    fun userMove_acceptedOnlyIfListed() = runTest {
        val w = World()
        val s = w.started(ColorChoice.WHITE)
        val callsBefore = w.engine.snapshotCalls.size

        assertEquals(Result.Err(AppError.IllegalMove(0)), w.play(s, UciMove("e2e5")))
        assertEquals(callsBefore, w.engine.snapshotCalls.size)

        w.engine.givenSnapshot(rec("e2e4"), snap(whiteToMove = false))
        val next = w.play(s, UciMove("e2e4")).getOrNull()!!
        assertEquals(rec("e2e4"), next.game.record)
        assertTrue(next.isEngineTurn)
        assertEquals(rec("e2e4"), w.repo.games.last().record) // saved (AC-10)
    }

    // AC-03: no move on the engine's turn.
    @Test
    fun userMove_rejectedOnEngineTurn() = runTest {
        val w = World()
        val s = w.started(ColorChoice.BLACK)
        assertEquals(Result.Err(AppError.IllegalMove(0)), w.play(s, UciMove("e2e4")))
    }

    // AC-05: the engine's status ends the game at once.
    @Test
    fun status_endsTheGame() = runTest {
        val w = World()
        val s = w.started(ColorChoice.WHITE)
        w.engine.givenSnapshot(rec("e2e4"), snap(whiteToMove = false, status = GameStatus.CHECKMATE))

        val next = w.play(s, UciMove("e2e4")).getOrNull()!!
        assertEquals(GameResult.WHITE_WINS, next.game.result)
        assertEquals(EndReason.CHECKMATE, next.game.endReason)
        assertTrue(next.isFinished)
        assertFalse(next.isUserTurn)
        assertFalse(next.isEngineTurn)
        assertFalse(next.canUndo)
        assertEquals(GameResult.WHITE_WINS, w.repo.games.last().result)
    }

    // AC-05: every engine status maps to one result and reason.
    @Test
    fun ending_table() {
        val cases = listOf(
            Triple(GameStatus.CHECKMATE, true, GameResult.BLACK_WINS to EndReason.CHECKMATE),
            Triple(GameStatus.CHECKMATE, false, GameResult.WHITE_WINS to EndReason.CHECKMATE),
            Triple(GameStatus.STALEMATE, true, GameResult.DRAW to EndReason.STALEMATE),
            Triple(GameStatus.DRAW_REPETITION, false, GameResult.DRAW to EndReason.REPETITION),
            Triple(GameStatus.DRAW_FIFTY_MOVE, true, GameResult.DRAW to EndReason.FIFTY_MOVE),
            Triple(GameStatus.DRAW_INSUFFICIENT_MATERIAL, true, GameResult.DRAW to EndReason.INSUFFICIENT_MATERIAL),
        )
        for ((status, whiteToMove, expected) in cases) {
            assertEquals("$status $whiteToMove", expected, snap(whiteToMove, status = status).ending())
        }
        assertNull(snap(true).ending())
    }

    // AC-08: on the user's turn, undo takes back the user's move and the engine's reply.
    @Test
    fun undo_twoHalfMoves_onUsersTurn() = runTest {
        val w = World()
        val s = w.started(ColorChoice.WHITE)
        w.engine.givenSnapshot(rec("e2e4", "e7e5"), snap(whiteToMove = true))
        val afterReply = s.copy(game = s.game.copy(record = rec("e2e4", "e7e5")), snapshot = snap(whiteToMove = true))

        val undone = w.undo(afterReply).getOrNull()!!
        assertEquals(rec(), undone.game.record)
        assertTrue(undone.isUserTurn)
        assertEquals(rec(), w.repo.games.last().record)
    }

    // AC-08: before the engine replied, undo takes back only the user's move.
    @Test
    fun undo_oneHalfMove_onEnginesTurn() = runTest {
        val w = World()
        val s = w.started(ColorChoice.WHITE)
        val afterUser = s.copy(game = s.game.copy(record = rec("e2e4")), snapshot = snap(whiteToMove = false))

        val undone = w.undo(afterUser).getOrNull()!!
        assertEquals(rec(), undone.game.record)
    }

    // AC-08: as Black, the engine's first move is not undoable; after a user move it is.
    @Test
    fun undo_disabledWithoutUserMove() = runTest {
        val w = World()
        val s = w.started(ColorChoice.BLACK)
        val afterEngine = s.copy(game = s.game.copy(record = rec("e2e4")), snapshot = snap(whiteToMove = false))
        assertFalse(afterEngine.canUndo)
        assertEquals(Result.Ok(afterEngine), w.undo(afterEngine))

        val afterUser = afterEngine.copy(
            game = afterEngine.game.copy(record = rec("e2e4", "e7e5")),
            snapshot = snap(whiteToMove = true),
        )
        assertTrue(afterUser.canUndo)
        w.engine.givenSnapshot(rec("e2e4"), snap(whiteToMove = false))
        assertEquals(rec("e2e4"), w.undo(afterUser).getOrNull()!!.game.record)
    }

    // AC-05: resigning gives the engine the win by resignation, and is saved.
    @Test
    fun resign_engineWins() = runTest {
        val w = World()
        val asBlack = w.resign(w.started(ColorChoice.BLACK))
        assertEquals(GameResult.WHITE_WINS, asBlack.game.result)
        assertEquals(EndReason.RESIGNATION, asBlack.game.endReason)
        assertEquals(EndReason.RESIGNATION, w.repo.games.last().endReason)

        val asWhite = w.resign(w.started(ColorChoice.WHITE))
        assertEquals(GameResult.BLACK_WINS, asWhite.game.result)
    }

    // Decision 2026-11-12: a failed save does not stop the game.
    @Test
    fun saveFailure_keepsPlaying() = runTest {
        val w = World()
        val s = w.started(ColorChoice.WHITE)
        w.repo.failWith = AppError.Unknown
        w.engine.givenSnapshot(rec("e2e4"), snap(whiteToMove = false))

        assertEquals(rec("e2e4"), w.play(s, UciMove("e2e4")).getOrNull()!!.game.record)
    }

    // AC-10: resume loads the stored game and asks the engine for its position.
    @Test
    fun load_resumesUnfinishedGame_orFails() = runTest {
        val w = World()
        assertEquals(Result.Err(AppError.Unknown), w.load())

        val s = w.started(ColorChoice.WHITE)
        val loaded = w.load().getOrNull()!!
        assertEquals(s.game.id, loaded.game.id)
        assertEquals(GameFixtures.START_SNAP, loaded.snapshot)
    }
}

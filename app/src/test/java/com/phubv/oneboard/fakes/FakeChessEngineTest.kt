package com.phubv.oneboard.fakes

import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.EngineLevel
import com.phubv.oneboard.domain.model.GameRecord
import com.phubv.oneboard.domain.model.GameStatus
import com.phubv.oneboard.domain.model.PositionSnapshot
import com.phubv.oneboard.domain.model.Result
import com.phubv.oneboard.domain.model.StrongEval
import com.phubv.oneboard.domain.model.UciMove
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FakeChessEngineTest {

    private val start = GameRecord(GameRecord.START_FEN, emptyList())
    private val afterE4 = GameRecord(GameRecord.START_FEN, listOf(UciMove("e2e4")))

    private fun snapshot(fen: String) = PositionSnapshot(
        fen = fen, whiteToMove = true, board = List(64) { null }, inCheck = false,
        status = GameStatus.ONGOING, legalMoves = emptyList(), sanHistory = emptyList(),
        lastMove = null, halfmoveClock = 0,
    )

    @Test
    fun snapshot_returnsWhatWasScriptedForThatRecord() = runBlocking {
        val engine = FakeChessEngine()
        engine.givenSnapshot(start, snapshot("a"))
        engine.givenSnapshot(afterE4, snapshot("b"))

        assertEquals(Result.Ok(snapshot("b")), engine.snapshot(afterE4))
        assertEquals(Result.Ok(snapshot("a")), engine.snapshot(start))
        assertEquals(listOf(afterE4, start), engine.snapshotCalls)
    }

    @Test
    fun unscriptedCalls_returnEngineFailure() = runBlocking {
        val engine = FakeChessEngine()
        val expected = Result.Err(AppError.EngineFailure("unscripted"))

        assertEquals(expected, engine.snapshot(start))
        assertEquals(expected, engine.bestMove(start, EngineLevel(3)))
        assertEquals(expected, engine.perft("x", 1))
    }

    @Test
    fun scriptedFailures_areReturned() = runBlocking {
        val engine = FakeChessEngine()
        engine.givenSnapshotError(start, AppError.InvalidPosition)
        engine.givenBestMoveError(start, AppError.EngineFailure("busy"))

        assertEquals(Result.Err(AppError.InvalidPosition), engine.snapshot(start))
        assertEquals(Result.Err(AppError.EngineFailure("busy")), engine.bestMove(start, EngineLevel(1)))
    }

    @Test
    fun bestMove_returnsScriptedMoveAndRecordsLevel() = runBlocking {
        val engine = FakeChessEngine()
        engine.givenBestMove(afterE4, UciMove("e7e5"))

        assertEquals(Result.Ok(UciMove("e7e5")), engine.bestMove(afterE4, EngineLevel(5)))
        assertEquals(listOf(afterE4 to EngineLevel(5)), engine.bestMoveCalls)
    }

    @Test
    fun bestMove_waitsForTheScriptedDelay() = runBlocking {
        val engine = FakeChessEngine()
        engine.givenBestMove(start, UciMove("e2e4"))
        engine.bestMoveDelayMs = 50

        val began = System.nanoTime()
        engine.bestMove(start, EngineLevel(2))
        val elapsedMs = (System.nanoTime() - began) / 1_000_000

        assertTrue("elapsed $elapsedMs ms", elapsedMs >= 50)
    }

    @Test
    fun bestMove_cancelledDuringDelay_isCounted() = runBlocking {
        val engine = FakeChessEngine()
        engine.givenBestMove(start, UciMove("e2e4"))
        engine.bestMoveDelayMs = 10_000

        val search = async(start = CoroutineStart.UNDISPATCHED) { engine.bestMove(start, EngineLevel(8)) }
        search.cancel()
        search.join()

        assertTrue(search.isCancelled)
        assertEquals(1, engine.cancelledSearches)
    }

    @Test
    fun prepareStrongEval_success_setsReady() = runBlocking {
        val engine = FakeChessEngine()
        assertEquals(StrongEval.NOT_PREPARED, engine.capabilities.value.strongEval)

        assertEquals(Result.Ok(Unit), engine.prepareStrongEval())
        assertEquals(StrongEval.READY, engine.capabilities.value.strongEval)
    }

    @Test
    fun prepareStrongEval_failure_setsUnavailable() = runBlocking {
        val engine = FakeChessEngine()
        engine.prepareStrongEvalResult = Result.Err(AppError.NotEnoughStorage)

        assertEquals(Result.Err(AppError.NotEnoughStorage), engine.prepareStrongEval())
        assertEquals(StrongEval.UNAVAILABLE, engine.capabilities.value.strongEval)
    }
}

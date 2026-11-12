package com.phubv.oneboard.domain.usecase.game

import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.UciMove
import com.phubv.oneboard.domain.model.getOrNull
import com.phubv.oneboard.domain.usecase.game.GameFixtures.World
import com.phubv.oneboard.domain.usecase.game.GameFixtures.rec
import com.phubv.oneboard.domain.usecase.game.GameFixtures.snap
import kotlinx.coroutines.async
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Virtual time throughout (kotlinx-coroutines-test). */
class RequestEngineMoveUseCaseTest {

    /** User is Black; the engine owes the first move e2e4. */
    private suspend fun World.engineToMove(): GameState {
        val s = start(ColorChoice.BLACK, 3).getOrNull()!!
        engine.givenBestMove(rec(), UciMove("e2e4"))
        engine.givenSnapshot(rec("e2e4"), snap(whiteToMove = false))
        return s
    }

    // AC-06, NFR-P2: an instant reply still waits for the minimum think time.
    @Test
    fun minimumThinkTime_appliesToFastReply() = runTest {
        val w = World()
        val s = w.engineToMove()
        val start = currentTime

        val reply = w.engineMove(s) { s.game.record.moves.size }
        assertEquals(400L, currentTime - start)
        assertEquals(rec("e2e4"), (reply as EngineReply.Moved).state.game.record)
        assertEquals(rec("e2e4"), w.repo.games.last().record)
    }

    // AC-06: a slow reply is not delayed further.
    @Test
    fun minimumThinkTime_doesNotDelaySlowReply() = runTest {
        val w = World()
        val s = w.engineToMove()
        w.engine.bestMoveDelayMs = 1_500
        val start = currentTime

        w.engineMove(s) { s.game.record.moves.size }
        assertEquals(1_500L, currentTime - start)
    }

    // AC-07: cancelling the caller stops the search; nothing is applied or saved.
    @Test
    fun cancel_stopsSearch_andDropsResult() = runTest {
        val w = World()
        val s = w.engineToMove()
        w.engine.bestMoveDelayMs = 2_000
        val saves = w.repo.saveCalls

        val job = async { w.engineMove(s) { s.game.record.moves.size } }
        advanceTimeBy(100)
        job.cancel()
        advanceUntilIdle()

        assertTrue(job.isCancelled)
        assertEquals(1, w.engine.cancelledSearches)
        assertEquals(saves, w.repo.saveCalls)
        assertFalse(rec("e2e4") in w.engine.snapshotCalls)
    }

    // AC-07: a result whose search id was superseded is dropped.
    @Test
    fun staleSearchId_isDropped() = runTest {
        val w = World()
        val s = w.engineToMove()
        w.engine.bestMoveDelayMs = 1_000

        val reply = async { w.engineMove(s) { s.game.record.moves.size } }
        advanceTimeBy(500)
        w.engineMove.invalidate()
        assertEquals(EngineReply.Dropped, reply.await())
        assertEquals(rec(), w.repo.games.last().record)
    }

    // AC-07: a result for a record of another length is dropped.
    @Test
    fun changedRecord_isDropped() = runTest {
        val w = World()
        val s = w.engineToMove()
        var plies = 0
        w.engine.bestMoveDelayMs = 1_000

        val reply = async { w.engineMove(s) { plies } }
        runCurrent()
        plies = 2
        assertEquals(EngineReply.Dropped, reply.await())
    }

    // AC-29: an engine failure is reported; a cancelled search is not an error.
    @Test
    fun engineFailure_isFailed_cancelledIsDropped() = runTest {
        val w = World()
        val s = w.start(ColorChoice.BLACK, 3).getOrNull()!!
        w.engine.givenBestMoveError(rec(), AppError.EngineFailure("panic"))
        assertEquals(EngineReply.Failed(AppError.EngineFailure("panic")), w.engineMove(s) { 0 })

        w.engine.givenBestMoveError(rec(), AppError.SearchCancelled)
        assertEquals(EngineReply.Dropped, w.engineMove(s) { 0 })
    }
}

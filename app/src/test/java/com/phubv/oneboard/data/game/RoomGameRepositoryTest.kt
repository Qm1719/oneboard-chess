package com.phubv.oneboard.data.game

import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.EndReason
import com.phubv.oneboard.domain.model.Game
import com.phubv.oneboard.domain.model.GameRecord
import com.phubv.oneboard.domain.model.GameResult
import com.phubv.oneboard.domain.model.Result
import com.phubv.oneboard.domain.model.UciMove
import com.phubv.oneboard.domain.model.UserColor
import com.phubv.oneboard.domain.model.getOrNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RoomGameRepositoryTest {

    private val dao = FakeGameDao()
    private var clock = 100L
    private val repo = RoomGameRepository(dao) { clock }
    private val start = GameRecord(GameRecord.START_FEN, emptyList())

    private fun Game.withMoves(vararg moves: String, at: Long) =
        copy(record = record.copy(moves = moves.map(::UciMove)), updatedAt = at)

    @Test
    fun empty_hasNothingToResume() = runBlocking {
        assertEquals(Result.Ok(null), repo.getUnfinished())
        assertNull(repo.observeUnfinished().first())
    }

    @Test
    fun startNew_storesAnUnfinishedGame() = runBlocking {
        val game = repo.startNew(start, UserColor.BLACK, 4).getOrNull()!!

        assertEquals(UserColor.BLACK, game.userColor)
        assertEquals(4, game.level)
        assertNull(game.result)
        assertEquals(100L, game.createdAt)
        assertEquals(100L, game.updatedAt)
        assertEquals(Result.Ok(game), repo.getUnfinished())
        assertEquals(game, repo.observeUnfinished().first())
    }

    // AC-10 / FR-09: one unfinished game at most; the replaced one is ABANDONED.
    @Test
    fun startNew_abandonsThePreviousUnfinishedGame() = runBlocking {
        val first = repo.startNew(start, UserColor.WHITE, 2).getOrNull()!!
        clock = 200L
        val second = repo.startNew(start, UserColor.BLACK, 6).getOrNull()!!

        val rows = dao.rows.value
        assertEquals(2, rows.size)
        assertEquals(1, rows.count { it.result == null })
        val old = rows.single { it.id == first.id }
        assertEquals("ABANDONED", old.result)
        assertEquals("ABANDONED", old.endReason)
        assertEquals(200L, old.updatedAt)
        assertEquals(second, repo.getUnfinished().getOrNull())
    }

    // AC-10: saved after every half-move.
    @Test
    fun save_afterEveryHalfMove_keepsTheLatestRecord() = runBlocking {
        var game = repo.startNew(start, UserColor.WHITE, 3).getOrNull()!!
        game = game.withMoves("e2e4", at = 110)
        assertEquals(Result.Ok(Unit), repo.save(game))
        game = game.withMoves("e2e4", "e7e5", at = 120)
        assertEquals(Result.Ok(Unit), repo.save(game))

        val stored = repo.getUnfinished().getOrNull()!!
        assertEquals(listOf("e2e4", "e7e5"), stored.record.moves.map { it.value })
        assertEquals(120L, stored.updatedAt)
        assertEquals(100L, stored.createdAt)
        assertEquals(game, stored)
    }

    // AC-10: process killed -> new repository over the same database sees the same game.
    @Test
    fun relaunch_returnsSamePositionMovesLevelAndColour() = runBlocking {
        var game = repo.startNew(start, UserColor.BLACK, 7).getOrNull()!!
        game = game.withMoves("d2d4", "g8f6", "c2c4", at = 150)
        repo.save(game)

        val afterRestart = RoomGameRepository(dao) { 999L }
        val resumed = afterRestart.getUnfinished().getOrNull()!!

        assertEquals(game, resumed)
        assertEquals(GameRecord.START_FEN, resumed.record.startFen)
        assertEquals(UserColor.BLACK, resumed.userColor)
        assertEquals(7, resumed.level)
    }

    @Test
    fun save_finishedGame_leavesNothingToResume() = runBlocking {
        val game = repo.startNew(start, UserColor.WHITE, 3).getOrNull()!!
        val done = game.copy(result = GameResult.WHITE_WINS, endReason = EndReason.RESIGNATION, updatedAt = 300)

        assertEquals(Result.Ok(Unit), repo.save(done))

        assertEquals(Result.Ok(null), repo.getUnfinished())
        assertNull(repo.observeUnfinished().first())
    }

    @Test
    fun save_staleGameThatWasReplaced_isRefusedAndDoesNotResurrectIt() = runBlocking {
        val old = repo.startNew(start, UserColor.WHITE, 3).getOrNull()!!
        val current = repo.startNew(start, UserColor.WHITE, 3).getOrNull()!!

        val result = repo.save(old.withMoves("e2e4", at = 300))

        assertEquals(Result.Err(AppError.Unknown), result)
        assertEquals(1, dao.rows.value.count { it.result == null })
        assertEquals(current, repo.getUnfinished().getOrNull())
    }

    @Test
    fun save_unknownId_isAnError() = runBlocking {
        val ghost = Game(99, start, UserColor.WHITE, 1, null, null, 0, 0)
        assertEquals(Result.Err(AppError.Unknown), repo.save(ghost))
    }

    @Test
    fun storageFailure_becomesAnErrorResult_neverAnException() = runBlocking {
        val game = repo.startNew(start, UserColor.WHITE, 3).getOrNull()!!
        dao.failWith = IllegalStateException("disk full")

        assertEquals(Result.Err(AppError.Unknown), repo.getUnfinished())
        assertEquals(Result.Err(AppError.Unknown), repo.startNew(start, UserColor.WHITE, 3))
        assertEquals(Result.Err(AppError.Unknown), repo.save(game))
    }

    @Test
    fun corruptUnfinishedRow_isAnError_andDoesNotBlockStartingAgain() = runBlocking {
        dao.rows.value = listOf(
            GameEntity(1, GameRecord.START_FEN, "e2e4 nonsense", "WHITE", 3, null, null, 1, 1),
        )

        assertEquals(Result.Err(AppError.Unknown), repo.getUnfinished())
        assertNull(repo.observeUnfinished().first())

        val fresh = repo.startNew(start, UserColor.WHITE, 3)
        assertTrue(fresh is Result.Ok)
        assertEquals("ABANDONED", dao.rows.value.first { it.id == 1L }.result)
    }
}

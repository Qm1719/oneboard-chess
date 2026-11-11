package com.phubv.oneboard.fakes

import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.EndReason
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
import org.junit.Test

class FakeGameRepositoryTest {

    private val start = GameRecord(GameRecord.START_FEN, emptyList())
    private var clock = 100L
    private val repo = FakeGameRepository(now = { clock })

    @Test
    fun empty_hasNoUnfinishedGame() = runBlocking {
        assertEquals(Result.Ok(null), repo.getUnfinished())
        assertNull(repo.observeUnfinished().first())
    }

    @Test
    fun startNew_createsUnfinishedGame() = runBlocking {
        val game = repo.startNew(start, UserColor.BLACK, 4).getOrNull()!!

        assertEquals(1L, game.id)
        assertEquals(UserColor.BLACK, game.userColor)
        assertEquals(4, game.level)
        assertNull(game.result)
        assertEquals(100L, game.createdAt)
        assertEquals(Result.Ok(game), repo.getUnfinished())
        assertEquals(game, repo.observeUnfinished().first())
    }

    @Test
    fun startNew_abandonsThePreviousUnfinishedGame() = runBlocking {
        val first = repo.startNew(start, UserColor.WHITE, 3).getOrNull()!!
        clock = 200L
        val second = repo.startNew(start, UserColor.WHITE, 5).getOrNull()!!

        val old = repo.games.single { it.id == first.id }
        assertEquals(GameResult.ABANDONED, old.result)
        assertEquals(EndReason.ABANDONED, old.endReason)
        assertEquals(200L, old.updatedAt)
        assertEquals(1, repo.games.count { it.result == null })
        assertEquals(second, repo.observeUnfinished().first())
    }

    @Test
    fun save_replacesTheStoredGame() = runBlocking {
        val game = repo.startNew(start, UserColor.WHITE, 3).getOrNull()!!
        val moved = game.copy(record = start.copy(moves = listOf(UciMove("e2e4"))), updatedAt = 150L)

        assertEquals(Result.Ok(Unit), repo.save(moved))
        assertEquals(Result.Ok(moved), repo.getUnfinished())
        assertEquals(1, repo.saveCalls)
    }

    @Test
    fun save_finishedGame_leavesNoUnfinishedGame() = runBlocking {
        val game = repo.startNew(start, UserColor.WHITE, 3).getOrNull()!!
        repo.save(game.copy(result = GameResult.BLACK_WINS, endReason = EndReason.RESIGNATION))

        assertNull(repo.observeUnfinished().first())
    }

    @Test
    fun save_unknownGame_fails() = runBlocking {
        val game = repo.startNew(start, UserColor.WHITE, 3).getOrNull()!!
        assertEquals(Result.Err(AppError.Unknown), repo.save(game.copy(id = 99)))
    }

    @Test
    fun failWith_failsEveryCallAndChangesNothing() = runBlocking {
        repo.failWith = AppError.Unknown

        assertEquals(Result.Err(AppError.Unknown), repo.getUnfinished())
        assertEquals(Result.Err(AppError.Unknown), repo.startNew(start, UserColor.WHITE, 3))
        assertEquals(0, repo.games.size)
    }

    @Test
    fun seed_makesAGameResumable_andNextIdFollowsIt() = runBlocking {
        val seeded = repo.startNew(start, UserColor.WHITE, 3).getOrNull()!!.copy(id = 7)
        val fresh = FakeGameRepository()
        fresh.seed(seeded)

        assertEquals(Result.Ok(seeded), fresh.getUnfinished())
        assertEquals(8L, fresh.startNew(start, UserColor.WHITE, 3).getOrNull()!!.id)
    }
}

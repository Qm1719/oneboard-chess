package com.phubv.oneboard.domain.usecase.game

import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.Game
import com.phubv.oneboard.domain.model.GameRecord
import com.phubv.oneboard.domain.model.Result
import com.phubv.oneboard.domain.model.UciMove
import com.phubv.oneboard.domain.model.UserColor
import com.phubv.oneboard.fakes.FakeGameRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

// AC-10
class ResumeGameUseCaseTest {

    private val repo = FakeGameRepository()
    private val resume = ResumeGameUseCase(repo)

    @Test
    fun noUnfinishedGame_returnsNull() = runBlocking {
        assertEquals(Result.Ok(null), resume())
    }

    @Test
    fun unfinishedGame_comesBackUnchanged() = runBlocking {
        val game = Game(
            id = 3,
            record = GameRecord(GameRecord.START_FEN, listOf("e2e4", "e7e5").map(::UciMove)),
            userColor = UserColor.BLACK,
            level = 5,
            result = null,
            endReason = null,
            createdAt = 1,
            updatedAt = 2,
        )
        repo.seed(game)

        assertEquals(Result.Ok(game), resume())
    }

    @Test
    fun repositoryError_isPassedOn() = runBlocking {
        repo.failWith = AppError.Unknown
        assertEquals(Result.Err(AppError.Unknown), resume())
    }
}

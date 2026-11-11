package com.phubv.oneboard.fakes

import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.EndReason
import com.phubv.oneboard.domain.model.Game
import com.phubv.oneboard.domain.model.GameRecord
import com.phubv.oneboard.domain.model.GameResult
import com.phubv.oneboard.domain.model.Result
import com.phubv.oneboard.domain.model.UserColor
import com.phubv.oneboard.domain.repo.GameRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

/** In-memory [GameRepository] with an injectable clock and scripted failures. */
class FakeGameRepository(private val now: () -> Long = { 0L }) : GameRepository {

    private val state = MutableStateFlow<List<Game>>(emptyList())
    private var nextId = 1L

    /** Every stored game, oldest first. */
    val games: List<Game> get() = state.value

    /** When set, every call that returns a [Result] fails with this error and changes nothing. */
    var failWith: AppError? = null

    var saveCalls: Int = 0
        private set

    /** Puts a game straight into the store, e.g. an unfinished game to resume. */
    fun seed(game: Game) {
        state.value = state.value + game
        nextId = maxOf(nextId, game.id + 1)
    }

    override fun observeUnfinished(): Flow<Game?> =
        state.map { list -> list.lastOrNull { it.result == null } }

    override suspend fun getUnfinished(): Result<Game?, AppError> {
        failWith?.let { return Result.Err(it) }
        return Result.Ok(state.value.lastOrNull { it.result == null })
    }

    override suspend fun startNew(record: GameRecord, userColor: UserColor, level: Int): Result<Game, AppError> {
        failWith?.let { return Result.Err(it) }
        val time = now()
        val abandoned = state.value.map {
            if (it.result == null) {
                it.copy(result = GameResult.ABANDONED, endReason = EndReason.ABANDONED, updatedAt = time)
            } else {
                it
            }
        }
        val game = Game(
            id = nextId++,
            record = record,
            userColor = userColor,
            level = level,
            result = null,
            endReason = null,
            createdAt = time,
            updatedAt = time,
        )
        state.value = abandoned + game
        return Result.Ok(game)
    }

    override suspend fun save(game: Game): Result<Unit, AppError> {
        saveCalls++
        failWith?.let { return Result.Err(it) }
        if (state.value.none { it.id == game.id }) return Result.Err(AppError.Unknown)
        state.value = state.value.map { if (it.id == game.id) game else it }
        return Result.Ok(Unit)
    }
}

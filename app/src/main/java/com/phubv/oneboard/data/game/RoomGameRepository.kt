package com.phubv.oneboard.data.game

import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.Game
import com.phubv.oneboard.domain.model.GameRecord
import com.phubv.oneboard.domain.model.Result
import com.phubv.oneboard.domain.model.UserColor
import com.phubv.oneboard.domain.repo.GameRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

/** [GameRepository] on Room (api.md §5). Only this layer catches storage exceptions. */
class RoomGameRepository(
    private val dao: GameDao,
    private val now: () -> Long = System::currentTimeMillis,
) : GameRepository {

    /** A storage failure or an unreadable row shows as "no game to resume", never as a crash. */
    override fun observeUnfinished(): Flow<Game?> =
        dao.observeUnfinished()
            .map { it?.toGame() }
            .catch { emit(null) }

    override suspend fun getUnfinished(): Result<Game?, AppError> = guarded {
        val row = dao.getUnfinished() ?: return@guarded Result.Ok(null)
        row.toGame()?.let { Result.Ok(it) } ?: Result.Err(AppError.Unknown)
    }

    override suspend fun startNew(record: GameRecord, userColor: UserColor, level: Int): Result<Game, AppError> =
        guarded {
            val time = now()
            val row = GameEntity(
                startFen = record.startFen,
                movesUci = record.moves.joinToString(" ") { it.value },
                userColor = userColor.name,
                level = level,
                result = null,
                endReason = null,
                createdAt = time,
                updatedAt = time,
            )
            val id = dao.replaceUnfinished(row, time)
            row.copy(id = id).toGame()?.let { Result.Ok(it) } ?: Result.Err(AppError.Unknown)
        }

    override suspend fun save(game: Game): Result<Unit, AppError> = guarded {
        val changed = dao.update(
            id = game.id,
            movesUci = game.record.moves.joinToString(" ") { it.value },
            userColor = game.userColor.name,
            level = game.level,
            result = game.result?.name,
            endReason = game.endReason?.name,
            updatedAt = game.updatedAt,
        )
        // 0 rows: unknown id, or the game was already replaced (ABANDONED).
        if (changed == 1) Result.Ok(Unit) else Result.Err(AppError.Unknown)
    }

    private suspend inline fun <T> guarded(block: () -> Result<T, AppError>): Result<T, AppError> =
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.Err(AppError.Unknown)
        }
}

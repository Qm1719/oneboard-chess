package com.phubv.oneboard.domain.repo

import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.Game
import com.phubv.oneboard.domain.model.GameRecord
import com.phubv.oneboard.domain.model.Result
import com.phubv.oneboard.domain.model.UserColor
import kotlinx.coroutines.flow.Flow

/** Stored games (api.md §5). At most one game is unfinished at any time. */
interface GameRepository {
    /** The unfinished game, or null; emits again on every change. */
    fun observeUnfinished(): Flow<Game?>

    suspend fun getUnfinished(): Result<Game?, AppError>

    /** Starts a new game. An unfinished game is set to ABANDONED first. */
    suspend fun startNew(record: GameRecord, userColor: UserColor, level: Int): Result<Game, AppError>

    /** Saves the game as given (called after every half-move and when it ends). */
    suspend fun save(game: Game): Result<Unit, AppError>
}

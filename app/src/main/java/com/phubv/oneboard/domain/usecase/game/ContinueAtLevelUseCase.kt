package com.phubv.oneboard.domain.usecase.game

import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.EngineLevel
import com.phubv.oneboard.domain.model.Result
import com.phubv.oneboard.domain.repo.GameRepository
import javax.inject.Inject

/**
 * S03 "Continue at level 6" (AC-37): a resumed level-7 or level-8 game whose networks cannot be
 * prepared goes on at [level] with the same moves. The record is unchanged; only the level is
 * saved.
 */
class ContinueAtLevelUseCase internal constructor(
    private val games: GameRepository,
    private val clock: () -> Long,
) {
    @Inject
    constructor(games: GameRepository) : this(games, System::currentTimeMillis)

    suspend operator fun invoke(state: GameState, level: Int): Result<GameState, AppError> {
        EngineLevel(level) // range check (1..8)
        val game = state.game.copy(level = level, updatedAt = clock())
        return when (val r = games.save(game)) {
            is Result.Err -> r
            is Result.Ok -> Result.Ok(state.copy(game = game))
        }
    }
}

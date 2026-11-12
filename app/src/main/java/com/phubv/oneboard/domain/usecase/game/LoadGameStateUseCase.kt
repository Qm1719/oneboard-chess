package com.phubv.oneboard.domain.usecase.game

import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.Result
import com.phubv.oneboard.domain.repo.ChessEngine
import javax.inject.Inject

/**
 * The unfinished game with the engine's snapshot of its position, for S03 on resume (AC-10).
 * No unfinished game, or a failed read, is an error: Home offers Resume only when one exists.
 */
class LoadGameStateUseCase @Inject constructor(
    private val resumeGame: ResumeGameUseCase,
    private val engine: ChessEngine,
) {
    suspend operator fun invoke(): Result<GameState, AppError> {
        val game = when (val r = resumeGame()) {
            is Result.Err -> return r
            is Result.Ok -> r.value ?: return Result.Err(AppError.Unknown)
        }
        return when (val s = engine.snapshot(game.record)) {
            is Result.Err -> s
            is Result.Ok -> Result.Ok(GameState(game, s.value))
        }
    }
}

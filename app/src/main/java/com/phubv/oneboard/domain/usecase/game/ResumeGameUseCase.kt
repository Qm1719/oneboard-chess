package com.phubv.oneboard.domain.usecase.game

import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.Game
import com.phubv.oneboard.domain.model.Result
import com.phubv.oneboard.domain.repo.GameRepository
import javax.inject.Inject

/**
 * The stored unfinished game to continue after the app was closed or killed (AC-10), or null.
 * Position, move list, level and colour come back exactly as saved; whether the engine owes a
 * move is decided from the snapshot by the game logic (T10), not here.
 */
class ResumeGameUseCase @Inject constructor(
    private val games: GameRepository,
) {
    suspend operator fun invoke(): Result<Game?, AppError> = games.getUnfinished()
}

package com.phubv.oneboard.domain.usecase.game

import com.phubv.oneboard.domain.model.EndReason
import com.phubv.oneboard.domain.model.GameResult
import com.phubv.oneboard.domain.model.UserColor
import com.phubv.oneboard.domain.repo.GameRepository
import javax.inject.Inject

/** The user resigns (AC-05): the engine wins by resignation. The confirmation dialog is the screen's (T12). */
class ResignUseCase internal constructor(
    private val games: GameRepository,
    private val now: () -> Long,
) {
    @Inject
    constructor(games: GameRepository) : this(games, System::currentTimeMillis)

    suspend operator fun invoke(state: GameState): GameState {
        if (state.isFinished) return state
        val winner = if (state.game.userColor == UserColor.WHITE) GameResult.BLACK_WINS else GameResult.WHITE_WINS
        val game = state.game.copy(result = winner, endReason = EndReason.RESIGNATION, updatedAt = now())
        games.saveKeepingPlay(game)
        return state.copy(game = game)
    }
}

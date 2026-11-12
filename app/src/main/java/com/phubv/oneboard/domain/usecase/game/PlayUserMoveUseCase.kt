package com.phubv.oneboard.domain.usecase.game

import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.Result
import com.phubv.oneboard.domain.model.UciMove
import com.phubv.oneboard.domain.repo.ChessEngine
import com.phubv.oneboard.domain.repo.GameRepository
import javax.inject.Inject

/**
 * Plays the user's move (AC-03, AC-04). A move that is not in the snapshot's `legalMoves`, or
 * played when it is not the user's turn, is rejected with no engine call. The new position comes
 * from the engine and the game is saved.
 */
class PlayUserMoveUseCase internal constructor(
    private val engine: ChessEngine,
    private val games: GameRepository,
    private val now: () -> Long,
) {
    @Inject
    constructor(engine: ChessEngine, games: GameRepository) : this(engine, games, System::currentTimeMillis)

    suspend operator fun invoke(state: GameState, move: UciMove): Result<GameState, AppError> {
        if (!state.isUserTurn || state.snapshot.legalMoves.none { it.uci == move }) {
            return Result.Err(AppError.IllegalMove(state.game.record.moves.size))
        }
        val next = engine.positionAfter(state, move, now())
        if (next is Result.Ok) games.saveKeepingPlay(next.value.game)
        return next
    }
}

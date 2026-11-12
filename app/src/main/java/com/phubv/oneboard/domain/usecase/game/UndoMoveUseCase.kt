package com.phubv.oneboard.domain.usecase.game

import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.Result
import com.phubv.oneboard.domain.repo.ChessEngine
import com.phubv.oneboard.domain.repo.GameRepository
import javax.inject.Inject

/**
 * Undo (AC-08): on the user's turn, takes back the user's last move and the engine's reply; on
 * the engine's turn (it has not replied yet), takes back only the user's move. The caller stops
 * the search first. Undo is "drop moves from the record and ask for a snapshot" (architecture.md §5).
 */
class UndoMoveUseCase internal constructor(
    private val engine: ChessEngine,
    private val games: GameRepository,
    private val now: () -> Long,
) {
    @Inject
    constructor(engine: ChessEngine, games: GameRepository) : this(engine, games, System::currentTimeMillis)

    suspend operator fun invoke(state: GameState): Result<GameState, AppError> {
        if (!state.canUndo) return Result.Ok(state)
        val drop = if (state.isUserTurn) 2 else 1
        val record = state.game.record.copy(moves = state.game.record.moves.dropLast(drop))
        val snapshot = when (val s = engine.snapshot(record)) {
            is Result.Err -> return s
            is Result.Ok -> s.value
        }
        val game = state.game.withPosition(record, snapshot, now())
        games.saveKeepingPlay(game)
        return Result.Ok(GameState(game, snapshot))
    }
}

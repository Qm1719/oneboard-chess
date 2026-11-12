package com.phubv.oneboard.domain.usecase.game

import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.EndReason
import com.phubv.oneboard.domain.model.Game
import com.phubv.oneboard.domain.model.GameRecord
import com.phubv.oneboard.domain.model.GameResult
import com.phubv.oneboard.domain.model.GameStatus
import com.phubv.oneboard.domain.model.PositionSnapshot
import com.phubv.oneboard.domain.model.Result
import com.phubv.oneboard.domain.model.UciMove
import com.phubv.oneboard.domain.model.UserColor
import com.phubv.oneboard.domain.repo.ChessEngine
import com.phubv.oneboard.domain.repo.GameRepository

/**
 * A game and the engine's snapshot of its current position. Every rule answer (whose turn, legal
 * moves, status) is read from [snapshot]; Kotlin decides none of it (architecture.md §2 rule 5).
 */
data class GameState(val game: Game, val snapshot: PositionSnapshot) {

    val isFinished: Boolean get() = game.result != null

    /** The side to move, as reported by the engine, is the user's colour. */
    val isUserTurn: Boolean
        get() = !isFinished && snapshot.whiteToMove == (game.userColor == UserColor.WHITE)

    /** The engine owes a move: the game is on and the side to move is not the user's. */
    val isEngineTurn: Boolean get() = !isFinished && !isUserTurn

    /** AC-08: Undo needs at least one user move and an unfinished game. */
    val canUndo: Boolean get() = !isFinished && userMoveCount(game) > 0
}

/**
 * Number of moves the user has played. Counts half-moves by parity from the side to move in the
 * start FEN (its second field); this is record bookkeeping, not a chess rule.
 */
internal fun userMoveCount(game: Game): Int {
    val plies = game.record.moves.size
    val whiteStarts = game.record.startFen.split(' ').getOrNull(1) != "b"
    val userMovesFirst = whiteStarts == (game.userColor == UserColor.WHITE)
    return if (userMovesFirst) (plies + 1) / 2 else plies / 2
}

/** Result and reason of a finished position, or null while the engine reports ONGOING (AC-05). */
internal fun PositionSnapshot.ending(): Pair<GameResult, EndReason>? = when (status) {
    GameStatus.ONGOING -> null
    // The side to move is the side that is mated.
    GameStatus.CHECKMATE -> (if (whiteToMove) GameResult.BLACK_WINS else GameResult.WHITE_WINS) to EndReason.CHECKMATE
    GameStatus.STALEMATE -> GameResult.DRAW to EndReason.STALEMATE
    GameStatus.DRAW_REPETITION -> GameResult.DRAW to EndReason.REPETITION
    GameStatus.DRAW_FIFTY_MOVE -> GameResult.DRAW to EndReason.FIFTY_MOVE
    GameStatus.DRAW_INSUFFICIENT_MATERIAL -> GameResult.DRAW to EndReason.INSUFFICIENT_MATERIAL
}

/** The game with [record] and [snapshot] applied: ended if the engine says so. */
internal fun Game.withPosition(record: GameRecord, snapshot: PositionSnapshot, now: Long): Game {
    val end = snapshot.ending()
    return copy(record = record, result = end?.first, endReason = end?.second, updatedAt = now)
}

/** Asks the engine for the position after [move]; does not save. */
internal suspend fun ChessEngine.positionAfter(
    state: GameState,
    move: UciMove,
    now: Long,
): Result<GameState, AppError> {
    val record = state.game.record.copy(moves = state.game.record.moves + move)
    return when (val snap = snapshot(record)) {
        is Result.Err -> snap
        is Result.Ok -> Result.Ok(GameState(state.game.withPosition(record, snap.value, now), snap.value))
    }
}

/**
 * Saves after every half-move (AC-10). A failed save does not stop the game (decided 2026-11-12):
 * the move stands in memory and the next save writes the whole record again.
 */
internal suspend fun GameRepository.saveKeepingPlay(game: Game) {
    save(game)
}

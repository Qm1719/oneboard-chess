package com.phubv.oneboard.ui.game

import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.EndReason
import com.phubv.oneboard.domain.model.Game
import com.phubv.oneboard.domain.model.GameResult
import com.phubv.oneboard.domain.model.LegalMove
import com.phubv.oneboard.domain.model.PieceType
import com.phubv.oneboard.domain.model.PositionSnapshot
import com.phubv.oneboard.domain.model.Square
import com.phubv.oneboard.domain.usecase.game.ColorChoice

/** S03 states (api.md §6, screens.md S03–S05). */
sealed interface GameUiState {
    data object Loading : GameUiState

    /** NNUE set-up for levels 7–8 (AC-37). Not entered before T26. */
    data object PreparingEngine : GameUiState

    /**
     * @property selection the user's selected square, or null.
     * @property targets legal target squares of [selection], from the snapshot (AC-03).
     * @property thinking the engine is searching; the board is locked.
     * @property canUndo AC-08.
     */
    data class Playing(
        val game: Game,
        val snapshot: PositionSnapshot,
        val selection: Square? = null,
        val targets: Set<Square> = emptySet(),
        val thinking: Boolean = false,
        val canUndo: Boolean = false,
    ) : GameUiState

    /** S04 over the board: several legal moves share the same from and to square (AC-04). */
    data class Promotion(val playing: Playing, val choices: List<LegalMove>) : GameUiState

    /** S05 over the final position (AC-05). */
    data class Finished(
        val game: Game,
        val snapshot: PositionSnapshot,
        val result: GameResult,
        val reason: EndReason,
    ) : GameUiState

    data class Error(val error: AppError) : GameUiState
}

sealed interface GameUiEvent {
    /** Start from the New game sheet (S02); also ends the current game. */
    data class Start(val color: ColorChoice, val level: Int) : GameUiEvent

    /** Open the unfinished game (route `game?resume=true`). */
    data object Resume : GameUiEvent

    data class SquareTapped(val square: Square) : GameUiEvent
    data class PromotionChosen(val piece: PieceType) : GameUiEvent

    /** Tap outside the picker or Back: no move (AC-04). */
    data object PromotionDismissed : GameUiEvent
    data object Undo : GameUiEvent

    /** Sent after the user confirmed the Resign dialog. */
    data object Resign : GameUiEvent
}

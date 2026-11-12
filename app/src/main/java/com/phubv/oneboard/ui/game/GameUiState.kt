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

    /**
     * NNUE set-up before a level-7 or level-8 game starts or resumes (AC-37).
     * @property progress share of the network copy done (0–1); null when nothing is copied.
     */
    data class PreparingEngine(val progress: Float? = null) : GameUiState

    /**
     * A resumed level-7 or level-8 game whose networks could not be prepared (S03): offers
     * "Continue at level 6" and "Try again". [error] is NotEnoughStorage or StrongEvalUnavailable.
     */
    data class StrongEvalFailed(val error: AppError) : GameUiState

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

    /** From [GameUiState.StrongEvalFailed]: the same game goes on at level 6. */
    data object ContinueAtLevel6 : GameUiEvent

    /** From [GameUiState.StrongEvalFailed]: prepare the networks again. */
    data object RetryStrongEval : GameUiEvent
}

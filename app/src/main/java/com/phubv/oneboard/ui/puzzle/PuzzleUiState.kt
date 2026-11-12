package com.phubv.oneboard.ui.puzzle

import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.AttemptOutcome
import com.phubv.oneboard.domain.model.LegalMove
import com.phubv.oneboard.domain.model.PieceType
import com.phubv.oneboard.domain.model.PositionSnapshot
import com.phubv.oneboard.domain.model.Square
import com.phubv.oneboard.domain.puzzle.PuzzleFeedback

/** Tick or cross drawn on a square after a move (screens.md S06). */
enum class MarkKind { CORRECT, WRONG }

data class BoardMark(val square: Square, val kind: MarkKind)

/**
 * What the board of S06 shows. [targets] and [selection] are read from the engine's legal moves in
 * [snapshot]; [hintFrom] is the Hint square (AC-15); [promotion] is non-null while S04 is open.
 */
data class PuzzleBoard(
    val snapshot: PositionSnapshot,
    val userIsWhite: Boolean,
    val selection: Square? = null,
    val targets: Set<Square> = emptySet(),
    val hintFrom: Square? = null,
    val mark: BoardMark? = null,
    val promotion: List<LegalMove>? = null,
)

/** S06 states (api.md §6, screens.md S06). */
sealed interface PuzzleUiState {
    /** S14 loading: "Preparing puzzles…" (AC-12). */
    data object Importing : PuzzleUiState

    /** Board skeleton while the next puzzle is chosen. */
    data object Loading : PuzzleUiState

    /**
     * @property feedback the line under the board; null while a move is being animated.
     * @property busy an animation or a call is running: the board and the buttons ignore input.
     * @property isRepeat every matching puzzle is solved, this is a repeat (AC-17).
     */
    data class Solving(
        val board: PuzzleBoard,
        val feedback: PuzzleFeedback?,
        val busy: Boolean,
        val isRepeat: Boolean,
    ) : PuzzleUiState

    /**
     * @property ratingDelta shown as "+n" only after a first-try solve (screens.md S06).
     * @property puzzleRating shown now that the attempt has an outcome.
     */
    data class Solved(
        val board: PuzzleBoard,
        val outcome: AttemptOutcome,
        val ratingDelta: Int,
        val puzzleRating: Int,
        val gameUrl: String?,
        val isRepeat: Boolean,
    ) : PuzzleUiState

    /** The theme [themeFilter] has no puzzles (AC-17); null means the whole set is empty. */
    data class Empty(val themeFilter: String?) : PuzzleUiState

    data class Error(val error: AppError) : PuzzleUiState
}

sealed interface PuzzleUiEvent {
    data class SquareTapped(val square: Square) : PuzzleUiEvent
    data class PromotionChosen(val piece: PieceType) : PuzzleUiEvent

    /** Tap outside the picker or Back: no move. */
    data object PromotionDismissed : PuzzleUiEvent
    data object Hint : PuzzleUiEvent
    data object ShowSolution : PuzzleUiEvent
    data object Next : PuzzleUiEvent

    /** From the Empty state: remove the theme filter. */
    data object AllThemes : PuzzleUiEvent

    /** From an error: import again and pick a puzzle. */
    data object Retry : PuzzleUiEvent
}

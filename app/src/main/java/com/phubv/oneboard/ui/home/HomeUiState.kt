package com.phubv.oneboard.ui.home

import com.phubv.oneboard.domain.model.Game

/** S01 states (api.md §6). No empty state: the tiles always show. */
sealed interface HomeUiState {
    data object Loading : HomeUiState

    /**
     * @property resume the unfinished game, or null (also when the database read failed: the tiles still show).
     * @property puzzleRating shown as the Puzzles subtitle; null until the puzzle profile exists (T14/T15).
     */
    data class Content(
        val resume: Game? = null,
        val puzzleRating: Int? = null,
    ) : HomeUiState
}

/** The move the next player is about to make: 1 for a new game, 14 after 26 or 27 half-moves. */
internal fun Game.currentMoveNumber(): Int = record.moves.size / 2 + 1

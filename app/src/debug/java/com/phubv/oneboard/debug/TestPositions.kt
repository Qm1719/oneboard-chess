package com.phubv.oneboard.debug

import androidx.annotation.StringRes
import com.phubv.oneboard.R

/** A position of test-strategy.md §5 (TC-04, TC-05), loaded as a new game with the user to move. */
data class TestPosition(@StringRes val name: Int, val fen: String)

object TestPositions {
    val all = listOf(
        // Both sides can castle both ways.
        TestPosition(R.string.debug_position_castling, "r3k2r/8/8/8/8/8/8/R3K2R w KQkq - 0 1"),
        // White just played e2-e4 next to the black d4 pawn: ...dxe3 en passant is legal.
        TestPosition(R.string.debug_position_en_passant, "rnbqkbnr/ppp1pppp/8/8/3pP3/8/PPPP1PPP/RNBQKBNR b KQkq e3 0 3"),
        // The a7 pawn promotes on a8 (queen, rook, bishop or knight).
        TestPosition(R.string.debug_position_promotion, "8/P6k/8/8/8/8/8/K7 w - - 0 1"),
        // Ra8 is checkmate.
        TestPosition(R.string.debug_position_mate_in_one, "6k1/5ppp/8/8/8/8/8/R3K3 w - - 0 1"),
        // Qg6 is stalemate.
        TestPosition(R.string.debug_position_stalemate_in_one, "7k/8/5K2/8/8/8/8/6Q1 w - - 0 1"),
        // Any quiet move makes the clock 100: draw by the 50-move rule.
        TestPosition(R.string.debug_position_clock_99, "4k3/8/8/8/8/8/8/R3K3 w - - 99 80"),
        // Draw by insufficient material at once.
        TestPosition(R.string.debug_position_bare_kings, "4k3/8/8/8/8/8/8/4K3 w - - 0 1"),
    )

    /** Not a FEN: the engine must answer InvalidPosition and the game screen must show its error state (AC-29). */
    const val INVALID_FEN = "this is not a fen"

    /** The user plays the side to move, so the position can be tried at once. */
    fun userColorFor(fen: String): com.phubv.oneboard.domain.model.UserColor =
        if (fen.split(' ').getOrNull(1) == "b") {
            com.phubv.oneboard.domain.model.UserColor.BLACK
        } else {
            com.phubv.oneboard.domain.model.UserColor.WHITE
        }
}

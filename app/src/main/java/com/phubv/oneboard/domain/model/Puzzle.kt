package com.phubv.oneboard.domain.model

/**
 * One puzzle of the shipped Lichess subset (api.md §3.1, architecture.md §7.1).
 *
 * [fen] is the position before the opponent's first move. Moves at index 0, 2, 4… are the
 * opponent's, index 1, 3, 5… the user's; the count is even and at least 2.
 */
data class Puzzle(
    val id: String,
    val fen: String,
    val moves: List<UciMove>,
    val rating: Int,
    val themes: List<String>,
    val gameUrl: String?,
)

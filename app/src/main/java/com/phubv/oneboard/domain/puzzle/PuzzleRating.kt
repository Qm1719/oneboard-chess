package com.phubv.oneboard.domain.puzzle

import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Plain Elo for the user's puzzle rating (AC-16, architecture.md §7.4).
 *
 * `new = user + round(K × (score − expected))`, `expected = 1 / (1 + 10^((puzzle − user) / 400))`,
 * score 1 for a win and 0 for a loss, K = 32 for the first 20 rated attempts and 16 after, and the
 * result kept within 400–3000.
 */
object PuzzleRating {
    const val MIN = 400
    const val MAX = 3000

    /** Number of rated attempts that still use [K_NEW]. */
    const val NEW_PLAYER_ATTEMPTS = 20
    const val K_NEW = 32
    const val K_SETTLED = 16

    /** Chance (0..1) that a player rated [user] solves a puzzle rated [puzzle]. */
    fun expected(user: Int, puzzle: Int): Double = 1.0 / (1.0 + 10.0.pow((puzzle - user) / 400.0))

    /** [ratedAttempts] is the number of rated attempts made before this one. */
    fun kFactor(ratedAttempts: Int): Int = if (ratedAttempts < NEW_PLAYER_ATTEMPTS) K_NEW else K_SETTLED

    /** The user's rating after one rated attempt, rounded to an integer and clamped to [MIN]..[MAX]. */
    fun update(user: Int, puzzle: Int, win: Boolean, ratedAttempts: Int): Int {
        val score = if (win) 1.0 else 0.0
        val change = (kFactor(ratedAttempts) * (score - expected(user, puzzle))).roundToInt()
        return (user + change).coerceIn(MIN, MAX)
    }
}

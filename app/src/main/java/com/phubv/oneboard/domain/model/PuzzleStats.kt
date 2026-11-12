package com.phubv.oneboard.domain.model

/**
 * Numbers of the Stats view (AC-19).
 *
 * @property puzzlesSolved distinct puzzles with at least one solved attempt.
 * @property attempts every stored attempt, including abandoned ones.
 * @property firstTrySolved attempts that ended [AttemptOutcome.SOLVED_FIRST_TRY].
 */
data class PuzzleStats(
    val puzzlesSolved: Int,
    val attempts: Int,
    val firstTrySolved: Int,
    val rating: Int,
    val streak: Int,
    val bestStreak: Int,
) {
    val hasAttempts: Boolean get() = attempts > 0

    /** Share of attempts solved on the first try, rounded to a whole percent; 0 without attempts. */
    val firstTryAccuracyPercent: Int
        get() = if (attempts == 0) 0 else Math.round(firstTrySolved * 100.0 / attempts).toInt()
}

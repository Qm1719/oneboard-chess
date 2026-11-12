package com.phubv.oneboard.domain.model

/**
 * How an attempt ended. Only [SOLVED_FIRST_TRY] counts as a win for the rating (api.md §4).
 * [ABANDONED] means the puzzle was left unsolved; the other two count as solved.
 */
enum class AttemptOutcome {
    SOLVED_FIRST_TRY,
    SOLVED_AFTER_ERROR,
    SOLVED_WITH_HELP,
    ABANDONED,
    ;

    val isSolved: Boolean get() = this != ABANDONED
}

/**
 * One try at a puzzle. [id] is 0 until the repository has stored it; passing a stored attempt back
 * (for example to set [finishedAt] and the final [outcome]) updates the same row.
 */
data class PuzzleAttempt(
    val puzzleId: String,
    val startedAt: Long,
    val finishedAt: Long?,
    val outcome: AttemptOutcome,
    val ratingBefore: Int,
    val ratingAfter: Int,
    val id: Long = 0,
)

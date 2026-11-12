package com.phubv.oneboard.domain.puzzle

import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.Result
import com.phubv.oneboard.domain.repo.PuzzleRepository
import javax.inject.Inject
import kotlin.random.Random

/**
 * @property isRepeat true when every matching puzzle was already solved and this is the one solved
 *   longest ago; the screen shows the repeat note (screens.md S06, AC-17).
 */
data class PuzzleChoice(val puzzleId: String, val isRepeat: Boolean)

/**
 * Picks the next puzzle (AC-17). The repository answers "which ids are allowed" (unsolved, in the
 * theme, not among the last 50 shown, inside a rating window); this class widens the window and
 * draws one id at random. The random source is injected.
 */
class PuzzleSelector internal constructor(
    private val repository: PuzzleRepository,
    private val random: Random,
) {
    @Inject
    constructor(repository: PuzzleRepository) : this(repository, Random.Default)

    /**
     * Order of the search: a window of ±100 around [userRating], widened by 100 up to ±400, then
     * any rating. When no unsolved puzzle is left outside the last 50 shown:
     * - the theme has no puzzles: `NoPuzzleAvailable` (empty state);
     * - some matching puzzles are unsolved (all of them among the last 50 shown): one of those, at
     *   any rating. The spec does not cover this case; it avoids a repeat or an empty state while
     *   unsolved puzzles exist;
     * - every matching puzzle is solved: the one solved longest ago, marked as a repeat.
     */
    suspend fun select(theme: String?, userRating: Int): Result<PuzzleChoice, AppError> {
        for (half in WINDOW_HALF_WIDTHS) {
            val ids = candidates(theme, (userRating - half)..(userRating + half))
                .getOrElse { return Result.Err(it) }
            if (ids.isNotEmpty()) return Result.Ok(PuzzleChoice(ids.pick(), isRepeat = false))
        }
        val anyRating = candidates(theme, ANY_RATING).getOrElse { return Result.Err(it) }
        if (anyRating.isNotEmpty()) return Result.Ok(PuzzleChoice(anyRating.pick(), isRepeat = false))

        if (repository.count(theme).getOrElse { return Result.Err(it) } == 0) {
            return Result.Err(AppError.NoPuzzleAvailable)
        }
        val unsolved = repository.candidateIds(theme, ANY_RATING, recentLimit = 0)
            .getOrElse { return Result.Err(it) }
        if (unsolved.isNotEmpty()) return Result.Ok(PuzzleChoice(unsolved.pick(), isRepeat = false))

        val oldest = repository.leastRecentlySolvedId(theme).getOrElse { return Result.Err(it) }
            ?: return Result.Err(AppError.NoPuzzleAvailable)
        return Result.Ok(PuzzleChoice(oldest, isRepeat = true))
    }

    private suspend fun candidates(theme: String?, range: IntRange) =
        repository.candidateIds(theme, range, PuzzleRepository.RECENT_LIMIT)

    private fun List<String>.pick(): String = this[random.nextInt(size)]

    companion object {
        /** AC-17: ±100, widened by 100 up to ±400. */
        val WINDOW_HALF_WIDTHS = listOf(100, 200, 300, 400)

        /** "Any rating" (PuzzleRepository.candidateIds). */
        val ANY_RATING = 0..Int.MAX_VALUE
    }
}

private inline fun <T, E> Result<T, E>.getOrElse(onError: (E) -> Nothing): T = when (this) {
    is Result.Ok -> value
    is Result.Err -> onError(error)
}

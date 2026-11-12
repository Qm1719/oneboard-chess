package com.phubv.oneboard.domain.repo

import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.Puzzle
import com.phubv.oneboard.domain.model.PuzzleAttempt
import com.phubv.oneboard.domain.model.PuzzleProfile
import com.phubv.oneboard.domain.model.PuzzleStats
import com.phubv.oneboard.domain.model.Result
import kotlinx.coroutines.flow.Flow

/** Puzzles, attempts and the profile (api.md §5). Nothing here throws; failures are [AppError]. */
interface PuzzleRepository {
    /**
     * Imports the shipped puzzle set on first use, or when its version differs from the stored one
     * (architecture.md §7.4). Attempts and the profile are kept. Returns the number of puzzles stored.
     * Failure is [AppError.PuzzleImportFailed]; Retry is simply calling this again (AC-12).
     */
    suspend fun importIfNeeded(): Result<Int, AppError>

    /** Number of stored puzzles; with [theme], only those with that theme. 0 means an empty state (AC-17). */
    suspend fun count(theme: String? = null): Result<Int, AppError>

    /**
     * Ids of puzzles a selector may offer (AC-17): rating in [ratingRange], the [theme] if given,
     * no solved puzzle, and none of the last [recentLimit] puzzles attempted. Sorted by id.
     * Use `0..Int.MAX_VALUE` for "any rating".
     */
    suspend fun candidateIds(
        theme: String?,
        ratingRange: IntRange,
        recentLimit: Int = RECENT_LIMIT,
    ): Result<List<String>, AppError>

    /** The solved puzzle that was solved longest ago, optionally within [theme]; null if none was solved (AC-17). */
    suspend fun leastRecentlySolvedId(theme: String?): Result<String?, AppError>

    suspend fun getPuzzle(id: String): Result<Puzzle?, AppError>

    /** The profile; a new one (rating 1200) until the first change. Emits again on every change. */
    fun observeProfile(): Flow<PuzzleProfile>

    suspend fun getProfile(): Result<PuzzleProfile, AppError>

    /** AC-18: the choice is stored and survives a restart. null removes the filter. */
    suspend fun setThemeFilter(theme: String?): Result<Unit, AppError>

    /**
     * Stores [attempt] (inserted when `attempt.id == 0`, otherwise updated) and [profile] together,
     * so a rating change and its attempt never separate. Returns the attempt's id.
     */
    suspend fun recordAttempt(attempt: PuzzleAttempt, profile: PuzzleProfile): Result<Long, AppError>

    /** AC-19. Emits again on every attempt or profile change; storage failure emits zeros. */
    fun observeStats(): Flow<PuzzleStats>

    companion object {
        /** AC-17: "not one of the last 50 shown". */
        const val RECENT_LIMIT = 50
    }
}

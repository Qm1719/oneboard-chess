package com.phubv.oneboard.data.puzzle

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.phubv.oneboard.domain.model.PuzzleProfile
import kotlinx.coroutines.flow.Flow

/**
 * Queries for the four puzzle tables. Outcome names are written out as strings because Room stores
 * enums by name (see `AttemptOutcome`); `ABANDONED` is the only unsolved one.
 */
@Dao
abstract class PuzzleDao {
    // --- puzzle set ---

    @Query("SELECT COUNT(*) FROM puzzle")
    abstract suspend fun puzzleCount(): Int

    @Query("SELECT COUNT(*) FROM puzzle_theme WHERE theme = :theme")
    abstract suspend fun themeCount(theme: String): Int

    @Query("SELECT * FROM puzzle WHERE puzzleId = :id")
    abstract suspend fun getPuzzle(id: String): PuzzleEntity?

    @Query("DELETE FROM puzzle")
    abstract suspend fun deleteAllPuzzles()

    @Query("DELETE FROM puzzle_theme")
    abstract suspend fun deleteAllThemes()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertPuzzles(puzzles: List<PuzzleEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertThemes(themes: List<PuzzleThemeEntity>)

    /**
     * Replaces the whole puzzle set and records its [version], in one transaction (architecture.md
     * §7.4). Attempts and the profile are kept.
     */
    @Transaction
    open suspend fun replacePuzzleSet(puzzles: List<PuzzleEntity>, themes: List<PuzzleThemeEntity>, version: Int) {
        deleteAllThemes()
        deleteAllPuzzles()
        insertPuzzles(puzzles)
        insertThemes(themes)
        ensureProfile()
        setPuzzleSetVersion(version)
    }

    // --- selection (AC-17) ---

    /**
     * Puzzles within the rating window, with [theme] if not null, not solved, and not among the
     * [recentLimit] most recently started attempts. Sorted by id so the caller's random pick is the
     * only source of variety.
     */
    @Query(
        "SELECT puzzleId FROM puzzle " +
            "WHERE rating BETWEEN :minRating AND :maxRating " +
            "AND (:theme IS NULL OR puzzleId IN (SELECT puzzleId FROM puzzle_theme WHERE theme = :theme)) " +
            "AND puzzleId NOT IN (SELECT puzzleId FROM puzzle_attempt WHERE outcome <> 'ABANDONED') " +
            "AND puzzleId NOT IN (SELECT puzzleId FROM puzzle_attempt ORDER BY startedAt DESC LIMIT :recentLimit) " +
            "ORDER BY puzzleId",
    )
    abstract suspend fun candidateIds(theme: String?, minRating: Int, maxRating: Int, recentLimit: Int): List<String>

    /** The puzzle whose latest solved attempt is the oldest. */
    @Query(
        "SELECT puzzleId FROM puzzle_attempt " +
            "WHERE outcome <> 'ABANDONED' " +
            "AND (:theme IS NULL OR puzzleId IN (SELECT puzzleId FROM puzzle_theme WHERE theme = :theme)) " +
            "GROUP BY puzzleId " +
            "ORDER BY MAX(COALESCE(finishedAt, startedAt)) ASC, puzzleId ASC LIMIT 1",
    )
    abstract suspend fun leastRecentlySolvedId(theme: String?): String?

    // --- attempts and stats (AC-19) ---

    @Insert
    abstract suspend fun insertAttempt(attempt: PuzzleAttemptEntity): Long

    /** Rows changed: 0 means the attempt id is unknown. */
    @Update
    abstract suspend fun updateAttempt(attempt: PuzzleAttemptEntity): Int

    @Query(
        "SELECT COUNT(*) AS attempts, " +
            "COUNT(DISTINCT CASE WHEN outcome <> 'ABANDONED' THEN puzzleId END) AS puzzlesSolved, " +
            "COALESCE(SUM(CASE WHEN outcome = 'SOLVED_FIRST_TRY' THEN 1 ELSE 0 END), 0) AS firstTrySolved " +
            "FROM puzzle_attempt",
    )
    abstract fun observeAttemptStats(): Flow<AttemptStatsRow>

    // --- profile ---

    @Query("SELECT * FROM puzzle_profile WHERE id = 0")
    abstract fun observeProfile(): Flow<PuzzleProfileEntity?>

    @Query("SELECT * FROM puzzle_profile WHERE id = 0")
    abstract suspend fun getProfile(): PuzzleProfileEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun insertProfileIfAbsent(profile: PuzzleProfileEntity): Long

    @Query("UPDATE puzzle_profile SET puzzleSetVersion = :version WHERE id = 0")
    abstract suspend fun setPuzzleSetVersion(version: Int): Int

    @Query("UPDATE puzzle_profile SET themeFilter = :theme WHERE id = 0")
    abstract suspend fun updateThemeFilter(theme: String?): Int

    /** Overwrites everything except the imported set version. */
    @Query(
        "UPDATE puzzle_profile SET rating = :rating, ratedAttempts = :ratedAttempts, streak = :streak, " +
            "bestStreak = :bestStreak, themeFilter = :themeFilter WHERE id = 0",
    )
    abstract suspend fun updateProfile(
        rating: Int,
        ratedAttempts: Int,
        streak: Int,
        bestStreak: Int,
        themeFilter: String?,
    ): Int

    /** Creates the profile row with the default rating (AC-16) if it does not exist yet. */
    @Transaction
    open suspend fun ensureProfile() {
        insertProfileIfAbsent(
            PuzzleProfileEntity(rating = PuzzleProfile.INITIAL_RATING, ratedAttempts = 0, streak = 0, bestStreak = 0, themeFilter = null, puzzleSetVersion = 0),
        )
    }

    @Transaction
    open suspend fun saveThemeFilter(theme: String?) {
        ensureProfile()
        updateThemeFilter(theme)
    }

    /** Stores the attempt (insert when its id is 0, else update) and the profile together; returns the attempt id. */
    @Transaction
    open suspend fun saveAttempt(attempt: PuzzleAttemptEntity, profile: PuzzleProfileEntity): Long {
        val id = if (attempt.id == 0L) {
            insertAttempt(attempt)
        } else {
            check(updateAttempt(attempt) == 1) { "unknown attempt ${attempt.id}" }
            attempt.id
        }
        ensureProfile()
        updateProfile(profile.rating, profile.ratedAttempts, profile.streak, profile.bestStreak, profile.themeFilter)
        return id
    }
}

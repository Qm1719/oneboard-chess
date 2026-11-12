package com.phubv.oneboard.data.puzzle

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** Table `puzzle` (api.md §5). Replaced as a whole when the shipped set's version changes. */
@Entity(tableName = "puzzle", indices = [Index("rating")])
data class PuzzleEntity(
    @PrimaryKey val puzzleId: String,
    val fen: String,
    /** Space-separated UCI moves, as in the CSV. */
    val moves: String,
    val rating: Int,
    val ratingDeviation: Int,
    val popularity: Int,
    val nbPlays: Int,
    /** Space-separated Lichess theme keys, as in the CSV. */
    val themes: String,
    val gameUrl: String?,
    val openingTags: String?,
)

/** Table `puzzle_theme`: one row per puzzle and theme, for the filter and the theme counts. */
@Entity(tableName = "puzzle_theme", primaryKeys = ["puzzleId", "theme"], indices = [Index("theme")])
data class PuzzleThemeEntity(
    val puzzleId: String,
    val theme: String,
)

/**
 * Table `puzzle_attempt`. No foreign key to `puzzle`, so attempts survive a re-import (api.md §5).
 * [outcome] is an `AttemptOutcome` name.
 */
@Entity(tableName = "puzzle_attempt", indices = [Index("puzzleId"), Index("startedAt")])
data class PuzzleAttemptEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val puzzleId: String,
    val startedAt: Long,
    val finishedAt: Long?,
    val outcome: String,
    val ratingBefore: Int,
    val ratingAfter: Int,
)

/** Table `puzzle_profile`: a single row with `id = 0`. [puzzleSetVersion] is the imported manifest version. */
@Entity(tableName = "puzzle_profile")
data class PuzzleProfileEntity(
    @PrimaryKey val id: Int = PROFILE_ID,
    val rating: Int,
    val ratedAttempts: Int,
    val streak: Int,
    val bestStreak: Int,
    val themeFilter: String?,
    val puzzleSetVersion: Int,
) {
    companion object {
        const val PROFILE_ID = 0
    }
}

/** Result row of the stats query; not a table. */
data class AttemptStatsRow(
    val attempts: Int,
    val puzzlesSolved: Int,
    val firstTrySolved: Int,
)

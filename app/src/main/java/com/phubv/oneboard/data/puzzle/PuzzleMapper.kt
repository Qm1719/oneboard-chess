package com.phubv.oneboard.data.puzzle

import com.phubv.oneboard.domain.model.Puzzle
import com.phubv.oneboard.domain.model.PuzzleAttempt
import com.phubv.oneboard.domain.model.PuzzleProfile
import com.phubv.oneboard.domain.model.PuzzleStats
import com.phubv.oneboard.domain.model.UciMove

/** Null when the stored moves are not valid UCI: the row is unreadable and treated as an error. */
internal fun PuzzleEntity.toPuzzle(): Puzzle? {
    val parsed = moves.split(' ').filter { it.isNotEmpty() }.map { UciMove.parseOrNull(it) ?: return null }
    return Puzzle(
        id = puzzleId,
        fen = fen,
        moves = parsed,
        rating = rating,
        themes = themes.split(' ').filter { it.isNotEmpty() },
        gameUrl = gameUrl,
    )
}

internal fun PuzzleAttempt.toEntity() = PuzzleAttemptEntity(
    id = id,
    puzzleId = puzzleId,
    startedAt = startedAt,
    finishedAt = finishedAt,
    outcome = outcome.name,
    ratingBefore = ratingBefore,
    ratingAfter = ratingAfter,
)

internal fun PuzzleProfile.toEntity(puzzleSetVersion: Int = 0) = PuzzleProfileEntity(
    rating = rating,
    ratedAttempts = ratedAttempts,
    streak = streak,
    bestStreak = bestStreak,
    themeFilter = themeFilter,
    puzzleSetVersion = puzzleSetVersion,
)

internal fun PuzzleProfileEntity.toProfile() = PuzzleProfile(
    rating = rating,
    ratedAttempts = ratedAttempts,
    streak = streak,
    bestStreak = bestStreak,
    themeFilter = themeFilter,
)

internal fun statsOf(attempts: AttemptStatsRow, profile: PuzzleProfile) = PuzzleStats(
    puzzlesSolved = attempts.puzzlesSolved,
    attempts = attempts.attempts,
    firstTrySolved = attempts.firstTrySolved,
    rating = profile.rating,
    streak = profile.streak,
    bestStreak = profile.bestStreak,
)


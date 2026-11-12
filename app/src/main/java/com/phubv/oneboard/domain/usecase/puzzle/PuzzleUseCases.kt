package com.phubv.oneboard.domain.usecase.puzzle

import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.Puzzle
import com.phubv.oneboard.domain.model.PuzzleStats
import com.phubv.oneboard.domain.model.Result
import com.phubv.oneboard.domain.puzzle.PuzzleSelector
import com.phubv.oneboard.domain.repo.PuzzleRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

/** AC-12: import on first use or when the shipped set changed; returns the number of puzzles stored. Retry is another call. */
class ImportPuzzlesUseCase @Inject constructor(private val repository: PuzzleRepository) {
    suspend operator fun invoke(): Result<Int, AppError> = repository.importIfNeeded()
}

/** @property isRepeat see [com.phubv.oneboard.domain.puzzle.PuzzleChoice.isRepeat]. */
data class NextPuzzle(val puzzle: Puzzle, val isRepeat: Boolean)

/**
 * AC-17: the next puzzle for the stored rating and theme filter. `NoPuzzleAvailable` means the
 * theme has no puzzles (the empty state).
 */
class NextPuzzleUseCase @Inject constructor(
    private val repository: PuzzleRepository,
    private val selector: PuzzleSelector,
) {
    suspend operator fun invoke(): Result<NextPuzzle, AppError> {
        val profile = when (val p = repository.getProfile()) {
            is Result.Err -> return p
            is Result.Ok -> p.value
        }
        val choice = when (val c = selector.select(profile.themeFilter, profile.rating)) {
            is Result.Err -> return c
            is Result.Ok -> c.value
        }
        return when (val p = repository.getPuzzle(choice.puzzleId)) {
            is Result.Err -> p
            is Result.Ok -> p.value?.let { Result.Ok(NextPuzzle(it, choice.isRepeat)) }
                ?: Result.Err(AppError.NoPuzzleAvailable)
        }
    }
}

/** AC-19: solved, attempts, first-try accuracy, rating and streaks; emits again on every change. */
class ObservePuzzleStatsUseCase @Inject constructor(private val repository: PuzzleRepository) {
    operator fun invoke(): Flow<PuzzleStats> = repository.observeStats()
}

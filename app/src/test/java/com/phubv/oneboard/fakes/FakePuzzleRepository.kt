package com.phubv.oneboard.fakes

import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.Puzzle
import com.phubv.oneboard.domain.model.PuzzleAttempt
import com.phubv.oneboard.domain.model.PuzzleProfile
import com.phubv.oneboard.domain.model.PuzzleStats
import com.phubv.oneboard.domain.model.Result
import com.phubv.oneboard.domain.repo.PuzzleRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

/**
 * In-memory [PuzzleRepository] for the puzzle logic tests (T15, T16). Set [failWith] to make every
 * suspend call return that error; [importResult] scripts the import.
 */
class FakePuzzleRepository(puzzles: List<Puzzle> = emptyList()) : PuzzleRepository {
    val puzzles = puzzles.toMutableList()
    val attempts = mutableListOf<PuzzleAttempt>()
    val profile = MutableStateFlow(PuzzleProfile.NEW)

    var failWith: AppError? = null
    var importResult: Result<Int, AppError>? = null
    var importCalls = 0
        private set

    private var nextAttemptId = 1L

    private inline fun <T> checked(block: () -> Result<T, AppError>): Result<T, AppError> =
        failWith?.let { Result.Err(it) } ?: block()

    override suspend fun importIfNeeded(): Result<Int, AppError> {
        importCalls++
        return importResult ?: checked { Result.Ok(puzzles.size) }
    }

    override suspend fun count(theme: String?): Result<Int, AppError> = checked {
        Result.Ok(puzzles.count { theme == null || theme in it.themes })
    }

    override suspend fun candidateIds(theme: String?, ratingRange: IntRange, recentLimit: Int) = checked {
        val solved = attempts.filter { it.outcome.isSolved }.map { it.puzzleId }.toSet()
        val recent = attempts.sortedByDescending { it.startedAt }.take(recentLimit).map { it.puzzleId }.toSet()
        Result.Ok(
            puzzles
                .filter { it.rating in ratingRange && (theme == null || theme in it.themes) }
                .map { it.id }
                .filter { it !in solved && it !in recent }
                .sorted(),
        )
    }

    override suspend fun leastRecentlySolvedId(theme: String?) = checked {
        val byId = puzzles.associateBy { it.id }
        Result.Ok(
            attempts
                .filter { it.outcome.isSolved && (theme == null || theme in (byId[it.puzzleId]?.themes ?: emptyList())) }
                .groupBy { it.puzzleId }
                .minByOrNull { (_, rows) -> rows.maxOf { it.finishedAt ?: it.startedAt } }
                ?.key,
        )
    }

    override suspend fun getPuzzle(id: String) = checked { Result.Ok(puzzles.firstOrNull { it.id == id }) }

    override fun observeProfile(): Flow<PuzzleProfile> = profile

    override suspend fun getProfile() = checked { Result.Ok(profile.value) }

    override suspend fun setThemeFilter(theme: String?) = checked {
        profile.value = profile.value.copy(themeFilter = theme)
        Result.Ok(Unit)
    }

    override suspend fun recordAttempt(attempt: PuzzleAttempt, profile: PuzzleProfile) = checked {
        val id = if (attempt.id == 0L) nextAttemptId++ else attempt.id
        attempts.removeAll { it.id == id }
        attempts += attempt.copy(id = id)
        this.profile.value = profile
        Result.Ok(id)
    }

    override fun observeStats(): Flow<PuzzleStats> = profile.map { p ->
        PuzzleStats(
            puzzlesSolved = attempts.filter { it.outcome.isSolved }.map { it.puzzleId }.toSet().size,
            attempts = attempts.size,
            firstTrySolved = attempts.count { it.outcome == com.phubv.oneboard.domain.model.AttemptOutcome.SOLVED_FIRST_TRY },
            rating = p.rating,
            streak = p.streak,
            bestStreak = p.bestStreak,
        )
    }
}

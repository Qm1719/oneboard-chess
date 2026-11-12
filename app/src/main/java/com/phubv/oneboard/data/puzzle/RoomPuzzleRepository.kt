package com.phubv.oneboard.data.puzzle

import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.Puzzle
import com.phubv.oneboard.domain.model.PuzzleAttempt
import com.phubv.oneboard.domain.model.PuzzleProfile
import com.phubv.oneboard.domain.model.PuzzleStats
import com.phubv.oneboard.domain.model.Result
import com.phubv.oneboard.domain.repo.PuzzleRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

/** [PuzzleRepository] on Room (api.md §5). Only this layer catches storage exceptions. */
class RoomPuzzleRepository(
    private val dao: PuzzleDao,
    private val importer: PuzzleImporter,
) : PuzzleRepository {

    override suspend fun importIfNeeded(): Result<Int, AppError> = importer.importIfNeeded()

    override suspend fun count(theme: String?): Result<Int, AppError> = guarded {
        Result.Ok(if (theme == null) dao.puzzleCount() else dao.themeCount(theme))
    }

    override suspend fun candidateIds(
        theme: String?,
        ratingRange: IntRange,
        recentLimit: Int,
    ): Result<List<String>, AppError> = guarded {
        Result.Ok(dao.candidateIds(theme, ratingRange.first, ratingRange.last, recentLimit))
    }

    override suspend fun leastRecentlySolvedId(theme: String?): Result<String?, AppError> = guarded {
        Result.Ok(dao.leastRecentlySolvedId(theme))
    }

    override suspend fun getPuzzle(id: String): Result<Puzzle?, AppError> = guarded {
        val row = dao.getPuzzle(id) ?: return@guarded Result.Ok(null)
        row.toPuzzle()?.let { Result.Ok(it) } ?: Result.Err(AppError.Unknown)
    }

    override fun observeProfile(): Flow<PuzzleProfile> =
        dao.observeProfile()
            .map { it?.toProfile() ?: PuzzleProfile.NEW }
            .catch { emit(PuzzleProfile.NEW) }

    override suspend fun getProfile(): Result<PuzzleProfile, AppError> = guarded {
        Result.Ok(dao.getProfile()?.toProfile() ?: PuzzleProfile.NEW)
    }

    override suspend fun setThemeFilter(theme: String?): Result<Unit, AppError> = guarded {
        dao.saveThemeFilter(theme)
        Result.Ok(Unit)
    }

    override suspend fun recordAttempt(attempt: PuzzleAttempt, profile: PuzzleProfile): Result<Long, AppError> =
        guarded { Result.Ok(dao.saveAttempt(attempt.toEntity(), profile.toEntity())) }

    override fun observeStats(): Flow<PuzzleStats> =
        combine(observeProfile(), dao.observeAttemptStats()) { profile, attempts -> statsOf(attempts, profile) }
            .catch { emit(statsOf(AttemptStatsRow(0, 0, 0), PuzzleProfile.NEW)) }

    private suspend inline fun <T> guarded(block: () -> Result<T, AppError>): Result<T, AppError> =
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.Err(AppError.Unknown)
        }
}

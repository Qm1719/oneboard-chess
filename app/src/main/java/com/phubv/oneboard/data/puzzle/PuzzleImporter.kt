package com.phubv.oneboard.data.puzzle

import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.Result
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import javax.inject.Inject

/**
 * Copies the shipped puzzle set into Room (architecture.md §7.4, AC-12).
 *
 * The file is parsed completely before the database is touched, and the insert is one transaction,
 * so a bad file or a failure leaves the previous set (and the user's attempts and profile) intact.
 */
class PuzzleImporter @Inject constructor(
    private val dao: PuzzleDao,
    private val source: PuzzleSource,
) {
    private val parser = PuzzleCsvParser()

    /** Number of puzzles stored afterwards, or [AppError.PuzzleImportFailed]. */
    suspend fun importIfNeeded(): Result<Int, AppError> = try {
        withContext(Dispatchers.IO) { run() }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // IOException from the asset, or a storage failure inside the transaction.
        Result.Err(AppError.PuzzleImportFailed)
    }

    private suspend fun run(): Result<Int, AppError> {
        val manifest = PuzzleManifest.parseOrNull(source.readManifest())
            ?: return Result.Err(AppError.PuzzleImportFailed)

        val storedCount = dao.puzzleCount()
        val storedVersion = dao.getProfile()?.puzzleSetVersion ?: 0
        if (storedVersion == manifest.version && storedCount > 0) return Result.Ok(storedCount)

        val parsed = try {
            source.openCsv().bufferedReader().use { parser.parse(it.lineSequence()) }
        } catch (e: IOException) {
            return Result.Err(AppError.PuzzleImportFailed)
        }
        if (parsed !is PuzzleCsvParser.Output.Parsed || parsed.tooManySkipped) {
            return Result.Err(AppError.PuzzleImportFailed)
        }

        val themes = parsed.puzzles.flatMap { puzzle ->
            puzzle.themes.split(' ').filter { it.isNotEmpty() }.map { PuzzleThemeEntity(puzzle.puzzleId, it) }
        }
        dao.replacePuzzleSet(parsed.puzzles, themes, manifest.version)
        return Result.Ok(parsed.puzzles.size)
    }
}

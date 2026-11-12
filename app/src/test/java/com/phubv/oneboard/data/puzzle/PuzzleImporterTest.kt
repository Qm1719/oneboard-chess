package com.phubv.oneboard.data.puzzle

import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.Result
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

// AC-12: first-use import, version check, failure and Retry.
class PuzzleImporterTest {
    private val dao = FakePuzzleDao()
    private val source = FakePuzzleSource()
    private val importer = PuzzleImporter(dao, source)

    private val failed = Result.Err(AppError.PuzzleImportFailed)

    @Test
    fun firstUseImportsTheFixtureAndItsThemes() = runTest {
        assertEquals(Result.Ok(20), importer.importIfNeeded())
        assertEquals(20, dao.puzzles.value.size)
        val withThemes = dao.puzzles.value.flatMap { p -> p.themes.split(' ').map { p.puzzleId to it } }.toSet()
        assertEquals(withThemes, dao.themes.value.map { it.puzzleId to it.theme }.toSet())
        assertEquals(1, dao.profile.value?.puzzleSetVersion)
    }

    @Test
    fun importedCountEqualsTheManifestCount() = runTest {
        val manifest = PuzzleManifest.parseOrNull(source.manifest)!!
        val result = importer.importIfNeeded() as Result.Ok
        assertEquals(manifest.count, result.value)
    }

    @Test
    fun aSecondCallWithTheSameVersionDoesNotReadTheFileAgain() = runTest {
        importer.importIfNeeded()
        assertEquals(Result.Ok(20), importer.importIfNeeded())
        assertEquals(1, source.csvOpens)
    }

    @Test
    fun aNewVersionReplacesThePuzzlesAndKeepsAttemptsAndProfile() = runTest {
        importer.importIfNeeded()
        dao.insertAttempt(attemptEntity(dao.puzzles.value.first().puzzleId, "SOLVED_FIRST_TRY", startedAt = 1))
        dao.updateProfile(rating = 1333, ratedAttempts = 4, streak = 2, bestStreak = 3, themeFilter = "fork")

        val twoRows = fixtureCsv().lines().take(3).joinToString("\n")
        source.csv = twoRows
        source.manifest = manifestJson(version = 2, count = 2)
        assertEquals(Result.Ok(2), importer.importIfNeeded())

        assertEquals(2, dao.puzzles.value.size)
        assertEquals(1, dao.attempts.value.size)
        val profile = dao.profile.value!!
        assertEquals(1333, profile.rating)
        assertEquals("fork", profile.themeFilter)
        assertEquals(2, profile.puzzleSetVersion)
    }

    @Test
    fun aNewProfileGetsTheDefaultRating() = runTest {
        importer.importIfNeeded()
        assertEquals(1200, dao.profile.value?.rating)
    }

    @Test
    fun aFileWithTooManyBadRowsFailsAndLeavesTheStoredSetAlone() = runTest {
        importer.importIfNeeded()
        source.manifest = manifestJson(version = 2, count = 2)
        source.csv = fixtureCsv().lines().first() + "\n,,,,\n,,,,\n"
        assertEquals(failed, importer.importIfNeeded())
        assertEquals(20, dao.puzzles.value.size)
        assertEquals(1, dao.profile.value?.puzzleSetVersion)
    }

    @Test
    fun aBadHeaderFails() = runTest {
        source.csv = "a,b,c\n1,2,3\n"
        assertEquals(failed, importer.importIfNeeded())
        assertEquals(0, dao.puzzles.value.size)
    }

    @Test
    fun anUnreadableManifestFails() = runTest {
        source.manifest = "not json"
        assertEquals(failed, importer.importIfNeeded())
    }

    @Test
    fun anUnreadableFileFailsAndRetryWorks() = runTest {
        source.failNextOpen = true
        assertEquals(failed, importer.importIfNeeded())
        assertEquals(0, dao.puzzles.value.size)

        assertEquals(Result.Ok(20), importer.importIfNeeded())
        assertNotNull(dao.profile.value)
    }

    @Test
    fun aStorageFailureFailsWithoutThrowing() = runTest {
        dao.failWith = IllegalStateException("disk full")
        assertEquals(failed, importer.importIfNeeded())
    }
}

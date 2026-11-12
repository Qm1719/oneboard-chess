package com.phubv.oneboard.data.library

import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.Result
import com.phubv.oneboard.domain.model.TrackOrigin
import com.phubv.oneboard.fakes.testTrack
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

// AC-21: scan, cache, refresh rule, scan error.
class RoomLibraryRepositoryTest {
    private val dao = FakeTrackDao()
    private val source = FakeDeviceAudioSource()
    private val bundled = listOf(testTrack(-1, "Included", origin = TrackOrigin.BUNDLED))
    private val repo = RoomLibraryRepository(dao, source, object : BundledTrackSource {
        override fun tracks() = bundled
    })

    @Test
    fun refreshFillsTheCacheAndTheListIsSortedByTitleIgnoringCase() = runTest {
        source.result = listOf(trackEntity(1, "banana"), trackEntity(2, "Apple"), trackEntity(3, "cherry"))
        assertEquals(Result.Ok(Unit), repo.refreshDeviceTracks())
        assertEquals(listOf("Apple", "banana", "cherry"), repo.observeDeviceTracks().first().map { it.title })
    }

    @Test
    fun cachedTracksAreDeviceTracksWithTheirFields() = runTest {
        dao.rows.value = listOf(trackEntity(7, "Song", artist = null))
        val track = repo.observeDeviceTracks().first().single()
        assertEquals(7L, track.id)
        assertEquals(TrackOrigin.DEVICE, track.origin)
        assertNull(track.artist)
        assertEquals("content://media/external/audio/media/7", track.uri)
    }

    @Test
    fun refreshAddsNewUpdatesChangedAndRemovesMissingTracks() = runTest {
        dao.rows.value = listOf(trackEntity(1, "Keep"), trackEntity(2, "Old title"), trackEntity(3, "Gone"))
        source.result = listOf(trackEntity(1, "Keep"), trackEntity(2, "New title"), trackEntity(4, "Fresh"))
        repo.refreshDeviceTracks()
        assertEquals(setOf(1L, 2L, 4L), dao.rows.value.map { it.mediaStoreId }.toSet())
        assertEquals("New title", dao.rows.value.first { it.mediaStoreId == 2L }.title)
    }

    @Test
    fun manyRemovedTracksAreDeletedInChunksBelowTheSqliteVariableLimit() = runTest {
        dao.rows.value = (1L..1200L).map { trackEntity(it) }
        source.result = listOf(trackEntity(1))
        repo.refreshDeviceTracks()
        assertEquals(1, dao.rows.value.size)
        assertEquals(listOf(500, 500, 199), dao.deleteCalls)
    }

    @Test
    fun aFailedScanIsScanFailedAndKeepsTheCache() = runTest {
        dao.rows.value = listOf(trackEntity(1))
        source.failWith = SecurityException("no permission")
        assertEquals(Result.Err(AppError.ScanFailed), repo.refreshDeviceTracks())
        assertEquals(1, dao.rows.value.size)
    }

    @Test
    fun aStorageFailureIsScanFailedToo() = runTest {
        source.result = listOf(trackEntity(1))
        dao.failWith = IllegalStateException("disk full")
        assertEquals(Result.Err(AppError.ScanFailed), repo.refreshDeviceTracks())
    }

    @Test
    fun aBrokenCacheReadShowsAnEmptyListNotACrash() = runTest {
        dao.rows.value = listOf(trackEntity(1))
        dao.failWith = IllegalStateException("db closed")
        assertEquals(emptyList<Any>(), repo.observeDeviceTracks().first())
    }

    @Test
    fun bundledTracksComeFromTheBundledSource() {
        assertEquals(bundled, repo.bundledTracks())
    }

    @Test
    fun noBundledTracksByDefaultUntilT18() {
        assertEquals(emptyList<Any>(), NoBundledTracks.tracks())
    }

    // OneScreen api.md §1.4: "<unknown>" and blank tags
    @Test
    fun unknownAndBlankTagsBecomeNull() {
        val t = scannedTrack(1, "content://x", " Title ", "<unknown>", "  ", 5, -1, 9)
        assertEquals("Title", t.title)
        assertNull(t.artist)
        assertNull(t.album)
        assertEquals(0L, t.durationMs)
        assertEquals("Real Artist", scannedTrack(1, "u", "t", " Real Artist ", null, 0, 1, 1).artist)
    }
}

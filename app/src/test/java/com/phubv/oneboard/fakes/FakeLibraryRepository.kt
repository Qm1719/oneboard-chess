package com.phubv.oneboard.fakes

import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.Result
import com.phubv.oneboard.domain.model.Track
import com.phubv.oneboard.domain.model.TrackOrigin
import com.phubv.oneboard.domain.repo.LibraryRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

fun testTrack(id: Long, title: String = "Track $id", artist: String? = "Artist", origin: TrackOrigin = TrackOrigin.DEVICE) =
    Track(id, "content://media/$id", title, artist, null, 180_000, origin)

/**
 * In-memory [LibraryRepository]. A refresh publishes [scanResult] into the cache when it succeeds.
 * Set [gate] to hold a refresh open and test the "scanning" state.
 */
class FakeLibraryRepository(
    var bundled: List<Track> = emptyList(),
    cached: List<Track> = emptyList(),
) : LibraryRepository {
    val cache = MutableStateFlow(cached)
    var scanResult: List<Track> = cached
    var failWith: AppError? = null
    var gate: CompletableDeferred<Unit>? = null
    var refreshCalls = 0
        private set

    override fun bundledTracks(): List<Track> = bundled
    override fun observeDeviceTracks(): Flow<List<Track>> = cache

    override suspend fun refreshDeviceTracks(): Result<Unit, AppError> {
        refreshCalls++
        gate?.await()
        failWith?.let { return Result.Err(it) }
        cache.value = scanResult
        return Result.Ok(Unit)
    }
}

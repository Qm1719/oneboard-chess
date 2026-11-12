package com.phubv.oneboard.data.library

import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.Result
import com.phubv.oneboard.domain.model.Track
import com.phubv.oneboard.domain.repo.LibraryRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

/** [LibraryRepository] on Room plus MediaStore. Only this layer catches storage and scan exceptions. */
class RoomLibraryRepository(
    private val dao: TrackDao,
    private val source: DeviceAudioSource,
    private val bundled: BundledTrackSource,
) : LibraryRepository {

    override fun bundledTracks(): List<Track> = bundled.tracks()

    /** A cache failure shows as an empty list, never as a crash. */
    override fun observeDeviceTracks(): Flow<List<Track>> =
        dao.observeAll().map { rows -> rows.map { it.toTrack() } }.catch { emit(emptyList()) }

    override suspend fun refreshDeviceTracks(): Result<Unit, AppError> = try {
        dao.sync(source.scan())
        Result.Ok(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // SecurityException (no permission), a failed query or a storage error.
        Result.Err(AppError.ScanFailed)
    }
}

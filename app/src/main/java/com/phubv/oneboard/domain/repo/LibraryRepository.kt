package com.phubv.oneboard.domain.repo

import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.Result
import com.phubv.oneboard.domain.model.Track
import kotlinx.coroutines.flow.Flow

/** The track lists of S08 (OneScreen api.md §1.4 and §3, architecture.md §8). */
interface LibraryRepository {
    /** Included tracks: listed with no permission and no network (AC-21). Empty until T18. */
    fun bundledTracks(): List<Track>

    /** The cached MP3 list of this device, sorted by title; emits again after every refresh. */
    fun observeDeviceTracks(): Flow<List<Track>>

    /**
     * Reads MediaStore and updates the cache: new tracks are added, changed ones updated, missing
     * ones removed. Needs the audio permission; without it the result is [AppError.ScanFailed].
     */
    suspend fun refreshDeviceTracks(): Result<Unit, AppError>
}

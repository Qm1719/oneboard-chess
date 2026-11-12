package com.phubv.oneboard.domain.repo

import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.RadioStation
import com.phubv.oneboard.domain.model.Result
import com.phubv.oneboard.domain.model.Track

/**
 * Online songs (Jamendo) and radio stations (Radio Browser), api.md §3.2 and §3.2b. Nothing here
 * throws; failures are [AppError]. Nothing is stored: results live in the screen's memory and the
 * audio is streamed, never saved (Jamendo terms, AGENTS.md).
 */
interface OnlineMusicRepository {
    /** False when the build has no Jamendo `client_id`: Songs shows "not set up" and no call is made. */
    val songsConfigured: Boolean

    /**
     * Jamendo track search for a non-blank [query]. `ApiKeyMissing` without a network call when the
     * build has no key; `ApiKeyRejected` when Jamendo refuses the key. An empty list is "no results".
     */
    suspend fun searchTracks(query: String): Result<List<Track>, AppError>

    /**
     * Stations that passed their last check and can be played here (https, a codec ExoPlayer plays,
     * not HLS). [name] and [tag] are each null or non-blank.
     */
    suspend fun searchStations(name: String?, tag: String?): Result<List<RadioStation>, AppError>

    /** Tells Radio Browser a station was started (`/json/url/{uuid}`). The answer is ignored. */
    suspend fun reportStationStart(station: RadioStation): Result<Unit, AppError>
}

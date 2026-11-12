package com.phubv.oneboard.fakes

import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.RadioStation
import com.phubv.oneboard.domain.model.Result
import com.phubv.oneboard.domain.model.Track
import com.phubv.oneboard.domain.repo.OnlineMusicRepository
import kotlinx.coroutines.delay

/** Scripted [OnlineMusicRepository] for the use case and ViewModel tests (T20). */
class FakeOnlineMusicRepository : OnlineMusicRepository {
    override var songsConfigured: Boolean = true

    var songsResult: Result<List<Track>, AppError> = Result.Ok(emptyList())
    var stationsResult: Result<List<RadioStation>, AppError> = Result.Ok(emptyList())

    /** Per-query overrides, so a test can make an old search answer late. */
    var songsDelayMs: (String) -> Long = { 0 }

    var stationsDelayMs: Long = 0

    val songQueries = mutableListOf<String>()
    val stationQueries = mutableListOf<Pair<String?, String?>>()
    val clicks = mutableListOf<String>()

    override suspend fun searchTracks(query: String): Result<List<Track>, AppError> {
        songQueries += query
        delay(songsDelayMs(query))
        return songsResult
    }

    override suspend fun searchStations(name: String?, tag: String?): Result<List<RadioStation>, AppError> {
        stationQueries += name to tag
        delay(stationsDelayMs)
        return stationsResult
    }

    override suspend fun reportStationStart(station: RadioStation): Result<Unit, AppError> {
        clicks += station.uuid
        return Result.Ok(Unit)
    }
}

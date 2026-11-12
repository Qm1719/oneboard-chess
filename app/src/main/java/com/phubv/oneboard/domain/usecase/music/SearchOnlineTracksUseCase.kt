package com.phubv.oneboard.domain.usecase.music

import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.Result
import com.phubv.oneboard.domain.model.Track
import com.phubv.oneboard.domain.repo.OnlineMusicRepository
import javax.inject.Inject

/** AC-27: Jamendo song search. A blank query is rejected here: no request, no results. */
class SearchOnlineTracksUseCase @Inject constructor(private val repository: OnlineMusicRepository) {
    /** False when the build has no `client_id`: the screen shows "not set up" before any search. */
    val isConfigured: Boolean get() = repository.songsConfigured

    suspend operator fun invoke(query: String): Result<List<Track>, AppError> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return Result.Ok(emptyList())
        return repository.searchTracks(trimmed)
    }
}

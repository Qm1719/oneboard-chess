package com.phubv.oneboard.domain.usecase.music

import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.RadioStation
import com.phubv.oneboard.domain.model.Result
import com.phubv.oneboard.domain.repo.OnlineMusicRepository
import javax.inject.Inject

/** AC-39: station search by tag (a chip) or by name. With neither, the request is rejected: no call, no results. */
class SearchRadioStationsUseCase @Inject constructor(private val repository: OnlineMusicRepository) {
    suspend operator fun invoke(name: String? = null, tag: String? = null): Result<List<RadioStation>, AppError> {
        val cleanName = name?.trim()?.takeIf { it.isNotEmpty() }
        val cleanTag = tag?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanName == null && cleanTag == null) return Result.Ok(emptyList())
        return repository.searchStations(cleanName, cleanTag)
    }
}

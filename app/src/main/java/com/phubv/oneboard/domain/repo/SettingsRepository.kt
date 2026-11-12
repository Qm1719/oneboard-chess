package com.phubv.oneboard.domain.repo

import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.Result
import kotlinx.coroutines.flow.Flow

/** User settings (FR-11, api.md §4). Defaults apply until a value is stored. */
data class Settings(
    val moveSounds: Boolean = true,
    val showLegalMoves: Boolean = true,
    val defaultLevel: Int = DEFAULT_LEVEL,
) {
    companion object {
        const val DEFAULT_LEVEL = 3
    }
}

/** Stored in Room (`setting` table); a change reaches every observer at once and survives a restart (AC-11). */
interface SettingsRepository {
    /** Emits the current settings and again on every change; a storage failure emits the defaults. */
    fun observe(): Flow<Settings>

    suspend fun setMoveSounds(enabled: Boolean): Result<Unit, AppError>
    suspend fun setShowLegalMoves(enabled: Boolean): Result<Unit, AppError>

    /** Level 1..8; anything else is rejected with [AppError.Unknown] and nothing is stored. */
    suspend fun setDefaultLevel(level: Int): Result<Unit, AppError>
}

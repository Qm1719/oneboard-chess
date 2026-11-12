package com.phubv.oneboard.fakes

import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.EngineLevel
import com.phubv.oneboard.domain.model.Result
import com.phubv.oneboard.domain.repo.Settings
import com.phubv.oneboard.domain.repo.SettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/** In-memory [SettingsRepository] with the same level check as the real one. */
class FakeSettingsRepository(initial: Settings = Settings()) : SettingsRepository {
    val current = MutableStateFlow(initial)
    var failWith: AppError? = null

    override fun observe(): Flow<Settings> = current

    override suspend fun setMoveSounds(enabled: Boolean) = change { it.copy(moveSounds = enabled) }
    override suspend fun setShowLegalMoves(enabled: Boolean) = change { it.copy(showLegalMoves = enabled) }

    override suspend fun setDefaultLevel(level: Int): Result<Unit, AppError> =
        if (level in EngineLevel.MIN..EngineLevel.MAX) change { it.copy(defaultLevel = level) } else Result.Err(AppError.Unknown)

    private fun change(block: (Settings) -> Settings): Result<Unit, AppError> {
        failWith?.let { return Result.Err(it) }
        current.update(block)
        return Result.Ok(Unit)
    }
}

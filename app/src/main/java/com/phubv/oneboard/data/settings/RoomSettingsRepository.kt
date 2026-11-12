package com.phubv.oneboard.data.settings

import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.EngineLevel
import com.phubv.oneboard.domain.model.Result
import com.phubv.oneboard.domain.repo.Settings
import com.phubv.oneboard.domain.repo.SettingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

/** [SettingsRepository] on Room. Unreadable or out-of-range stored values fall back to the default. */
class RoomSettingsRepository(private val dao: SettingDao) : SettingsRepository {

    override fun observe(): Flow<Settings> =
        dao.observeAll().map { rows -> rows.toSettings() }.catch { emit(Settings()) }

    override suspend fun setMoveSounds(enabled: Boolean) = store(MOVE_SOUNDS, enabled.toString())

    override suspend fun setShowLegalMoves(enabled: Boolean) = store(SHOW_LEGAL_MOVES, enabled.toString())

    override suspend fun setDefaultLevel(level: Int): Result<Unit, AppError> =
        if (level in EngineLevel.MIN..EngineLevel.MAX) store(DEFAULT_LEVEL, level.toString()) else Result.Err(AppError.Unknown)

    private suspend fun store(key: String, value: String): Result<Unit, AppError> = try {
        dao.upsert(SettingEntity(key, value))
        Result.Ok(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.Err(AppError.Unknown)
    }

    internal companion object {
        const val MOVE_SOUNDS = "move_sounds"
        const val SHOW_LEGAL_MOVES = "show_legal_moves"
        const val DEFAULT_LEVEL = "default_level"

        fun List<SettingEntity>.toSettings(): Settings {
            val values = associate { it.key to it.value }
            val defaults = Settings()
            return Settings(
                moveSounds = values[MOVE_SOUNDS]?.toBooleanStrictOrNull() ?: defaults.moveSounds,
                showLegalMoves = values[SHOW_LEGAL_MOVES]?.toBooleanStrictOrNull() ?: defaults.showLegalMoves,
                defaultLevel = values[DEFAULT_LEVEL]?.toIntOrNull()
                    ?.takeIf { it in EngineLevel.MIN..EngineLevel.MAX } ?: defaults.defaultLevel,
            )
        }
    }
}

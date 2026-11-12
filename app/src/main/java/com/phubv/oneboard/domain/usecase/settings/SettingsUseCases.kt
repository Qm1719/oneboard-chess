package com.phubv.oneboard.domain.usecase.settings

import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.EngineCapabilities
import com.phubv.oneboard.domain.model.Result
import com.phubv.oneboard.domain.repo.ChessEngine
import com.phubv.oneboard.domain.repo.Settings
import com.phubv.oneboard.domain.repo.SettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

class ObserveSettingsUseCase @Inject constructor(private val settings: SettingsRepository) {
    operator fun invoke(): Flow<Settings> = settings.observe()
}

/** One call per switch or slider on S12. */
class UpdateSettingUseCase @Inject constructor(private val settings: SettingsRepository) {
    suspend fun moveSounds(enabled: Boolean): Result<Unit, AppError> = settings.setMoveSounds(enabled)
    suspend fun showLegalMoves(enabled: Boolean): Result<Unit, AppError> = settings.setShowLegalMoves(enabled)
    suspend fun defaultLevel(level: Int): Result<Unit, AppError> = settings.setDefaultLevel(level)
}

/** What S13 shows about the engine: its version line (or the reason it has none) and the NNUE state. */
class ObserveEngineInfoUseCase @Inject constructor(private val engine: ChessEngine) {
    val capabilities: StateFlow<EngineCapabilities> get() = engine.capabilities
    suspend fun version(): Result<String, AppError> = engine.version()
}

sealed interface SelfTestResult {
    /** [elapsedMs] covers both perft runs. */
    data class Passed(val elapsedMs: Long) : SelfTestResult

    /** [reason] is a technical line for the screen, e.g. the error class or `perft(start, 3): expected 8902, got 8901`. */
    data class Failed(val reason: String) : SelfTestResult
}

/**
 * AC-33: perft(start position, 3) = 8,902 and perft(Kiwipete, 2) = 2,039 through the native bridge.
 * [clock] returns milliseconds; it is a parameter so tests do not depend on real time.
 */
class RunEngineSelfTestUseCase internal constructor(
    private val engine: ChessEngine,
    private val clock: () -> Long,
) {
    @Inject
    constructor(engine: ChessEngine) : this(engine, System::currentTimeMillis)

    suspend operator fun invoke(): SelfTestResult {
        val startedAt = clock()
        for (case in CASES) {
            when (val result = engine.perft(case.fen, case.depth)) {
                is Result.Err -> return SelfTestResult.Failed(result.error.describe())
                is Result.Ok -> if (result.value != case.expected) {
                    return SelfTestResult.Failed("${case.name}: expected ${case.expected}, got ${result.value}")
                }
            }
        }
        return SelfTestResult.Passed(clock() - startedAt)
    }

    private class Case(val name: String, val fen: String, val depth: Int, val expected: Long)

    private fun AppError.describe(): String = when (this) {
        is AppError.EngineFailure -> "EngineFailure($code)"
        else -> this::class.simpleName ?: "Unknown"
    }

    companion object {
        const val START_FEN = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"
        const val KIWIPETE_FEN = "r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq - 0 1"
        private val CASES = listOf(
            Case("perft(start, 3)", START_FEN, 3, 8_902),
            Case("perft(Kiwipete, 2)", KIWIPETE_FEN, 2, 2_039),
        )
    }
}

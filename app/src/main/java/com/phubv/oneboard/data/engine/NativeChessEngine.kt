package com.phubv.oneboard.data.engine

import android.os.Looper
import android.util.Log
import com.phubv.oneboard.BuildConfig
import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.EngineCapabilities
import com.phubv.oneboard.domain.model.EngineLevel
import com.phubv.oneboard.domain.model.GameRecord
import com.phubv.oneboard.domain.model.PositionSnapshot
import com.phubv.oneboard.domain.model.Result
import com.phubv.oneboard.domain.model.StrongEval
import com.phubv.oneboard.domain.model.UciMove
import com.phubv.oneboard.domain.model.map
import com.phubv.oneboard.domain.repo.ChessEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [ChessEngine] backed by `liboneboard_engine.so` (architecture.md §6, api.md §2).
 * Rules calls run on Dispatchers.Default; searches run on the one [EngineDispatcher] thread.
 * Cancelling the caller of [bestMove] calls `nativeStop`; a watchdog stops a search that
 * outlives its level's hard limit + 500 ms and reports `EngineFailure("timeout")`.
 */
@Singleton
class NativeChessEngine @Inject constructor(
    private val engineDispatcher: EngineDispatcher,
) : ChessEngine {

    private val nextSearchId = AtomicLong(0)

    // T26 (NnueInstaller) drives this flow; until then the bridge is built without NNUE.
    private val _capabilities = MutableStateFlow(EngineCapabilities(StrongEval.NOT_PREPARED))
    override val capabilities: StateFlow<EngineCapabilities> = _capabilities.asStateFlow()

    private val _lastSearchMs = MutableStateFlow<Long?>(null)
    override val lastSearchMs: StateFlow<Long?> = _lastSearchMs.asStateFlow()

    override suspend fun version(): Result<String, AppError> =
        withContext(Dispatchers.Default) { native { NativeBridge.nativeVersion() } }

    override suspend fun snapshot(record: GameRecord): Result<PositionSnapshot, AppError> =
        withContext(Dispatchers.Default) {
            native { NativeBridge.nativeSnapshot(record.startFen, record.movesUci()) }
                .then(SnapshotParser::parseSnapshot)
        }

    override suspend fun bestMove(record: GameRecord, level: EngineLevel): Result<UciMove, AppError> {
        val searchId = nextSearchId.incrementAndGet()
        val watchdogMs = hardLimitMs(level.level) + WATCHDOG_MARGIN_MS
        val result = withTimeoutOrNull(watchdogMs) { search(record, level, searchId) }
        if (result == null) Log.w(TAG, "search $searchId level ${level.level}: watchdog after $watchdogMs ms")
        return result ?: Result.Err(AppError.EngineFailure(TIMEOUT))
    }

    /**
     * Runs the search on the engine thread. On cancellation (caller or watchdog) it sends
     * `nativeStop` off the caller's thread, then waits for the engine thread to come back, so
     * the next search never finds the bridge busy. The cancelled result is discarded (AC-07).
     */
    private suspend fun search(record: GameRecord, level: EngineLevel, searchId: Long): Result<UciMove, AppError> =
        coroutineScope {
            val stopRequestedAt = AtomicLong(0)
            val running = async(engineDispatcher.dispatcher) {
                val startedAt = System.nanoTime()
                val response = native {
                    NativeBridge.nativeBestMove(record.startFen, record.movesUci(), level.level, searchId)
                }
                logSearchEnd(searchId, level, response, stopRequestedAt.get())
                if (stopRequestedAt.get() == 0L) _lastSearchMs.value = (System.nanoTime() - startedAt) / 1_000_000
                response.then(SnapshotParser::parseBestMove)
            }
            try {
                running.await().map { it.move }
            } catch (e: CancellationException) {
                stopRequestedAt.set(System.nanoTime())
                withContext(NonCancellable + Dispatchers.Default) {
                    native { NativeBridge.nativeStop(searchId) }
                }
                throw e
            }
        }

    override suspend fun perft(fen: String, depth: Int): Result<Long, AppError> =
        withContext(Dispatchers.Default) {
            native { NativeBridge.nativePerft(fen, depth) }.then { nodes ->
                if (nodes >= 0) Result.Ok(nodes) else Result.Err(AppError.EngineFailure(PERFT_FAILED))
            }
        }

    /** Placeholder until T26 adds NnueInstaller: the bridge of T05 has no NNUE built in. */
    override suspend fun prepareStrongEval(): Result<Unit, AppError> {
        _capabilities.value = EngineCapabilities(StrongEval.UNAVAILABLE)
        return Result.Err(AppError.StrongEvalUnavailable)
    }

    /**
     * Every native call goes through here: library-load failure → EngineUnavailable (AC-29);
     * debug builds fail fast on the main thread (NFR-P4).
     */
    private inline fun <T> native(call: () -> T): Result<T, AppError> {
        if (BuildConfig.DEBUG) {
            check(!Looper.getMainLooper().isCurrentThread) { "NativeBridge called on the main thread" }
        }
        return try {
            Result.Ok(call())
        } catch (e: LinkageError) {
            // UnsatisfiedLinkError on the first use, NoClassDefFoundError on later ones.
            Result.Err(AppError.EngineUnavailable)
        }
    }

    private fun logSearchEnd(searchId: Long, level: EngineLevel, response: Result<String, AppError>, stopAt: Long) {
        val text = (response as? Result.Ok)?.value ?: return
        if (stopAt != 0L) {
            val ms = (System.nanoTime() - stopAt) / 1_000_000
            Log.i(TAG, "search $searchId level ${level.level} cancelled: returned $ms ms after stop")
        } else {
            Log.d(TAG, "search $searchId level ${level.level}: ${text.replace('\n', ' ')}")
        }
    }

    private companion object {
        const val TAG = "NativeChessEngine"
        const val TIMEOUT = "timeout"
        const val PERFT_FAILED = "perft"
        const val WATCHDOG_MARGIN_MS = 500L

        fun GameRecord.movesUci(): String = moves.joinToString(" ") { it.value }

        /** Hard limit per level, api.md §2.3 (initial values; T22 calibrates them). */
        fun hardLimitMs(level: Int): Long = when (level) {
            1 -> 100L
            2, 3 -> 500L
            4, 5 -> 1_000L
            6 -> 2_000L
            7 -> 3_000L
            else -> 5_000L
        }

        inline fun <T, R> Result<T, AppError>.then(next: (T) -> Result<R, AppError>): Result<R, AppError> =
            when (this) {
                is Result.Ok -> next(value)
                is Result.Err -> this
            }
    }
}

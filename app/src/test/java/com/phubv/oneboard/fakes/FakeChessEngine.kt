package com.phubv.oneboard.fakes

import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.EngineCapabilities
import com.phubv.oneboard.domain.model.EngineLevel
import com.phubv.oneboard.domain.model.GameRecord
import com.phubv.oneboard.domain.model.PositionSnapshot
import com.phubv.oneboard.domain.model.Result
import com.phubv.oneboard.domain.model.StrongEval
import com.phubv.oneboard.domain.model.UciMove
import com.phubv.oneboard.domain.repo.ChessEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Scripted [ChessEngine] for JVM tests. It knows no chess: every answer is what the test scripted
 * for that exact [GameRecord]. Unscripted calls return `EngineFailure("unscripted")`.
 */
class FakeChessEngine : ChessEngine {

    private val snapshots = mutableMapOf<GameRecord, Result<PositionSnapshot, AppError>>()
    private val bestMoves = mutableMapOf<GameRecord, Result<UciMove, AppError>>()
    private val perfts = mutableMapOf<Pair<String, Int>, Result<Long, AppError>>()

    /** Delay before `snapshot` returns, in ms (virtual time under `runTest`). */
    var snapshotDelayMs: Long = 0

    /** Delay before `bestMove` returns, in ms; the search can be cancelled during it. */
    var bestMoveDelayMs: Long = 0

    /** Result of `prepareStrongEval`. */
    var prepareStrongEvalResult: Result<Unit, AppError> = Result.Ok(Unit)

    val snapshotCalls = mutableListOf<GameRecord>()
    val bestMoveCalls = mutableListOf<Pair<GameRecord, EngineLevel>>()

    /** Number of `bestMove` calls that were cancelled before they returned (the fake's `nativeStop`). */
    var cancelledSearches: Int = 0
        private set

    private val _capabilities = MutableStateFlow(EngineCapabilities(StrongEval.NOT_PREPARED))
    override val capabilities: StateFlow<EngineCapabilities> = _capabilities

    /** Result of `version()`. */
    var versionResult: Result<String, AppError> = Result.Ok("fake-engine 1.0")

    private val _lastSearchMs = MutableStateFlow<Long?>(null)
    override val lastSearchMs: StateFlow<Long?> = _lastSearchMs

    override suspend fun version(): Result<String, AppError> = versionResult

    fun givenSnapshot(record: GameRecord, snapshot: PositionSnapshot) {
        snapshots[record] = Result.Ok(snapshot)
    }

    fun givenSnapshotError(record: GameRecord, error: AppError) {
        snapshots[record] = Result.Err(error)
    }

    fun givenBestMove(record: GameRecord, move: UciMove) {
        bestMoves[record] = Result.Ok(move)
    }

    fun givenBestMoveError(record: GameRecord, error: AppError) {
        bestMoves[record] = Result.Err(error)
    }

    fun givenPerft(fen: String, depth: Int, result: Result<Long, AppError>) {
        perfts[fen to depth] = result
    }

    fun setCapabilities(capabilities: EngineCapabilities) {
        _capabilities.value = capabilities
    }

    override suspend fun snapshot(record: GameRecord): Result<PositionSnapshot, AppError> {
        snapshotCalls += record
        if (snapshotDelayMs > 0) delay(snapshotDelayMs)
        return snapshots[record] ?: UNSCRIPTED
    }

    override suspend fun bestMove(record: GameRecord, level: EngineLevel): Result<UciMove, AppError> {
        bestMoveCalls += record to level
        try {
            if (bestMoveDelayMs > 0) delay(bestMoveDelayMs)
        } catch (e: CancellationException) {
            cancelledSearches++
            throw e
        }
        return bestMoves[record] ?: UNSCRIPTED
    }

    override suspend fun perft(fen: String, depth: Int): Result<Long, AppError> =
        perfts[fen to depth] ?: UNSCRIPTED

    /** Number of `prepareStrongEval` calls. */
    var prepareCalls: Int = 0

    /** Delay inside `prepareStrongEval` while PREPARING, in ms (virtual time under `runTest`). */
    var prepareDelayMs: Long = 0

    override suspend fun prepareStrongEval(): Result<Unit, AppError> {
        prepareCalls++
        if (_capabilities.value.strongEval == StrongEval.READY) return Result.Ok(Unit)
        _capabilities.value = EngineCapabilities(StrongEval.PREPARING, progress = 0f)
        if (prepareDelayMs > 0) delay(prepareDelayMs)
        val result = prepareStrongEvalResult
        _capabilities.value = when (result) {
            is Result.Ok -> EngineCapabilities(StrongEval.READY)
            is Result.Err -> EngineCapabilities(StrongEval.UNAVAILABLE, failure = result.error)
        }
        return result
    }

    companion object {
        val UNSCRIPTED: Result.Err<AppError> = Result.Err(AppError.EngineFailure("unscripted"))
    }
}

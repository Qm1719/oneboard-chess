package com.phubv.oneboard.domain.repo

import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.EngineCapabilities
import com.phubv.oneboard.domain.model.EngineLevel
import com.phubv.oneboard.domain.model.GameRecord
import com.phubv.oneboard.domain.model.PositionSnapshot
import com.phubv.oneboard.domain.model.Result
import com.phubv.oneboard.domain.model.UciMove
import kotlinx.coroutines.flow.StateFlow

/** The only owner of the chess rules (architecture.md §5). Kotlin asks; it never decides. */
interface ChessEngine {
    suspend fun snapshot(record: GameRecord): Result<PositionSnapshot, AppError>

    /** Cancellable: cancelling the calling coroutine stops the search. */
    suspend fun bestMove(record: GameRecord, level: EngineLevel): Result<UciMove, AppError>

    suspend fun perft(fen: String, depth: Int): Result<Long, AppError>

    /** Copies and loads the NNUE files once; needed for levels 7–8. */
    suspend fun prepareStrongEval(): Result<Unit, AppError>

    val capabilities: StateFlow<EngineCapabilities>

    /** The engine's version line (`nativeVersion`), shown on About (S13, AC-33). */
    suspend fun version(): Result<String, AppError>

    /** How long the last finished search took, in ms; null before the first one. Read by the debug overlay (T21). */
    val lastSearchMs: StateFlow<Long?>
}

package com.phubv.oneboard.domain.usecase.game

import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.EngineLevel
import com.phubv.oneboard.domain.model.Result
import com.phubv.oneboard.domain.repo.ChessEngine
import com.phubv.oneboard.domain.repo.GameRepository
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Outcome of one engine turn. */
sealed interface EngineReply {
    /** The engine's move was played and saved. */
    data class Moved(val state: GameState) : EngineReply

    /** The search was superseded (New game, Undo, Resign) before its move could be applied. */
    data object Dropped : EngineReply

    data class Failed(val error: AppError) : EngineReply
}

/**
 * The engine's turn (AC-06, AC-07; architecture.md §3.1, §6).
 *
 * - The reply is applied no sooner than [minThinkMs] after the request (NFR-P2).
 * - Cancelling the calling coroutine cancels `bestMove`, which stops the native search.
 * - Each call gets a search id. [invalidate] (called on New game, Undo, Resign) makes every
 *   earlier search stale; a stale result is never applied or saved, even if it arrives after the
 *   coroutine was asked to stop. The record length is checked too, so a result can only land on
 *   the record it was computed for.
 *
 * One instance per game screen (unscoped binding); called from one thread (the main thread).
 */
class RequestEngineMoveUseCase internal constructor(
    private val engine: ChessEngine,
    private val games: GameRepository,
    private val now: () -> Long,
    private val minThinkMs: Long,
) {
    @Inject
    constructor(engine: ChessEngine, games: GameRepository) :
        this(engine, games, System::currentTimeMillis, MIN_THINK_MS)

    private var latestSearchId = 0L

    /** Makes every search started so far stale. */
    fun invalidate() {
        latestSearchId++
    }

    /**
     * @param currentPlies the length of the record the screen shows now; read when the result
     *   arrives, so a result for an older or newer record is dropped.
     */
    suspend operator fun invoke(state: GameState, currentPlies: () -> Int): EngineReply {
        val searchId = ++latestSearchId
        val plies = state.game.record.moves.size
        fun stale() = searchId != latestSearchId || currentPlies() != plies

        if (!state.isEngineTurn) return EngineReply.Failed(AppError.EngineFailure("not_engine_turn"))
        val level = EngineLevel(state.game.level)
        val best = coroutineScope {
            val minThink = launch { delay(minThinkMs) }
            val result = engine.bestMove(state.game.record, level)
            if (result is Result.Ok) minThink.join() else minThink.cancel()
            result
        }
        if (stale()) return EngineReply.Dropped
        val move = when (best) {
            is Result.Err ->
                return if (best.error == AppError.SearchCancelled) EngineReply.Dropped else EngineReply.Failed(best.error)
            is Result.Ok -> best.value
        }
        val next = when (val n = engine.positionAfter(state, move, now())) {
            is Result.Err -> return if (stale()) EngineReply.Dropped else EngineReply.Failed(n.error)
            is Result.Ok -> n.value
        }
        if (stale()) return EngineReply.Dropped
        games.saveKeepingPlay(next.game)
        return EngineReply.Moved(next)
    }

    companion object {
        /** architecture.md §6, api.md §2.3. */
        const val MIN_THINK_MS = 400L
    }
}

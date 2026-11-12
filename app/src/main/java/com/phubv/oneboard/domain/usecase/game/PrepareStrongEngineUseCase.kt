package com.phubv.oneboard.domain.usecase.game

import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.EngineCapabilities
import com.phubv.oneboard.domain.model.EngineLevel
import com.phubv.oneboard.domain.model.Result
import com.phubv.oneboard.domain.repo.ChessEngine
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

/**
 * FR-32 / AC-37: levels 7 and 8 need the NNUE networks copied and loaded first; levels 1–6
 * never touch them (NFR-P6). Called when a game at those levels starts or resumes.
 */
class PrepareStrongEngineUseCase @Inject constructor(private val engine: ChessEngine) {

    /** Drives "Preparing engine" (S03) and the level picker (S02). */
    val capabilities: StateFlow<EngineCapabilities> get() = engine.capabilities

    /** Ok at once for levels 1–6; otherwise the engine's preparation (no-op once READY). */
    suspend operator fun invoke(level: Int): Result<Unit, AppError> =
        if (EngineLevel(level).needsStrongEval) engine.prepareStrongEval() else Result.Ok(Unit)
}

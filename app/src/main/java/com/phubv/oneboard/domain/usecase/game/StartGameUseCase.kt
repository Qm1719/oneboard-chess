package com.phubv.oneboard.domain.usecase.game

import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.EngineLevel
import com.phubv.oneboard.domain.model.GameRecord
import com.phubv.oneboard.domain.model.Result
import com.phubv.oneboard.domain.model.UserColor
import com.phubv.oneboard.domain.repo.ChessEngine
import com.phubv.oneboard.domain.repo.GameRepository
import javax.inject.Inject
import kotlin.random.Random

/** Colour choice on the New game sheet (S02). */
enum class ColorChoice { WHITE, BLACK, RANDOM }

/**
 * Starts a game from the initial position (AC-02). The engine is asked first, so an engine that
 * cannot load leaves the current unfinished game untouched; then the repository replaces it.
 * Whether the engine moves first is read from the result ([GameState.isEngineTurn]).
 */
class StartGameUseCase internal constructor(
    private val engine: ChessEngine,
    private val games: GameRepository,
    private val random: Random,
) {
    @Inject
    constructor(engine: ChessEngine, games: GameRepository) : this(engine, games, Random.Default)

    suspend operator fun invoke(color: ColorChoice, level: Int): Result<GameState, AppError> {
        EngineLevel(level) // range check (1..8)
        val userColor = when (color) {
            ColorChoice.WHITE -> UserColor.WHITE
            ColorChoice.BLACK -> UserColor.BLACK
            ColorChoice.RANDOM -> if (random.nextBoolean()) UserColor.WHITE else UserColor.BLACK
        }
        val record = GameRecord(GameRecord.START_FEN, emptyList())
        val snapshot = when (val s = engine.snapshot(record)) {
            is Result.Err -> return s
            is Result.Ok -> s.value
        }
        return when (val g = games.startNew(record, userColor, level)) {
            is Result.Err -> g
            is Result.Ok -> Result.Ok(GameState(g.value, snapshot))
        }
    }
}

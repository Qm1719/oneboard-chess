package com.phubv.oneboard.domain.usecase.game

import com.phubv.oneboard.domain.model.GameRecord
import com.phubv.oneboard.domain.model.GameStatus
import com.phubv.oneboard.domain.model.LegalMove
import com.phubv.oneboard.domain.model.Piece
import com.phubv.oneboard.domain.model.PieceColor
import com.phubv.oneboard.domain.model.PieceType
import com.phubv.oneboard.domain.model.PositionSnapshot
import com.phubv.oneboard.domain.model.Square
import com.phubv.oneboard.domain.model.UciMove
import com.phubv.oneboard.fakes.FakeChessEngine
import com.phubv.oneboard.fakes.FakeGameRepository
import kotlin.random.Random

/** Scripted positions for game tests. The fake engine knows no chess; each answer is written here. */
internal object GameFixtures {

    fun rec(vararg moves: String) = GameRecord(GameRecord.START_FEN, moves.map(::UciMove))

    fun legal(uci: String) = UciMove(uci).let { LegalMove(it, uci, false, false, it.promotion) }

    fun snap(
        whiteToMove: Boolean,
        legal: List<String> = emptyList(),
        pieces: Map<String, Piece> = emptyMap(),
        status: GameStatus = GameStatus.ONGOING,
        fen: String = "fen",
    ) = PositionSnapshot(
        fen = fen,
        whiteToMove = whiteToMove,
        board = List(64) { i -> pieces[Square(i).name] },
        inCheck = false,
        status = status,
        legalMoves = legal.map(::legal),
        sanHistory = emptyList(),
        lastMove = null,
        halfmoveClock = 0,
    )

    val WP = Piece(PieceColor.WHITE, PieceType.PAWN)
    val WN = Piece(PieceColor.WHITE, PieceType.KNIGHT)
    val BP = Piece(PieceColor.BLACK, PieceType.PAWN)

    /** Start position as far as the tests need it: e2 and g1 can move, e7 belongs to Black. */
    val START_SNAP = snap(
        whiteToMove = true,
        legal = listOf("e2e3", "e2e4", "g1f3", "g1h3"),
        pieces = mapOf("e2" to WP, "g1" to WN, "e7" to BP),
    )

    /** Always false from nextBoolean: RANDOM picks Black. */
    val ZERO_RANDOM = object : Random() {
        override fun nextBits(bitCount: Int): Int = 0
    }

    class World(clock: () -> Long = { 1_000L }) {
        val engine = FakeChessEngine()
        val repo = FakeGameRepository(clock)
        val start = StartGameUseCase(engine, repo, ZERO_RANDOM)
        val load = LoadGameStateUseCase(ResumeGameUseCase(repo), engine)
        val play = PlayUserMoveUseCase(engine, repo, clock)
        val engineMove = RequestEngineMoveUseCase(engine, repo, clock, RequestEngineMoveUseCase.MIN_THINK_MS)
        val undo = UndoMoveUseCase(engine, repo, clock)
        val resign = ResignUseCase(repo, clock)
        val prepareStrong = PrepareStrongEngineUseCase(engine)
        val continueAt = ContinueAtLevelUseCase(repo, clock)

        init {
            engine.givenSnapshot(rec(), START_SNAP)
        }
    }
}

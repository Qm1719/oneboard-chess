package com.phubv.oneboard.domain.puzzle

import com.phubv.oneboard.data.puzzle.PuzzleCsvParser
import com.phubv.oneboard.data.puzzle.toPuzzle
import com.phubv.oneboard.domain.model.GameRecord
import com.phubv.oneboard.domain.model.GameStatus
import com.phubv.oneboard.domain.model.LegalMove
import com.phubv.oneboard.domain.model.PositionSnapshot
import com.phubv.oneboard.domain.model.Puzzle
import com.phubv.oneboard.domain.model.UciMove
import com.phubv.oneboard.fakes.FakeChessEngine

/** The six hand-picked puzzles of `puzzles_fixture.csv` (test-strategy.md §3), read with the production parser. */
internal object PuzzleFixtures {
    /** One user move: Ra8 mate on the back rank. */
    const val ONE_MOVE = "fxOne1"

    /** Three user moves (a real puzzle from the shipped file). */
    const val MULTI_MOVE = "fxMult"

    /** Mate in one with two mating moves: expected a1a8, also b1b8. */
    const val TWO_MATES = "fxMate"

    /** The last move is a queen promotion that does not mate. */
    const val PROMOTION = "fxProm"

    /** The expected move is a promotion to a knight (g7g8n mates, g7g8q does not). */
    const val UNDER_PROMOTION = "fxUnde"

    /** Both sides castle in the line; the user's first move is the castling e1g1. */
    const val CASTLING = "fxCast"

    val all: List<Puzzle> by lazy {
        val text = checkNotNull(PuzzleFixtures::class.java.classLoader?.getResourceAsStream("puzzles_fixture.csv")) {
            "puzzles_fixture.csv is missing from test resources"
        }.bufferedReader().use { it.readText() }
        val parsed = PuzzleCsvParser().parse(text.lineSequence()) as PuzzleCsvParser.Output.Parsed
        check(parsed.skipped == 0) { "fixture rows skipped: ${parsed.skipped}" }
        parsed.puzzles.map { checkNotNull(it.toPuzzle()) }
    }

    fun get(id: String): Puzzle = all.first { it.id == id }
}

internal fun uci(vararg moves: String): List<UciMove> = moves.map(::UciMove)

/** A puzzle for selector and use case tests; the line is a dummy. */
internal fun puzzle(id: String, rating: Int = 1200, themes: List<String> = listOf("fork")) = Puzzle(
    id = id,
    fen = "4k3/8/8/8/8/8/4P3/4K3 b - - 0 1",
    moves = uci("e8d8", "e2e4"),
    rating = rating,
    themes = themes,
    gameUrl = null,
)

/**
 * Scripts [engine] with the positions of [puzzle]'s own line: one snapshot per prefix of the line,
 * whose only legal move is the next move of the line plus the [extraLegal] moves listed for that
 * prefix length. The fake knows no chess, so the side to move comes from the FEN and alternates.
 * The snapshot after the whole line gets [finalStatus]. The fen of the snapshot after k moves is
 * `fen-<id>-<k>`.
 */
internal fun scriptLine(
    engine: FakeChessEngine,
    puzzle: Puzzle,
    finalStatus: GameStatus = GameStatus.ONGOING,
    extraLegal: Map<Int, List<String>> = emptyMap(),
) {
    for (k in 0..puzzle.moves.size) {
        val legal = listOfNotNull(puzzle.moves.getOrNull(k)?.value) + extraLegal[k].orEmpty()
        engine.givenSnapshot(
            GameRecord(puzzle.fen, puzzle.moves.take(k)),
            snapshot(puzzle, k, legal, if (k == puzzle.moves.size) finalStatus else GameStatus.ONGOING),
        )
    }
}

/** Scripts the position after the first [k] moves of the line followed by [move] (a move off the line). */
internal fun scriptOffLine(
    engine: FakeChessEngine,
    puzzle: Puzzle,
    k: Int,
    move: String,
    status: GameStatus = GameStatus.ONGOING,
) {
    engine.givenSnapshot(
        GameRecord(puzzle.fen, puzzle.moves.take(k) + UciMove(move)),
        snapshot(puzzle, k + 1, emptyList(), status).copy(fen = "fen-${puzzle.id}-$k-$move"),
    )
}

internal fun snapshot(puzzle: Puzzle, k: Int, legal: List<String>, status: GameStatus): PositionSnapshot {
    val fenSideIsWhite = puzzle.fen.split(' ')[1] == "w"
    return PositionSnapshot(
        fen = "fen-${puzzle.id}-$k",
        whiteToMove = fenSideIsWhite xor (k % 2 == 1),
        board = List(64) { null },
        inCheck = false,
        status = status,
        legalMoves = legal.map { LegalMove(UciMove(it), it, false, false, UciMove(it).promotion) },
        sanHistory = emptyList(),
        lastMove = puzzle.moves.getOrNull(k - 1),
        halfmoveClock = 0,
    )
}

internal fun record(puzzle: Puzzle, k: Int) = GameRecord(puzzle.fen, puzzle.moves.take(k))

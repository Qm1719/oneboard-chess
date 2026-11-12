package com.phubv.oneboard.ui.board

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.phubv.oneboard.domain.model.GameRecord
import com.phubv.oneboard.domain.model.GameStatus
import com.phubv.oneboard.domain.model.Piece
import com.phubv.oneboard.domain.model.PieceColor
import com.phubv.oneboard.domain.model.PieceType
import com.phubv.oneboard.domain.model.PositionSnapshot
import com.phubv.oneboard.domain.model.Square
import com.phubv.oneboard.domain.model.UciMove
import com.phubv.oneboard.ui.theme.OneBoardTheme

/*
 * Previews only. [sample] reads the piece placement of a FEN so a preview has something to draw.
 * It sets nothing else: the move list, check flag and highlights are written by hand below, because
 * no rule is allowed outside the engine (architecture.md §2 rule 5).
 */

private const val CHECK_FEN = "rnb1kbnr/pppp1ppp/8/4p3/6Pq/5P2/PPPPP2P/RNBQKBNR w KQkq - 1 3"
private const val PROMOTION_FEN = "8/P6k/8/8/8/8/8/K7 w - - 0 1"

private fun sample(
    fen: String,
    lastMove: String? = null,
    inCheck: Boolean = false,
    moves: Int = 0,
): PositionSnapshot {
    val cells = MutableList<Piece?>(64) { null }
    fen.substringBefore(' ').split('/').forEachIndexed { fenRow, rowText ->
        var file = 0
        for (ch in rowText) {
            if (ch.isDigit()) {
                file += ch.digitToInt()
            } else {
                val type = PieceType.fromLetter(ch) ?: error("bad preview FEN: $fen")
                cells[(7 - fenRow) * 8 + file] = Piece(if (ch.isUpperCase()) PieceColor.WHITE else PieceColor.BLACK, type)
                file++
            }
        }
    }
    return PositionSnapshot(
        fen = fen,
        whiteToMove = fen.substringAfter(' ').startsWith("w"),
        board = cells,
        inCheck = inCheck,
        status = GameStatus.ONGOING,
        legalMoves = emptyList(),
        sanHistory = List(moves) { "x" },
        lastMove = lastMove?.let(::UciMove),
        halfmoveClock = 0,
    )
}

private val Start = sample(GameRecord.START_FEN)
private val Check = sample(CHECK_FEN, lastMove = "d8h4", inCheck = true, moves = 4)
private val AfterE4 = sample("rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq e3 0 1", lastMove = "e2e4", moves = 1)

private fun sq(name: String) = Square.fromName(name)!!

@Composable
private fun Frame(dark: Boolean = false, content: @Composable () -> Unit) = OneBoardTheme(darkTheme = dark) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface, content = content)
}

@Preview(name = "Start, white at bottom", showBackground = true, widthDp = 360, heightDp = 400)
@Composable
private fun StartPreview() = Frame {
    ChessBoard(Start, PieceColor.WHITE, null, BoardHighlights(), enabled = true, onSquareTap = {}, modifier = Modifier.fillMaxWidth())
}

@Preview(name = "Start, black at bottom", showBackground = true, widthDp = 360, heightDp = 400)
@Composable
private fun StartBlackPreview() = Frame {
    ChessBoard(Start, PieceColor.BLACK, null, BoardHighlights(), enabled = true, onSquareTap = {}, modifier = Modifier.fillMaxWidth())
}

@Preview(name = "King in check", showBackground = true, widthDp = 360, heightDp = 400)
@Composable
private fun CheckPreview() = Frame {
    ChessBoard(Check, PieceColor.WHITE, null, BoardHighlights(), enabled = true, onSquareTap = {}, modifier = Modifier.fillMaxWidth())
}

@Preview(name = "Selection, targets, last move", showBackground = true, widthDp = 360, heightDp = 400)
@Composable
private fun SelectionPreview() = Frame {
    ChessBoard(
        snapshot = AfterE4,
        orientation = PieceColor.BLACK,
        selection = sq("g8"),
        highlights = BoardHighlights(targets = setOf(sq("f6"), sq("h6"), sq("e7")), hint = sq("e5")),
        enabled = true,
        onSquareTap = {},
        modifier = Modifier.fillMaxWidth(),
    )
}

@Preview(name = "Dark theme", showBackground = true, widthDp = 360, heightDp = 400)
@Composable
private fun DarkPreview() = Frame(dark = true) {
    ChessBoard(
        Check, PieceColor.WHITE, sq("e1"), BoardHighlights(targets = setOf(sq("e2"))),
        enabled = true, onSquareTap = {}, modifier = Modifier.fillMaxWidth(),
    )
}

@Preview(name = "Smallest width, 320 dp", showBackground = true, widthDp = 320, heightDp = 400)
@Composable
private fun SmallestPreview() = Frame {
    ChessBoard(Start, PieceColor.WHITE, sq("g1"), BoardHighlights(setOf(sq("f3"), sq("h3"))), true, {}, Modifier.fillMaxWidth())
}

@Preview(name = "Landscape phone", showBackground = true, widthDp = 800, heightDp = 360)
@Composable
private fun LandscapePreview() = Frame {
    Row(Modifier.fillMaxSize().padding(8.dp)) {
        ChessBoard(AfterE4, PieceColor.WHITE, null, BoardHighlights(), true, {}, Modifier.weight(1f).fillMaxHeight())
        Column(Modifier.weight(1f).padding(16.dp)) { Text("1. e4", style = MaterialTheme.typography.titleMedium) }
    }
}

@Preview(name = "Tablet landscape", showBackground = true, widthDp = 1280, heightDp = 800)
@Composable
private fun TabletPreview() = Frame {
    Row(Modifier.fillMaxSize().padding(24.dp)) {
        ChessBoard(AfterE4, PieceColor.WHITE, sq("d7"), BoardHighlights(setOf(sq("d6"), sq("d5"))), true, {}, Modifier.weight(1f).fillMaxHeight())
        Column(Modifier.weight(1f).padding(16.dp)) { Text("1. e4", style = MaterialTheme.typography.titleMedium) }
    }
}

@Preview(name = "Promotion picker", showBackground = true, widthDp = 360, heightDp = 400)
@Composable
private fun PromotionPreview() = Frame {
    val position = sample(PROMOTION_FEN)
    // The picker covers exactly the board, so both sit in one Box of the board's size.
    Box(Modifier.fillMaxWidth()) {
        ChessBoard(position, PieceColor.WHITE, sq("a7"), BoardHighlights(setOf(sq("a8"))), true, {}, Modifier.fillMaxWidth())
        PromotionPicker(PieceColor.WHITE, sq("a8"), PieceColor.WHITE, onPick = {}, onDismiss = {}, modifier = Modifier.fillMaxWidth())
    }
}

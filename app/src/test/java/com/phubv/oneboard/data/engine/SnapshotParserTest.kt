package com.phubv.oneboard.data.engine

import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.GameStatus
import com.phubv.oneboard.domain.model.Piece
import com.phubv.oneboard.domain.model.PieceColor
import com.phubv.oneboard.domain.model.PieceType
import com.phubv.oneboard.domain.model.Result
import com.phubv.oneboard.domain.model.Square
import com.phubv.oneboard.domain.model.UciMove
import com.phubv.oneboard.domain.model.errorOrNull
import com.phubv.oneboard.domain.model.getOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// AC-29: test-strategy.md §4, SnapshotParser row.
class SnapshotParserTest {

    private val afterE4E5 = """
        ok
        fen=rnbqkbnr/pppp1ppp/8/4p3/4P3/8/PPPP1PPP/RNBQKBNR w KQkq - 0 2
        stm=w
        check=0
        status=ongoing
        halfmove=0
        board=RNBQKBNRPPPP.PPP............P.......p...........pppp.ppprnbqkbnr
        last=e7e5
        san=e4 e5
        legal=g1f3:Nf3:- g1h3:Nh3:- e1e2:Ke2:- d2d4:d4:-
    """.trimIndent()

    private fun failure(code: String) = AppError.EngineFailure(code)
    private val protocol = failure(SnapshotParser.PROTOCOL)

    @Test
    fun exampleResponse_isParsed() {
        val s = SnapshotParser.parseSnapshot(afterE4E5).getOrNull()!!
        assertEquals("rnbqkbnr/pppp1ppp/8/4p3/4P3/8/PPPP1PPP/RNBQKBNR w KQkq - 0 2", s.fen)
        assertTrue(s.whiteToMove)
        assertFalse(s.inCheck)
        assertEquals(GameStatus.ONGOING, s.status)
        assertEquals(0, s.halfmoveClock)
        assertEquals(UciMove("e7e5"), s.lastMove)
        assertEquals(listOf("e4", "e5"), s.sanHistory)
        assertEquals(64, s.board.size)
        assertEquals(Piece(PieceColor.WHITE, PieceType.ROOK), s.board[Square.fromName("a1")!!.index])
        assertEquals(Piece(PieceColor.WHITE, PieceType.PAWN), s.board[Square.fromName("e4")!!.index])
        assertEquals(Piece(PieceColor.BLACK, PieceType.PAWN), s.board[Square.fromName("e5")!!.index])
        assertEquals(Piece(PieceColor.BLACK, PieceType.KING), s.board[Square.fromName("e8")!!.index])
        assertNull(s.board[Square.fromName("e2")!!.index])
        assertEquals(listOf("g1f3", "g1h3", "e1e2", "d2d4"), s.legalMoves.map { it.uci.value })
        assertEquals("Nf3", s.legalMoves[0].san)
        assertFalse(s.legalMoves[0].isCapture)
    }

    @Test
    fun legalFlags_captureCastlePromotion() {
        val text = afterE4E5.replace(
            Regex("legal=.*"),
            "legal=e4d5:exd5:x e1g1:O-O:c e5d6:exd6:xe b7a8q:bxa8=Q+:xp e7e8n:e8=N:p",
        )
        val moves = SnapshotParser.parseSnapshot(text).getOrNull()!!.legalMoves
        assertTrue(moves[0].isCapture)
        assertTrue(moves[1].isCastle)
        assertFalse(moves[1].isCapture)
        assertTrue(moves[2].isCapture)
        assertEquals("bxa8=Q+", moves[3].san)
        assertEquals(PieceType.QUEEN, moves[3].promotion)
        assertTrue(moves[3].isCapture)
        assertEquals(PieceType.KNIGHT, moves[4].promotion)
        assertNull(moves[0].promotion)
    }

    @Test
    fun startPosition_noLastMove_emptySan_blackInCheckmate() {
        val start = afterE4E5.replace("last=e7e5", "last=-").replace("san=e4 e5", "san=")
        val s = SnapshotParser.parseSnapshot(start).getOrNull()!!
        assertNull(s.lastMove)
        assertEquals(emptyList<String>(), s.sanHistory)

        val mate = afterE4E5.replace("stm=w", "stm=b").replace("check=0", "check=1")
            .replace("status=ongoing", "status=checkmate").replace(Regex("legal=.*"), "legal=")
        val m = SnapshotParser.parseSnapshot(mate).getOrNull()!!
        assertFalse(m.whiteToMove)
        assertTrue(m.inCheck)
        assertEquals(GameStatus.CHECKMATE, m.status)
        assertTrue(m.legalMoves.isEmpty())
    }

    @Test
    fun everyStatus_isMapped() {
        val expected = mapOf(
            "ongoing" to GameStatus.ONGOING,
            "checkmate" to GameStatus.CHECKMATE,
            "stalemate" to GameStatus.STALEMATE,
            "draw_repetition" to GameStatus.DRAW_REPETITION,
            "draw_fifty" to GameStatus.DRAW_FIFTY_MOVE,
            "draw_material" to GameStatus.DRAW_INSUFFICIENT_MATERIAL,
        )
        for ((text, status) in expected) {
            val s = SnapshotParser.parseSnapshot(afterE4E5.replace("status=ongoing", "status=$text"))
            assertEquals(text, status, s.getOrNull()?.status)
        }
    }

    @Test
    fun unknownKeys_andBlankLines_areIgnored() {
        val text = afterE4E5.replace("stm=w", "stm=w\nfuture_key=42\n\nnot a pair") + "\nanother=x\n"
        assertEquals(SnapshotParser.parseSnapshot(afterE4E5), SnapshotParser.parseSnapshot(text))
        assertEquals(
            UciMove("g8f6"),
            SnapshotParser.parseBestMove("ok\nmove=g8f6\nponder=x\nextra").getOrNull()?.move,
        )
    }

    @Test
    fun crlfLineEnds_areAccepted() {
        assertEquals(
            SnapshotParser.parseSnapshot(afterE4E5),
            SnapshotParser.parseSnapshot(afterE4E5.replace("\n", "\r\n")),
        )
    }

    @Test
    fun everyErrorCode_isMapped() {
        val expected: Map<String, AppError> = mapOf(
            "bad_fen" to AppError.InvalidPosition,
            "illegal_move\nindex=3" to AppError.IllegalMove(3),
            "cancelled" to AppError.SearchCancelled,
            "busy" to failure("busy"),
            "no_move" to failure("no_move"),
            "bad_level" to failure("bad_level"),
            "panic" to failure("panic"),
            "nnue_missing" to AppError.StrongEvalUnavailable,
            "nnue_load" to AppError.StrongEvalUnavailable,
            "nnue_not_built" to AppError.StrongEvalUnavailable,
            "something_new" to failure("something_new"),
        )
        for ((code, error) in expected) {
            val text = "err\ncode=$code\nmsg=details for logs"
            assertEquals(code, error, SnapshotParser.parseSnapshot(text).errorOrNull())
            assertEquals(code, error, SnapshotParser.parseBestMove(text).errorOrNull())
        }
    }

    @Test
    fun malformedError_isProtocolFailure() {
        for (text in listOf("err", "err\nmsg=x", "err\ncode=", "err\ncode=illegal_move", "err\ncode=illegal_move\nindex=-1", "err\ncode=illegal_move\nindex=x")) {
            assertEquals(text, protocol, SnapshotParser.parseSnapshot(text).errorOrNull())
        }
    }

    @Test
    fun malformedSnapshot_isProtocolFailure() {
        val broken = listOf(
            "",
            "OK",
            "garbage\nfen=x",
            afterE4E5.replace("\nstm=w", ""),
            afterE4E5.replace("stm=w", "stm=x"),
            afterE4E5.replace("check=0", "check=yes"),
            afterE4E5.replace("status=ongoing", "status=won"),
            afterE4E5.replace("halfmove=0", "halfmove=a"),
            afterE4E5.replace("halfmove=0", "halfmove=-1"),
            afterE4E5.replace(Regex("board=.*"), "board=RNBQ"),
            afterE4E5.replace(Regex("board=.*"), "board=" + "z".repeat(64)),
            afterE4E5.replace("last=e7e5", "last=e7"),
            afterE4E5.replace("fen=rnbqkbnr", "fen=").replace(Regex("fen=.*"), "fen="),
            afterE4E5.replace(Regex("legal=.*"), "legal=g1f3:Nf3"),
            afterE4E5.replace(Regex("legal=.*"), "legal=g1f3::-"),
            afterE4E5.replace(Regex("legal=.*"), "legal=g1f9:Nf3:-"),
            afterE4E5.replace(Regex("legal=.*"), "legal=g1f3:Nf3:q"),
            afterE4E5.replace(Regex("legal=.*"), "legal=g1f3:Nf3:"),
        )
        for (text in broken) {
            assertEquals(text, protocol, SnapshotParser.parseSnapshot(text).errorOrNull())
        }
    }

    @Test
    fun bestMove_success() {
        val info = SnapshotParser.parseBestMove("ok\nmove=e7e8q\ndepth=4\nnodes=31022\nms=412").getOrNull()!!
        assertEquals(BestMoveInfo(UciMove("e7e8q"), 4, 31022L, 412L), info)
        val bare = SnapshotParser.parseBestMove("ok\nmove=g8f6").getOrNull()!!
        assertEquals(BestMoveInfo(UciMove("g8f6"), null, null, null), bare)
    }

    @Test
    fun bestMove_malformed_isProtocolFailure() {
        for (text in listOf("", "ok", "ok\nmove=", "ok\nmove=e2", "ok\nmove=e2e4x", "move=e2e4")) {
            assertEquals(text, protocol, SnapshotParser.parseBestMove(text).errorOrNull())
        }
    }

    @Test
    fun okResult_isOkType() {
        assertTrue(SnapshotParser.parseSnapshot(afterE4E5) is Result.Ok)
    }
}

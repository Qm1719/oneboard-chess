package com.phubv.oneboard.data.engine

import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.GameStatus
import com.phubv.oneboard.domain.model.LegalMove
import com.phubv.oneboard.domain.model.Piece
import com.phubv.oneboard.domain.model.PieceColor
import com.phubv.oneboard.domain.model.PieceType
import com.phubv.oneboard.domain.model.PositionSnapshot
import com.phubv.oneboard.domain.model.Result
import com.phubv.oneboard.domain.model.UciMove

/** What `nativeBestMove` reports on success. Only `move` is required; the rest is for logs. */
data class BestMoveInfo(val move: UciMove, val depth: Int?, val nodes: Long?, val ms: Long?)

/**
 * Parses the bridge's text responses (api.md §2.1) and maps `err` codes to [AppError].
 * Pure Kotlin, no Android: it only reads what the engine reported, it decides no chess rule.
 */
object SnapshotParser {

    /** Code of [AppError.EngineFailure] for a response that does not follow api.md §2.1. */
    const val PROTOCOL = "protocol"

    fun parseSnapshot(text: String): Result<PositionSnapshot, AppError> {
        val fields = when (val r = parseFields(text)) {
            is Result.Err -> return r
            is Result.Ok -> r.value
        }
        val snapshot = runCatching { toSnapshot(fields) }.getOrNull()
        return if (snapshot != null) Result.Ok(snapshot) else protocolError()
    }

    fun parseBestMove(text: String): Result<BestMoveInfo, AppError> {
        val fields = when (val r = parseFields(text)) {
            is Result.Err -> return r
            is Result.Ok -> r.value
        }
        val move = fields["move"]?.let(UciMove::parseOrNull) ?: return protocolError()
        return Result.Ok(
            BestMoveInfo(
                move = move,
                depth = fields["depth"]?.toIntOrNull(),
                nodes = fields["nodes"]?.toLongOrNull(),
                ms = fields["ms"]?.toLongOrNull(),
            ),
        )
    }

    /** `ok` → the key=value fields; `err` → the mapped error; anything else → protocol error. */
    private fun parseFields(text: String): Result<Map<String, String>, AppError> {
        val lines = text.split('\n').map { it.trimEnd('\r') }
        val fields = HashMap<String, String>()
        for (line in lines.drop(1)) {
            val eq = line.indexOf('=')
            if (eq <= 0) continue // blank or not key=value: ignored like an unknown key
            fields.putIfAbsent(line.substring(0, eq), line.substring(eq + 1))
        }
        return when (lines.first()) {
            "ok" -> Result.Ok(fields)
            "err" -> Result.Err(mapError(fields))
            else -> protocolError()
        }
    }

    /** Mapping table of api.md §2.1. */
    private fun mapError(fields: Map<String, String>): AppError =
        when (val code = fields["code"]) {
            null, "" -> AppError.EngineFailure(PROTOCOL)
            "bad_fen" -> AppError.InvalidPosition
            "illegal_move" -> fields["index"]?.toIntOrNull()?.takeIf { it >= 0 }
                ?.let { AppError.IllegalMove(it) }
                ?: AppError.EngineFailure(PROTOCOL)
            "cancelled" -> AppError.SearchCancelled
            "nnue_missing", "nnue_load", "nnue_not_built" -> AppError.StrongEvalUnavailable
            else -> AppError.EngineFailure(code) // busy, no_move, bad_level, panic, unknown
        }

    /** Throws on any malformed field; the caller turns that into a protocol error. */
    private fun toSnapshot(f: Map<String, String>): PositionSnapshot {
        val fen = f.getValue("fen").also { require(it.isNotBlank()) }
        val whiteToMove = when (f.getValue("stm")) {
            "w" -> true
            "b" -> false
            else -> error("stm")
        }
        val inCheck = when (f.getValue("check")) {
            "0" -> false
            "1" -> true
            else -> error("check")
        }
        val board = f.getValue("board").also { require(it.length == 64) }.map(::pieceOf)
        val last = f.getValue("last").let { if (it == "-") null else UciMove(it) }
        return PositionSnapshot(
            fen = fen,
            whiteToMove = whiteToMove,
            board = board,
            inCheck = inCheck,
            status = statusOf(f.getValue("status")),
            legalMoves = words(f.getValue("legal")).map(::legalMoveOf),
            sanHistory = words(f.getValue("san")),
            lastMove = last,
            halfmoveClock = f.getValue("halfmove").toInt().also { require(it >= 0) },
        )
    }

    private fun words(value: String): List<String> = value.split(' ').filter { it.isNotEmpty() }

    private fun statusOf(value: String): GameStatus = when (value) {
        "ongoing" -> GameStatus.ONGOING
        "checkmate" -> GameStatus.CHECKMATE
        "stalemate" -> GameStatus.STALEMATE
        "draw_repetition" -> GameStatus.DRAW_REPETITION
        "draw_fifty" -> GameStatus.DRAW_FIFTY_MOVE
        "draw_material" -> GameStatus.DRAW_INSUFFICIENT_MATERIAL
        else -> error("status")
    }

    /** `.` empty; `PNBRQK` white, `pnbrqk` black. */
    private fun pieceOf(c: Char): Piece? {
        if (c == '.') return null
        val type = PieceType.fromLetter(c) ?: error("board")
        return Piece(if (c.isUpperCase()) PieceColor.WHITE else PieceColor.BLACK, type)
    }

    /** `uci:san:flags`; flags from `xcep`, or `-` for none. */
    private fun legalMoveOf(token: String): LegalMove {
        val parts = token.split(':')
        require(parts.size == 3 && parts[1].isNotEmpty())
        val flags = parts[2]
        require(flags == "-" || (flags.isNotEmpty() && flags.all { it in "xcep" }))
        val uci = UciMove(parts[0])
        return LegalMove(
            uci = uci,
            san = parts[1],
            isCapture = 'x' in flags,
            isCastle = 'c' in flags,
            promotion = uci.promotion,
        )
    }

    private fun <T> protocolError(): Result<T, AppError> = Result.Err(AppError.EngineFailure(PROTOCOL))
}

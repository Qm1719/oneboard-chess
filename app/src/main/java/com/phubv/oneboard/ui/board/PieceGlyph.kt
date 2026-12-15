package com.phubv.oneboard.ui.board

import android.graphics.Paint
import android.graphics.Rect
import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import com.phubv.oneboard.R
import com.phubv.oneboard.domain.model.Piece
import com.phubv.oneboard.domain.model.PieceColor
import com.phubv.oneboard.domain.model.PieceType
import com.phubv.oneboard.ui.theme.BoardColors

/*
 * Pieces are the solid Unicode chess symbols U+265A–U+265F drawn from the device's system font, the
 * same glyph style as the earlier engine's GUI (gui.py, Windows set). Both sides use the solid
 * glyph; white is told from black by fill and outline colour (BoardColors). No image files and no
 * font are bundled, so there is no third-party asset to license (THIRD_PARTY_NOTICES.md).
 *
 * U+FE0E asks for the text form: U+265F can otherwise render as a colour emoji, which ignores
 * the fill colour.
 */
private const val TEXT_PRESENTATION = "︎"

internal fun PieceType.glyph(): String = when (this) {
    PieceType.KING -> "♚"
    PieceType.QUEEN -> "♛"
    PieceType.ROOK -> "♜"
    PieceType.BISHOP -> "♝"
    PieceType.KNIGHT -> "♞"
    PieceType.PAWN -> "♟"
} + TEXT_PRESENTATION

/** String resource that names the piece for TalkBack, e.g. "white pawn". */
@StringRes
internal fun Piece.descriptionRes(): Int = when (color) {
    PieceColor.WHITE -> when (type) {
        PieceType.KING -> R.string.cd_piece_white_king
        PieceType.QUEEN -> R.string.cd_piece_white_queen
        PieceType.ROOK -> R.string.cd_piece_white_rook
        PieceType.BISHOP -> R.string.cd_piece_white_bishop
        PieceType.KNIGHT -> R.string.cd_piece_white_knight
        PieceType.PAWN -> R.string.cd_piece_white_pawn
    }
    PieceColor.BLACK -> when (type) {
        PieceType.KING -> R.string.cd_piece_black_king
        PieceType.QUEEN -> R.string.cd_piece_black_queen
        PieceType.ROOK -> R.string.cd_piece_black_rook
        PieceType.BISHOP -> R.string.cd_piece_black_bishop
        PieceType.KNIGHT -> R.string.cd_piece_black_knight
        PieceType.PAWN -> R.string.cd_piece_black_pawn
    }
}

/** Share of the cell the glyph's font size takes. */
private const val GLYPH_SCALE = 0.85f

/**
 * One piece centred in a [cell]-sized box: outline first, fill on top. Decorative; the square describes it.
 *
 * The glyph is centred on its own ink bounds, not on the text line: the system font's chess symbols
 * sit low in their line box, so line-based centring drew every piece below the middle of its square.
 */
@Composable
internal fun PieceGlyph(
    piece: Piece,
    cell: Dp,
    colors: BoardColors,
    modifier: Modifier = Modifier,
) {
    val white = piece.color == PieceColor.WHITE
    val glyph = piece.type.glyph()
    val outline = (if (white) colors.whitePieceOutline else colors.blackPieceOutline).toArgb()
    val fill = (if (white) colors.whitePieceFill else colors.blackPieceFill).toArgb()
    val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    val bounds = remember { Rect() }
    Canvas(modifier.size(cell)) {
        paint.textSize = size.minDimension * GLYPH_SCALE
        paint.getTextBounds(glyph, 0, glyph.length, bounds)
        val x = center.x - bounds.exactCenterX()
        val y = center.y - bounds.exactCenterY()
        drawIntoCanvas { canvas ->
            val native = canvas.nativeCanvas
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = size.minDimension * 0.06f
            paint.strokeJoin = Paint.Join.ROUND
            paint.color = outline
            native.drawText(glyph, x, y, paint)
            paint.style = Paint.Style.FILL
            paint.color = fill
            native.drawText(glyph, x, y, paint)
        }
    }
}

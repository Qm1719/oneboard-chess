package com.phubv.oneboard.ui.board

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineHeightStyle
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

/** One piece centred in a [cell]-sized box: outline first, fill on top. Decorative; the square describes it. */
@Composable
internal fun PieceGlyph(
    piece: Piece,
    cell: Dp,
    colors: BoardColors,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val cellPx = with(density) { cell.toPx() }
    val fontSize = with(density) { (cellPx * GLYPH_SCALE).toSp() }
    val base = TextStyle(
        fontSize = fontSize,
        lineHeight = fontSize,
        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both),
        platformStyle = PlatformTextStyle(includeFontPadding = false),
    )
    val white = piece.color == PieceColor.WHITE
    val glyph = piece.type.glyph()
    Box(modifier.size(cell), contentAlignment = Alignment.Center) {
        Text(
            text = glyph,
            style = base.copy(
                color = if (white) colors.whitePieceOutline else colors.blackPieceOutline,
                drawStyle = Stroke(width = cellPx * 0.06f, join = StrokeJoin.Round),
            ),
        )
        Text(
            text = glyph,
            style = base.copy(color = if (white) colors.whitePieceFill else colors.blackPieceFill),
        )
    }
}

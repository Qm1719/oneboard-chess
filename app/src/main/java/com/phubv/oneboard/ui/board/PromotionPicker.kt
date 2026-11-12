package com.phubv.oneboard.ui.board

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.phubv.oneboard.R
import com.phubv.oneboard.domain.model.Piece
import com.phubv.oneboard.domain.model.PieceColor
import com.phubv.oneboard.domain.model.PieceType
import com.phubv.oneboard.domain.model.Square
import com.phubv.oneboard.ui.theme.LocalBoardColors

/** Each choice is 56 dp (screens.md S04). */
private val ChoiceSize = 56.dp

/**
 * S04: queen, rook, bishop and knight of the moving colour, in a card next to the target square.
 *
 * Place it inside a `Box` that covers exactly the board (same size and position as [ChessBoard]).
 * It dims the board; a tap outside the card or system Back calls [onDismiss] and no move is played.
 * Which moves need a promotion piece is decided by the caller from the engine's legal moves.
 */
@Composable
fun PromotionPicker(
    color: PieceColor,
    target: Square,
    orientation: PieceColor,
    onPick: (PieceType) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onDismiss)
    val colors = LocalBoardColors.current
    val title = stringResource(R.string.promotion_title)
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.32f))
            .clickable(interactionSource = null, indication = null, onClick = onDismiss),
    ) {
        val cardHeight = ChoiceSize * PromotionChoices.size
        val offset = promotionCardOffset(
            target = gridPos(target, orientation),
            boardSide = minOf(maxWidth, maxHeight),
            cardWidth = ChoiceSize,
            cardHeight = cardHeight,
        )
        Surface(
            modifier = Modifier
                .offset(offset.first, offset.second)
                .semantics { paneTitle = title },
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shadowElevation = 6.dp,
        ) {
            Column {
                PromotionChoices.forEach { type ->
                    val name = stringResource(pieceNameRes(type))
                    Box(
                        modifier = Modifier
                            .size(ChoiceSize)
                            .semantics { contentDescription = name }
                            .clickable(role = Role.Button) { onPick(type) },
                        contentAlignment = Alignment.Center,
                    ) {
                        PieceGlyph(Piece(color, type), cell = ChoiceSize, colors = colors)
                    }
                }
            }
        }
    }
}

/**
 * Top-left corner of the card: centred on the target column and kept inside the board. It starts
 * at the target square and grows toward the middle of the board, so it never hangs off the edge.
 */
internal fun promotionCardOffset(
    target: GridPos,
    boardSide: Dp,
    cardWidth: Dp,
    cardHeight: Dp,
): Pair<Dp, Dp> {
    val cell = boardSide / 8
    val x = (cell * target.col + cell / 2 - cardWidth / 2).coerceIn(0.dp, maxOf(0.dp, boardSide - cardWidth))
    val y = if (target.row < 4) cell * target.row else cell * (target.row + 1) - cardHeight
    return x to y.coerceIn(0.dp, maxOf(0.dp, boardSide - cardHeight))
}

private fun pieceNameRes(type: PieceType): Int = when (type) {
    PieceType.QUEEN -> R.string.piece_queen
    PieceType.ROOK -> R.string.piece_rook
    PieceType.BISHOP -> R.string.piece_bishop
    PieceType.KNIGHT -> R.string.piece_knight
    else -> error("not a promotion piece: $type")
}

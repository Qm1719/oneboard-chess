package com.phubv.oneboard.ui.board

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.phubv.oneboard.R
import com.phubv.oneboard.domain.model.PieceColor
import com.phubv.oneboard.domain.model.PositionSnapshot
import com.phubv.oneboard.domain.model.Square
import com.phubv.oneboard.ui.theme.BoardColors
import com.phubv.oneboard.ui.theme.LocalBoardColors
import kotlin.math.roundToInt

/** Slide time of a played move (screens.md S03). */
private const val MOVE_SLIDE_MS = 150

/** Extra marks the screen asks the board to draw. Last move and check come from the snapshot. */
data class BoardHighlights(
    /** Legal target squares of the selected piece, from the engine's list; empty when hidden by the setting. */
    val targets: Set<Square> = emptySet(),
    val hint: Square? = null,
)

/**
 * The board of S03 and S06: it draws the snapshot it is given and reports taps. It holds no rules and
 * no game state (the slide animation only remembers the length of the previous move list).
 *
 * The board is a square of `min(available width, available height)`, centred in the space it gets.
 * Every square is its own accessibility node, e.g. "e4, white pawn" (AC-31).
 *
 * @param orientation the colour whose pieces are drawn at the bottom.
 * @param enabled false while the engine thinks or after the game ends: taps are ignored.
 */
@Composable
fun ChessBoard(
    snapshot: PositionSnapshot,
    orientation: PieceColor,
    selection: Square?,
    highlights: BoardHighlights,
    enabled: Boolean,
    onSquareTap: (Square) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalBoardColors.current
    val labels = rememberSquareLabels(snapshot)
    val checked = checkedKingSquare(snapshot)
    val lastMove = snapshot.lastMove

    // Slide the moved piece only when exactly one move was added (not on Undo, resume or a new game).
    val historySize = snapshot.sanHistory.size
    val previousHistorySize = remember { intArrayOf(historySize) }
    val slides = isOneMoveAhead(previousHistorySize[0], snapshot)
    SideEffect { previousHistorySize[0] = historySize }
    val slideMove = remember(snapshot.fen) { if (slides) lastMove else null }
    val progress = remember(snapshot.fen) { Animatable(if (slideMove != null) 0f else 1f) }
    LaunchedEffect(progress) {
        if (progress.value < 1f) progress.animateTo(1f, tween(MOVE_SLIDE_MS, easing = FastOutSlowInEasing))
    }

    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val side = if (constraints.maxHeight == Constraints.Infinity) maxWidth else minOf(maxWidth, maxHeight)
        val cell = side / 8
        val cellPx = with(LocalDensity.current) { cell.toPx() }

        Box(Modifier.size(side)) {
            // Layer 1: squares, highlights, coordinates, taps and accessibility.
            Column(Modifier.fillMaxSize()) {
                repeat(8) { row ->
                    Row(Modifier.weight(1f)) {
                        repeat(8) { col ->
                            val square = squareAt(col, row, orientation)
                            val piece = snapshot.board[square.index]
                            val isSelected = square == selection
                            val isTarget = square in highlights.targets
                            val isLastMove = lastMove != null && (square == lastMove.from || square == lastMove.to)
                            val isCheck = square == checked
                            val isHint = square == highlights.hint
                            SquareCell(
                                square = square,
                                orientation = orientation,
                                colors = colors,
                                isSelected = isSelected,
                                isTarget = isTarget,
                                occupied = piece != null,
                                isLastMove = isLastMove,
                                isCheck = isCheck,
                                isHint = isHint,
                                description = labels.describe(square.index),
                                state = labels.state(isSelected, isTarget, isLastMove, isCheck, isHint),
                                enabled = enabled,
                                onTap = { onSquareTap(square) },
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                            )
                        }
                    }
                }
            }

            // Layer 2: pieces. No pointer input, so taps reach the squares below; no semantics,
            // because each square already describes its piece.
            Box(Modifier.fillMaxSize().clearAndSetSemantics { }) {
                snapshot.board.forEachIndexed { index, piece ->
                    if (piece == null) return@forEachIndexed
                    val square = Square(index)
                    val target = gridPos(square, orientation)
                    val from = slideMove?.takeIf { it.to == square }?.let { gridPos(it.from, orientation) }
                    PieceGlyph(
                        piece = piece,
                        cell = cell,
                        colors = colors,
                        modifier = Modifier.offset {
                            val t = progress.value
                            val col = if (from == null) target.col.toFloat() else from.col + (target.col - from.col) * t
                            val row = if (from == null) target.row.toFloat() else from.row + (target.row - from.row) * t
                            IntOffset((col * cellPx).roundToInt(), (row * cellPx).roundToInt())
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun SquareCell(
    square: Square,
    orientation: PieceColor,
    colors: BoardColors,
    isSelected: Boolean,
    isTarget: Boolean,
    occupied: Boolean,
    isLastMove: Boolean,
    isCheck: Boolean,
    isHint: Boolean,
    description: String,
    state: String?,
    enabled: Boolean,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val base = if (isLightSquare(square)) colors.light else colors.dark
    val file = fileLabel(square, orientation)
    val rank = rankLabel(square, orientation)
    Box(
        modifier = modifier
            .drawBehind {
                drawRect(base)
                if (isLastMove) drawRect(colors.lastMove)
                if (isSelected) drawRect(colors.selected)
                if (isHint) drawRect(colors.hint)
                // Marks are shapes in an ink chosen against the tinted square, so none relies on
                // colour alone and each reaches 3:1 (lecture K-53, K-54).
                val ink = colors.markInk(colors.tinted(base, isLastMove, isSelected, isHint))
                val unit = size.minDimension
                if (isLastMove) {
                    // Outline inside the square edge.
                    val w = unit * 0.06f
                    drawRect(
                        color = ink,
                        topLeft = Offset(w / 2f, w / 2f),
                        size = Size(size.width - w, size.height - w),
                        style = Stroke(width = w),
                    )
                }
                if (isCheck) {
                    drawRect(
                        Brush.radialGradient(
                            colors = listOf(colors.check, Color.Transparent),
                            center = center,
                            radius = unit * 0.7f,
                        ),
                    )
                    // Two corner triangles (top-end and bottom-start, clear of the coordinate labels).
                    val t = unit * 0.28f
                    drawPath(
                        Path().apply {
                            moveTo(size.width, 0f); lineTo(size.width - t, 0f); lineTo(size.width, t); close()
                            moveTo(0f, size.height); lineTo(t, size.height); lineTo(0f, size.height - t); close()
                        },
                        color = ink,
                    )
                }
                if (isTarget) {
                    if (occupied) {
                        // Ring on an occupied square so the piece stays visible.
                        drawCircle(
                            color = ink,
                            radius = unit * 0.46f,
                            center = Offset(size.width / 2f, size.height / 2f),
                            style = Stroke(width = unit * 0.08f),
                        )
                    } else {
                        drawCircle(color = ink, radius = 6.dp.toPx())
                    }
                }
            }
            .semantics {
                contentDescription = description
                if (state != null) stateDescription = state
            }
            .clickable(
                enabled = enabled,
                role = Role.Button,
                interactionSource = null,
                indication = null,
                onClick = onTap,
            ),
    ) {
        val ink = colors.labelInk(base)
        if (rank != null) {
            Text(
                text = rank,
                style = MaterialTheme.typography.labelSmall,
                color = ink,
                modifier = Modifier.align(Alignment.TopStart).padding(start = 2.dp, top = 1.dp).clearAndSetSemantics { },
            )
        }
        if (file != null) {
            Text(
                text = file,
                style = MaterialTheme.typography.labelSmall,
                color = ink,
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = 2.dp, bottom = 1.dp).clearAndSetSemantics { },
            )
        }
    }
}

/** Accessibility strings, resolved once per snapshot and locale instead of once per square. */
private class SquareLabels(
    private val descriptions: List<String>,
    private val selected: String,
    private val target: String,
    private val lastMove: String,
    private val check: String,
    private val hint: String,
) {
    fun describe(index: Int): String = descriptions[index]

    fun state(selected: Boolean, target: Boolean, lastMove: Boolean, check: Boolean, hint: Boolean): String? {
        val parts = buildList {
            if (selected) add(this@SquareLabels.selected)
            if (target) add(this@SquareLabels.target)
            if (check) add(this@SquareLabels.check)
            if (hint) add(this@SquareLabels.hint)
            if (lastMove) add(this@SquareLabels.lastMove)
        }
        return if (parts.isEmpty()) null else parts.joinToString(", ")
    }
}

@Composable
private fun rememberSquareLabels(snapshot: PositionSnapshot): SquareLabels {
    val res = LocalResources.current
    return remember(snapshot.board, res) {
        SquareLabels(
            descriptions = List(64) { index ->
                val name = Square(index).name
                val piece = snapshot.board[index]
                if (piece == null) {
                    res.getString(R.string.cd_square_empty, name)
                } else {
                    res.getString(R.string.cd_square, name, res.getString(piece.descriptionRes()))
                }
            },
            selected = res.getString(R.string.cd_state_selected),
            target = res.getString(R.string.cd_state_target),
            lastMove = res.getString(R.string.cd_state_last_move),
            check = res.getString(R.string.cd_state_check),
            hint = res.getString(R.string.cd_state_hint),
        )
    }
}

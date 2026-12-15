package com.phubv.oneboard.ui.puzzle

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.phubv.oneboard.R
import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.AttemptOutcome
import com.phubv.oneboard.domain.model.PieceColor
import com.phubv.oneboard.domain.puzzle.PuzzleFeedback
import com.phubv.oneboard.ui.board.BoardHighlights
import com.phubv.oneboard.ui.board.ChessBoard
import com.phubv.oneboard.ui.board.PromotionPicker
import com.phubv.oneboard.ui.board.gridPos
import com.phubv.oneboard.ui.common.OneBoardTopBar
import com.phubv.oneboard.ui.common.Skeleton
import com.phubv.oneboard.ui.common.StateKind
import com.phubv.oneboard.ui.common.StateMessage
import com.phubv.oneboard.ui.settings.SettingsViewModel

/** The tick on a correct move (no theme colour is green). */
private val CorrectGreen = Color(0xFF2E7D32)

/**
 * S06 entry. Back first closes the unsolved puzzle (the session decides what that costs, AC-16) and
 * then leaves. The ViewModel belongs to this back-stack entry, so opening Themes keeps the puzzle.
 */
@Composable
fun PuzzleRoute(
    onBack: () -> Unit,
    onThemes: () -> Unit,
    viewModel: PuzzleViewModel = hiltViewModel(),
    settingsViewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val profile by viewModel.profile.collectAsStateWithLifecycle()
    val settings by settingsViewModel.settings.collectAsStateWithLifecycle()
    val leave = { viewModel.leave(onBack) }
    BackHandler(onBack = leave)
    PuzzleScreen(
        state = state,
        rating = profile.rating,
        themeFilter = profile.themeFilter,
        showLegalMoves = settings.showLegalMoves,
        onEvent = viewModel::onEvent,
        onBack = leave,
        onThemes = onThemes,
    )
}

@Composable
fun PuzzleScreen(
    state: PuzzleUiState,
    rating: Int,
    themeFilter: String?,
    onEvent: (PuzzleUiEvent) -> Unit,
    onBack: () -> Unit,
    onThemes: () -> Unit,
    showLegalMoves: Boolean = true,
) {
    Scaffold(
        topBar = {
            OneBoardTopBar(
                title = stringResource(R.string.puzzle_title),
                onBack = onBack,
                actions = { TextButton(onClick = onThemes) { Text(stringResource(R.string.puzzle_themes_action)) } },
            )
        },
    ) { inner ->
        Box(Modifier.fillMaxSize().padding(inner)) {
            when (state) {
                PuzzleUiState.Importing -> StateMessage(
                    kind = StateKind.Loading,
                    title = stringResource(R.string.puzzle_importing),
                    modifier = Modifier.align(Alignment.Center),
                )
                PuzzleUiState.Loading -> LoadingBoard()
                is PuzzleUiState.Solving -> PuzzleContent(
                    board = state.board,
                    solving = state,
                    solved = null,
                    isRepeat = state.isRepeat,
                    rating = rating,
                    themeFilter = themeFilter,
                    showLegalMoves = showLegalMoves,
                    onEvent = onEvent,
                    onThemes = onThemes,
                )
                is PuzzleUiState.Solved -> PuzzleContent(
                    board = state.board,
                    solving = null,
                    solved = state,
                    isRepeat = state.isRepeat,
                    rating = rating,
                    themeFilter = themeFilter,
                    showLegalMoves = showLegalMoves,
                    onEvent = onEvent,
                    onThemes = onThemes,
                )
                is PuzzleUiState.Empty -> StateMessage(
                    kind = StateKind.Empty,
                    title = stringResource(R.string.puzzle_empty_theme),
                    modifier = Modifier.align(Alignment.Center),
                    actionLabel = stringResource(if (state.themeFilter != null) R.string.puzzle_all_themes else R.string.common_retry),
                    onAction = { onEvent(if (state.themeFilter != null) PuzzleUiEvent.AllThemes else PuzzleUiEvent.Retry) },
                )
                is PuzzleUiState.Error -> ErrorState(
                    error = state.error,
                    onEvent = onEvent,
                    onBack = onBack,
                    modifier = Modifier.align(Alignment.Center),
                )
            }
        }
    }
}

/** Board-shaped skeleton while the next puzzle is chosen (screens.md S06, Loading). */
@Composable
private fun LoadingBoard() {
    BoxWithConstraints(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
        Skeleton(Modifier.size(minOf(maxWidth, maxHeight)))
    }
}

/** Import failure and storage trouble offer Retry; an unavailable engine offers Back; anything else the next puzzle (as S03). */
@Composable
private fun ErrorState(
    error: AppError,
    onEvent: (PuzzleUiEvent) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val (title, action) = when (error) {
        AppError.PuzzleImportFailed, AppError.Unknown, is AppError.Service ->
            R.string.error_puzzle_import to (R.string.common_retry to { onEvent(PuzzleUiEvent.Retry) })
        AppError.EngineUnavailable ->
            R.string.error_engine_unavailable to (R.string.common_back to onBack)
        else ->
            R.string.error_engine_failed to (R.string.puzzle_next to { onEvent(PuzzleUiEvent.Next) })
    }
    StateMessage(
        kind = StateKind.Error,
        title = stringResource(title),
        modifier = modifier,
        actionLabel = stringResource(action.first),
        onAction = action.second,
    )
}

@Composable
private fun PuzzleContent(
    board: PuzzleBoard,
    solving: PuzzleUiState.Solving?,
    solved: PuzzleUiState.Solved?,
    isRepeat: Boolean,
    rating: Int,
    themeFilter: String?,
    showLegalMoves: Boolean,
    onEvent: (PuzzleUiEvent) -> Unit,
    onThemes: () -> Unit,
) {
    @Composable
    fun boardArea(modifier: Modifier) = BoardArea(board, showLegalMoves, enabled = solving?.busy == false, onEvent, modifier)

    @Composable
    fun info() = InfoRow(rating, themeFilter, board.userIsWhite, onThemes)

    @Composable
    fun panel() = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (isRepeat) {
            Text(
                text = stringResource(R.string.puzzle_repeat_note),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        FeedbackLine(solving, solved)
        if (solved != null) SourceGameLink(solved.gameUrl)
        Buttons(solving, solved, onEvent)
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (maxWidth > maxHeight) {
            Row(Modifier.fillMaxSize().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                boardArea(Modifier.weight(1f).fillMaxHeight())
                Column(
                    Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    info()
                    panel()
                }
            }
        } else {
            // Board edge to edge for the largest squares; the other rows keep the 8 dp side margin.
            Column(
                Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(Modifier.padding(horizontal = 8.dp)) { info() }
                boardArea(Modifier.weight(1f).fillMaxWidth())
                Box(Modifier.padding(horizontal = 8.dp)) { panel() }
            }
        }
    }
}

/** "Your rating 1240", the active theme as a chip, and the side the user plays (screens.md S06). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InfoRow(rating: Int, themeFilter: String?, userIsWhite: Boolean, onThemes: () -> Unit) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = stringResource(R.string.puzzle_your_rating, rating), style = MaterialTheme.typography.titleSmall)
        if (themeFilter != null) {
            val name = themeName(themeFilter)
            val description = stringResource(R.string.cd_puzzle_theme_chip, name)
            AssistChip(
                onClick = onThemes,
                label = { Text(name) },
                modifier = Modifier.semantics { contentDescription = description },
            )
        }
        Text(
            text = stringResource(if (userIsWhite) R.string.puzzle_white_to_move else R.string.puzzle_black_to_move),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** The board, square, with the tick or cross and the promotion picker over exactly its area. */
@Composable
private fun BoardArea(
    board: PuzzleBoard,
    showLegalMoves: Boolean,
    enabled: Boolean,
    onEvent: (PuzzleUiEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val orientation = if (board.userIsWhite) PieceColor.WHITE else PieceColor.BLACK
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val side = minOf(maxWidth, maxHeight)
        Box(Modifier.size(side)) {
            ChessBoard(
                snapshot = board.snapshot,
                orientation = orientation,
                selection = board.selection,
                highlights = BoardHighlights(
                    targets = if (showLegalMoves) board.targets else emptySet(),
                    hint = board.hintFrom,
                ),
                enabled = enabled && board.promotion == null,
                onSquareTap = { onEvent(PuzzleUiEvent.SquareTapped(it)) },
                modifier = Modifier.fillMaxSize(),
            )
            board.mark?.let { mark ->
                val cell = side / 8
                val badge = cell * 0.5f
                val pos = gridPos(mark.square, orientation)
                MarkBadge(
                    kind = mark.kind,
                    modifier = Modifier
                        .offset(x = cell * (pos.col + 1) - badge, y = cell * pos.row)
                        .size(badge),
                )
            }
            board.promotion?.let { choices ->
                PromotionPicker(
                    color = orientation,
                    target = choices.first().uci.to,
                    orientation = orientation,
                    onPick = { onEvent(PuzzleUiEvent.PromotionChosen(it)) },
                    onDismiss = { onEvent(PuzzleUiEvent.PromotionDismissed) },
                )
            }
        }
    }
}

/** Green tick or red cross in a round badge at the corner of the target square. */
@Composable
private fun MarkBadge(kind: MarkKind, modifier: Modifier = Modifier) {
    val fill = if (kind == MarkKind.CORRECT) CorrectGreen else MaterialTheme.colorScheme.error
    val description = stringResource(if (kind == MarkKind.CORRECT) R.string.cd_mark_correct else R.string.cd_mark_wrong)
    Canvas(modifier.semantics { contentDescription = description }) {
        val w = size.width
        drawCircle(color = fill, radius = w / 2)
        val stroke = Stroke(width = w * 0.12f, cap = StrokeCap.Round)
        if (kind == MarkKind.CORRECT) {
            val a = Offset(w * 0.27f, w * 0.52f)
            val b = Offset(w * 0.43f, w * 0.68f)
            val c = Offset(w * 0.74f, w * 0.34f)
            drawLine(Color.White, a, b, stroke.width, stroke.cap)
            drawLine(Color.White, b, c, stroke.width, stroke.cap)
        } else {
            drawLine(Color.White, Offset(w * 0.30f, w * 0.30f), Offset(w * 0.70f, w * 0.70f), stroke.width, stroke.cap)
            drawLine(Color.White, Offset(w * 0.70f, w * 0.30f), Offset(w * 0.30f, w * 0.70f), stroke.width, stroke.cap)
        }
    }
}

/** "Your turn", "Not the move. Try again." or "Solved! +12"; a polite live region, so TalkBack reads each change. */
@Composable
private fun FeedbackLine(solving: PuzzleUiState.Solving?, solved: PuzzleUiState.Solved?) {
    val wrong = solving?.feedback == PuzzleFeedback.WRONG
    val text = when {
        solved != null -> if (solved.outcome == AttemptOutcome.SOLVED_FIRST_TRY) {
            stringResource(R.string.puzzle_solved_delta, "%+d".format(solved.ratingDelta))
        } else {
            stringResource(R.string.puzzle_solved)
        }
        solving?.feedback == PuzzleFeedback.YOUR_TURN -> stringResource(R.string.puzzle_your_turn)
        wrong -> stringResource(R.string.puzzle_wrong)
        else -> ""
    }
    Column(
        modifier = Modifier.fillMaxWidth().heightIn(min = if (solved != null) 56.dp else 28.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Text(
            text = text,
            style = if (solved != null) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge,
            color = if (wrong) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
        )
        // The puzzle's own rating only once the attempt has an outcome (screens.md S06).
        if (solved != null) {
            Text(
                text = stringResource(R.string.puzzle_puzzle_rating, solved.puzzleRating),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** "Source game" opens the browser; a phone without one simply does nothing. */
@Composable
private fun SourceGameLink(gameUrl: String?) {
    if (gameUrl == null) return
    val uriHandler = LocalUriHandler.current
    TextButton(onClick = { runCatching { uriHandler.openUri(gameUrl) } }) {
        Text(stringResource(R.string.puzzle_source_game))
    }
}

/** Hint, Show solution, Next; Next is the primary button once the puzzle is solved (screens.md S06). */
@Composable
private fun Buttons(solving: PuzzleUiState.Solving?, solved: PuzzleUiState.Solved?, onEvent: (PuzzleUiEvent) -> Unit) {
    val canHelp = solving != null && !solving.busy
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
            onClick = { onEvent(PuzzleUiEvent.Hint) },
            enabled = canHelp,
            modifier = Modifier.weight(1f),
        ) { Text(stringResource(R.string.puzzle_hint)) }
        OutlinedButton(
            onClick = { onEvent(PuzzleUiEvent.ShowSolution) },
            enabled = canHelp,
            modifier = Modifier.weight(1f),
        ) { Text(stringResource(R.string.puzzle_solution)) }
        val nextEnabled = solved != null || solving?.busy == false
        if (solved != null) {
            Button(onClick = { onEvent(PuzzleUiEvent.Next) }, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.puzzle_next))
            }
        } else {
            OutlinedButton(onClick = { onEvent(PuzzleUiEvent.Next) }, enabled = nextEnabled, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.puzzle_next))
            }
        }
    }
}

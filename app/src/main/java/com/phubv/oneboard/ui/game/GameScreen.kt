package com.phubv.oneboard.ui.game

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.phubv.oneboard.R
import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.EngineCapabilities
import com.phubv.oneboard.domain.model.Game
import com.phubv.oneboard.domain.model.LegalMove
import com.phubv.oneboard.domain.model.Piece
import com.phubv.oneboard.domain.model.PieceColor
import com.phubv.oneboard.domain.model.PieceType
import com.phubv.oneboard.domain.model.PositionSnapshot
import com.phubv.oneboard.domain.model.Square
import com.phubv.oneboard.domain.model.StrongEval
import com.phubv.oneboard.domain.model.UserColor
import com.phubv.oneboard.domain.repo.Settings
import com.phubv.oneboard.domain.usecase.game.capturedPieces
import com.phubv.oneboard.ui.board.BoardHighlights
import com.phubv.oneboard.ui.board.ChessBoard
import com.phubv.oneboard.ui.board.PieceGlyph
import com.phubv.oneboard.ui.board.PromotionPicker
import com.phubv.oneboard.ui.common.MoreIcon
import com.phubv.oneboard.ui.common.OneBoardTopBar
import com.phubv.oneboard.ui.common.Skeleton
import com.phubv.oneboard.ui.common.StateKind
import com.phubv.oneboard.ui.common.StateMessage
import com.phubv.oneboard.ui.settings.DebugMenus
import com.phubv.oneboard.ui.settings.SettingsViewModel
import com.phubv.oneboard.ui.theme.LocalBoardColors

/**
 * S03 with S02, S04 and S05 over it. [resume] opens the unfinished game; otherwise the New game
 * sheet opens first and its Start begins the game.
 */
@Composable
fun GameRoute(
    resume: Boolean,
    onBack: () -> Unit,
    onHome: () -> Unit,
    viewModel: GameViewModel = hiltViewModel(),
    settingsViewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val settings by settingsViewModel.settings.collectAsStateWithLifecycle()
    val capabilities by viewModel.engineCapabilities.collectAsStateWithLifecycle()
    // Survives rotation, so a recreated screen does not reload (and cancel) the running game.
    var resumeRequested by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(resume) {
        if (resume && !resumeRequested) {
            resumeRequested = true
            viewModel.onEvent(GameUiEvent.Resume)
        }
    }
    GameScreen(
        state = state,
        onEvent = viewModel::onEvent,
        onBack = onBack,
        onHome = onHome,
        startWithSheet = !resume,
        showLegalMoves = settings.showLegalMoves,
        defaultLevel = settings.defaultLevel,
        capabilities = capabilities,
    )
}

@Composable
fun GameScreen(
    state: GameUiState,
    onEvent: (GameUiEvent) -> Unit,
    onBack: () -> Unit,
    onHome: () -> Unit,
    startWithSheet: Boolean,
    showLegalMoves: Boolean = true,
    defaultLevel: Int = Settings.DEFAULT_LEVEL,
    capabilities: EngineCapabilities = EngineCapabilities(StrongEval.NOT_PREPARED),
) {
    var sheetOpen by rememberSaveable { mutableStateOf(startWithSheet) }
    var flipped by rememberSaveable { mutableStateOf(false) }
    var confirmResign by rememberSaveable { mutableStateOf(false) }
    val shown = state.shown()
    val finishedId = (state as? GameUiState.Finished)?.game?.id
    var resultDismissed by rememberSaveable(finishedId) { mutableStateOf(false) }

    val title = shown?.game?.let {
        stringResource(R.string.game_level_title, it.level, stringResource(levelNameRes(it.level)))
    } ?: stringResource(R.string.newgame_title)

    Scaffold(
        topBar = {
            OneBoardTopBar(
                title = title,
                onBack = onBack,
                actions = {
                    OverflowMenu(
                        onNewGame = { sheetOpen = true },
                        onFlip = { flipped = !flipped },
                        flipEnabled = shown != null,
                    )
                },
            )
        },
    ) { inner ->
        Box(Modifier.fillMaxSize().padding(inner)) {
            DebugMenus.instance?.Overlay(Modifier.align(Alignment.TopEnd))
            when {
                shown != null -> GameContent(
                    shown = shown,
                    flipped = flipped,
                    showLegalMoves = showLegalMoves,
                    onEvent = onEvent,
                    onNewGame = { sheetOpen = true },
                    onResign = { confirmResign = true },
                    onHome = onHome,
                )
                state is GameUiState.Error -> StateMessage(
                    kind = StateKind.Error,
                    modifier = Modifier.align(Alignment.Center),
                    title = stringResource(state.error.messageRes()),
                    body = state.error.takeIf { it.isStrongEvalError() }?.let { stringResource(strongFailureRes(it)) },
                    actionLabel = if (state.error == AppError.EngineUnavailable) {
                        stringResource(R.string.common_back)
                    } else {
                        stringResource(R.string.game_new)
                    },
                    onAction = if (state.error == AppError.EngineUnavailable) onBack else ({ sheetOpen = true }),
                )
                state is GameUiState.PreparingEngine -> PreparingEngine(
                    progress = state.progress,
                    modifier = Modifier.align(Alignment.Center),
                )
                state is GameUiState.StrongEvalFailed -> StrongEvalFailed(
                    error = state.error,
                    onEvent = onEvent,
                    modifier = Modifier.align(Alignment.Center),
                )
                else -> LoadingBoard()
            }
        }
    }

    if (sheetOpen) {
        NewGameSheet(
            replacesGame = state is GameUiState.Playing || state is GameUiState.Promotion,
            defaultLevel = defaultLevel,
            strongEval = capabilities.strongEval,
            strongFailure = capabilities.failure,
            onStart = { color, level ->
                sheetOpen = false
                flipped = false
                onEvent(GameUiEvent.Start(color, level))
            },
            onDismiss = {
                sheetOpen = false
                // Opened on entry and closed without starting: there is no game to show.
                if (state is GameUiState.Loading) onBack()
            },
        )
    }

    if (confirmResign) {
        AlertDialog(
            onDismissRequest = { confirmResign = false },
            title = { Text(stringResource(R.string.game_resign_confirm_title)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmResign = false
                    onEvent(GameUiEvent.Resign)
                }) { Text(stringResource(R.string.game_resign_confirm_yes)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmResign = false }) { Text(stringResource(R.string.common_cancel)) }
            },
        )
    }

    if (state is GameUiState.Finished && !resultDismissed) {
        ResultDialog(
            outcome = state.result.outcomeFor(state.game.userColor),
            reason = state.reason,
            onNewGame = {
                resultDismissed = true
                sheetOpen = true
            },
            onHome = onHome,
            onDismiss = { resultDismissed = true },
        )
    }
}

@Composable
private fun OverflowMenu(onNewGame: () -> Unit, onFlip: () -> Unit, flipEnabled: Boolean) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(imageVector = MoreIcon, contentDescription = stringResource(R.string.common_more))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.game_new)) },
                onClick = {
                    open = false
                    onNewGame()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.game_flip)) },
                enabled = flipEnabled,
                onClick = {
                    open = false
                    onFlip()
                },
            )
        }
    }
}

/** Board-shaped skeleton while the first snapshot loads (screens.md S03, Loading). */
@Composable
private fun LoadingBoard() {
    BoxWithConstraints(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
        Skeleton(Modifier.size(minOf(maxWidth, maxHeight)))
    }
}

/** What S03 draws, whichever of Playing, Promotion or Finished the ViewModel is in. */
private data class Shown(
    val game: Game,
    val snapshot: PositionSnapshot,
    val selection: Square?,
    val targets: Set<Square>,
    val thinking: Boolean,
    val canUndo: Boolean,
    val finished: Boolean,
    val promotion: List<LegalMove>?,
)

private fun GameUiState.shown(): Shown? = when (this) {
    is GameUiState.Playing -> Shown(game, snapshot, selection, targets, thinking, canUndo, false, null)
    is GameUiState.Promotion -> with(playing) {
        Shown(game, snapshot, selection, targets, thinking, canUndo, false, choices)
    }
    is GameUiState.Finished -> Shown(game, snapshot, null, emptySet(), false, false, true, null)
    else -> null
}

/** S03 "Preparing engine" (AC-37): S14 loading, plus a bar while the networks are copied. */
@Composable
private fun PreparingEngine(progress: Float?, modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        StateMessage(kind = StateKind.Loading, title = stringResource(R.string.game_preparing_engine))
        if (progress != null) {
            val percent = (progress * 100).toInt()
            val description = stringResource(R.string.cd_preparing_progress, percent)
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 48.dp)
                    .semantics { contentDescription = description },
            )
        }
    }
}

/** S03 "strong levels unavailable" for a resumed level-7 or level-8 game (AC-37). */
@Composable
private fun StrongEvalFailed(error: AppError, onEvent: (GameUiEvent) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        StateMessage(
            kind = StateKind.Error,
            title = stringResource(R.string.error_strong_unavailable),
            body = stringResource(strongFailureRes(error)),
            actionLabel = stringResource(R.string.game_continue_level6),
            onAction = { onEvent(GameUiEvent.ContinueAtLevel6) },
        )
        TextButton(onClick = { onEvent(GameUiEvent.RetryStrongEval) }) {
            Text(stringResource(R.string.newgame_nnue_retry))
        }
    }
}

private fun AppError.messageRes(): Int = when (this) {
    AppError.EngineUnavailable -> R.string.error_engine_unavailable
    AppError.StrongEvalUnavailable, AppError.NotEnoughStorage -> R.string.error_strong_unavailable
    else -> R.string.error_engine_failed
}

@Composable
private fun GameContent(
    shown: Shown,
    flipped: Boolean,
    showLegalMoves: Boolean,
    onEvent: (GameUiEvent) -> Unit,
    onNewGame: () -> Unit,
    onResign: () -> Unit,
    onHome: () -> Unit,
) {
    val userColor = if (shown.game.userColor == UserColor.WHITE) PieceColor.WHITE else PieceColor.BLACK
    val bottom = if (flipped) userColor.other() else userColor
    val rows = remember(shown.game.record.startFen, shown.snapshot.sanHistory) {
        moveRows(shown.game.record.startFen, shown.snapshot.sanHistory)
    }
    val captured = remember(shown.snapshot.board) { capturedPieces(shown.snapshot.board) }

    // TalkBack: announce each move played (AC-31). Only when the list grows, so resuming a game,
    // Undo and the first frame stay silent.
    val sanCount = shown.snapshot.sanHistory.size
    val lastSan = shown.snapshot.sanHistory.lastOrNull()
    val moverIsUser = (if (shown.snapshot.whiteToMove) PieceColor.BLACK else PieceColor.WHITE) == userColor
    val mover = stringResource(if (moverIsUser) R.string.game_player_you else R.string.game_player_engine)
    val announcement = lastSan?.let { stringResource(R.string.cd_move_played, mover, it) }.orEmpty()
    var previousCount by remember { mutableIntStateOf(sanCount) }
    var announce by remember { mutableStateOf("") }
    LaunchedEffect(sanCount) {
        announce = if (sanCount > previousCount) announcement else ""
        previousCount = sanCount
    }

    @Composable
    fun playerRow(color: PieceColor) = PlayerRow(
        isEngine = color != userColor,
        taken = if (color == PieceColor.WHITE) captured.byWhite else captured.byBlack,
        takenColor = color.other(),
        thinking = shown.thinking && color != userColor,
    )

    @Composable
    fun board(modifier: Modifier) = BoardArea(shown, userColor, bottom, showLegalMoves, onEvent, modifier)

    @Composable
    fun controls() = Controls(
        shown = shown,
        onUndo = { onEvent(GameUiEvent.Undo) },
        onResign = onResign,
        onNewGame = onNewGame,
        onHome = onHome,
    )

    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (maxWidth > maxHeight) {
            Row(Modifier.fillMaxSize().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                board(Modifier.weight(1f).fillMaxHeight())
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    playerRow(bottom.other())
                    MoveList(rows, announce, vertical = true, modifier = Modifier.weight(1f).fillMaxWidth())
                    playerRow(bottom)
                    controls()
                }
            }
        } else {
            // The board runs edge to edge so each square is as large as the width allows (a 360 dp
            // phone gets 45 dp, a 411 dp phone 51 dp); the other rows keep the 8 dp side margin.
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(Modifier.padding(horizontal = 8.dp)) { playerRow(bottom.other()) }
                board(Modifier.weight(1f).fillMaxWidth())
                Box(Modifier.padding(horizontal = 8.dp)) { playerRow(bottom) }
                MoveList(rows, announce, vertical = false, modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp).heightIn(min = 40.dp))
                Box(Modifier.padding(horizontal = 8.dp)) { controls() }
            }
        }
    }
}

private fun PieceColor.other() = if (this == PieceColor.WHITE) PieceColor.BLACK else PieceColor.WHITE

/** The board, square, with the promotion picker over exactly its area (S04). */
@Composable
private fun BoardArea(
    shown: Shown,
    userColor: PieceColor,
    orientation: PieceColor,
    showLegalMoves: Boolean,
    onEvent: (GameUiEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        Box(Modifier.size(minOf(maxWidth, maxHeight))) {
            ChessBoard(
                snapshot = shown.snapshot,
                orientation = orientation,
                selection = shown.selection,
                // "Show legal moves" off hides the dots; the move itself still works (screens.md S03).
                highlights = BoardHighlights(targets = if (showLegalMoves) shown.targets else emptySet()),
                enabled = !shown.thinking && !shown.finished && shown.promotion == null,
                onSquareTap = { onEvent(GameUiEvent.SquareTapped(it)) },
                modifier = Modifier.fillMaxSize(),
            )
            shown.promotion?.let { choices ->
                PromotionPicker(
                    color = userColor,
                    target = choices.first().uci.to,
                    orientation = orientation,
                    onPick = { onEvent(GameUiEvent.PromotionChosen(it)) },
                    onDismiss = { onEvent(GameUiEvent.PromotionDismissed) },
                )
            }
        }
    }
}

/** Name, captured pieces and, for the engine, the thinking indicator (screens.md S03). */
@Composable
private fun PlayerRow(isEngine: Boolean, taken: List<PieceType>, takenColor: PieceColor, thinking: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = stringResource(if (isEngine) R.string.game_player_engine else R.string.game_player_you),
            style = MaterialTheme.typography.titleSmall,
        )
        if (taken.isNotEmpty()) {
            val names = taken.map { stringResource(it.nameRes()) }.joinToString()
            val description = stringResource(R.string.cd_captured_pieces, names)
            val colors = LocalBoardColors.current
            Row(
                modifier = Modifier.semantics { contentDescription = description },
                horizontalArrangement = Arrangement.spacedBy((-6).dp),
            ) {
                taken.forEach { PieceGlyph(Piece(takenColor, it), cell = 20.dp, colors = colors, modifier = Modifier.clearAndSetSemantics { }) }
            }
        }
        if (thinking) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.game_thinking),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    CircularProgressIndicator(modifier = Modifier.size(18.dp).clearAndSetSemantics { }, strokeWidth = 2.dp)
                }
            }
        }
    }
}

private fun PieceType.nameRes(): Int = when (this) {
    PieceType.QUEEN -> R.string.piece_queen
    PieceType.ROOK -> R.string.piece_rook
    PieceType.BISHOP -> R.string.piece_bishop
    PieceType.KNIGHT -> R.string.piece_knight
    PieceType.PAWN -> R.string.piece_pawn
    PieceType.KING -> error("a king is never captured")
}

/** Moves in SAN with move numbers, scrolled to the latest (AC-09). */
@Composable
private fun MoveList(rows: List<MoveRow>, announcement: String, vertical: Boolean, modifier: Modifier = Modifier) {
    val listState = rememberLazyListState()
    LaunchedEffect(rows.size) {
        if (rows.isNotEmpty()) listState.animateScrollToItem(rows.lastIndex)
    }
    val labels = rows.map { it.label() }
    // Polite live region: TalkBack reads the new text once, without moving focus.
    val live = modifier.semantics {
        liveRegion = LiveRegionMode.Polite
        if (announcement.isNotEmpty()) contentDescription = announcement
    }
    if (vertical) {
        LazyColumn(live, state = listState) {
            itemsIndexed(labels) { index, text -> MoveText(text, latest = index == labels.lastIndex) }
        }
    } else {
        LazyRow(
            live,
            state = listState,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            itemsIndexed(labels) { index, text -> MoveText(text, latest = index == labels.lastIndex) }
        }
    }
}

@Composable
private fun MoveText(text: String, latest: Boolean) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = if (latest) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
    )
}

@Composable
private fun MoveRow.label(): String = when {
    white != null && black != null -> stringResource(R.string.game_move_pair, number, white) + " " + black
    white != null -> stringResource(R.string.game_move_pair, number, white)
    else -> stringResource(R.string.game_move_black_first, number, black.orEmpty())
}

@Composable
private fun Controls(
    shown: Shown,
    onUndo: () -> Unit,
    onResign: () -> Unit,
    onNewGame: () -> Unit,
    onHome: () -> Unit,
) {
    // Three buttons share the width, so the default 24 dp side padding is cut and each label stays on one line.
    val padding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (shown.finished) {
            Button(onClick = onNewGame, contentPadding = padding, modifier = Modifier.weight(1f)) {
                OneLine(stringResource(R.string.result_new_game))
            }
            OutlinedButton(onClick = onHome, contentPadding = padding, modifier = Modifier.weight(1f)) {
                OneLine(stringResource(R.string.result_home))
            }
        } else {
            OutlinedButton(onClick = onUndo, enabled = shown.canUndo, contentPadding = padding, modifier = Modifier.weight(1f)) {
                OneLine(stringResource(R.string.game_undo))
            }
            OutlinedButton(onClick = onResign, contentPadding = padding, modifier = Modifier.weight(1f)) {
                OneLine(stringResource(R.string.game_resign))
            }
            Button(onClick = onNewGame, contentPadding = padding, modifier = Modifier.weight(1f)) {
                OneLine(stringResource(R.string.game_new))
            }
        }
    }
}

@Composable
private fun OneLine(text: String) = Text(text, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)

/** One line of the move list: a move number with White's and Black's move (either may be absent). */
internal data class MoveRow(val number: Int, val white: String?, val black: String?)

/**
 * Groups [san] into numbered rows. Numbering starts from the start FEN's side to move and move
 * number (fields 2 and 6); this is list formatting, not a chess rule.
 */
internal fun moveRows(startFen: String, san: List<String>): List<MoveRow> {
    val fields = startFen.split(' ')
    val blackFirst = fields.getOrNull(1) == "b"
    var number = fields.getOrNull(5)?.toIntOrNull() ?: 1
    val rows = mutableListOf<MoveRow>()
    var i = 0
    if (blackFirst && san.isNotEmpty()) {
        rows += MoveRow(number, null, san[0])
        number++
        i = 1
    }
    while (i < san.size) {
        rows += MoveRow(number, san[i], san.getOrNull(i + 1))
        number++
        i += 2
    }
    return rows
}

package com.phubv.oneboard.ui.puzzle

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.PieceColor
import com.phubv.oneboard.domain.model.PuzzleProfile
import com.phubv.oneboard.domain.model.Result
import com.phubv.oneboard.domain.model.Square
import com.phubv.oneboard.domain.model.UciMove
import com.phubv.oneboard.domain.puzzle.PuzzleSession
import com.phubv.oneboard.domain.puzzle.PuzzleSessionFactory
import com.phubv.oneboard.domain.puzzle.PuzzleSessionState
import com.phubv.oneboard.domain.puzzle.PuzzleStep
import com.phubv.oneboard.domain.usecase.PlayMoveSoundUseCase
import com.phubv.oneboard.domain.usecase.puzzle.ImportPuzzlesUseCase
import com.phubv.oneboard.domain.usecase.puzzle.NextPuzzle
import com.phubv.oneboard.domain.usecase.puzzle.NextPuzzleUseCase
import com.phubv.oneboard.domain.usecase.puzzle.ObservePuzzleProfileUseCase
import com.phubv.oneboard.domain.usecase.puzzle.SetPuzzleThemeUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * S06 (AC-12, AC-13, AC-15, AC-17). The rules live in [PuzzleSession]: this class only turns its
 * answers into screen states, times the animations of screens.md S06 and maps taps to UCI moves
 * from the snapshot's legal-move list (architecture.md §2 rule 5).
 *
 * Calls into the session are shielded from cancellation, because a half-finished call could store an
 * attempt without the session knowing; only the waits between animation steps are cancelled.
 */
@HiltViewModel
class PuzzleViewModel @Inject constructor(
    private val importPuzzles: ImportPuzzlesUseCase,
    private val nextPuzzle: NextPuzzleUseCase,
    private val sessions: PuzzleSessionFactory,
    private val setTheme: SetPuzzleThemeUseCase,
    observeProfile: ObservePuzzleProfileUseCase,
    private val playMoveSound: PlayMoveSoundUseCase,
) : ViewModel() {

    private val _uiState = MutableStateFlow<PuzzleUiState>(PuzzleUiState.Importing)
    val uiState: StateFlow<PuzzleUiState> = _uiState.asStateFlow()

    private val _profile = MutableStateFlow(PuzzleProfile.NEW)

    /** The stored profile: the rating for the info row and the active theme for the chip. */
    val profile: StateFlow<PuzzleProfile> = _profile.asStateFlow()

    private var session: PuzzleSession? = null
    private var job: Job? = null

    /** Set by [leave], so a second Back press does not pop twice. */
    private var leaving = false

    init {
        viewModelScope.launch {
            observeProfile().collect { stored ->
                _profile.value = stored
                // A theme chosen on S07 (or "All themes") while no puzzle was on screen: look again.
                val empty = _uiState.value as? PuzzleUiState.Empty
                if (empty != null && empty.themeFilter != stored.themeFilter) loadNext()
            }
        }
        load()
    }

    fun onEvent(event: PuzzleUiEvent) {
        when (event) {
            is PuzzleUiEvent.SquareTapped -> onSquareTapped(event.square)
            is PuzzleUiEvent.PromotionChosen -> {
                val solving = _uiState.value as? PuzzleUiState.Solving ?: return
                val move = solving.board.promotion?.firstOrNull { it.promotion == event.piece } ?: return
                submit(move.uci)
            }
            PuzzleUiEvent.PromotionDismissed -> {
                val solving = _uiState.value as? PuzzleUiState.Solving ?: return
                _uiState.value = solving.copy(board = solving.board.copy(promotion = null, selection = null, targets = emptySet()))
            }
            PuzzleUiEvent.Hint -> hint()
            PuzzleUiEvent.ShowSolution -> showSolution()
            PuzzleUiEvent.Next -> {
                val state = _uiState.value
                if ((state as? PuzzleUiState.Solving)?.busy == true) return
                loadNext()
            }
            PuzzleUiEvent.AllThemes -> viewModelScope.launch { setTheme(null) }
            PuzzleUiEvent.Retry -> load()
        }
    }

    /**
     * Back from S06: the unsolved puzzle is closed first (the session decides what that costs, AC-16),
     * then [onDone] runs. A failure to store it does not keep the user on the screen.
     */
    fun leave(onDone: () -> Unit) {
        if (leaving) return
        leaving = true
        job?.cancel()
        viewModelScope.launch {
            abandonCurrent()
            onDone()
        }
    }

    // ---- loading ------------------------------------------------------------------------------

    /** Import (a no-op when the stored version matches), then the first puzzle (AC-12). */
    private fun load() {
        launchAction {
            abandonCurrent()
            _uiState.value = PuzzleUiState.Importing
            when (val imported = importPuzzles()) {
                is Result.Err -> _uiState.value = PuzzleUiState.Error(imported.error)
                is Result.Ok -> showNext()
            }
        }
    }

    private fun loadNext() {
        launchAction {
            abandonCurrent()
            showNext()
        }
    }

    private suspend fun showNext() {
        _uiState.value = PuzzleUiState.Loading
        when (val next = nextPuzzle()) {
            is Result.Err -> _uiState.value = if (next.error == AppError.NoPuzzleAvailable) {
                PuzzleUiState.Empty(themeFilter = _profile.value.themeFilter)
            } else {
                PuzzleUiState.Error(next.error)
            }
            is Result.Ok -> begin(next.value)
        }
    }

    /** AC-13: the FEN first, then after [OPPONENT_DELAY_MS] the opponent's move slides. */
    private suspend fun begin(next: NextPuzzle) {
        val created = sessions.create(next.puzzle)
        session = created
        when (val started = shielded { created.start() }) {
            is Result.Err -> _uiState.value = PuzzleUiState.Error(started.error)
            is Result.Ok -> {
                val first = started.value.state
                _uiState.value = PuzzleUiState.Solving(
                    board = PuzzleBoard(started.value.initial, first.userIsWhite),
                    feedback = null,
                    busy = true,
                    isRepeat = next.isRepeat,
                )
                delay(OPPONENT_DELAY_MS)
                _uiState.value = solving(first, next.isRepeat)
            }
        }
    }

    /** Closes the unsolved puzzle on screen, if any. The session stores nothing for a solved one. */
    private suspend fun abandonCurrent() {
        val old = session ?: return
        session = null
        shielded { old.abandon() }
    }

    // ---- taps ---------------------------------------------------------------------------------

    private fun onSquareTapped(square: Square) {
        val solving = _uiState.value as? PuzzleUiState.Solving ?: return
        if (solving.busy || solving.board.promotion != null) return
        val board = solving.board
        val legal = board.snapshot.legalMoves
        val selection = board.selection
        when {
            selection != null && square in board.targets -> {
                val choices = legal.filter { it.uci.from == selection && it.uci.to == square }
                when {
                    choices.size > 1 -> _uiState.value = solving.copy(board = board.copy(promotion = choices))
                    choices.size == 1 -> submit(choices.single().uci)
                }
            }
            square != selection && isUserPiece(board, square) -> {
                val targets = legal.filter { it.uci.from == square }.map { it.uci.to }.toSet()
                _uiState.value = solving.copy(board = board.copy(selection = square, targets = targets, mark = null))
            }
            else -> _uiState.value = solving.copy(board = board.copy(selection = null, targets = emptySet(), mark = null))
        }
    }

    private fun isUserPiece(board: PuzzleBoard, square: Square): Boolean {
        val own = if (board.userIsWhite) PieceColor.WHITE else PieceColor.BLACK
        return board.snapshot.board.getOrNull(square.index)?.color == own
    }

    // ---- moves --------------------------------------------------------------------------------

    private fun submit(move: UciMove) {
        val solving = _uiState.value as? PuzzleUiState.Solving ?: return
        val current = session ?: return
        val isRepeat = solving.isRepeat
        _uiState.value = solving.copy(
            board = solving.board.copy(selection = null, targets = emptySet(), promotion = null, mark = null),
            busy = true,
        )
        launchAction {
            when (val result = shielded { current.submit(move) }) {
                is Result.Err -> _uiState.value = PuzzleUiState.Error(result.error)
                is Result.Ok -> when (val step = result.value.also(::soundFor)) {
                    is PuzzleStep.Continue -> {
                        // The user's move with a tick, then the reply after REPLY_DELAY_MS (AC-13).
                        _uiState.value = PuzzleUiState.Solving(
                            board = PuzzleBoard(step.afterUser, step.state.userIsWhite, mark = BoardMark(move.to, MarkKind.CORRECT)),
                            feedback = null,
                            busy = true,
                            isRepeat = isRepeat,
                        )
                        delay(REPLY_DELAY_MS)
                        _uiState.value = solving(step.state, isRepeat)
                    }
                    is PuzzleStep.Wrong -> _uiState.value = solving(step.state, isRepeat).copy(
                        board = PuzzleBoard(
                            snapshot = step.state.snapshot,
                            userIsWhite = step.state.userIsWhite,
                            hintFrom = step.state.hintFrom,
                            mark = BoardMark(move.to, MarkKind.WRONG),
                        ),
                    )
                    is PuzzleStep.Finished -> _uiState.value = solved(step.state, current, isRepeat, BoardMark(move.to, MarkKind.CORRECT))
                    is PuzzleStep.SolutionShown -> _uiState.value = solved(step.state, current, isRepeat, null)
                }
            }
        }
    }

    /** AC-25: a sound for the user's answer; none when the solution was shown instead. */
    private fun soundFor(step: PuzzleStep) {
        val correct = when (step) {
            is PuzzleStep.Continue, is PuzzleStep.Finished -> true
            is PuzzleStep.Wrong -> false
            is PuzzleStep.SolutionShown -> return
        }
        viewModelScope.launch { playMoveSound.puzzleAnswer(correct) }
    }

    private fun hint() {
        val solving = _uiState.value as? PuzzleUiState.Solving ?: return
        val current = session ?: return
        if (solving.busy || solving.board.promotion != null) return
        launchAction {
            when (val result = shielded { current.hint() }) {
                is Result.Err -> _uiState.value = PuzzleUiState.Error(result.error)
                is Result.Ok -> (result.value as? PuzzleSessionState.Solving)?.let { state ->
                    _uiState.value = solving.copy(board = solving.board.copy(hintFrom = state.hintFrom, mark = null))
                }
            }
        }
    }

    /** AC-15: the rest of the line is played, one move every [SOLUTION_STEP_MS], then Solved. */
    private fun showSolution() {
        val solving = _uiState.value as? PuzzleUiState.Solving ?: return
        val current = session ?: return
        if (solving.busy || solving.board.promotion != null) return
        val isRepeat = solving.isRepeat
        _uiState.value = solving.copy(
            board = solving.board.copy(selection = null, targets = emptySet(), mark = null),
            busy = true,
        )
        launchAction {
            when (val result = shielded { current.showSolution() }) {
                is Result.Err -> _uiState.value = PuzzleUiState.Error(result.error)
                is Result.Ok -> {
                    val step = result.value
                    step.snapshots.forEach { snapshot ->
                        _uiState.value = PuzzleUiState.Solving(
                            board = PuzzleBoard(snapshot, step.state.userIsWhite),
                            feedback = null,
                            busy = true,
                            isRepeat = isRepeat,
                        )
                        delay(SOLUTION_STEP_MS)
                    }
                    _uiState.value = solved(step.state, current, isRepeat, null)
                }
            }
        }
    }

    // ---- state helpers ------------------------------------------------------------------------

    private fun solving(state: PuzzleSessionState.Solving, isRepeat: Boolean) = PuzzleUiState.Solving(
        board = PuzzleBoard(state.snapshot, state.userIsWhite, hintFrom = state.hintFrom),
        feedback = state.feedback,
        busy = false,
        isRepeat = isRepeat,
    )

    private fun solved(
        state: PuzzleSessionState.Solved,
        from: PuzzleSession,
        isRepeat: Boolean,
        mark: BoardMark?,
    ) = PuzzleUiState.Solved(
        board = PuzzleBoard(state.snapshot, state.userIsWhite, mark = mark),
        outcome = state.outcome,
        ratingDelta = state.ratingDelta,
        puzzleRating = from.puzzle.rating,
        gameUrl = from.puzzle.gameUrl,
        isRepeat = isRepeat,
    )

    /** Runs one action at a time; a new one stops the animation of the old one. */
    private fun launchAction(block: suspend () -> Unit) {
        job?.cancel()
        job = viewModelScope.launch { block() }
    }

    private suspend fun <T> shielded(block: suspend () -> T): T = withContext(NonCancellable) { block() }

    companion object {
        /** The FEN stays on screen this long before the opponent's first move slides (screens.md S06). */
        const val OPPONENT_DELAY_MS = 400L

        /** The reply to a correct move slides this long after the move (screens.md S06). */
        const val REPLY_DELAY_MS = 300L

        /** Time between the moves of "Show solution". */
        const val SOLUTION_STEP_MS = 700L
    }
}

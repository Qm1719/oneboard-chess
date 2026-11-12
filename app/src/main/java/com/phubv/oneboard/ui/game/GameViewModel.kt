package com.phubv.oneboard.ui.game

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.EngineCapabilities
import com.phubv.oneboard.domain.model.EngineLevel
import com.phubv.oneboard.domain.model.PieceColor
import com.phubv.oneboard.domain.model.Result
import com.phubv.oneboard.domain.model.Square
import com.phubv.oneboard.domain.model.StrongEval
import com.phubv.oneboard.domain.model.UciMove
import com.phubv.oneboard.domain.model.UserColor
import com.phubv.oneboard.domain.model.errorOrNull
import com.phubv.oneboard.domain.usecase.PlayMoveSoundUseCase
import com.phubv.oneboard.domain.usecase.game.ContinueAtLevelUseCase
import com.phubv.oneboard.domain.usecase.game.EngineReply
import com.phubv.oneboard.domain.usecase.game.GameState
import com.phubv.oneboard.domain.usecase.game.LoadGameStateUseCase
import com.phubv.oneboard.domain.usecase.game.PlayUserMoveUseCase
import com.phubv.oneboard.domain.usecase.game.PrepareStrongEngineUseCase
import com.phubv.oneboard.domain.usecase.game.RequestEngineMoveUseCase
import com.phubv.oneboard.domain.usecase.game.ResignUseCase
import com.phubv.oneboard.domain.usecase.game.StartGameUseCase
import com.phubv.oneboard.domain.usecase.game.UndoMoveUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * S03 game logic (AC-02…AC-08). Rules come from the engine's snapshot: the ViewModel filters
 * `legalMoves` by square and reads `status`, nothing more (architecture.md §2 rule 5).
 *
 * The engine search runs in [viewModelScope]; New game, Undo, Resign and leaving the screen
 * (scope cancelled when the ViewModel is cleared) stop it, and its result is never applied (AC-07).
 *
 * Levels 7–8 (AC-37): the NNUE networks are prepared before a game at those levels starts (the
 * current game is kept if that fails) or resumes (then "Continue at level 6" or "Try again").
 */
@HiltViewModel
class GameViewModel @Inject constructor(
    private val startGame: StartGameUseCase,
    private val loadGameState: LoadGameStateUseCase,
    private val playUserMove: PlayUserMoveUseCase,
    private val requestEngineMove: RequestEngineMoveUseCase,
    private val undoMove: UndoMoveUseCase,
    private val resign: ResignUseCase,
    private val prepareStrongEngine: PrepareStrongEngineUseCase,
    private val continueAtLevel: ContinueAtLevelUseCase,
    private val playMoveSound: PlayMoveSoundUseCase,
) : ViewModel() {

    private val _uiState = MutableStateFlow<GameUiState>(GameUiState.Loading)
    val uiState: StateFlow<GameUiState> = _uiState.asStateFlow()

    /** For the level picker on S02: levels 7–8 are disabled while UNAVAILABLE (AC-37). */
    val engineCapabilities: StateFlow<EngineCapabilities> get() = prepareStrongEngine.capabilities

    /** The resumed game held back by [GameUiState.StrongEvalFailed]. */
    private var heldBack: GameState? = null

    /** The game as last confirmed by the engine. */
    private var current: GameState? = null
    private var engineJob: Job? = null

    /** Start, resume, user move or undo in flight: board input is ignored meanwhile. */
    private var actionJob: Job? = null

    fun onEvent(event: GameUiEvent) {
        when (event) {
            is GameUiEvent.Start -> load {
                // Prepared first, so a failure leaves the current game untouched.
                prepare(event.level)?.let { Result.Err(it) } ?: startGame(event.color, event.level)
            }
            GameUiEvent.Resume -> load { resumeWithEngine() }
            GameUiEvent.ContinueAtLevel6 -> {
                val state = heldBack ?: return
                if (actionJob?.isActive == true) return
                actionJob = viewModelScope.launch {
                    val result = continueAtLevel(state, CONTINUE_LEVEL)
                    if (result is Result.Ok) heldBack = null
                    showOrError(result)
                }
            }
            GameUiEvent.RetryStrongEval -> {
                val state = heldBack ?: return
                if (actionJob?.isActive == true) return
                actionJob = viewModelScope.launch { showPrepared(state) }
            }
            is GameUiEvent.SquareTapped -> onSquareTapped(event.square)
            is GameUiEvent.PromotionChosen -> {
                val promo = _uiState.value as? GameUiState.Promotion ?: return
                val move = promo.choices.firstOrNull { it.promotion == event.piece } ?: return
                play(move.uci)
            }
            GameUiEvent.PromotionDismissed -> {
                val promo = _uiState.value as? GameUiState.Promotion ?: return
                _uiState.value = promo.playing.copy(selection = null, targets = emptySet())
            }
            GameUiEvent.Undo -> {
                val state = current ?: return
                if (!state.canUndo || actionJob?.isActive == true) return
                stopEngine()
                actionJob = viewModelScope.launch { showOrError(undoMove(state)) }
            }
            GameUiEvent.Resign -> {
                val state = current ?: return
                if (state.isFinished || actionJob?.isActive == true) return
                stopEngine()
                actionJob = viewModelScope.launch { show(resign(state)) }
            }
        }
    }

    /** [block] returns null when it already set the state. */
    private fun load(block: suspend () -> Result<GameState, AppError>?) {
        stopEngine()
        actionJob?.cancel()
        current = null
        heldBack = null
        _uiState.value = GameUiState.Loading
        actionJob = viewModelScope.launch { block()?.let(::showOrError) }
    }

    private suspend fun resumeWithEngine(): Result<GameState, AppError>? {
        val loaded = loadGameState()
        val state = (loaded as? Result.Ok)?.value ?: return loaded
        if (state.isFinished) return loaded
        showPrepared(state)
        return null
    }

    /** Shows [state] once its level's evaluation is ready, or holds it back with the reason. */
    private suspend fun showPrepared(state: GameState) {
        val error = prepare(state.game.level)
        if (error == null) {
            heldBack = null
            show(state)
        } else {
            heldBack = state
            _uiState.value = GameUiState.StrongEvalFailed(error)
        }
    }

    /**
     * Levels 7–8: copies and loads the networks, showing "Preparing engine" with the copy progress.
     * Null when ready (or not needed), else the error. Levels 1–6 return null at once.
     */
    private suspend fun prepare(level: Int): AppError? {
        if (!EngineLevel(level).needsStrongEval) return null
        val showProgress = engineCapabilities.value.strongEval != StrongEval.READY
        return coroutineScope {
            val progress = if (showProgress) {
                _uiState.value = GameUiState.PreparingEngine(engineCapabilities.value.progress)
                launch {
                    engineCapabilities.collect { caps ->
                        if (_uiState.value is GameUiState.PreparingEngine) {
                            _uiState.value = GameUiState.PreparingEngine(caps.progress)
                        }
                    }
                }
            } else {
                null
            }
            val error = prepareStrongEngine(level).errorOrNull()
            progress?.cancel()
            error
        }
    }

    private fun onSquareTapped(square: Square) {
        val playing = _uiState.value as? GameUiState.Playing ?: return
        val state = current ?: return
        if (playing.thinking || !state.isUserTurn || actionJob?.isActive == true) return
        val selection = playing.selection
        val legal = state.snapshot.legalMoves
        when {
            selection != null && square in playing.targets -> {
                val choices = legal.filter { it.uci.from == selection && it.uci.to == square }
                if (choices.size > 1) {
                    _uiState.value = GameUiState.Promotion(playing, choices)
                } else {
                    play(choices.single().uci)
                }
            }
            square != selection && isUserPiece(state, square) -> {
                val targets = legal.filter { it.uci.from == square }.map { it.uci.to }.toSet()
                _uiState.value = playing.copy(selection = square, targets = targets)
            }
            else -> _uiState.value = playing.copy(selection = null, targets = emptySet())
        }
    }

    private fun isUserPiece(state: GameState, square: Square): Boolean {
        val own = if (state.game.userColor == UserColor.WHITE) PieceColor.WHITE else PieceColor.BLACK
        return state.snapshot.board.getOrNull(square.index)?.color == own
    }

    private fun play(move: UciMove) {
        val state = current ?: return
        _uiState.value = playingOf(state)
        actionJob = viewModelScope.launch { showOrError(playUserMove(state, move)) }
    }

    private fun showOrError(result: Result<GameState, AppError>) {
        when (result) {
            is Result.Ok -> show(result.value)
            is Result.Err -> _uiState.value = GameUiState.Error(result.error)
        }
    }

    private fun show(state: GameState) {
        val before = current
        current = state
        // AC-25: one sound per half-move played (user or engine); not on load, undo or resign.
        if (before != null && before.game.id == state.game.id &&
            state.game.record.moves.size == before.game.record.moves.size + 1
        ) {
            viewModelScope.launch { playMoveSound(before.snapshot, state.snapshot) }
        }
        val result = state.game.result
        val reason = state.game.endReason
        _uiState.value = if (result != null && reason != null) {
            GameUiState.Finished(state.game, state.snapshot, result, reason)
        } else {
            playingOf(state)
        }
        if (state.isEngineTurn) startEngine(state)
    }

    private fun playingOf(state: GameState) = GameUiState.Playing(
        game = state.game,
        snapshot = state.snapshot,
        thinking = state.isEngineTurn,
        canUndo = state.canUndo,
    )

    private fun startEngine(state: GameState) {
        stopEngine()
        engineJob = viewModelScope.launch {
            when (val reply = requestEngineMove(state) { current?.game?.record?.moves?.size ?: -1 }) {
                is EngineReply.Moved -> show(reply.state)
                EngineReply.Dropped -> Unit
                is EngineReply.Failed -> _uiState.value = GameUiState.Error(reply.error)
            }
        }
    }

    private fun stopEngine() {
        requestEngineMove.invalidate()
        engineJob?.cancel()
        engineJob = null
    }

    private companion object {
        /** Strongest level that needs no NNUE (S03 "Continue at level 6"). */
        const val CONTINUE_LEVEL = 6
    }
}

package com.phubv.oneboard.ui.game

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.PieceColor
import com.phubv.oneboard.domain.model.Result
import com.phubv.oneboard.domain.model.Square
import com.phubv.oneboard.domain.model.UciMove
import com.phubv.oneboard.domain.model.UserColor
import com.phubv.oneboard.domain.usecase.game.EngineReply
import com.phubv.oneboard.domain.usecase.game.GameState
import com.phubv.oneboard.domain.usecase.game.LoadGameStateUseCase
import com.phubv.oneboard.domain.usecase.game.PlayUserMoveUseCase
import com.phubv.oneboard.domain.usecase.game.RequestEngineMoveUseCase
import com.phubv.oneboard.domain.usecase.game.ResignUseCase
import com.phubv.oneboard.domain.usecase.game.StartGameUseCase
import com.phubv.oneboard.domain.usecase.game.UndoMoveUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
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
 */
@HiltViewModel
class GameViewModel @Inject constructor(
    private val startGame: StartGameUseCase,
    private val loadGameState: LoadGameStateUseCase,
    private val playUserMove: PlayUserMoveUseCase,
    private val requestEngineMove: RequestEngineMoveUseCase,
    private val undoMove: UndoMoveUseCase,
    private val resign: ResignUseCase,
) : ViewModel() {

    private val _uiState = MutableStateFlow<GameUiState>(GameUiState.Loading)
    val uiState: StateFlow<GameUiState> = _uiState.asStateFlow()

    /** The game as last confirmed by the engine. */
    private var current: GameState? = null
    private var engineJob: Job? = null

    /** Start, resume, user move or undo in flight: board input is ignored meanwhile. */
    private var actionJob: Job? = null

    fun onEvent(event: GameUiEvent) {
        when (event) {
            is GameUiEvent.Start -> load { startGame(event.color, event.level) }
            GameUiEvent.Resume -> load { loadGameState() }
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

    private fun load(block: suspend () -> Result<GameState, AppError>) {
        stopEngine()
        actionJob?.cancel()
        current = null
        _uiState.value = GameUiState.Loading
        actionJob = viewModelScope.launch { showOrError(block()) }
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
        current = state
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
}

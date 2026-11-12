package com.phubv.oneboard.domain.puzzle

import com.phubv.oneboard.domain.model.AttemptOutcome
import com.phubv.oneboard.domain.model.PositionSnapshot
import com.phubv.oneboard.domain.model.Square
import com.phubv.oneboard.domain.model.UciMove

/** The line under the board on S06 while the puzzle is being solved. */
enum class PuzzleFeedback {
    /** The opponent has moved (or the user's last move was right): "Your turn". */
    YOUR_TURN,

    /** The last move was not the expected one: "Not the move. Try again." */
    WRONG,
}

/** What the puzzle screen shows (api.md §6 `Solving` and `Solved`). */
sealed interface PuzzleSessionState {
    /** The position on the board now. */
    val snapshot: PositionSnapshot

    /** True when the user plays White; the board is turned to this side (AC-13). */
    val userIsWhite: Boolean

    /**
     * @property step zero-based number of the user move being asked for.
     * @property totalSteps how many moves the user must play to finish the line.
     * @property hintFrom the from-square of the expected move after Hint, otherwise null (AC-15).
     */
    data class Solving(
        override val snapshot: PositionSnapshot,
        override val userIsWhite: Boolean,
        val step: Int,
        val totalSteps: Int,
        val feedback: PuzzleFeedback,
        val hintFrom: Square?,
    ) : PuzzleSessionState

    /**
     * @property outcome how it was solved; only [AttemptOutcome.SOLVED_FIRST_TRY] counts as a win.
     * @property ratingDelta the change of the user's rating caused by this attempt (negative after a
     *   mistake or help). The screen shows it only after a first-try solve (screens.md S06).
     */
    data class Solved(
        override val snapshot: PositionSnapshot,
        override val userIsWhite: Boolean,
        val outcome: AttemptOutcome,
        val ratingDelta: Int,
    ) : PuzzleSessionState
}

/** The first two positions of a puzzle: the FEN, then the board after the opponent's first move (AC-13). */
data class PuzzleStart(
    val initial: PositionSnapshot,
    val state: PuzzleSessionState.Solving,
)

/** Result of one user move. */
sealed interface PuzzleStep {
    /**
     * A correct move that is not the last. [afterUser] shows the board with the user's move (green
     * tick); [state] is the board after the automatic reply, with the user to move.
     */
    data class Continue(
        val afterUser: PositionSnapshot,
        val state: PuzzleSessionState.Solving,
    ) : PuzzleStep

    /** The puzzle is solved by this move (the last move of the line, or any checkmate). */
    data class Finished(val state: PuzzleSessionState.Solved) : PuzzleStep

    /** Not the move: [state] is the position from before the move, the user can try again (AC-14). */
    data class Wrong(val state: PuzzleSessionState.Solving) : PuzzleStep

    /**
     * Show solution: the rest of the line, [moves] with the board after each in [snapshots], then
     * [state]. The attempt cannot raise the rating (AC-15).
     */
    data class SolutionShown(
        val moves: List<UciMove>,
        val snapshots: List<PositionSnapshot>,
        val state: PuzzleSessionState.Solved,
    ) : PuzzleStep
}

package com.phubv.oneboard.domain.puzzle

import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.AttemptOutcome
import com.phubv.oneboard.domain.model.GameRecord
import com.phubv.oneboard.domain.model.GameStatus
import com.phubv.oneboard.domain.model.PositionSnapshot
import com.phubv.oneboard.domain.model.Puzzle
import com.phubv.oneboard.domain.model.PuzzleAttempt
import com.phubv.oneboard.domain.model.Result
import com.phubv.oneboard.domain.model.UciMove
import com.phubv.oneboard.domain.repo.ChessEngine
import com.phubv.oneboard.domain.repo.PuzzleRepository
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import kotlin.math.max

/**
 * One try at one puzzle (AC-13…AC-16, architecture.md §3.2 and §7.4). A state machine over UCI
 * strings: the only question put to the engine is the position after a move, and the only rule read
 * from it is "any checkmate solves the puzzle" ([PositionSnapshot.status]).
 *
 * Moves of the line at index 0, 2, 4… are the opponent's, 1, 3, 5… the user's. [start] plays the
 * first one; the user then calls [submit] for each of their moves, and [hint], [showSolution] or
 * [abandon] when needed. Calls are serialised, so a second tap during a pending call waits.
 *
 * Rating and storage (AC-16, api.md §4): the attempt is decided by its first outcome. The first
 * wrong move, Hint or Show solution is a loss, a solve with none of them is a win, leaving the
 * puzzle is a loss. The rating, the rated-attempt count and the streak change once, at that first
 * outcome, and the attempt row is written then. A later solve or [abandon] only updates the same
 * row (finish time and final outcome); the rating stays. Until the attempt is finished, its row
 * says [AttemptOutcome.ABANDONED] and has no finish time. A call that cannot be stored returns the
 * error and changes nothing, so the same call can be repeated.
 *
 * @param clock milliseconds since the epoch; injected so tests need no real time.
 */
class PuzzleSession(
    val puzzle: Puzzle,
    private val engine: ChessEngine,
    private val repository: PuzzleRepository,
    private val clock: () -> Long,
) {
    /** The attempt row and the rating step written at the first outcome. */
    private class Rated(val attemptId: Long, val before: Int, val after: Int)

    private val lock = Mutex()
    private var started: PuzzleStart? = null
    private var startedAt = 0L
    private var solving: PuzzleSessionState.Solving? = null
    private var solved: PuzzleSessionState.Solved? = null

    /** Index in [Puzzle.moves] of the user's next expected move; also the number of moves played. */
    private var ply = 1
    private var hadError = false
    private var usedHelp = false
    private var rated: Rated? = null

    /**
     * Shows the FEN, then plays the opponent's first move (AC-13). Both positions come back so the
     * screen can show the first, wait, and slide the move. A second call returns the same answer.
     * Nothing is stored yet.
     */
    suspend fun start(): Result<PuzzleStart, AppError> = lock.withLock {
        started?.let { return@withLock Result.Ok(it) }
        if (puzzle.moves.size < 2 || puzzle.moves.size % 2 != 0) {
            return@withLock Result.Err(AppError.InvalidPosition)
        }
        val initial = engine.snapshot(recordOf(0)).getOrElse { return@withLock Result.Err(it) }
        if (initial.legalMoves.none { it.uci == puzzle.moves[0] }) {
            return@withLock Result.Err(AppError.IllegalMove(0))
        }
        val afterOpponent = engine.snapshot(recordOf(1)).getOrElse { return@withLock Result.Err(it) }
        val state = PuzzleSessionState.Solving(
            snapshot = afterOpponent,
            userIsWhite = !initial.whiteToMove,
            step = 0,
            totalSteps = puzzle.moves.size / 2,
            feedback = PuzzleFeedback.YOUR_TURN,
            hintFrom = null,
        )
        val start = PuzzleStart(initial, state)
        started = start
        startedAt = clock()
        solving = state
        Result.Ok(start)
    }

    /**
     * The user plays [move] (AC-14). Correct: the expected move, or any move that checkmates.
     * A move that is not in the position's legal moves is `IllegalMove` and changes nothing.
     */
    suspend fun submit(move: UciMove): Result<PuzzleStep, AppError> = lock.withLock {
        solved?.let { return@withLock Result.Ok(PuzzleStep.Finished(it)) }
        val current = solving ?: return@withLock Result.Err(AppError.Unknown)
        if (current.snapshot.legalMoves.none { it.uci == move }) {
            return@withLock Result.Err(AppError.IllegalMove(ply))
        }
        val line = puzzle.moves.take(ply)
        val afterUser = engine.snapshot(GameRecord(puzzle.fen, line + move))
            .getOrElse { return@withLock Result.Err(it) }
        val correct = move == puzzle.moves[ply]
        val lastStep = ply == puzzle.moves.lastIndex

        when {
            afterUser.status == GameStatus.CHECKMATE || (correct && lastStep) -> {
                val outcome = solvedOutcome()
                val settled = settle(win = outcome == AttemptOutcome.SOLVED_FIRST_TRY, finished = outcome)
                    .getOrElse { return@withLock Result.Err(it) }
                rated = settled
                val state = PuzzleSessionState.Solved(
                    snapshot = afterUser,
                    userIsWhite = current.userIsWhite,
                    outcome = outcome,
                    ratingDelta = settled.after - settled.before,
                )
                solving = null
                solved = state
                Result.Ok(PuzzleStep.Finished(state))
            }

            correct -> {
                val afterReply = engine.snapshot(GameRecord(puzzle.fen, line + move + puzzle.moves[ply + 1]))
                    .getOrElse { return@withLock Result.Err(it) }
                ply += 2
                val state = current.copy(
                    snapshot = afterReply,
                    step = current.step + 1,
                    feedback = PuzzleFeedback.YOUR_TURN,
                    hintFrom = null,
                )
                solving = state
                Result.Ok(PuzzleStep.Continue(afterUser, state))
            }

            else -> {
                val settled = settle(win = false, finished = null).getOrElse { return@withLock Result.Err(it) }
                rated = settled
                hadError = true
                val state = current.copy(feedback = PuzzleFeedback.WRONG)
                solving = state
                Result.Ok(PuzzleStep.Wrong(state))
            }
        }
    }

    /**
     * Hint (AC-15): [PuzzleSessionState.Solving.hintFrom] becomes the from-square of the expected
     * move. The attempt is marked as helped, so it cannot raise the rating.
     */
    suspend fun hint(): Result<PuzzleSessionState, AppError> = lock.withLock {
        solved?.let { return@withLock Result.Ok(it) }
        val current = solving ?: return@withLock Result.Err(AppError.Unknown)
        val settled = settle(win = false, finished = null).getOrElse { return@withLock Result.Err(it) }
        rated = settled
        usedHelp = true
        val state = current.copy(hintFrom = puzzle.moves[ply].from)
        solving = state
        Result.Ok(state)
    }

    /**
     * Show solution (AC-15): the rest of the line, from the user's expected move to the end. The
     * attempt ends as [AttemptOutcome.SOLVED_WITH_HELP] and cannot raise the rating.
     */
    suspend fun showSolution(): Result<PuzzleStep.SolutionShown, AppError> = lock.withLock {
        solved?.let { return@withLock Result.Ok(PuzzleStep.SolutionShown(emptyList(), emptyList(), it)) }
        val current = solving ?: return@withLock Result.Err(AppError.Unknown)
        val remaining = puzzle.moves.drop(ply)
        val snapshots = ArrayList<PositionSnapshot>(remaining.size)
        for (i in remaining.indices) {
            snapshots += engine.snapshot(recordOf(ply + i + 1)).getOrElse { return@withLock Result.Err(it) }
        }
        val outcome = AttemptOutcome.SOLVED_WITH_HELP
        val settled = settle(win = false, finished = outcome).getOrElse { return@withLock Result.Err(it) }
        rated = settled
        usedHelp = true
        val state = PuzzleSessionState.Solved(
            snapshot = snapshots.last(),
            userIsWhite = current.userIsWhite,
            outcome = outcome,
            ratingDelta = settled.after - settled.before,
        )
        solving = null
        solved = state
        Result.Ok(PuzzleStep.SolutionShown(remaining, snapshots, state))
    }

    /**
     * The user leaves the puzzle unsolved (Next, back). A loss if nothing was decided yet; otherwise
     * only the existing row is closed as [AttemptOutcome.ABANDONED]. Does nothing before [start] or
     * after the puzzle was solved or abandoned.
     */
    suspend fun abandon(): Result<Unit, AppError> = lock.withLock {
        if (solving == null) return@withLock Result.Ok(Unit)
        val settled = settle(win = false, finished = AttemptOutcome.ABANDONED)
            .getOrElse { return@withLock Result.Err(it) }
        rated = settled
        solving = null
        Result.Ok(Unit)
    }

    private fun recordOf(moves: Int) = GameRecord(puzzle.fen, puzzle.moves.take(moves))

    private fun solvedOutcome() = when {
        usedHelp -> AttemptOutcome.SOLVED_WITH_HELP
        hadError -> AttemptOutcome.SOLVED_AFTER_ERROR
        else -> AttemptOutcome.SOLVED_FIRST_TRY
    }

    /**
     * Writes what a call decided. At the first outcome ([rated] is null) it changes the rating, the
     * rated-attempt count and the streak by [win] and inserts the attempt; afterwards it only updates
     * the row, and only when [finished] is given. The profile is read again each time, so a theme
     * chosen meanwhile is not overwritten. Returns the state to keep; the caller stores it after
     * success, so a storage error leaves the session as it was.
     */
    private suspend fun settle(win: Boolean, finished: AttemptOutcome?): Result<Rated, AppError> {
        val prior = rated
        if (prior != null && finished == null) return Result.Ok(prior)
        val profile = repository.getProfile().getOrElse { return Result.Err(it) }
        val now = clock()
        if (prior == null) {
            val after = PuzzleRating.update(profile.rating, puzzle.rating, win, profile.ratedAttempts)
            val streak = if (win) profile.streak + 1 else 0
            val attempt = PuzzleAttempt(
                puzzleId = puzzle.id,
                startedAt = startedAt,
                finishedAt = if (finished != null) now else null,
                outcome = finished ?: AttemptOutcome.ABANDONED,
                ratingBefore = profile.rating,
                ratingAfter = after,
            )
            val updated = profile.copy(
                rating = after,
                ratedAttempts = profile.ratedAttempts + 1,
                streak = streak,
                bestStreak = max(profile.bestStreak, streak),
            )
            val id = repository.recordAttempt(attempt, updated).getOrElse { return Result.Err(it) }
            return Result.Ok(Rated(id, profile.rating, after))
        }
        val attempt = PuzzleAttempt(
            puzzleId = puzzle.id,
            startedAt = startedAt,
            finishedAt = now,
            outcome = checkNotNull(finished),
            ratingBefore = prior.before,
            ratingAfter = prior.after,
            id = prior.attemptId,
        )
        repository.recordAttempt(attempt, profile).getOrElse { return Result.Err(it) }
        return Result.Ok(prior)
    }
}

private inline fun <T, E> Result<T, E>.getOrElse(onError: (E) -> Nothing): T = when (this) {
    is Result.Ok -> value
    is Result.Err -> onError(error)
}

/** Builds a [PuzzleSession] for a puzzle chosen by `NextPuzzleUseCase`. */
class PuzzleSessionFactory internal constructor(
    private val engine: ChessEngine,
    private val repository: PuzzleRepository,
    private val clock: () -> Long,
) {
    @Inject
    constructor(engine: ChessEngine, repository: PuzzleRepository) :
        this(engine, repository, { System.currentTimeMillis() })

    fun create(puzzle: Puzzle): PuzzleSession = PuzzleSession(puzzle, engine, repository, clock)
}

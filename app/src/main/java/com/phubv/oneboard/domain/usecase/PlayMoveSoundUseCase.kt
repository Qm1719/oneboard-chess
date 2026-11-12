package com.phubv.oneboard.domain.usecase

import com.phubv.oneboard.domain.model.GameStatus
import com.phubv.oneboard.domain.model.PositionSnapshot
import com.phubv.oneboard.domain.repo.SettingsRepository
import com.phubv.oneboard.domain.repo.Sfx
import com.phubv.oneboard.domain.repo.SoundEffects
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/**
 * FR-23, AC-25: the sound of a played move, or of a puzzle answer. Nothing plays while the
 * "Move sounds" setting is off. Every fact comes from the engine's snapshots (architecture.md §2 rule 5).
 */
class PlayMoveSoundUseCase @Inject constructor(
    private val effects: SoundEffects,
    private val settings: SettingsRepository,
) {
    /** One half-move from [before] to [after]; the capture flag is the engine's, from [before]'s legal moves. */
    suspend operator fun invoke(before: PositionSnapshot, after: PositionSnapshot) {
        play(choose(before, after))
    }

    /** The user's answer in a puzzle: correct (including the last move) or wrong. */
    suspend fun puzzleAnswer(correct: Boolean) {
        play(if (correct) Sfx.PUZZLE_CORRECT else Sfx.PUZZLE_WRONG)
    }

    private suspend fun play(sfx: Sfx) {
        if (settings.observe().first().moveSounds) effects.play(sfx)
    }

    companion object {
        /** api.md §3.4: not ongoing → GAME_END; else check → CHECK; else capture → CAPTURE; else MOVE. */
        fun choose(before: PositionSnapshot, after: PositionSnapshot): Sfx {
            val capture = before.legalMoves.firstOrNull { it.uci == after.lastMove }?.isCapture == true
            return when {
                after.status != GameStatus.ONGOING -> Sfx.GAME_END
                after.inCheck -> Sfx.CHECK
                capture -> Sfx.CAPTURE
                else -> Sfx.MOVE
            }
        }
    }
}

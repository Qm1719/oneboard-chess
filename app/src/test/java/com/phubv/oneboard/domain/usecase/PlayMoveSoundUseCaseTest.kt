package com.phubv.oneboard.domain.usecase

import com.phubv.oneboard.domain.model.GameStatus
import com.phubv.oneboard.domain.model.LegalMove
import com.phubv.oneboard.domain.model.UciMove
import com.phubv.oneboard.domain.repo.Settings
import com.phubv.oneboard.domain.repo.Sfx
import com.phubv.oneboard.domain.usecase.game.GameFixtures.snap
import com.phubv.oneboard.fakes.FakeSettingsRepository
import com.phubv.oneboard.fakes.FakeSoundEffects
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/** test-strategy.md §4: the sound choice table, and no call when the setting is off (AC-25). */
class PlayMoveSoundUseCaseTest {

    private val effects = FakeSoundEffects()
    private val settings = FakeSettingsRepository()
    private val useCase = PlayMoveSoundUseCase(effects, settings)

    private val quiet = UciMove("e2e4")
    private val takes = UciMove("d4e5")

    /** Before: one quiet move and one capture, as the engine flags them. */
    private val before = snap(whiteToMove = true).copy(
        legalMoves = listOf(
            LegalMove(quiet, "e4", isCapture = false, isCastle = false, promotion = null),
            LegalMove(takes, "dxe5", isCapture = true, isCastle = false, promotion = null),
        ),
    )

    private fun after(
        move: UciMove,
        inCheck: Boolean = false,
        status: GameStatus = GameStatus.ONGOING,
    ) = snap(whiteToMove = false, status = status).copy(lastMove = move, inCheck = inCheck)

    @Test
    fun choiceTable() { // AC-25, api.md §3.4
        assertEquals(Sfx.MOVE, PlayMoveSoundUseCase.choose(before, after(quiet)))
        assertEquals(Sfx.CAPTURE, PlayMoveSoundUseCase.choose(before, after(takes)))
        assertEquals(Sfx.CHECK, PlayMoveSoundUseCase.choose(before, after(quiet, inCheck = true)))
        assertEquals(Sfx.CHECK, PlayMoveSoundUseCase.choose(before, after(takes, inCheck = true)))
        assertEquals(Sfx.GAME_END, PlayMoveSoundUseCase.choose(before, after(takes, inCheck = true, status = GameStatus.CHECKMATE)))
        assertEquals(Sfx.GAME_END, PlayMoveSoundUseCase.choose(before, after(quiet, status = GameStatus.STALEMATE)))
        assertEquals(Sfx.GAME_END, PlayMoveSoundUseCase.choose(before, after(takes, status = GameStatus.DRAW_INSUFFICIENT_MATERIAL)))
    }

    @Test
    fun moveNotInTheLegalList_isAPlainMove() {
        assertEquals(Sfx.MOVE, PlayMoveSoundUseCase.choose(before, after(UciMove("a2a3"))))
        assertEquals(Sfx.MOVE, PlayMoveSoundUseCase.choose(before, snap(whiteToMove = false)))
    }

    @Test
    fun settingOn_playsTheChosenSound() = runTest { // AC-25
        useCase(before, after(takes))
        useCase.puzzleAnswer(correct = true)
        useCase.puzzleAnswer(correct = false)
        assertEquals(listOf(Sfx.CAPTURE, Sfx.PUZZLE_CORRECT, Sfx.PUZZLE_WRONG), effects.played)
    }

    @Test
    fun settingOff_makesNoCall() = runTest { // AC-25
        settings.current.value = Settings(moveSounds = false)
        useCase(before, after(quiet))
        useCase(before, after(quiet, status = GameStatus.CHECKMATE))
        useCase.puzzleAnswer(correct = true)
        assertEquals(emptyList<Sfx>(), effects.played)

        settings.current.value = Settings(moveSounds = true)
        useCase(before, after(quiet))
        assertEquals(listOf(Sfx.MOVE), effects.played)
    }
}

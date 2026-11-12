package com.phubv.oneboard.domain.usecase.settings

import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.Result
import com.phubv.oneboard.fakes.FakeChessEngine
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

// AC-33: perft(start, 3) = 8,902 and perft(Kiwipete, 2) = 2,039, with the time in ms.
class RunEngineSelfTestUseCaseTest {
    private val engine = FakeChessEngine()
    private var now = 1_000L
    private val useCase = RunEngineSelfTestUseCase(engine) { now.also { now += 19 } }

    private fun scriptCorrect() {
        engine.givenPerft(RunEngineSelfTestUseCase.START_FEN, 3, Result.Ok(8_902))
        engine.givenPerft(RunEngineSelfTestUseCase.KIWIPETE_FEN, 2, Result.Ok(2_039))
    }

    @Test
    fun correctCountsPassWithTheElapsedTime() = runTest {
        scriptCorrect()
        assertEquals(SelfTestResult.Passed(19), useCase())
    }

    @Test
    fun aWrongStartCountFailsAndNamesTheCase() = runTest {
        engine.givenPerft(RunEngineSelfTestUseCase.START_FEN, 3, Result.Ok(8_901))
        engine.givenPerft(RunEngineSelfTestUseCase.KIWIPETE_FEN, 2, Result.Ok(2_039))
        assertEquals(SelfTestResult.Failed("perft(start, 3): expected 8902, got 8901"), useCase())
    }

    @Test
    fun aWrongKiwipeteCountFails() = runTest {
        engine.givenPerft(RunEngineSelfTestUseCase.START_FEN, 3, Result.Ok(8_902))
        engine.givenPerft(RunEngineSelfTestUseCase.KIWIPETE_FEN, 2, Result.Ok(2_040))
        assertEquals(SelfTestResult.Failed("perft(Kiwipete, 2): expected 2039, got 2040"), useCase())
    }

    @Test
    fun anEngineErrorFailsWithItsClass() = runTest {
        engine.givenPerft(RunEngineSelfTestUseCase.START_FEN, 3, Result.Err(AppError.EngineUnavailable))
        assertEquals(SelfTestResult.Failed("EngineUnavailable"), useCase())

        engine.givenPerft(RunEngineSelfTestUseCase.START_FEN, 3, Result.Err(AppError.EngineFailure("timeout")))
        assertEquals(SelfTestResult.Failed("EngineFailure(timeout)"), useCase())
    }

    @Test
    fun theKnownPositionsAreTheOnesOfTheSpec() {
        assertEquals("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1", RunEngineSelfTestUseCase.START_FEN)
        assertEquals("r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq - 0 1", RunEngineSelfTestUseCase.KIWIPETE_FEN)
    }
}

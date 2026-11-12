package com.phubv.oneboard.domain.usecase.game

import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.EngineCapabilities
import com.phubv.oneboard.domain.model.Result
import com.phubv.oneboard.domain.model.StrongEval
import com.phubv.oneboard.fakes.FakeChessEngine
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/** AC-37: capability flow and level gating. */
@OptIn(ExperimentalCoroutinesApi::class)
class PrepareStrongEngineUseCaseTest {

    @Test
    fun levels1to6_doNotTouchTheNetworks() = runTest {
        val engine = FakeChessEngine()
        val prepare = PrepareStrongEngineUseCase(engine)
        for (level in 1..6) assertEquals(Result.Ok(Unit), prepare(level))
        assertEquals(0, engine.prepareCalls)
        assertEquals(StrongEval.NOT_PREPARED, prepare.capabilities.value.strongEval)
    }

    @Test
    fun level7_flowsNotPreparedPreparingReady() = runTest {
        val engine = FakeChessEngine().apply { prepareDelayMs = 100 }
        val prepare = PrepareStrongEngineUseCase(engine)
        val seen = mutableListOf<StrongEval>()
        val collector = launch { prepare.capabilities.collect { seen += it.strongEval } }
        runCurrent()

        assertEquals(Result.Ok(Unit), prepare(7))
        advanceUntilIdle()
        collector.cancel()
        assertEquals(listOf(StrongEval.NOT_PREPARED, StrongEval.PREPARING, StrongEval.READY), seen)

        assertEquals(Result.Ok(Unit), prepare(8)) // already READY
    }

    @Test
    fun level8_failure_isUnavailableWithReason_andLevels1to6StillWork() = runTest {
        val engine = FakeChessEngine().apply { prepareStrongEvalResult = Result.Err(AppError.NotEnoughStorage) }
        val prepare = PrepareStrongEngineUseCase(engine)

        assertEquals(Result.Err(AppError.NotEnoughStorage), prepare(8))
        assertEquals(EngineCapabilities(StrongEval.UNAVAILABLE, failure = AppError.NotEnoughStorage), prepare.capabilities.value)
        assertEquals(Result.Err(AppError.NotEnoughStorage), prepare(7))
        assertEquals(Result.Ok(Unit), prepare(6))
    }
}

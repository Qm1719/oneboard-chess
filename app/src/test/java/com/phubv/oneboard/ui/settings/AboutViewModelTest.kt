package com.phubv.oneboard.ui.settings

import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.EngineCapabilities
import com.phubv.oneboard.domain.model.Result
import com.phubv.oneboard.domain.model.StrongEval
import com.phubv.oneboard.domain.usecase.settings.ObserveEngineInfoUseCase
import com.phubv.oneboard.domain.usecase.settings.RunEngineSelfTestUseCase
import com.phubv.oneboard.fakes.FakeChessEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

// AC-33 (self-test states), AC-29 (engine library missing), AC-38 (NNUE status)
@OptIn(ExperimentalCoroutinesApi::class)
class AboutViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val engine = FakeChessEngine()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private fun vm() = AboutViewModel(ObserveEngineInfoUseCase(engine), RunEngineSelfTestUseCase(engine))

    private fun scriptPass() {
        engine.givenPerft(RunEngineSelfTestUseCase.START_FEN, 3, Result.Ok(8_902))
        engine.givenPerft(RunEngineSelfTestUseCase.KIWIPETE_FEN, 2, Result.Ok(2_039))
    }

    @Test
    fun showsTheEngineVersionOnceItIsKnown() = runTest(dispatcher) {
        val vm = vm()
        assertEquals(EngineVersion.Loading, vm.state.value.engine)
        advanceUntilIdle()
        assertEquals(EngineVersion.Known("fake-engine 1.0"), vm.state.value.engine)
    }

    @Test
    fun aMissingNativeLibraryShowsUnavailable() = runTest(dispatcher) {
        engine.versionResult = Result.Err(AppError.EngineUnavailable)
        val vm = vm()
        advanceUntilIdle()
        assertEquals(EngineVersion.Unavailable, vm.state.value.engine)
    }

    @Test
    fun nnueStatusFollowsTheCapabilities() = runTest(dispatcher) {
        val vm = vm()
        advanceUntilIdle()
        assertEquals(StrongEval.NOT_PREPARED, vm.state.value.strongEval)
        engine.setCapabilities(EngineCapabilities(StrongEval.READY))
        advanceUntilIdle()
        assertEquals(StrongEval.READY, vm.state.value.strongEval)
    }

    @Test
    fun selfTestGoesIdleRunningPassed() = runTest(dispatcher) {
        scriptPass()
        val vm = vm()
        advanceUntilIdle()
        assertEquals(SelfTestState.Idle, vm.state.value.selfTest)
        vm.runSelfTest()
        assertEquals(SelfTestState.Running, vm.state.value.selfTest)
        advanceUntilIdle()
        assert(vm.state.value.selfTest is SelfTestState.Passed)
    }

    @Test
    fun selfTestFailureShowsTheReason() = runTest(dispatcher) {
        engine.givenPerft(RunEngineSelfTestUseCase.START_FEN, 3, Result.Err(AppError.EngineUnavailable))
        val vm = vm()
        vm.runSelfTest()
        advanceUntilIdle()
        assertEquals(SelfTestState.Failed("EngineUnavailable"), vm.state.value.selfTest)
    }

    @Test
    fun aSecondTapWhileRunningDoesNotStartAnotherRun() = runTest(dispatcher) {
        scriptPass()
        val vm = vm()
        vm.runSelfTest()
        vm.runSelfTest()
        advanceUntilIdle()
        assert(vm.state.value.selfTest is SelfTestState.Passed)
    }
}

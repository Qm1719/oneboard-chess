package com.phubv.oneboard.ui.settings

import com.phubv.oneboard.domain.repo.Settings
import com.phubv.oneboard.domain.usecase.settings.ObserveSettingsUseCase
import com.phubv.oneboard.domain.usecase.settings.UpdateSettingUseCase
import com.phubv.oneboard.fakes.FakeSettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

// AC-11: a change applies at once.
@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val repo = FakeSettingsRepository()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    @Test
    fun everyChangeShowsInTheStateAndInTheRepository() = runTest(dispatcher) {
        val vm = SettingsViewModel(ObserveSettingsUseCase(repo), UpdateSettingUseCase(repo))
        backgroundScope.launch { vm.settings.collect { } }
        advanceUntilIdle()
        assertEquals(Settings(), vm.settings.value)

        vm.setMoveSounds(false)
        vm.setShowLegalMoves(false)
        vm.setDefaultLevel(6)
        advanceUntilIdle()
        assertEquals(Settings(moveSounds = false, showLegalMoves = false, defaultLevel = 6), vm.settings.value)
        assertEquals(vm.settings.value, repo.current.value)
    }

    @Test
    fun anInvalidLevelChangesNothing() = runTest(dispatcher) {
        val vm = SettingsViewModel(ObserveSettingsUseCase(repo), UpdateSettingUseCase(repo))
        backgroundScope.launch { vm.settings.collect { } }
        vm.setDefaultLevel(12)
        advanceUntilIdle()
        assertEquals(3, vm.settings.value.defaultLevel)
    }
}

package com.phubv.oneboard.ui.music

import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.TrackOrigin
import com.phubv.oneboard.domain.usecase.music.ObservePlaybackStateUseCase
import com.phubv.oneboard.domain.usecase.music.ObserveLibraryUseCase
import com.phubv.oneboard.domain.usecase.music.PlayTrackUseCase
import com.phubv.oneboard.domain.usecase.music.RefreshLibraryUseCase
import com.phubv.oneboard.fakes.FakeLibraryRepository
import com.phubv.oneboard.fakes.FakePlaybackController
import com.phubv.oneboard.fakes.testTrack
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

// AC-20 (included tracks independent of the permission), AC-21 (permission flow, scan states), AC-22 (queue = visible list)
@OptIn(ExperimentalCoroutinesApi::class)
class MusicViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val bundled = listOf(testTrack(-1, "Included A", origin = TrackOrigin.BUNDLED), testTrack(-2, "Included B", origin = TrackOrigin.BUNDLED))
    private val device = listOf(testTrack(1, "One"), testTrack(2, "Two"), testTrack(3, "Three"))
    private val library = FakeLibraryRepository(bundled = bundled, cached = emptyList())
    private val player = FakePlaybackController()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.vm(): MusicViewModel {
        val vm = MusicViewModel(
            ObserveLibraryUseCase(library),
            RefreshLibraryUseCase(library),
            PlayTrackUseCase(player),
            ObservePlaybackStateUseCase(player),
        )
        backgroundScope.launch { vm.uiState.collect { } }
        return vm
    }

    private fun MusicViewModel.permission(p: AudioPermission) = onEvent(MusicEvent.PermissionChanged(p))

    @Test
    fun firstLaunchAsksNothingAndStillListsTheIncludedTracks() = runTest(dispatcher) {
        val vm = vm()
        advanceUntilIdle()
        assertEquals(DeviceState.NotAsked, vm.uiState.value.device)
        assertEquals(bundled, vm.uiState.value.included)
        assertEquals(0, library.refreshCalls)
    }

    @Test
    fun deniedAndPermanentlyDeniedAreTold_andIncludedTracksStay() = runTest(dispatcher) {
        val vm = vm()
        vm.permission(AudioPermission.Denied)
        advanceUntilIdle()
        assertEquals(DeviceState.PermissionDenied(permanent = false), vm.uiState.value.device)
        vm.permission(AudioPermission.PermanentlyDenied)
        advanceUntilIdle()
        assertEquals(DeviceState.PermissionDenied(permanent = true), vm.uiState.value.device)
        assertEquals(bundled, vm.uiState.value.included)
        assertEquals(0, library.refreshCalls)
    }

    @Test
    fun grantedWithNothingCachedLoadsThenShowsTheList() = runTest(dispatcher) {
        library.scanResult = device
        library.gate = CompletableDeferred()
        val vm = vm()
        vm.permission(AudioPermission.Granted)
        advanceUntilIdle()
        assertEquals(DeviceState.Loading, vm.uiState.value.device)

        library.gate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(DeviceState.Content(device), vm.uiState.value.device)
    }

    @Test
    fun aCachedListShowsAtOnceWhileTheScanRuns() = runTest(dispatcher) {
        library.cache.value = device
        library.scanResult = device
        library.gate = CompletableDeferred()
        val vm = vm()
        vm.permission(AudioPermission.Granted)
        advanceUntilIdle()
        assertEquals(DeviceState.Content(device, refreshing = true), vm.uiState.value.device)

        library.gate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(DeviceState.Content(device, refreshing = false), vm.uiState.value.device)
    }

    @Test
    fun noFilesIsTheEmptyState() = runTest(dispatcher) {
        library.scanResult = emptyList()
        val vm = vm()
        vm.permission(AudioPermission.Granted)
        advanceUntilIdle()
        assertEquals(DeviceState.Empty, vm.uiState.value.device)
    }

    @Test
    fun aScanErrorWithNothingCachedIsAnErrorWithRetryThatWorks() = runTest(dispatcher) {
        library.failWith = AppError.ScanFailed
        library.scanResult = device
        val vm = vm()
        vm.permission(AudioPermission.Granted)
        advanceUntilIdle()
        assertEquals(DeviceState.Error(AppError.ScanFailed), vm.uiState.value.device)

        library.failWith = null
        vm.onEvent(MusicEvent.Refresh)
        advanceUntilIdle()
        assertEquals(DeviceState.Content(device), vm.uiState.value.device)
    }

    @Test
    fun aScanErrorWithACachedListKeepsTheListAndFlagsTheFailure() = runTest(dispatcher) {
        library.cache.value = device
        library.failWith = AppError.ScanFailed
        val vm = vm()
        vm.permission(AudioPermission.Granted)
        advanceUntilIdle()
        assertEquals(DeviceState.Content(device, refreshing = false, scanFailed = true), vm.uiState.value.device)
    }

    @Test
    fun grantedTwiceScansOnlyOnce_andRefreshNeedsThePermission() = runTest(dispatcher) {
        library.scanResult = device
        val vm = vm()
        vm.onEvent(MusicEvent.Refresh)
        advanceUntilIdle()
        assertEquals(0, library.refreshCalls)

        vm.permission(AudioPermission.Granted)
        vm.permission(AudioPermission.Granted)
        advanceUntilIdle()
        assertEquals(1, library.refreshCalls)
    }

    @Test
    fun tappingADeviceTrackQueuesTheVisibleListInOrder() = runTest(dispatcher) {
        library.scanResult = device
        val vm = vm()
        vm.permission(AudioPermission.Granted)
        advanceUntilIdle()
        vm.onEvent(MusicEvent.PlayDevice(1))
        assertEquals(listOf("play(3, 1)"), player.calls)
        assertEquals(device, player.lastQueue)
    }

    @Test
    fun tappingAnIncludedTrackQueuesTheIncludedList() = runTest(dispatcher) {
        val vm = vm()
        vm.onEvent(MusicEvent.PlayIncluded(0))
        assertEquals(listOf("play(2, 0)"), player.calls)
        assertEquals(bundled, player.lastQueue)
    }

    @Test
    fun tappingADeviceRowBeforeTheListExistsDoesNothing() = runTest(dispatcher) {
        val vm = vm()
        vm.onEvent(MusicEvent.PlayDevice(0))
        assertTrue(player.calls.isEmpty())
    }
}

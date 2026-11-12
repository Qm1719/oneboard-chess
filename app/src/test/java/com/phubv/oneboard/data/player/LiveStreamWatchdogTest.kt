package com.phubv.oneboard.data.player

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

// AC-39, NFR-N1: a station that does not start within 10 s, or stalls for 10 s, is reported once
@OptIn(ExperimentalCoroutinesApi::class)
class LiveStreamWatchdogTest {

    private fun TestScope.watchdog(onTimeout: () -> Unit) = LiveStreamWatchdog(this, 10_000, onTimeout)

    @Test
    fun waitingForTenSeconds_firesOnce() = runTest {
        var fired = 0
        val dog = watchdog { fired++ }

        dog.update(waiting = true, itemKey = "s1")
        advanceTimeBy(9_999)
        runCurrent()
        assertEquals(0, fired)

        advanceTimeBy(1)
        runCurrent()
        assertEquals(1, fired)

        dog.update(waiting = true, itemKey = "s1") // the player keeps reporting the same state
        advanceTimeBy(5_000)
        runCurrent()
        assertEquals("not again before another full 10 s", 1, fired)
    }

    @Test
    fun repeatedUpdates_doNotRestartTheCount() = runTest {
        var fired = 0
        val dog = watchdog { fired++ }

        dog.update(true, "s1")
        advanceTimeBy(6_000)
        dog.update(true, "s1")
        advanceTimeBy(4_001)
        runCurrent()

        assertEquals(1, fired)
    }

    @Test
    fun dataArriving_stopsTheCount_andAStallStartsANewOne() = runTest {
        var fired = 0
        val dog = watchdog { fired++ }

        dog.update(true, "s1")
        advanceTimeBy(8_000)
        dog.update(false, "s1") // playing
        advanceTimeBy(20_000)
        runCurrent()
        assertEquals(0, fired)

        dog.update(true, "s1") // a stall begins
        advanceTimeBy(10_001)
        runCurrent()
        assertEquals(1, fired)
    }

    @Test
    fun anotherStation_startsANewCount() = runTest {
        var fired = 0
        val dog = watchdog { fired++ }

        dog.update(true, "s1")
        advanceTimeBy(8_000)
        dog.update(true, "s2") // the user went to the next station
        advanceTimeBy(8_000)
        runCurrent()
        assertEquals(0, fired)

        advanceTimeBy(2_001)
        runCurrent()
        assertEquals(1, fired)
    }

    @Test
    fun cancel_stopsTheCount() = runTest {
        var fired = 0
        val dog = watchdog { fired++ }

        dog.update(true, "s1")
        dog.cancel()
        advanceTimeBy(30_000)
        runCurrent()

        assertEquals(0, fired)
    }
}

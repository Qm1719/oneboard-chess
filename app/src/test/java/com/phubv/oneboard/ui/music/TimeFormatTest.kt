package com.phubv.oneboard.ui.music

import org.junit.Assert.assertEquals
import org.junit.Test

class TimeFormatTest {
    @Test
    fun minutesAndSeconds() {
        assertEquals("0:00", formatDuration(0))
        assertEquals("0:09", formatDuration(9_999))
        assertEquals("4:12", formatDuration(252_000))
        assertEquals("59:59", formatDuration(3_599_000))
    }

    @Test
    fun hoursFromOneHour() = assertEquals("1:00:05", formatDuration(3_605_000))

    @Test
    fun negativeIsZero() = assertEquals("0:00", formatDuration(-5))
}

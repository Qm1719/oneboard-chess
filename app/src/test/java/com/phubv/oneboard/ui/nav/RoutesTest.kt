package com.phubv.oneboard.ui.nav

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

// AC-01: every first-level screen has its own route, so Back returns to Home.
class RoutesTest {
    @Test
    fun gameRouteCarriesTheResumeFlag() {
        assertEquals("game?resume=true", Routes.game(resume = true))
        assertEquals("game?resume=false", Routes.game(resume = false))
    }

    @Test
    fun routePatternMatchesTheBuilder() {
        assertTrue(Routes.GAME.startsWith("game?resume="))
        assertEquals("game?resume={resume}", Routes.GAME)
    }

    @Test
    fun destinationsAreUnique() {
        val all = listOf(
            Routes.HOME, Routes.NEW_GAME, Routes.GAME, Routes.PUZZLE, Routes.THEMES,
            Routes.MUSIC, Routes.ONLINE, Routes.NOW_PLAYING, Routes.SETTINGS, Routes.ABOUT,
        )
        assertEquals(all.size, all.toSet().size)
    }
}

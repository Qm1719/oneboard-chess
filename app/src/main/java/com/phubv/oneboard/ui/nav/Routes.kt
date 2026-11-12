package com.phubv.oneboard.ui.nav

/**
 * Destinations of the navigation map (screens.md). S04 (promotion picker), S05 (result dialog) and
 * S10 (mini player) are not destinations: they are drawn over S03, S06, S07 and S08.
 * S02 is a modal sheet in the final design; until T12 it is a plain destination.
 */
object Routes {
    const val HOME = "home" // S01
    const val NEW_GAME = "new_game" // S02
    const val RESUME_ARG = "resume"
    const val GAME = "game?$RESUME_ARG={$RESUME_ARG}" // S03
    const val PUZZLE = "puzzle" // S06
    const val THEMES = "themes" // S07
    const val MUSIC = "music" // S08
    const val ONLINE = "music/online" // S11
    const val NOW_PLAYING = "now_playing" // S09
    const val SETTINGS = "settings" // S12
    const val ABOUT = "about" // S13

    /** S03 route. `resume = true` opens the unfinished game instead of starting one. */
    fun game(resume: Boolean): String = "game?$RESUME_ARG=$resume"
}

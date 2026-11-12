package com.phubv.oneboard.ui.puzzle

import com.phubv.oneboard.domain.usecase.puzzle.PuzzleThemes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

// AC-18 and AC-28: every theme has a display name and S06/S07 keep their text in strings.xml.
class PuzzleStringsTest {

    private val names: Set<String> by lazy {
        val xml = File("src/main/res/values/strings.xml").readText()
        Regex("""<string name="([A-Za-z0-9_]+)"""").findAll(xml).map { it.groupValues[1] }.toSet()
    }

    @Test
    fun fifteenThemes_eachWithAName() {
        assertEquals(15, PuzzleThemes.keys.size)
        assertEquals(15, PuzzleThemes.keys.toSet().size)
        val missing = PuzzleThemes.keys.filter { "theme_$it" !in names }
        assertTrue("no display name for $missing", missing.isEmpty())
    }

    @Test
    fun screenKeysOfS06AndS07_exist() {
        val required = listOf(
            "puzzle_title", "puzzle_themes_action", "puzzle_your_rating", "puzzle_white_to_move", "puzzle_black_to_move",
            "puzzle_your_turn", "puzzle_wrong", "puzzle_solved", "puzzle_solved_delta", "puzzle_hint", "puzzle_solution",
            "puzzle_next", "puzzle_source_game", "puzzle_importing", "puzzle_empty_theme", "puzzle_all_themes",
            "puzzle_repeat_note", "error_puzzle_import", "common_retry",
            "themes_title", "stats_rating", "stats_solved", "stats_attempts", "stats_accuracy", "stats_streak",
            "stats_best_streak", "stats_empty", "theme_all",
        )
        val missing = required.filter { it !in names }
        assertTrue("missing from strings.xml: $missing", missing.isEmpty())
    }
}

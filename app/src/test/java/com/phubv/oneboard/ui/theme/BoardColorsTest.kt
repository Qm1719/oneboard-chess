package com.phubv.oneboard.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

// AC-31 / NFR-A1: pieces keep at least 3:1 against both square colours, labels at least 4.5:1,
// highlight marks at least 3:1 against the tinted square.
class BoardColorsTest {
    private val themes = listOf(
        "light" to BoardColors.from(LightColors, darkTheme = false),
        "dark" to BoardColors.from(DarkColors, darkTheme = true),
    )

    // A piece is told from its square by its fill or by its outline, whichever contrasts more.
    @Test
    fun everyPieceReachesThreeToOneAgainstBothSquaresInBothThemes() {
        for ((name, c) in themes) {
            for (square in listOf(c.light, c.dark)) {
                val white = maxOf(contrastRatio(c.whitePieceFill, square), contrastRatio(c.whitePieceOutline, square))
                val black = maxOf(contrastRatio(c.blackPieceFill, square), contrastRatio(c.blackPieceOutline, square))
                assertTrue("$name white piece on $square: $white", white >= 3f)
                assertTrue("$name black piece on $square: $black", black >= 3f)
            }
        }
    }

    @Test
    fun fillAndOutlineOfOnePieceContrastWithEachOther() {
        for ((name, c) in themes) {
            assertTrue("$name white", contrastRatio(c.whitePieceFill, c.whitePieceOutline) >= 7f)
            assertTrue("$name black", contrastRatio(c.blackPieceFill, c.blackPieceOutline) >= 7f)
        }
    }

    @Test
    fun coordinateLabelsContrastWithTheirSquare() {
        for ((name, c) in themes) {
            for (square in listOf(c.light, c.dark)) {
                assertTrue("$name label on $square", contrastRatio(c.labelInk(square), square) >= 4.5f)
            }
        }
    }

    // Lecture K-53: UI graphics need 3:1. Target dots and rings, the last-move outline and the check
    // corners are drawn in markInk over the square with every combination of tints under it.
    @Test
    fun marksReachThreeToOneOnEveryTintedSquareInBothThemes() {
        val flags = listOf(false, true)
        for ((name, c) in themes) {
            for (square in listOf(c.light, c.dark)) {
                for (last in flags) for (selected in flags) for (hint in flags) {
                    val under = c.tinted(square, last, selected, hint)
                    val mark = c.markInk(under).compositeOver(under)
                    val ratio = contrastRatio(mark, under)
                    assertTrue("$name mark on $square last=$last sel=$selected hint=$hint: $ratio", ratio >= 3f)
                }
            }
        }
    }

    @Test
    fun tintedWithNoFlagsIsTheSquareItself() {
        for ((_, c) in themes) {
            assertEquals(c.dark, c.tinted(c.dark, isLastMove = false, isSelected = false, isHint = false))
        }
    }

    @Test
    fun contrastOfBlackAndWhiteIsTwentyOne() {
        assertEquals(21f, contrastRatio(Color.Black, Color.White), 0.01f)
    }

    @Test
    fun squareColoursMatchScreensMd() {
        val (_, light) = themes[0]
        val (_, dark) = themes[1]
        assertEquals(BoardLightLight, light.light)
        assertEquals(BoardDarkLight, light.dark)
        assertEquals(BoardLightDark, dark.light)
        assertEquals(BoardDarkDark, dark.dark)
    }
}

package com.phubv.oneboard.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

// AC-31 / NFR-A1: pieces keep at least 3:1 against both square colours, labels at least 4.5:1.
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

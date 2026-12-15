package com.phubv.oneboard.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance

/**
 * Board tokens of screens.md. Square colours are fixed per theme; the overlays are derived from the
 * Material colour scheme with the stated alpha and are drawn over the square.
 * The piece fill and outline colours are for the glyphs of each side; every outline keeps at least
 * 3:1 against both square colours (screens.md "Design tokens", NFR-A1; checked in BoardColorsTest).
 */
data class BoardColors(
    val light: Color,
    val dark: Color,
    val lastMove: Color,
    val selected: Color,
    val check: Color,
    val hint: Color,
    val whitePieceFill: Color,
    val whitePieceOutline: Color,
    val blackPieceFill: Color,
    val blackPieceOutline: Color,
) {
    /** Coordinate label colour: whichever piece ink contrasts more with [square] (at least 4.5:1, NFR-A1). */
    fun labelInk(square: Color): Color =
        if (contrastRatio(PieceDarkOutline, square) >= contrastRatio(PieceLightOutline, square)) {
            PieceDarkOutline
        } else {
            PieceLightOutline
        }

    /**
     * Ink for the shape marks drawn on a square (move-target dots and rings, the last-move outline,
     * the check corners). [background] is the square with its tints already applied, so the mark
     * reaches at least 3:1 against what is really under it (WCAG UI graphics; BoardColorsTest).
     */
    fun markInk(background: Color): Color = labelInk(background).copy(alpha = MARK_ALPHA)

    /** The square under the marks: [base] with the last-move, selected and hint tints laid over it. */
    fun tinted(base: Color, isLastMove: Boolean, isSelected: Boolean, isHint: Boolean): Color {
        var c = base
        if (isLastMove) c = lastMove.compositeOver(c)
        if (isSelected) c = selected.compositeOver(c)
        if (isHint) c = hint.compositeOver(c)
        return c
    }

    companion object {
        private const val MARK_ALPHA = 0.8f

        fun from(scheme: ColorScheme, darkTheme: Boolean): BoardColors = BoardColors(
            light = if (darkTheme) BoardLightDark else BoardLightLight,
            dark = if (darkTheme) BoardDarkDark else BoardDarkLight,
            lastMove = scheme.primary.copy(alpha = 0.35f),
            selected = scheme.primary.copy(alpha = 0.55f),
            check = scheme.error.copy(alpha = 0.60f),
            hint = scheme.tertiaryContainer.copy(alpha = 0.70f),
            whitePieceFill = PieceWhiteFill,
            whitePieceOutline = PieceDarkOutline,
            blackPieceFill = PieceBlackFill,
            blackPieceOutline = PieceLightOutline,
        )
    }
}

internal val BoardLightLight = Color(0xFFE8EDF9)
internal val BoardDarkLight = Color(0xFF7B93C4)
internal val BoardLightDark = Color(0xFFAAB4CC)
internal val BoardDarkDark = Color(0xFF4A5F8A)

internal val PieceWhiteFill = Color(0xFFFFFFFF)
internal val PieceDarkOutline = Color(0xFF14161A)
internal val PieceBlackFill = Color(0xFF14161A)
internal val PieceLightOutline = Color(0xFFF2F2F2)

val LocalBoardColors = staticCompositionLocalOf<BoardColors> {
    error("OneBoardTheme not applied: no BoardColors provided")
}

/** WCAG 2.x contrast ratio of two opaque colours, 1..21. */
fun contrastRatio(a: Color, b: Color): Float {
    val la = a.luminance()
    val lb = b.luminance()
    return (maxOf(la, lb) + 0.05f) / (minOf(la, lb) + 0.05f)
}

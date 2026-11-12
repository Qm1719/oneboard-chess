package com.phubv.oneboard.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember

/** Roboto (system default) with the Material 3 type scale, which matches the sizes in screens.md. */
private val OneBoardTypography = Typography()

/** Dynamic colour is off on purpose: the app looks the same on every device. */
@Composable
fun OneBoardTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val scheme = if (darkTheme) DarkColors else LightColors
    val boardColors = remember(darkTheme) { BoardColors.from(scheme, darkTheme) }
    CompositionLocalProvider(LocalBoardColors provides boardColors) {
        MaterialTheme(
            colorScheme = scheme,
            typography = OneBoardTypography,
            content = content,
        )
    }
}

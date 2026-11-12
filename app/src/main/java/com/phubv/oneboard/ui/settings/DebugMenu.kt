package com.phubv.oneboard.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.phubv.oneboard.BuildConfig
import java.util.ServiceLoader

/**
 * Hook for the debug-only tools (test-strategy.md §5). The implementation lives in `app/src/debug`
 * and is registered in `META-INF/services`, so a release build contains no debug code and finds no
 * implementation: [DebugMenus.instance] is then null and both places draw nothing.
 */
interface DebugMenu {
    /** Section at the bottom of Settings: test positions, invalid position. [onOpenGame] opens the unfinished game. */
    @Composable
    fun Section(onOpenGame: () -> Unit)

    /** Small overlay on the game screen (last search time), drawn only while it is switched on. */
    @Composable
    fun Overlay(modifier: Modifier)
}

object DebugMenus {
    val instance: DebugMenu? by lazy {
        if (!BuildConfig.DEBUG) {
            null
        } else {
            try {
                ServiceLoader.load(DebugMenu::class.java).firstOrNull()
            } catch (e: java.util.ServiceConfigurationError) {
                null
            }
        }
    }
}

package com.phubv.oneboard.ui.nav

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.phubv.oneboard.R
import com.phubv.oneboard.ui.common.PlaceholderScreen
import com.phubv.oneboard.ui.common.MiniPlayerHost
import com.phubv.oneboard.ui.game.GameRoute
import com.phubv.oneboard.ui.home.HomeRoute
import com.phubv.oneboard.ui.music.MusicRoute
import com.phubv.oneboard.ui.music.NowPlayingRoute
import com.phubv.oneboard.ui.settings.AboutRoute
import com.phubv.oneboard.ui.settings.SettingsRoute

/**
 * Nav graph for S01–S13. Only Home is real; every other route shows a [PlaceholderScreen] that the
 * task owning that screen replaces. System Back pops to the previous destination, which is Home
 * for every first-level screen (AC-01).
 *
 * @param homeFooter extra content under the Home tiles (nothing uses it since the T05 button went in T21).
 */
@Composable
fun OneBoardNavHost(
    modifier: Modifier = Modifier,
    navController: NavHostController = rememberNavController(),
    homeFooter: @Composable ColumnScope.() -> Unit = {},
) {
    val back: () -> Unit = { navController.popBackStack() }
    // S10: the mini player sits under S01, S03, S06, S07 and S08 while a track is loaded (AC-24).
    val withMiniPlayer: @Composable (@Composable () -> Unit) -> Unit = { content ->
        MiniPlayerHost(onOpenNowPlaying = { navController.navigate(Routes.NOW_PLAYING) }, content = content)
    }
    NavHost(navController = navController, startDestination = Routes.HOME, modifier = modifier) {
        composable(Routes.HOME) {
            withMiniPlayer {
                HomeRoute(
                    onPlay = { navController.navigate(Routes.game(resume = false)) },
                    onPuzzles = { navController.navigate(Routes.PUZZLE) },
                    onMusic = { navController.navigate(Routes.MUSIC) },
                    onSettings = { navController.navigate(Routes.SETTINGS) },
                    onResume = { navController.navigate(Routes.game(resume = true)) },
                    footer = homeFooter,
                )
            }
        }
        composable(
            route = Routes.GAME,
            arguments = listOf(navArgument(Routes.RESUME_ARG) { type = NavType.BoolType; defaultValue = false }),
        ) {
            val resume = it.arguments?.getBoolean(Routes.RESUME_ARG) ?: false
            withMiniPlayer {
                GameRoute(
                    resume = resume,
                    onBack = back,
                    onHome = { navController.popBackStack(Routes.HOME, inclusive = false) },
                )
            }
        }
        // T16 replaces the two placeholders and keeps the mini player wrapper.
        composable(Routes.PUZZLE) {
            withMiniPlayer { PlaceholderScreen(stringResource(R.string.puzzle_title), back) }
        }
        composable(Routes.THEMES) {
            withMiniPlayer { PlaceholderScreen(stringResource(R.string.themes_title), back) }
        }
        composable(Routes.MUSIC) {
            withMiniPlayer { MusicRoute(onBack = back, onOpenCredits = { navController.navigate(Routes.ABOUT) }) }
        }
        composable(Routes.ONLINE) {
            PlaceholderScreen(stringResource(R.string.music_tab_online), back)
        }
        composable(Routes.NOW_PLAYING) {
            NowPlayingRoute(onBack = back)
        }
        composable(Routes.SETTINGS) {
            SettingsRoute(
                onBack = back,
                onAbout = { navController.navigate(Routes.ABOUT) },
                onOpenGame = { navController.navigate(Routes.game(resume = true)) },
            )
        }
        composable(Routes.ABOUT) {
            AboutRoute(onBack = back)
        }
    }
}

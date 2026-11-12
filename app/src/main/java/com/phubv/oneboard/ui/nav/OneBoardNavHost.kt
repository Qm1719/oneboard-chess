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
import com.phubv.oneboard.ui.game.GameRoute
import com.phubv.oneboard.ui.home.HomeRoute

/**
 * Nav graph for S01–S13. Only Home is real; every other route shows a [PlaceholderScreen] that the
 * task owning that screen replaces. System Back pops to the previous destination, which is Home
 * for every first-level screen (AC-01).
 *
 * @param homeFooter extra content under the Home tiles; MainActivity uses it for the temporary
 *   T05 engine check in debug builds.
 */
@Composable
fun OneBoardNavHost(
    modifier: Modifier = Modifier,
    navController: NavHostController = rememberNavController(),
    homeFooter: @Composable ColumnScope.() -> Unit = {},
) {
    val back: () -> Unit = { navController.popBackStack() }
    NavHost(navController = navController, startDestination = Routes.HOME, modifier = modifier) {
        composable(Routes.HOME) {
            HomeRoute(
                onPlay = { navController.navigate(Routes.game(resume = false)) },
                onPuzzles = { navController.navigate(Routes.PUZZLE) },
                onMusic = { navController.navigate(Routes.MUSIC) },
                onSettings = { navController.navigate(Routes.SETTINGS) },
                onResume = { navController.navigate(Routes.game(resume = true)) },
                footer = homeFooter,
            )
        }
        composable(
            route = Routes.GAME,
            arguments = listOf(navArgument(Routes.RESUME_ARG) { type = NavType.BoolType; defaultValue = false }),
        ) {
            val resume = it.arguments?.getBoolean(Routes.RESUME_ARG) ?: false
            GameRoute(
                resume = resume,
                onBack = back,
                onHome = { navController.popBackStack(Routes.HOME, inclusive = false) },
            )
        }
        composable(Routes.PUZZLE) {
            PlaceholderScreen(stringResource(R.string.puzzle_title), back)
        }
        composable(Routes.THEMES) {
            PlaceholderScreen(stringResource(R.string.themes_title), back)
        }
        composable(Routes.MUSIC) {
            PlaceholderScreen(stringResource(R.string.music_title), back)
        }
        composable(Routes.ONLINE) {
            PlaceholderScreen(stringResource(R.string.music_tab_online), back)
        }
        composable(Routes.NOW_PLAYING) {
            PlaceholderScreen(stringResource(R.string.placeholder_now_playing), back)
        }
        composable(Routes.SETTINGS) {
            PlaceholderScreen(stringResource(R.string.settings_title), back)
        }
        composable(Routes.ABOUT) {
            PlaceholderScreen(stringResource(R.string.about_title), back)
        }
    }
}

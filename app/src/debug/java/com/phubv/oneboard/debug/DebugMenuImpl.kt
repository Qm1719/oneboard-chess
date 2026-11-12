package com.phubv.oneboard.debug

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import android.widget.Toast
import com.phubv.oneboard.R
import com.phubv.oneboard.domain.model.GameRecord
import com.phubv.oneboard.domain.model.Result
import com.phubv.oneboard.domain.model.UserColor
import com.phubv.oneboard.domain.repo.ChessEngine
import com.phubv.oneboard.domain.repo.GameRepository
import com.phubv.oneboard.ui.settings.DebugMenu
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** Gives plain classes (this one is created by `ServiceLoader`, not by Hilt) access to the singletons. */
@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface DebugEntryPoint {
    fun gameRepository(): GameRepository
    fun chessEngine(): ChessEngine
}

private fun Context.entryPoint(): DebugEntryPoint =
    EntryPointAccessors.fromApplication(applicationContext, DebugEntryPoint::class.java)

/**
 * Debug-only tools of T21 (test-strategy.md §5): load a test position, inject an invalid position,
 * show the time of the last engine search. Registered in `META-INF/services`; absent from release builds.
 */
class DebugMenuImpl : DebugMenu {
    private val overlayOn = MutableStateFlow(false)

    @Composable
    override fun Section(onOpenGame: () -> Unit) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val overlay by overlayOn.collectAsState()
        val failed = stringResource(R.string.debug_failed)

        fun start(fen: String, userColor: UserColor) {
            scope.launch {
                val games = context.entryPoint().gameRepository()
                // The same call as "New game": the old unfinished game becomes ABANDONED, then S03 resumes this one.
                when (games.startNew(GameRecord(fen, emptyList()), userColor, level = 3)) {
                    is Result.Ok -> onOpenGame()
                    is Result.Err -> Toast.makeText(context, failed, Toast.LENGTH_SHORT).show()
                }
            }
        }

        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Column {
                Text(
                    stringResource(R.string.debug_title),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(16.dp),
                )
                ListItem(
                    headlineContent = { Text(stringResource(R.string.debug_overlay)) },
                    trailingContent = { Switch(checked = overlay, onCheckedChange = null) },
                    modifier = Modifier.toggleable(value = overlay, role = Role.Switch) { overlayOn.value = it },
                )
                Text(
                    stringResource(R.string.debug_load_position),
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
                TestPositions.all.forEach { position ->
                    ListItem(
                        headlineContent = { Text(stringResource(position.name)) },
                        supportingContent = { Text(position.fen, style = MaterialTheme.typography.bodySmall) },
                        modifier = Modifier.clickable { start(position.fen, TestPositions.userColorFor(position.fen)) },
                    )
                }
                ListItem(
                    headlineContent = { Text(stringResource(R.string.debug_inject_invalid)) },
                    supportingContent = { Text(stringResource(R.string.debug_inject_invalid_hint)) },
                    modifier = Modifier.clickable { start(TestPositions.INVALID_FEN, UserColor.WHITE) },
                )
            }
        }
    }

    @Composable
    override fun Overlay(modifier: Modifier) {
        val on by overlayOn.collectAsState()
        if (!on) return
        val engine = LocalContext.current.entryPoint().chessEngine()
        val ms by engine.lastSearchMs.collectAsState()
        Surface(
            modifier = modifier.padding(8.dp),
            color = MaterialTheme.colorScheme.inverseSurface,
            contentColor = MaterialTheme.colorScheme.inverseOnSurface,
            shape = MaterialTheme.shapes.small,
        ) {
            Text(
                text = ms?.let { stringResource(R.string.debug_overlay_value, it) } ?: stringResource(R.string.debug_overlay_none),
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
    }
}

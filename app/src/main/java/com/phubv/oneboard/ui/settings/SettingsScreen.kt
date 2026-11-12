package com.phubv.oneboard.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.phubv.oneboard.R
import com.phubv.oneboard.domain.model.EngineLevel
import com.phubv.oneboard.domain.repo.Settings
import com.phubv.oneboard.ui.common.OneBoardTopBar
import com.phubv.oneboard.ui.game.levelNameRes

/** S12. Every change is saved as soon as it is made (AC-11). */
@Composable
fun SettingsRoute(
    onBack: () -> Unit,
    onAbout: () -> Unit,
    onOpenGame: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    SettingsScreen(
        settings = settings,
        onBack = onBack,
        onAbout = onAbout,
        onOpenGame = onOpenGame,
        onMoveSounds = viewModel::setMoveSounds,
        onShowLegalMoves = viewModel::setShowLegalMoves,
        onDefaultLevel = viewModel::setDefaultLevel,
    )
}

@Composable
fun SettingsScreen(
    settings: Settings,
    onBack: () -> Unit,
    onAbout: () -> Unit,
    onOpenGame: () -> Unit,
    onMoveSounds: (Boolean) -> Unit,
    onShowLegalMoves: (Boolean) -> Unit,
    onDefaultLevel: (Int) -> Unit,
) {
    var levelDialog by rememberSaveable { mutableStateOf(false) }
    Scaffold(topBar = { OneBoardTopBar(title = stringResource(R.string.settings_title), onBack = onBack) }) { inner ->
        Column(Modifier.fillMaxSize().padding(inner).verticalScroll(rememberScrollState())) {
            SwitchRow(stringResource(R.string.settings_move_sounds), settings.moveSounds, onMoveSounds)
            SwitchRow(stringResource(R.string.settings_show_legal), settings.showLegalMoves, onShowLegalMoves)
            ListItem(
                headlineContent = { Text(stringResource(R.string.settings_default_level)) },
                supportingContent = { Text(levelLabel(settings.defaultLevel)) },
                modifier = Modifier.clickable { levelDialog = true },
            )
            HorizontalDivider()
            ListItem(
                headlineContent = { Text(stringResource(R.string.settings_about)) },
                modifier = Modifier.clickable(onClick = onAbout),
            )
            DebugMenus.instance?.let { debug ->
                HorizontalDivider()
                debug.Section(onOpenGame)
            }
        }
    }
    if (levelDialog) {
        DefaultLevelDialog(
            current = settings.defaultLevel,
            onChange = onDefaultLevel,
            onDismiss = { levelDialog = false },
        )
    }
}

@Composable
private fun levelLabel(level: Int): String =
    stringResource(R.string.newgame_level, level, stringResource(levelNameRes(level)))

@Composable
private fun SwitchRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val state = stringResource(if (checked) R.string.player_state_on else R.string.player_state_off)
    ListItem(
        headlineContent = { Text(title) },
        // The row is the control (one 48 dp+ target); the Switch only draws the state.
        trailingContent = { Switch(checked = checked, onCheckedChange = null) },
        modifier = Modifier
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .semantics { stateDescription = state },
    )
}

/** The same 1–8 slider as S02; the value is saved when the finger lifts. */
@Composable
private fun DefaultLevelDialog(current: Int, onChange: (Int) -> Unit, onDismiss: () -> Unit) {
    var value by rememberSaveable(current) { mutableFloatStateOf(current.toFloat()) }
    val level = value.toInt().coerceIn(EngineLevel.MIN, EngineLevel.MAX)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_default_level)) },
        text = {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(levelLabel(level), style = MaterialTheme.typography.titleMedium)
                Slider(
                    value = value,
                    onValueChange = { value = it },
                    onValueChangeFinished = { onChange(level) },
                    valueRange = EngineLevel.MIN.toFloat()..EngineLevel.MAX.toFloat(),
                    steps = EngineLevel.MAX - EngineLevel.MIN - 1,
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_done)) } },
    )
}

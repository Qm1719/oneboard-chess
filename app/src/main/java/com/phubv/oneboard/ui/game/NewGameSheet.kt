package com.phubv.oneboard.ui.game

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.phubv.oneboard.R
import com.phubv.oneboard.domain.model.EngineLevel
import com.phubv.oneboard.domain.usecase.game.ColorChoice

/**
 * Level the slider starts on. `SettingsRepository` (T21) will supply the real default
 * (`defaultLevel = 3` in api.md §5); until then the same value is used here.
 */
internal const val DEFAULT_LEVEL = 3

@StringRes
internal fun levelNameRes(level: Int): Int = when (level) {
    1 -> R.string.level_1_name
    2 -> R.string.level_2_name
    3 -> R.string.level_3_name
    4 -> R.string.level_4_name
    5 -> R.string.level_5_name
    6 -> R.string.level_6_name
    7 -> R.string.level_7_name
    8 -> R.string.level_8_name
    else -> error("engine level out of range: $level")
}

@StringRes
private fun ColorChoice.labelRes(): Int = when (this) {
    ColorChoice.WHITE -> R.string.newgame_color_white
    ColorChoice.BLACK -> R.string.newgame_color_black
    ColorChoice.RANDOM -> R.string.newgame_color_random
}

/**
 * S02: colour (White, Black, Random), level 1–8 with its name, and Start (AC-02).
 *
 * @param replacesGame an unfinished game exists and Start will end it: a line says so.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewGameSheet(
    replacesGame: Boolean,
    onStart: (ColorChoice, Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var color by rememberSaveable { mutableStateOf(ColorChoice.WHITE) }
    var level by rememberSaveable { mutableFloatStateOf(DEFAULT_LEVEL.toFloat()) }
    val levelNumber = level.toInt().coerceIn(EngineLevel.MIN, EngineLevel.MAX)
    val levelLabel = stringResource(R.string.newgame_level, levelNumber, stringResource(levelNameRes(levelNumber)))

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(text = stringResource(R.string.newgame_title), style = MaterialTheme.typography.titleLarge)

            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                ColorChoice.entries.forEachIndexed { index, choice ->
                    SegmentedButton(
                        selected = color == choice,
                        onClick = { color = choice },
                        shape = SegmentedButtonDefaults.itemShape(index, ColorChoice.entries.size),
                    ) {
                        Text(stringResource(choice.labelRes()))
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(text = levelLabel, style = MaterialTheme.typography.titleMedium)
                    if (EngineLevel(levelNumber).needsStrongEval) {
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                        ) {
                            Text(
                                text = stringResource(R.string.newgame_nnue_tag),
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
                Slider(
                    value = level,
                    onValueChange = { level = it },
                    valueRange = EngineLevel.MIN.toFloat()..EngineLevel.MAX.toFloat(),
                    steps = EngineLevel.MAX - EngineLevel.MIN - 1,
                    modifier = Modifier.semantics { stateDescription = levelLabel },
                )
            }

            if (replacesGame) {
                Text(
                    text = stringResource(R.string.newgame_replace_warning),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Button(onClick = { onStart(color, levelNumber) }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.newgame_start))
            }
        }
    }
}

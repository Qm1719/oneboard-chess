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
import androidx.compose.material3.TextButton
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
import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.EngineLevel
import com.phubv.oneboard.domain.model.StrongEval
import com.phubv.oneboard.domain.usecase.game.ColorChoice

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

internal fun AppError.isStrongEvalError(): Boolean =
    this == AppError.StrongEvalUnavailable || this == AppError.NotEnoughStorage

/** Why levels 7–8 are off (S02, S03): storage, or anything else. */
@StringRes
internal fun strongFailureRes(error: AppError?): Int =
    if (error == AppError.NotEnoughStorage) R.string.newgame_nnue_no_storage else R.string.newgame_nnue_unavailable

/** Highest level the picker offers: 6 while the NNUE set-up has failed and no retry was asked (AC-37). */
internal fun maxPickableLevel(strongEval: StrongEval, retryAsked: Boolean): Int =
    if (strongEval == StrongEval.UNAVAILABLE && !retryAsked) STRONGEST_CLASSICAL_LEVEL else EngineLevel.MAX

private const val STRONGEST_CLASSICAL_LEVEL = 6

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
 * @param defaultLevel where the slider starts: the "Default level" setting (AC-02).
 * @param strongEval NNUE state (AC-37): after a failed set-up the slider stops at 6 and a line
 *   says why ([strongFailure]), with "Try again"; before the first set-up, levels 7–8 carry a
 *   note on the one-time copy.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewGameSheet(
    replacesGame: Boolean,
    defaultLevel: Int,
    onStart: (ColorChoice, Int) -> Unit,
    onDismiss: () -> Unit,
    strongEval: StrongEval = StrongEval.NOT_PREPARED,
    strongFailure: AppError? = null,
) {
    var color by rememberSaveable { mutableStateOf(ColorChoice.WHITE) }
    var retryAsked by rememberSaveable { mutableStateOf(false) }
    val maxLevel = maxPickableLevel(strongEval, retryAsked)
    var level by rememberSaveable(defaultLevel) { mutableFloatStateOf(defaultLevel.toFloat()) }
    val levelNumber = level.toInt().coerceIn(EngineLevel.MIN, maxLevel)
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
                    value = level.coerceIn(EngineLevel.MIN.toFloat(), maxLevel.toFloat()),
                    onValueChange = { level = it },
                    valueRange = EngineLevel.MIN.toFloat()..maxLevel.toFloat(),
                    steps = maxLevel - EngineLevel.MIN - 1,
                    modifier = Modifier.semantics { stateDescription = levelLabel },
                )
                if (maxLevel < EngineLevel.MAX) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = stringResource(strongFailureRes(strongFailure)),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { retryAsked = true }) {
                            Text(stringResource(R.string.newgame_nnue_retry))
                        }
                    }
                } else if (EngineLevel(levelNumber).needsStrongEval && strongEval != StrongEval.READY) {
                    Text(
                        text = stringResource(R.string.newgame_nnue_setup_note),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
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

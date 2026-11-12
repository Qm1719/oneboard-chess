package com.phubv.oneboard.ui.game

import androidx.annotation.StringRes
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.phubv.oneboard.R
import com.phubv.oneboard.domain.model.EndReason
import com.phubv.oneboard.domain.model.GameResult
import com.phubv.oneboard.domain.model.UserColor

/** How a finished game looks from the user's side. */
enum class Outcome { Win, Loss, Draw }

/** Reads the engine-reported result against the user's colour; no chess rule involved. */
internal fun GameResult.outcomeFor(userColor: UserColor): Outcome = when (this) {
    GameResult.WHITE_WINS -> if (userColor == UserColor.WHITE) Outcome.Win else Outcome.Loss
    GameResult.BLACK_WINS -> if (userColor == UserColor.BLACK) Outcome.Win else Outcome.Loss
    GameResult.DRAW, GameResult.ABANDONED -> Outcome.Draw
}

@StringRes
internal fun Outcome.titleRes(): Int = when (this) {
    Outcome.Win -> R.string.result_win
    Outcome.Loss -> R.string.result_loss
    Outcome.Draw -> R.string.result_draw
}

@StringRes
internal fun EndReason.textRes(): Int = when (this) {
    EndReason.CHECKMATE -> R.string.reason_checkmate
    EndReason.STALEMATE -> R.string.reason_stalemate
    EndReason.REPETITION -> R.string.reason_repetition
    EndReason.FIFTY_MOVE -> R.string.reason_fifty_move
    EndReason.INSUFFICIENT_MATERIAL -> R.string.reason_insufficient_material
    EndReason.RESIGNATION -> R.string.reason_resignation
    EndReason.ABANDONED -> R.string.reason_abandoned
}

/**
 * S05: names the result and the reason (AC-05). Dismissible, so the user can look at the final
 * position; the screen then offers New game and Home as buttons.
 */
@Composable
fun ResultDialog(
    outcome: Outcome,
    reason: EndReason,
    onNewGame: () -> Unit,
    onHome: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(outcome.titleRes())) },
        text = { Text(stringResource(reason.textRes())) },
        confirmButton = {
            TextButton(onClick = onNewGame) { Text(stringResource(R.string.result_new_game)) }
        },
        dismissButton = {
            TextButton(onClick = onHome) { Text(stringResource(R.string.result_home)) }
        },
    )
}

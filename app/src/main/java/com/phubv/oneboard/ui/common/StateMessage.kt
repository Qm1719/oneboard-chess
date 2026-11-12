package com.phubv.oneboard.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/** Which of the three situations of S14 a [StateMessage] shows. */
enum class StateKind { Loading, Empty, Error }

/**
 * S14: the one composable for loading, empty and error states (screens.md). An icon in a 72 dp
 * circle (a progress ring while loading), a title, an optional body and an optional action button.
 */
@Composable
fun StateMessage(
    kind: StateKind,
    title: String,
    modifier: Modifier = Modifier,
    body: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
    ) {
        val container = if (kind == StateKind.Error) {
            MaterialTheme.colorScheme.errorContainer
        } else {
            MaterialTheme.colorScheme.secondaryContainer
        }
        val content = if (kind == StateKind.Error) {
            MaterialTheme.colorScheme.onErrorContainer
        } else {
            MaterialTheme.colorScheme.onSecondaryContainer
        }
        Box(
            modifier = Modifier.size(72.dp).clip(CircleShape).background(container),
            contentAlignment = Alignment.Center,
        ) {
            if (kind == StateKind.Loading) {
                CircularProgressIndicator(modifier = Modifier.size(36.dp), color = content)
            } else {
                Icon(
                    imageVector = if (kind == StateKind.Error) ErrorMark else InfoMark,
                    contentDescription = null,
                    tint = content,
                    modifier = Modifier.size(36.dp),
                )
            }
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        if (body != null) {
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        if (actionLabel != null && onAction != null) {
            Button(onClick = onAction) { Text(actionLabel) }
        }
    }
}

// Drawn here because the icon library is not an approved dependency (architecture.md §11).

/** Exclamation mark. */
private val ErrorMark: ImageVector by lazy {
    ImageVector.Builder("ErrorMark", 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(11f, 4f)
            horizontalLineToRelative(2f)
            verticalLineToRelative(10f)
            horizontalLineToRelative(-2f)
            close()
            moveTo(11f, 17f)
            horizontalLineToRelative(2f)
            verticalLineToRelative(3f)
            horizontalLineToRelative(-2f)
            close()
        }
    }.build()
}

/** Lower-case "i". */
private val InfoMark: ImageVector by lazy {
    ImageVector.Builder("InfoMark", 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(11f, 4f)
            horizontalLineToRelative(2f)
            verticalLineToRelative(3f)
            horizontalLineToRelative(-2f)
            close()
            moveTo(11f, 10f)
            horizontalLineToRelative(2f)
            verticalLineToRelative(10f)
            horizontalLineToRelative(-2f)
            close()
        }
    }.build()
}

package com.phubv.oneboard.ui.music

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/*
 * Player icons drawn here because the icon library is not an approved dependency
 * (architecture.md §11). Simple shapes on a 24 x 24 grid; tinted by the caller.
 */

private fun icon(name: String, build: ImageVector.Builder.() -> Unit): ImageVector =
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply(build).build()

private val Ink = SolidColor(Color.Black)

internal val PlayIcon: ImageVector by lazy {
    icon("Play") {
        path(fill = Ink) {
            moveTo(8f, 5f)
            verticalLineToRelative(14f)
            lineToRelative(11f, -7f)
            close()
        }
    }
}

internal val PauseIcon: ImageVector by lazy {
    icon("Pause") {
        path(fill = Ink) {
            moveTo(6f, 5f)
            horizontalLineToRelative(4f)
            verticalLineToRelative(14f)
            horizontalLineToRelative(-4f)
            close()
            moveTo(14f, 5f)
            horizontalLineToRelative(4f)
            verticalLineToRelative(14f)
            horizontalLineToRelative(-4f)
            close()
        }
    }
}

internal val NextIcon: ImageVector by lazy {
    icon("Next") {
        path(fill = Ink) {
            moveTo(6f, 6f)
            verticalLineToRelative(12f)
            lineToRelative(8.5f, -6f)
            close()
            moveTo(16f, 6f)
            horizontalLineToRelative(2f)
            verticalLineToRelative(12f)
            horizontalLineToRelative(-2f)
            close()
        }
    }
}

internal val PreviousIcon: ImageVector by lazy {
    icon("Previous") {
        path(fill = Ink) {
            moveTo(6f, 6f)
            horizontalLineToRelative(2f)
            verticalLineToRelative(12f)
            horizontalLineToRelative(-2f)
            close()
            moveTo(9.5f, 12f)
            lineToRelative(8.5f, 6f)
            verticalLineTo(6f)
            close()
        }
    }
}

internal val MusicNoteIcon: ImageVector by lazy {
    icon("MusicNote") {
        path(fill = Ink) {
            // Stem and flag.
            moveTo(12f, 4f)
            horizontalLineToRelative(2f)
            verticalLineToRelative(12f)
            horizontalLineToRelative(-2f)
            close()
            moveTo(14f, 4f)
            horizontalLineToRelative(4f)
            verticalLineToRelative(3f)
            horizontalLineToRelative(-4f)
            close()
            // Head.
            moveTo(13f, 17f)
            arcToRelative(3f, 3f, 0f, isMoreThanHalf = true, isPositiveArc = true, dx1 = -6f, dy1 = 0f)
            arcToRelative(3f, 3f, 0f, isMoreThanHalf = true, isPositiveArc = true, dx1 = 6f, dy1 = 0f)
            close()
        }
    }
}

private fun ImageVector.Builder.line(block: androidx.compose.ui.graphics.vector.PathBuilder.() -> Unit) {
    path(
        fill = null,
        stroke = Ink,
        strokeLineWidth = 2f,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
        pathBuilder = block,
    )
}

internal val ShuffleIcon: ImageVector by lazy {
    icon("Shuffle") {
        line {
            moveTo(4f, 7f)
            horizontalLineToRelative(3f)
            lineToRelative(9f, 10f)
            horizontalLineToRelative(4f)
            moveTo(4f, 17f)
            horizontalLineToRelative(3f)
            lineToRelative(2.5f, -2.8f)
            moveTo(13.5f, 9.8f)
            lineTo(16f, 7f)
            horizontalLineToRelative(4f)
            moveTo(18f, 15f)
            lineToRelative(2f, 2f)
            lineToRelative(-2f, 2f)
            moveTo(18f, 5f)
            lineToRelative(2f, 2f)
            lineToRelative(-2f, 2f)
        }
    }
}

internal val RepeatIcon: ImageVector by lazy {
    icon("Repeat") {
        line {
            moveTo(6f, 11f)
            verticalLineTo(9f)
            quadTo(6f, 7f, 8f, 7f)
            horizontalLineTo(19f)
            moveTo(16f, 4f)
            lineToRelative(3f, 3f)
            lineToRelative(-3f, 3f)
            moveTo(18f, 13f)
            verticalLineToRelative(2f)
            quadTo(18f, 17f, 16f, 17f)
            horizontalLineTo(5f)
            moveTo(8f, 14f)
            lineToRelative(-3f, 3f)
            lineToRelative(3f, 3f)
        }
    }
}

internal val RepeatOneIcon: ImageVector by lazy {
    icon("RepeatOne") {
        line {
            moveTo(6f, 11f)
            verticalLineTo(9f)
            quadTo(6f, 7f, 8f, 7f)
            horizontalLineTo(19f)
            moveTo(16f, 4f)
            lineToRelative(3f, 3f)
            lineToRelative(-3f, 3f)
            moveTo(18f, 13f)
            verticalLineToRelative(2f)
            quadTo(18f, 17f, 16f, 17f)
            horizontalLineTo(5f)
            moveTo(8f, 14f)
            lineToRelative(-3f, 3f)
            lineToRelative(3f, 3f)
            moveTo(11f, 10.5f)
            lineToRelative(1.5f, -1f)
            verticalLineToRelative(5.5f)
        }
    }
}

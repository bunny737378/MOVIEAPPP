package com.xtsream.player.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

internal object PlayerIcons {
    private fun icon(name: String, block: ImageVector.Builder.() -> Unit): ImageVector {
        return ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply(block).build()
    }

    private val ink = SolidColor(Color.Black)

    val ChevronBack: ImageVector by lazy {
        icon("ChevronBack") {
            path(
                stroke = ink,
                strokeLineWidth = 3.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(15.2f, 5.2f)
                lineTo(8.4f, 12f)
                lineTo(15.2f, 18.8f)
            }
        }
    }

    val Close: ImageVector by lazy {
        icon("Close") {
            path(
                stroke = ink,
                strokeLineWidth = 2.1f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(6.5f, 6.5f)
                lineTo(17.5f, 17.5f)
                moveTo(17.5f, 6.5f)
                lineTo(6.5f, 17.5f)
            }
        }
    }

    val Check: ImageVector by lazy {
        icon("Check") {
            path(
                stroke = ink,
                strokeLineWidth = 2.2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(5.2f, 12.6f)
                lineTo(9.8f, 17.2f)
                lineTo(19f, 7.4f)
            }
        }
    }

    val Play: ImageVector by lazy {
        icon("Play") {
            path(fill = ink) {
                moveTo(7.5f, 5.2f)
                curveTo(7.5f, 4.45f, 8.32f, 3.98f, 8.96f, 4.38f)
                lineTo(19.16f, 10.68f)
                curveTo(19.77f, 11.06f, 19.77f, 11.94f, 19.16f, 12.32f)
                lineTo(8.96f, 18.62f)
                curveTo(8.32f, 19.02f, 7.5f, 18.55f, 7.5f, 17.8f)
                close()
            }
        }
    }

    val Pause: ImageVector by lazy {
        icon("Pause") {
            path(fill = ink) {
                moveTo(6.6f, 5f)
                horizontalLineTo(9.8f)
                curveTo(10.35f, 5f, 10.8f, 5.45f, 10.8f, 6f)
                verticalLineTo(18f)
                curveTo(10.8f, 18.55f, 10.35f, 19f, 9.8f, 19f)
                horizontalLineTo(6.6f)
                curveTo(6.05f, 19f, 5.6f, 18.55f, 5.6f, 18f)
                verticalLineTo(6f)
                curveTo(5.6f, 5.45f, 6.05f, 5f, 6.6f, 5f)
                close()
                moveTo(14.2f, 5f)
                horizontalLineTo(17.4f)
                curveTo(17.95f, 5f, 18.4f, 5.45f, 18.4f, 6f)
                verticalLineTo(18f)
                curveTo(18.4f, 18.55f, 17.95f, 19f, 17.4f, 19f)
                horizontalLineTo(14.2f)
                curveTo(13.65f, 19f, 13.2f, 18.55f, 13.2f, 18f)
                verticalLineTo(6f)
                curveTo(13.2f, 5.45f, 13.65f, 5f, 14.2f, 5f)
                close()
            }
        }
    }

    val Replay10: ImageVector by lazy {
        icon("Replay10") {
            path(
                stroke = ink,
                strokeLineWidth = 1.95f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 5.2f)
                curveTo(16.15f, 5.2f, 19.5f, 8.55f, 19.5f, 12.7f)
                curveTo(19.5f, 16.85f, 16.15f, 20.2f, 12f, 20.2f)
                curveTo(7.85f, 20.2f, 4.5f, 16.85f, 4.5f, 12.7f)
                curveTo(4.5f, 10.65f, 5.32f, 8.8f, 6.65f, 7.45f)
                moveTo(12f, 5.2f)
                lineTo(9.2f, 2.8f)
                moveTo(12f, 5.2f)
                lineTo(9.3f, 7.7f)
            }
        }
    }

    val Forward10: ImageVector by lazy {
        icon("Forward10") {
            path(
                stroke = ink,
                strokeLineWidth = 1.95f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 5.2f)
                curveTo(7.85f, 5.2f, 4.5f, 8.55f, 4.5f, 12.7f)
                curveTo(4.5f, 16.85f, 7.85f, 20.2f, 12f, 20.2f)
                curveTo(16.15f, 20.2f, 19.5f, 16.85f, 19.5f, 12.7f)
                curveTo(19.5f, 10.65f, 18.68f, 8.8f, 17.35f, 7.45f)
                moveTo(12f, 5.2f)
                lineTo(14.8f, 2.8f)
                moveTo(12f, 5.2f)
                lineTo(14.7f, 7.7f)
            }
        }
    }

    val Fullscreen: ImageVector by lazy {
        icon("Fullscreen") {
            path(
                stroke = ink,
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4.2f, 9f)
                verticalLineTo(4.2f)
                horizontalLineTo(9f)
                moveTo(15f, 4.2f)
                horizontalLineTo(19.8f)
                verticalLineTo(9f)
                moveTo(19.8f, 15f)
                verticalLineTo(19.8f)
                horizontalLineTo(15f)
                moveTo(9f, 19.8f)
                horizontalLineTo(4.2f)
                verticalLineTo(15f)
            }
        }
    }

    val FullscreenExit: ImageVector by lazy {
        icon("FullscreenExit") {
            path(
                stroke = ink,
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(9f, 4.2f)
                verticalLineTo(9f)
                horizontalLineTo(4.2f)
                moveTo(15f, 4.2f)
                verticalLineTo(9f)
                horizontalLineTo(19.8f)
                moveTo(4.2f, 15f)
                horizontalLineTo(9f)
                verticalLineTo(19.8f)
                moveTo(19.8f, 15f)
                horizontalLineTo(15f)
                verticalLineTo(19.8f)
            }
        }
    }

    val Lock: ImageVector by lazy {
        icon("Lock") {
            path(
                stroke = ink,
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(5.6f, 10.6f)
                horizontalLineTo(18.4f)
                curveTo(19.28f, 10.6f, 20f, 11.32f, 20f, 12.2f)
                verticalLineTo(19.4f)
                curveTo(20f, 20.28f, 19.28f, 21f, 18.4f, 21f)
                horizontalLineTo(5.6f)
                curveTo(4.72f, 21f, 4f, 20.28f, 4f, 19.4f)
                verticalLineTo(12.2f)
                curveTo(4f, 11.32f, 4.72f, 10.6f, 5.6f, 10.6f)
                close()
                moveTo(8f, 10.6f)
                verticalLineTo(7.4f)
                curveTo(8f, 5.19f, 9.79f, 3.4f, 12f, 3.4f)
                curveTo(14.21f, 3.4f, 16f, 5.19f, 16f, 7.4f)
                verticalLineTo(10.6f)
            }
        }
    }

    val LockOpen: ImageVector by lazy {
        icon("LockOpen") {
            path(
                stroke = ink,
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(5.6f, 10.6f)
                horizontalLineTo(18.4f)
                curveTo(19.28f, 10.6f, 20f, 11.32f, 20f, 12.2f)
                verticalLineTo(19.4f)
                curveTo(20f, 20.28f, 19.28f, 21f, 18.4f, 21f)
                horizontalLineTo(5.6f)
                curveTo(4.72f, 21f, 4f, 20.28f, 4f, 19.4f)
                verticalLineTo(12.2f)
                curveTo(4f, 11.32f, 4.72f, 10.6f, 5.6f, 10.6f)
                close()
                moveTo(8f, 10.6f)
                verticalLineTo(7.2f)
                curveTo(8f, 4.99f, 9.79f, 3.2f, 12f, 3.2f)
                curveTo(13.8f, 3.2f, 15.32f, 4.38f, 15.82f, 6f)
            }
        }
    }

    val Tune: ImageVector by lazy {
        icon("Tune") {
            path(
                stroke = ink,
                strokeLineWidth = 1.95f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(3.5f, 6.5f)
                horizontalLineTo(13.5f)
                moveTo(17.5f, 6.5f)
                horizontalLineTo(20.5f)
                moveTo(15.5f, 4.2f)
                verticalLineTo(8.8f)

                moveTo(3.5f, 12f)
                horizontalLineTo(7f)
                moveTo(11f, 12f)
                horizontalLineTo(20.5f)
                moveTo(9f, 9.7f)
                verticalLineTo(14.3f)

                moveTo(3.5f, 17.5f)
                horizontalLineTo(12.5f)
                moveTo(16.5f, 17.5f)
                horizontalLineTo(20.5f)
                moveTo(14.5f, 15.2f)
                verticalLineTo(19.8f)
            }
        }
    }

    val SubtitlesOn: ImageVector by lazy {
        icon("SubtitlesOn") {
            path(fill = ink) {
                moveTo(19f, 4f)
                horizontalLineTo(5f)
                curveTo(3.89f, 4f, 3f, 4.9f, 3f, 6f)
                verticalLineTo(18f)
                curveTo(3f, 19.1f, 3.89f, 20f, 5f, 20f)
                horizontalLineTo(19f)
                curveTo(20.1f, 20f, 21f, 19.1f, 21f, 18f)
                verticalLineTo(6f)
                curveTo(21f, 4.9f, 20.1f, 4f, 19f, 4f)
                close()
                moveTo(11f, 11f)
                horizontalLineTo(9.5f)
                verticalLineTo(10.5f)
                horizontalLineTo(7.5f)
                verticalLineTo(13.5f)
                horizontalLineTo(9.5f)
                verticalLineTo(13f)
                horizontalLineTo(11f)
                verticalLineTo(14f)
                curveTo(11f, 14.55f, 10.55f, 15f, 10f, 15f)
                horizontalLineTo(7f)
                curveTo(6.45f, 15f, 6f, 14.55f, 6f, 14f)
                verticalLineTo(10f)
                curveTo(6f, 9.45f, 6.45f, 9f, 7f, 9f)
                horizontalLineTo(10f)
                curveTo(10.55f, 9f, 11f, 9.45f, 11f, 10f)
                verticalLineTo(11f)
                close()
                moveTo(18f, 11f)
                horizontalLineTo(16.5f)
                verticalLineTo(10.5f)
                horizontalLineTo(14.5f)
                verticalLineTo(13.5f)
                horizontalLineTo(16.5f)
                verticalLineTo(13f)
                horizontalLineTo(18f)
                verticalLineTo(14f)
                curveTo(18f, 14.55f, 17.55f, 15f, 17f, 15f)
                horizontalLineTo(14f)
                curveTo(13.45f, 15f, 13f, 14.55f, 13f, 14f)
                verticalLineTo(10f)
                curveTo(13f, 9.45f, 13.45f, 9f, 14f, 9f)
                horizontalLineTo(17f)
                curveTo(17.55f, 9f, 18f, 9.45f, 18f, 10f)
                verticalLineTo(11f)
                close()
            }
        }
    }

    val SubtitlesOff: ImageVector by lazy {
        icon("SubtitlesOff") {
            path(
                stroke = ink,
                strokeLineWidth = 1.85f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4.5f, 5.5f)
                horizontalLineTo(19.5f)
                curveTo(20.33f, 5.5f, 21f, 6.17f, 21f, 7f)
                verticalLineTo(17f)
                curveTo(21f, 17.83f, 20.33f, 18.5f, 19.5f, 18.5f)
                horizontalLineTo(4.5f)
                curveTo(3.67f, 18.5f, 3f, 17.83f, 3f, 17f)
                verticalLineTo(7f)
                curveTo(3f, 6.17f, 3.67f, 5.5f, 4.5f, 5.5f)
                close()
                moveTo(6.8f, 10.5f)
                horizontalLineTo(10.2f)
                moveTo(6.8f, 13.8f)
                horizontalLineTo(14.2f)
                moveTo(3.5f, 3.5f)
                lineTo(20.5f, 20.5f)
            }
        }
    }

    val AspectRatio: ImageVector by lazy {
        icon("AspectRatio") {
            path(
                stroke = ink,
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(3.5f, 5.2f)
                horizontalLineTo(20.5f)
                curveTo(21.1f, 5.2f, 21.5f, 5.65f, 21.5f, 6.2f)
                verticalLineTo(17.8f)
                curveTo(21.5f, 18.35f, 21.1f, 18.8f, 20.5f, 18.8f)
                horizontalLineTo(3.5f)
                curveTo(2.9f, 18.8f, 2.5f, 18.35f, 2.5f, 17.8f)
                verticalLineTo(6.2f)
                curveTo(2.5f, 5.65f, 2.9f, 5.2f, 3.5f, 5.2f)
                close()
                moveTo(14.5f, 8.6f)
                horizontalLineTo(17.8f)
                verticalLineTo(11.9f)
                moveTo(9.5f, 15.4f)
                horizontalLineTo(6.2f)
                verticalLineTo(12.1f)
            }
        }
    }

    val Brightness: ImageVector by lazy {
        icon("Brightness") {
            path(
                stroke = ink,
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 8.2f)
                curveTo(14.1f, 8.2f, 15.8f, 9.9f, 15.8f, 12f)
                curveTo(15.8f, 14.1f, 14.1f, 15.8f, 12f, 15.8f)
                curveTo(9.9f, 15.8f, 8.2f, 14.1f, 8.2f, 12f)
                curveTo(8.2f, 9.9f, 9.9f, 8.2f, 12f, 8.2f)
                close()
                moveTo(12f, 2.8f)
                verticalLineTo(5f)
                moveTo(12f, 19f)
                verticalLineTo(21.2f)
                moveTo(2.8f, 12f)
                horizontalLineTo(5f)
                moveTo(19f, 12f)
                horizontalLineTo(21.2f)
                moveTo(5.5f, 5.5f)
                lineTo(7.1f, 7.1f)
                moveTo(16.9f, 16.9f)
                lineTo(18.5f, 18.5f)
                moveTo(18.5f, 5.5f)
                lineTo(16.9f, 7.1f)
                moveTo(7.1f, 16.9f)
                lineTo(5.5f, 18.5f)
            }
        }
    }

    val VolumeUp: ImageVector by lazy {
        icon("VolumeUp") {
            path(
                stroke = ink,
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4.2f, 9.6f)
                horizontalLineTo(7.8f)
                lineTo(12.6f, 5.6f)
                verticalLineTo(18.4f)
                lineTo(7.8f, 14.4f)
                horizontalLineTo(4.2f)
                close()
                moveTo(16.2f, 8.6f)
                curveTo(17.5f, 9.6f, 18.2f, 10.75f, 18.2f, 12f)
                curveTo(18.2f, 13.25f, 17.5f, 14.4f, 16.2f, 15.4f)
                moveTo(18.6f, 6.2f)
                curveTo(20.6f, 7.8f, 21.6f, 9.75f, 21.6f, 12f)
                curveTo(21.6f, 14.25f, 20.6f, 16.2f, 18.6f, 17.8f)
            }
        }
    }

    val VolumeOff: ImageVector by lazy {
        icon("VolumeOff") {
            path(
                stroke = ink,
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4.2f, 9.6f)
                horizontalLineTo(7.8f)
                lineTo(12.6f, 5.6f)
                verticalLineTo(18.4f)
                lineTo(7.8f, 14.4f)
                horizontalLineTo(4.2f)
                close()
                moveTo(16.4f, 9.4f)
                lineTo(20.8f, 14.6f)
                moveTo(20.8f, 9.4f)
                lineTo(16.4f, 14.6f)
            }
        }
    }

    val Episodes: ImageVector by lazy {
        icon("Episodes") {
            path(
                stroke = ink,
                strokeLineWidth = 1.85f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4f, 5f)
                horizontalLineTo(20f)
                moveTo(4f, 10f)
                horizontalLineTo(20f)
                moveTo(4f, 15f)
                horizontalLineTo(14f)
                moveTo(4f, 20f)
                horizontalLineTo(14f)
                moveTo(17.5f, 14.5f)
                lineTo(21f, 17.2f)
                lineTo(17.5f, 19.9f)
                close()
            }
        }
    }

    val Servers: ImageVector by lazy {
        icon("Servers") {
            path(
                stroke = ink,
                strokeLineWidth = 1.85f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(3.5f, 4.2f)
                horizontalLineTo(20.5f)
                curveTo(21.05f, 4.2f, 21.5f, 4.65f, 21.5f, 5.2f)
                verticalLineTo(9.8f)
                curveTo(21.5f, 10.35f, 21.05f, 10.8f, 20.5f, 10.8f)
                horizontalLineTo(3.5f)
                curveTo(2.95f, 10.8f, 2.5f, 10.35f, 2.5f, 9.8f)
                verticalLineTo(5.2f)
                curveTo(2.5f, 4.65f, 2.95f, 4.2f, 3.5f, 4.2f)
                close()
                moveTo(3.5f, 13.2f)
                horizontalLineTo(20.5f)
                curveTo(21.05f, 13.2f, 21.5f, 13.65f, 21.5f, 14.2f)
                verticalLineTo(18.8f)
                curveTo(21.5f, 19.35f, 21.05f, 19.8f, 20.5f, 19.8f)
                horizontalLineTo(3.5f)
                curveTo(2.95f, 19.8f, 2.5f, 19.35f, 2.5f, 18.8f)
                verticalLineTo(14.2f)
                curveTo(2.5f, 13.65f, 2.95f, 13.2f, 3.5f, 13.2f)
                close()
                moveTo(6.5f, 7.5f)
                horizontalLineTo(7.2f)
                moveTo(6.5f, 16.5f)
                horizontalLineTo(7.2f)
            }
        }
    }

    val Refresh: ImageVector by lazy {
        icon("Refresh") {
            path(
                stroke = ink,
                strokeLineWidth = 1.95f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(20f, 12f)
                curveTo(20f, 16.42f, 16.42f, 20f, 12f, 20f)
                curveTo(7.58f, 20f, 4f, 16.42f, 4f, 12f)
                curveTo(4f, 7.58f, 7.58f, 4f, 12f, 4f)
                curveTo(14.7f, 4f, 17.1f, 5.35f, 18.55f, 7.45f)
                moveTo(19.5f, 3.8f)
                verticalLineTo(8f)
                horizontalLineTo(15.3f)
            }
        }
    }
}

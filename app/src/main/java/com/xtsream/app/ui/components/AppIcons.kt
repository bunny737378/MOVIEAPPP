package com.xtsream.app.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Cohesive 24dp geometric cinema icon system matching GridView & BlurOn craftsmanship,
 * avoiding heavy material-icons-extended bloat while keeping crisp strokes & silhouettes.
 */
object AppIcons {

    private fun icon(name: String, block: ImageVector.Builder.() -> Unit): ImageVector {
        return ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply(block).build()
    }

    private val strokeInk = SolidColor(Color.Black)

    // ==================== NAVIGATION & CHROME ====================

    val Home: ImageVector by lazy {
        icon("Home") {
            path(fill = strokeInk) {
                moveTo(12f, 2.8f)
                lineTo(3.2f, 9.9f)
                curveTo(2.75f, 10.26f, 2.5f, 10.8f, 2.5f, 11.38f)
                verticalLineTo(19.6f)
                curveTo(2.5f, 20.65f, 3.35f, 21.5f, 4.4f, 21.5f)
                horizontalLineTo(9.2f)
                verticalLineTo(15.2f)
                curveTo(9.2f, 14.32f, 9.92f, 13.6f, 10.8f, 13.6f)
                horizontalLineTo(13.2f)
                curveTo(14.08f, 13.6f, 14.8f, 14.32f, 14.8f, 15.2f)
                verticalLineTo(21.5f)
                horizontalLineTo(19.6f)
                curveTo(20.65f, 21.5f, 21.5f, 20.65f, 21.5f, 19.6f)
                verticalLineTo(11.38f)
                curveTo(21.5f, 10.8f, 21.25f, 10.26f, 20.8f, 9.9f)
                close()
            }
        }
    }

    val HomeOutlined: ImageVector by lazy {
        icon("HomeOutlined") {
            path(
                stroke = strokeInk,
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(3.2f, 10.2f)
                lineTo(12f, 3.2f)
                lineTo(20.8f, 10.2f)
                verticalLineTo(19.5f)
                curveTo(20.8f, 20.33f, 20.13f, 21f, 19.3f, 21f)
                horizontalLineTo(14.8f)
                verticalLineTo(15.2f)
                curveTo(14.8f, 14.43f, 14.17f, 13.8f, 13.4f, 13.8f)
                horizontalLineTo(10.6f)
                curveTo(9.83f, 13.8f, 9.2f, 14.43f, 9.2f, 15.2f)
                verticalLineTo(21f)
                horizontalLineTo(4.7f)
                curveTo(3.87f, 21f, 3.2f, 20.33f, 3.2f, 19.5f)
                close()
            }
        }
    }

    val Search: ImageVector by lazy {
        icon("Search") {
            path(
                stroke = strokeInk,
                strokeLineWidth = 2.1f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(10.8f, 4f)
                curveTo(14.55f, 4f, 17.6f, 7.05f, 17.6f, 10.8f)
                curveTo(17.6f, 14.55f, 14.55f, 17.6f, 10.8f, 17.6f)
                curveTo(7.05f, 17.6f, 4f, 14.55f, 4f, 10.8f)
                curveTo(4f, 7.05f, 7.05f, 4f, 10.8f, 4f)
                close()
                moveTo(15.8f, 15.8f)
                lineTo(20.4f, 20.4f)
            }
        }
    }

    val SearchOutlined: ImageVector by lazy {
        icon("SearchOutlined") {
            path(
                stroke = strokeInk,
                strokeLineWidth = 1.85f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(10.8f, 4.2f)
                curveTo(14.44f, 4.2f, 17.4f, 7.16f, 17.4f, 10.8f)
                curveTo(17.4f, 14.44f, 14.44f, 17.4f, 10.8f, 17.4f)
                curveTo(7.16f, 17.4f, 4.2f, 14.44f, 4.2f, 10.8f)
                curveTo(4.2f, 7.16f, 7.16f, 4.2f, 10.8f, 4.2f)
                close()
                moveTo(15.7f, 15.7f)
                lineTo(20.2f, 20.2f)
            }
        }
    }

    val Settings: ImageVector by lazy {
        icon("Settings") {
            path(
                stroke = strokeInk,
                strokeLineWidth = 1.85f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 8.8f)
                curveTo(13.77f, 8.8f, 15.2f, 10.23f, 15.2f, 12f)
                curveTo(15.2f, 13.77f, 13.77f, 15.2f, 12f, 15.2f)
                curveTo(10.23f, 15.2f, 8.8f, 13.77f, 8.8f, 12f)
                curveTo(8.8f, 10.23f, 10.23f, 8.8f, 12f, 8.8f)
                close()
            }
            path(
                stroke = strokeInk,
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(19.4f, 15f)
                arcTo(1.65f, 1.65f, 0f, false, false, 19.73f, 16.82f)
                lineTo(19.79f, 16.88f)
                arcTo(2f, 2f, 0f, false, true, 16.96f, 19.71f)
                lineTo(16.9f, 19.65f)
                arcTo(1.65f, 1.65f, 0f, false, false, 15.08f, 19.32f)
                arcTo(1.65f, 1.65f, 0f, false, false, 14.08f, 20.83f)
                verticalLineTo(21f)
                arcTo(2f, 2f, 0f, false, true, 10.08f, 21f)
                verticalLineTo(20.91f)
                arcTo(1.65f, 1.65f, 0f, false, false, 9f, 19.4f)
                arcTo(1.65f, 1.65f, 0f, false, false, 7.18f, 19.73f)
                lineTo(7.12f, 19.79f)
                arcTo(2f, 2f, 0f, false, true, 4.29f, 16.96f)
                lineTo(4.35f, 16.9f)
                arcTo(1.65f, 1.65f, 0f, false, false, 4.68f, 15.08f)
                arcTo(1.65f, 1.65f, 0f, false, false, 3.17f, 14.08f)
                horizontalLineTo(3f)
                arcTo(2f, 2f, 0f, false, true, 3f, 10.08f)
                horizontalLineTo(3.09f)
                arcTo(1.65f, 1.65f, 0f, false, false, 4.6f, 9f)
                arcTo(1.65f, 1.65f, 0f, false, false, 4.27f, 7.18f)
                lineTo(4.21f, 7.12f)
                arcTo(2f, 2f, 0f, false, true, 7.04f, 4.29f)
                lineTo(7.1f, 4.35f)
                arcTo(1.65f, 1.65f, 0f, false, false, 8.92f, 4.68f)
                horizontalLineTo(9f)
                arcTo(1.65f, 1.65f, 0f, false, false, 10f, 3.17f)
                verticalLineTo(3f)
                arcTo(2f, 2f, 0f, false, true, 14f, 3f)
                verticalLineTo(3.09f)
                arcTo(1.65f, 1.65f, 0f, false, false, 15f, 4.6f)
                arcTo(1.65f, 1.65f, 0f, false, false, 16.82f, 4.27f)
                lineTo(16.88f, 4.21f)
                arcTo(2f, 2f, 0f, false, true, 19.71f, 7.04f)
                lineTo(19.65f, 7.1f)
                arcTo(1.65f, 1.65f, 0f, false, false, 19.32f, 8.92f)
                verticalLineTo(9f)
                arcTo(1.65f, 1.65f, 0f, false, false, 20.83f, 10f)
                horizontalLineTo(21f)
                arcTo(2f, 2f, 0f, false, true, 21f, 14f)
                horizontalLineTo(20.91f)
                arcTo(1.65f, 1.65f, 0f, false, false, 19.4f, 15f)
                close()
            }
        }
    }

    val SettingsOutlined: ImageVector by lazy { Settings }

    // Tail-less bold '<' chevron for back actions
    val ChevronBack: ImageVector by lazy {
        icon("ChevronBack") {
            path(
                stroke = strokeInk,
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

    val ChevronRight: ImageVector by lazy {
        icon("ChevronRight") {
            path(
                stroke = strokeInk,
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(9.2f, 6f)
                lineTo(15.2f, 12f)
                lineTo(9.2f, 18f)
            }
        }
    }

    val ChevronDown: ImageVector by lazy {
        icon("ChevronDown") {
            path(
                stroke = strokeInk,
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(6.2f, 9.2f)
                lineTo(12f, 15f)
                lineTo(17.8f, 9.2f)
            }
        }
    }

    val ChevronUp: ImageVector by lazy {
        icon("ChevronUp") {
            path(
                stroke = strokeInk,
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(6.2f, 14.8f)
                lineTo(12f, 9f)
                lineTo(17.8f, 14.8f)
            }
        }
    }

    val Close: ImageVector by lazy {
        icon("Close") {
            path(
                stroke = strokeInk,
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

    // ==================== BOOKMARKS & LIBRARY ====================

    val Bookmark: ImageVector by lazy {
        icon("Bookmark") {
            path(fill = strokeInk) {
                moveTo(17f, 3f)
                horizontalLineTo(7f)
                curveTo(5.9f, 3f, 5f, 3.9f, 5f, 5f)
                verticalLineTo(21f)
                lineTo(12f, 17.6f)
                lineTo(19f, 21f)
                verticalLineTo(5f)
                curveTo(19f, 3.9f, 18.1f, 3f, 17f, 3f)
                close()
            }
        }
    }

    val BookmarkBorder: ImageVector by lazy {
        icon("BookmarkBorder") {
            path(
                stroke = strokeInk,
                strokeLineWidth = 1.95f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(6f, 4.8f)
                curveTo(6f, 3.92f, 6.72f, 3.2f, 7.6f, 3.2f)
                horizontalLineTo(16.4f)
                curveTo(17.28f, 3.2f, 18f, 3.92f, 18f, 4.8f)
                verticalLineTo(20.4f)
                lineTo(12f, 17.1f)
                lineTo(6f, 20.4f)
                close()
            }
        }
    }

    val Bookmarks: ImageVector by lazy {
        icon("Bookmarks") {
            path(fill = strokeInk) {
                moveTo(15f, 5.2f)
                horizontalLineTo(5.6f)
                curveTo(4.5f, 5.2f, 3.6f, 6.1f, 3.6f, 7.2f)
                verticalLineTo(21.8f)
                lineTo(10.3f, 18.7f)
                lineTo(17f, 21.8f)
                verticalLineTo(7.2f)
                curveTo(17f, 6.1f, 16.1f, 5.2f, 15f, 5.2f)
                close()
            }
            path(
                stroke = strokeInk,
                strokeLineWidth = 1.85f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(8.5f, 2.4f)
                horizontalLineTo(18.2f)
                curveTo(19.3f, 2.4f, 20.2f, 3.3f, 20.2f, 4.4f)
                verticalLineTo(17.8f)
            }
        }
    }

    val BookmarksOutlined: ImageVector by lazy {
        icon("BookmarksOutlined") {
            path(
                stroke = strokeInk,
                strokeLineWidth = 1.85f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4.2f, 6.8f)
                curveTo(4.2f, 5.92f, 4.92f, 5.2f, 5.8f, 5.2f)
                horizontalLineTo(14.6f)
                curveTo(15.48f, 5.2f, 16.2f, 5.92f, 16.2f, 6.8f)
                verticalLineTo(21.2f)
                lineTo(10.2f, 18.2f)
                lineTo(4.2f, 21.2f)
                close()
                moveTo(8.2f, 2.5f)
                horizontalLineTo(17.8f)
                curveTo(18.9f, 2.5f, 19.8f, 3.4f, 19.8f, 4.5f)
                verticalLineTo(17.6f)
            }
        }
    }

    // ==================== PROVIDERS & ACTIONS ====================

    val Extension: ImageVector by lazy {
        icon("Extension") {
            path(fill = strokeInk) {
                moveTo(20.5f, 11f)
                horizontalLineTo(19f)
                verticalLineTo(7f)
                curveTo(19f, 5.9f, 18.1f, 5f, 17f, 5f)
                horizontalLineTo(13f)
                verticalLineTo(3.5f)
                curveTo(13f, 2.12f, 11.88f, 1f, 10.5f, 1f)
                reflectiveCurveTo(8f, 2.12f, 8f, 3.5f)
                verticalLineTo(5f)
                horizontalLineTo(4f)
                curveTo(2.9f, 5f, 2.01f, 5.9f, 2.01f, 7f)
                verticalLineTo(10.8f)
                horizontalLineTo(3.5f)
                curveTo(4.99f, 10.8f, 6.2f, 12.01f, 6.2f, 13.5f)
                reflectiveCurveTo(4.99f, 16.2f, 3.5f, 16.2f)
                horizontalLineTo(2f)
                verticalLineTo(20f)
                curveTo(2f, 21.1f, 2.9f, 22f, 4f, 22f)
                horizontalLineTo(7.8f)
                verticalLineTo(20.5f)
                curveTo(7.8f, 19.01f, 9.01f, 17.8f, 10.5f, 17.8f)
                reflectiveCurveTo(13.2f, 19.01f, 13.2f, 20.5f)
                verticalLineTo(22f)
                horizontalLineTo(17f)
                curveTo(18.1f, 22f, 19f, 21.1f, 19f, 20f)
                verticalLineTo(16f)
                horizontalLineTo(20.5f)
                curveTo(21.88f, 16f, 23f, 14.88f, 23f, 13.5f)
                reflectiveCurveTo(21.88f, 11f, 20.5f, 11f)
                close()
            }
        }
    }

    val ExtensionOutlined: ImageVector by lazy {
        icon("ExtensionOutlined") {
            path(
                stroke = strokeInk,
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(19f, 11.2f)
                horizontalLineTo(17.8f)
                verticalLineTo(7.4f)
                curveTo(17.8f, 6.4f, 17f, 5.6f, 16f, 5.6f)
                horizontalLineTo(13.2f)
                verticalLineTo(4.3f)
                curveTo(13.2f, 2.98f, 12.12f, 1.9f, 10.8f, 1.9f)
                curveTo(9.48f, 1.9f, 8.4f, 2.98f, 8.4f, 4.3f)
                verticalLineTo(5.6f)
                horizontalLineTo(4.6f)
                curveTo(3.6f, 5.6f, 2.8f, 6.4f, 2.8f, 7.4f)
                verticalLineTo(10.6f)
                horizontalLineTo(4f)
                curveTo(5.32f, 10.6f, 6.4f, 11.68f, 6.4f, 13f)
                curveTo(6.4f, 14.32f, 5.32f, 15.4f, 4f, 15.4f)
                horizontalLineTo(2.8f)
                verticalLineTo(19.2f)
                curveTo(2.8f, 20.2f, 3.6f, 21f, 4.6f, 21f)
                horizontalLineTo(8.1f)
                verticalLineTo(19.8f)
                curveTo(8.1f, 18.48f, 9.18f, 17.4f, 10.5f, 17.4f)
                curveTo(11.82f, 17.4f, 12.9f, 18.48f, 12.9f, 19.8f)
                verticalLineTo(21f)
                horizontalLineTo(16f)
                curveTo(17f, 21f, 17.8f, 20.2f, 17.8f, 19.2f)
                verticalLineTo(16f)
                horizontalLineTo(19f)
                curveTo(20.32f, 16f, 21.4f, 14.92f, 21.4f, 13.6f)
                curveTo(21.4f, 12.28f, 20.32f, 11.2f, 19f, 11.2f)
                close()
            }
        }
    }

    val Movie: ImageVector by lazy {
        icon("Movie") {
            path(
                stroke = strokeInk,
                strokeLineWidth = 1.85f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(3.5f, 6.2f)
                curveTo(3.5f, 5.1f, 4.4f, 4.2f, 5.5f, 4.2f)
                horizontalLineTo(18.5f)
                curveTo(19.6f, 4.2f, 20.5f, 5.1f, 20.5f, 6.2f)
                verticalLineTo(17.8f)
                curveTo(20.5f, 18.9f, 19.6f, 19.8f, 18.5f, 19.8f)
                horizontalLineTo(5.5f)
                curveTo(4.4f, 19.8f, 3.5f, 18.9f, 3.5f, 17.8f)
                close()
                moveTo(3.5f, 9f)
                horizontalLineTo(20.5f)
                moveTo(7.5f, 4.2f)
                lineTo(9.5f, 9f)
                moveTo(13.5f, 4.2f)
                lineTo(15.5f, 9f)
            }
        }
    }

    val CloudOff: ImageVector by lazy {
        icon("CloudOff") {
            path(
                stroke = strokeInk,
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(9.4f, 6.2f)
                curveTo(10.2f, 5.8f, 11.1f, 5.5f, 12.1f, 5.5f)
                curveTo(15.1f, 5.5f, 17.5f, 7.8f, 17.7f, 10.8f)
                horizontalLineTo(18.3f)
                curveTo(20.34f, 10.8f, 22f, 12.46f, 22f, 14.5f)
                curveTo(22f, 15.66f, 21.46f, 16.7f, 20.6f, 17.38f)
                moveTo(6.6f, 9.2f)
                curveTo(4.1f, 9.6f, 2.2f, 11.8f, 2.2f, 14.4f)
                curveTo(2.2f, 17.3f, 4.5f, 19.6f, 7.4f, 19.6f)
                horizontalLineTo(16.8f)
                moveTo(3.6f, 3.6f)
                lineTo(20.4f, 20.4f)
            }
        }
    }

    val GridView: ImageVector by lazy {
        icon("GridView") {
            path(fill = strokeInk) {
                moveTo(3f, 3f)
                verticalLineTo(11f)
                horizontalLineTo(11f)
                verticalLineTo(3f)
                horizontalLineTo(3f)
                close()
                moveTo(9f, 9f)
                horizontalLineTo(5f)
                verticalLineTo(5f)
                horizontalLineTo(9f)
                verticalLineTo(9f)
                close()
                moveTo(3f, 13f)
                verticalLineTo(21f)
                horizontalLineTo(11f)
                verticalLineTo(13f)
                horizontalLineTo(3f)
                close()
                moveTo(9f, 19f)
                horizontalLineTo(5f)
                verticalLineTo(15f)
                horizontalLineTo(9f)
                verticalLineTo(19f)
                close()
                moveTo(13f, 3f)
                verticalLineTo(11f)
                horizontalLineTo(21f)
                verticalLineTo(3f)
                horizontalLineTo(13f)
                close()
                moveTo(19f, 9f)
                horizontalLineTo(15f)
                verticalLineTo(5f)
                horizontalLineTo(19f)
                verticalLineTo(9f)
                close()
                moveTo(13f, 13f)
                verticalLineTo(21f)
                horizontalLineTo(21f)
                verticalLineTo(13f)
                horizontalLineTo(13f)
                close()
                moveTo(19f, 19f)
                horizontalLineTo(15f)
                verticalLineTo(15f)
                horizontalLineTo(19f)
                verticalLineTo(19f)
                close()
            }
        }
    }

    val ViewList: ImageVector by lazy {
        icon("ViewList") {
            path(
                stroke = strokeInk,
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(8.5f, 6.2f)
                horizontalLineTo(20.5f)
                moveTo(8.5f, 12f)
                horizontalLineTo(20.5f)
                moveTo(8.5f, 17.8f)
                horizontalLineTo(20.5f)
                moveTo(3.5f, 6.2f)
                horizontalLineTo(5.2f)
                moveTo(3.5f, 12f)
                horizontalLineTo(5.2f)
                moveTo(3.5f, 17.8f)
                horizontalLineTo(5.2f)
            }
        }
    }

    val ViewAgenda: ImageVector by lazy {
        icon("ViewAgenda") {
            path(
                stroke = strokeInk,
                strokeLineWidth = 1.85f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4f, 4.2f)
                horizontalLineTo(20f)
                curveTo(20.66f, 4.2f, 21.2f, 4.74f, 21.2f, 5.4f)
                verticalLineTo(9.4f)
                curveTo(21.2f, 10.06f, 20.66f, 10.6f, 20f, 10.6f)
                horizontalLineTo(4f)
                curveTo(3.34f, 10.6f, 2.8f, 10.06f, 2.8f, 9.4f)
                verticalLineTo(5.4f)
                curveTo(2.8f, 4.74f, 3.34f, 4.2f, 4f, 4.2f)
                close()
                moveTo(4f, 13.4f)
                horizontalLineTo(20f)
                curveTo(20.66f, 13.4f, 21.2f, 13.94f, 21.2f, 14.6f)
                verticalLineTo(18.6f)
                curveTo(21.2f, 19.26f, 20.66f, 19.8f, 20f, 19.8f)
                horizontalLineTo(4f)
                curveTo(3.34f, 19.8f, 2.8f, 19.26f, 2.8f, 18.6f)
                verticalLineTo(14.6f)
                curveTo(2.8f, 13.94f, 3.34f, 13.4f, 4f, 13.4f)
                close()
            }
        }
    }

    val History: ImageVector by lazy {
        icon("History") {
            path(
                stroke = strokeInk,
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(3.5f, 11.5f)
                curveTo(3.8f, 7.1f, 7.5f, 3.6f, 12f, 3.6f)
                curveTo(16.7f, 3.6f, 20.5f, 7.4f, 20.5f, 12.1f)
                curveTo(20.5f, 16.8f, 16.7f, 20.6f, 12f, 20.6f)
                curveTo(9.3f, 20.6f, 6.9f, 19.3f, 5.3f, 17.3f)
                moveTo(1.8f, 8.8f)
                lineTo(3.5f, 12f)
                lineTo(6.6f, 10.1f)
                moveTo(12f, 7.6f)
                verticalLineTo(12.2f)
                lineTo(15.2f, 14.1f)
            }
        }
    }

    val Download: ImageVector by lazy {
        icon("Download") {
            path(
                stroke = strokeInk,
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 3.8f)
                verticalLineTo(14.6f)
                moveTo(7.4f, 10.6f)
                lineTo(12f, 15.2f)
                lineTo(16.6f, 10.6f)
                moveTo(4.5f, 19.2f)
                horizontalLineTo(19.5f)
            }
        }
    }

    val Link: ImageVector by lazy {
        icon("Link") {
            path(
                stroke = strokeInk,
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(10f, 13.2f)
                curveTo(10.8f, 14f, 12.1f, 14.1f, 13.1f, 13.4f)
                lineTo(18.2f, 8.3f)
                curveTo(19.5f, 7f, 19.5f, 4.9f, 18.2f, 3.6f)
                curveTo(16.9f, 2.3f, 14.8f, 2.3f, 13.5f, 3.6f)
                lineTo(11.3f, 5.8f)
                moveTo(14f, 10.8f)
                curveTo(13.2f, 10f, 11.9f, 9.9f, 10.9f, 10.6f)
                lineTo(5.8f, 15.7f)
                curveTo(4.5f, 17f, 4.5f, 19.1f, 5.8f, 20.4f)
                curveTo(7.1f, 21.7f, 9.2f, 21.7f, 10.5f, 20.4f)
                lineTo(12.7f, 18.2f)
            }
        }
    }

    val FolderOpen: ImageVector by lazy {
        icon("FolderOpen") {
            path(
                stroke = strokeInk,
                strokeLineWidth = 1.85f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(3.2f, 6.4f)
                curveTo(3.2f, 5.4f, 4f, 4.6f, 5f, 4.6f)
                horizontalLineTo(9.4f)
                lineTo(11.4f, 6.8f)
                horizontalLineTo(19f)
                curveTo(20f, 6.8f, 20.8f, 7.6f, 20.8f, 8.6f)
                verticalLineTo(17.6f)
                curveTo(20.8f, 18.6f, 20f, 19.4f, 19f, 19.4f)
                horizontalLineTo(5f)
                curveTo(4f, 19.4f, 3.2f, 18.6f, 3.2f, 17.6f)
                close()
            }
        }
    }

    val Dns: ImageVector by lazy {
        icon("Dns") {
            path(
                stroke = strokeInk,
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

    val Storage: ImageVector by lazy {
        icon("Storage") {
            path(
                stroke = strokeInk,
                strokeLineWidth = 1.85f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4.2f, 6.2f)
                curveTo(4.2f, 4.6f, 7.7f, 3.4f, 12f, 3.4f)
                curveTo(16.3f, 3.4f, 19.8f, 4.6f, 19.8f, 6.2f)
                verticalLineTo(17.8f)
                curveTo(19.8f, 19.4f, 16.3f, 20.6f, 12f, 20.6f)
                curveTo(7.7f, 20.6f, 4.2f, 19.4f, 4.2f, 17.8f)
                close()
                moveTo(4.2f, 6.2f)
                curveTo(4.2f, 7.8f, 7.7f, 9f, 12f, 9f)
                curveTo(16.3f, 9f, 19.8f, 7.8f, 19.8f, 6.2f)
                moveTo(4.2f, 12f)
                curveTo(4.2f, 13.6f, 7.7f, 14.8f, 12f, 14.8f)
                curveTo(16.3f, 14.8f, 19.8f, 13.6f, 19.8f, 12f)
            }
        }
    }

    val Schedule: ImageVector by lazy {
        icon("Schedule") {
            path(
                stroke = strokeInk,
                strokeLineWidth = 1.85f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 3.4f)
                curveTo(16.75f, 3.4f, 20.6f, 7.25f, 20.6f, 12f)
                curveTo(20.6f, 16.75f, 16.75f, 20.6f, 12f, 20.6f)
                curveTo(7.25f, 20.6f, 3.4f, 16.75f, 3.4f, 12f)
                curveTo(3.4f, 7.25f, 7.25f, 3.4f, 12f, 3.4f)
                close()
                moveTo(12f, 7.6f)
                verticalLineTo(12.2f)
                lineTo(15.2f, 14f)
            }
        }
    }

    val CalendarToday: ImageVector by lazy {
        icon("CalendarToday") {
            path(
                stroke = strokeInk,
                strokeLineWidth = 1.85f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4f, 5.2f)
                horizontalLineTo(20f)
                curveTo(20.55f, 5.2f, 21f, 5.65f, 21f, 6.2f)
                verticalLineTo(19.6f)
                curveTo(21f, 20.15f, 20.55f, 20.6f, 20f, 20.6f)
                horizontalLineTo(4f)
                curveTo(3.45f, 20.6f, 3f, 20.15f, 3f, 19.6f)
                verticalLineTo(6.2f)
                curveTo(3f, 5.65f, 3.45f, 5.2f, 4f, 5.2f)
                close()
                moveTo(3f, 9.6f)
                horizontalLineTo(21f)
                moveTo(8f, 3f)
                verticalLineTo(5.6f)
                moveTo(16f, 3f)
                verticalLineTo(5.6f)
            }
        }
    }

    val SwapVert: ImageVector by lazy {
        icon("SwapVert") {
            path(
                stroke = strokeInk,
                strokeLineWidth = 1.95f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(8.2f, 19f)
                verticalLineTo(5f)
                moveTo(4.8f, 8.4f)
                lineTo(8.2f, 5f)
                lineTo(11.6f, 8.4f)
                moveTo(15.8f, 5f)
                verticalLineTo(19f)
                moveTo(12.4f, 15.6f)
                lineTo(15.8f, 19f)
                lineTo(19.2f, 15.6f)
            }
        }
    }

    val ClosedCaption: ImageVector by lazy {
        icon("ClosedCaption") {
            path(fill = strokeInk) {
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

    val Mic: ImageVector by lazy {
        icon("Mic") {
            path(fill = strokeInk) {
                moveTo(12f, 14f)
                curveTo(13.66f, 14f, 14.99f, 12.66f, 14.99f, 11f)
                lineTo(15f, 5f)
                curveTo(15f, 3.34f, 13.66f, 2f, 12f, 2f)
                curveTo(10.34f, 2f, 9f, 3.34f, 9f, 5f)
                verticalLineTo(11f)
                curveTo(9f, 12.66f, 10.34f, 14f, 12f, 14f)
                close()
                moveTo(17.3f, 11f)
                curveTo(17.3f, 14f, 14.76f, 16.1f, 12f, 16.1f)
                curveTo(9.24f, 16.1f, 6.7f, 14f, 6.7f, 11f)
                horizontalLineTo(5f)
                curveTo(5f, 14.41f, 7.72f, 17.23f, 11f, 17.72f)
                verticalLineTo(21f)
                horizontalLineTo(13f)
                verticalLineTo(17.72f)
                curveTo(16.28f, 17.24f, 19f, 14.42f, 19f, 11f)
                horizontalLineTo(17.3f)
                close()
            }
        }
    }

    val Tune: ImageVector by lazy {
        icon("Tune") {
            path(
                stroke = strokeInk,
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

    val Description: ImageVector by lazy {
        icon("Description") {
            path(
                stroke = strokeInk,
                strokeLineWidth = 1.85f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(14f, 3f)
                horizontalLineTo(6.6f)
                curveTo(5.6f, 3f, 4.8f, 3.8f, 4.8f, 4.8f)
                verticalLineTo(19.2f)
                curveTo(4.8f, 20.2f, 5.6f, 21f, 6.6f, 21f)
                horizontalLineTo(17.4f)
                curveTo(18.4f, 21f, 19.2f, 20.2f, 19.2f, 19.2f)
                verticalLineTo(8.2f)
                close()
                moveTo(14f, 3f)
                verticalLineTo(8.2f)
                horizontalLineTo(19.2f)
                moveTo(8.5f, 12.6f)
                horizontalLineTo(15.5f)
                moveTo(8.5f, 16.4f)
                horizontalLineTo(13.5f)
            }
        }
    }

    val Delete: ImageVector by lazy {
        icon("Delete") {
            path(
                stroke = strokeInk,
                strokeLineWidth = 1.85f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4.5f, 6.5f)
                horizontalLineTo(19.5f)
                moveTo(9.2f, 3.8f)
                horizontalLineTo(14.8f)
                moveTo(6.4f, 6.5f)
                lineTo(7.3f, 19.2f)
                curveTo(7.4f, 20.1f, 8.1f, 20.8f, 9f, 20.8f)
                horizontalLineTo(15f)
                curveTo(15.9f, 20.8f, 16.6f, 20.1f, 16.7f, 19.2f)
                lineTo(17.6f, 6.5f)
                moveTo(10.2f, 10.5f)
                verticalLineTo(16.8f)
                moveTo(13.8f, 10.5f)
                verticalLineTo(16.8f)
            }
        }
    }

    val Refresh: ImageVector by lazy {
        icon("Refresh") {
            path(
                stroke = strokeInk,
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

    val Check: ImageVector by lazy {
        icon("Check") {
            path(
                stroke = strokeInk,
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

    val Add: ImageVector by lazy {
        icon("Add") {
            path(
                stroke = strokeInk,
                strokeLineWidth = 2.2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 5f)
                verticalLineTo(19f)
                moveTo(5f, 12f)
                horizontalLineTo(19f)
            }
        }
    }

    val Info: ImageVector by lazy {
        icon("Info") {
            path(
                stroke = strokeInk,
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 3.4f)
                curveTo(16.75f, 3.4f, 20.6f, 7.25f, 20.6f, 12f)
                curveTo(20.6f, 16.75f, 16.75f, 20.6f, 12f, 20.6f)
                curveTo(7.25f, 20.6f, 3.4f, 16.75f, 3.4f, 12f)
                curveTo(3.4f, 7.25f, 7.25f, 3.4f, 12f, 3.4f)
                close()
                moveTo(12f, 11.2f)
                verticalLineTo(16.2f)
                moveTo(12f, 7.8f)
                verticalLineTo(8.1f)
            }
        }
    }

    val Play: ImageVector by lazy {
        icon("Play") {
            path(fill = strokeInk) {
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
            path(fill = strokeInk) {
                moveTo(6.6f, 5.2f)
                curveTo(6.6f, 4.54f, 7.14f, 4f, 7.8f, 4f)
                horizontalLineTo(9.8f)
                curveTo(10.46f, 4f, 11f, 4.54f, 11f, 5.2f)
                verticalLineTo(18.8f)
                curveTo(11f, 19.46f, 10.46f, 20f, 9.8f, 20f)
                horizontalLineTo(7.8f)
                curveTo(7.14f, 20f, 6.6f, 19.46f, 6.6f, 18.8f)
                close()
                moveTo(13f, 5.2f)
                curveTo(13f, 4.54f, 13.54f, 4f, 14.2f, 4f)
                horizontalLineTo(16.2f)
                curveTo(16.86f, 4f, 17.4f, 4.54f, 17.4f, 5.2f)
                verticalLineTo(18.8f)
                curveTo(17.4f, 19.46f, 16.86f, 20f, 16.2f, 20f)
                horizontalLineTo(14.2f)
                curveTo(13.54f, 20f, 13f, 19.46f, 13f, 18.8f)
                close()
            }
        }
    }

    val Star: ImageVector by lazy {
        icon("Star") {
            path(fill = strokeInk) {
                moveTo(12f, 2.6f)
                lineTo(14.8f, 8.4f)
                lineTo(21.2f, 9.3f)
                lineTo(16.6f, 13.8f)
                lineTo(17.7f, 20.2f)
                lineTo(12f, 17.2f)
                lineTo(6.3f, 20.2f)
                lineTo(7.4f, 13.8f)
                lineTo(2.8f, 9.3f)
                lineTo(9.2f, 8.4f)
                close()
            }
        }
    }

    val Person: ImageVector by lazy {
        icon("Person") {
            path(
                stroke = strokeInk,
                strokeLineWidth = 1.85f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 11.5f)
                curveTo(14.1f, 11.5f, 15.8f, 9.8f, 15.8f, 7.7f)
                curveTo(15.8f, 5.6f, 14.1f, 3.9f, 12f, 3.9f)
                curveTo(9.9f, 3.9f, 8.2f, 5.6f, 8.2f, 7.7f)
                curveTo(8.2f, 9.8f, 9.9f, 11.5f, 12f, 11.5f)
                close()
                moveTo(4.8f, 19.8f)
                curveTo(5.4f, 16.4f, 8.4f, 14.4f, 12f, 14.4f)
                curveTo(15.6f, 14.4f, 18.6f, 16.4f, 19.2f, 19.8f)
            }
        }
    }

    val ArrowUp: ImageVector by lazy {
        icon("ArrowUp") {
            path(
                stroke = strokeInk,
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 19f)
                verticalLineTo(5f)
                moveTo(6.5f, 10.5f)
                lineTo(12f, 5f)
                lineTo(17.5f, 10.5f)
            }
        }
    }

    val Warning: ImageVector by lazy {
        icon("Warning") {
            path(
                stroke = strokeInk,
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 3.8f)
                lineTo(20.6f, 19.2f)
                horizontalLineTo(3.4f)
                close()
                moveTo(12f, 9.8f)
                verticalLineTo(13.8f)
                moveTo(12f, 16.6f)
                verticalLineTo(16.9f)
            }
        }
    }

    val BlurOn: ImageVector by lazy {
        icon("BlurOn") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(6f, 13f)
                curveTo(5.45f, 13f, 5f, 13.45f, 5f, 14f)
                reflectiveCurveTo(5.45f, 15f, 6f, 15f)
                reflectiveCurveTo(7f, 14.55f, 7f, 14f)
                reflectiveCurveTo(6.55f, 13f, 6f, 13f)
                close()
                moveTo(6f, 9f)
                curveTo(5.45f, 9f, 5f, 9.45f, 5f, 10f)
                reflectiveCurveTo(5.45f, 11f, 6f, 11f)
                reflectiveCurveTo(7f, 10.55f, 7f, 10f)
                reflectiveCurveTo(6.55f, 9f, 6f, 9f)
                close()
                moveTo(10f, 5f)
                curveTo(9.45f, 5f, 9f, 5.45f, 9f, 6f)
                reflectiveCurveTo(9.45f, 7f, 10f, 7f)
                reflectiveCurveTo(11f, 6.55f, 11f, 6f)
                reflectiveCurveTo(10.55f, 5f, 10f, 5f)
                close()
                moveTo(14f, 5f)
                curveTo(13.45f, 5f, 13f, 5.45f, 13f, 6f)
                reflectiveCurveTo(13.45f, 7f, 14f, 7f)
                reflectiveCurveTo(15f, 6.55f, 15f, 6f)
                reflectiveCurveTo(14.55f, 5f, 14f, 5f)
                close()
                moveTo(10f, 8.5f)
                curveTo(9.17f, 8.5f, 8.5f, 9.17f, 8.5f, 10f)
                reflectiveCurveTo(9.17f, 11.5f, 10f, 11.5f)
                reflectiveCurveTo(11.5f, 10.83f, 11.5f, 10f)
                reflectiveCurveTo(10.83f, 8.5f, 10f, 8.5f)
                close()
                moveTo(14f, 8.5f)
                curveTo(13.17f, 8.5f, 12.5f, 9.17f, 12.5f, 10f)
                reflectiveCurveTo(13.17f, 11.5f, 14f, 11.5f)
                reflectiveCurveTo(15.5f, 10.83f, 15.5f, 10f)
                reflectiveCurveTo(14.83f, 8.5f, 14f, 8.5f)
                close()
                moveTo(10f, 12.5f)
                curveTo(9.17f, 12.5f, 8.5f, 13.17f, 8.5f, 14f)
                reflectiveCurveTo(9.17f, 15.5f, 10f, 15.5f)
                reflectiveCurveTo(11.5f, 14.83f, 11.5f, 14f)
                reflectiveCurveTo(10.83f, 12.5f, 10f, 12.5f)
                close()
                moveTo(14f, 12.5f)
                curveTo(13.17f, 12.5f, 12.5f, 13.17f, 12.5f, 14f)
                reflectiveCurveTo(13.17f, 15.5f, 14f, 15.5f)
                reflectiveCurveTo(15.5f, 14.83f, 15.5f, 14f)
                reflectiveCurveTo(14.83f, 12.5f, 14f, 12.5f)
                close()
                moveTo(18f, 9f)
                curveTo(17.45f, 9f, 17f, 9.45f, 17f, 10f)
                reflectiveCurveTo(17.45f, 11f, 18f, 11f)
                reflectiveCurveTo(19f, 10.55f, 19f, 10f)
                reflectiveCurveTo(18.55f, 9f, 18f, 9f)
                close()
                moveTo(18f, 13f)
                curveTo(17.45f, 13f, 17f, 13.45f, 17f, 14f)
                reflectiveCurveTo(17.45f, 15f, 18f, 15f)
                reflectiveCurveTo(19f, 14.55f, 19f, 14f)
                reflectiveCurveTo(18.55f, 13f, 18f, 13f)
                close()
                moveTo(10f, 17f)
                curveTo(9.45f, 17f, 9f, 17.45f, 9f, 18f)
                reflectiveCurveTo(9.45f, 19f, 10f, 19f)
                reflectiveCurveTo(11f, 18.55f, 11f, 18f)
                reflectiveCurveTo(10.55f, 17f, 10f, 17f)
                close()
                moveTo(14f, 17f)
                curveTo(13.45f, 17f, 13f, 17.45f, 13f, 18f)
                reflectiveCurveTo(13.45f, 19f, 14f, 19f)
                reflectiveCurveTo(15f, 18.55f, 15f, 18f)
                reflectiveCurveTo(14.55f, 17f, 14f, 17f)
                close()
            }
        }
    }
}

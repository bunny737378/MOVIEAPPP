package com.xtsream.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.group
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Cohesive cinema icon system matching the exact user SVG specifications.
 */
object AppIcons {

    private fun icon(
        name: String,
        viewport: Float = 24f,
        block: ImageVector.Builder.() -> Unit
    ): ImageVector {
        return ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = viewport,
            viewportHeight = viewport
        ).apply(block).build()
    }

    private fun ImageVector.Builder.svgFill(d: String, alpha: Float = 1f) {
        addPath(
            pathData = PathParser().parsePathString(d).toNodes(),
            fill = SolidColor(Color.Black),
            fillAlpha = alpha
        )
    }

    private fun ImageVector.Builder.svgStroke(
        d: String,
        width: Float = 1.5f,
        cap: StrokeCap = StrokeCap.Round,
        join: StrokeJoin = StrokeJoin.Round,
        fillAlpha: Float = 0f
    ) {
        addPath(
            pathData = PathParser().parsePathString(d).toNodes(),
            fill = if (fillAlpha > 0f) SolidColor(Color.Black) else null,
            fillAlpha = fillAlpha,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = width,
            strokeLineCap = cap,
            strokeLineJoin = join
        )
    }

    private val strokeInk = SolidColor(Color.Black)

    // ==================== NAVIGATION & CHROME ====================

    val Home: ImageVector by lazy {
        icon("Home") {
            svgFill("m21.55 8.17l-9-6c-.34-.22-.77-.22-1.11 0l-8.99 6c-.28.19-.45.5-.45.83v11c0 1.1.9 2 2 2h16c1.1 0 2-.9 2-2V9c0-.33-.17-.65-.45-.83M18 18H6v-2h12z")
        }
    }

    val HomeOutlined: ImageVector by lazy {
        icon("HomeOutlined") {
            svgFill("m21.55 8.17l-9-6c-.34-.22-.77-.22-1.11 0l-8.99 6c-.28.19-.45.5-.45.83v11c0 1.1.9 2 2 2h16c1.1 0 2-.9 2-2V9c0-.33-.17-.65-.45-.83M4 20V9.54l8-5.33l8 5.33V20z")
            svgFill("M6 16h12v2H6z")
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
        icon("Bookmarks", viewport = 32f) {
            svgFill("M26 10H6a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h20a2 2 0 0 0 2-2V12a2 2 0 0 0-2-2M13 23v-8l7 4ZM6 6h20v2H6zm2-4h16v2H8z")
        }
    }

    val BookmarksOutlined: ImageVector by lazy {
        icon("BookmarksOutlined", viewport = 32f) {
            svgFill("M13 15v8l7-4z")
            svgFill("M26 28H6a2 2 0 0 1-2-2V12a2 2 0 0 1 2-2h20a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2M6 12v14h20V12Zm0-6h20v2H6zm2-4h16v2H8z")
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
            svgFill("M2.67 16c0-2.2 0-3.3.55-4.09a3 3 0 0 1 .72-.72c.78-.55 1.88-.55 4.08-.55h7.96c2.2 0 3.3 0 4.08.55a3 3 0 0 1 .72.72c.55.78.55 1.88.55 4.08s0 3.3-.55 4.08a3 3 0 0 1-.72.72c-.78.55-1.88.55-4.08.55H8.02c-2.2 0-3.3 0-4.08-.55a3 3 0 0 1-.72-.72c-.55-.78-.55-1.88-.55-4.08m.61-7.24c-.24-.92-.36-1.38-.16-1.74c.21-.36.67-.48 1.6-.72l1.42-.37c1.49-.38 2.23-.58 2.64-.17c.4.41.2 1.16-.2 2.64c-.15.52-.22.77-.4.96c-.17.18-.42.26-.93.42l-1.4.45c-.94.3-1.4.46-1.78.25c-.38-.2-.5-.68-.76-1.63z", alpha = 0.2f)
            svgStroke("M8.02 21.34h7.96c2.2 0 3.3 0 4.08-.55a3 3 0 0 0 .72-.72c.55-.78.55-1.88.55-4.08s0-3.3-.55-4.08a3 3 0 0 0-.72-.72c-.78-.55-1.88-.55-4.08-.55H8.02c-2.2 0-3.3 0-4.08.55a3 3 0 0 0-.72.72c-.55.78-.55 1.88-.55 4.08s0 3.3.55 4.08a3 3 0 0 0 .72.72c.78.55 1.88.55 4.08.55", width = 1.5f)
            svgFill("M21.05 4.08c.24.92.37 1.38.16 1.74s-.67.48-1.6.72l-1.42.37c-1.49.39-2.23.58-2.63.17c-.41-.41-.2-1.15.2-2.64c.14-.51.21-.77.39-.95c.17-.19.42-.27.93-.43l1.4-.45c.94-.3 1.4-.45 1.78-.25s.5.68.76 1.64z", alpha = 0.2f)
            svgStroke("m5.63 10.4l13.86-3.7a4 4 0 0 0 1.1-.39c.36-.25.6-.66.64-1.1c.02-.27-.06-.56-.22-1.15a4 4 0 0 0-.38-1.1a1.5 1.5 0 0 0-1.12-.64c-.25-.02-.55.06-1.14.21L4.51 6.25c-.59.16-.88.24-1.1.38c-.36.26-.6.67-.64 1.12c-.02.25.06.55.22 1.14s.24.88.38 1.1c.26.36.67.6 1.12.64c.25.02.55-.06 1.14-.22M9.4 5.02L8.12 9.5m7.77-6.12L14.6 7.85", width = 1.5f)
        }
    }

    val Tv: ImageVector by lazy {
        icon("Tv") {
            svgStroke("M5.25,6.25 H18.75 A2.5,2.5 0 0 1 21.25,8.75 V16.25 A2.5,2.5 0 0 1 18.75,18.75 H5.25 A2.5,2.5 0 0 1 2.75,16.25 V8.75 A2.5,2.5 0 0 1 5.25,6.25 Z", width = 1.5f)
            svgStroke("M8.25 2.75L12 6.25l3.75-3.5m-7.5 18.5h7.5", width = 1.5f)
        }
    }

    val Anime: ImageVector by lazy {
        icon("Anime") {
            svgFill("M17.813 4.653h.854q2.266.08 3.773 1.574Q23.946 7.72 24 9.987v7.36q-.054 2.266-1.56 3.773c-1.506 1.507-2.262 1.524-3.773 1.56H5.333q-2.266-.054-3.773-1.56C.053 19.614.036 18.858 0 17.347v-7.36q.054-2.267 1.56-3.76t3.773-1.574h.774l-1.174-1.12a1.23 1.23 0 0 1-.373-.906q0-.534.373-.907l.027-.027q.4-.373.92-.373t.92.373L9.653 4.44q.107.106.187.213h4.267a.8.8 0 0 1 .16-.213l2.853-2.747q.4-.373.92-.373c.347 0 .662.151.929.4s.391.551.391.907q0 .532-.373.906zM5.333 7.24q-1.12.027-1.88.773q-.76.748-.786 1.894v7.52q.026 1.146.786 1.893t1.88.773h13.334q1.12-.026 1.88-.773t.786-1.893v-7.52q-.026-1.147-.786-1.894t-1.88-.773zM8 11.107q.56 0 .933.373q.375.374.4.96v1.173q-.025.586-.4.96q-.373.375-.933.374c-.56-.001-.684-.125-.933-.374q-.375-.373-.4-.96V12.44q0-.56.386-.947q.387-.386.947-.386m8 0q.56 0 .933.373q.375.374.4.96v1.173q-.025.586-.4.96q-.373.375-.933.374c-.56-.001-.684-.125-.933-.374q-.375-.373-.4-.96V12.44q.025-.586.4-.96q.373-.373.933-.373")
        }
    }

    val Live: ImageVector by lazy {
        icon("Live") {
            svgStroke("M5.25,9.25 H18.75 A2.5,2.5 0 0 1 21.25,11.75 V16.25 A2.5,2.5 0 0 1 18.75,18.75 H5.25 A2.5,2.5 0 0 1 2.75,16.25 V11.75 A2.5,2.5 0 0 1 5.25,9.25 Z", width = 1.5f)
            svgStroke("m11.02 12.3l2.46 1.4q.52.3 0 .6l-2.46 1.4q-.52.3-.52-.3v-2.8q0-.6.52-.3m-3.77 6.45v2.5m9.5-2.5v2.5M10 6.5a3 3 0 0 1 4 0M8 4.27a6 6 0 0 1 8 0", width = 1.5f)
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
        icon("Download", viewport = 16f) {
            svgStroke("m3.25 13.25h9m-8.5-6.5 4 3.5 4-3.5m-4-5v8.5", width = 1.5f)
        }
    }

    val Downloaded: ImageVector by lazy {
        icon("Downloaded", viewport = 16f) {
            svgStroke("M3.25 11.4v1.05c0 .44.36.8.8.8h7.9c.44 0 .8-.36.8-.8V11.4", width = 1.5f)
            svgStroke("M4.45 6.85L6.95 9.45L12.05 3.65", width = 1.5f)
        }
    }

    val SeeDownloads: ImageVector by lazy {
        icon("SeeDownloads") {
            svgFill("M22.24 13.6c0 2.43 0 3.65-.51 4.56a4 4 0 0 1-1.53 1.53c-.91.51-2.13.51-4.56.51H9.76c-3.77 0-5.66 0-6.83-1.17s-1.17-3.06-1.17-6.83V7.5a3.7 3.7 0 0 1 3.7-3.7h.8c.97 0 1.46 0 1.93.11a4 4 0 0 1 .86.32c.43.21.8.53 1.54 1.17c.75.63 1.12.95 1.55 1.16a4 4 0 0 0 .86.32c.47.11.96.11 1.93.11h.7c2.44 0 3.66 0 4.57.52a4 4 0 0 1 1.53 1.53c.51.9.51 2.12.51 4.56", alpha = 0.2f)
            svgStroke("M4.32 3.93H6.5c.65 0 .97 0 1.28.05a4 4 0 0 1 1.61.63c.26.17.5.4.97.83c.47.44.7.66.97.84a4 4 0 0 0 1.61.63c.3.05.63.05 1.28.05h1.39c2.45 0 3.67 0 4.59.52a4 4 0 0 1 1.51 1.51c.52.92.52 2.14.52 4.6c0 2.44 0 3.66-.52 4.58a4 4 0 0 1-1.51 1.51c-.92.52-2.14.52-4.59.52H9.76c-3.77 0-5.66 0-6.83-1.17s-1.17-3.06-1.17-6.83V6.5a2.56 2.56 0 0 1 2.56-2.56m7.65 6.56v5.83", width = 1.5f)
            svgStroke("m14.94 14.85l-.14.14c-1.33 1.33-2 2-2.83 2s-1.5-.67-2.83-2L9 14.85", width = 1.5f)
        }
    }

    val FilterAdd: ImageVector by lazy {
        icon("FilterAdd") {
            svgFill("M7.22 11.8L2.88 7.45c-.37-.38-.56-.57-.7-.8a2 2 0 0 1-.2-.49c-.07-.25-.07-.52-.07-1.05c0-1.23 0-1.84.26-2.3a2 2 0 0 1 .76-.75C3.39 1.8 4 1.8 5.23 1.8h13.62c1.23 0 1.84 0 2.3.26a2 2 0 0 1 .76.75c.25.46.25 1.07.25 2.3c0 .53 0 .8-.06 1.05a2 2 0 0 1-.2.5c-.14.22-.33.41-.7.79l-4.34 4.33c-.58.58-.86.87-1.02 1.24c-.15.36-.15.77-.15 1.6v2.13c0 .76 0 1.13-.13 1.47l-.12.28a4 4 0 0 1-1.05 1.04c-2.32 1.97-3.49 2.95-4.47 2.71a2 2 0 0 1-.72-.33c-.81-.6-.81-2.12-.81-5.17v-2.14c0-.82 0-1.23-.15-1.6c-.16-.36-.45-.65-1.02-1.23", alpha = 0.2f)
            svgStroke("M22.16 4.66a2.86 2.86 0 0 0-2.85-2.85H4.67a3 3 0 0 0-2.75 2.75v.81a3 3 0 0 0 .79 1.91l.17.18l3.75 3.75c.87.86 1.3 1.3 1.53 1.85s.23 1.16.23 2.39v1.95c0 2.48 0 3.72.56 4.3a2 2 0 0 0 1.3.61c.8.06 1.76-.74 3.65-2.34l.24-.2c.48-.4.71-.6.9-.84a3 3 0 0 0 .6-1.27c.05-.3.05-.6.05-1.23m-1.05-5.8h7.24m-3.62 3.62V7.01", width = 1.5f)
        }
    }

    val FilterBase: ImageVector by lazy {
        icon("FilterBase") {
            svgFill("M7.22 11.8L2.88 7.45c-.37-.38-.56-.57-.7-.8a2 2 0 0 1-.2-.49c-.07-.25-.07-.52-.07-1.05c0-1.23 0-1.84.26-2.3a2 2 0 0 1 .76-.75C3.39 1.8 4 1.8 5.23 1.8h13.62c1.23 0 1.84 0 2.3.26a2 2 0 0 1 .76.75c.25.46.25 1.07.25 2.3c0 .53 0 .8-.06 1.05a2 2 0 0 1-.2.5c-.14.22-.33.41-.7.79l-4.34 4.33c-.58.58-.86.87-1.02 1.24c-.15.36-.15.77-.15 1.6v2.13c0 .76 0 1.13-.13 1.47l-.12.28a4 4 0 0 1-1.05 1.04c-2.32 1.97-3.49 2.95-4.47 2.71a2 2 0 0 1-.72-.33c-.81-.6-.81-2.12-.81-5.17v-2.14c0-.82 0-1.23-.15-1.6c-.16-.36-.45-.65-1.02-1.23", alpha = 0.2f)
            svgStroke("M22.16 4.66a2.86 2.86 0 0 0-2.85-2.85H4.67a3 3 0 0 0-2.75 2.75v.81a3 3 0 0 0 .79 1.91l.17.18l3.75 3.75c.87.86 1.3 1.3 1.53 1.85s.23 1.16.23 2.39v1.95c0 2.48 0 3.72.56 4.3a2 2 0 0 0 1.3.61c.8.06 1.76-.74 3.65-2.34l.24-.2c.48-.4.71-.6.9-.84a3 3 0 0 0 .6-1.27c.05-.3.05-.6.05-1.23", width = 1.5f)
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
        icon("ClosedCaption", viewport = 32f) {
            svgFill("M19 17h6v2h-6zm-8 0h6v2h-6zm-5 0h3v2H6zm16-4h4v2h-4zm-9 0h7v2h-7zm-7 0h5v2H6z")
            svgFill("M17.736 30L16 29l4-7h6a1.997 1.997 0 0 0 2-2V8a1.997 1.997 0 0 0-2-2H6a1.997 1.997 0 0 0-2 2v12a1.997 1.997 0 0 0 2 2h9v2H6a4 4 0 0 1-4-4V8a4 4 0 0 1 4-4h20a4 4 0 0 1 4 4v12a4 4 0 0 1-4 4h-4.835Z")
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
        icon("Tune", viewport = 12f) {
            group(rotate = 90f, pivotX = 6f, pivotY = 6f) {
                svgStroke("M7,7 a1.5,1.5 0 1,0 3,0 a1.5,1.5 0 1,0 -3,0", width = 1.0f, cap = StrokeCap.Butt, join = StrokeJoin.Miter)
                svgStroke("M2,5 a1.5,1.5 0 1,0 3,0 a1.5,1.5 0 1,0 -3,0", width = 1.0f, cap = StrokeCap.Butt, join = StrokeJoin.Miter)
                svgStroke("M3.5.5v1m0 7v3m5-11v3m0 7v1", width = 1.0f)
            }
        }
    }

    val Appearance: ImageVector by lazy {
        icon("Appearance") {
            svgStroke("M12 2.5c-5.25 0-9.5 4.25-9.5 9.5s4.25 9.5 9.5 9.5c1.5 0 2-1 2-2c0-1.5-1-2-1-3.25c0-1 .75-1.75 2-1.75h2c2.5 0 4.5-2 4.5-4.5c0-4.25-4.25-7.5-9.5-7.5Z", width = 1.5f, cap = StrokeCap.Square, join = StrokeJoin.Miter)
            svgStroke("M6.5 12a1 1 0 1 0 2 0a1 1 0 1 0-2 0ZM8 7.5a1 1 0 1 0 2 0a1 1 0 1 0-2 0Zm5-1a1 1 0 1 0 2 0a1 1 0 1 0-2 0Zm3.5 3a1 1 0 1 0 2 0a1 1 0 1 0-2 0Z", width = 1.5f, cap = StrokeCap.Square, join = StrokeJoin.Miter, fillAlpha = 1f)
        }
    }

    val Theme: ImageVector by lazy {
        icon("Theme", viewport = 48f) {
            svgStroke("M18 6a6 6 0 0 0 12 0h5.455L42 15.818l-5.727 4.91V42H11.727V20.727L6 15.818L12.546 6z", width = 4f, cap = StrokeCap.Butt, join = StrokeJoin.Round, fillAlpha = 1f)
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
            svgFill("M21.95 10.605a1.75 1.75 0 0 1-.5.86l-3.3 3.22a.4.4 0 0 0-.08.12a.3.3 0 0 0 0 .14l.78 4.56c.065.336.03.684-.1 1a1.65 1.65 0 0 1-.61.77a1.83 1.83 0 0 1-.92.35h-.13a1.8 1.8 0 0 1-.84-.21l-4.1-2.14a.28.28 0 0 0-.28 0l-4.1 2.15a1.9 1.9 0 0 1-1 .21a1.83 1.83 0 0 1-.93-.35a1.75 1.75 0 0 1-.61-.78a1.8 1.8 0 0 1-.1-1l.78-4.55a.23.23 0 0 0 0-.14a.4.4 0 0 0-.07-.12l-3.3-3.24a1.8 1.8 0 0 1-.49-.85a1.75 1.75 0 0 1 0-1a1.81 1.81 0 0 1 1.49-1.21l4.5-.66a.18.18 0 0 0 .12-.05a.3.3 0 0 0 .09-.11l2.1-4.18c.143-.3.369-.553.65-.73a1.79 1.79 0 0 1 2.57.74l2.08 4.16a.4.4 0 0 0 .1.12a.2.2 0 0 0 .13.05l4.57.66c.332.05.644.192.9.41c.251.217.441.496.55.81c.106.32.124.662.05.99")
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

    fun mediaTypeIcon(type: String?): ImageVector {
        val norm = type?.trim()?.lowercase().orEmpty()
        return when {
            norm.contains("anime") || norm.contains("ova") || norm.contains("ona") -> Anime
            norm.contains("live") || norm.contains("tv_channel") -> Live
            norm.contains("tv") || norm.contains("series") || norm.contains("show") || norm.contains("drama") || norm.contains("cartoon") -> Tv
            else -> Movie
        }
    }
}

@Composable
fun FilterActionIcon(
    activeCount: Int,
    tint: Color,
    modifier: Modifier = Modifier
) {
    if (activeCount <= 0) {
        Icon(
            imageVector = AppIcons.FilterAdd,
            contentDescription = "Filter",
            tint = tint,
            modifier = modifier
        )
    } else {
        Box(modifier = modifier, contentAlignment = Alignment.Center) {
            Icon(
                imageVector = AppIcons.FilterBase,
                contentDescription = "Filters ($activeCount)",
                tint = tint,
                modifier = Modifier.fillMaxSize()
            )
            Text(
                text = if (activeCount > 9) "9+" else activeCount.toString(),
                color = tint,
                fontSize = if (activeCount > 9) 8.5.sp else 10.sp,
                fontWeight = FontWeight.ExtraBold,
                lineHeight = 10.sp,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = 1.dp, y = 1.dp)
            )
        }
    }
}


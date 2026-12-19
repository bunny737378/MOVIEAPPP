package wot.kairo.player.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.group
import androidx.compose.ui.unit.dp

/**
 * Tail-less player glyphs and exact custom SVGs shared across player controls,
 * portrait bottom sheets, and landscape drawers.
 */
internal object PlayerIcons {
    private val white = SolidColor(Color.White)

    private fun filled(
        name: String,
        viewport: Float = 24f,
        vararg paths: String
    ): ImageVector = ImageVector.Builder(name, 24.dp, 24.dp, viewport, viewport).apply {
        paths.forEach { data ->
            addPath(
                pathData = PathParser().parsePathString(data).toNodes(),
                fill = white
            )
        }
    }.build()

    private fun outlined(
        name: String,
        vararg paths: String,
        viewport: Float = 24f,
        width: Float = 1.8f,
        cap: StrokeCap = StrokeCap.Round,
        join: StrokeJoin = StrokeJoin.Round
    ): ImageVector = ImageVector.Builder(name, 24.dp, 24.dp, viewport, viewport).apply {
        paths.forEach { data ->
            addPath(
                pathData = PathParser().parsePathString(data).toNodes(),
                fill = null,
                stroke = white,
                strokeLineWidth = width,
                strokeLineCap = cap,
                strokeLineJoin = join
            )
        }
    }.build()

    private val replayPath =
        "M12,5V1L7,6L12,11V8C15.31,8 18,10.69 18,14C18,17.31 15.31,20 12,20C8.69,20 6,17.31 6,14H4C4,18.42 7.58,22 12,22C16.42,22 20,18.42 20,14C20,9.58 16.42,5 12,5Z"
    private val forwardPath =
        "M12,5V1L17,6L12,11V8C8.69,8 6,10.69 6,14C6,17.31 8.69,20 12,20C15.31,20 18,17.31 18,14H20C20,18.42 16.42,22 12,22C7.58,22 4,18.42 4,14C4,9.58 7.58,5 12,5Z"

    // Tail-less bold chevrons matching MetaScreen top-left arrow
    val ChevronBack: ImageVector = outlined(
        "snora_back",
        "M15.2,5.2L8.4,12L15.2,18.8",
        width = 3.0f
    )
    val ChevronRight: ImageVector = outlined(
        "snora_forward_arrow",
        "M9.2,6L15.2,12L9.2,18",
        width = 2.1f
    )
    val Close: ImageVector =
        outlined("snora_close", "M6,6L18,18", "M18,6L6,18", width = 2f)
    val Check: ImageVector =
        outlined("snora_check", "M5,12.5L9.5,17L19,7", width = 2f)

    val Play: ImageVector =
        ImageVector.Builder("snora_play", 24.dp, 24.dp, 850.39f, 850.39f).apply {
            addPath(
                pathData = PathParser()
                    .parsePathString("M674.6,424.6L256.9,183.4L256.9,665.8Z")
                    .toNodes(),
                fill = white
            )
        }.build()

    val Pause: ImageVector =
        ImageVector.Builder("snora_pause", 24.dp, 24.dp, 850.39f, 850.39f).apply {
            listOf(
                "M267.01,189.64h99.74v470.26h-99.74z",
                "M463.01,188.79h99.74v470.26h-99.74z"
            ).forEach {
                addPath(
                    pathData = PathParser().parsePathString(it).toNodes(),
                    fill = white
                )
            }
        }.build()

    val Replay10: ImageVector = filled("snora_replay", 24f, replayPath)
    val Forward10: ImageVector = filled("snora_forward", 24f, forwardPath)

    // Exact custom "full screen enter" SVG
    val Fullscreen: ImageVector = outlined(
        "snora_fullscreen_enter",
        "M14 3H20.5C20.77614 3 21 3.22386 21 3.5V10M14 10L20.4 3.6M10 21H3.5C3.22386 21 3 20.77614 3 20.5V14M10 14L3.6 20.4",
        width = 2f
    )
    val FullscreenExit: ImageVector = outlined(
        "snora_fullscreen_exit",
        "M9,4V9H4",
        "M20,9H15V4",
        "M15,20V15H20",
        "M4,15H9V20",
        width = 2f
    )
    val Lock: ImageVector = outlined(
        "snora_lock",
        "M7,10V8A5,5 0,0 1,17,8V10",
        "M5.5,10.5H18.5V20H5.5V10.5Z",
        "M12,14V17",
        width = 1.8f
    )
    val LockOpen: ImageVector = outlined(
        "snora_unlock",
        "M7,10V8A5,5 0,0 1,16.5,5.5",
        "M5.5,10.5H18.5V20H5.5V10.5Z",
        "M12,14V17",
        width = 1.8f
    )

    // Exact custom "Adjust" SVG rotated 90 degrees
    val Tune: ImageVector = ImageVector.Builder("snora_tune", 24.dp, 24.dp, 12f, 12f).apply {
        group(rotate = 90f, pivotX = 6f, pivotY = 6f) {
            addPath(
                pathData = PathParser().parsePathString("M7,7 a1.5,1.5 0 1,0 3,0 a1.5,1.5 0 1,0 -3,0").toNodes(),
                fill = null,
                stroke = white,
                strokeLineWidth = 1f
            )
            addPath(
                pathData = PathParser().parsePathString("M2,5 a1.5,1.5 0 1,0 3,0 a1.5,1.5 0 1,0 -3,0").toNodes(),
                fill = null,
                stroke = white,
                strokeLineWidth = 1f
            )
            addPath(
                pathData = PathParser().parsePathString("M3.5.5v1m0 7v3m5-11v3m0 7v1").toNodes(),
                fill = null,
                stroke = white,
                strokeLineWidth = 1f,
                strokeLineCap = StrokeCap.Round
            )
        }
    }.build()

    val Movie: ImageVector = ImageVector.Builder("snora_movie", 24.dp, 24.dp, 24f, 24f).apply {
        addPath(
            pathData = PathParser().parsePathString("M8.02 21.34h7.96c2.2 0 3.3 0 4.08-.55a3 3 0 0 0 .72-.72c.55-.78.55-1.88.55-4.08s0-3.3-.55-4.08a3 3 0 0 0-.72-.72c-.78-.55-1.88-.55-4.08-.55H8.02c-2.2 0-3.3 0-4.08.55a3 3 0 0 0-.72.72c-.55.78-.55 1.88-.55 4.08s0 3.3.55 4.08a3 3 0 0 0 .72.72c.78.55 1.88.55 4.08.55").toNodes(),
            fill = null,
            stroke = white,
            strokeLineWidth = 1.6f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        )
        addPath(
            pathData = PathParser().parsePathString("m5.63 10.4l13.86-3.7a4 4 0 0 0 1.1-.39c.36-.25.6-.66.64-1.1c.02-.27-.06-.56-.22-1.15a4 4 0 0 0-.38-1.1a1.5 1.5 0 0 0-1.12-.64c-.25-.02-.55.06-1.14.21L4.51 6.25c-.59.16-.88.24-1.1.38c-.36.26-.6.67-.64 1.12c-.02.25.06.55.22 1.14s.24.88.38 1.1c.26.36.67.6 1.12.64c.25.02.55-.06 1.14-.22M9.4 5.02L8.12 9.5m7.77-6.12L14.6 7.85").toNodes(),
            fill = null,
            stroke = white,
            strokeLineWidth = 1.6f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        )
    }.build()

    val Tv: ImageVector = outlined(
        "snora_tv",
        "M5.25,6.25 H18.75 A2.5,2.5 0 0 1 21.25,8.75 V16.25 A2.5,2.5 0 0 1 18.75,18.75 H5.25 A2.5,2.5 0 0 1 2.75,16.25 V8.75 A2.5,2.5 0 0 1 5.25,6.25 Z",
        "M8.25 2.75L12 6.25l3.75-3.5m-7.5 18.5h7.5",
        width = 1.6f
    )

    val Anime: ImageVector = filled(
        "snora_anime",
        24f,
        "M17.813 4.653h.854q2.266.08 3.773 1.574Q23.946 7.72 24 9.987v7.36q-.054 2.266-1.56 3.773c-1.506 1.507-2.262 1.524-3.773 1.56H5.333q-2.266-.054-3.773-1.56C.053 19.614.036 18.858 0 17.347v-7.36q.054-2.267 1.56-3.76t3.773-1.574h.774l-1.174-1.12a1.23 1.23 0 0 1-.373-.906q0-.534.373-.907l.027-.027q.4-.373.92-.373t.92.373L9.653 4.44q.107.106.187.213h4.267a.8.8 0 0 1 .16-.213l2.853-2.747q.4-.373.92-.373c.347 0 .662.151.929.4s.391.551.391.907q0 .532-.373.906zM5.333 7.24q-1.12.027-1.88.773q-.76.748-.786 1.894v7.52q.026 1.146.786 1.893t1.88.773h13.334q1.12-.026 1.88-.773t.786-1.893v-7.52q-.026-1.147-.786-1.894t-1.88-.773zM8 11.107q.56 0 .933.373q.375.374.4.96v1.173q-.025.586-.4.96q-.373.375-.933.374c-.56-.001-.684-.125-.933-.374q-.375-.373-.4-.96V12.44q0-.56.386-.947q.387-.386.947-.386m8 0q.56 0 .933.373q.375.374.4.96v1.173q-.025.586-.4.96q-.373.375-.933.374c-.56-.001-.684-.125-.933-.374q-.375-.373-.4-.96V12.44q.025-.586.4-.96q.373-.373.933-.373"
    )

    val Live: ImageVector = outlined(
        "snora_live",
        "M5.25,9.25 H18.75 A2.5,2.5 0 0 1 21.25,11.75 V16.25 A2.5,2.5 0 0 1 18.75,18.75 H5.25 A2.5,2.5 0 0 1 2.75,16.25 V11.75 A2.5,2.5 0 0 1 5.25,9.25 Z",
        "m11.02 12.3l2.46 1.4q.52.3 0 .6l-2.46 1.4q-.52.3-.52-.3v-2.8q0-.6.52-.3m-3.77 6.45v2.5m9.5-2.5v2.5M10 6.5a3 3 0 0 1 4 0M8 4.27a6 6 0 0 1 8 0",
        width = 1.6f
    )

    val SyncClock: ImageVector = outlined(
        "snora_sync_clock",
        "M12,7V12L15.2,14",
        "M12,4A8,8 0 1,1 5.6,7.2",
        "M5.2,4.4V7.6H8.4",
        width = 1.8f
    )

    // Exact custom "caption" SVG
    val SubtitlesOn: ImageVector = filled(
        "snora_captions",
        32f,
        "M19 17h6v2h-6zm-8 0h6v2h-6zm-5 0h3v2H6zm16-4h4v2h-4zm-9 0h7v2h-7zm-7 0h5v2H6z",
        "M17.736 30L16 29l4-7h6a1.997 1.997 0 0 0 2-2V8a1.997 1.997 0 0 0-2-2H6a1.997 1.997 0 0 0-2 2v12a1.997 1.997 0 0 0 2 2h9v2H6a4 4 0 0 1-4-4V8a4 4 0 0 1 4-4h20a4 4 0 0 1 4 4v12a4 4 0 0 1-4 4h-4.835Z"
    )
    val SubtitlesOff: ImageVector = ImageVector.Builder("snora_captions_off", 24.dp, 24.dp, 32f, 32f).apply {
        addPath(
            pathData = PathParser().parsePathString("M19 17h6v2h-6zm-8 0h6v2h-6zm-5 0h3v2H6zm16-4h4v2h-4zm-9 0h7v2h-7zm-7 0h5v2H6z").toNodes(),
            fill = white
        )
        addPath(
            pathData = PathParser().parsePathString("M17.736 30L16 29l4-7h6a1.997 1.997 0 0 0 2-2V8a1.997 1.997 0 0 0-2-2H6a1.997 1.997 0 0 0-2 2v12a1.997 1.997 0 0 0 2 2h9v2H6a4 4 0 0 1-4-4V8a4 4 0 0 1 4-4h20a4 4 0 0 1 4 4v12a4 4 0 0 1-4 4h-4.835Z").toNodes(),
            fill = white
        )
        addPath(
            pathData = PathParser().parsePathString("M4.5,4.5L27.5,27.5").toNodes(),
            fill = null,
            stroke = white,
            strokeLineWidth = 2.4f,
            strokeLineCap = StrokeCap.Round
        )
    }.build()

    val AspectRatio: ImageVector = outlined(
        "snora_aspect_ratio",
        "M3.5,5.5H20.5V18.5H3.5V5.5Z",
        "M7.5,12H16.5",
        "M7.5,12L9.5,10",
        "M7.5,12L9.5,14",
        "M16.5,12L14.5,10",
        "M16.5,12L14.5,14"
    )
    val Brightness: ImageVector = outlined(
        "snora_brightness",
        "M12,7A5,5 0,1 0,12 17A5,5 0,1 0,12 7Z",
        "M12,2V4",
        "M12,20V22",
        "M2,12H4",
        "M20,12H22",
        "M4.9,4.9L6.3,6.3",
        "M17.7,17.7L19.1,19.1",
        "M19.1,4.9L17.7,6.3",
        "M6.3,17.7L4.9,19.1"
    )

    // Upgraded speaker icons + audio boost icon for gesture HUD
    val VolumeUp: ImageVector = ImageVector.Builder("snora_volume_up", 24.dp, 24.dp, 24f, 24f).apply {
        addPath(
            pathData = PathParser().parsePathString("M11 5L6 9H2v6h4l5 4V5z").toNodes(),
            fill = white
        )
        addPath(
            pathData = PathParser().parsePathString("M15.54 8.46a5 5 0 0 1 0 7.07M19.07 4.93a10 10 0 0 1 0 14.14").toNodes(),
            fill = null,
            stroke = white,
            strokeLineWidth = 1.9f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        )
    }.build()

    val VolumeBoost: ImageVector = ImageVector.Builder("snora_volume_boost", 24.dp, 24.dp, 24f, 24f).apply {
        addPath(
            pathData = PathParser().parsePathString("M10.5 5.2L5.8 9H2v6h3.8l4.7 3.8V5.2z").toNodes(),
            fill = white
        )
        addPath(
            pathData = PathParser().parsePathString("M14.2 8.7a4.6 4.6 0 0 1 0 6.6M18.8 9.2v5.6M16 12h5.6").toNodes(),
            fill = null,
            stroke = white,
            strokeLineWidth = 2.0f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        )
    }.build()

    val VolumeOff: ImageVector = ImageVector.Builder("snora_volume_off", 24.dp, 24.dp, 24f, 24f).apply {
        addPath(
            pathData = PathParser().parsePathString("M11 5L6 9H2v6h4l5 4V5z").toNodes(),
            fill = white
        )
        addPath(
            pathData = PathParser().parsePathString("M22 9l-6 6M16 9l6 6").toNodes(),
            fill = null,
            stroke = white,
            strokeLineWidth = 1.9f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        )
    }.build()

    val Episodes: ImageVector = filled(
        "snora_chapters",
        24f,
        "M4,5H6V7H4V5M8,5H20V7H8V5M4,11H6V13H4V11M8,11H20V13H8V11M4,17H6V19H4V17M8,17H20V19H8V17Z"
    )
    val Servers: ImageVector =
        outlined("snora_folder", "M3.5,6.5V18.5H20.5V8.5H12L10,6.5H3.5Z")

    val Refresh: ImageVector = Replay10

    // Exact custom "Quality" SVG
    val Quality: ImageVector = outlined(
        "snora_quality",
        "M5.25,9.25 H18.75 A2.5,2.5 0 0 1 21.25,11.75 V16.25 A2.5,2.5 0 0 1 18.75,18.75 H5.25 A2.5,2.5 0 0 1 2.75,16.25 V11.75 A2.5,2.5 0 0 1 5.25,9.25 Z",
        "m11.02 12.3l2.46 1.4q.52.3 0 .6l-2.46 1.4q-.52.3-.52-.3v-2.8q0-.6.52-.3m-3.77 6.45v2.5m9.5-2.5v2.5M10 6.5a3 3 0 0 1 4 0M8 4.27a6 6 0 0 1 8 0",
        width = 1.5f
    )

    // Exact custom "Audio wave" SVG
    val Audio: ImageVector = outlined(
        "snora_audio_wave",
        "M3.75 10.5v3m2.75-6v9m5.5-8v7M17.5 7v10m2.75-7v4m-11-9.25v14.5m5.5-15.5v16.5",
        width = 1.5f
    )

    // Exact custom "speed" SVG
    val Speed: ImageVector = filled(
        "snora_speed",
        24f,
        "m20.38 8.57l-1.23 1.85a8 8 0 0 1-.22 7.58H5.07A8 8 0 0 1 15.58 6.85l1.85-1.23A10 10 0 0 0 3.35 19a2 2 0 0 0 1.72 1h13.85a2 2 0 0 0 1.74-1a10 10 0 0 0-.27-10.44z",
        "M10.59 15.41a2 2 0 0 0 2.83 0l5.66-8.49l-8.49 5.66a2 2 0 0 0 0 2.83"
    )

    val Search: ImageVector = outlined(
        "snora_search",
        "M10.5,4 A6.5,6.5 0 1,0 10.5,17 A6.5,6.5 0 1,0 10.5,4 Z",
        "M15.4,15.4 L20,20",
        width = 2f
    )

    val ImportFile: ImageVector = outlined(
        "snora_import_file",
        "M14,3 H7 A2,2 0 0,0 5,5 V19 A2,2 0 0,0 7,21 H17 A2,2 0 0,0 19,19 V8 Z",
        "M14,3 V8 H19",
        "M12,17 V11",
        "M9.5,13.5 L12,11 L14.5,13.5",
        width = 1.8f
    )

    val ClosedCaption: ImageVector = filled(
        "snora_cc_badge",
        24f,
        "M19,4H5C3.89,4 3,4.9 3,6V18A2,2 0 0,0 5,20H19A2,2 0 0,0 21,18V6C21,4.9 20.1,4 19,4M11,11H9.5V10.5H7.5V13.5H9.5V13H11V14A1,1 0 0,1 10,15H7A1,1 0 0,1 6,14V10A1,1 0 0,1 7,9H10A1,1 0 0,1 11,10V11M18,11H16.5V10.5H14.5V13.5H16.5V13H18V14A1,1 0 0,1 17,15H14A1,1 0 0,1 13,14V10A1,1 0 0,1 14,9H17A1,1 0 0,1 18,10V11Z"
    )

    val Mic: ImageVector = filled(
        "snora_mic_badge",
        24f,
        "M12,14A3,3 0 0,0 15,11V5A3,3 0 0,0 12,2A3,3 0 0,0 9,5V11A3,3 0 0,0 12,14M17.3,11C17.3,14 14.76,16.1 12,16.1C9.24,16.1 6.7,14 6.7,11H5C5,14.41 7.72,17.23 11,17.72V21H13V17.72C16.28,17.23 19,14.41 19,11H17.3Z"
    )

    val Downloaded: ImageVector = filled(
        "snora_downloaded",
        24f,
        "M9,16.17L4.83,12L3.41,13.41L9,19L21,7L19.59,5.59L9,16.17Z"
    )

    val PictureInPicture: ImageVector = outlined(
        "snora_pip",
        "M3.5,5.5H20.5V18.5H3.5V5.5Z",
        "M12.5,11.5H18.5V16H12.5V11.5Z",
        width = 1.8f
    )

    val Chapters: ImageVector = outlined(
        "snora_chapters_outline",
        "M4,6.5H20",
        "M4,12H14",
        "M4,17.5H11",
        "M16,12L20,14.8L16,17.5",
        width = 1.8f
    )

    val SkipNext: ImageVector = filled(
        "snora_skip_forward",
        24f,
        "M4,18L12.5,12L4,6V18Z",
        "M13,18L21.5,12L13,6V18Z"
    )
}
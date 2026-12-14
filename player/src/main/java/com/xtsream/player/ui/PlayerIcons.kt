package com.xtsream.player.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/**
 * Classic SNORA-shaped player glyphs. Kept as ImageVectors so existing controls,
 * drawers, and portrait menus can use the same icons without changing playback setup.
 */
internal object PlayerIcons {
    private val white = SolidColor(Color.White)

    private fun filled(name: String, vararg paths: String): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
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
        width: Float = 1.8f
    ): ImageVector = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
        paths.forEach { data ->
            addPath(
                pathData = PathParser().parsePathString(data).toNodes(),
                fill = null,
                stroke = white,
                strokeLineWidth = width,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            )
        }
    }.build()

    private val replayPath =
        "M12,5V1L7,6L12,11V8C15.31,8 18,10.69 18,14C18,17.31 15.31,20 12,20C8.69,20 6,17.31 6,14H4C4,18.42 7.58,22 12,22C16.42,22 20,18.42 20,14C20,9.58 16.42,5 12,5Z"
    private val forwardPath =
        "M12,5V1L17,6L12,11V8C8.69,8 6,10.69 6,14C6,17.31 8.69,20 12,20C15.31,20 18,17.31 18,14H20C20,18.42 16.42,22 12,22C7.58,22 4,18.42 4,14C4,9.58 7.58,5 12,5Z"

    val ChevronBack: ImageVector =
        filled("snora_back", "M20,11H7.83L13.42,5.41L12,4L4,12L12,20L13.42,18.59L7.83,13H20V11Z")
    val ChevronRight: ImageVector =
        filled("snora_forward_arrow", "M4,11H16.17L10.58,5.41L12,4L20,12L12,20L10.58,18.59L16.17,13H4V11Z")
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

    val Replay10: ImageVector = filled("snora_replay", replayPath)
    val Forward10: ImageVector = filled("snora_forward", forwardPath)

    val Fullscreen: ImageVector = outlined(
        "snora_fullscreen_enter",
        "M4,9V4H9",
        "M15,4H20V9",
        "M20,15V20H15",
        "M9,20H4V15",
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

    val Tune: ImageVector = outlined(
        "snora_tune",
        "M4,17A8,8 0,1 1,20 17",
        "M12,13L16,8",
        "M5.5,17H18.5",
        width = 1.8f
    )
    val SubtitlesOn: ImageVector = outlined(
        "snora_captions",
        "M4,5.5H20V18.5H4V5.5Z",
        "M7.5,10H16.5",
        "M7.5,14H13.5"
    )
    val SubtitlesOff: ImageVector = outlined(
        "snora_captions_off",
        "M4,5.5H20V18.5H4V5.5Z",
        "M7.5,10H16.5",
        "M7.5,14H13.5",
        "M4,4L20,20",
        width = 1.8f
    )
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

    val VolumeUp: ImageVector = filled(
        "snora_volume",
        "M3,9V15H7L12,19V5L7,9H3Z",
        "M15.5,8.5A5,5 0,0 1,15.5 15.5",
        "M18,6A8.5,8.5 0,0 1,18 18"
    )
    val VolumeOff: ImageVector = filled(
        "snora_volume_off",
        "M3,9V15H7L12,19V5L7,9H3Z",
        "M16,9L21,15",
        "M21,9L16,15"
    )

    val Episodes: ImageVector = filled(
        "snora_chapters",
        "M4,5H6V7H4V5M8,5H20V7H8V5M4,11H6V13H4V11M8,11H20V13H8V11M4,17H6V19H4V17M8,17H20V19H8V17Z"
    )
    val Servers: ImageVector =
        outlined("snora_folder", "M3.5,6.5V18.5H20.5V8.5H12L10,6.5H3.5Z")

    val Refresh: ImageVector = Replay10
    val Quality: ImageVector = AspectRatio
    val Audio: ImageVector = VolumeUp
    val Speed: ImageVector = Tune
}
package wot.kairo.app.data

import android.content.Context
import android.hardware.display.DisplayManager
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.os.Build
import android.util.DisplayMetrics
import android.view.Display
import android.view.WindowManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

data class DeviceVideoCapabilities(
    val displayShortSidePx: Int = 1080,
    val codecMaxHeightPx: Int = 1080,
    val recommendedMaxHeightPx: Int = 1080,
    val supportedQualities: List<Int> = listOf(1080, 720, 480, 360),
    val codecSummary: String = "AVC / HEVC"
)

object DeviceCapabilityHelper {
    private val STANDARD_HEIGHTS = listOf(2160, 1440, 1080, 720, 480, 360)

    @Volatile
    private var initialized = false

    private val _capabilities = MutableStateFlow(DeviceVideoCapabilities())
    val capabilities: StateFlow<DeviceVideoCapabilities> = _capabilities.asStateFlow()

    suspend fun warmUp(context: Context) {
        if (initialized) return
        val appCtx = context.applicationContext
        val computed = withContext(Dispatchers.Default) {
            detectCapabilities(appCtx)
        }
        _capabilities.value = computed
        initialized = true
    }

    fun init(context: Context) {
        if (initialized) return
        _capabilities.value = detectCapabilities(context.applicationContext)
        initialized = true
    }

    fun qualityLabelForHeight(height: Int): String = when (height) {
        0 -> "All"
        2160 -> "4K (2160p)"
        else -> "${height}p"
    }

    private fun detectCapabilities(context: Context): DeviceVideoCapabilities {
        val displayShort = detectDisplayShortSide(context)
        val (codecMax, codecsFound) = detectCodecMaxVideoHeight()
        val effectiveCap = minOf(displayShort.coerceAtLeast(360), codecMax.coerceAtLeast(360))
        val snappedMax = STANDARD_HEIGHTS.firstOrNull { effectiveCap >= it } ?: 480
        val ladder = STANDARD_HEIGHTS.filter { it <= snappedMax }.ifEmpty { listOf(720, 480, 360) }
        val summary = buildString {
            append(qualityLabelForHeight(snappedMax))
            if (codecsFound.isNotEmpty()) {
                append(" · ")
                append(codecsFound.joinToString("/"))
            }
        }
        return DeviceVideoCapabilities(
            displayShortSidePx = displayShort,
            codecMaxHeightPx = codecMax,
            recommendedMaxHeightPx = snappedMax,
            supportedQualities = ladder,
            codecSummary = summary
        )
    }

    @Suppress("DEPRECATION")
    private fun detectDisplayShortSide(context: Context): Int {
        return runCatching {
            val dm = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
            val display = dm?.getDisplay(Display.DEFAULT_DISPLAY)
            var bestShortSide = 0

            if (display != null) {
                display.supportedModes.forEach { mode ->
                    val shortSide = minOf(mode.physicalWidth, mode.physicalHeight)
                    if (shortSide > bestShortSide) bestShortSide = shortSide
                }
                val activeShort = minOf(display.mode.physicalWidth, display.mode.physicalHeight)
                if (activeShort > bestShortSide) bestShortSide = activeShort
            }

            if (bestShortSide <= 0) {
                val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && wm != null) {
                    val b = wm.maximumWindowMetrics.bounds
                    bestShortSide = minOf(b.width(), b.height())
                } else if (wm != null) {
                    val metrics = DisplayMetrics()
                    wm.defaultDisplay.getRealMetrics(metrics)
                    bestShortSide = minOf(metrics.widthPixels, metrics.heightPixels)
                }
            }
            bestShortSide.takeIf { it > 0 } ?: 1080
        }.getOrDefault(1080)
    }

    private fun detectCodecMaxVideoHeight(): Pair<Int, List<String>> {
        return runCatching {
            val targetMimes = mapOf(
                "video/avc" to "H.264",
                "video/hevc" to "HEVC",
                "video/x-vnd.on2.vp9" to "VP9",
                "video/av01" to "AV1"
            )
            var highestHeight = 0
            val foundLabels = linkedSetOf<String>()

            val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
            for (info in list.codecInfos) {
                if (info.isEncoder) continue
                for (type in info.supportedTypes) {
                    val normalized = type.lowercase()
                    val label = targetMimes[normalized] ?: continue
                    val caps = runCatching { info.getCapabilitiesForType(type) }.getOrNull() ?: continue
                    val videoCaps = caps.videoCapabilities ?: continue
                    foundLabels.add(label)

                    val maxH = when {
                        videoCaps.isSizeSupported(3840, 2160) -> 2160
                        videoCaps.isSizeSupported(2560, 1440) -> 1440
                        videoCaps.isSizeSupported(1920, 1080) -> 1080
                        videoCaps.isSizeSupported(1280, 720) -> 720
                        else -> videoCaps.supportedHeights.upper.coerceAtMost(2160)
                    }
                    if (maxH > highestHeight) highestHeight = maxH
                }
            }

            val resolvedMax = highestHeight.takeIf { it > 0 } ?: 1080
            resolvedMax to foundLabels.take(3)
        }.getOrDefault(1080 to listOf("H.264"))
    }
}

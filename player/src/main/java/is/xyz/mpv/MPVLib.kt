package `is`.xyz.mpv

import android.content.Context
import android.graphics.Bitmap
import android.view.Surface
import java.util.concurrent.CopyOnWriteArrayList

@Suppress("unused")
object MPVLib {
    private val observers = CopyOnWriteArrayList<EventObserver>()
    @Volatile
    private var librariesLoaded = false
    @Volatile
    private var loadAttempted = false

    fun ensureLoaded(): Boolean {
        if (librariesLoaded) return true
        if (loadAttempted) return librariesLoaded
        synchronized(this) {
            if (librariesLoaded) return true
            loadAttempted = true
            librariesLoaded = runCatching {
                val deps = listOf(
                    "c++_shared",
                    "avutil",
                    "swresample",
                    "avcodec",
                    "avformat",
                    "swscale",
                    "avfilter",
                    "avdevice",
                    "placebo",
                    "mpv"
                )
                deps.forEach { lib ->
                    runCatching { System.loadLibrary(lib) }
                }
                System.loadLibrary("player")
                true
            }.getOrDefault(false)
            return librariesLoaded
        }
    }

    external fun create(appctx: Context)
    external fun init()
    external fun destroy()
    external fun attachSurface(surface: Surface)
    external fun detachSurface()

    external fun command(cmd: Array<out String>)

    external fun setOptionString(name: String, value: String): Int

    external fun grabThumbnail(dimension: Int): Bitmap?

    external fun getPropertyInt(property: String): Int?
    external fun setPropertyInt(property: String, value: Int)
    external fun getPropertyDouble(property: String): Double?
    external fun setPropertyDouble(property: String, value: Double)
    external fun getPropertyBoolean(property: String): Boolean?
    external fun setPropertyBoolean(property: String, value: Boolean)
    external fun getPropertyString(property: String): String?
    external fun setPropertyString(property: String, value: String)

    external fun observeProperty(property: String, format: Int)

    fun addObserver(o: EventObserver) {
        observers.addIfAbsent(o)
    }

    fun removeObserver(o: EventObserver) {
        observers.remove(o)
    }

    @JvmStatic
    fun eventProperty(property: String, value: Long) {
        for (o in observers) o.eventProperty(property, value)
    }

    @JvmStatic
    fun eventProperty(property: String, value: Boolean) {
        for (o in observers) o.eventProperty(property, value)
    }

    @JvmStatic
    fun eventProperty(property: String, value: Double) {
        for (o in observers) o.eventProperty(property, value)
    }

    @JvmStatic
    fun eventProperty(property: String, value: String) {
        for (o in observers) o.eventProperty(property, value)
    }

    @JvmStatic
    fun eventProperty(property: String) {
        for (o in observers) o.eventProperty(property)
    }

    @JvmStatic
    fun event(eventId: Int) {
        for (o in observers) o.event(eventId)
    }

    @JvmStatic
    fun logMessage(prefix: String, level: Int, text: String) {
        for (o in observers) o.eventLogMessage(prefix, level, text)
    }

    interface EventObserver {
        fun eventProperty(property: String) {}
        fun eventProperty(property: String, value: Long) {}
        fun eventProperty(property: String, value: Boolean) {}
        fun eventProperty(property: String, value: Double) {}
        fun eventProperty(property: String, value: String) {}
        fun event(eventId: Int) {}
        fun eventLogMessage(prefix: String, level: Int, text: String) {}
    }

    object MpvFormat {
        const val MPV_FORMAT_NONE = 0
        const val MPV_FORMAT_STRING = 1
        const val MPV_FORMAT_OSD_STRING = 2
        const val MPV_FORMAT_FLAG = 3
        const val MPV_FORMAT_INT64 = 4
        const val MPV_FORMAT_DOUBLE = 5
        const val MPV_FORMAT_NODE = 6
        const val MPV_FORMAT_NODE_ARRAY = 7
        const val MPV_FORMAT_NODE_MAP = 8
        const val MPV_FORMAT_BYTE_ARRAY = 9
    }

    object MpvEvent {
        const val MPV_EVENT_NONE = 0
        const val MPV_EVENT_SHUTDOWN = 1
        const val MPV_EVENT_LOG_MESSAGE = 2
        const val MPV_EVENT_GET_PROPERTY_REPLY = 3
        const val MPV_EVENT_SET_PROPERTY_REPLY = 4
        const val MPV_EVENT_COMMAND_REPLY = 5
        const val MPV_EVENT_START_FILE = 6
        const val MPV_EVENT_END_FILE = 7
        const val MPV_EVENT_FILE_LOADED = 8
        const val MPV_EVENT_IDLE = 11
        const val MPV_EVENT_TICK = 14
        const val MPV_EVENT_VIDEO_RECONFIG = 17
        const val MPV_EVENT_AUDIO_RECONFIG = 18
        const val MPV_EVENT_SEEK = 20
        const val MPV_EVENT_PLAYBACK_RESTART = 21
        const val MPV_EVENT_PROPERTY_CHANGE = 22
    }
}

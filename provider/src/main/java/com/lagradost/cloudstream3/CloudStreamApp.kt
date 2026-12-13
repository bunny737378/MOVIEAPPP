package com.lagradost.cloudstream3

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.Build
import androidx.fragment.app.Fragment
import coil3.ImageLoader
import coil3.PlatformContext
import android.os.Bundle
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import com.lagradost.api.setContext
import com.lagradost.cloudstream3.network.initClient
import com.lagradost.cloudstream3.plugins.PluginManager
import com.lagradost.cloudstream3.utils.AppDebug
import com.lagradost.cloudstream3.utils.DataStore.getKey
import com.lagradost.cloudstream3.utils.DataStore.getKeys
import com.lagradost.cloudstream3.utils.DataStore.removeKey
import com.lagradost.cloudstream3.utils.DataStore.removeKeys
import com.lagradost.cloudstream3.utils.DataStore.setKey
import com.xtsream.provider.BuildConfig
import okio.Path.Companion.toOkioPath
import java.io.File
import java.io.FileNotFoundException
import java.io.PrintStream
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicInteger
import kotlin.system.exitProcess

class ExceptionHandler(
    val errorFile: File,
    val onError: (() -> Unit)
) : Thread.UncaughtExceptionHandler {

    override fun uncaughtException(thread: Thread, error: Throwable) {
        try {
            val threadId = if (Build.VERSION.SDK_INT >= 36) {
                thread.threadId()
            } else {
                @Suppress("DEPRECATION")
                thread.id
            }

            PrintStream(errorFile).use { ps ->
                ps.println("Currently loading extension: ${PluginManager.currentlyLoading ?: "none"}")
                ps.println("Fatal exception on thread ${thread.name} ($threadId)")
                error.printStackTrace(ps)
            }
        } catch (_: FileNotFoundException) {
        }
        try {
            onError()
        } catch (_: Exception) {
        }
        exitProcess(1)
    }
}

class CloudStreamApp : Application(), SingletonImageLoader.Factory {

    private val startedActivities = AtomicInteger(0)

    @OptIn(UnsafeSSL::class)
    override fun onCreate() {
        super.onCreate()
        context = this
        runCatching { app.initClient(this) }
        runCatching { insecureApp.initClient(this, ignoreSSL = true) }
        AppDebug.isDebug = BuildConfig.DEBUG

        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
            override fun onActivityStarted(activity: Activity) {
                val count = startedActivities.incrementAndGet()
                if (count == 1) {
                    onAppVisibilityChanged?.invoke(true)
                }
            }
            override fun onActivityResumed(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivityStopped(activity: Activity) {
                val remaining = startedActivities.decrementAndGet().coerceAtLeast(0)
                startedActivities.set(remaining)
                if (remaining == 0 && !activity.isChangingConfigurations) {
                    onAppVisibilityChanged?.invoke(false)
                }
            }
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })
    }

    override fun attachBaseContext(base: Context?) {
        super.attachBaseContext(base)
        context = base
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader {
        val cacheDir = File(applicationContext.cacheDir, "image_cache").apply { mkdirs() }
        return ImageLoader.Builder(context)
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizePercent(context, 0.18)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.toOkioPath())
                    .maxSizeBytes(64L * 1024L * 1024L) // 64 MiB hard cap
                    .build()
            }
            .build()
    }

    companion object {
        var exceptionHandler: ExceptionHandler? = null

        @Volatile
        var onAppVisibilityChanged: ((isForeground: Boolean) -> Unit)? = null

        fun getImageCacheSizeBytes(context: Context): Long {
            val loaderSize = runCatching { SingletonImageLoader.get(context).diskCache?.size }.getOrNull()
            if (loaderSize != null && loaderSize > 0L) return loaderSize
            val dir = File(context.applicationContext.cacheDir, "image_cache")
            val legacyDir = File(context.applicationContext.cacheDir, "coil3_disk_cache")
            return listOf(dir, legacyDir).sumOf { d ->
                if (d.exists()) d.walkTopDown().filter { it.isFile }.sumOf { it.length() } else 0L
            }
        }

        fun clearImageCache(context: Context): Long {
            val before = getImageCacheSizeBytes(context)
            runCatching {
                val loader = SingletonImageLoader.get(context)
                loader.memoryCache?.clear()
                loader.diskCache?.clear()
            }
            listOf(
                File(context.applicationContext.cacheDir, "image_cache"),
                File(context.applicationContext.cacheDir, "coil3_disk_cache")
            ).forEach { dir ->
                if (dir.exists()) {
                    dir.listFiles()?.forEach { child ->
                        if (child.name != "journal") runCatching { child.deleteRecursively() }
                    }
                }
            }
            return before
        }

        /** Use to get Activity from Context. */
        tailrec fun Context.getActivity(): Activity? {
            return when (this) {
                is Activity -> this
                is ContextWrapper -> baseContext.getActivity()
                else -> null
            }
        }

        private var _context: WeakReference<Context>? = null
        var context
            get() = _context?.get()
            private set(value) {
                _context = WeakReference(value)
                setContext(value)
            }

        fun <T : Any> getKeyClass(path: String, valueType: Class<T>): T? {
            return context?.getKey(path, valueType)
        }

        fun <T : Any> setKeyClass(path: String, value: T) {
            context?.setKey(path, value)
        }

        fun removeKeys(folder: String): Int? {
            return context?.removeKeys(folder)
        }

        fun <T> setKey(path: String, value: T) {
            context?.setKey(path, value)
        }

        fun <T> setKey(folder: String, path: String, value: T) {
            context?.setKey(folder, path, value)
        }

        inline fun <reified T : Any> getKey(path: String, defVal: T?): T? {
            return context?.getKey(path, defVal)
        }

        inline fun <reified T : Any> getKey(path: String): T? {
            return context?.getKey(path)
        }

        inline fun <reified T : Any> getKey(folder: String, path: String): T? {
            return context?.getKey(folder, path)
        }

        inline fun <reified T : Any> getKey(folder: String, path: String, defVal: T?): T? {
            return context?.getKey(folder, path, defVal)
        }

        fun getKeys(folder: String): List<String>? {
            return context?.getKeys(folder)
        }

        fun removeKey(folder: String, path: String) {
            context?.removeKey(folder, path)
        }

        fun removeKey(path: String) {
            context?.removeKey(path)
        }

        /** Open repository/source links externally; media WebView navigation was removed. */
        fun openBrowser(url: String, fallbackWebView: Boolean = false, fragment: Fragment? = null) {
            val ctx = context ?: return
            try {
                ctx.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: android.content.ActivityNotFoundException) {
                CommonActivity.showToast("No browser is available")
            }
        }

        fun openBrowser(url: String, activity: Activity?) { openBrowser(url) }
    }
}

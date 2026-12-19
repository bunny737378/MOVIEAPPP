package com.lagradost.cloudstream3.network

import android.content.Context
import androidx.preference.PreferenceManager
import com.lagradost.cloudstream3.USER_AGENT
import com.lagradost.cloudstream3.mvvm.safe
import com.lagradost.nicehttp.Requests
import com.lagradost.nicehttp.ignoreAllSSLErrors
import wot.kairo.provider.R
import okhttp3.Cache
import okhttp3.ConnectionPool
import okhttp3.Headers
import okhttp3.Headers.Companion.toHeaders
import okhttp3.OkHttpClient
import okhttp3.brotli.BrotliInterceptor
import org.conscrypt.Conscrypt
import java.io.File
import java.security.Security
import java.util.concurrent.TimeUnit

private val clientInitLock = Any()

@Volatile
private var sharedHttpCache: Cache? = null

private fun getOrCreateHttpCache(context: Context): Cache {
    sharedHttpCache?.let { return it }
    return synchronized(clientInitLock) {
        sharedHttpCache ?: Cache(
            directory = File(context.applicationContext.cacheDir, "http_cache"),
            maxSize = 50L * 1024L * 1024L // 50 MiB
        ).also { sharedHttpCache = it }
    }
}

fun getHttpCacheSizeBytes(context: Context): Long {
    val liveSize = runCatching { sharedHttpCache?.size() }.getOrNull()
    if (liveSize != null && liveSize > 0L) return liveSize
    val dir = File(context.applicationContext.cacheDir, "http_cache")
    if (!dir.exists()) return 0L
    return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
}

fun clearSharedHttpCache(context: Context? = null): Long {
    val before: Long = context?.let { getHttpCacheSizeBytes(it) }
        ?: runCatching { sharedHttpCache?.size() ?: 0L }.getOrDefault(0L)
    runCatching { sharedHttpCache?.evictAll() }
    if (context != null) {
        val dir = File(context.applicationContext.cacheDir, "http_cache")
        if (dir.exists()) {
            dir.listFiles()?.forEach { child ->
                if (child.name != "journal") {
                    runCatching { child.deleteRecursively() }
                }
            }
        }
    }
    return before
}

fun removeCachedUrl(url: String) {
    val target = url.trim()
    if (target.isBlank()) return
    runCatching {
        val iter = sharedHttpCache?.urls() ?: return
        while (iter.hasNext()) {
            if (iter.next() == target) {
                iter.remove()
            }
        }
    }
}

fun cancelAllOkHttpTraffic() {
    runCatching {
        com.lagradost.cloudstream3.app.baseClient.dispatcher.cancelAll()
        com.lagradost.cloudstream3.app.baseClient.connectionPool.evictAll()
    }
    runCatching {
        @Suppress("OPT_IN_USAGE")
        val insecure = com.lagradost.cloudstream3.insecureApp.baseClient
        insecure.dispatcher.cancelAll()
        insecure.connectionPool.evictAll()
    }
}

// Backwards compatible constructor, mark as deprecated later
fun Requests.initClient(context: Context) {
    this.baseClient = buildDefaultClient(context, false)
}

/** Only use ignoreSSL if you know what you are doing */
fun Requests.initClient(context: Context, ignoreSSL: Boolean = false) {
    this.baseClient = buildDefaultClient(context, ignoreSSL)
}

// Backwards compatible constructor, mark as deprecated later
fun buildDefaultClient(context: Context): OkHttpClient {
    return buildDefaultClient(context, false)
}

private val conscryptInstalled = java.util.concurrent.atomic.AtomicBoolean(false)

/** Only use ignoreSSL if you know what you are doing */
fun buildDefaultClient(context: Context, ignoreSSL: Boolean = false): OkHttpClient {
    if (conscryptInstalled.compareAndSet(false, true)) {
        safe { Security.insertProviderAt(Conscrypt.newProvider(), 1) }
    }

    val appContext = context.applicationContext
    val settingsManager = PreferenceManager.getDefaultSharedPreferences(appContext)
    val dns = settingsManager.getInt(appContext.getString(R.string.dns_key), 0)

    val builder = OkHttpClient.Builder()
        .followRedirects(true)
        .followSslRedirects(true)
        .retryOnConnectionFailure(true)
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .connectionPool(ConnectionPool(16, 2, TimeUnit.MINUTES))
        .addInterceptor(BrotliInterceptor)
        .addInterceptor(ExtensionCloudflareInterceptor())
        .addNetworkInterceptor { chain ->
            val req = chain.request()
            val response = chain.proceed(req)
            val path = req.url.encodedPath.lowercase()
            val contentType = response.header("Content-Type")?.lowercase().orEmpty()
            val isStreamOrMedia = path.endsWith(".m3u8") ||
                path.endsWith(".ts") ||
                path.endsWith(".mpd") ||
                path.endsWith(".m4s") ||
                path.endsWith(".mp4") ||
                path.endsWith(".mkv") ||
                path.endsWith(".webm") ||
                path.endsWith(".cs3") ||
                contentType.startsWith("video/") ||
                contentType.startsWith("audio/") ||
                contentType.contains("mpegurl") ||
                contentType.contains("dash+xml") ||
                (response.header("Content-Length")?.toLongOrNull() ?: 0L) > 4L * 1024L * 1024L
            if (isStreamOrMedia) {
                response.newBuilder()
                    .header("Cache-Control", "no-store")
                    .removeHeader("Pragma")
                    .build()
            } else {
                response
            }
        }
        .apply {
            if (ignoreSSL) {
                ignoreAllSSLErrors()
            }
        }
        // Share a single DiskLruCache instance across clients to avoid lock/file corruption
        .cache(getOrCreateHttpCache(appContext))
        .apply {
            when (dns) {
                1 -> addGoogleDns()
                2 -> addCloudFlareDns()
                4 -> addAdGuardDns()
                5 -> addDNSWatchDns()
                6 -> addQuad9Dns()
                7 -> addDnsSbDns()
                8 -> addCanadianShieldDns()
            }
        }

    return builder.build()
}

private val DEFAULT_HEADERS = mapOf("User-Agent" to USER_AGENT)

/**
 * Set headers > Set cookies > Default headers > Default Cookies
 */
fun getHeaders(
    headers: Map<String, String>,
    cookie: Map<String, String>
): Headers {
    val merged = LinkedHashMap<String, Pair<String, String>>()
    fun putAllNormalized(source: Map<String, String>) {
        source.forEach { (k, v) ->
            if (k.isNotBlank()) {
                merged[k.lowercase()] = k to v
            }
        }
    }
    putAllNormalized(DEFAULT_HEADERS)
    putAllNormalized(headers)
    if (cookie.isNotEmpty()) {
        val cookieHeader = cookie.entries.joinToString("; ") { "${it.key}=${it.value}" }
        merged["cookie"] = "Cookie" to cookieHeader
    }
    val builder = Headers.Builder()
    merged.values.forEach { (k, v) ->
        runCatching { builder.add(k, v) }
    }
    return builder.build()
}
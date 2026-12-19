package wot.kairo.provider

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import wot.kairo.provider.data.AniSkipClient
import wot.kairo.provider.engine.ExtensionController
import wot.kairo.provider.stremio.StremioClient
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ProviderUnitTests {

    @Test
    fun `stremio id path segment preserves slashes and colons without encoding`() {
        val rawId = "https://addon.notorrent2.workers.dev/tt0409591:1:2"
        val formatted = StremioClient.formatStremioIdPathSegment(rawId)
        assertEquals(rawId, formatted)

        val spaced = StremioClient.formatStremioIdPathSegment("  series/show name:1:2  ")
        assertEquals("series/show%20name:1:2", spaced)
    }

    @Test
    fun `aniskip parser parses valid segments in order and ignores invalid intervals`() {
        val json = """
            {
              "found": true,
              "results": [
                {
                  "skipType": "op",
                  "interval": { "startTime": 85.5, "endTime": 175.5 }
                },
                {
                  "skipType": "ed",
                  "interval": { "startTime": 1200.0, "endTime": 1290.0 }
                },
                {
                  "skipType": "recap",
                  "interval": { "startTime": 0.0, "endTime": 42.25 }
                },
                {
                  "skipType": "mixed-op",
                  "interval": { "startTime": 50.0, "endTime": 40.0 }
                }
              ]
            }
        """.trimIndent()

        val segments = AniSkipClient.parseSkipTimesJson(json)
        assertEquals(3, segments.size)

        assertEquals("recap", segments[0].type)
        assertEquals("Skip Recap", segments[0].label)
        assertEquals(0L, segments[0].startMs)
        assertEquals(42_250L, segments[0].endMs)

        assertEquals("op", segments[1].type)
        assertEquals("Skip Intro", segments[1].label)
        assertEquals(85_500L, segments[1].startMs)
        assertEquals(175_500L, segments[1].endMs)

        assertEquals("ed", segments[2].type)
        assertEquals("Skip Outro", segments[2].label)
        assertEquals(1_200_000L, segments[2].startMs)
        assertEquals(1_290_000L, segments[2].endMs)

        assertTrue(AniSkipClient.parseSkipTimesJson("""{"found":false,"results":[]}""").isEmpty())
        assertTrue(AniSkipClient.parseSkipTimesJson("not-json").isEmpty())
    }

    @Test
    fun `autoClearTempCaches removes stale temp files while keeping persistent assets`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val now = System.currentTimeMillis()
        val staleTime = now - (12L * 60L * 60L * 1000L)

        val httpCacheDir = File(context.cacheDir, "http_cache").apply { mkdirs() }
        val oldEntry = File(httpCacheDir, "old_entry.bin").apply {
            writeText("stale-cache-payload")
            setLastModified(staleTime)
        }
        val freshEntry = File(httpCacheDir, "fresh_entry.bin").apply {
            writeText("fresh-cache-payload")
            setLastModified(now)
        }
        val journalFile = File(httpCacheDir, "journal").apply {
            writeText("libcore.io.DiskLruCache")
            setLastModified(staleTime)
        }
        val strayTemp = File(context.cacheDir, "stray_buffer.tmp").apply {
            writeText("temp-bytes")
            setLastModified(staleTime)
        }
        val pluginIcon = File(File(context.cacheDir, "plugin_icons").apply { mkdirs() }, "icon.png").apply {
            writeText("icon-data")
            setLastModified(staleTime)
        }
        val downloadedPoster = File(File(context.cacheDir, "downloaded_posters").apply { mkdirs() }, "poster.jpg").apply {
            writeText("poster-data")
            setLastModified(staleTime)
        }

        val freed = ExtensionController.autoClearTempCaches(
            context = context,
            maxAgeMs = 6L * 60L * 60L * 1000L
        )

        assertTrue(freed > 0L)
        assertFalse(oldEntry.exists())
        assertFalse(strayTemp.exists())
        assertTrue(freshEntry.exists())
        assertTrue(journalFile.exists())
        assertTrue(pluginIcon.exists())
        assertTrue(downloadedPoster.exists())
    }
}

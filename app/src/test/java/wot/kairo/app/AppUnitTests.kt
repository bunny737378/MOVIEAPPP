package wot.kairo.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import wot.kairo.app.data.ProfileStore
import wot.kairo.app.data.RecentPlaybackItem
import wot.kairo.app.data.WatchlistStore
import wot.kairo.app.download.DownloadItem
import wot.kairo.app.download.DownloadStore
import wot.kairo.provider.data.MediaCardItem
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AppUnitTests {

    @Test
    fun `watchlistStore recordPlaybackRecent deduplicates orders caps at 40 and clears`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        WatchlistStore.init(context)
        WatchlistStore.clearRecentPlaybacks()

        val card1 = MediaCardItem(
            title = "Show One",
            url = "https://example.com/shows/1",
            apiName = "Test",
            apiKey = "test",
            posterUrl = null
        )
        val card2 = MediaCardItem(
            title = "Show Two",
            url = "https://example.com/shows/2",
            apiName = "Test",
            apiKey = "test",
            posterUrl = null
        )

        WatchlistStore.recordPlaybackRecent(
            RecentPlaybackItem(
                mediaKey = "show1::ep1",
                cardItem = card1,
                episodeData = "ep1",
                episodeNumber = 1,
                episodeTitle = "Pilot"
            )
        )
        WatchlistStore.recordPlaybackRecent(
            RecentPlaybackItem(
                mediaKey = "show2::ep1",
                cardItem = card2,
                episodeData = "ep1",
                episodeNumber = 1,
                episodeTitle = "Opening"
            )
        )
        // Re-record same show & episode with trailing slash and alternate mediaKey -> should deduplicate & move to front
        WatchlistStore.recordPlaybackRecent(
            RecentPlaybackItem(
                mediaKey = "alt_key_show1",
                cardItem = card1.copy(url = "https://example.com/shows/1/"),
                episodeData = "ep1",
                episodeNumber = 1,
                episodeTitle = "Pilot Updated"
            )
        )

        val deduped = WatchlistStore.recentPlaybacks.value
        assertEquals(2, deduped.size)
        assertEquals("Pilot Updated", deduped[0].episodeTitle)
        assertEquals("Show Two", deduped[1].cardItem.title)

        for (i in 1..45) {
            WatchlistStore.recordPlaybackRecent(
                RecentPlaybackItem(
                    mediaKey = "bulk::$i",
                    cardItem = card1.copy(title = "Bulk $i", url = "https://example.com/bulk/$i"),
                    episodeData = "ep_$i",
                    episodeNumber = i
                )
            )
        }
        assertEquals(40, WatchlistStore.recentPlaybacks.value.size)

        WatchlistStore.clearRecentPlaybacks()
        assertTrue(WatchlistStore.recentPlaybacks.value.isEmpty())
    }

    @Test
    fun `downloadStore delete preserves downloads root dir and removes nested item dir`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        DownloadStore.init(context)

        val rootDir = DownloadStore.getDownloadsRootDir(context)
        val sentinelFile = File(rootDir, "sentinel_keep.txt").apply {
            writeText("must-survive")
        }

        val unsafeRootItem = DownloadItem(
            id = "bad_root_item",
            mediaKey = "m1",
            title = "Unsafe Item",
            serverName = "S1",
            sourceUrl = "https://example.com/v1.mp4",
            mediaPlaylistUrl = "https://example.com/v1.mp4",
            directoryPath = rootDir.canonicalPath
        )
        DownloadStore.upsert(unsafeRootItem)
        DownloadStore.delete(context, "bad_root_item")

        assertTrue(rootDir.exists())
        assertTrue(sentinelFile.exists())
        assertNull(DownloadStore.getById("bad_root_item"))

        val nestedDir = DownloadStore.createItemDirectory(context, "nested_dl_item")
        val videoFile = File(nestedDir, "video.mp4").apply { writeText("video-bytes") }
        val nestedItem = DownloadItem(
            id = "nested_dl_item",
            mediaKey = "m2",
            title = "Nested Item",
            serverName = "S1",
            sourceUrl = "https://example.com/v2.mp4",
            mediaPlaylistUrl = "https://example.com/v2.mp4",
            localMediaPath = videoFile.absolutePath,
            directoryPath = nestedDir.absolutePath
        )
        DownloadStore.upsert(nestedItem)
        DownloadStore.delete(context, "nested_dl_item")

        assertFalse(nestedDir.exists())
        assertNull(DownloadStore.getById("nested_dl_item"))
    }

    @Test
    fun `profileStore exposes 26 unique presets and validates name and avatar bounds`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        ProfileStore.init(context)

        assertEquals(26, ProfileStore.AVATAR_PRESETS.size)
        assertEquals((0..25).toSet(), ProfileStore.AVATAR_PRESETS.map { it.id }.toSet())

        ProfileStore.setDisplayName("   Anime Watcher   ")
        assertEquals("Anime Watcher", ProfileStore.displayName.value)

        ProfileStore.setDisplayName("   ")
        assertEquals(ProfileStore.DEFAULT_DISPLAY_NAME, ProfileStore.displayName.value)

        ProfileStore.setAvatarId(99)
        assertEquals(25, ProfileStore.avatarId.value)

        ProfileStore.setAvatarId(-10)
        assertEquals(0, ProfileStore.avatarId.value)
    }
}

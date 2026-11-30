package io.github.brealorg.subshell.media

import android.content.ComponentCallbacks2
import android.graphics.Bitmap
import io.github.brealorg.subshell.offline.OfflineImageStore
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Media audit 2026-11-28, findings 5, 6 and 8 (the image loader). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MediaAudit01LoaderTest {
    private val directory: File = Files.createTempDirectory("mediaaudit01-loader").toFile()
    private val run = UUID.randomUUID().toString().take(8)
    private val uris = List(4) { "https://i.redd.it/$run-$it.png" }

    private fun png(width: Int, height: Int) = ByteArrayOutputStream().also { out ->
        Bitmap.createBitmap(IntArray(width * height) { 0xFF336699.toInt() }, width, height, Bitmap.Config.ARGB_8888)
            .compress(Bitmap.CompressFormat.PNG, 100, out)
    }.toByteArray()

    // Random pixels: a PNG too large for a 1 KB encoded cache.
    private fun noisyPng(width: Int, height: Int) = ByteArrayOutputStream().also { out ->
        val random = java.util.Random(7)
        Bitmap.createBitmap(IntArray(width * height) { random.nextInt() or 0xFF000000.toInt() }, width, height, Bitmap.Config.ARGB_8888)
            .compress(Bitmap.CompressFormat.PNG, 100, out)
    }.toByteArray()

    @Before
    fun setUp() {
        RemoteImageLoader.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_BACKGROUND)
        RemoteImageLoader.offlineImageStore = OfflineImageStore(directory).also { store ->
            uris.forEach { uri -> store.write(uri, png(200, 200)) }
        }
    }

    @After
    fun tearDown() {
        RemoteImageLoader.offlineImageStore = null
        RemoteImageLoader.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_BACKGROUND)
        directory.deleteRecursively()
    }

    private fun fillCaches() = runBlocking {
        uris.forEach { uri -> assertTrue(RemoteImageLoader.load(uri) is RemoteMediaLoadResult.Ready) }
    }

    private fun held(): Int = RemoteImageLoader.memoryCacheUse().let { it[0] + it[1] }

    /** MEDIAAUDIT01_A_RUNNING_APP_SHORT_OF_MEMORY_TRIMS_TOO_V1 (finding 6). */
    @Test
    fun runningCriticalEmptiesTheCachesAndRunningLowHalvesThem() {
        fillCaches()
        assertTrue(held() > 0)
        RemoteImageLoader.onTrimMemory(15) // TRIM_MEMORY_RUNNING_CRITICAL
        assertEquals("RUNNING_CRITICAL left pictures in memory", 0, held())

        // RUNNING_LOW trims to half the limit: a cache over it shrinks, one under it is left.
        val use = RemoteImageLoader.memoryCacheUse()
        RemoteImageLoader.resizeMemoryCachesKb(decodedKb = 400, encodedKb = 400)
        try {
            fillCaches()
            val before = RemoteImageLoader.memoryCacheUse()[0]
            assertTrue("the decoded cache is over half its limit", before > 200)
            RemoteImageLoader.onTrimMemory(10) // TRIM_MEMORY_RUNNING_LOW
            assertTrue("RUNNING_LOW did not trim", RemoteImageLoader.memoryCacheUse()[0] <= 200)
        } finally {
            RemoteImageLoader.resizeMemoryCachesKb(decodedKb = use[2], encodedKb = use[3])
        }
    }

    /** MEDIAAUDIT01_A_THUMBNAIL_DECODED_IN_MEMORY_COUNTS_AS_STORED_V1 (finding 8). */
    @Test
    fun aThumbnailDecodedInMemoryCountsAsStored() = runBlocking {
        val cover = RemoteImageCover(40, 40)
        RemoteImageLoader.offlineImageStore?.write(uris[0], noisyPng(200, 200))
        assertTrue(RemoteImageLoader.load(uris[0], cover = cover) is RemoteMediaLoadResult.Ready)
        // Only the decoded thumbnail is left: no encoded copy, no store.
        RemoteImageLoader.offlineImageStore = null
        val use = RemoteImageLoader.memoryCacheUse()
        RemoteImageLoader.resizeMemoryCachesKb(decodedKb = use[2], encodedKb = 1)
        try {
            assertTrue("the decoded thumbnail was not seen", RemoteImageLoader.isStoredLocally(uris[0], cover))
        } finally {
            RemoteImageLoader.resizeMemoryCachesKb(decodedKb = use[2], encodedKb = use[3])
        }
    }

    /** MEDIAAUDIT01_A_DECODE_RESERVES_ITS_PIXELS_V1 (finding 5). */
    @Test
    fun aDecodeReservesThePixelsItMakesNotTheFile() {
        val bytes = png(2048, 2048)
        assertTrue("a one-colour PNG is small", bytes.size < 1_024 * 1_024)

        assertEquals(2048L * 2048L * 4L, decodeReservationBytes(bytes, cover = null))
        // A thumbnail is decoded to the tile, and reserves that.
        assertEquals(100L * 100L * 4L, decodeReservationBytes(bytes, RemoteImageCover(100, 100)))
        // Not a picture: the file's size.
        assertEquals(10L, decodeReservationBytes(ByteArray(10), cover = null))
    }
}

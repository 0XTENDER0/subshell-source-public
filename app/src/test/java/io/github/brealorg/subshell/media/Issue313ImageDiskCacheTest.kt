package io.github.brealorg.subshell.media

import android.graphics.Bitmap
import io.github.brealorg.subshell.offline.IMAGE_DISK_CACHE_MAX_BYTES
import io.github.brealorg.subshell.offline.OfflineImageStore
import kotlinx.coroutines.runBlocking
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.UUID

/**
 * #313 (owner 2026-11-22, limit 512 MB 2026-11-24): images had no disk cache,
 * so every cold start fetched every picture again.
 * ISSUE313_IMAGES_HAVE_A_DISK_CACHE_V1: a picture read from the network is
 * kept on disk and read from there before the network, only for an address
 * that passes the same checks.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Issue313ImageDiskCacheTest {
    private val directory: File = Files.createTempDirectory("issue313").toFile()
    private val run = UUID.randomUUID().toString().take(8)
    private val png = ByteArrayOutputStream().also {
        Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it)
    }.toByteArray()
    private val offline = object : Call.Factory {
        override fun newCall(request: Request): Call = error("offline: no network in this test")
    }
    private var networkReads = 0
    private val network = OkHttpClient.Builder().addInterceptor { chain ->
        networkReads += 1
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
            .body(png.toResponseBody("image/png".toMediaType())).build()
    }.build()

    private lateinit var cache: OfflineImageStore

    @Before
    fun setUp() {
        cache = OfflineImageStore(directory, IMAGE_DISK_CACHE_MAX_BYTES)
        RemoteImageLoader.imageDiskCache = cache
    }

    @After
    fun tearDown() {
        RemoteImageLoader.imageDiskCache = null
        directory.deleteRecursively()
    }

    @Test
    fun aPictureFromTheNetworkIsKeptOnDisk() = runBlocking {
        val uri = "https://i.redd.it/$run-fresh.png"
        val result = RemoteImageLoader.load(uri, callFactory = network)
        assertTrue(result.toString(), result is RemoteMediaLoadResult.Ready)
        assertEquals(1, networkReads)
        assertArrayEquals(png, cache.read(imageDiskCacheKey(uri)))
    }

    @Test
    fun aPictureOnDiskIsShownWithoutTheNetwork() = runBlocking {
        val uri = "https://i.redd.it/$run-kept.png"
        cache.write(imageDiskCacheKey(uri), png)
        val result = RemoteImageLoader.load(uri, callFactory = offline)
        assertTrue(result.toString(), result is RemoteMediaLoadResult.Ready)
    }

    @Test
    fun aRefusedAddressNeverGetsAPictureFromDisk() = runBlocking {
        // A private address (SECAUDIT14): refused before any read.
        val refused = "https://192.168.1.1/$run.png"
        cache.write(imageDiskCacheKey(refused), png)
        val result = RemoteImageLoader.load(refused, callFactory = offline)
        assertTrue(result.toString(), result is RemoteMediaLoadResult.Failed)
    }

    @Test
    fun aPreviewIsOneEntryWhateverItsSignature() {
        val first = "https://preview.redd.it/abc.jpg?width=1080&format=pjpg&auto=webp&s=aaa111"
        val second = "https://preview.redd.it/abc.jpg?width=1080&format=pjpg&auto=webp&s=bbb222"
        assertEquals(imageDiskCacheKey(first), imageDiskCacheKey(second))
        assertEquals("https://preview.redd.it/abc.jpg?width=1080&format=pjpg&auto=webp", imageDiskCacheKey(first))
        val narrower = "https://preview.redd.it/abc.jpg?width=640&format=pjpg&auto=webp&s=aaa111"
        assertTrue(imageDiskCacheKey(narrower) != imageDiskCacheKey(first))
        assertEquals(
            "https://external-preview.redd.it/x.png?width=320",
            imageDiskCacheKey("https://external-preview.redd.it/x.png?width=320&s=ccc"),
        )
        // Other hosts keep their whole address.
        assertEquals("https://i.redd.it/x.png?s=1", imageDiskCacheKey("https://i.redd.it/x.png?s=1"))
    }

    @Test
    fun aFileOverTwentyMegabytesIsNotKept() = runBlocking {
        val uri = "https://i.redd.it/$run-huge.png"
        val huge = ByteArray(IMAGE_DISK_CACHE_MAX_FILE_BYTES + 1)
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(huge.toResponseBody("image/png".toMediaType())).build()
        }.build()
        RemoteImageLoader.load(uri, callFactory = client)
        assertNull(cache.read(imageDiskCacheKey(uri)))
    }
}

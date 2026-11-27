package io.github.brealorg.subshell.media

import android.content.ComponentCallbacks2
import android.graphics.Bitmap
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.util.UUID
import kotlin.random.Random

/**
 * #314 (owner 2026-11-22): the image memory caches were 24 MB each on every
 * device and never released.
 * ISSUE314_IMAGE_MEMORY_CACHES_FOLLOW_THE_DEVICE_V1: sized from the app's
 * memory class. ISSUE314_IMAGE_MEMORY_IS_RELEASED_ON_TRIM_V1: halved when the
 * UI is hidden, emptied when Android asks a background app for memory.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Issue314ImageMemoryCachesTest {
    private val run = UUID.randomUUID().toString().take(8)

    // Noise, so the PNG is about as large as the bitmap (~40 KB each way).
    private val png = ByteArrayOutputStream().also { out ->
        val random = Random(314)
        val pixels = IntArray(100 * 100) { random.nextInt() or (0xFF shl 24) }
        Bitmap.createBitmap(pixels, 100, 100, Bitmap.Config.ARGB_8888)
            .compress(Bitmap.CompressFormat.PNG, 100, out)
    }.toByteArray()

    private var networkReads = 0
    private fun network(code: Int) = OkHttpClient.Builder().addInterceptor { chain ->
        networkReads += 1
        val body = if (code == 200) png else ByteArray(0)
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("x")
            .body(body.toResponseBody("image/png".toMediaType())).build()
    }.build()

    @Before
    fun setUp() {
        // Room for about six pictures in each cache.
        RemoteImageLoader.resizeMemoryCachesKb(decodedKb = 6 * 40, encodedKb = 6 * 40)
    }

    @After
    fun tearDown() {
        RemoteImageLoader.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_BACKGROUND)
        RemoteImageLoader.resizeMemoryCachesKb(
            RemoteImageLoader.DEFAULT_MEMORY_CACHE_KB,
            RemoteImageLoader.DEFAULT_MEMORY_CACHE_KB,
        )
    }

    private fun fill() = runBlocking {
        repeat(6) { index ->
            val result = RemoteImageLoader.load("https://i.redd.it/$run-$index.png", callFactory = network(200))
            assertTrue(result.toString(), result is RemoteMediaLoadResult.Ready)
        }
    }

    @Test
    fun sizesFollowTheMemoryClassWithinAFloorAndACeiling() {
        val mb = 1_024
        assertEquals(16 * mb to 8 * mb, imageMemoryCacheSizesKb(64))
        assertEquals(16 * mb to 8 * mb, imageMemoryCacheSizesKb(128))
        assertEquals(24 * mb to 12 * mb, imageMemoryCacheSizesKb(192))
        assertEquals(32 * mb to 16 * mb, imageMemoryCacheSizesKb(256))
        assertEquals(64 * mb to 32 * mb, imageMemoryCacheSizesKb(512))
        assertEquals(64 * mb to 32 * mb, imageMemoryCacheSizesKb(2_048))

        RemoteImageLoader.sizeMemoryCaches(256)
        val (_, _, decodedMax, encodedMax) = RemoteImageLoader.memoryCacheUse()
        assertEquals(32 * mb, decodedMax)
        assertEquals(16 * mb, encodedMax)
    }

    @Test
    fun anEncodedPictureIsKeptOnlyUpToAQuarterOfTheCurrentSize() {
        RemoteImageLoader.resizeMemoryCachesKb(decodedKb = 1_024, encodedKb = 400)
        assertTrue(RemoteImageLoader.shouldCacheEncodedImage(100 * 1_024))
        assertFalse(RemoteImageLoader.shouldCacheEncodedImage(101 * 1_024))
    }

    @Test
    fun aHiddenUiHalvesBothCaches() {
        fill()
        val (decodedBefore, encodedBefore, decodedMax, encodedMax) = RemoteImageLoader.memoryCacheUse()
        assertTrue("decoded filled: $decodedBefore", decodedBefore > decodedMax / 2)
        assertTrue("encoded filled: $encodedBefore", encodedBefore > encodedMax / 2)

        RemoteImageLoader.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN)

        val (decoded, encoded) = RemoteImageLoader.memoryCacheUse()
        assertTrue("decoded halved: $decoded", decoded in 1..decodedMax / 2)
        assertTrue("encoded halved: $encoded", encoded in 1..encodedMax / 2)
    }

    @Test
    fun aBackgroundTrimEmptiesBothCaches() {
        fill()
        RemoteImageLoader.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_BACKGROUND)
        val (decoded, encoded) = RemoteImageLoader.memoryCacheUse()
        assertEquals(0, decoded)
        assertEquals(0, encoded)
    }

    @Test
    fun aGoneSourceIsStillRememberedAfterATrim() = runBlocking {
        val gone = "https://i.redd.it/$run-gone.png"
        RemoteImageLoader.load(gone, callFactory = network(404))
        assertEquals(1, networkReads)
        RemoteImageLoader.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_BACKGROUND)
        val again = RemoteImageLoader.load(gone, callFactory = network(200))
        assertTrue(again.toString(), again is RemoteMediaLoadResult.Failed)
        assertEquals("not asked again", 1, networkReads)
    }
}

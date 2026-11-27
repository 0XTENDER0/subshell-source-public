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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.util.UUID

/** #315: ISSUE315_A_PICTURE_IS_DECODED_TO_THE_SIZE_SHOWN_V1. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Issue315DecodeToSizeTest {
    private val uri = "https://i.redd.it/${UUID.randomUUID().toString().take(8)}.png"
    private val tile = RemoteImageCover(190, 190)

    private val png = ByteArrayOutputStream().also { out ->
        Bitmap.createBitmap(3_000, 2_000, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, out)
    }.toByteArray()

    private val network = OkHttpClient.Builder().addInterceptor { chain ->
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("x")
            .body(png.toResponseBody("image/png".toMediaType())).build()
    }.build()

    @Before
    @After
    fun emptyCaches() = RemoteImageLoader.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_BACKGROUND)

    private fun load(cover: RemoteImageCover? = null): Bitmap = runBlocking {
        (RemoteImageLoader.load(uri, callFactory = network, cover = cover) as RemoteMediaLoadResult.Ready).value
    }

    @Test
    fun theDecodedSizeFillsTheAreaIsCappedAndNeverEnlarged() {
        assertEquals(2_048 to 1_365, decodedImageSize(3_000, 2_000, null, 2_048))
        assertEquals(285 to 190, decodedImageSize(3_000, 2_000, tile, 2_048))
        assertEquals(190 to 285, decodedImageSize(2_000, 3_000, tile, 2_048))
        assertEquals(2_048 to 1_024, decodedImageSize(4_000, 2_000, RemoteImageCover(3_000, 3_000), 2_048))
        assertEquals(100 to 80, decodedImageSize(100, 80, tile, 2_048))
        assertEquals(2_048 to 1_366, decodedImageSize(2_100, 1_401, null, 2_048))
        assertEquals(2_048 to 1, decodedImageSize(90_000, 2, null, 2_048))
    }

    @Test
    fun beforeAndroid9ThePowerOfTwoStillFillsTheArea() {
        assertEquals(2, imageSampleSize(3_000, 2_000, null, 2_048))
        assertEquals(8, imageSampleSize(3_000, 2_000, tile, 2_048))
        assertEquals(1, imageSampleSize(300, 200, tile, 2_048))
    }

    @Test
    fun aTileDecodesSmallAndTheWholePictureIsStillWhole() {
        val small = load(tile)
        assertEquals(285 to 190, small.width to small.height)
        assertNull("a tile's picture is never taken for the whole one", RemoteImageLoader.cachedBitmap(uri))
        val whole = load()
        assertEquals(2_048 to 1_365, whole.width to whole.height)
        assertSame("a whole picture in memory is used as it is", whole, load(tile))
    }

    @Test
    fun thePixelsCanBeRead() {
        val whole = load()
        assertEquals(Bitmap.Config.ARGB_8888, whole.config)
        assertNotNull(RemoteImageLoader.cachedBitmap(uri))
    }
}

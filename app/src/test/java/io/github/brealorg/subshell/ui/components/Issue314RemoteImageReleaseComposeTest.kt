package io.github.brealorg.subshell.ui.components

import android.app.Application
import android.content.ComponentCallbacks2
import android.graphics.Bitmap
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import io.github.brealorg.subshell.harness.ensureWorkManagerInitialized
import io.github.brealorg.subshell.media.RemoteImageLoader
import io.github.brealorg.subshell.offline.OfflineImageStore
import io.github.brealorg.subshell.ui.theme.SubshellTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File
import java.lang.ref.WeakReference
import java.nio.file.Files
import java.util.UUID

/**
 * #314 heap-dump finding: a feed row scrolled out of view waits in
 * LazyColumn's reuse pool with its slot table kept, and the picture it had
 * remembered stayed alive after the image cache was emptied.
 * ISSUE314_A_PICTURE_OUT_OF_VIEW_LETS_GO_OF_ITS_BITMAP_V1. Pictures come from
 * an offline store, so nothing here reads the network.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Issue314RemoteImageReleaseComposeTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Application = ApplicationProvider.getApplicationContext()
    private val directory: File = Files.createTempDirectory("issue314").toFile()
    private val run = UUID.randomUUID().toString().take(8)
    private val uris = List(12) { "https://i.redd.it/$run-$it.png" }
    private fun colour(index: Int) = if (index % 2 == 0) Color.Red else Color.Blue

    private fun png(colour: Color) = ByteArrayOutputStream().also { out ->
        Bitmap.createBitmap(IntArray(40 * 30) { colour.toArgb() }, 40, 30, Bitmap.Config.ARGB_8888)
            .compress(Bitmap.CompressFormat.PNG, 100, out)
    }.toByteArray()

    @Before
    fun setUp() {
        ensureWorkManagerInitialized(context)
        RemoteImageLoader.offlineImageStore = OfflineImageStore(directory).also { store ->
            uris.forEachIndexed { index, uri -> store.write(uri, png(colour(index))) }
        }
        RemoteImageLoader.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_BACKGROUND)
        composeRule.setContent {
            SubshellTheme {
                LazyColumn {
                    items(uris.size) { index ->
                        RemoteImage(uri = uris[index], label = "picture $index", modifier = Modifier.height(300.dp), aspectRatio = null)
                    }
                }
            }
        }
        composeRule.waitUntil(10_000) { RemoteImageLoader.cachedBitmap(uris[0]) != null }
        composeRule.waitForIdle()
    }

    @After
    fun tearDown() {
        RemoteImageLoader.offlineImageStore = null
        RemoteImageLoader.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_BACKGROUND)
        directory.deleteRecursively()
    }

    private fun scrollTo(index: Int) {
        composeRule.onNode(hasScrollAction()).performScrollToIndex(index)
        composeRule.waitForIdle()
    }

    private fun centreColour(index: Int): Int {
        val image = composeRule.onNodeWithContentDescription("picture $index", useUnmergedTree = true)
            .captureToImage()
        return image.toPixelMap()[image.width / 2, image.height / 2].toArgb()
    }

    @Test
    fun aPictureScrolledOutOfViewIsLetGo() {
        val first = WeakReference(RemoteImageLoader.cachedBitmap(uris[0]))
        scrollTo(3)
        RemoteImageLoader.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_BACKGROUND)
        repeat(20) {
            if (first.get() == null) return@repeat
            System.gc()
            System.runFinalization()
            Thread.sleep(50)
        }
        assertNull("the first row's picture is still held", first.get())
    }

    @Test
    fun aRowShowsItsOwnPictureAgainAfterBeingLetGo() {
        scrollTo(3)
        composeRule.waitUntil(10_000) { RemoteImageLoader.cachedBitmap(uris[4]) != null }
        composeRule.waitForIdle()
        assertEquals("a reused row draws its own picture", colour(4).toArgb(), centreColour(4))

        RemoteImageLoader.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_BACKGROUND)
        scrollTo(0)
        composeRule.waitUntil(10_000) { RemoteImageLoader.cachedBitmap(uris[0]) != null }
        composeRule.waitForIdle()
        assertEquals("the first row is drawn again", colour(0).toArgb(), centreColour(0))
    }
}

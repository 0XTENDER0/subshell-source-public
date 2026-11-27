package io.github.brealorg.subshell.ui.components

import android.app.Application
import android.content.ComponentCallbacks2
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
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
 * #314: a GIF row scrolled out of view lets go of its drawable, like
 * RemoteImage. ISSUE314_A_GIF_OUT_OF_VIEW_LETS_GO_OF_ITS_IMAGE_V1. The files
 * are PNGs (one frame) from an offline store; nothing here reads the network.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Issue314RemoteGifReleaseComposeTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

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
                        RemoteGifMedia(uri = uris[index], label = "picture $index", playing = true, modifier = Modifier.height(300.dp), aspectRatio = null)
                    }
                }
            }
        }
        waitForGif(0)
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

    private fun imageView(view: View, label: String): ImageView? = when {
        view is ImageView && view.contentDescription == label -> view
        view is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { imageView(view.getChildAt(it), label) }
        else -> null
    }

    private fun drawable(index: Int): Drawable? =
        imageView(composeRule.activity.window.decorView, "picture $index")?.drawable

    private fun waitForGif(index: Int) {
        composeRule.waitUntil(10_000) { drawable(index) != null }
        composeRule.waitForIdle()
    }

    private fun centreColour(index: Int): Int {
        val bitmap = Bitmap.createBitmap(40, 30, Bitmap.Config.ARGB_8888)
        val drawable = checkNotNull(drawable(index))
        drawable.setBounds(0, 0, 40, 30)
        drawable.draw(Canvas(bitmap))
        return bitmap.getPixel(20, 15)
    }

    @Test
    fun aGifScrolledOutOfViewIsLetGo() {
        val first = WeakReference(checkNotNull(drawable(0)))
        scrollTo(3)
        repeat(20) {
            if (first.get() == null) return@repeat
            System.gc()
            System.runFinalization()
            Thread.sleep(50)
        }
        assertNull("the first row's GIF is still held", first.get())
    }

    @Test
    fun aRowShowsItsOwnGifAgainAfterBeingLetGo() {
        scrollTo(3)
        waitForGif(4)
        assertEquals("a reused row draws its own GIF", colour(4).toArgb(), centreColour(4))
        scrollTo(0)
        waitForGif(0)
        assertEquals("the first row is drawn again", colour(0).toArgb(), centreColour(0))
        waitForGif(1)
        assertEquals("and the second", colour(1).toArgb(), centreColour(1))
    }
}

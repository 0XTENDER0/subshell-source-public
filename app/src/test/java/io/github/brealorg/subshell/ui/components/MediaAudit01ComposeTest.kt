package io.github.brealorg.subshell.ui.components

import android.app.Application
import android.content.ComponentCallbacks2
import android.graphics.Bitmap
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import io.github.brealorg.subshell.harness.ensureWorkManagerInitialized
import io.github.brealorg.subshell.media.RemoteImageLoader
import io.github.brealorg.subshell.media.RemoteMediaLoadResult
import io.github.brealorg.subshell.offline.OfflineImageStore
import io.github.brealorg.subshell.ui.theme.SubshellTheme
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Media audit 2026-11-28, finding 4: a row back from the reuse pool started as
 * Loading in a 16:9 box although its picture was in memory, then took the
 * picture's own shape a frame later, and every row above it moved.
 * MEDIAAUDIT01_A_PICTURE_IN_MEMORY_IS_SHOWN_IN_THE_FIRST_FRAME_V1.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MediaAudit01ComposeTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Application = ApplicationProvider.getApplicationContext()
    private val directory: File = Files.createTempDirectory("mediaaudit01-compose").toFile()
    private val uri = "https://i.redd.it/${UUID.randomUUID().toString().take(8)}-portrait.png"

    private fun portraitPng() = ByteArrayOutputStream().also { out ->
        Bitmap.createBitmap(IntArray(40 * 50) { 0xFFCC3300.toInt() }, 40, 50, Bitmap.Config.ARGB_8888)
            .compress(Bitmap.CompressFormat.PNG, 100, out)
    }.toByteArray()

    @Before
    fun setUp() {
        ensureWorkManagerInitialized(context)
        RemoteImageLoader.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_BACKGROUND)
        RemoteImageLoader.offlineImageStore = OfflineImageStore(directory).also { it.write(uri, portraitPng()) }
        runBlocking { assertTrue(RemoteImageLoader.load(uri) is RemoteMediaLoadResult.Ready) }
    }

    @After
    fun tearDown() {
        RemoteImageLoader.offlineImageStore = null
        RemoteImageLoader.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_BACKGROUND)
        directory.deleteRecursively()
    }

    @Test
    fun aPictureInMemoryHasItsOwnShapeInTheFirstFrame() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            SubshellTheme {
                RemoteImage(
                    uri = uri,
                    label = "portrait",
                    modifier = Modifier.width(400.dp).testTag("picture"),
                    adaptToSourceAspectRatio = true,
                )
            }
        }

        // The first composition and layout, with no frame for a load to answer in.
        val bounds = composeRule.onNodeWithTag("picture").getUnclippedBoundsInRoot()
        assertEquals("the row was laid out at 16:9 first", 500f, (bounds.bottom - bounds.top).value, 1f)
    }
}

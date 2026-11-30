package io.github.brealorg.subshell.ui.components

import android.app.Application
import android.content.ComponentCallbacks2
import android.graphics.Bitmap
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import io.github.brealorg.subshell.data.error.FailureDetails
import io.github.brealorg.subshell.harness.ensureWorkManagerInitialized
import io.github.brealorg.subshell.media.RemoteImageCover
import io.github.brealorg.subshell.media.RemoteImageLoader
import io.github.brealorg.subshell.media.RemoteMediaLoadResult
import io.github.brealorg.subshell.model.Post
import io.github.brealorg.subshell.model.PostKind
import io.github.brealorg.subshell.model.ScaledImage
import io.github.brealorg.subshell.model.thumbnailTargetWidthPx
import io.github.brealorg.subshell.offline.OfflineImageStore
import io.github.brealorg.subshell.ui.PostLayout
import io.github.brealorg.subshell.ui.SubshellState
import io.github.brealorg.subshell.ui.theme.SubshellTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.UUID

/**
 * #315: a List or Grid tile asks for a copy of its own size and decodes it to
 * that size. Pictures come from an offline store; nothing reads the network.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-420dpi")
class Issue315ThumbnailComposeTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Application = ApplicationProvider.getApplicationContext()
    private val directory: File = Files.createTempDirectory("issue315").toFile()
    private val run = UUID.randomUUID().toString().take(8)
    private val original = "https://i.redd.it/$run-photo.jpg"
    private fun copy(width: Int) = "https://preview.redd.it/$run-photo.jpg?width=$width"

    private fun png(width: Int, height: Int) = ByteArrayOutputStream().also { out ->
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, out)
    }.toByteArray()

    private val photo = Post(
        id = "t3_$run", community = "photos", author = "someone", age = "1h", title = "A photo",
        score = 1, comments = 0, kind = PostKind.IMAGE, mediaLabel = "Image", remoteImageUri = original,
        scaledImages = listOf(216, 320, 640, 960, 1080).map { ScaledImage(copy(it), it) },
    )

    @Before
    fun setUp() {
        ensureWorkManagerInitialized(context)
        RemoteImageLoader.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_BACKGROUND)
    }

    @After
    fun tearDown() {
        RemoteImageLoader.offlineImageStore = null
        RemoteImageLoader.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_BACKGROUND)
        directory.deleteRecursively()
    }

    private fun store(vararg uris: Pair<String, ByteArray>) {
        RemoteImageLoader.offlineImageStore = OfflineImageStore(directory).also { s -> uris.forEach { (u, b) -> s.write(u, b) } }
    }

    private fun show(layout: PostLayout) {
        val state = SubshellState(initialInteractionSideConfigured = true)
        composeRule.setContent {
            SubshellTheme { LazyColumn { item { PostCard(post = photo, state = state, onOpen = {}, layout = layout) } } }
        }
        composeRule.waitUntil(10_000) {
            composeRule.onAllNodes(hasContentDescription("Image"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()
    }

    /** Decoded pictures in memory, in KB. */
    private fun decodedKb() = RemoteImageLoader.memoryCacheUse().first()

    @Test
    fun theCopyFollowsTheTile() {
        assertEquals(copy(320), postThumbnailFeedUri(photo, thumbnailTargetWidthPx(190, 190)))
        assertEquals(copy(960), postThumbnailFeedUri(photo, thumbnailTargetWidthPx(490, 490)))
        assertEquals(copy(960), postThumbnailFeedUri(photo, thumbnailTargetWidthPx(940, 420)))
    }

    @Test
    fun aListTileShowsItsSmallCopyAndDecodesItSmall() {
        store(copy(320) to png(320, 213), copy(1080) to png(1080, 720), original to png(2000, 1333))
        show(PostLayout.LIST)
        val tile = with(composeRule.density) { 72.dp.roundToPx() }
        assertNotNull(RemoteImageLoader.cachedBitmap(copy(320), RemoteImageCover(tile, tile)))
        assertTrue("a tile's worth of pixels: ${decodedKb()} KB", decodedKb() in 1..300)
    }

    @Test
    fun aListTileDecodesAnOriginalWithoutCopiesSmall() {
        store(original to png(2000, 1333))
        val state = SubshellState(initialInteractionSideConfigured = true)
        composeRule.setContent {
            SubshellTheme {
                LazyColumn { item { PostCard(post = photo.copy(scaledImages = emptyList()), state = state, onOpen = {}, layout = PostLayout.LIST) } }
            }
        }
        composeRule.waitUntil(10_000) { decodedKb() > 0 }
        assertTrue("a tile's worth of pixels: ${decodedKb()} KB", decodedKb() in 1..300)
    }

    @Test
    fun aPostSavedForOfflineShowsItsFeedCopyInAList() {
        // "Save for offline" stores the feed copy only.
        store(copy(1080) to png(1080, 720))
        show(PostLayout.LIST)
        assertTrue("decoded to the tile: ${decodedKb()} KB", decodedKb() in 1..300)
    }

    @Test
    fun theStoredCopyIsTriedBeforeTheNetwork() = runBlocking {
        val bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        val gone = RemoteMediaLoadResult.Failed(FailureDetails(retryable = false, httpStatusCode = 404))
        val other = RemoteMediaLoadResult.Failed(FailureDetails(retryable = true))
        val asked = mutableListOf<String>()
        suspend fun order(stored: Set<String>, answers: Map<String, RemoteMediaLoadResult<Bitmap>>): RemoteMediaLoadResult<Bitmap> {
            asked.clear()
            return loadRemoteThumbnail("small", RemoteThumbnail(190, 190, "feed"), "original", { it in stored }) {
                asked += it
                answers.getValue(it)
            }
        }
        val ready = RemoteMediaLoadResult.Ready(bitmap)
        order(emptySet(), mapOf("small" to ready))
        assertEquals(listOf("small"), asked)
        order(setOf("feed"), mapOf("feed" to ready))
        assertEquals(listOf("feed"), asked)
        order(setOf("small", "feed"), mapOf("small" to ready))
        assertEquals(listOf("small"), asked)
        order(emptySet(), mapOf("small" to gone, "feed" to other, "original" to ready))
        assertEquals(listOf("small", "feed", "original"), asked)
        assertEquals(gone, order(emptySet(), mapOf("small" to gone, "feed" to other, "original" to other)))
    }
}

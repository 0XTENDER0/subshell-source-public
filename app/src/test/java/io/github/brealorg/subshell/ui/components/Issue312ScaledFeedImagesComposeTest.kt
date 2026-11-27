package io.github.brealorg.subshell.ui.components

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import io.github.brealorg.subshell.data.error.FailureDetails
import io.github.brealorg.subshell.media.RemoteImageCover
import io.github.brealorg.subshell.media.RemoteImageLoader
import io.github.brealorg.subshell.media.RemoteMediaLoadResult
import io.github.brealorg.subshell.model.GalleryItem
import io.github.brealorg.subshell.model.MediaFormat
import io.github.brealorg.subshell.model.Post
import io.github.brealorg.subshell.model.PostKind
import io.github.brealorg.subshell.model.ScaledImage
import io.github.brealorg.subshell.offline.OfflineImageStore
import io.github.brealorg.subshell.ui.PostLayout
import io.github.brealorg.subshell.ui.SubshellState
import io.github.brealorg.subshell.harness.ensureWorkManagerInitialized
import io.github.brealorg.subshell.ui.theme.SubshellTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
 * #312: a feed card asks for Reddit's scaled copy, not the original.
 * ISSUE312_FEED_IMAGES_USE_REDDITS_SCALED_COPIES_V1. The screen is 411 x 891 dp
 * at 420 dpi: 1 079 px on its narrow side, so the 1 080 px copy is the one.
 * Images come from an offline store, so nothing here reads the network.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-420dpi")
class Issue312ScaledFeedImagesComposeTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Application = ApplicationProvider.getApplicationContext()
    private val directory: File = Files.createTempDirectory("issue312").toFile()
    private val run = UUID.randomUUID().toString().take(8)
    private val original = "https://i.redd.it/$run-photo.jpg"
    private val copy640 = "https://preview.redd.it/$run-photo.jpg?width=640"
    private val copy1080 = "https://preview.redd.it/$run-photo.jpg?width=1080"
    private val png = ByteArrayOutputStream().also { out ->
        Bitmap.createBitmap(40, 30, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, out)
    }.toByteArray()

    @Before
    fun setUp() {
        ensureWorkManagerInitialized(context)
        RemoteImageLoader.offlineImageStore = OfflineImageStore(directory).also { store ->
            listOf(original, copy640, copy1080).forEach { store.write(it, png) }
        }
    }

    @After
    fun tearDown() {
        RemoteImageLoader.offlineImageStore = null
        directory.deleteRecursively()
    }

    private fun show(post: Post, layout: PostLayout = PostLayout.LARGE) {
        val state = SubshellState(initialInteractionSideConfigured = true)
        composeRule.setContent {
            SubshellTheme {
                LazyColumn { item { PostCard(post = post, state = state, onOpen = {}, layout = layout) } }
            }
        }
    }

    private fun waitForDecoded(uri: String) {
        composeRule.waitUntil(10_000) { RemoteImageLoader.cachedBitmap(uri) != null }
    }

    private val photo = Post(
        id = "t3_$run",
        community = "photos",
        author = "someone",
        age = "1h",
        title = "A photo",
        score = 1,
        comments = 0,
        kind = PostKind.IMAGE,
        mediaLabel = "Image",
        remoteImageUri = original,
        scaledImages = listOf(ScaledImage(copy640, 640), ScaledImage(copy1080, 1080)),
    )

    @Test
    fun aLargeCardShowsTheScaledCopyNotTheOriginal() {
        show(photo)
        waitForDecoded(copy1080)
        composeRule.waitUntil(10_000) {
            composeRule.onAllNodes(hasContentDescription("Image"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        assertNull(RemoteImageLoader.cachedBitmap(original))
        assertNull(RemoteImageLoader.cachedBitmap(copy640))
    }

    @Test
    fun aGalleryTileShowsItsScaledCopy() {
        val gallery = photo.copy(
            kind = PostKind.GALLERY,
            remoteImageUri = null,
            scaledImages = emptyList(),
            gallery = listOf(
                GalleryItem("m1", "Image 1", format = MediaFormat.IMAGE, remoteImageUri = original, scaledImages = listOf(ScaledImage(copy1080, 1080))),
            ),
        )
        show(gallery)
        waitForDecoded(copy1080)
        assertNull(RemoteImageLoader.cachedBitmap(original))
    }

    @Test
    fun aListThumbnailShowsTheSmallestCopyThatFillsIt() {
        // ISSUE315_A_PICTURE_IS_DECODED_TO_THE_SIZE_SHOWN_V1: was the card's copy.
        show(photo, PostLayout.LIST)
        val tile = with(composeRule.density) { 72.dp.roundToPx() }
        composeRule.waitUntil(10_000) { RemoteImageLoader.cachedBitmap(copy640, RemoteImageCover(tile, tile)) != null }
        assertNull(RemoteImageLoader.cachedBitmap(copy1080, RemoteImageCover(tile, tile)))
    }

    @Test
    fun theOtherSizeIsTriedOnlyWhenTheFirstCannotBeRead() = runBlocking {
        val bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        val gone = RemoteMediaLoadResult.Failed(FailureDetails(retryable = false, httpStatusCode = 404))
        val asked = mutableListOf<String>()
        suspend fun load(answers: Map<String, RemoteMediaLoadResult<Bitmap>>, uri: String, fallback: String?) =
            loadRemoteImageWithFallback(uri, fallback) { asked += it; answers.getValue(it) }

        assertNotNull((load(mapOf("a" to RemoteMediaLoadResult.Ready(bitmap)), "a", "b") as RemoteMediaLoadResult.Ready).value)
        assertEquals(listOf("a"), asked)

        asked.clear()
        load(mapOf("a" to gone, "b" to RemoteMediaLoadResult.Ready(bitmap)), "a", "b")
        assertEquals(listOf("a", "b"), asked)

        asked.clear()
        val other = RemoteMediaLoadResult.Failed(FailureDetails(retryable = true))
        assertEquals(gone, load(mapOf("a" to gone, "b" to other), "a", "b"))
        assertEquals(gone, load(mapOf("a" to gone), "a", null))
        assertEquals(gone, load(mapOf("a" to gone), "a", "a"))
    }
}

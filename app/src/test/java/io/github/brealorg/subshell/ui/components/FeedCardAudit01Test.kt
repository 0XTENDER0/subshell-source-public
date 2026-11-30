package io.github.brealorg.subshell.ui.components

import android.app.Application
import android.content.ComponentCallbacks2
import android.graphics.Bitmap
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.ui.platform.testTag
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import io.github.brealorg.subshell.harness.ensureWorkManagerInitialized
import io.github.brealorg.subshell.media.RemoteImageLoader
import io.github.brealorg.subshell.model.CrosspostPreview
import io.github.brealorg.subshell.model.Post
import io.github.brealorg.subshell.model.PostKind
import io.github.brealorg.subshell.offline.OfflineImageStore
import io.github.brealorg.subshell.ui.PostLayout
import io.github.brealorg.subshell.ui.SensitiveMediaPreviewMode
import io.github.brealorg.subshell.ui.SubshellRoute
import io.github.brealorg.subshell.ui.SubshellState
import io.github.brealorg.subshell.ui.error.LocalViewportErrorHostState
import io.github.brealorg.subshell.ui.error.ViewportErrorHostState
import io.github.brealorg.subshell.ui.theme.SubshellTheme
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.UUID
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** FEEDCARDAUDIT01 (code review of the feed post cards, 2026-11-29). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-420dpi")
class FeedCardAudit01Test {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Application = ApplicationProvider.getApplicationContext()
    private val directory: File = Files.createTempDirectory("feedcardaudit01").toFile()
    private val run = UUID.randomUUID().toString().take(8)
    private val picture = "https://i.redd.it/$run-photo.jpg"

    private fun post(
        kind: PostKind = PostKind.IMAGE,
        nsfw: Boolean = false,
        spoiler: Boolean = false,
        body: String = "",
        image: String? = picture,
        url: String? = null,
        crosspost: CrosspostPreview? = null,
    ) = Post(
        id = "t3_$run", community = "photos", author = "someone", age = "1h", title = "The title",
        body = body, score = 1200, comments = 3, kind = kind, mediaLabel = "Image", remoteImageUri = image,
        nsfw = nsfw, spoiler = spoiler, externalUrl = url, crosspost = crosspost,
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

    private fun png() = ByteArrayOutputStream().also { out ->
        Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, out)
    }.toByteArray()

    private fun state() = SubshellState(initialInteractionSideConfigured = true)

    private fun show(
        post: Post,
        layout: PostLayout,
        state: SubshellState = state(),
        uriHandler: UriHandler? = null,
        notices: ViewportErrorHostState? = null,
    ): SubshellState {
        composeRule.setContent {
            SubshellTheme {
                CompositionLocalProvider(
                    LocalViewportErrorHostState provides notices,
                ) {
                    if (uriHandler != null) {
                        CompositionLocalProvider(LocalUriHandler provides uriHandler) {
                            LazyColumn { item { PostCard(post = post, state = state, onOpen = {}, layout = layout) } }
                        }
                    } else {
                        LazyColumn { item { PostCard(post = post, state = state, onOpen = {}, layout = layout) } }
                    }
                }
            }
        }
        composeRule.waitForIdle()
        return state
    }

    private fun count(text: String, substring: Boolean = false) =
        composeRule.onAllNodesWithText(text, substring = substring, useUnmergedTree = true).fetchSemanticsNodes().size

    // FEEDCARDAUDIT01_A_BLURRED_THUMBNAIL_IS_COVERED_BELOW_ANDROID_12_V1
    @Test
    fun aBlurredThumbnailIsCovered() {
        val before = postThumbnailCoverAlpha
        try {
            postThumbnailCoverAlpha = { preloadedSensitiveCoverAlpha(sdkInt = 30) }
            assertEquals(1f, postThumbnailCoverAlpha())
            val state = state().apply { updateSensitiveMediaPreviewMode(SensitiveMediaPreviewMode.BLUR_AND_PRELOAD) }
            show(post(nsfw = true), PostLayout.LIST, state)
            assertEquals(1, covers())
            // Revealed: no cover.
            composeRule.runOnIdle { state.revealMedia(post(nsfw = true)) }
            composeRule.waitForIdle()
            assertEquals(0, covers())
        } finally {
            postThumbnailCoverAlpha = before
        }
    }

    private fun covers() =
        composeRule.onAllNodes(hasTestTag(POST_THUMBNAIL_COVER_TEST_TAG), useUnmergedTree = true).fetchSemanticsNodes().size

    // Android 12 and later: the blur hides it; no extra veil (as before the review).
    @Test
    fun fromAndroid12TheBlurAloneHidesIt() {
        val state = state().apply { updateSensitiveMediaPreviewMode(SensitiveMediaPreviewMode.BLUR_AND_PRELOAD) }
        show(post(nsfw = true), PostLayout.LIST, state)
        assertEquals(0, covers())
    }

    // A spoiler source crossposted into an NSFW post stays covered with Show NSFW media on.
    @Test
    fun aSpoilerSourceStaysCoveredWhenNsfwMediaShows() {
        val before = postThumbnailCoverAlpha
        try {
            postThumbnailCoverAlpha = { 1f }
            val state = state().apply {
                updateSensitiveMediaPreviewMode(SensitiveMediaPreviewMode.BLUR_AND_PRELOAD)
                updateShowNsfwMedia(true)
            }
            val source = CrosspostPreview(community = "shows", author = "a", title = "x", score = 1, id = "t3_src", spoiler = true)
            show(post(kind = PostKind.CROSSPOST, nsfw = true, crosspost = source), PostLayout.LIST, state)
            assertEquals(1, covers())
        } finally {
            postThumbnailCoverAlpha = before
        }
    }

    // FEEDCARDAUDIT01_A_HIDDEN_LINK_OPENS_THE_LINK_V1
    @Test
    fun aHiddenSensitiveLinkOpensTheLinkNotAMediaViewer() {
        val opened = mutableListOf<String>()
        val state = state().apply { updateSensitiveMediaPreviewMode(SensitiveMediaPreviewMode.HIDE_PREVIEW) }
        show(
            post(kind = PostKind.LINK, nsfw = true, url = "https://example.org/story"),
            PostLayout.LIST,
            state,
            uriHandler = object : UriHandler { override fun openUri(uri: String) { opened += uri } },
        )
        composeRule.onAllNodes(hasTestTag(POST_THUMBNAIL_TEST_TAG), useUnmergedTree = true).onFirst()
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertEquals(listOf("https://example.org/story"), opened)
        assertFalse(state.currentNavigationRoute is SubshellRoute.Media)
        // A link without a preview is not a sensitive picture.
        assertFalse(postThumbnailSensitive(post(kind = PostKind.LINK, nsfw = true, image = null)))
    }

    // FEEDCARDAUDIT01_A_GRID_TILE_SHOWS_THE_POST_LABELS_V1 + A_GRID_TILE_HIDES_A_SPOILER_TEXT_V1
    @Test
    fun aGridTileMarksASpoilerAndKeepsItsTextCovered() {
        show(post(kind = PostKind.TEXT, spoiler = true, body = "The butler did it", image = null), PostLayout.GRID)
        assertEquals(0, count("The butler did it", substring = true))
        assertTrue(count(context.getString(io.github.brealorg.subshell.R.string.feed_spoiler)) >= 1)
        assertEquals("the title is shown once", 1, count("The title"))
    }

    // Labels do not make one tile taller than its neighbour (owner chose even rows).
    @Test
    fun aLabelledGridTileIsAsTallAsAPlainOne() {
        val state = state()
        val plain = post(kind = PostKind.TEXT, image = null, body = "plain")
        val labelled = plain.copy(id = "t3_other", pinned = true, nsfw = true, moderatorPost = true)
        composeRule.setContent {
            SubshellTheme {
                androidx.compose.foundation.layout.Row(androidx.compose.ui.Modifier.fillMaxWidth()) {
                    androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.weight(1f)) {
                        PostCard(post = plain, state = state, onOpen = {}, layout = PostLayout.GRID, modifier = androidx.compose.ui.Modifier.testTag("a"))
                    }
                    androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.weight(1f)) {
                        PostCard(post = labelled, state = state, onOpen = {}, layout = PostLayout.GRID, modifier = androidx.compose.ui.Modifier.testTag("b"))
                    }
                }
            }
        }
        composeRule.waitForIdle()
        fun height(tag: String) = composeRule.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().single().boundsInRoot.height
        assertEquals(height("a"), height("b"), 0.5f)
    }

    // FEEDCARDAUDIT01_A_CROSSPOSTS_SOURCE_FLAGS_COVER_ITS_THUMBNAIL_V1
    @Test
    fun aCrosspostOfNsfwMediaIsSensitive() {
        val source = CrosspostPreview(community = "nsfwsource", author = "a", title = "x", score = 1, id = "t3_src", nsfw = true)
        assertTrue(postThumbnailSensitive(post(kind = PostKind.IMAGE, crosspost = source)))
        assertFalse(postThumbnailSensitive(post(kind = PostKind.IMAGE)))
    }

    // FEEDCARDAUDIT01_THE_GRID_UNREAD_MARK_IS_THE_DOT_V1
    @Test
    fun theGridSaysUnreadWithTheDotAndReadsThePoints() {
        val state = state().apply { updateShowUnreadMarker(true) }
        show(post(), PostLayout.GRID, state)
        assertEquals(0, count("new", substring = true))
        assertTrue(
            composeRule.onAllNodes(
                hasContentDescription(context.getString(io.github.brealorg.subshell.R.string.feed_unread_post)),
                useUnmergedTree = true,
            ).fetchSemanticsNodes().isNotEmpty(),
        )
        val points = context.resources.getQuantityString(io.github.brealorg.subshell.R.plurals.points_count, 1200, 1200)
        assertTrue(composeRule.onAllNodes(hasContentDescription(points), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
    }

    // FEEDCARDAUDIT01_POST_LABELS_ARE_IN_THE_APPS_LANGUAGE_V1
    @Config(qualifiers = "nb-w411dp-h891dp-420dpi")
    @Test
    fun labelsAreInTheAppsLanguage() {
        show(post().copy(pinned = true), PostLayout.COMPACT)
        assertTrue(count("FESTET") >= 1)
        assertEquals(0, count("PINNED"))
        assertEquals(listOf(PostLabel.PINNED), postLabels(post().copy(pinned = true)))
    }

    // FEEDCARDAUDIT01_A_THUMBNAIL_DRAWS_IN_ITS_FIRST_FRAME_V1
    @Test
    fun aThumbnailInMemoryShowsInTheFirstFrameItIsComposed() {
        RemoteImageLoader.offlineImageStore = OfflineImageStore(directory).also { it.write(picture, png()) }
        val state = state()
        var shown by mutableStateOf(true)
        val p = post()
        composeRule.setContent {
            SubshellTheme {
                LazyColumn { if (shown) item { PostCard(post = p, state = state, onOpen = {}, layout = PostLayout.LIST) } }
            }
        }
        composeRule.waitUntil(10_000) {
            composeRule.onAllNodes(hasContentDescription("Image"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.runOnIdle { shown = false }
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false
        composeRule.runOnUiThread { shown = true }
        composeRule.mainClock.advanceTimeByFrame()
        assertTrue(
            "the picture is there in the row's first frame",
            composeRule.onAllNodes(hasContentDescription("Image"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty(),
        )
        composeRule.mainClock.autoAdvance = true
    }

    // FEEDCARDAUDIT01_AN_UNOPENABLE_LINK_SAYS_SO_V1
    @Test
    fun aLinkNoAppCanOpenSaysSo() {
        val notices = ViewportErrorHostState()
        show(
            post(kind = PostKind.LINK, url = "https://example.org/nowhere"),
            PostLayout.LIST,
            uriHandler = object : UriHandler { override fun openUri(uri: String) = throw IllegalStateException("no app") },
            notices = notices,
        )
        composeRule.onAllNodes(hasTestTag(POST_THUMBNAIL_TEST_TAG), useUnmergedTree = true).onFirst()
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertNotNull(notices.currentRequest)
    }

    // FEEDCARDAUDIT01_THE_LABELS_BELONG_TO_THE_POST_V1
    @Test
    fun theCommunityButtonDoesNotCarryThePostsLabels() {
        show(post(nsfw = true), PostLayout.COMPACT)
        val openCommunity = context.getString(io.github.brealorg.subshell.R.string.feed_open_community)
        val button = composeRule.onAllNodes(
            SemanticsMatcher("community button") { node ->
                node.config.getOrNull(SemanticsActions.OnClick)?.label == openCommunity
            },
        ).fetchSemanticsNodes().single()
        val text = button.config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString(" ") { it.text } +
            button.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().joinToString(" ")
        assertFalse("the community button reads: $text", text.contains("NSFW"))
        assertFalse("the letter avatar is not read beside the name: $text", text.contains("Icon for"))
    }

    // FEEDCARDAUDIT01_EVERY_LAYOUT_CAN_SHARE_A_POST_V1
    @Test
    fun aListPostCanBeShared() {
        show(post(), PostLayout.LIST)
        val share = context.getString(io.github.brealorg.subshell.R.string.feed_share)
        val actions = composeRule.onAllNodes(
            SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions),
        ).fetchSemanticsNodes().flatMap { it.config[SemanticsActions.CustomActions] }.map { it.label }
        assertTrue("TalkBack offers Share: $actions", share in actions)
        composeRule.onAllNodes(hasContentDescription(context.getString(io.github.brealorg.subshell.R.string.feed_post_actions))).onFirst().performClick()
        composeRule.waitForIdle()
        assertTrue(composeRule.onAllNodes(hasText(share)).fetchSemanticsNodes().isNotEmpty())
    }
}

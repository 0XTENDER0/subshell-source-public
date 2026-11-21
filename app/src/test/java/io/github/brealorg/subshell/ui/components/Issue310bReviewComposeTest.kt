package io.github.brealorg.subshell.ui.components

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import io.github.brealorg.subshell.media.VideoNetworkSnapshot
import io.github.brealorg.subshell.media.picturesNetworkMetered
import io.github.brealorg.subshell.ui.CommentPictureLoading
import io.github.brealorg.subshell.ui.commentPicturesLoadAutomatically
import io.github.brealorg.subshell.ui.theme.SubshellTheme
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Review of #310 (2026-11-21). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "en-w411dp-h891dp")
class Issue310bReviewComposeTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val picture = "look https://i.redd.it/abc123.png"
    private val held = CommentMediaPolicy(loadAutomatically = false)

    // ISSUE310B_PICTURES_READ_THE_NETWORK_ITSELF_V1
    @Test
    fun mobileDataAndroidHasNotValidatedStillHoldsPictures() {
        val unvalidatedMobile = VideoNetworkSnapshot(hasInternetCapability = true, validated = false, metered = true)
        assertEquals(true, picturesNetworkMetered(unvalidatedMobile, known = true))
        assertFalse(commentPicturesLoadAutomatically(CommentPictureLoading.WIFI_ONLY, metered = true))
        val wifi = VideoNetworkSnapshot(hasInternetCapability = true, validated = true, metered = false)
        assertEquals(false, picturesNetworkMetered(wifi, known = true))
        // Offline: pictures still come from the cache.
        assertEquals(false, picturesNetworkMetered(VideoNetworkSnapshot(), known = true))
    }

    @Test
    fun beforeTheNetworkIsKnownWifiOnlyWaits() {
        val mobile = VideoNetworkSnapshot(hasInternetCapability = true, validated = true, metered = true)
        assertNull(picturesNetworkMetered(mobile, known = false))
        assertFalse(commentPicturesLoadAutomatically(CommentPictureLoading.WIFI_ONLY, metered = null))
        assertTrue(commentPicturesLoadAutomatically(CommentPictureLoading.ALWAYS, metered = null))
    }

    // ISSUE310B_THE_SETTING_IS_FOR_COMMENTS_ONLY_V1
    @Test
    fun picturesOutsideCommentsShowWhateverTheSettingSays() {
        composeRule.setContent {
            SubshellTheme {
                CompositionLocalProvider(LocalCommentMediaPolicy provides held) {
                    PicturesOutsideComments { CommentContent(source = picture) }
                }
            }
        }
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithTag(COMMENT_MEDIA_PLACEHOLDER_TEST_TAG).fetchSemanticsNodes().size)
        assertEquals(1, composeRule.onAllNodesWithTag(COMMENT_PICTURE_TEST_TAG).fetchSemanticsNodes().size)
    }

    @Test
    fun theOpenPostTextAndTheReplyPreviewAreOutsideComments() {
        val root = File("src/main/java/io/github/brealorg/subshell/ui/components")
        val post = File(root, "Common.kt").readText()
        assertTrue(post.contains("PicturesOutsideComments {\n                        CommentContent(\n                            source = post.body,"))
        val composer = File(root, "CompactReplyComposer.kt").readText()
        assertTrue(composer.contains("PicturesOutsideComments {\n                CommentContent(source = text)"))
    }

    // ISSUE310B_NO_LONG_PRESS_WITHOUT_ACTIONS_V1
    @Test
    fun aProfilePlaceholderOffersNoLongPress() {
        composeRule.setContent {
            SubshellTheme {
                CompositionLocalProvider(LocalCommentMediaPolicy provides held) {
                    RemoteCommentMediaPreviews(source = picture)
                }
            }
        }
        composeRule.waitForIdle()
        val config = composeRule.onNodeWithTag(COMMENT_MEDIA_PLACEHOLDER_TEST_TAG).fetchSemanticsNode().config
        assertTrue(config.contains(SemanticsActions.OnClick))
        assertFalse(config.contains(SemanticsActions.OnLongClick))
    }

    @Test
    fun aCommentPlaceholderKeepsItsMediaActions() {
        composeRule.setContent {
            SubshellTheme {
                CompositionLocalProvider(LocalCommentMediaPolicy provides held) {
                    CommentContent(source = picture)
                }
            }
        }
        composeRule.waitForIdle()
        val config = composeRule.onNodeWithTag(COMMENT_MEDIA_PLACEHOLDER_TEST_TAG).fetchSemanticsNode().config
        assertTrue(config.contains(SemanticsActions.OnLongClick))
    }
}

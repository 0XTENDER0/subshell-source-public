package io.github.brealorg.subshell.ui.components

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import io.github.brealorg.subshell.model.RemoteCommentMediaKind
import io.github.brealorg.subshell.model.projectCommentContent
import io.github.brealorg.subshell.ui.CommentPictureLoading
import io.github.brealorg.subshell.ui.SubshellSettings
import io.github.brealorg.subshell.ui.commentPicturesLoadAutomatically
import io.github.brealorg.subshell.ui.theme.SubshellTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * ISSUE310_COMMENT_PICTURES_FOLLOW_A_SETTING_V1 (#310): pictures and GIFs in comments
 * always loaded, also on mobile data. Settings › Media & links › Load pictures in
 * comments: Always (default, as before) / Wi-Fi only / Tap to load; a picture that is
 * not loaded is a placeholder the reader taps, one at a time, and a comment GIF does not
 * play by itself where video autoplay would not.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "en-w411dp-h891dp")
class Issue310CommentPicturesComposeTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val picture = "look https://i.redd.it/abc123.png"
    private val gif = "lol https://i.redd.it/gif123.gif"

    private var policy by mutableStateOf(CommentMediaPolicy())

    private fun show(source: String) {
        composeRule.setContent {
            SubshellTheme {
                CompositionLocalProvider(LocalCommentMediaPolicy provides policy) {
                    CommentContent(source = source)
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun placeholders() =
        composeRule.onAllNodesWithTag(COMMENT_MEDIA_PLACEHOLDER_TEST_TAG).fetchSemanticsNodes().size

    private fun pictures() =
        composeRule.onAllNodesWithTag(COMMENT_PICTURE_TEST_TAG).fetchSemanticsNodes().size

    @Test
    fun theSourcesAreCommentMedia() {
        assertEquals(RemoteCommentMediaKind.IMAGE, projectCommentContent(picture).media.single().kind)
        assertEquals(RemoteCommentMediaKind.GIF, projectCommentContent(gif).media.single().kind)
    }

    @Test
    fun byDefaultAPictureLoadsAsBefore() {
        show(picture)
        assertEquals(0, placeholders())
        assertEquals(1, pictures())
    }

    @Test
    fun aPictureThatMayNotLoadIsAPlaceholderUntilTapped() {
        policy = CommentMediaPolicy(loadAutomatically = false)
        show(picture)
        assertEquals(1, placeholders())
        assertEquals("the picture is not even composed, so nothing is fetched", 0, pictures())

        composeRule.onNodeWithTag(COMMENT_MEDIA_PLACEHOLDER_TEST_TAG).performClick()
        composeRule.waitForIdle()
        assertEquals(0, placeholders())
        assertEquals(1, pictures())
    }

    @Test
    fun aPictureLoadsWhenTheNetworkAllowsItAgain() {
        policy = CommentMediaPolicy(loadAutomatically = false)
        show(picture)
        assertEquals(1, placeholders())
        policy = CommentMediaPolicy(loadAutomatically = true)
        composeRule.waitForIdle()
        assertEquals(0, placeholders())
        assertEquals(1, pictures())
    }

    @Test
    fun eachPictureIsLoadedOnItsOwn() {
        policy = CommentMediaPolicy(loadAutomatically = false)
        show("two https://i.redd.it/one111.png https://i.redd.it/two222.png")
        assertEquals(2, placeholders())
        composeRule.onAllNodesWithTag(COMMENT_MEDIA_PLACEHOLDER_TEST_TAG)[0].performClick()
        composeRule.waitForIdle()
        assertEquals(1, placeholders())
        assertEquals(1, pictures())
    }

    @Test
    fun aGifThatMayNotPlayByItselfIsPlayedByATap() {
        policy = CommentMediaPolicy(gifsPlay = false)
        show(gif)
        val gifNode = composeRule.onNodeWithTag(COMMENT_GIF_TEST_TAG)
        gifNode.assert(clickLabel("Play"))
        gifNode.performClick()
        composeRule.waitForIdle()
        gifNode.assert(clickLabel("Pause"))
    }

    @Test
    fun aGifThatMayPlayLeavesTheTapToTheComment() {
        show(gif)
        val config = composeRule.onNodeWithTag(COMMENT_GIF_TEST_TAG).fetchSemanticsNode().config
        assertFalse(config.contains(SemanticsActions.OnClick))
    }

    @Test
    fun aGifTheReaderTappedToLoadPlays() {
        policy = CommentMediaPolicy(loadAutomatically = false, gifsPlay = false)
        show(gif)
        composeRule.onNodeWithTag(COMMENT_MEDIA_PLACEHOLDER_TEST_TAG).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(COMMENT_GIF_TEST_TAG).assert(clickLabel("Pause"))
    }

    @Test
    fun theSettingReadsTheNetwork() {
        assertTrue(commentPicturesLoadAutomatically(CommentPictureLoading.ALWAYS, metered = true))
        assertTrue(commentPicturesLoadAutomatically(CommentPictureLoading.WIFI_ONLY, metered = false))
        assertFalse(commentPicturesLoadAutomatically(CommentPictureLoading.WIFI_ONLY, metered = true))
        assertFalse(commentPicturesLoadAutomatically(CommentPictureLoading.TAP_TO_LOAD, metered = false))
    }

    @Test
    fun theSettingIsInTheBackupAndOlderBackupsGetAlways() {
        val stored = SubshellSettings(commentPictureLoading = CommentPictureLoading.TAP_TO_LOAD).toStorageMap()
        assertEquals("TAP_TO_LOAD", stored[SubshellSettings.COMMENT_PICTURE_LOADING])
        assertEquals(
            CommentPictureLoading.TAP_TO_LOAD,
            SubshellSettings.fromStorageMap(stored).commentPictureLoading,
        )
        val older = stored - SubshellSettings.COMMENT_PICTURE_LOADING
        assertEquals(CommentPictureLoading.ALWAYS, SubshellSettings.fromStorageMap(older).commentPictureLoading)
    }

    private fun clickLabel(label: String) = SemanticsMatcher("click label is $label") { node ->
        node.config.getOrElseNullable(SemanticsActions.OnClick) { null }?.label == label
    }
}

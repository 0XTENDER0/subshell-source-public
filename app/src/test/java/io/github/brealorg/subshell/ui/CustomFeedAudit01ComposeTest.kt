package io.github.brealorg.subshell.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performScrollToNode
import io.github.brealorg.subshell.R
import io.github.brealorg.subshell.data.account.CustomFeedPostsUiState
import io.github.brealorg.subshell.data.account.CustomFeedSummary
import io.github.brealorg.subshell.harness.ProvideTestVideoPlayback
import io.github.brealorg.subshell.model.Post
import io.github.brealorg.subshell.model.PostKind
import io.github.brealorg.subshell.ui.screens.CustomFeedBrowser
import io.github.brealorg.subshell.ui.screens.customFeedVisibilityText
import io.github.brealorg.subshell.ui.theme.SubshellTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * CUSTOMFEEDAUDIT01 (code review of custom feeds, 2026-11-27): a feed while the shared posts slot
 * still holds another one, and the feed texts in Norwegian.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class CustomFeedAudit01ComposeTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val feed = CustomFeedSummary("/user/me/m/films/", "films", "", "private", listOf("movies"))

    private fun post(index: Int) = Post(
        id = "t3_p$index",
        community = "movies",
        author = "someone",
        age = "1h",
        title = "Film post $index",
        score = 1,
        comments = 0,
        kind = PostKind.TEXT,
    )

    private val ownPosts = CustomFeedPostsUiState(
        accountStableId = "reddit:me",
        feedPath = feed.path,
        posts = (0 until 40).map(::post),
        nextCursor = null,
        contentRevision = 1L,
    )
    private val anotherFeed = CustomFeedPostsUiState(accountStableId = "reddit:me", feedPath = "/user/me/m/other/", loading = true)

    private fun render(initial: CustomFeedPostsUiState) = mutableStateOf(initial).also { posts ->
        composeRule.setContent {
            ProvideTestVideoPlayback {
                SubshellTheme {
                    CustomFeedBrowser(
                        modifier = androidx.compose.ui.Modifier,
                        state = SubshellState(),
                        accountStableId = "reddit:me",
                        feed = feed,
                        postsState = posts.value,
                        contentPadding = PaddingValues(),
                        onBack = {},
                        onRefresh = {},
                        onLoadInitial = {},
                        onAppend = {},
                    )
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun shown(text: String) = composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    // CUSTOMFEEDAUDIT01_A_FEED_WAITS_FOR_ITS_OWN_POSTS_V1
    @Test
    fun aFeedWhosePostsAreNotThereYetDoesNotSayItIsEmpty() {
        render(anotherFeed)

        assertTrue(!shown("No posts in this feed"))
    }

    @Test
    fun aFeedKeepsItsPlaceWhileAnotherFeedHoldsThePosts() {
        val posts = render(ownPosts)
        composeRule.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText("Film post 30"))
        composeRule.waitForIdle()

        composeRule.runOnIdle { posts.value = anotherFeed }
        composeRule.waitForIdle()
        composeRule.runOnIdle { posts.value = ownPosts }
        composeRule.waitForIdle()

        assertTrue(shown("Film post 30"))
        assertTrue(!shown("Film post 0"))
    }
}

/** CUSTOMFEEDAUDIT01_CUSTOM_FEED_TEXTS_ARE_RESOURCES_V1 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "nb")
class CustomFeedAudit01NorwegianTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun visibilityAndCountReadNorwegian() {
        var visibility = ""
        var count = ""
        composeRule.setContent {
            visibility = customFeedVisibilityText("private")
            count = pluralStringResource(R.plurals.custom_feeds_count, 3, 3)
            Text(visibility)
        }
        composeRule.waitForIdle()

        assertEquals("Privat", visibility)
        assertEquals("3 feeder", count)
    }
}

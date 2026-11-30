package io.github.brealorg.subshell.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import io.github.brealorg.subshell.model.Post
import io.github.brealorg.subshell.model.PostKind
import io.github.brealorg.subshell.topics.CommunityTopics
import io.github.brealorg.subshell.ui.screens.ContentFiltersScreen
import io.github.brealorg.subshell.ui.screens.TopicFilterActions
import io.github.brealorg.subshell.ui.theme.SubshellTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * ISSUE318_A_TOPIC_SHOWS_WHAT_IT_WOULD_HIDE_V1 / ISSUE318_A_COMMUNITY_IS_HIDDEN_BY_WHAT_IT_SAYS_IT_IS_V1
 * (#318): the editor shows which communities a word would hide before it is
 * added, lists what the topics name, and "Don't hide" keeps one out; a joined
 * one says it stays. The Home screen hides a topic's community in Popular and
 * All only.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class Issue318TopicFilterComposeTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Before
    fun setUp() = CommunityTopics.clear()

    @After
    fun tearDown() = CommunityTopics.clear()

    private fun post(community: String) = Post(
        id = "t3_$community",
        community = community,
        author = "someone",
        age = "1h",
        title = "A post",
        score = 1,
        comments = 0,
        kind = PostKind.TEXT,
    )

    @Test
    fun theHomeScreenHidesATopicsCommunityInPopularAndAllOnly() {
        val hidden = setOf("animeirl")
        val filters = ContentFilters()
        assertTrue(homeFiltersHide(filters, FeedSource.ALL) { it in hidden }(post("animeirl")))
        assertTrue(homeFiltersHide(filters, FeedSource.POPULAR) { it in hidden }(post("animeirl")))
        assertFalse(homeFiltersHide(filters, FeedSource.HOME) { it in hidden }(post("animeirl")))
        assertFalse(homeFiltersHide(filters, FeedSource.SAVED) { it in hidden }(post("animeirl")))
        assertFalse(homeFiltersHide(filters, FeedSource.ALL) { it in hidden }(post("kotlin")))
        // The other filters still apply everywhere.
        assertTrue(homeFiltersHide(filters.adding(ContentFilterType.COMMUNITY, "kotlin"), FeedSource.HOME) { false }(post("kotlin")))
    }

    @Test
    fun theEditorShowsWhatAWordWouldHideAndDontHideKeepsOneOut() {
        CommunityTopics.record(
            listOf(
                "politics" to "Politics | /r/Politics is for news and discussion about U.S. politics.",
                "mademesmile" to "MadeMeSmile | Things that made you smile. No politics, AI, or sad posts",
                "aussie" to "Aussie | Australian news, politics and culture.",
                "joinedone" to "Joined One | politics for members",
                "cooking" to "Cooking | Recipes",
            ),
        )
        CommunityTopics.configure(emptySet(), emptySet(), joined = setOf("joinedone"))
        var filters by mutableStateOf(ContentFilters())
        val actions = TopicFilterActions(
            onAdd = { filters = filters.addingTopic(it) },
            onRemove = { filters = filters.removingTopic(it) },
            onKeepOut = { filters = filters.addingTopicException(it) },
            onLetHide = { filters = filters.removingTopicException(it) },
        )
        composeRule.setContent {
            SubshellTheme {
                ContentFiltersScreen(
                    filters = filters,
                    onAdd = { _, _, _ -> },
                    onRemove = { _, _, _ -> },
                    onBack = {},
                    topicActions = actions,
                    joinedCommunities = setOf("joinedone"),
                )
            }
        }
        composeRule.onNodeWithText("Topics").performClick()
        composeRule.waitForIdle()

        // Before adding: what it would hide, without the negated one.
        composeRule.onNodeWithText("Word or phrase").performTextInput("politics")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Would hide: r/aussie, r/joinedone, r/politics").assertExists()

        composeRule.onNode(androidx.compose.ui.test.hasContentDescription("Add topic")).performClick()
        composeRule.waitForIdle()
        assertEquals(setOf("politics"), filters.topics)
        composeRule.onNodeWithText("Communities they name · 3").assertExists()
        composeRule.onNodeWithText("You joined it, so it stays: names “politics”").assertExists()
        assertEquals(0, composeRule.onAllNodesWithText("r/mademesmile").fetchSemanticsNodes().size)

        // "Don't hide" on r/aussie (the first row that offers it).
        composeRule.onAllNodesWithText("Don't hide")[0].performClick()
        composeRule.waitForIdle()
        assertEquals(setOf("aussie"), filters.topicExceptions)
        composeRule.onNodeWithText("Not hidden by you: names “politics”").assertExists()
    }
}

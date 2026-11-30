package io.github.brealorg.subshell.ui.screens

import android.app.Application
import android.content.Context
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import io.github.brealorg.subshell.communityposts.COMMUNITY_POST_SEEN_PREFERENCES
import io.github.brealorg.subshell.communityposts.CommunityActivityStore
import io.github.brealorg.subshell.communityposts.communityActivityEntry
import io.github.brealorg.subshell.data.account.RedditInboxUiState
import io.github.brealorg.subshell.data.cache.CachePayloadSeal
import io.github.brealorg.subshell.data.cache.CipherCachePayloadSeal
import io.github.brealorg.subshell.data.cache.SoftwareAesCipher
import io.github.brealorg.subshell.data.account.AccountSessionSource
import io.github.brealorg.subshell.data.account.AccountSessionState
import io.github.brealorg.subshell.data.account.AccountSessionSummary
import io.github.brealorg.subshell.model.ActivityKind
import io.github.brealorg.subshell.model.InboxItem
import io.github.brealorg.subshell.model.Post
import io.github.brealorg.subshell.model.PostKind
import io.github.brealorg.subshell.ui.SubshellRoute
import io.github.brealorg.subshell.ui.SubshellState
import io.github.brealorg.subshell.harness.ensureWorkManagerInitialized
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * ISSUE322_ACTIVITY_LISTS_WHAT_WATCHED_COMMUNITIES_BROUGHT_V1 (#322): Activity lists what
 * watched communities brought beside Reddit's items; a group opens its posts, one post
 * opens it, and marking read stays on the device (nothing is sent to Reddit).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "en-w411dp-h891dp")
class Issue322CommunityActivityComposeTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val account = AccountSessionSummary(
        stableId = "reddit:first",
        username = "first_user",
        source = AccountSessionSource.AUTHENTICATED,
        state = AccountSessionState.CONNECTED,
        providerLabel = "Reddit",
    )
    private val sealBefore = CachePayloadSeal.production
    private val now = System.currentTimeMillis()

    @Before
    fun setUp() {
        CachePayloadSeal.production = { CipherCachePayloadSeal(SoftwareAesCipher(keyByte = 1)) }
        context.getSharedPreferences(COMMUNITY_POST_SEEN_PREFERENCES, Context.MODE_PRIVATE).edit().clear().commit()
        ensureWorkManagerInitialized(context)
    }

    @After
    fun tearDown() {
        CachePayloadSeal.production = sealBefore
    }

    private fun post(id: String, community: String) = Post(
        id = "t3_$id", community = community, author = "someone", age = "1m", title = "Post $id",
        score = 1, comments = 0, kind = PostKind.TEXT, permalink = "/r/$community/comments/$id/slug/",
    )

    @Test
    fun activityListsWhatWatchedCommunitiesBroughtAndKeepsItOnTheDevice() {
        val store = CommunityActivityStore(context)
        store.record(
            account.stableId,
            listOf(post("a", "kotlin"), post("b", "kotlin")).map { it.communityActivityEntry("kotlin", now - 60_000) } +
                post("c", "android").communityActivityEntry("android", now - 120_000),
            nowEpochMillis = now,
        )
        val state = SubshellState(
            initialAccountSessions = listOf(account),
            initialActiveAccountId = account.stableId,
            initialInteractionSideConfigured = true,
        )
        val sentToReddit = mutableListOf<String>()
        val reddit = listOf(
            InboxItem(id = "t1_r", kind = ActivityKind.REPLY, title = "", sender = "alice", age = "1h", preview = "A reply", unread = true, createdEpochSeconds = now / 1000 - 3_600),
        )
        var selection: InboxContextualSelection? = null
        composeRule.setContent {
            InboxScreen(
                state = state,
                redditInboxState = RedditInboxUiState(accountStableId = account.stableId, items = reddit, loaded = true),
                onMarkRedditInboxRead = { _, id -> sentToReddit += id },
                onResolveRedditInboxTarget = { _, postId, onResolved -> onResolved(post(postId, "android")) },
                onContextualSelectionChanged = { selection = it },
            )
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("2 new posts in r/kotlin").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("New post in r/android").assertExists()
        composeRule.onAllNodesWithText("A reply", substring = true).onFirst().assertExists()

        // A group opens its posts.
        composeRule.onNodeWithText("2 new posts in r/kotlin").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Post a").assertExists()
        composeRule.onNodeWithText("Post b").assertExists()
        composeRule.onNodeWithText("Post a").performClick()
        composeRule.waitForIdle()
        composeRule.waitUntil(5_000) { store.entries(account.stableId, now).single { it.thingId == "a" }.read }
        assertTrue(state.currentNavigationRoute is SubshellRoute.Post)
        assertEquals("nothing went to Reddit", emptyList<String>(), sentToReddit)

        // Marked read from a selection: on the device only.
        composeRule.runOnIdle { state.navigateBack() }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("New post in r/android").performTouchInput { longClick() }
        composeRule.waitForIdle()
        composeRule.runOnIdle { selection?.onMarkRead?.invoke() }
        composeRule.waitUntil(5_000) { store.entries(account.stableId, now).single { it.thingId == "c" }.read }
        assertEquals(emptyList<String>(), sentToReddit)
    }
}

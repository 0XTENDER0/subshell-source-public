package io.github.brealorg.subshell.ui.screens

import android.app.Application
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.core.app.ApplicationProvider
import io.github.brealorg.subshell.data.FakeSubshellRepository
import io.github.brealorg.subshell.data.account.AccountSessionSource
import io.github.brealorg.subshell.data.account.AccountSessionState
import io.github.brealorg.subshell.data.account.AccountSessionSummary
import io.github.brealorg.subshell.data.account.RedditSubscriptionsUiState
import io.github.brealorg.subshell.harness.ProvideTestVideoPlayback
import io.github.brealorg.subshell.harness.RetryOnRobolectricRendererFlake
import io.github.brealorg.subshell.harness.ensureWorkManagerInitialized
import io.github.brealorg.subshell.ui.SubshellState
import io.github.brealorg.subshell.ui.theme.SubshellTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * ISSUE321_YOUR_OWN_PROFILE_IS_NOT_SOMEONE_YOU_FOLLOW_V1: Reddit subscribes every account to
 * its own `u_` profile; You › Library › Following leaves the reader's own name out.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class Issue321OwnProfileNotFollowedComposeTest {
    private val composeRule = createComposeRule()

    @get:Rule
    val rules: RuleChain = RuleChain
        .outerRule(RetryOnRobolectricRendererFlake())
        .around(composeRule)

    private val account = AccountSessionSummary(
        stableId = "reddit:b",
        username = "someone",
        source = AccountSessionSource.AUTHENTICATED,
        state = AccountSessionState.CONNECTED,
        providerLabel = "Reddit",
    )

    @Test
    fun theOwnNameIsLeftOutWhateverItsCase() {
        assertEquals(listOf("alice", "Bob"), usersYouFollow(setOf("Bob", "SomeOne", "alice"), "someone"))
        assertEquals(listOf("alice"), usersYouFollow(setOf("alice", "someone"), "u/someone"))
        assertEquals(listOf("alice", "someone"), usersYouFollow(setOf("someone", "alice"), null))
    }

    @Test
    fun theFollowingTabDoesNotListTheReader() {
        ensureWorkManagerInitialized(ApplicationProvider.getApplicationContext<Application>())
        val state = SubshellState(
            repository = FakeSubshellRepository(),
            initialAccountSessions = listOf(account),
            initialActiveAccountId = account.stableId,
            initialInteractionSideConfigured = true,
        )
        state.selectUserProfileTab("someone", 9) // PROFILE_FOLLOWING_TAB
        composeRule.setContent {
            ProvideTestVideoPlayback {
                SubshellTheme {
                    UserProfileScreen(
                        username = "someone",
                        state = state,
                        follows = ProfileFollowEntryPoints(
                            subscriptions = RedditSubscriptionsUiState(
                                accountStableId = account.stableId,
                                loaded = true,
                                followedUsernames = setOf("someone", "alice"),
                            ),
                        ),
                    )
                }
            }
        }
        composeRule.waitForIdle()

        assertTrue(composeRule.onAllNodesWithText("u/alice", substring = true).fetchSemanticsNodes().isNotEmpty())
        // One row, one Unfollow: the reader's own name (also in the header) has no row.
        assertEquals(1, composeRule.onAllNodesWithText("Unfollow").fetchSemanticsNodes().size)
    }
}

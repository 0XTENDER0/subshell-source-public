package io.github.brealorg.subshell.ui.screens

import android.app.Application
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.core.app.ApplicationProvider
import io.github.brealorg.subshell.data.FakeSubshellRepository
import io.github.brealorg.subshell.data.IdentityMetadataRepository
import io.github.brealorg.subshell.data.RepositoryLoadOperation
import io.github.brealorg.subshell.data.RepositoryResult
import io.github.brealorg.subshell.data.account.AccountSessionSource
import io.github.brealorg.subshell.data.account.AccountSessionState
import io.github.brealorg.subshell.data.account.AccountSessionSummary
import io.github.brealorg.subshell.data.account.ContentSafetyFailureKind
import io.github.brealorg.subshell.data.account.RedditBlockedAccountsUiState
import io.github.brealorg.subshell.data.account.RedditFeedUiFailureKind
import io.github.brealorg.subshell.data.account.RedditFeedUiState
import io.github.brealorg.subshell.data.account.RedditSubscriptionsUiFailureKind
import io.github.brealorg.subshell.data.account.RedditSubscriptionsUiState
import io.github.brealorg.subshell.data.redditUserSubmittedPostFeedQueryKey
import io.github.brealorg.subshell.harness.ProvideTestVideoPlayback
import io.github.brealorg.subshell.harness.RetryOnRobolectricRendererFlake
import io.github.brealorg.subshell.harness.ensureWorkManagerInitialized
import io.github.brealorg.subshell.model.Community
import io.github.brealorg.subshell.model.UserFixture
import io.github.brealorg.subshell.ui.SubshellState
import io.github.brealorg.subshell.ui.theme.SubshellTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * PROFILEAUDIT01 (code review of profile pages, 2026-11-27): a profile's posts after a failed
 * refresh, the Blocked and Following tabs when Reddit cannot be read, and the follower count.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class ProfileAudit01ComposeTest {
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

    private class Identities(private val followers: String) : IdentityMetadataRepository {
        override fun cachedCommunityIdentity(name: String): Community? = null
        override suspend fun refreshCommunityIdentity(name: String, fallback: Community) = RepositoryResult.Content(fallback)
        override fun cachedUserIdentity(username: String): UserFixture? = null
        override suspend fun refreshUserIdentity(username: String, fallback: UserFixture): RepositoryResult<UserFixture> =
            RepositoryResult.Content(fallback.copy(karma = "5 karma", followers = followers))
    }

    private fun state(identities: IdentityMetadataRepository? = null): SubshellState {
        ensureWorkManagerInitialized(ApplicationProvider.getApplicationContext<Application>())
        return SubshellState(
            repository = FakeSubshellRepository(),
            identityMetadataRepository = identities,
            initialAccountSessions = listOf(account),
            initialActiveAccountId = account.stableId,
            initialInteractionSideConfigured = true,
        )
    }

    private fun shown(text: String) = composeRule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()

    // PROFILEAUDIT01_A_FAILED_PROFILE_POSTS_REFRESH_DOES_NOT_CRASH_V1: posts on screen, then a
    // refresh fails; the error was built by casting a resource text to plain text.
    @Test
    fun aFailedRefreshWithPostsOnScreenDoesNotCrash() {
        val state = state()
        state.selectUserProfileTab("alice", 0)
        val failed = RedditFeedUiState(
            accountStableId = account.stableId,
            queryKey = redditUserSubmittedPostFeedQueryKey(account.stableId, "alice", state.profilePostsOrder),
            failedOperation = RepositoryLoadOperation.REFRESH,
            failureKind = RedditFeedUiFailureKind.TRANSPORT,
            failureRetryable = true,
        )
        composeRule.setContent {
            ProvideTestVideoPlayback { SubshellTheme { UserProfileScreen(username = "alice", state = state, redditFeedState = failed) } }
        }
        composeRule.waitForIdle()

        assertTrue(state.postPagingSnapshot(failed.queryKey!!).items.isNotEmpty())
    }

    // PROFILEAUDIT01_A_FAILED_BLOCKED_LIST_IS_NOT_ASKED_FOR_AGAIN_AND_AGAIN_V1
    @Test
    fun aBlockedListThatFailsIsAskedForOnceAndThenWaitsForRetry() {
        val state = state()
        state.selectUserProfileTab("someone", 6)
        val blocked = mutableStateOf(RedditBlockedAccountsUiState())
        var refreshes = 0
        composeRule.setContent {
            ProvideTestVideoPlayback {
                SubshellTheme {
                    UserProfileScreen(
                        username = "someone",
                        state = state,
                        blockedAccountsState = blocked.value,
                        onRefreshBlockedAccounts = { id ->
                            refreshes += 1
                            blocked.value = RedditBlockedAccountsUiState(
                                accountStableId = id,
                                inProgress = true,
                                inProgressOperation = RepositoryLoadOperation.REFRESH,
                            )
                        },
                    )
                }
            }
        }
        composeRule.waitForIdle()
        repeat(3) {
            composeRule.runOnIdle {
                blocked.value = RedditBlockedAccountsUiState(
                    accountStableId = account.stableId,
                    failureKind = ContentSafetyFailureKind.TRANSPORT,
                    retryable = true,
                )
            }
            composeRule.waitForIdle()
        }

        assertEquals(1, refreshes)
        assertTrue(shown("Retry"))
    }

    private fun following(subscriptions: RedditSubscriptionsUiState, refreshes: MutableList<Pair<String, Boolean>>) =
        mutableStateOf(subscriptions).also { holder ->
            val state = state()
            state.selectUserProfileTab("someone", 9)
            composeRule.setContent {
                ProvideTestVideoPlayback {
                    SubshellTheme {
                        UserProfileScreen(
                            username = "someone",
                            state = state,
                            follows = ProfileFollowEntryPoints(
                                subscriptions = holder.value,
                                onRefresh = { id, force -> refreshes += id to force },
                            ),
                        )
                    }
                }
            }
            composeRule.waitForIdle()
        }

    // PROFILEAUDIT01_WHO_YOU_FOLLOW_IS_READ_UNTIL_IT_IS_KNOWN_V1
    @Test
    fun theFollowingTabSaysWhenTheListCouldNotBeRead() {
        following(
            RedditSubscriptionsUiState(
                accountStableId = account.stableId,
                failureKind = RedditSubscriptionsUiFailureKind.TRANSPORT,
                failureRetryable = true,
            ),
            mutableListOf(),
        )

        assertTrue(shown("Couldn't load who you follow"))
        assertTrue(!shown("Loading who you follow"))
    }

    @Test
    fun aReadThatEndsWithoutTheListIsFollowedByOneThatAsks() {
        val refreshes = mutableListOf<Pair<String, Boolean>>()
        val subscriptions = following(
            RedditSubscriptionsUiState(accountStableId = account.stableId, loading = true),
            refreshes,
        )
        assertEquals(emptyList<Pair<String, Boolean>>(), refreshes)

        composeRule.runOnIdle {
            subscriptions.value = RedditSubscriptionsUiState(accountStableId = account.stableId, fromCache = true, loaded = true)
        }
        composeRule.waitForIdle()

        assertEquals(listOf(account.stableId to true), refreshes)
    }

    @Test
    fun anotherProfileAsksForTheListItsFollowButtonNeeds() {
        val refreshes = mutableListOf<Pair<String, Boolean>>()
        val state = state()
        composeRule.setContent {
            ProvideTestVideoPlayback {
                SubshellTheme {
                    UserProfileScreen(
                        username = "alice",
                        state = state,
                        follows = ProfileFollowEntryPoints(onRefresh = { id, force -> refreshes += id to force }),
                    )
                }
            }
        }
        composeRule.waitForIdle()

        assertEquals(listOf(account.stableId to true), refreshes)
    }

    // PROFILEAUDIT01_REDDITS_FOLLOWER_COUNT_IS_SHOWN_AS_IS_V1: a local follow from signed-out use
    // is not added to Reddit's count.
    @Test
    fun aSignedInProfileShowsRedditsFollowerCount() {
        val state = state(Identities(followers = "10"))
        runBlocking { state.ensureUserIdentity("alice") }
        state.followedUsernames.add("alice")
        composeRule.setContent {
            ProvideTestVideoPlayback { SubshellTheme { UserProfileScreen(username = "alice", state = state) } }
        }
        composeRule.waitForIdle()

        assertTrue(composeRule.onAllNodesWithText("10").fetchSemanticsNodes().isNotEmpty())
        assertTrue(composeRule.onAllNodesWithText("11").fetchSemanticsNodes().isEmpty())
    }
}

package io.github.brealorg.subshell.ui.screens

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import io.github.brealorg.subshell.data.FakeSubshellRepository
import io.github.brealorg.subshell.data.IdentityMetadataRepository
import io.github.brealorg.subshell.data.RedditAccountHistoryKind
import io.github.brealorg.subshell.data.RepositoryPageRequest
import io.github.brealorg.subshell.data.RepositoryResult
import io.github.brealorg.subshell.data.SampleData
import io.github.brealorg.subshell.data.SubshellRepository
import io.github.brealorg.subshell.data.account.AccountSessionSource
import io.github.brealorg.subshell.data.account.AccountSessionState
import io.github.brealorg.subshell.data.account.AccountSessionSummary
import io.github.brealorg.subshell.data.account.RedditAccountHistoryUiState
import io.github.brealorg.subshell.data.account.RedditUserBlockRequest
import io.github.brealorg.subshell.data.account.localFixtureAccountSummaries
import io.github.brealorg.subshell.data.error.FailureDetails
import io.github.brealorg.subshell.data.redditAccountHistoryQueryKey
import io.github.brealorg.subshell.harness.RetryOnRobolectricRendererFlake
import io.github.brealorg.subshell.harness.ensureWorkManagerInitialized
import io.github.brealorg.subshell.harness.testVideoPlaybackCoordinator
import io.github.brealorg.subshell.media.LocalVideoPlaybackCoordinator
import io.github.brealorg.subshell.media.VideoPlaybackCoordinator
import io.github.brealorg.subshell.model.Community
import io.github.brealorg.subshell.model.Post
import io.github.brealorg.subshell.model.PostKind
import io.github.brealorg.subshell.model.UserFixture
import io.github.brealorg.subshell.ui.ProfileActivityEvidence
import io.github.brealorg.subshell.ui.SubshellRoute
import io.github.brealorg.subshell.ui.SubshellState
import io.github.brealorg.subshell.ui.components.PostCard
import io.github.brealorg.subshell.ui.theme.SubshellTheme
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * STEP3 (profileuser01, useraction01a1): another user's profile while signed
 * in. An empty Posts or Comments list says "No public profile …" until there is
 * evidence of public activity of that kind — then it says profile privacy may be
 * enabled, for that kind only. A profile Reddit answers 404 for is unavailable:
 * no stats, no Block/Follow, no banner label. Block asks first and sends one
 * request; a local account follows locally. A post's author row opens the
 * profile and records post evidence.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class Step3PublicProfileComposeTest {
    private val composeRule = createComposeRule()

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(RetryOnRobolectricRendererFlake()).around(composeRule)

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val account = AccountSessionSummary(
        stableId = "reddit:me",
        username = "me_user",
        source = AccountSessionSource.AUTHENTICATED,
        state = AccountSessionState.CONNECTED,
        providerLabel = "Reddit",
    )
    private val askedUsers = CopyOnWriteArrayList<String>()

    private fun identities(userStatus: Int? = null) = object : IdentityMetadataRepository {
        override fun cachedCommunityIdentity(name: String): Community? = null
        override suspend fun refreshCommunityIdentity(name: String, fallback: Community) = RepositoryResult.Content(fallback)
        override suspend fun refreshCommunityIdentities(fallbacks: List<Community>): RepositoryResult<List<Community>> =
            RepositoryResult.Content(fallbacks)
        override fun cachedUserIdentity(username: String): UserFixture? = null
        override suspend fun refreshUserIdentity(username: String, fallback: UserFixture): RepositoryResult<UserFixture> {
            askedUsers += username
            return if (userStatus != null) {
                RepositoryResult.Error(message = "HTTP $userStatus", failureDetails = FailureDetails(httpStatusCode = userStatus))
            } else {
                RepositoryResult.Content(fallback)
            }
        }
    }

    private fun signedIn(userStatus: Int? = null): SubshellState {
        ensureWorkManagerInitialized(context)
        return SubshellState(
            repository = NoSubmittedPostsRepository(),
            identityMetadataRepository = identities(userStatus),
            initialAccountSessions = listOf(account),
            initialActiveAccountId = account.stableId,
            initialInteractionSideConfigured = true,
        )
    }

    private fun aliceComments(loaded: Boolean = true) = RedditAccountHistoryUiState(
        accountStableId = account.stableId,
        username = "alice",
        kind = RedditAccountHistoryKind.COMMENTS,
        queryKey = redditAccountHistoryQueryKey(account.stableId, "alice", RedditAccountHistoryKind.COMMENTS),
        comments = emptyList(),
        loaded = loaded,
    )

    private fun showProfile(state: SubshellState, username: () -> String = { "alice" }) {
        val coordinator = testVideoPlaybackCoordinator(context)
        composeRule.setContent {
            SubshellTheme {
                CompositionLocalProvider(LocalVideoPlaybackCoordinator provides coordinator) {
                    UserProfileScreen(
                        username = username(),
                        state = state,
                        onBack = {},
                        redditAccountHistoryState = aliceComments(),
                    )
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun shown(text: String, substring: Boolean = false) =
        composeRule.onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().size

    private fun click(matcher: SemanticsMatcher) {
        composeRule.onNode(matcher).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
    }

    @Test
    fun anEmptyListSaysPrivacyMayBeEnabledOnlyForTheKindWithEvidence() {
        val state = signedIn().also { it.selectUserProfileTab("alice", 0) }
        showProfile(state)

        assertEquals(1, shown("No public profile posts"))
        assertEquals(0, shown("Profile privacy may be enabled"))
        // The available profile keeps its banner placeholder label.
        assertEquals(1, shown("No profile banner"))

        composeRule.runOnIdle { state.openUser("alice", ProfileActivityEvidence.POST) }
        composeRule.waitForIdle()
        assertEquals(1, shown("Profile privacy may be enabled"))
        assertEquals(0, shown("No public profile posts"))

        // Post evidence says nothing about comments.
        composeRule.runOnIdle { state.selectUserProfileTab("alice", 1) }
        composeRule.waitForIdle()
        assertEquals(1, shown("No public profile comments"))
        assertEquals(0, shown("Profile privacy may be enabled"))

        composeRule.runOnIdle { state.openUser("alice", ProfileActivityEvidence.COMMENT) }
        composeRule.waitForIdle()
        assertEquals(1, shown("Profile privacy may be enabled"))
        assertEquals(0, shown("No public profile comments"))
    }

    @Test
    fun aProfileRedditCannotFindIsUnavailableWithoutStatsOrActions() {
        val state = signedIn(userStatus = 404).also { it.selectUserProfileTab("alice", 0) }
        showProfile(state)
        composeRule.waitUntil(5_000) { state.publicUserProfileUnavailable("alice") }
        composeRule.waitForIdle()

        assertTrue(askedUsers.toString(), "alice" in askedUsers)
        assertEquals(1, shown("Profile unavailable"))
        assertEquals(1, shown("Unavailable on Reddit"))
        assertEquals(0, shown("Redditor for", substring = true))
        // karma, account age and followers all read "—"; the placeholder's "2y" is gone.
        assertEquals(3, shown("—"))
        assertEquals(0, shown("2y"))
        assertEquals(0, shown("Block"))
        assertEquals(0, shown("Follow"))
        assertEquals(0, shown("No profile banner"))
        assertEquals(0, shown("No public profile posts"))
    }

    // ISSUE321 (successor): Block is in the profile's one "Follow ▾" menu; it still asks first
    // and sends one request, and your own profile still has no actions.
    @Test
    fun blockAsksFirstAndSendsOneRequestAndYourOwnProfileHasNoBlock() {
        val state = signedIn().also { it.selectUserProfileTab("alice", 0) }
        val blocks = CopyOnWriteArrayList<RedditUserBlockRequest>()
        state.setAuthenticatedContentSafetyRequesters(
            postVisibilityRequester = {},
            reportRequester = {},
            userBlockRequester = { request -> blocks += request },
        )
        val username = mutableStateOf("alice")
        showProfile(state) { username.value }
        assertEquals(0, shown("Block"))

        click(hasText("Follow") and hasClickAction())
        click(hasText("Block") and hasClickAction())
        assertEquals(1, shown("Block u/alice?"))
        click(hasText("Cancel") and hasAnyAncestor(isDialog()))
        assertEquals(0, shown("Block u/alice?"))
        assertTrue(blocks.isEmpty())

        click(hasText("Follow") and hasClickAction())
        click(hasText("Block") and hasClickAction())
        click(hasText("Block") and hasAnyAncestor(isDialog()))
        assertEquals(listOf(RedditUserBlockRequest(accountStableId = "reddit:me", username = "alice", blocked = true)), blocks.toList())

        composeRule.runOnIdle { username.value = "me_user" }
        composeRule.waitForIdle()
        assertEquals(0, shown("Follow"))
        assertEquals(0, shown("Following"))
    }

    // ISSUE321 (successor): a local account's Follow is the menu's first row; no Block.
    @Test
    fun aLocalAccountFollowsInsteadOfBlocking() {
        ensureWorkManagerInitialized(context)
        val local = localFixtureAccountSummaries(listOf("root"))
        val state = SubshellState(
            repository = NoSubmittedPostsRepository(),
            initialAccountSessions = local + account,
            initialActiveAccountId = local.first().stableId,
            initialInteractionSideConfigured = true,
        ).also { it.selectUserProfileTab("alice", 0) }
        showProfile(state)

        assertFalse(state.isFollowingUser("alice"))
        click(hasText("Follow") and hasClickAction())
        assertEquals(0, shown("Block"))
        click(hasText("Follow") and hasClickAction() and hasAnyAncestor(isPopup()))

        assertTrue(state.isFollowingUser("alice"))
        assertEquals(1, shown("Following"))
    }

    @Test
    fun aPostsAuthorRowOpensTheProfileAndRecordsPostEvidence() {
        val state = signedIn()
        val post: Post = SampleData.posts.first { it.kind == PostKind.TEXT }.copy(author = "alice")
        val coordinator = testVideoPlaybackCoordinator(context)
        composeRule.setContent {
            SubshellTheme {
                CompositionLocalProvider(LocalVideoPlaybackCoordinator provides coordinator) {
                    PostCard(post = post, state = state, onOpen = {})
                }
            }
        }
        composeRule.waitForIdle()
        assertFalse(state.hasPublicProfileActivityEvidence("alice", ProfileActivityEvidence.POST))

        click(
            SemanticsMatcher("click label Open profile") { node ->
                node.config.getOrElseNullable(SemanticsActions.OnClick) { null }?.label == "Open profile"
            },
        )

        val route = state.currentNavigationRoute
        assertTrue(route.toString(), route is SubshellRoute.User && route.username == "alice")
        assertTrue(state.hasPublicProfileActivityEvidence("alice", ProfileActivityEvidence.POST))
        assertFalse(state.hasPublicProfileActivityEvidence("alice", ProfileActivityEvidence.COMMENT))
    }
}

/** FakeSubshellRepository whose post pages are empty: a profile with no public posts. */
private class NoSubmittedPostsRepository(
    private val delegate: FakeSubshellRepository = FakeSubshellRepository(),
) : SubshellRepository by delegate {
    override fun posts(request: RepositoryPageRequest): RepositoryResult<List<Post>> =
        RepositoryResult.Content(emptyList())
}

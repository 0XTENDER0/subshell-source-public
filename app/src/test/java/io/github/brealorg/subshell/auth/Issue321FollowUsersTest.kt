package io.github.brealorg.subshell.auth

import io.github.brealorg.subshell.data.account.CommunityMembershipAction
import io.github.brealorg.subshell.data.account.CommunityMembershipPhase
import io.github.brealorg.subshell.data.account.CommunityMembershipRequest
import io.github.brealorg.subshell.data.account.CommunityMembershipUiState
import io.github.brealorg.subshell.data.account.RedditSubscriptionsUiState
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditSubscriptionsLoader
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditSubscriptionsResult
import io.github.brealorg.subshell.data.auth.reddit.AuthenticatedCommunityMembershipResult
import io.github.brealorg.subshell.data.network.reddit.redditCommunityMembershipFormRequest
import io.github.brealorg.subshell.model.Community
import io.github.brealorg.subshell.ui.screens.ProfileFollowEntryPoints
import io.github.brealorg.subshell.ui.screens.followStateFor
import io.github.brealorg.subshell.ui.screens.followedUserProfileName
import io.github.brealorg.subshell.ui.screens.userProfileWebUrl
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * ISSUE321_FOLLOWING_A_USER_IS_JOINING_THEIR_PROFILE_V1 /
 * ISSUE321_FOLLOWED_USERS_ARE_READ_FROM_THE_SUBSCRIPTIONS_V1 (#321): following
 * u/name is Reddit's join of u_name through the membership flow, and the
 * subscriptions list that says who is followed also reads the follow back.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Issue321FollowUsersTest {
    private val account = "reddit:a"

    @Test
    fun followingIsAJoinOfTheUsersProfile() {
        val request = redditCommunityMembershipFormRequest(
            followedUserProfileName("brealorg"),
            CommunityMembershipAction.JOIN,
        )
        assertEquals(listOf("api", "subscribe"), request.pathSegments)
        assertEquals("sub", request.fields.toMap()["action"])
        assertEquals("u_brealorg", request.fields.toMap()["sr_name"])
        val leave = redditCommunityMembershipFormRequest(followedUserProfileName("brealorg"), CommunityMembershipAction.LEAVE)
        assertEquals("unsub", leave.fields.toMap()["action"])
        assertEquals("https://www.reddit.com/user/brealorg/", userProfileWebUrl("brealorg"))
        // Usernames may have a hyphen; community names still may not.
        assertEquals("u_foo-bar", redditCommunityMembershipFormRequest("u_Foo-Bar", CommunityMembershipAction.JOIN).fields.toMap()["sr_name"])
        assertTrue(runCatching { redditCommunityMembershipFormRequest("foo-bar", CommunityMembershipAction.JOIN) }.isFailure)
    }

    @Test
    fun aFollowIsReadBackFromTheSubscriptionsList() = runTest {
        var followed = emptySet<String>()
        val membership = CommunityMembershipCoordinator(
            capability = null,
            writer = { request -> AuthenticatedCommunityMembershipResult.Updated(request) },
            clientMode = null,
            activeAccountStableId = { account },
        )
        val loader = object : AuthenticatedRedditSubscriptionsLoader {
            override suspend fun cached(accountStableId: String) = AuthenticatedRedditSubscriptionsResult.NotCached
            override suspend fun synchronize(accountStableId: String) = AuthenticatedRedditSubscriptionsResult.Loaded(
                communities = listOf(Community("t5_k", "kotlin", "", "1", 0L, joined = true)),
                fromCache = false,
                followedUsernames = followed,
            )
        }
        val subscriptions = RedditSubscriptionsCoordinator(loader, membership, this)

        subscriptions.loadRedditSubscriptions(account, forceRefresh = true)
        advanceUntilIdle()
        assertEquals(emptySet<String>(), subscriptions.redditSubscriptionsUiState.value.followedUsernames)

        membership.update(CommunityMembershipRequest(account, "u_BrealOrg", CommunityMembershipAction.JOIN))
        assertEquals(CommunityMembershipPhase.SUCCEEDED, membership.uiState.value.phase)

        // Reddit's list now has the user: the follow's read back agrees and the state settles.
        followed = setOf("BrealOrg")
        subscriptions.loadRedditSubscriptions(account, forceRefresh = true, readAfterNow = true)
        advanceUntilIdle()
        assertEquals(CommunityMembershipPhase.IDLE, membership.uiState.value.phase)
        assertEquals(setOf("BrealOrg"), subscriptions.redditSubscriptionsUiState.value.followedUsernames)

        // Read again: who is followed stays known while the list loads (no flicker to "loading").
        subscriptions.loadRedditSubscriptions(account, forceRefresh = true)
        assertTrue(subscriptions.redditSubscriptionsUiState.value.loading)
        assertEquals(setOf("BrealOrg"), subscriptions.redditSubscriptionsUiState.value.followedUsernames)
        advanceUntilIdle()
    }

    @Test
    fun theFollowStateComesFromTheListAndTheWriteInFlight() {
        val unread = ProfileFollowEntryPoints(subscriptions = RedditSubscriptionsUiState(accountStableId = account))
        val notKnown = unread.followStateFor(account, "brealorg")
        assertNull("not read from Reddit yet", notKnown.followed)
        assertFalse(notKnown.enabled)

        val read = ProfileFollowEntryPoints(
            subscriptions = RedditSubscriptionsUiState(accountStableId = account, loaded = true, followedUsernames = setOf("BrealOrg")),
        )
        val following = read.followStateFor(account, "brealorg")
        assertEquals(true, following.followed)
        assertTrue(following.enabled)
        assertEquals(CommunityMembershipAction.LEAVE, following.action)
        assertEquals(false, read.followStateFor(account, "someone").followed)
        assertEquals("another account's list says nothing", null, read.followStateFor("reddit:b", "brealorg").followed)

        // A follow that succeeded shows at once and waits for its read back.
        val justFollowed = read.copy(
            membership = CommunityMembershipUiState(
                phase = CommunityMembershipPhase.SUCCEEDED,
                accountStableId = account,
                communityName = "u_someone",
                action = CommunityMembershipAction.JOIN,
            ),
        ).followStateFor(account, "someone")
        assertEquals(true, justFollowed.followed)
        assertFalse("read back first", justFollowed.enabled)
    }
}

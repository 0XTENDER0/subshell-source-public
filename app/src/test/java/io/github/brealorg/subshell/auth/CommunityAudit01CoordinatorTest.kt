package io.github.brealorg.subshell.auth

import io.github.brealorg.subshell.data.account.CommunityMembershipAction
import io.github.brealorg.subshell.data.account.CommunityMembershipFailureKind
import io.github.brealorg.subshell.data.account.CommunityMembershipPhase
import io.github.brealorg.subshell.data.account.CommunityMembershipRequest
import io.github.brealorg.subshell.data.account.RedditFavoriteUiFailureKind
import io.github.brealorg.subshell.data.account.blocksActionFor
import io.github.brealorg.subshell.data.account.projectedJoined
import io.github.brealorg.subshell.data.auth.AuthCustomFeedWriteCapability
import io.github.brealorg.subshell.data.auth.AuthCustomFeedWriteCapabilityResult
import io.github.brealorg.subshell.data.auth.AuthSessionResult
import io.github.brealorg.subshell.data.auth.OAuthClientMode
import io.github.brealorg.subshell.data.auth.OAuthProvider
import io.github.brealorg.subshell.data.auth.OAuthTokenSet
import io.github.brealorg.subshell.data.auth.StoredOAuthSession
import io.github.brealorg.subshell.data.auth.reddit.AuthenticatedCommunityMembershipResult
import io.github.brealorg.subshell.data.auth.reddit.RedditFavoriteCommunityWriter
import io.github.brealorg.subshell.data.auth.reddit.RedditFavoriteRequest
import io.github.brealorg.subshell.data.auth.reddit.RedditFavoriteWriteResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * COMMUNITYAUDIT01 (code review of joining, favourites and mutes, 2026-11-26): the membership and
 * favourite coordinators.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CommunityAudit01CoordinatorTest {
    private val account = "reddit:a"

    private open class FakeCapability(
        private val completion: AuthCustomFeedWriteCapabilityResult? = null,
    ) : AuthCustomFeedWriteCapability {
        var stored = false
        var cancelled = 0
        override suspend fun beginAuthorization(accountStableId: String): String {
            stored = true
            return "https://www.reddit.com/api/v1/authorize"
        }
        override suspend fun hasScopeGrant(accountStableId: String) = false
        override suspend fun authorizedSession(accountStableId: String): StoredOAuthSession? = null
        override fun hasPendingAuthorization() = stored
        override fun hasStoredCallback() = stored
        override fun cancelPendingAuthorization() {
            cancelled += 1
            stored = false
        }
        override suspend fun completePendingAuthorization(): AuthCustomFeedWriteCapabilityResult {
            stored = false
            return completion ?: error("not used")
        }
        override suspend fun ensureAuthorized(accountStableId: String): AuthSessionResult = error("not used")
    }

    private fun session() = StoredOAuthSession(
        provider = OAuthProvider.REDDIT,
        tokens = OAuthTokenSet(
            accessToken = "access",
            refreshToken = "refresh",
            tokenType = "bearer",
            expiresAtEpochMs = Long.MAX_VALUE,
            scope = "identity mysubreddits read subscribe",
        ),
        clientMode = OAuthClientMode.REDREADER_COMPATIBILITY,
    )

    private fun join(community: String) = CommunityMembershipRequest(account, community, CommunityMembershipAction.JOIN)

    // COMMUNITYAUDIT01_A_CANCELLED_MEMBERSHIP_AUTHORIZATION_START_IS_RETHROWN_V1: the activity that
    // started the authorization was recreated while it started.
    @Test
    fun aCancelledAuthorizationStartIsRethrownAndKeepsTheRequest() = runBlocking {
        val capability = object : FakeCapability() {
            override suspend fun beginAuthorization(accountStableId: String): String =
                throw CancellationException("activity recreated")
        }
        val coordinator = CommunityMembershipCoordinator(
            capability = capability,
            writer = { AuthenticatedCommunityMembershipResult.AuthorizationRequired },
            clientMode = OAuthClientMode.REDREADER_COMPATIBILITY,
            activeAccountStableId = { account },
        )
        coordinator.update(join("kotlin"))

        try {
            coordinator.beginAuthorization()
            fail("the cancellation must be rethrown")
        } catch (_: CancellationException) {
        }

        assertEquals(CommunityMembershipPhase.AUTHORIZATION_REQUIRED, coordinator.uiState.value.phase)
        assertEquals(1, capability.cancelled)
    }

    // COMMUNITYAUDIT01_AN_UNKNOWN_OUTCOME_SURVIVES_THE_NEXT_COMMUNITY_V1: a lost answer for r/a, then
    // a refused join of r/b.
    @Test
    fun anUnknownOutcomeStillBlocksAfterAnotherCommunitysWrite() = runBlocking {
        val coordinator = CommunityMembershipCoordinator(
            capability = null,
            writer = { request ->
                if (request.communityName == "a") {
                    AuthenticatedCommunityMembershipResult.Failed(CommunityMembershipFailureKind.OUTCOME_UNKNOWN)
                } else {
                    AuthenticatedCommunityMembershipResult.Failed(CommunityMembershipFailureKind.HTTP, statusCode = 403)
                }
            },
            clientMode = null,
            activeAccountStableId = { account },
        )

        coordinator.update(join("a"))
        coordinator.update(join("b"))

        assertTrue(coordinator.uiState.value.blocksActionFor(account, "a"))
    }

    @Test
    fun aSucceededJoinStillShowsAsJoinedAfterAnotherCommunitysWrite() = runBlocking {
        val coordinator = CommunityMembershipCoordinator(
            capability = null,
            writer = { request -> AuthenticatedCommunityMembershipResult.Updated(request) },
            clientMode = null,
            activeAccountStableId = { account },
        )

        coordinator.update(join("a"))
        coordinator.update(join("b"))

        assertTrue(coordinator.uiState.value.projectedJoined(account, "a", authoritativeJoined = false))
        // A list that shows r/a settles it.
        coordinator.authoritativeRefreshApplied(account, setOf("a", "b"))
        assertEquals(false, coordinator.uiState.value.blocksActionFor(account, "a"))
    }

    private class FakeWriter(private val results: MutableList<RedditFavoriteWriteResult>) : RedditFavoriteCommunityWriter {
        val requests = mutableListOf<RedditFavoriteRequest>()
        val gate = CompletableDeferred<Unit>()
        var gated = false
        override suspend fun update(request: RedditFavoriteRequest): RedditFavoriteWriteResult {
            requests += request
            if (gated) gate.await()
            return if (results.isEmpty()) RedditFavoriteWriteResult.Updated else results.removeAt(0)
        }
    }

    // COMMUNITYAUDIT01_A_FAVORITE_READ_BACK_STOPS_ON_ANOTHER_ACCOUNT_V1: the read back forces a load of
    // the request's list, which after a switch replaces the new account's.
    @Test
    fun aFavoriteReadBackStopsWhenTheAccountChanged() = runTest {
        var active = account
        var reads = 0
        val writer = FakeWriter(mutableListOf()).apply { gated = true }
        val coordinator = RedditFavoriteCoordinator(
            writer = writer,
            capability = null,
            clientMode = OAuthClientMode.REDREADER_COMPATIBILITY,
            activeAccountStableId = { active },
            readBack = { reads += 1; null },
            scope = this,
            readBackDelaysMillis = listOf(0L, 10L, 20L),
        )

        coordinator.update(account, "kotlin", true)
        advanceUntilIdle()
        active = "reddit:b"
        writer.gate.complete(Unit)
        advanceUntilIdle()

        assertEquals(0, reads)
    }

    // COMMUNITYAUDIT01_EVERY_FAVORITE_WAITING_FOR_A_GRANT_IS_SENT_V1
    @Test
    fun everyChangeRefusedForAGrantIsSentAfterAuthorizing() = runTest {
        val writer = FakeWriter(
            mutableListOf(RedditFavoriteWriteResult.AuthorizationRequired, RedditFavoriteWriteResult.AuthorizationRequired),
        )
        val capability = FakeCapability(AuthCustomFeedWriteCapabilityResult.Upgraded(account, "tester", session()))
        val coordinator = RedditFavoriteCoordinator(
            writer = writer,
            capability = capability,
            clientMode = OAuthClientMode.REDREADER_COMPATIBILITY,
            activeAccountStableId = { account },
            readBack = { true },
            scope = this,
            readBackDelaysMillis = listOf(0L),
        )

        coordinator.update(account, "a", true)
        coordinator.update(account, "b", true)
        advanceUntilIdle()
        assertEquals(RedditFavoriteUiFailureKind.AUTHORIZATION, coordinator.uiState.value.failure?.kind)

        coordinator.beginAuthorization()
        coordinator.handleCallbackResultTokenIfOwned("callback")
        advanceUntilIdle()

        assertEquals(listOf("a", "b", "a", "b"), writer.requests.map { it.communityName })
        assertTrue(coordinator.uiState.value.pending.isEmpty())
    }
}

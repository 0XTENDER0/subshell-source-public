package io.github.brealorg.subshell.auth

import io.github.brealorg.subshell.data.account.RedditCommunityWikiUiFailureKind
import io.github.brealorg.subshell.data.auth.AuthCapabilityAuthorizationFailureKind
import io.github.brealorg.subshell.data.auth.AuthCapabilityAuthorizationOwner
import io.github.brealorg.subshell.data.auth.AuthCapabilityAuthorizationResult
import io.github.brealorg.subshell.data.auth.AuthContextualCapabilityAuthorizer
import io.github.brealorg.subshell.data.auth.AuthSessionResult
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditCommunityWikiLoader
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditCommunityWikiResult
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditCommunityWikiTarget
import io.github.brealorg.subshell.data.auth.OAuthClientMode
import io.github.brealorg.subshell.data.auth.communityWikiAuthorizationContextKey
import io.github.brealorg.subshell.model.CommunityWikiIndex
import io.github.brealorg.subshell.model.CommunityWikiPageRef
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.coroutines.cancellation.CancellationException

/**
 * WIKIAUDIT01 (code review of the community wiki, 2026-11-27): authorization starts and answers,
 * and a link to a page that cannot be asked for.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class WikiAudit01CoordinatorTest {
    private val account = "reddit:me"

    private val loader = object : AuthenticatedRedditCommunityWikiLoader {
        override suspend fun load(accountStableId: String, target: AuthenticatedRedditCommunityWikiTarget) =
            AuthenticatedRedditCommunityWikiResult.IndexLoaded(
                CommunityWikiIndex(target.communityName, listOf(CommunityWikiPageRef("index"))),
            )
    }

    private class Authorizer(
        var begin: suspend () -> String = { "https://example.test/authorize" },
        var pending: Boolean = false,
        var stored: Boolean = false,
        var completion: AuthCapabilityAuthorizationResult = AuthCapabilityAuthorizationResult.Failed(
            kind = AuthCapabilityAuthorizationFailureKind.CALLBACK,
            retryable = true,
        ),
    ) : AuthContextualCapabilityAuthorizer {
        override suspend fun beginAuthorization(accountStableId: String, owner: AuthCapabilityAuthorizationOwner, contextKey: String?) = begin()
        override fun hasPendingAuthorization(owner: AuthCapabilityAuthorizationOwner, contextKey: String?) = pending
        override fun hasStoredCallback(owner: AuthCapabilityAuthorizationOwner, contextKey: String?) = stored
        override fun cancelPendingAuthorization(owner: AuthCapabilityAuthorizationOwner, contextKey: String?) = Unit
        override suspend fun completePendingAuthorization(owner: AuthCapabilityAuthorizationOwner, contextKey: String?) = completion
        override suspend fun beginAuthorization(accountStableId: String, owner: AuthCapabilityAuthorizationOwner) =
            beginAuthorization(accountStableId, owner, null)
        override fun hasPendingAuthorization(owner: AuthCapabilityAuthorizationOwner) = pending
        override fun hasStoredCallback(owner: AuthCapabilityAuthorizationOwner) = stored
        override fun cancelPendingAuthorization(owner: AuthCapabilityAuthorizationOwner) = Unit
        override suspend fun completePendingAuthorization(owner: AuthCapabilityAuthorizationOwner) = completion
        override suspend fun ensureAuthorized(accountStableId: String): AuthSessionResult = AuthSessionResult.ReauthenticationRequired
    }

    private fun TestScope.coordinator(authorizer: Authorizer = Authorizer()) = CommunityWikiCoordinator(
        wikiLoader = loader,
        wikiAuthorizer = authorizer,
        wikiClientMode = OAuthClientMode.REDREADER_COMPATIBILITY,
        activeAuthenticatedAccountStableId = { account },
        scope = this,
    )

    // WIKIAUDIT01_A_CANCELLED_AUTHORIZATION_START_IS_RETHROWN_V1
    @Test
    fun aCancelledAuthorizationStartIsRethrownAndShowsNoFailure() = runTest(StandardTestDispatcher()) {
        val c = coordinator(Authorizer(begin = { throw CancellationException("the screen went away") }))

        val thrown = runCatching { c.beginRedditCommunityWikiAuthorization(account, "kotlin") }.exceptionOrNull()

        assertTrue(thrown.toString(), thrown is CancellationException)
        assertNull(c.redditCommunityWikiUiState.value.failureKind)
    }

    // WIKIAUDIT01_AN_INVALID_PAGE_LINK_SAYS_SO_V1: r/android's wiki was the state before.
    @Test
    fun aPageThatCannotBeAskedForFailsForItsOwnCommunity() = runTest(StandardTestDispatcher()) {
        val c = coordinator()
        c.loadRedditCommunityWikiIndex(account, "android")
        advanceUntilIdle()

        c.loadRedditCommunityWikiPage(account, "kotlin", "a?b")

        val state = c.redditCommunityWikiUiState.value
        assertTrue(state.matches(account, "kotlin"))
        assertEquals(RedditCommunityWikiUiFailureKind.PROTOCOL, state.failureKind)
    }

    // WIKIAUDIT01_AN_AUTHORIZATION_LEAVES_ANOTHER_COMMUNITYS_WIKI_ALONE_V1: r/a's authorization was
    // left in the browser; r/b's wiki is shown when the reader comes back.
    @Test
    fun aPendingAuthorizationForAnotherCommunityLeavesTheShownWikiAlone() = runTest(StandardTestDispatcher()) {
        val c = coordinator(Authorizer(pending = true))
        c.loadRedditCommunityWikiIndex(account, "bbb")
        advanceUntilIdle()
        val shown = c.redditCommunityWikiUiState.value

        c.resumeCommunityWikiAuthorization(communityWikiAuthorizationContextKey("aaa"))

        assertEquals(shown, c.redditCommunityWikiUiState.value)
    }

    @Test
    fun aFailedAuthorizationForAnotherCommunityLeavesTheShownWikiAlone() = runTest(StandardTestDispatcher()) {
        val c = coordinator(Authorizer(stored = true))
        c.loadRedditCommunityWikiIndex(account, "bbb")
        advanceUntilIdle()

        c.completeCommunityWikiAuthorization("accepted", communityWikiAuthorizationContextKey("aaa"))
        advanceUntilIdle()

        val state = c.redditCommunityWikiUiState.value
        assertTrue(state.matches(account, "bbb"))
        assertFalse(state.authorizationRequired)
        assertNull(state.failureKind)
    }
}

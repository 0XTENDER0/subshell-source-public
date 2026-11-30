package io.github.brealorg.subshell.auth

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import io.github.brealorg.subshell.data.account.RedditInboxUiState
import io.github.brealorg.subshell.data.auth.AuthAccountIdentity
import io.github.brealorg.subshell.data.auth.AuthInboxReadCapability
import io.github.brealorg.subshell.data.auth.AuthInboxReadCapabilityResult
import io.github.brealorg.subshell.data.auth.AuthSessionResult
import io.github.brealorg.subshell.data.auth.OAuthClientMode
import io.github.brealorg.subshell.data.auth.OAuthProvider
import io.github.brealorg.subshell.data.auth.OAuthTokenSet
import io.github.brealorg.subshell.data.auth.StoredOAuthSession
import io.github.brealorg.subshell.harness.ensureWorkManagerInitialized
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * ACCOUNTAUDIT01_AN_INBOX_AUTHORIZATION_ANSWERS_ONLY_ITS_ACCOUNT_V1 (code review of account
 * switching, 2026-11-23): alice asked for the inbox permission, the reader switched to bob before
 * the browser came back; alice's answer must not mark bob's inbox.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AccountAudit01InboxAuthorizationTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)

    @Before
    fun setUp() {
        ensureWorkManagerInitialized(ApplicationProvider.getApplicationContext<Application>())
    }

    @After
    fun tearDown() {
        scope.cancel()
    }

    private class Capability(private val answer: AuthInboxReadCapabilityResult) : AuthInboxReadCapability {
        override suspend fun beginAuthorization(accountStableId: String): String = "https://example.test/authorize"
        override suspend fun hasScopeGrant(accountStableId: String): Boolean = false
        override fun hasPendingAuthorization(): Boolean = false
        override fun hasStoredCallback(): Boolean = false
        override fun cancelPendingAuthorization() = Unit
        override suspend fun completePendingAuthorization(): AuthInboxReadCapabilityResult = answer
        override suspend fun ensureAuthorized(accountStableId: String): AuthSessionResult =
            AuthSessionResult.ReauthenticationRequired
    }

    private fun coordinator(capability: Capability) = InboxCoordinator(
        application = ApplicationProvider.getApplicationContext<Application>(),
        redditInboxLoader = null,
        inboxReadMutationWriter = null,
        inboxReadCapability = capability,
        inboxReadClientMode = OAuthClientMode.REDREADER_COMPATIBILITY,
        accountSessionDirectory = null,
        scope = scope,
    )

    /** alice starts the authorization, then bob's inbox takes the screen. */
    private suspend fun aliceAskedThenBobShows(capability: Capability): Pair<InboxCoordinator, RedditInboxUiState> {
        val coordinator = coordinator(capability)
        coordinator.beginInboxAuthorization("reddit:alice")
        coordinator.loadRedditInbox("reddit:bob", forceRefresh = false)
        val bob = coordinator.redditInboxUiState.value
        assertEquals("reddit:bob", bob.accountStableId)
        return coordinator to bob
    }

    private val aliceUpgraded = AuthInboxReadCapabilityResult.Upgraded(
        accountStableId = "reddit:alice",
        username = "alice",
        session = StoredOAuthSession(
            provider = OAuthProvider.REDDIT,
            tokens = OAuthTokenSet("a", "r", "bearer", "read privatemessages", Long.MAX_VALUE),
            identity = AuthAccountIdentity(providerAccountId = "t2alice", username = "alice"),
        ),
    )

    @Test
    fun aliceGrantArrivingAfterTheSwitchLeavesBobsInboxAlone() = runBlocking {
        val (coordinator, bob) = aliceAskedThenBobShows(Capability(aliceUpgraded))
        coordinator.completeInboxAuthorization(Capability(aliceUpgraded))
        assertEquals(bob, coordinator.redditInboxUiState.value)
    }

    @Test
    fun aliceCancelledAuthorizationLeavesBobsInboxAlone() = runBlocking {
        val (coordinator, bob) = aliceAskedThenBobShows(Capability(aliceUpgraded))
        coordinator.cancelPendingInboxAuthorization()
        assertEquals(bob, coordinator.redditInboxUiState.value)
    }

    @Test
    fun aliceFailedAuthorizationLeavesBobsInboxAlone() = runBlocking {
        val (coordinator, bob) = aliceAskedThenBobShows(Capability(aliceUpgraded))
        coordinator.failPendingInboxAuthorization()
        assertEquals(bob, coordinator.redditInboxUiState.value)
    }
}

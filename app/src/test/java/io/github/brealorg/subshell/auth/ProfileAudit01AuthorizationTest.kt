package io.github.brealorg.subshell.auth

import io.github.brealorg.subshell.data.auth.AuthCapabilityAuthorizationOwner
import io.github.brealorg.subshell.data.auth.AuthCapabilityAuthorizationResult
import io.github.brealorg.subshell.data.auth.AuthContextualCapabilityAuthorizer
import io.github.brealorg.subshell.data.auth.AuthSessionResult
import io.github.brealorg.subshell.data.auth.OAuthClientMode
import io.github.brealorg.subshell.data.auth.profileHistoryAuthorizationContextKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.coroutines.cancellation.CancellationException

/**
 * PROFILEAUDIT01_A_CANCELLED_AUTHORIZATION_START_IS_RETHROWN_V1 (code review of profile pages,
 * 2026-11-27): the screen or account goes away while the profile history authorization starts.
 */
class ProfileAudit01AuthorizationTest {
    private val account = "reddit:me"
    private val contextKey = profileHistoryAuthorizationContextKey("someone")
    private val cancelled = mutableListOf<String?>()

    private val authorizer = object : AuthContextualCapabilityAuthorizer {
        override suspend fun beginAuthorization(
            accountStableId: String,
            owner: AuthCapabilityAuthorizationOwner,
            contextKey: String?,
        ): String = throw CancellationException("the screen went away")

        override fun hasPendingAuthorization(owner: AuthCapabilityAuthorizationOwner, contextKey: String?) = false
        override fun hasStoredCallback(owner: AuthCapabilityAuthorizationOwner, contextKey: String?) = false
        override fun cancelPendingAuthorization(owner: AuthCapabilityAuthorizationOwner, contextKey: String?) {
            cancelled += contextKey
        }

        override suspend fun completePendingAuthorization(
            owner: AuthCapabilityAuthorizationOwner,
            contextKey: String?,
        ): AuthCapabilityAuthorizationResult = error("unused")

        override suspend fun beginAuthorization(accountStableId: String, owner: AuthCapabilityAuthorizationOwner) =
            beginAuthorization(accountStableId, owner, null)
        override fun hasPendingAuthorization(owner: AuthCapabilityAuthorizationOwner) = false
        override fun hasStoredCallback(owner: AuthCapabilityAuthorizationOwner) = false
        override fun cancelPendingAuthorization(owner: AuthCapabilityAuthorizationOwner) =
            cancelPendingAuthorization(owner, null)
        override suspend fun completePendingAuthorization(owner: AuthCapabilityAuthorizationOwner) =
            completePendingAuthorization(owner, null)
        override suspend fun ensureAuthorized(accountStableId: String): AuthSessionResult = error("unused")
    }

    private val scope = CoroutineScope(Dispatchers.Unconfined)
    private val coordinator = ProfileCommentsCoordinator(
        profileHistoryAuthorizer = authorizer,
        profileHistoryClientMode = OAuthClientMode.REDREADER_COMPATIBILITY,
        redditAccountHistoryCoordinator = RedditAccountHistoryRequestCoordinator(scope = scope, updater = null),
        redditSavedHistoryCoordinator = RedditSavedHistoryRequestCoordinator(scope = scope, loader = null),
        activeAuthenticatedAccountStableId = { account },
    )

    @Test
    fun aCancelledStartIsRethrownAndLeavesNothingWaiting() = runBlocking {
        val thrown = runCatching { coordinator.beginProfileHistoryAuthorization(account, "someone") }.exceptionOrNull()

        assertTrue(thrown.toString(), thrown is CancellationException)
        assertEquals(listOf(contextKey), cancelled)
        // Nothing is waiting any more: a late browser failure finds no authorization to cancel.
        coordinator.profileHistoryAuthorizationBrowserLaunchFailed()
        assertEquals(listOf(contextKey), cancelled)
    }
}

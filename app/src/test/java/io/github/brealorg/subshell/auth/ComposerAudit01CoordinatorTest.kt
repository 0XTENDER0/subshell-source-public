package io.github.brealorg.subshell.auth

import io.github.brealorg.subshell.data.account.AccountSessionDirectory
import io.github.brealorg.subshell.data.account.AccountSessionDirectorySnapshot
import io.github.brealorg.subshell.data.account.AccountSessionSource
import io.github.brealorg.subshell.data.account.AccountSessionState
import io.github.brealorg.subshell.data.account.AccountSessionSummary
import io.github.brealorg.subshell.data.account.PostEditPhase
import io.github.brealorg.subshell.data.account.PostEditRequest
import io.github.brealorg.subshell.data.account.TextPostWritePhase
import io.github.brealorg.subshell.data.account.TextPostWriteRequest
import io.github.brealorg.subshell.data.auth.AuthBrowserLaunchResult
import io.github.brealorg.subshell.data.auth.AuthCommentWriteCapability
import io.github.brealorg.subshell.data.auth.AuthCommentWriteCapabilityResult
import io.github.brealorg.subshell.data.auth.AuthSessionResult
import io.github.brealorg.subshell.data.auth.OAuthClientMode
import io.github.brealorg.subshell.data.auth.reddit.AuthenticatedPostEditFailureKind
import io.github.brealorg.subshell.data.auth.reddit.AuthenticatedPostEditResult
import io.github.brealorg.subshell.data.auth.reddit.AuthenticatedTextPostSubmitFailureKind
import io.github.brealorg.subshell.data.auth.reddit.AuthenticatedTextPostSubmitResult
import io.github.brealorg.subshell.data.auth.reddit.AuthenticatedTextPostSubmitter
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * COMPOSERAUDIT01 (code review of the composer, 2026-11-28): a cancelled authorization start is
 * rethrown and leaves the write waiting for Authorize, not failed; a post sent right after its
 * authorization waits for a running restore instead of being dropped.
 */
class ComposerAudit01CoordinatorTest {
    private val account = AccountSessionSummary(
        stableId = "reddit:redreader_compatibility:t2_writer", username = "writer",
        source = AccountSessionSource.AUTHENTICATED, state = AccountSessionState.CONNECTED,
        providerLabel = "Reddit",
    )
    private val request = TextPostWriteRequest(
        accountStableId = account.stableId,
        community = "subshell",
        title = "Title",
        text = "Body",
    )

    @Test
    fun aCancelledTextPostAuthorizationStartIsRethrownAndWaitsForAuthorize() = runBlocking {
        val capability = Capability(cancelBegin = true)
        val coordinator = TextPostWriteCoordinator(
            capability,
            AuthenticatedTextPostSubmitter { authorizationRequired() },
            Directory(account),
            OAuthClientMode.REDREADER_COMPATIBILITY,
        )
        coordinator.submit(request)
        assertEquals(TextPostWritePhase.AUTHORIZATION_REQUIRED, coordinator.uiState.value.phase)

        try {
            coordinator.beginAuthorization(request)
            fail("the cancellation was folded into a result")
        } catch (_: CancellationException) {
        }

        assertEquals(TextPostWritePhase.AUTHORIZATION_REQUIRED, coordinator.uiState.value.phase)
        assertNull(coordinator.uiState.value.failureKind)
        assertFalse(capability.hasPendingAuthorization())
    }

    @Test
    fun aCancelledCapabilityAuthorizationStartIsRethrown() = runBlocking {
        val capability = Capability(cancelBegin = true)
        val coordinator = TextPostWriteCoordinator(
            capability,
            null,
            Directory(account),
            OAuthClientMode.REDREADER_COMPATIBILITY,
        )

        try {
            coordinator.beginCapabilityAuthorization(account.stableId)
            fail("the cancellation was folded into NotStarted")
        } catch (_: CancellationException) {
        }
        assertFalse(capability.hasPendingAuthorization())
    }

    @Test
    fun aCancelledPostEditAuthorizationStartIsRethrownAndWaitsForAuthorize() = runBlocking {
        val capability = Capability(cancelBegin = true)
        val coordinator = PostEditCoordinator(
            capability,
            { AuthenticatedPostEditResult.Failed(AuthenticatedPostEditFailureKind.AUTHORIZATION_REQUIRED) },
            Directory(account),
            OAuthClientMode.REDREADER_COMPATIBILITY,
        )
        coordinator.edit(
            PostEditRequest(
                accountStableId = account.stableId,
                postFullname = "t3_abc123",
                postAuthor = account.username,
                text = "Edited",
            ),
        )
        assertEquals(PostEditPhase.AUTHORIZATION_REQUIRED, coordinator.uiState.value.phase)

        try {
            coordinator.beginAuthorization()
            fail("the cancellation was folded into a result")
        } catch (_: CancellationException) {
        }

        assertEquals(PostEditPhase.AUTHORIZATION_REQUIRED, coordinator.uiState.value.phase)
        assertNull(coordinator.uiState.value.failureKind)
        assertFalse(capability.hasPendingAuthorization())
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun aPostSentAfterItsAuthorizationWaitsForARunningRestore() = runTest {
        val storeDispatcher = StandardTestDispatcher(testScheduler)
        val capability = Capability(cancelBegin = false)
        var submits = 0
        val coordinator = TextPostWriteCoordinator(
            capability = capability,
            submitter = AuthenticatedTextPostSubmitter {
                submits += 1
                if (submits == 1) authorizationRequired()
                else AuthenticatedTextPostSubmitResult.Failed(AuthenticatedTextPostSubmitFailureKind.VALIDATION)
            },
            accountDirectory = Directory(account),
            clientMode = OAuthClientMode.REDREADER_COMPATIBILITY,
            storeDispatcher = storeDispatcher,
        )
        launch { coordinator.submit(request) }
        advanceUntilIdle()
        assertTrue(coordinator.beginAuthorization(request) is AuthBrowserLaunchResult.Ready)
        capability.storedCallback = true

        // The restore takes the lock and waits on its store read ...
        launch(start = CoroutineStart.UNDISPATCHED) { coordinator.restorePendingSubmitState() }
        // ... while the authorization comes back and sends the post.
        launch(start = CoroutineStart.UNDISPATCHED) { coordinator.resumeStoredAuthorizationIfPresent() }
        advanceUntilIdle()

        assertEquals("the authorized post was dropped", 2, submits)
    }

    private fun authorizationRequired() =
        AuthenticatedTextPostSubmitResult.Failed(AuthenticatedTextPostSubmitFailureKind.AUTHORIZATION_REQUIRED)

    private class Directory(private val account: AccountSessionSummary) : AccountSessionDirectory {
        override fun snapshot() = AccountSessionDirectorySnapshot(listOf(account), account.stableId)
        override fun selectAccount(stableId: String) = snapshot()
    }

    private inner class Capability(private val cancelBegin: Boolean) : AuthCommentWriteCapability {
        private var pending = false
        var storedCallback = false

        override suspend fun beginAuthorization(accountStableId: String): String {
            pending = true
            if (cancelBegin) throw CancellationException("the activity went away")
            return "https://www.reddit.com/api/v1/authorize?state=composeraudit01-fixture"
        }
        override fun hasPendingAuthorization(): Boolean = pending
        override fun hasStoredCallback(): Boolean = storedCallback
        override fun cancelPendingAuthorization() {
            pending = false
            storedCallback = false
        }
        override suspend fun completePendingAuthorization(): AuthCommentWriteCapabilityResult {
            pending = false
            storedCallback = false
            return AuthCommentWriteCapabilityResult.Upgraded(account.stableId, account.username)
        }
        override suspend fun ensureAuthorized(accountStableId: String): AuthSessionResult =
            AuthSessionResult.ReauthenticationRequired
    }
}

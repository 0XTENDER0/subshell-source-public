package io.github.brealorg.subshell.auth

import io.github.brealorg.subshell.data.auth.AUTH_CALLBACK_CANCELLED_TOKEN
import io.github.brealorg.subshell.data.auth.AuthCommentWriteCapability
import io.github.brealorg.subshell.data.auth.AuthCommentWriteCapabilityResult
import io.github.brealorg.subshell.data.auth.AuthSessionResult
import io.github.brealorg.subshell.data.auth.OAuthClientMode
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * WRITEAUDIT01_A_POST_EDIT_OR_DELETE_CALLBACK_AFTER_PROCESS_DEATH_IS_CONSUMED_V1 (code review of
 * writes to Reddit, 2026-11-23): as LOW9 did for comment deletes, a post edit or delete callback
 * that arrives in a new process (no request in memory, the owner-bound record stored) is
 * completed or dropped, never left to block later authorizations.
 */
class WriteAudit01PostCallbackTest {
    private class RecordingCapability(private val storedCallback: Boolean) : AuthCommentWriteCapability {
        var completions = 0
        var cancels = 0
        override suspend fun beginAuthorization(accountStableId: String): String = "https://example.test/authorize"
        override fun hasPendingAuthorization() = true
        override fun hasStoredCallback() = storedCallback
        override fun cancelPendingAuthorization() { cancels += 1 }
        override suspend fun completePendingAuthorization(): AuthCommentWriteCapabilityResult {
            completions++
            return AuthCommentWriteCapabilityResult.Upgraded(accountStableId = "acct", username = "me")
        }
        override suspend fun ensureAuthorized(accountStableId: String): AuthSessionResult = AuthSessionResult.ReauthenticationRequired
    }

    @Test
    fun aPostEditCallbackAfterProcessDeathIsConsumed() = runBlocking<Unit> {
        val capability = RecordingCapability(storedCallback = true)
        val coordinator = PostEditCoordinator(capability, editor = null, accountDirectory = null, clientMode = OAuthClientMode.REDREADER_COMPATIBILITY)
        assertTrue(coordinator.handleCallbackResultTokenIfOwned("accepted"))
        assertEquals(1, capability.completions)
    }

    @Test
    fun aPostDeleteCallbackAfterProcessDeathIsConsumed() = runBlocking<Unit> {
        val capability = RecordingCapability(storedCallback = true)
        val coordinator = PostDeleteCoordinator(capability, deleter = null, accountDirectory = null, clientMode = OAuthClientMode.REDREADER_COMPATIBILITY)
        assertTrue(coordinator.handleCallbackResultTokenIfOwned("accepted"))
        assertEquals(1, capability.completions)
    }

    @Test
    fun aCancelledPostEditOrDeleteAfterProcessDeathDropsTheRecord() = runBlocking<Unit> {
        val edit = RecordingCapability(storedCallback = false)
        assertTrue(PostEditCoordinator(edit, null, null, OAuthClientMode.REDREADER_COMPATIBILITY).handleCallbackResultTokenIfOwned(AUTH_CALLBACK_CANCELLED_TOKEN))
        assertEquals(1, edit.cancels)
        val delete = RecordingCapability(storedCallback = false)
        assertTrue(PostDeleteCoordinator(delete, null, null, OAuthClientMode.REDREADER_COMPATIBILITY).handleCallbackResultTokenIfOwned(AUTH_CALLBACK_CANCELLED_TOKEN))
        assertEquals(1, delete.cancels)
    }
}

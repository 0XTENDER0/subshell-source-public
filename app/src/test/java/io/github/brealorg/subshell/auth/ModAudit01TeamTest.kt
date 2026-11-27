package io.github.brealorg.subshell.auth

import io.github.brealorg.subshell.data.account.RedditModeratorPermissionUpdateRequest
import io.github.brealorg.subshell.data.account.RedditModeratorRemovalRequest
import io.github.brealorg.subshell.data.account.RedditModeratorUserBanRequest
import io.github.brealorg.subshell.data.account.RedditRemovalReasonPhase
import io.github.brealorg.subshell.data.auth.AuthCommentWriteCapability
import io.github.brealorg.subshell.data.auth.AuthCommentWriteCapabilityResult
import io.github.brealorg.subshell.data.auth.AuthSessionResult
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditApprovedUsersReader
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditApprovedUsersResult
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditBannedUsersReader
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditBannedUsersResult
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditModerationLogLoader
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditModerationLogResult
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditModeratorPermissionUpdateResult
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditModeratorPermissionWriter
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditModeratorRemovalResult
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditModeratorRemovalWriter
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditModeratorUserMutationResult
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditModeratorUserWriter
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditMutedUsersReader
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditMutedUsersResult
import io.github.brealorg.subshell.data.auth.OAuthClientMode
import io.github.brealorg.subshell.data.auth.reddit.AuthenticatedRedditRemovalReasonLoader
import io.github.brealorg.subshell.data.auth.reddit.AuthenticatedRedditRemovalReasonResult
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * MODAUDIT01 (code review of moderation, 2026-11-24): moderator-team callbacks after a process
 * death, removal reasons, cancelled authorization starts, team dialogs reopened during a write,
 * and a refresh asked for during a ban.
 */
class ModAudit01TeamTest {
    private val account = "acct"

    private class Capability(
        var stored: Boolean = false,
        private val begin: suspend () -> String = { "https://example.test/authorize" },
    ) : AuthCommentWriteCapability {
        var cancels = 0
        override suspend fun beginAuthorization(accountStableId: String): String = begin()
        override fun hasPendingAuthorization() = false
        override fun hasStoredCallback() = stored
        override fun cancelPendingAuthorization() {
            cancels += 1
            stored = false
        }
        override suspend fun completePendingAuthorization(): AuthCommentWriteCapabilityResult {
            stored = false
            return AuthCommentWriteCapabilityResult.Upgraded("acct", "owner")
        }
        override suspend fun ensureAuthorized(accountStableId: String): AuthSessionResult =
            AuthSessionResult.ReauthenticationRequired
    }

    private val cancelledStart: suspend () -> String = { throw CancellationException("caller went away") }

    private fun removals(capability: AuthCommentWriteCapability?, write: suspend () -> AuthenticatedRedditModeratorRemovalResult) =
        ModeratorRemovalCoordinator(
            capability = capability,
            writer = object : AuthenticatedRedditModeratorRemovalWriter {
                override suspend fun remove(request: RedditModeratorRemovalRequest) = write()
            },
            clientMode = OAuthClientMode.REDREADER_COMPATIBILITY,
            activeAccountStableId = { account },
            activeAccountUsername = { "owner" },
        )

    private fun permissions(write: suspend () -> AuthenticatedRedditModeratorPermissionUpdateResult) =
        ModeratorPermissionCoordinator(
            capability = null,
            writer = object : AuthenticatedRedditModeratorPermissionWriter {
                override suspend fun update(request: RedditModeratorPermissionUpdateRequest) = write()
            },
            clientMode = OAuthClientMode.REDREADER_COMPATIBILITY,
            activeAccountStableId = { account },
            activeAccountUsername = { "owner" },
        )

    private fun removalReasons(
        capability: AuthCommentWriteCapability?,
        load: suspend () -> AuthenticatedRedditRemovalReasonResult,
    ) = RemovalReasonCoordinator(
        capability = capability,
        loader = object : AuthenticatedRedditRemovalReasonLoader {
            override suspend fun load(accountStableId: String, communityName: String) = load()
        },
        clientMode = OAuthClientMode.REDREADER_COMPATIBILITY,
        activeAccountStableId = { account },
    )

    // MODAUDIT01_AN_UNOWNED_MODERATOR_TEAM_CALLBACK_IS_DROPPED_V1: the app was killed while the
    // browser was open; no coordinator holds a request any more.
    @Test
    fun aTeamCallbackNobodyOwnsAfterAProcessDeathIsDropped() = runBlocking {
        val capability = Capability(stored = true)
        val removal = removals(capability) { AuthenticatedRedditModeratorRemovalResult.Acknowledged }

        removal.resumeStoredAuthorizationIfPresent()

        assertEquals(false, capability.hasStoredCallback())
        assertEquals(1, capability.cancels)
    }

    @Test
    fun aRemovalReasonCallbackNobodyOwnsAfterAProcessDeathIsDropped() = runBlocking {
        val capability = Capability(stored = true)
        val reasons = removalReasons(capability) { AuthenticatedRedditRemovalReasonResult.AuthorizationRequired }

        reasons.resumeStoredAuthorizationIfPresent()

        assertEquals(false, capability.hasStoredCallback())
    }

    // MODAUDIT01_A_REMOVAL_REASON_LOAD_ERROR_IS_A_FAILURE_NOT_A_CRASH_V1
    @Test
    fun anUnexpectedRemovalReasonErrorIsAFailureNotACrash() = runBlocking {
        val reasons = removalReasons(capability = null) { error("keystore unavailable") }

        try {
            reasons.load(account, "subshell")
        } catch (error: IllegalStateException) {
            fail("escaped the coordinator: $error")
        }

        assertEquals(RedditRemovalReasonPhase.FAILED, reasons.uiState.value.phase)
        assertTrue(reasons.uiState.value.retryable)
    }

    // MODAUDIT01_A_CANCELLED_AUTHORIZATION_START_IS_RETHROWN_V1
    @Test
    fun aCancelledAuthorizationStartIsPassedOnByTheRemovalReasonsAndTheLog() = runBlocking {
        val reasonsCapability = Capability(begin = cancelledStart)
        val reasons = removalReasons(reasonsCapability) { AuthenticatedRedditRemovalReasonResult.AuthorizationRequired }
        reasons.load(account, "subshell")
        assertCancellationPassedOn("removal reasons") { reasons.beginAuthorization() }

        val log = ModerationLogCoordinator(
            capability = Capability(begin = cancelledStart),
            loader = object : AuthenticatedRedditModerationLogLoader {
                override suspend fun load(accountStableId: String, rawCommunityName: String, after: String?) =
                    AuthenticatedRedditModerationLogResult.AuthorizationRequired
            },
            clientMode = OAuthClientMode.REDREADER_COMPATIBILITY,
            activeAccountStableId = { account },
        )
        log.open(account, "subshell")
        assertCancellationPassedOn("mod log") { log.beginAuthorization() }
    }

    private suspend fun assertCancellationPassedOn(owner: String, block: suspend () -> Unit) {
        try {
            block()
            fail("$owner folded the cancellation into a failure")
        } catch (_: CancellationException) {
        }
    }

    // MODAUDIT01_REOPEN_KEEPS_A_TEAM_WRITE_IN_FLIGHT_V1
    @Test
    fun reopeningTheModeratorRemovalDuringItsWriteShowsItRunning() = runBlocking {
        withTimeout(5_000) {
            val release = CompletableDeferred<Unit>()
            val removal = removals(capability = null) {
                release.await()
                AuthenticatedRedditModeratorRemovalResult.Acknowledged
            }
            removal.open(account, "subshell", "target_user")
            val write = async(start = CoroutineStart.UNDISPATCHED) {
                removal.remove(RedditModeratorRemovalRequest(account, "subshell", "target_user"))
            }

            removal.dismiss()
            removal.open(account, "subshell", "target_user")

            assertTrue("shown running: ${removal.uiState.value}", removal.uiState.value.removing)
            release.complete(Unit)
            write.await()
            assertEquals("target_user", removal.uiState.value.lastRemovedUsername)
        }
    }

    @Test
    fun reopeningThePermissionChangeDuringItsWriteShowsItRunning() = runBlocking {
        withTimeout(5_000) {
            val release = CompletableDeferred<Unit>()
            val permission = permissions {
                release.await()
                AuthenticatedRedditModeratorPermissionUpdateResult.Acknowledged
            }
            permission.open(account, "subshell", "target_user")
            val write = async(start = CoroutineStart.UNDISPATCHED) {
                permission.update(RedditModeratorPermissionUpdateRequest(account, "subshell", "target_user", allPermissions = true))
            }

            permission.dismiss()
            permission.open(account, "subshell", "target_user")

            assertTrue("shown running: ${permission.uiState.value}", permission.uiState.value.sending)
            release.complete(Unit)
            write.await()
            assertNull(permission.uiState.value.failureKind)
        }
    }

    // MODAUDIT01_A_REFRESH_ASKED_FOR_DURING_A_WRITE_RUNS_AFTER_IT_V1
    @Test
    fun aRefreshAskedForDuringABanReadsEveryListAfterIt() = runBlocking {
        withTimeout(5_000) {
            val reads = mutableListOf<String>()
            val release = CompletableDeferred<Unit>()
            val users = ModeratorUserManagementCoordinator(
                capability = null,
                reader = object : AuthenticatedRedditBannedUsersReader {
                    override suspend fun load(accountStableId: String, rawCommunityName: String, after: String?, username: String?) =
                        AuthenticatedRedditBannedUsersResult.Loaded("subshell", emptyList(), null).also { reads += "banned" }
                },
                writer = object : AuthenticatedRedditModeratorUserWriter {
                    override suspend fun mutate(request: RedditModeratorUserBanRequest): AuthenticatedRedditModeratorUserMutationResult {
                        release.await()
                        return AuthenticatedRedditModeratorUserMutationResult.Acknowledged
                    }
                },
                mutedReader = object : AuthenticatedRedditMutedUsersReader {
                    override suspend fun load(accountStableId: String, rawCommunityName: String, after: String?, username: String?) =
                        AuthenticatedRedditMutedUsersResult.Loaded("subshell", emptyList(), null).also { reads += "muted" }
                },
                approvedReader = object : AuthenticatedRedditApprovedUsersReader {
                    override suspend fun load(accountStableId: String, rawCommunityName: String, after: String?, username: String?) =
                        AuthenticatedRedditApprovedUsersResult.Loaded("subshell", emptyList(), null).also { reads += "approved" }
                },
                clientMode = OAuthClientMode.REDREADER_COMPATIBILITY,
                activeAccountStableId = { account },
                activeAccountUsername = { "me" },
            )
            users.open(account, "subshell")
            users.load(account)
            users.loadMuted(account)
            users.loadApproved(account)
            reads.clear()

            val ban = async(start = CoroutineStart.UNDISPATCHED) {
                users.mutate(RedditModeratorUserBanRequest(account, "subshell", "target_user", banned = true))
            }
            // The reader pulls to refresh while the ban runs (refreshModeratorUserManagement).
            users.load(account, forceRefresh = true)
            users.loadMuted(account, forceRefresh = true)
            users.loadApproved(account, forceRefresh = true)
            release.complete(Unit)
            ban.await()

            assertTrue("muted re-read: $reads", "muted" in reads)
            assertTrue("approved re-read: $reads", "approved" in reads)
        }
    }
}

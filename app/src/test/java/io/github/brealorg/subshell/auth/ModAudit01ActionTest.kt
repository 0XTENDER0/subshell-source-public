package io.github.brealorg.subshell.auth

import io.github.brealorg.subshell.data.account.RedditModeratorAction
import io.github.brealorg.subshell.data.account.RedditModeratorActionFailureKind
import io.github.brealorg.subshell.data.account.RedditModeratorActionPhase
import io.github.brealorg.subshell.data.account.RedditModeratorActionRequest
import io.github.brealorg.subshell.data.auth.AuthCommentWriteCapability
import io.github.brealorg.subshell.data.auth.AuthCommentWriteCapabilityResult
import io.github.brealorg.subshell.data.auth.AuthSessionResult
import io.github.brealorg.subshell.data.auth.OAuthClientMode
import io.github.brealorg.subshell.data.auth.reddit.AuthenticatedRedditModerationActionResult
import io.github.brealorg.subshell.data.auth.reddit.AuthenticatedRedditModerationWriter
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * MODAUDIT01 (code review of moderation, 2026-11-24): an approve/remove/spam answered after an
 * account switch touches nothing, a cancelled write ends as an unknown outcome instead of
 * leaving the actions refused, and a cancelled authorization start is passed on.
 */
class ModAudit01ActionTest {
    private var active: String? = "account-a"
    private val events = mutableListOf<String>()

    private fun coordinator(
        capability: AuthCommentWriteCapability? = null,
        write: suspend (RedditModeratorActionRequest) -> AuthenticatedRedditModerationActionResult,
    ) = ModerationActionCoordinator(
        capability = capability,
        writer = object : AuthenticatedRedditModerationWriter {
            override suspend fun mutate(request: RedditModeratorActionRequest) = write(request)
        },
        clientMode = OAuthClientMode.REDREADER_COMPATIBILITY,
        activeAccountStableId = { active },
        onOptimisticApply = { events += "optimistic" },
        onRollback = { events += "rollback" },
        onReconcile = { events += "reconcile" },
        onApplied = { events += "applied" },
    )

    private fun request(thing: String = "t1_abc123") = RedditModeratorActionRequest(
        accountStableId = "account-a",
        communityName = "subshell",
        thingFullname = thing,
        action = RedditModeratorAction.REMOVE,
    )

    // MODAUDIT01_A_SWITCH_DURING_A_MODERATOR_WRITE_TOUCHES_NOTHING_V1
    @Test
    fun aRemovalAnsweredAfterASwitchIsNotAppliedToTheNewAccount() = runBlocking {
        val coordinator = coordinator { _ ->
            active = "account-b"
            AuthenticatedRedditModerationActionResult.Updated()
        }

        coordinator.moderate(request())

        assertEquals(listOf("optimistic"), events)
        assertEquals(RedditModeratorActionFailureKind.ACCOUNT_CHANGED, coordinator.uiState.value.failureKind)
    }

    // MODAUDIT01_A_CANCELLED_WRITE_IS_AN_UNKNOWN_OUTCOME_V1
    @Test
    fun aCancelledWriteIsReadBackAndLeavesTheActionsUsable() = runBlocking {
        withTimeout(5_000) {
            val entered = CompletableDeferred<Unit>()
            var writes = 0
            val coordinator = coordinator { _ ->
                writes += 1
                if (writes == 1) {
                    entered.complete(Unit)
                    CompletableDeferred<Unit>().await()
                }
                AuthenticatedRedditModerationActionResult.Updated()
            }
            val job = launch { coordinator.moderate(request()) }
            entered.await()
            job.cancelAndJoin()

            assertFalse("not left sending", coordinator.uiState.value.inProgress)
            assertEquals(RedditModeratorActionFailureKind.OUTCOME_UNKNOWN, coordinator.uiState.value.failureKind)
            assertEquals(listOf("optimistic", "reconcile"), events)

            coordinator.moderate(request("t1_next"))
            assertEquals(2, writes)
            assertEquals(RedditModeratorActionPhase.SUCCEEDED, coordinator.uiState.value.phase)
        }
    }

    // MODAUDIT01_A_CANCELLED_AUTHORIZATION_START_IS_RETHROWN_V1
    @Test
    fun aCancelledAuthorizationStartIsPassedOn() = runBlocking {
        var cancelledPending = 0
        val capability = object : AuthCommentWriteCapability {
            override suspend fun beginAuthorization(accountStableId: String): String =
                throw CancellationException("caller went away")
            override fun hasPendingAuthorization() = false
            override fun hasStoredCallback() = false
            override fun cancelPendingAuthorization() {
                cancelledPending += 1
            }
            override suspend fun completePendingAuthorization(): AuthCommentWriteCapabilityResult = error("unused")
            override suspend fun ensureAuthorized(accountStableId: String): AuthSessionResult =
                AuthSessionResult.ReauthenticationRequired
        }
        val coordinator = coordinator(capability) { _ -> AuthenticatedRedditModerationActionResult.AuthorizationRequired }
        coordinator.moderate(request())
        assertEquals(RedditModeratorActionPhase.AUTHORIZATION_REQUIRED, coordinator.uiState.value.phase)

        try {
            coordinator.beginAuthorization()
            fail("the cancellation was folded into a failure: ${coordinator.uiState.value}")
        } catch (_: CancellationException) {
            assertTrue(cancelledPending >= 1)
        }
    }
}

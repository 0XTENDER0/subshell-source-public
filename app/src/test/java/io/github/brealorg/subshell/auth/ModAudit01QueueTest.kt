package io.github.brealorg.subshell.auth

import io.github.brealorg.subshell.data.account.RedditModeratorAction
import io.github.brealorg.subshell.data.account.RedditModeratorActionRequest
import io.github.brealorg.subshell.data.account.RedditModeratorQueueItem
import io.github.brealorg.subshell.data.account.RedditModeratorQueueKind
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditModQueueResult
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditModeratedCommunitiesResult
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditModerationLoader
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditModerationTargetResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * MODAUDIT01_THE_READ_BACK_RELOADS_ONLY_THE_QUEUE_SHOWN_V1 (code review of moderation,
 * 2026-11-24): the read-back after a moderator action reloads the queue that is shown, for the
 * account it is shown for, and nothing else.
 */
class ModAudit01QueueTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val loader = Loader()
    private val coordinator = ModerationQueueCoordinator(moderationLoader = loader, scope = scope)

    @After
    fun tearDown() {
        scope.cancel()
    }

    private val item = RedditModeratorQueueItem(
        fullname = "t3_s",
        kind = RedditModeratorQueueKind.POST,
        communityName = "subshell",
        author = "poster",
        summary = "A reported post",
    )

    private fun request(account: String) =
        RedditModeratorActionRequest(account, "subshell", "t3_s", RedditModeratorAction.REMOVE)

    @Test
    fun aLateAnswerForTheOldAccountLeavesTheNewAccountsQueue() {
        coordinator.loadRedditModeratorCommunities("account-b")
        coordinator.loadRedditModQueue("account-b", "subshell")
        val shown = coordinator.redditModerationUiState.value
        val loadsBefore = loader.queueLoads.toList()

        coordinator.reconcileModerationQueue(request("account-a"))

        assertEquals(loadsBefore, loader.queueLoads)
        assertEquals(shown, coordinator.redditModerationUiState.value)
    }

    @Test
    fun anActionFromAPostMenuWithNoQueueOpenReadsNothing() {
        coordinator.loadRedditModeratorCommunities("account-a")

        coordinator.reconcileModerationQueue(request("account-a"))

        assertEquals(emptyList<String>(), loader.queueLoads)
        assertEquals(null, coordinator.redditModerationUiState.value.queueCommunityName)
    }

    @Test
    fun theShownQueueIsStillReadBack() {
        coordinator.loadRedditModQueue("account-a", "subshell")

        coordinator.reconcileModerationQueue(request("account-a"))

        assertEquals(listOf("account-a:subshell", "account-a:subshell"), loader.queueLoads)
    }

    private inner class Loader : AuthenticatedRedditModerationLoader {
        val queueLoads = mutableListOf<String>()

        override suspend fun loadModeratorCommunities(accountStableId: String): AuthenticatedRedditModeratedCommunitiesResult =
            AuthenticatedRedditModeratedCommunitiesResult.Loaded(setOf("subshell"))

        override suspend fun loadModQueue(
            accountStableId: String,
            rawCommunityName: String,
            after: String?,
        ): AuthenticatedRedditModQueueResult {
            queueLoads += "$accountStableId:$rawCommunityName"
            return AuthenticatedRedditModQueueResult.Loaded(rawCommunityName, listOf(item), null)
        }

        override suspend fun resolveTargetPost(accountStableId: String, postId: String): AuthenticatedRedditModerationTargetResult =
            AuthenticatedRedditModerationTargetResult.NotFound
    }
}

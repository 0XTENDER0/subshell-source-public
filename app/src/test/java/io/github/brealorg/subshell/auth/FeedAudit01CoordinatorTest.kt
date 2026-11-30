package io.github.brealorg.subshell.auth

import io.github.brealorg.subshell.data.RedditFeedSort
import io.github.brealorg.subshell.data.RedditMainFeed
import io.github.brealorg.subshell.data.RepositoryLoadOperation
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditFeedTarget
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditFeedUpdateResult
import io.github.brealorg.subshell.data.auth.authenticatedRedditFeedQueryKey
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * FEEDAUDIT01_ANOTHER_FEEDS_REQUEST_IS_NOT_CANCELLED_V1 (code review of feeds and their cache,
 * 2026-11-23): one coordinator serves every feed. Opening a community cancelled Home's refresh
 * still in flight, before its page was stored; Home had used its one automatic refresh, so it
 * kept the old list for the rest of the process.
 */
class FeedAudit01CoordinatorTest {
    @Test
    fun openingACommunityLetsHomesRefreshFinish() = runBlocking {
        val account = "reddit:redreader_compatibility:t2_reader"
        val home = AuthenticatedRedditFeedTarget.main(feed = RedditMainFeed.HOME, sort = RedditFeedSort.BEST)
        val community = AuthenticatedRedditFeedTarget.community(name = "kotlin", sort = RedditFeedSort.HOT)
        val homeAnswer = CompletableDeferred<Unit>()
        val stored = mutableListOf<AuthenticatedRedditFeedTarget>()
        val coordinator = RedditFeedRequestCoordinator(
            scope = this,
            updater = { accountStableId, operation, target ->
                // The network call: cancellable, as a real one is.
                if (target == home) homeAnswer.await()
                stored += target
                AuthenticatedRedditFeedUpdateResult.Applied(
                    queryKey = authenticatedRedditFeedQueryKey(accountStableId, target),
                    operation = operation,
                    networkItemCount = 1,
                    storedItemCount = 1,
                    endReached = false,
                )
            },
        )

        coordinator.update(account, RepositoryLoadOperation.REFRESH, home)
        yield()
        coordinator.update(account, RepositoryLoadOperation.REFRESH, community)
        yield()
        homeAnswer.complete(Unit)
        yield()
        yield()

        assertEquals("Home's page was stored too", setOf(home, community), stored.toSet())
    }
}

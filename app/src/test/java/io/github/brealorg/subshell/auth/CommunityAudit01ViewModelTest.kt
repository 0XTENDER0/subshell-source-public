package io.github.brealorg.subshell.auth

import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import io.github.brealorg.subshell.data.account.AccountSessionDirectory
import io.github.brealorg.subshell.data.account.AccountSessionDirectorySnapshot
import io.github.brealorg.subshell.data.account.AccountSessionSource
import io.github.brealorg.subshell.data.account.AccountSessionState
import io.github.brealorg.subshell.data.account.AccountSessionSummary
import io.github.brealorg.subshell.data.account.CommunityMembershipAction
import io.github.brealorg.subshell.data.account.CommunityMembershipFailureKind
import io.github.brealorg.subshell.data.account.CommunityMembershipPhase
import io.github.brealorg.subshell.data.account.blocksActionFor
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditSubscriptionsLoader
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditSubscriptionsResult
import io.github.brealorg.subshell.data.auth.reddit.AuthenticatedCommunityMembershipResult
import io.github.brealorg.subshell.data.auth.reddit.RedditFavoriteCommunityWriter
import io.github.brealorg.subshell.data.auth.reddit.RedditFavoriteWriteResult
import io.github.brealorg.subshell.model.Community
import java.time.Duration
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * COMMUNITYAUDIT01 (code review of joining, favourites and mutes, 2026-11-26): the read backs that
 * the communities ViewModel drives after a join, a leave or a favourite change.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CommunityAudit01ViewModelTest {
    private val alice = "reddit:alice"
    private val bob = "reddit:bob"

    // COMMUNITYAUDIT01_A_FAVORITE_READ_BACK_STOPS_ON_ANOTHER_ACCOUNT_V1: alice stars r/kotlin, then
    // switches to bob while the write is out; bob's joined list is loading.
    @Test
    fun aFavoriteReadBackAfterASwitchLeavesTheNewAccountsList() {
        val directory = SwitchableDirectory(alice)
        val loader = GatedLoader()
        val writerGate = CompletableDeferred<Unit>()
        val viewModel = viewModel(
            loader,
            directory,
            favoriteWriter = { writerGate.await(); RedditFavoriteWriteResult.Updated },
        )

        viewModel.communities().updateRedditFavorite(alice, "kotlin", true)
        idle()
        directory.active = bob
        viewModel.communities().loadRedditSubscriptions(bob, forceRefresh = false)
        idle()
        writerGate.complete(Unit)
        idle()
        loader.answer(loaded("python"))
        idleFor(10_000)

        val state = viewModel.communities().redditSubscriptionsUiState.value
        assertEquals(bob, state.accountStableId)
        assertEquals(listOf(bob), loader.synchronized)
    }

    // COMMUNITYAUDIT01_AN_UNKNOWN_OUTCOME_SURVIVES_THE_NEXT_COMMUNITY_V1: r/a's answer was lost; a
    // refused join of r/b must not end r/a's read back.
    @Test
    fun anUnknownOutcomeIsStillReadBackAfterAnotherCommunitysWrite() {
        val loader = GatedLoader()
        val viewModel = viewModel(
            loader,
            SwitchableDirectory(alice),
            membershipWriter = { request ->
                if (request.communityName == "a") {
                    AuthenticatedCommunityMembershipResult.Failed(CommunityMembershipFailureKind.OUTCOME_UNKNOWN)
                } else {
                    AuthenticatedCommunityMembershipResult.Failed(CommunityMembershipFailureKind.HTTP, statusCode = 403)
                }
            },
        )

        viewModel.communities().updateCommunityMembership(alice, "a", CommunityMembershipAction.JOIN)
        idle()
        loader.answer(loaded("android"))
        idle()
        viewModel.communities().updateCommunityMembership(alice, "b", CommunityMembershipAction.JOIN)
        idle()

        assertTrue(viewModel.communities().communityMembershipUiState.value.blocksActionFor(alice, "a"))
        val before = loader.synchronized.size
        idleFor(1_600)
        assertTrue("r/a's next read back step ran", loader.synchronized.size > before)
    }

    // COMMUNITYAUDIT01_A_READ_BACK_READS_AFTER_THE_WRITE_V1: a pull to refresh was already reading
    // when the join landed; its list is from before the join.
    @Test
    fun aJoinDuringARefreshIsReadBackWithAListFromAfterIt() {
        val loader = GatedLoader()
        val viewModel = viewModel(loader, SwitchableDirectory(alice))

        viewModel.communities().loadRedditSubscriptions(alice, forceRefresh = true)
        idle()
        viewModel.communities().updateCommunityMembership(alice, "kotlin", CommunityMembershipAction.JOIN)
        idle()
        // The read back started its own read after the join.
        assertEquals(2, loader.synchronized.size)
        loader.answer(loaded("android", "kotlin"))
        idle()
        // The refresh from before the join answers last; it decides nothing.
        loader.answerAll(loaded("android"))
        idle()
        val membership = viewModel.communities().communityMembershipUiState.value
        assertNotEquals(CommunityMembershipFailureKind.OUTCOME_UNKNOWN, membership.failureKind)
        assertEquals(CommunityMembershipPhase.IDLE, membership.phase)
    }

    private fun viewModel(
        loader: AuthenticatedRedditSubscriptionsLoader,
        directory: AccountSessionDirectory,
        membershipWriter: io.github.brealorg.subshell.data.auth.reddit.AuthenticatedCommunityMembershipWriter =
            io.github.brealorg.subshell.data.auth.reddit.AuthenticatedCommunityMembershipWriter { request ->
                AuthenticatedCommunityMembershipResult.Updated(request)
            },
        favoriteWriter: RedditFavoriteCommunityWriter? = null,
    ): AuthConnectViewModel =
        AuthConnectViewModel(
            ApplicationProvider.getApplicationContext<Application>(),
            unavailableAuthApplicationRuntime().copy(
                redditSubscriptionsLoader = loader,
                accountSessionDirectory = directory,
                communityMembershipWriter = membershipWriter,
                redditFavoriteWriter = favoriteWriter,
            ),
        )

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
    private fun idleFor(millis: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis))

    private fun loaded(vararg names: String) = AuthenticatedRedditSubscriptionsResult.Loaded(
        communities = names.map { name ->
            Community(id = "t5_$name", name = name, description = "", members = "1", accent = 0L, joined = true)
        },
        fromCache = false,
    )

    /** Each synchronisation waits for its own answer; the cache is empty. */
    private class GatedLoader : AuthenticatedRedditSubscriptionsLoader {
        val synchronized = mutableListOf<String>()
        private val waiting = ArrayDeque<CompletableDeferred<AuthenticatedRedditSubscriptionsResult>>()

        override suspend fun cached(accountStableId: String) = AuthenticatedRedditSubscriptionsResult.NotCached

        override suspend fun synchronize(accountStableId: String): AuthenticatedRedditSubscriptionsResult {
            synchronized += accountStableId
            val gate = CompletableDeferred<AuthenticatedRedditSubscriptionsResult>()
            waiting.addLast(gate)
            return gate.await()
        }

        /** Answers the newest read still waiting. */
        fun answer(result: AuthenticatedRedditSubscriptionsResult) {
            while (waiting.isNotEmpty()) {
                val gate = waiting.removeLast()
                if (!gate.isCompleted) {
                    gate.complete(result)
                    return
                }
            }
        }

        fun answerAll(result: AuthenticatedRedditSubscriptionsResult) {
            while (waiting.isNotEmpty()) waiting.removeFirst().complete(result)
        }
    }

    private class SwitchableDirectory(var active: String) : AccountSessionDirectory {
        override fun snapshot() = AccountSessionDirectorySnapshot(
            accounts = listOf("reddit:alice", "reddit:bob").map { id ->
                AccountSessionSummary(
                    stableId = id,
                    username = id.substringAfter(':'),
                    source = AccountSessionSource.AUTHENTICATED,
                    state = AccountSessionState.CONNECTED,
                    providerLabel = "Reddit",
                )
            },
            activeAccountId = active,
        )

        override fun selectAccount(stableId: String) = snapshot()
    }
}

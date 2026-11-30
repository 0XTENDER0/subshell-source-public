package io.github.brealorg.subshell.ui

import io.github.brealorg.subshell.auth.PostVoteCoordinator
import io.github.brealorg.subshell.data.SampleData
import io.github.brealorg.subshell.data.account.AccountSessionSource
import io.github.brealorg.subshell.data.account.AccountSessionState
import io.github.brealorg.subshell.data.account.AccountSessionSummary
import io.github.brealorg.subshell.data.account.PostVoteFailureKind
import io.github.brealorg.subshell.data.account.PostVotePhase
import io.github.brealorg.subshell.data.account.PostVoteRequest
import io.github.brealorg.subshell.data.account.PostVoteUiState
import io.github.brealorg.subshell.data.account.localFixtureAccountSummaries
import io.github.brealorg.subshell.data.auth.reddit.AuthenticatedPostVoteResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** VOTEAUDIT01 (code review of votes and swipes, 2026-11-23): each finding about votes. */
class VoteAudit01Test {
    private val voter = AccountSessionSummary(
        stableId = "reddit:voter",
        username = "voter",
        source = AccountSessionSource.AUTHENTICATED,
        state = AccountSessionState.CONNECTED,
        providerLabel = "Reddit",
    )
    private val postA = SampleData.posts.first().copy(id = "aaa111", score = 10, vote = 0)
    private val postB = SampleData.posts.first().copy(id = "bbb222", score = 20, vote = 0)
    private val comment = SampleData.comments.first().copy(id = "ccc333", score = 5, vote = 0)

    private fun authenticatedState(): Pair<SubshellState, MutableList<PostVoteRequest>> {
        val requests = mutableListOf<PostVoteRequest>()
        val state = SubshellState(initialAccountSessions = listOf(voter), initialActiveAccountId = voter.stableId)
        state.setAuthenticatedPostVoteRequester { request -> requests += request }
        return state to requests
    }

    /** In flight: the target has an override that is not a settled one. */
    private fun inFlight(state: SubshellState, target: String): Boolean =
        target !in ((state.settledOverrideTargetsKey() as Pair<*, *>).first as Set<*>)

    // VOTEAUDIT01_THE_ONE_WAITING_AUTHORIZATION_IS_CHECKED_UNDER_THE_LOCK_V1
    @Test
    fun aVoteQueuedBehindOneThatEndsUpWaitingForAuthorizationIsRefused() = runBlocking {
        val sent = mutableListOf<String>()
        val firstAnswer = CompletableDeferred<AuthenticatedPostVoteResult>()
        val votes = PostVoteCoordinator(
            capability = null,
            writer = { request ->
                sent += request.postFullname
                if (request.postFullname == "t3_aaa111") firstAnswer.await() else AuthenticatedPostVoteResult.AuthorizationRequired
            },
            clientMode = null,
            activeAccountStableId = { voter.stableId },
        )
        val first = launch(start = CoroutineStart.UNDISPATCHED) { votes.vote(PostVoteRequest(voter.stableId, "t3_aaa111", 1)) }
        // B arrives while A is still being sent, before A turns out to need authorization.
        val second = launch(start = CoroutineStart.UNDISPATCHED) { votes.vote(PostVoteRequest(voter.stableId, "t3_bbb222", 1)) }
        firstAnswer.complete(AuthenticatedPostVoteResult.AuthorizationRequired)
        first.join()
        second.join()

        assertEquals("only A was sent; B must not replace A's waiting authorization", listOf("t3_aaa111"), sent)
        assertEquals("t3_aaa111", votes.uiState.value.postFullname)
        assertEquals(PostVotePhase.AUTHORIZATION_REQUIRED, votes.uiState.value.phase)
        assertTrue(votes.uiState.value.settlements.any { it.postFullname == "t3_bbb222" && !it.succeeded })
    }

    // VOTEAUDIT01_ANOTHER_ACCOUNTS_WAITING_AUTHORIZATION_DOES_NOT_BLOCK_V1
    @Test
    fun aWaitingAuthorizationOfAnotherAccountDoesNotBlockTheNewAccount() = runBlocking {
        var active = voter.stableId
        val sent = mutableListOf<PostVoteRequest>()
        val votes = PostVoteCoordinator(
            capability = null,
            writer = { request ->
                sent += request
                if (request.accountStableId == voter.stableId) {
                    AuthenticatedPostVoteResult.AuthorizationRequired
                } else {
                    AuthenticatedPostVoteResult.Voted(request)
                }
            },
            clientMode = null,
            activeAccountStableId = { active },
        )
        votes.vote(PostVoteRequest(voter.stableId, "t3_aaa111", 1))
        assertEquals(PostVotePhase.AUTHORIZATION_REQUIRED, votes.uiState.value.phase)

        active = "reddit:other"
        votes.vote(PostVoteRequest("reddit:other", "t3_bbb222", -1))

        assertEquals(listOf("t3_aaa111", "t3_bbb222"), sent.map { it.postFullname })
        assertEquals(PostVotePhase.SUCCEEDED, votes.uiState.value.phase)
        assertTrue(
            "the old account's waiting vote is ended",
            votes.uiState.value.settlements.any { it.accountStableId == voter.stableId && !it.succeeded },
        )
    }

    // VOTEAUDIT01_A_STATE_FOR_ANOTHER_ACCOUNT_IS_IGNORED_V1
    @Test
    fun aStateForAnotherAccountLeavesThisAccountsVotesAlone() {
        val (state, requests) = authenticatedState()
        state.vote(postA, 1)
        state.synchronizePostVoteState(
            PostVoteUiState(
                phase = PostVotePhase.FAILED,
                accountStableId = "reddit:other",
                postFullname = "t3_zzz999",
                direction = 1,
                failureKind = PostVoteFailureKind.ACCOUNT_CHANGED,
            ),
        )
        assertEquals(1, state.effectivePostVote(postA))
        assertTrue("A's vote is still in flight", inFlight(state, "t3_aaa111"))
        assertEquals(1, requests.size)
    }

    // VOTEAUDIT01_A_VOTE_IS_SETTLED_ONCE_V1
    @Test
    fun aQueuedVoteIsNotUndoneWhenTheFirstSettles() = runBlocking {
        val (state, requests) = authenticatedState()
        val votes = PostVoteCoordinator(
            capability = null,
            writer = { request -> AuthenticatedPostVoteResult.Voted(request) },
            clientMode = null,
            activeAccountStableId = { voter.stableId },
        )
        state.vote(postA, 1)
        state.vote(postA, 1) // take it back while the upvote is on its way
        votes.vote(requests[0])
        state.synchronizePostVoteState(votes.uiState.value)

        assertEquals("the waiting wish was sent", 2, requests.size)
        assertEquals(0, requests[1].direction)
        assertEquals("the screen keeps the reader's wish", 0, state.effectivePostVote(postA))
        assertTrue("the second vote is in flight", inFlight(state, "t3_aaa111"))
    }

    // VOTEAUDIT01_A_SETTLEMENT_ENDS_ONLY_THE_VOTE_IT_SETTLES_V1
    @Test
    fun anAnswerToAnOlderVoteDoesNotEndTheNewerOne() = runBlocking {
        val (state, requests) = authenticatedState()
        var answer: (PostVoteRequest) -> AuthenticatedPostVoteResult = {
            AuthenticatedPostVoteResult.Failed(PostVoteFailureKind.TRANSPORT, retryable = true)
        }
        val votes = PostVoteCoordinator(
            capability = null,
            writer = { request -> answer(request) },
            clientMode = null,
            activeAccountStableId = { voter.stableId },
        )
        state.vote(postA, 1)
        votes.vote(requests[0])
        state.synchronizePostVoteState(votes.uiState.value)
        assertEquals(0, state.effectivePostVote(postA))

        // The reader downvotes; before it is sent, the old upvote is retried and Reddit takes it.
        state.vote(postA, -1)
        answer = { request -> AuthenticatedPostVoteResult.Voted(request) }
        votes.retry()
        state.synchronizePostVoteState(votes.uiState.value)

        assertEquals("the screen keeps the newer downvote", -1, state.effectivePostVote(postA))
        assertTrue("the downvote is still in flight", inFlight(state, "t3_aaa111"))

        votes.vote(requests.last())
        state.synchronizePostVoteState(votes.uiState.value)
        assertEquals(-1, state.effectivePostVote(postA))
        assertTrue(!inFlight(state, "t3_aaa111"))
    }

    // VOTEAUDIT01_LOCAL_COMMENT_VOTES_BELONG_TO_THEIR_ACCOUNT_V1
    @Test
    fun aLocalAccountsCommentVotesStayWithIt() {
        val accounts = localFixtureAccountSummaries(listOf("first", "second"))
        val state = SubshellState(initialAccountSessions = accounts, initialActiveAccountId = accounts[0].stableId)
        state.vote(comment, 1)
        assertEquals(1, state.effectiveCommentVote(comment))

        state.switchAccount(accounts[1].stableId)
        assertEquals("the other account's comment vote is not shown", 0, state.effectiveCommentVote(comment))
    }

    // VOTEAUDIT01_A_COMMENT_VOTE_NAMES_ITS_THREAD_V1 (for the read-back after a lost answer)
    @Test
    fun aCommentVoteCarriesItsThreadAlsoWhenItWaited() = runBlocking {
        val (state, requests) = authenticatedState()
        state.openFromMainFeed(postB)
        state.vote(comment, 1)
        state.vote(comment, -1) // waits behind the upvote
        assertEquals("t3_bbb222", requests.single().threadPostFullname)
        val votes = PostVoteCoordinator(
            capability = null,
            writer = { request -> AuthenticatedPostVoteResult.Voted(request) },
            clientMode = null,
            activeAccountStableId = { voter.stableId },
        )
        votes.vote(requests[0])
        state.synchronizePostVoteState(votes.uiState.value)
        assertEquals(PostVoteRequest(voter.stableId, "t1_ccc333", -1, threadPostFullname = "t3_bbb222"), requests.last())
    }
}

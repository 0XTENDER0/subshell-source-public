package io.github.brealorg.subshell.ui

import io.github.brealorg.subshell.data.SampleData
import io.github.brealorg.subshell.data.account.AccountSessionSource
import io.github.brealorg.subshell.data.account.AccountSessionState
import io.github.brealorg.subshell.data.account.AccountSessionSummary
import io.github.brealorg.subshell.data.account.PostVotePhase
import io.github.brealorg.subshell.data.account.PostVoteRequest
import io.github.brealorg.subshell.data.account.PostVoteSettlement
import io.github.brealorg.subshell.data.account.PostVoteUiState
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * VOTEQUEUE01_A_VOTE_DURING_A_VOTE_IS_SENT_AFTER_IT_V1 (owner 2026-11-21): a second vote
 * while the first is in flight is shown at once and sent after Reddit settles the first,
 * only the latest wish and only if it differs; a failed first vote drops it.
 */
class VoteQueue01Test {
    private val account = AccountSessionSummary(
        stableId = "reddit:voter",
        username = "voter",
        source = AccountSessionSource.AUTHENTICATED,
        state = AccountSessionState.CONNECTED,
        providerLabel = "Reddit",
    )
    private val post = SampleData.posts.first().copy(id = "abc123", score = 10, vote = 0)
    private val comment = SampleData.comments.first().copy(id = "def456", score = 5, vote = 0)

    private fun authenticatedState(): Pair<SubshellState, MutableList<PostVoteRequest>> {
        val requests = mutableListOf<PostVoteRequest>()
        val state = SubshellState(initialAccountSessions = listOf(account), initialActiveAccountId = account.stableId)
        state.setAuthenticatedPostVoteRequester { request -> requests += request }
        return state to requests
    }

    private var settlementSequence = 0L

    // As the coordinator does, every end of a vote rides along as a settlement; the state
    // settles votes only through those (VOTEAUDIT01_A_VOTE_IS_SETTLED_ONCE_V1).
    private fun sync(state: SubshellState, phase: PostVotePhase, fullname: String, direction: Int, accountId: String = account.stableId) =
        state.synchronizePostVoteState(
            PostVoteUiState(
                phase = phase,
                accountStableId = accountId,
                postFullname = fullname,
                direction = direction,
                settlements = if (phase == PostVotePhase.SUCCEEDED || phase == PostVotePhase.FAILED) {
                    listOf(PostVoteSettlement(++settlementSequence, accountId, fullname, direction, phase == PostVotePhase.SUCCEEDED))
                } else {
                    emptyList()
                },
            ),
        )

    @Test
    fun theSecondVoteIsSentWhenTheFirstSettles() {
        val (state, requests) = authenticatedState()
        state.vote(post, 1)
        sync(state, PostVotePhase.SENDING, "t3_abc123", 1)
        state.vote(post, 1) // remove the upvote, while the upvote is still on its way
        assertEquals(0, state.effectivePostVote(post))
        sync(state, PostVotePhase.SENDING, "t3_abc123", 1) // the flow repeating itself keeps the wish
        assertEquals(0, state.effectivePostVote(post))
        assertEquals(1, requests.size)

        sync(state, PostVotePhase.SUCCEEDED, "t3_abc123", 1)
        assertEquals(PostVoteRequest(account.stableId, "t3_abc123", 0), requests.last())
        assertEquals(2, requests.size)
        assertEquals(0, state.effectivePostVote(post))

        sync(state, PostVotePhase.SUCCEEDED, "t3_abc123", 0)
        assertEquals(2, requests.size)
        assertEquals(0, state.effectivePostVote(post))
    }

    @Test
    fun onlyTheLatestWishIsSentAndNothingWhenItIsWhatRedditTook() {
        val (state, requests) = authenticatedState()
        state.vote(post, 1)
        state.vote(post, 1) // remove
        state.vote(post, 1) // upvote again: the same as the vote in flight
        assertEquals(1, state.effectivePostVote(post))
        sync(state, PostVotePhase.SUCCEEDED, "t3_abc123", 1)
        assertEquals(1, requests.size)
        assertEquals(1, state.effectivePostVote(post))
    }

    @Test
    fun aFailedFirstVoteDropsTheWaitingOne() {
        val (state, requests) = authenticatedState()
        state.vote(post, 1)
        state.vote(post, -1)
        assertEquals(-1, state.effectivePostVote(post))
        sync(state, PostVotePhase.FAILED, "t3_abc123", 1)
        assertEquals(1, requests.size)
        assertEquals(0, state.effectivePostVote(post))
        // Free again: a new vote goes at once.
        state.vote(post, -1)
        assertEquals(PostVoteRequest(account.stableId, "t3_abc123", -1), requests.last())
    }

    @Test
    fun aFailedSecondVoteFallsBackToWhatRedditTookFirst() {
        val (state, requests) = authenticatedState()
        state.vote(post, 1)
        state.vote(post, 1) // remove, waits
        sync(state, PostVotePhase.SUCCEEDED, "t3_abc123", 1)
        assertEquals(0, requests.last().direction)
        sync(state, PostVotePhase.FAILED, "t3_abc123", 0)
        assertEquals(1, state.effectivePostVote(post))
    }

    @Test
    fun commentsQueueTheSameWay() {
        val (state, requests) = authenticatedState()
        state.vote(comment, -1)
        state.vote(comment, 1)
        assertEquals(1, state.effectiveCommentVote(comment))
        sync(state, PostVotePhase.SUCCEEDED, "t1_def456", -1)
        assertEquals(PostVoteRequest(account.stableId, "t1_def456", 1), requests.last())
    }

    // VOTEAUDIT01_A_STATE_FOR_ANOTHER_ACCOUNT_IS_IGNORED_V1: this used to send a state of
    // another account, which cleared everything; the switch itself is what drops the wait.
    @Test
    fun anotherAccountDropsTheWaitingVote() {
        val other = account.copy(stableId = "reddit:other", username = "other")
        val requests = mutableListOf<PostVoteRequest>()
        val state = SubshellState(initialAccountSessions = listOf(account, other), initialActiveAccountId = account.stableId)
        state.setAuthenticatedPostVoteRequester { request -> requests += request }
        state.vote(post, 1)
        state.vote(post, -1)
        state.switchAccount(other.stableId)
        state.switchAccount(account.stableId)
        sync(state, PostVotePhase.SUCCEEDED, "t3_abc123", 1)
        // The waiting downvote is gone; the screen shows what Reddit took.
        assertEquals(1, state.effectivePostVote(post))
        assertEquals(1, requests.size)
    }
}

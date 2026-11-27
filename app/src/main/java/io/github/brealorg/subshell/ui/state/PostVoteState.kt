package io.github.brealorg.subshell.ui.state

import androidx.compose.runtime.mutableStateMapOf
import io.github.brealorg.subshell.data.SubshellRepository
import io.github.brealorg.subshell.data.account.PostVotePhase
import io.github.brealorg.subshell.data.account.PostVoteRequest
import io.github.brealorg.subshell.data.account.PostVoteSettlement
import io.github.brealorg.subshell.data.account.PostVoteUiState
import io.github.brealorg.subshell.data.account.normalizeCommentVoteFullname
import io.github.brealorg.subshell.data.account.normalizePostVoteFullname
import io.github.brealorg.subshell.model.Comment
import io.github.brealorg.subshell.model.Post
import io.github.brealorg.subshell.ui.nextPostVoteDirection
import io.github.brealorg.subshell.ui.postScoreForEffectiveVote

/**
 * Post and comment votes: the local vote maps of an unauthenticated
 * account, and for an authenticated one the optimistic override, rollback
 * and in-flight marker per target plus the requester MainActivity sets.
 * [synchronizePostVoteState] reconciles the vote flow's phases (success
 * keeps, failure rolls back, another account clears).
 * Extracted verbatim from SubshellState, which holds one instance and
 * forwards its public API to it. The account post actions (capture,
 * replace on account switch, persistence) stay in SubshellState and read
 * [votes] through its forwarder; account switch and session sync call
 * [clearAuthenticatedPostVoteState]. Behaviour is unchanged.
 */
internal class PostVoteState(
    private val repository: SubshellRepository,
    private val persistActiveAccountPostActions: () -> Unit,
    private val activeAccountIdProvider: () -> String,
    private val activeAccountIsAuthenticatedProvider: () -> Boolean,
    private val localMutationsAllowedProvider: () -> Boolean,
) {
    private val activeAccountId: String
        get() = activeAccountIdProvider()
    private val activeAccountIsAuthenticated: Boolean
        get() = activeAccountIsAuthenticatedProvider()
    private val localMutationsAllowed: Boolean
        get() = localMutationsAllowedProvider()
    val votes = mutableStateMapOf<String, Int>()
    private val commentVotes = mutableStateMapOf<String, Int>()
    private val authenticatedPostVoteOverrides = mutableStateMapOf<String, Int>()
    private val authenticatedPostVoteRollback = mutableMapOf<String, Int?>()
    // VOTEAUDIT01_A_SETTLEMENT_ENDS_ONLY_THE_VOTE_IT_SETTLES_V1 (review 2026-11-23): each
    // target in flight remembers the direction sent, so the end of an older vote (a retry
    // of a failed one, say) does not end the newer one.
    private val authenticatedPostVotesInFlight = mutableStateMapOf<String, VoteInFlight>()
    // VOTEQUEUE01_A_VOTE_DURING_A_VOTE_IS_SENT_AFTER_IT_V1 (owner 2026-11-21): a vote on a
    // target whose vote is still in flight used to be ignored (a quick second swipe did
    // nothing). It is shown at once and kept here, the latest wish only, and sent when
    // Reddit has settled the first, if it differs from what Reddit took. A failed first
    // vote drops it: it was based on a vote Reddit never took.
    private val authenticatedPostVotesQueued = mutableMapOf<String, Int>()
    private var lastAppliedSettlementSequence = 0L
    private var requestAuthenticatedPostVote: (PostVoteRequest) -> Unit = {}

    fun postVoteControlEnabled(post: Post): Boolean =
        localMutationsAllowed || runCatching { normalizePostVoteFullname(post.id) }.getOrNull() != null

    fun commentVoteControlEnabled(comment: Comment): Boolean =
        localMutationsAllowed || runCatching { normalizeCommentVoteFullname(comment.id) }.getOrNull() != null

    /** A vote on this target is being sent (or waits behind one): for styling only. */
    fun voteInFlight(target: String): Boolean = target in authenticatedPostVotesInFlight

    fun setAuthenticatedPostVoteRequester(
        requester: (PostVoteRequest) -> Unit,
    ) {
        requestAuthenticatedPostVote = requester
    }

    fun effectivePostVote(post: Post): Int =
        if (activeAccountIsAuthenticated) {
            runCatching { normalizePostVoteFullname(post.id) }
                .getOrNull()
                ?.let(authenticatedPostVoteOverrides::get)
                ?: post.vote
        } else {
            votes[post.id] ?: post.vote
        }

    fun effectivePostScore(post: Post): Int = postScoreForEffectiveVote(
        serverScore = post.score,
        serverVote = post.vote,
        effectiveVote = effectivePostVote(post),
    )

    fun effectiveCommentVote(comment: Comment): Int =
        if (activeAccountIsAuthenticated) {
            runCatching { normalizeCommentVoteFullname(comment.id) }
                .getOrNull()
                ?.let(authenticatedPostVoteOverrides::get)
                ?: comment.vote
        } else {
            commentVotes[comment.id] ?: comment.vote
        }

    fun effectiveCommentScore(comment: Comment): Int = postScoreForEffectiveVote(
        serverScore = comment.score,
        serverVote = comment.vote,
        effectiveVote = effectiveCommentVote(comment),
    )

    fun vote(postId: String, direction: Int) {
        if (!localMutationsAllowed) return
        val normalizedPostId = postId.trim()
        if (normalizedPostId.isEmpty() || (direction != -1 && direction != 1)) return
        val appliedDirection = if (votes[normalizedPostId] == direction) {
            votes.remove(normalizedPostId)
            0
        } else {
            votes[normalizedPostId] = direction
            direction
        }
        repository.recordVote(normalizedPostId, appliedDirection)
        persistActiveAccountPostActions()
    }

    fun vote(post: Post, direction: Int) {
        if (!activeAccountIsAuthenticated) {
            vote(post.id, direction)
            return
        }
        if (direction != -1 && direction != 1) return
        val postFullname = runCatching {
            normalizePostVoteFullname(post.id)
        }.getOrNull() ?: return
        if (postFullname in authenticatedPostVotesInFlight) {
            queueVote(postFullname, nextPostVoteDirection(effectivePostVote(post), direction))
            return
        }
        val currentVote = effectivePostVote(post)
        val targetVote = nextPostVoteDirection(currentVote, direction)
        authenticatedPostVoteRollback[postFullname] =
            authenticatedPostVoteOverrides[postFullname]
        authenticatedPostVoteOverrides[postFullname] = targetVote
        authenticatedPostVotesInFlight[postFullname] = VoteInFlight(targetVote, threadPostFullname = null)
        requestAuthenticatedPostVote(
            PostVoteRequest(
                accountStableId = activeAccountId,
                postFullname = postFullname,
                direction = targetVote,
            ),
        )
    }

    fun vote(comment: Comment, direction: Int, threadPostId: String? = null) {
        if (direction != -1 && direction != 1) return
        if (!activeAccountIsAuthenticated) {
            val normalizedCommentId = comment.id.trim()
            if (normalizedCommentId.isEmpty()) return
            if (commentVotes[normalizedCommentId] == direction) {
                commentVotes.remove(normalizedCommentId)
            } else {
                commentVotes[normalizedCommentId] = direction
            }
            return
        }
        val commentFullname = runCatching {
            normalizeCommentVoteFullname(comment.id)
        }.getOrNull() ?: return
        if (commentFullname in authenticatedPostVotesInFlight) {
            queueVote(commentFullname, nextPostVoteDirection(effectiveCommentVote(comment), direction))
            return
        }
        val currentVote = effectiveCommentVote(comment)
        val targetVote = nextPostVoteDirection(currentVote, direction)
        authenticatedPostVoteRollback[commentFullname] =
            authenticatedPostVoteOverrides[commentFullname]
        authenticatedPostVoteOverrides[commentFullname] = targetVote
        // VOTEAUDIT01_A_COMMENT_VOTE_NAMES_ITS_THREAD_V1
        val thread = threadPostId?.let { id -> runCatching { normalizePostVoteFullname(id) }.getOrNull() }
            ?.takeIf { fullname -> fullname.startsWith("t3_") }
        authenticatedPostVotesInFlight[commentFullname] = VoteInFlight(targetVote, thread)
        requestAuthenticatedPostVote(
            PostVoteRequest(
                accountStableId = activeAccountId,
                postFullname = commentFullname,
                direction = targetVote,
                threadPostFullname = thread,
            ),
        )
    }

    fun synchronizePostVoteState(postVoteState: PostVoteUiState) {
        if (!activeAccountIsAuthenticated) {
            clearAuthenticatedPostVoteState()
            return
        }
        // VOTEAUDIT01_A_STATE_FOR_ANOTHER_ACCOUNT_IS_IGNORED_V1 (review 2026-11-23): a state
        // of another account (an old vote ending after a switch) used to clear this
        // account's votes in flight. It is not this account's; the switch itself clears.
        if (
            postVoteState.accountStableId != null &&
            postVoteState.accountStableId != activeAccountId
        ) {
            return
        }
        applySettlements(postVoteState.settlements)
        val postFullname = postVoteState.postFullname ?: return
        val direction = postVoteState.direction ?: return
        when (postVoteState.phase) {
            PostVotePhase.SENDING,
            PostVotePhase.AUTHORIZATION_REQUIRED,
            PostVotePhase.AUTHORIZING,
            PostVotePhase.AWAITING_CALLBACK,
            -> {
                // A vote this screen did not start (a retry, or one handed back after a
                // rebuild) is shown in flight; one already in flight keeps what it shows.
                if (postFullname !in authenticatedPostVotesInFlight) {
                    if (!authenticatedPostVoteRollback.containsKey(postFullname)) {
                        authenticatedPostVoteRollback[postFullname] =
                            authenticatedPostVoteOverrides[postFullname]
                    }
                    authenticatedPostVoteOverrides[postFullname] = direction
                    authenticatedPostVotesInFlight[postFullname] = VoteInFlight(direction, threadPostFullname = null)
                }
            }

            // VOTEAUDIT01_A_VOTE_IS_SETTLED_ONCE_V1 (review 2026-11-23): a vote this screen has
            // in flight ends through its settlement (applied above). Settling it again from
            // the phase undid a waiting vote just sent: the screen showed the first vote and
            // the row looked free while the second was on its way. The phase still settles a
            // vote this screen does not hold (it was rebuilt while Reddit answered).
            PostVotePhase.SUCCEEDED ->
                if (postFullname !in authenticatedPostVotesInFlight) settleSucceeded(postFullname, direction)

            PostVotePhase.FAILED,
            PostVotePhase.IDLE,
            -> Unit
        }
    }

    // VOTE02_SETTLEMENTS_SURVIVE_CONFLATION_V1 (#60): the flow is read through
    // collectAsState, which keeps only the newest state, so the end of an
    // earlier vote arrives as a settlement. Applied before the current phase
    // (a retry of the same target then marks it in flight again), once each,
    // and only to a target of this account that is still in flight.
    private fun applySettlements(settlements: List<PostVoteSettlement>) {
        for (settlement in settlements) {
            if (settlement.sequence <= lastAppliedSettlementSequence) continue
            lastAppliedSettlementSequence = settlement.sequence
            val target = settlement.postFullname
            if (settlement.accountStableId != activeAccountId) continue
            val inFlight = authenticatedPostVotesInFlight[target] ?: continue
            if (inFlight.direction != settlement.direction) continue
            if (settlement.succeeded) {
                settleSucceeded(target, settlement.direction)
            } else {
                rollBackAuthenticatedPostVote(target)
            }
        }
    }

    // VOTESSOT01_SETTLED_ACTIONS_REACH_THE_STORE_V1 (#244): a post vote Reddit
    // confirmed goes to the stored post too (comment votes reach the stored
    // thread through the vote coordinator). The override stays until the
    // copies show the vote (releaseSettledOverrides).
    private fun storeSettledVote(target: String, direction: Int) {
        if (!target.startsWith("t3_")) return
        (repository as? io.github.brealorg.subshell.data.SettledPostActions)
            ?.storeSettledVote(activeAccountId, target, direction)
    }

    private fun queueVote(target: String, wanted: Int) {
        authenticatedPostVotesQueued[target] = wanted
        authenticatedPostVoteOverrides[target] = wanted
    }

    private fun settleSucceeded(target: String, direction: Int) {
        storeSettledVote(target, direction)
        val queued = authenticatedPostVotesQueued.remove(target)
        if (queued == null || queued == direction) {
            authenticatedPostVoteOverrides[target] = direction
            authenticatedPostVoteRollback.remove(target)
            authenticatedPostVotesInFlight.remove(target)
            return
        }
        // Reddit took the first vote; the reader's later wish goes now, from there.
        val thread = authenticatedPostVotesInFlight[target]?.threadPostFullname
        authenticatedPostVoteRollback[target] = direction
        authenticatedPostVoteOverrides[target] = queued
        authenticatedPostVotesInFlight[target] = VoteInFlight(queued, thread)
        requestAuthenticatedPostVote(
            PostVoteRequest(
                accountStableId = activeAccountId,
                postFullname = target,
                direction = queued,
                threadPostFullname = thread,
            ),
        )
    }

    private fun rollBackAuthenticatedPostVote(postFullname: String) {
        authenticatedPostVotesQueued.remove(postFullname)
        if (authenticatedPostVoteRollback.containsKey(postFullname)) {
            val previous = authenticatedPostVoteRollback.remove(postFullname)
            if (previous == null) {
                authenticatedPostVoteOverrides.remove(postFullname)
            } else {
                authenticatedPostVoteOverrides[postFullname] = previous
            }
        }
        authenticatedPostVotesInFlight.remove(postFullname)
    }

    // RECREATE01_SETTLED_VOTES_SURVIVE_RECREATION_V1 (#241): a settled vote whose
    // copies have not shown it yet lives only here (a post that is not stored,
    // a thread not open), so the settled ones ride in the process snapshot. A vote still in
    // flight is left out: the coordinator hands it back after the rebuild, and
    // without its rollback a later failure would keep a vote Reddit never took.
    internal fun settledVoteOverridesForSnapshot(): Map<String, Int> =
        authenticatedPostVoteOverrides.filterKeys { target -> target !in authenticatedPostVotesInFlight }

    internal fun restoreSettledVoteOverrides(overrides: Map<String, Int>) {
        if (!activeAccountIsAuthenticated) return
        overrides.forEach { (target, direction) ->
            if (direction in -1..1) authenticatedPostVoteOverrides[target] = direction
        }
    }

    /**
     * OPENPOSTSSOT01_SETTLED_OVERRIDES_GIVE_WAY_TO_THE_STORE_V1 (#244): a vote
     * Reddit took stands in for the copies only until they show it themselves
     * (the store wrote it and the feeds, the open post or the thread read it
     * again). [copiesOf] gives the vote of every copy of a target held now; a
     * settled override is dropped when there is one and all agree, so the
     * screen does not change, and the copies follow Reddit from then on. In
     * flight, or with no copy (not stored, nothing open), it stays.
     */
    fun releaseSettledOverrides(copiesOf: (target: String) -> List<Int>?) {
        if (!activeAccountIsAuthenticated) return
        authenticatedPostVoteOverrides.toMap().forEach { (target, direction) ->
            if (target in authenticatedPostVotesInFlight) return@forEach
            val copies = copiesOf(target) ?: return@forEach
            if (copies.isNotEmpty() && copies.all { vote -> vote == direction }) {
                authenticatedPostVoteOverrides.remove(target)
            }
        }
    }

    internal val settledOverrideTargets: Set<String>
        get() = authenticatedPostVoteOverrides.keys - authenticatedPostVotesInFlight.keys

    fun clearAuthenticatedPostVoteState() {
        authenticatedPostVotesQueued.clear()
        authenticatedPostVoteOverrides.clear()
        authenticatedPostVoteRollback.clear()
        authenticatedPostVotesInFlight.clear()
    }

    // VOTEAUDIT01_LOCAL_COMMENT_VOTES_BELONG_TO_THEIR_ACCOUNT_V1 (review 2026-11-23): a local
    // account's comment votes are kept in memory only; they went along to the next account.
    fun clearForAccountSwitch() {
        clearAuthenticatedPostVoteState()
        commentVotes.clear()
    }
}

private data class VoteInFlight(val direction: Int, val threadPostFullname: String?)

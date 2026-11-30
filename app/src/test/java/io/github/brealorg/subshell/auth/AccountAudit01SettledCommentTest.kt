package io.github.brealorg.subshell.auth

import io.github.brealorg.subshell.data.RedditCommentSort
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditCommentLoader
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditCommentResult
import io.github.brealorg.subshell.model.Comment
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * ACCOUNTAUDIT01_A_SETTLED_COMMENT_ACTION_REACHES_ITS_ACCOUNTS_STORED_THREAD_V1 (code review of
 * account switching, 2026-11-23): alice upvoted a comment and switched to bob before Reddit
 * answered; Reddit took the vote, so alice's stored thread must show it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AccountAudit01SettledCommentTest {
    private val storeContent = listOf(comment("t1_reply", score = 5, vote = 0))
    private val storedEdits = mutableListOf<Triple<String, String, List<Comment>?>>()

    private val loader = object : AuthenticatedRedditCommentLoader {
        override fun observeStoredThread(accountStableId: String, postId: String, sort: RedditCommentSort): Flow<List<Comment>> =
            emptyFlow()
        override suspend fun updateStoredThread(
            accountStableId: String,
            postId: String,
            transform: (List<Comment>) -> List<Comment>?,
        ) {
            storedEdits += Triple(accountStableId, postId, transform(storeContent))
        }
        override suspend fun cached(accountStableId: String, postId: String, sort: RedditCommentSort) =
            AuthenticatedRedditCommentResult.Loaded(comments = emptyList(), fromCache = true)
        override suspend fun synchronize(accountStableId: String, postId: String, sort: RedditCommentSort) =
            AuthenticatedRedditCommentResult.Loaded(comments = storeContent, fromCache = false)
        override suspend fun synchronizeFocused(
            accountStableId: String,
            postId: String,
            sort: RedditCommentSort,
            focusedCommentId: String,
            context: Int,
        ) = error("unused")
        override suspend fun loadMore(accountStableId: String, postId: String, sort: RedditCommentSort, moreNodeId: String) =
            error("unused")
        override suspend fun cacheSubmittedComment(
            accountStableId: String,
            postId: String,
            sort: RedditCommentSort,
            parentFullname: String,
            comment: Comment,
        ) = error("unused")
    }

    @Test
    fun aVoteSettledAfterTheSwitchReachesTheVotersStoredThread() {
        val coordinator = CommentThreadCoordinator(commentLoader = loader, scope = CoroutineScope(Dispatchers.Unconfined))
        // bob has the same thread open now.
        coordinator.loadRedditComments("bob", "t3_post", RedditCommentSort.BEST)

        coordinator.applySettledCommentAction("alice", "t1_reply", threadPostId = "t3_post") { comment ->
            comment.copy(score = comment.score + (1 - comment.vote), vote = 1)
        }

        val (account, post, written) = storedEdits.single()
        assertEquals("alice", account)
        assertEquals("t3_post", post)
        assertEquals(1, written!!.single().vote)
    }

    private fun comment(id: String, score: Int, vote: Int) = Comment(
        id = id, author = "a", age = "1h", body = id, score = score, vote = vote, depth = 0, accent = 0L,
    )
}

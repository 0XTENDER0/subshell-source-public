package io.github.brealorg.subshell.auth

import io.github.brealorg.subshell.data.RedditCommentSort
import io.github.brealorg.subshell.data.account.CommentWriteRequest
import io.github.brealorg.subshell.data.account.MessageReplyChannel
import io.github.brealorg.subshell.data.account.MessageReplyFailureKind
import io.github.brealorg.subshell.data.account.MessageReplyMediaAttachment
import io.github.brealorg.subshell.data.account.MessageReplyPhase
import io.github.brealorg.subshell.data.account.MessageReplyRequest
import io.github.brealorg.subshell.data.auth.reddit.AuthenticatedCommentSubmitFailureKind
import io.github.brealorg.subshell.data.auth.reddit.AuthenticatedCommentSubmitResult
import io.github.brealorg.subshell.data.auth.reddit.AuthenticatedRedditMessageReplyResult
import io.github.brealorg.subshell.model.MessageBubble
import io.github.brealorg.subshell.ui.screens.messageReplyAppearsInConversation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** WRITEAUDIT01 (code review of writes to Reddit, 2026-11-23): the write coordinators. */
class WriteAudit01CoordinatorTest {
    // WRITEAUDIT01_AN_UNKNOWN_MEDIA_REPLY_IS_READ_BACK_V1
    @Test
    fun aMessageReplyWithAnImageWhoseAnswerWasLostIsReadBack() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val loads = mutableListOf<Pair<String, Boolean>>()
        val coordinator = MessageReplyCoordinator(
            messageReplyWriter = { AuthenticatedRedditMessageReplyResult.Failed(MessageReplyFailureKind.OUTCOME_UNKNOWN) },
            loadRedditInbox = { account, force -> loads += account to force },
            scope = scope,
        )
        coordinator.sendRedditMessageReply(
            MessageReplyRequest(
                accountStableId = "acct",
                inboxItemId = "t4_item",
                parentFullname = "t4_item",
                channel = MessageReplyChannel.PRIVATE_MESSAGE_THREAD,
                text = "see the picture",
                media = MessageReplyMediaAttachment(uri = "content://x/1", mimeType = "image/png"),
            ),
        )
        val state = coordinator.messageReplyUiState.value
        assertEquals(MessageReplyPhase.OUTCOME_UNKNOWN, state.phase)
        assertTrue("the inbox is read again", "acct" to true in loads)

        // Reddit lists the reply: the conversation recognises it, so the warning can go.
        val listed = MessageBubble(
            id = "t4_reply",
            sender = "you",
            age = "now",
            body = "see the picture\n\n![img](abc)",
            outgoing = true,
            createdEpochSeconds = System.currentTimeMillis() / 1_000L,
        )
        assertTrue(messageReplyAppearsInConversation(listOf(listed), state))
        scope.cancel()
    }

    // WRITEAUDIT01_AN_INTERRUPTED_COMMENT_IS_NEVER_SENT_AGAIN_BLIND_V1
    @Test
    fun aCommentWhoseSendWasInterruptedIsCheckedNotSentAgain() = runBlocking {
        var dispatches = 0
        val coordinator = CommentWriteCoordinator(
            capability = null,
            submitter = { _ ->
                dispatches += 1
                if (dispatches == 1) awaitCancellation()
                AuthenticatedCommentSubmitResult.Failed(kind = AuthenticatedCommentSubmitFailureKind.API)
            },
            commentLoader = null,
            accountDirectory = object : io.github.brealorg.subshell.data.account.AccountSessionDirectory {
                private val alice = io.github.brealorg.subshell.data.account.AccountSessionSummary(
                    stableId = "reddit:alice",
                    username = "alice",
                    source = io.github.brealorg.subshell.data.account.AccountSessionSource.AUTHENTICATED,
                    state = io.github.brealorg.subshell.data.account.AccountSessionState.CONNECTED,
                    providerLabel = "Reddit",
                )
                override fun snapshot() = io.github.brealorg.subshell.data.account.AccountSessionDirectorySnapshot(listOf(alice), alice.stableId)
                override fun selectAccount(stableId: String) = snapshot()
            },
            clientMode = null,
        )
        val request = CommentWriteRequest(
            accountStableId = "reddit:alice",
            postId = "abc",
            targetStableKey = "post:abc",
            parentFullname = "t3_abc",
            text = "hello",
            sort = RedditCommentSort.BEST,
        )
        // The screen goes away while the comment is on its way.
        val first = launch(start = CoroutineStart.UNDISPATCHED) { coordinator.submit(request) }
        first.cancel()
        first.join()

        coordinator.submit(request)

        assertEquals("the comment may be on Reddit: it is read back, not sent again", 1, dispatches)
    }

    // WRITEAUDIT01_A_SAVED_EDIT_SHOWS_WHAT_REDDIT_STORED_V1
    @Test
    fun aSavedCommentEditShowsWhatRedditStored() = runBlocking {
        val shown = mutableListOf<String>()
        val alice = io.github.brealorg.subshell.data.account.AccountSessionSummary(
            stableId = "reddit:alice",
            username = "alice",
            source = io.github.brealorg.subshell.data.account.AccountSessionSource.AUTHENTICATED,
            state = io.github.brealorg.subshell.data.account.AccountSessionState.CONNECTED,
            providerLabel = "Reddit",
        )
        val coordinator = CommentEditCoordinator(
            capability = null,
            editor = io.github.brealorg.subshell.data.auth.reddit.AuthenticatedCommentEditor { request ->
                io.github.brealorg.subshell.data.auth.reddit.AuthenticatedCommentEditResult.Edited(
                    accountStableId = request.accountStableId,
                    commentFullname = request.commentFullname,
                    text = "typed text, as Reddit stored it",
                    metadata = io.github.brealorg.subshell.data.network.NetworkResponseMetadata(
                        statusCode = 200,
                        receivedAtEpochMs = 0L,
                        rateLimit = io.github.brealorg.subshell.data.network.NetworkRateLimit(remaining = null, used = null, resetAfterMs = null),
                        retryAfterMs = null,
                    ),
                )
            },
            accountDirectory = object : io.github.brealorg.subshell.data.account.AccountSessionDirectory {
                override fun snapshot() = io.github.brealorg.subshell.data.account.AccountSessionDirectorySnapshot(listOf(alice), alice.stableId)
                override fun selectAccount(stableId: String) = snapshot()
            },
            clientMode = null,
            onCommentEdited = { request -> shown += request.text },
        )
        coordinator.edit(
            io.github.brealorg.subshell.data.account.CommentEditRequest(
                accountStableId = alice.stableId,
                postId = "abc",
                commentFullname = "t1_c1",
                commentAuthor = "alice",
                text = "typed text",
                sort = RedditCommentSort.BEST,
            ),
        )
        assertEquals(listOf("typed text, as Reddit stored it"), shown)
    }

    private fun aliceDirectory() = object : io.github.brealorg.subshell.data.account.AccountSessionDirectory {
        private val alice = io.github.brealorg.subshell.data.account.AccountSessionSummary(
            stableId = "reddit:alice",
            username = "alice",
            source = io.github.brealorg.subshell.data.account.AccountSessionSource.AUTHENTICATED,
            state = io.github.brealorg.subshell.data.account.AccountSessionState.CONNECTED,
            providerLabel = "Reddit",
        )
        override fun snapshot() = io.github.brealorg.subshell.data.account.AccountSessionDirectorySnapshot(listOf(alice), alice.stableId)
        override fun selectAccount(stableId: String) = snapshot()
    }

    // WRITEAUDIT01_AN_UNCONFIRMED_COMMENT_SURVIVES_THE_PROCESS_V1
    @Test
    fun anUnconfirmedCommentIsStillGuardedAfterTheProcessDied() = runBlocking {
        val prefs = io.github.brealorg.subshell.data.drafts.Crosspost01A1AMemoryPreferences()
        var dispatches = 0
        fun coordinator() = CommentWriteCoordinator(
            capability = null,
            submitter = { _ ->
                dispatches += 1
                AuthenticatedCommentSubmitResult.Failed(kind = AuthenticatedCommentSubmitFailureKind.OUTCOME_UNKNOWN)
            },
            commentLoader = null,
            accountDirectory = aliceDirectory(),
            clientMode = null,
            unknownOutcomeStore = io.github.brealorg.subshell.data.drafts.CommentSubmitUnknownOutcomeStore(prefs.preferences),
        )
        val request = CommentWriteRequest(
            accountStableId = "reddit:alice",
            postId = "abc",
            targetStableKey = "post:abc",
            parentFullname = "t3_abc",
            text = "hello",
            sort = RedditCommentSort.BEST,
        )
        coordinator().submit(request)
        assertEquals(1, dispatches)

        // A new process: a new coordinator over the same stored guard.
        coordinator().submit(request)

        assertEquals("read back, not sent again", 1, dispatches)
    }

    // WRITEAUDIT01_A_NEW_POST_SHOWS_REDDITS_OWN_MARKS_V1
    @Test
    fun aNewPostShowsTheMarksRedditSet() = runBlocking {
        val writer = io.github.brealorg.subshell.data.account.AccountSessionSummary(
            stableId = "reddit:writer",
            username = "writer",
            source = io.github.brealorg.subshell.data.account.AccountSessionSource.AUTHENTICATED,
            state = io.github.brealorg.subshell.data.account.AccountSessionState.CONNECTED,
            providerLabel = "Reddit",
        )
        val coordinator = TextPostWriteCoordinator(
            null,
            object : io.github.brealorg.subshell.data.auth.reddit.AuthenticatedTextPostSubmitter {
                override suspend fun submit(request: io.github.brealorg.subshell.data.auth.reddit.AuthenticatedTextPostSubmitRequest) =
                    io.github.brealorg.subshell.data.auth.reddit.AuthenticatedTextPostSubmitResult.Submitted(
                        accountStableId = request.accountStableId,
                        post = io.github.brealorg.subshell.data.network.reddit.RedditSubmittedTextPost(
                            fullname = "t3_new1", id = "new1", community = request.community,
                            title = request.title, text = request.text, permalink = "/r/${request.community}/comments/new1/",
                            redditMarks = io.github.brealorg.subshell.data.network.reddit.RedditSubmittedPostMarks(
                                nsfw = true, spoiler = true, flairText = "Auto flair", linkUrl = null,
                            ),
                        ),
                        metadata = io.github.brealorg.subshell.data.network.NetworkResponseMetadata(
                            statusCode = 200, receivedAtEpochMs = 0L,
                            rateLimit = io.github.brealorg.subshell.data.network.NetworkRateLimit(remaining = null, used = null, resetAfterMs = null),
                            retryAfterMs = null,
                        ),
                    )
                override suspend fun reconcile(
                    request: io.github.brealorg.subshell.data.auth.reddit.AuthenticatedTextPostSubmitRequest,
                    username: String,
                    dispatchedAtEpochMs: Long,
                ) = error("unused")
            },
            object : io.github.brealorg.subshell.data.account.AccountSessionDirectory {
                override fun snapshot() = io.github.brealorg.subshell.data.account.AccountSessionDirectorySnapshot(listOf(writer), writer.stableId)
                override fun selectAccount(stableId: String) = snapshot()
            },
            io.github.brealorg.subshell.data.auth.OAuthClientMode.REDREADER_COMPATIBILITY,
            io.github.brealorg.subshell.data.drafts.TextPostSubmitAttemptStore(io.github.brealorg.subshell.data.drafts.Crosspost01A1AMemoryPreferences().preferences),
        )
        coordinator.submit(
            io.github.brealorg.subshell.data.account.TextPostWriteRequest(
                accountStableId = writer.stableId,
                community = "nsfwplace",
                title = "Title",
                text = "Body",
                flairText = "My flair",
            ),
        )
        val shown = requireNotNull(coordinator.uiState.value.submittedPost)
        assertTrue(shown.nsfw)
        assertTrue(shown.spoiler)
        assertEquals("Auto flair", shown.flairText)
    }
}

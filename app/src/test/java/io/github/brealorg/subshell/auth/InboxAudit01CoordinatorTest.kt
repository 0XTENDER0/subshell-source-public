package io.github.brealorg.subshell.auth

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import io.github.brealorg.subshell.data.auth.AuthInboxReadMutationResult
import io.github.brealorg.subshell.data.auth.AuthInboxReadMutationWriter
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditInboxFailureKind
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditInboxLoader
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditInboxResult
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditInboxSnapshot
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditInboxTargetResult
import io.github.brealorg.subshell.harness.ensureWorkManagerInitialized
import io.github.brealorg.subshell.model.ActivityKind
import io.github.brealorg.subshell.model.InboxItem
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * INBOXAUDIT01 (code review of inbox, Modmail and Direct Chat, 2026-11-24): what the inbox is asked
 * to do while it is busy is done afterwards, and what the reader opened stays seen.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class InboxAudit01CoordinatorTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val account = "reddit:alice"

    @Before
    fun setUp() {
        ensureWorkManagerInitialized(ApplicationProvider.getApplicationContext<Application>())
    }

    @After
    fun tearDown() {
        scope.cancel()
    }

    private val unread = InboxItem(
        id = "t1_reply",
        kind = ActivityKind.REPLY,
        title = "Reply",
        sender = "bob",
        age = "now",
        preview = "hi",
        unread = true,
    )

    private fun loaded(cursor: String? = null, fromCache: Boolean = false) = AuthenticatedRedditInboxResult.Loaded(
        AuthenticatedRedditInboxSnapshot(items = listOf(unread), nextCursor = cursor, locallySeenIds = emptySet()),
        fromCache = fromCache,
    )

    private val failed = AuthenticatedRedditInboxResult.Failed(AuthenticatedRedditInboxFailureKind.TRANSPORT, retryable = true)

    /** Each call takes the next answer; an answer left open holds the call. */
    private class Loader : AuthenticatedRedditInboxLoader {
        val cachedAnswers = ArrayDeque<CompletableDeferred<AuthenticatedRedditInboxResult>>()
        val syncAnswers = ArrayDeque<CompletableDeferred<AuthenticatedRedditInboxResult>>()
        var syncs = 0
        var appends = 0

        override suspend fun cached(accountStableId: String): AuthenticatedRedditInboxResult =
            cachedAnswers.removeFirstOrNull()?.await() ?: AuthenticatedRedditInboxResult.NotCached

        override suspend fun synchronize(accountStableId: String): AuthenticatedRedditInboxResult {
            syncs += 1
            return syncAnswers.removeFirstOrNull()?.await()
                ?: AuthenticatedRedditInboxResult.Failed(AuthenticatedRedditInboxFailureKind.TRANSPORT, retryable = true)
        }

        override suspend fun append(accountStableId: String, after: String): AuthenticatedRedditInboxResult {
            appends += 1
            return AuthenticatedRedditInboxResult.Failed(AuthenticatedRedditInboxFailureKind.TRANSPORT, retryable = true)
        }

        override suspend fun resolveTargetPost(accountStableId: String, postId: String) =
            AuthenticatedRedditInboxTargetResult.NotFound
    }

    private class Writer : AuthInboxReadMutationWriter {
        val answer = CompletableDeferred<AuthInboxReadMutationResult>()
        override suspend fun markRead(accountStableId: String, item: InboxItem): AuthInboxReadMutationResult = answer.await()
    }

    private fun coordinator(loader: Loader, writer: Writer = Writer()) = InboxCoordinator(
        application = ApplicationProvider.getApplicationContext<Application>(),
        redditInboxLoader = loader,
        inboxReadMutationWriter = writer,
        inboxReadCapability = null,
        inboxReadClientMode = null,
        accountSessionDirectory = null,
        scope = scope,
    )

    private fun <T> answered(value: T) = CompletableDeferred(value)

    // INBOXAUDIT01_A_FORCED_RELOAD_DURING_A_LOAD_RUNS_AFTER_IT_V1: a reply sent (or a chat started)
    // while the inbox loads asks for a forced reload; the running load's request may already be on
    // the wire and not hold the reply.
    @Test
    fun aForcedReloadAskedForDuringALoadRunsAfterIt() {
        val loader = Loader()
        val first = CompletableDeferred<AuthenticatedRedditInboxResult>()
        loader.syncAnswers += first
        loader.syncAnswers += answered(loaded())
        val inbox = coordinator(loader)

        inbox.loadRedditInbox(account, forceRefresh = false)
        assertTrue(inbox.redditInboxUiState.value.loading)
        inbox.loadRedditInbox(account, forceRefresh = true)
        first.complete(loaded())

        assertEquals(2, loader.syncs)
    }

    // INBOXAUDIT01_PAGING_ASKED_FOR_DURING_A_READ_MARK_RUNS_AFTER_IT_V1
    @Test
    fun aNextPageAskedForDuringAReadMarkIsLoadedAfterIt() {
        val loader = Loader()
        loader.syncAnswers += answered(loaded(cursor = "t1_next"))
        val writer = Writer()
        val inbox = coordinator(loader, writer)
        inbox.loadRedditInbox(account, forceRefresh = false)

        inbox.markRedditInboxRead(account, unread.id)
        assertTrue(inbox.redditInboxUiState.value.readMutationInProgress)
        inbox.appendRedditInbox(account)
        writer.answer.complete(AuthInboxReadMutationResult.Failed(AuthenticatedRedditInboxFailureKind.TRANSPORT, retryable = true))

        assertEquals(1, loader.appends)
    }

    @Test
    fun aRefreshAskedForDuringAReadMarkOverAStoredInboxRunsAfterIt() {
        val loader = Loader()
        loader.cachedAnswers += answered(loaded(fromCache = true))
        loader.syncAnswers += answered(failed)
        val writer = Writer()
        val inbox = coordinator(loader, writer)
        inbox.loadRedditInbox(account, forceRefresh = false)
        assertTrue(inbox.redditInboxUiState.value.fromCache)
        assertEquals(1, loader.syncs)

        inbox.markRedditInboxRead(account, unread.id)
        inbox.loadRedditInbox(account, forceRefresh = false)
        writer.answer.complete(AuthInboxReadMutationResult.Failed(AuthenticatedRedditInboxFailureKind.TRANSPORT, retryable = true))

        assertEquals(2, loader.syncs)
    }

    // INBOXAUDIT01_AN_ITEM_OPENED_DURING_THE_STORED_STEP_STAYS_SEEN_V1
    @Test
    fun anItemOpenedWhileTheStoredInboxIsReadStaysSeen() {
        val loader = Loader()
        loader.cachedAnswers += answered(loaded(fromCache = true))
        loader.syncAnswers += answered(failed)
        val inbox = coordinator(loader)
        inbox.loadRedditInbox(account, forceRefresh = false)

        val stored = CompletableDeferred<AuthenticatedRedditInboxResult>()
        loader.cachedAnswers += stored
        loader.syncAnswers += CompletableDeferred() // the network step stays open
        inbox.loadRedditInbox(account, forceRefresh = false)
        assertTrue(inbox.redditInboxUiState.value.loading)
        inbox.markRedditInboxRead(account, unread.id)
        stored.complete(loaded(fromCache = true))

        assertTrue(unread.id in inbox.redditInboxUiState.value.locallySeenIds)
    }
}

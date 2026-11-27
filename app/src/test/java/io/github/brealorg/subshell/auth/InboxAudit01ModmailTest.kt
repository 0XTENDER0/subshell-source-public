package io.github.brealorg.subshell.auth

import io.github.brealorg.subshell.data.account.RedditModmailConversation
import io.github.brealorg.subshell.data.account.RedditModmailListMode
import io.github.brealorg.subshell.data.account.RedditModmailThread
import io.github.brealorg.subshell.data.account.RedditModmailUnreadCounts
import io.github.brealorg.subshell.data.auth.AuthCommentWriteCapability
import io.github.brealorg.subshell.data.auth.AuthCommentWriteCapabilityFailureKind
import io.github.brealorg.subshell.data.auth.AuthCommentWriteCapabilityResult
import io.github.brealorg.subshell.data.auth.AuthSessionResult
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditModmailLoader
import io.github.brealorg.subshell.data.auth.OAuthClientMode
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditModmailResult
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditModmailThreadResult
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditModmailUnreadCountsResult
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditModmailUnreadResult
import io.github.brealorg.subshell.data.auth.reddit.AuthenticatedRedditModmailReadStateRequest
import io.github.brealorg.subshell.data.auth.reddit.AuthenticatedRedditModmailReadStateResult
import io.github.brealorg.subshell.data.auth.reddit.AuthenticatedRedditModmailSendRequest
import io.github.brealorg.subshell.data.auth.reddit.AuthenticatedRedditModmailSendResult
import io.github.brealorg.subshell.data.auth.reddit.AuthenticatedRedditModmailWriter
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * INBOXAUDIT01 (code review of inbox, Modmail and Direct Chat, 2026-11-24): a Modmail authorization
 * answers only the account it was started for, and a list refresh fills only the tab it was for.
 */
class InboxAudit01ModmailTest {
    private fun conversation(id: String, unread: Boolean = false) = RedditModmailConversation(
        id = id,
        communityName = "test",
        subject = "Subject $id",
        participantName = null,
        preview = "preview",
        lastUpdatedEpochSeconds = 1L,
        unread = unread,
        isInternal = false,
        messageCount = 1,
    )

    private var active = "reddit:alice"

    private class Loader(
        val lists: Map<RedditModmailListMode, List<RedditModmailConversation>>,
    ) : AuthenticatedRedditModmailLoader {
        /** A gate for the next ACTIVE list read, when set. */
        var activeGate: CompletableDeferred<Unit>? = null

        override suspend fun load(accountStableId: String, after: String?) = loadByMode(accountStableId, after)

        override suspend fun loadByMode(
            accountStableId: String,
            after: String?,
            listMode: RedditModmailListMode,
        ): AuthenticatedRedditModmailResult {
            if (listMode == RedditModmailListMode.ACTIVE) {
                activeGate?.also { activeGate = null }?.await()
            }
            return AuthenticatedRedditModmailResult.Loaded(
                setOf("test"),
                lists[listMode].orEmpty(),
                nextCursor = "${listMode.name.lowercase()}cursor",
            )
        }

        override suspend fun loadUnread(accountStableId: String) =
            AuthenticatedRedditModmailUnreadResult.Loaded(emptyList())
        override suspend fun loadUnreadCounts(accountStableId: String) =
            AuthenticatedRedditModmailUnreadCountsResult.Loaded(RedditModmailUnreadCounts())
        override suspend fun loadThread(accountStableId: String, conversationId: String) =
            AuthenticatedRedditModmailThreadResult.Loaded(
                RedditModmailThread(
                    lists.values.flatten().first { it.id == conversationId },
                    messages = emptyList(),
                ),
            )
    }

    private val writer = object : AuthenticatedRedditModmailWriter {
        override suspend fun send(request: AuthenticatedRedditModmailSendRequest) =
            AuthenticatedRedditModmailSendResult.Sent
        override suspend fun setReadState(request: AuthenticatedRedditModmailReadStateRequest) =
            AuthenticatedRedditModmailReadStateResult.Applied
    }

    private class Capability(private val answer: AuthCommentWriteCapabilityResult) : AuthCommentWriteCapability {
        var storedCallback = false
        override suspend fun beginAuthorization(accountStableId: String): String = "https://example.test/authorize"
        override fun hasPendingAuthorization(): Boolean = false
        override fun hasStoredCallback(): Boolean = storedCallback
        override fun cancelPendingAuthorization() = Unit
        override suspend fun completePendingAuthorization(): AuthCommentWriteCapabilityResult = answer
        override suspend fun ensureAuthorized(accountStableId: String): AuthSessionResult =
            AuthSessionResult.ReauthenticationRequired
    }

    private val lists = mapOf(
        RedditModmailListMode.ACTIVE to listOf(conversation("active1", unread = true)),
        RedditModmailListMode.ARCHIVED to listOf(conversation("archived1")),
    )

    private fun coordinator(loader: Loader, capability: Capability? = null) = ModmailCoordinator(
        capability = capability,
        loader = loader,
        writer = writer,
        clientMode = OAuthClientMode.REDREADER_COMPATIBILITY,
        activeAccountStableId = { active },
    )

    /** alice asks for Modmail permission; the reader switches to bob, whose Modmail loads. */
    private suspend fun aliceAskedThenBobShows(capability: Capability): ModmailCoordinator {
        val modmail = coordinator(Loader(lists), capability)
        modmail.beginAuthorization("reddit:alice")
        active = "reddit:bob"
        modmail.load("reddit:bob")
        assertEquals("reddit:bob", modmail.uiState.value.accountStableId)
        return modmail
    }

    private val failed = AuthCommentWriteCapabilityResult.Failed(AuthCommentWriteCapabilityFailureKind.CALLBACK)

    // INBOXAUDIT01_A_MODMAIL_AUTHORIZATION_ANSWERS_ONLY_ITS_ACCOUNT_V1
    @Test
    fun aliceCancelledAuthorizationLeavesBobsModmailAlone() = runBlocking {
        val modmail = aliceAskedThenBobShows(Capability(failed))
        val bob = modmail.uiState.value
        modmail.cancelPendingAuthorization()
        assertEquals(bob, modmail.uiState.value)
    }

    @Test
    fun aliceBrowserThatFailedToOpenLeavesBobsModmailAlone() = runBlocking {
        val modmail = aliceAskedThenBobShows(Capability(failed))
        val bob = modmail.uiState.value
        modmail.browserLaunchFailed()
        assertEquals(bob, modmail.uiState.value)
    }

    @Test
    fun aliceFailedAuthorizationLeavesBobsModmailAlone() = runBlocking {
        val capability = Capability(failed)
        val modmail = aliceAskedThenBobShows(capability)
        val bob = modmail.uiState.value
        capability.storedCallback = true
        modmail.resumeStoredAuthorizationIfPresent()
        assertEquals(bob, modmail.uiState.value)
    }

    // INBOXAUDIT01_A_LIST_REFRESH_FILLS_ONLY_ITS_OWN_TAB_V1
    @Test
    fun aRefreshForTheOldTabDoesNotFillTheTabChosenMeanwhile() = runBlocking {
        val loader = Loader(lists)
        val modmail = coordinator(loader)
        modmail.load(active)
        val gate = CompletableDeferred<Unit>()
        loader.activeGate = gate
        // Opening an unread conversation marks it read and then refreshes the ACTIVE list.
        launch(Dispatchers.Unconfined, start = CoroutineStart.UNDISPATCHED) {
            modmail.openConversation(active, "active1")
        }
        modmail.closeConversation()
        modmail.selectListMode(active, RedditModmailListMode.ARCHIVED)
        gate.complete(Unit)

        val shown = modmail.uiState.value
        assertEquals(RedditModmailListMode.ARCHIVED, shown.listMode)
        assertEquals(listOf("archived1"), shown.conversations.map { it.id })
        assertEquals("archivedcursor", shown.nextCursor)
    }
}

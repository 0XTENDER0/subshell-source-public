package io.github.brealorg.subshell.auth

import io.github.brealorg.subshell.data.account.CustomFeedCreateFailureKind
import io.github.brealorg.subshell.data.account.CustomFeedCreatePhase
import io.github.brealorg.subshell.data.account.CustomFeedCreateRequest
import io.github.brealorg.subshell.data.account.CustomFeedDeleteRequest
import io.github.brealorg.subshell.data.account.CustomFeedManageFailureKind
import io.github.brealorg.subshell.data.account.CustomFeedManagePhase
import io.github.brealorg.subshell.data.account.CustomFeedSummary
import io.github.brealorg.subshell.data.account.CustomFeedUpdateRequest
import io.github.brealorg.subshell.data.account.CustomFeedVisibility
import io.github.brealorg.subshell.data.auth.AuthCustomFeedWriteCapability
import io.github.brealorg.subshell.data.auth.AuthCustomFeedWriteCapabilityResult
import io.github.brealorg.subshell.data.auth.AuthSessionResult
import io.github.brealorg.subshell.data.auth.CustomFeedCreateResult
import io.github.brealorg.subshell.data.auth.CustomFeedCreator
import io.github.brealorg.subshell.data.auth.CustomFeedManageResult
import io.github.brealorg.subshell.data.auth.CustomFeedPostReadResult
import io.github.brealorg.subshell.data.auth.CustomFeedReadResult
import io.github.brealorg.subshell.data.auth.CustomFeedReader
import io.github.brealorg.subshell.data.auth.AuthAccountIdentity
import io.github.brealorg.subshell.data.auth.OAuthClientMode
import io.github.brealorg.subshell.data.auth.OAuthProvider
import io.github.brealorg.subshell.data.auth.OAuthTokenSet
import io.github.brealorg.subshell.data.auth.StoredOAuthSession
import io.github.brealorg.subshell.model.Post
import io.github.brealorg.subshell.model.PostKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * CUSTOMFEEDAUDIT01 (code review of custom feeds, 2026-11-27): writes whose outcome is unknown,
 * authorizations, and the posts kept per feed.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CustomFeedAudit01CoordinatorTest {
    private val account = "reddit:me"
    private val session = StoredOAuthSession(
        provider = OAuthProvider.REDDIT,
        tokens = OAuthTokenSet("access", "refresh", "bearer", "identity read mysubreddits subscribe", Long.MAX_VALUE),
        identity = AuthAccountIdentity(providerAccountId = "t2me", username = "me"),
        clientMode = OAuthClientMode.REDREADER_COMPATIBILITY,
    )

    private class Reader(var feeds: List<CustomFeedSummary> = emptyList()) : CustomFeedReader {
        val postReads = mutableListOf<Pair<String, String?>>()
        val appendGate = CompletableDeferred<Unit>()

        override suspend fun load(accountStableId: String, preferredSession: StoredOAuthSession?) =
            CustomFeedReadResult.Loaded(feeds)

        override suspend fun loadPosts(
            accountStableId: String,
            feedPath: String,
            after: String?,
            preferredSession: StoredOAuthSession?,
        ): CustomFeedPostReadResult {
            postReads += feedPath to after
            if (after != null) appendGate.await()
            val name = feedPath.trim('/').substringAfterLast('/')
            return CustomFeedPostReadResult.Loaded(posts = listOf(post("t3_${name}_${after ?: "first"}")), nextCursor = "next")
        }
    }

    private inner class Creator : CustomFeedCreator {
        var createResult: CustomFeedCreateResult = CustomFeedCreateResult.Created
        var manageResult: CustomFeedManageResult = CustomFeedManageResult.Updated
        var updateGate: CompletableDeferred<Unit>? = null
        val calls = mutableListOf<String>()

        override suspend fun create(request: CustomFeedCreateRequest, authorizedSession: StoredOAuthSession?): CustomFeedCreateResult {
            calls += "create"
            return createResult
        }

        override suspend fun update(request: CustomFeedUpdateRequest, authorizedSession: StoredOAuthSession?): CustomFeedManageResult {
            calls += "update"
            updateGate?.await()
            return manageResult
        }

        override suspend fun delete(request: CustomFeedDeleteRequest, authorizedSession: StoredOAuthSession?): CustomFeedManageResult {
            calls += "delete"
            return CustomFeedManageResult.Deleted
        }
    }

    private inner class Capability : AuthCustomFeedWriteCapability {
        var granted: StoredOAuthSession? = session
        var begin: suspend () -> String = { "https://example.test/authorize" }
        var completion: AuthCustomFeedWriteCapabilityResult =
            AuthCustomFeedWriteCapabilityResult.Upgraded(account, "me", session)
        var completions = 0

        override suspend fun hasScopeGrant(accountStableId: String) = granted != null
        override suspend fun authorizedSession(accountStableId: String) = granted
        override suspend fun ensureAuthorized(accountStableId: String): AuthSessionResult =
            granted?.let { AuthSessionResult.Authenticated(it) } ?: AuthSessionResult.ReauthenticationRequired
        override suspend fun beginAuthorization(accountStableId: String) = begin()
        override fun hasPendingAuthorization() = false
        override fun hasStoredCallback() = false
        override fun cancelPendingAuthorization() = Unit
        override suspend fun completePendingAuthorization(): AuthCustomFeedWriteCapabilityResult {
            completions += 1
            return completion
        }
    }

    private fun TestScope.coordinator(reader: Reader = Reader(), creator: Creator = Creator(), capability: Capability = Capability()) =
        CustomFeedCoordinator(reader, creator, capability, OAuthClientMode.REDREADER_COMPATIBILITY, backgroundScope)

    private fun create(name: String = "Cats") = CustomFeedCreateRequest(account, name, listOf("cats"))

    private fun update() = CustomFeedUpdateRequest(account, "/user/me/m/dogs/", "Dogs", listOf("dogs"), CustomFeedVisibility.PRIVATE)

    // CUSTOMFEEDAUDIT01_AN_UNKNOWN_OUTCOME_SURVIVES_A_NEW_EDITOR_V1
    @Test
    fun openingAnEditorKeepsAWriteWhoseOutcomeIsUnknown() = runTest(StandardTestDispatcher()) {
        val creator = Creator().apply {
            createResult = CustomFeedCreateResult.Failed(CustomFeedCreateFailureKind.OUTCOME_UNKNOWN)
            manageResult = CustomFeedManageResult.Failed(CustomFeedManageFailureKind.OUTCOME_UNKNOWN)
        }
        val coordinator = coordinator(creator = creator)
        coordinator.beginCustomFeedCreation(create())
        runCurrent()
        coordinator.beginCustomFeedUpdate(update())
        runCurrent()

        coordinator.resetCustomFeedCreateState()
        coordinator.resetCustomFeedManageState()

        val state = coordinator.customFeedsUiState.value
        assertEquals(CustomFeedCreateFailureKind.OUTCOME_UNKNOWN, state.createFailureKind)
        assertEquals(CustomFeedManageFailureKind.OUTCOME_UNKNOWN, state.manageFailureKind)
    }

    // CUSTOMFEEDAUDIT01_AN_AUTHORIZATION_FAILURE_GOES_TO_ITS_OWN_OPERATION_V1
    @Test
    fun aCreateAuthorizationThatFailsLeavesTheUnknownSaveAlone() = runTest(StandardTestDispatcher()) {
        val creator = Creator().apply { manageResult = CustomFeedManageResult.Failed(CustomFeedManageFailureKind.OUTCOME_UNKNOWN) }
        val capability = Capability()
        val coordinator = coordinator(creator = creator, capability = capability)
        coordinator.beginCustomFeedUpdate(update())
        runCurrent()
        capability.granted = null

        coordinator.beginCustomFeedCreation(create())
        coordinator.customFeedAuthorizationBrowserLaunchFailed()

        val state = coordinator.customFeedsUiState.value
        assertEquals(CustomFeedManageFailureKind.OUTCOME_UNKNOWN, state.manageFailureKind)
        assertEquals(CustomFeedCreatePhase.FAILED, state.createPhase)
        assertEquals(CustomFeedCreateFailureKind.AUTHORIZATION, state.createFailureKind)
    }

    // CUSTOMFEEDAUDIT01_AN_INTERRUPTED_FEED_KEEPS_ITS_PAGES_V1: feed A is loading its second page
    // when feed B opens; back on A, its two pages come back without reading A again.
    @Test
    fun aFeedLeftWhileAppendingKeepsItsPages() = runTest(StandardTestDispatcher()) {
        val reader = Reader()
        val coordinator = coordinator(reader = reader)
        val a = "/user/me/m/a/"
        val b = "/user/me/m/b/"
        coordinator.loadCustomFeedPosts(account, a, forceRefresh = false)
        settle()
        coordinator.appendCustomFeedPosts(account, a)
        runCurrent()

        coordinator.loadCustomFeedPosts(account, b, forceRefresh = false)
        settle()
        coordinator.loadCustomFeedPosts(account, a, forceRefresh = false)
        settle()

        val state = coordinator.customFeedPostsUiState.value
        assertEquals(a, state.feedPath)
        assertEquals(listOf("t3_a_first"), state.posts.map(Post::id))
        assertEquals(1, reader.postReads.count { it == (a to null) })
    }

    // CUSTOMFEEDAUDIT01_A_CANCELLED_AUTHORIZATION_START_IS_RETHROWN_V1
    @Test
    fun aCancelledAuthorizationStartIsRethrownAndShowsNoFailure() = runTest(StandardTestDispatcher()) {
        val capability = Capability().apply {
            granted = null
            begin = { throw CancellationException("the screen went away") }
        }
        val coordinator = coordinator(capability = capability)

        val thrown = runCatching { coordinator.beginCustomFeedCreation(create()) }.exceptionOrNull()

        assertTrue(thrown.toString(), thrown is CancellationException)
        assertEquals(CustomFeedCreatePhase.IDLE, coordinator.customFeedsUiState.value.createPhase)
        assertNull(coordinator.customFeedsUiState.value.createFailureKind)
    }

    // CUSTOMFEEDAUDIT01_A_CALLBACK_AFTER_A_PROCESS_DEATH_IS_CONSUMED_V1: nothing pending in memory.
    @Test
    fun aCallbackWithNothingPendingIsTakenWithoutAFalseAccountChange() = runTest(StandardTestDispatcher()) {
        val capability = Capability()
        val coordinator = coordinator(capability = capability)

        coordinator.completeCustomFeedAuthorization(capability)

        val state = coordinator.customFeedsUiState.value
        assertEquals(1, capability.completions)
        assertNull(state.createFailureKind)
        assertNull(state.manageFailureKind)
    }

    // CUSTOMFEEDAUDIT01_A_CREATE_IS_CONFIRMED_BY_ITS_PATH_V1: an older feed renamed "Cats" lives at
    // m/old_cats; the lost create of "Cats" targeted m/cats.
    @Test
    fun aRenamedOlderFeedDoesNotConfirmALostCreate() = runTest(StandardTestDispatcher()) {
        val reader = Reader(
            feeds = listOf(CustomFeedSummary("/user/me/m/old_cats/", "Cats", "", "private", listOf("cats"))),
        )
        val creator = Creator().apply { createResult = CustomFeedCreateResult.Failed(CustomFeedCreateFailureKind.OUTCOME_UNKNOWN) }
        val coordinator = coordinator(reader = reader, creator = creator)

        coordinator.beginCustomFeedCreation(create("Cats"))
        settle()

        assertNotEquals(CustomFeedCreatePhase.SUCCEEDED, coordinator.customFeedsUiState.value.createPhase)
    }

    // The other side: the feed at the targeted path confirms it.
    @Test
    fun theFeedAtTheTargetedPathConfirmsALostCreate() = runTest(StandardTestDispatcher()) {
        val reader = Reader(
            feeds = listOf(CustomFeedSummary("/user/me/m/cats/", "Cats", "", "private", listOf("cats"))),
        )
        val creator = Creator().apply { createResult = CustomFeedCreateResult.Failed(CustomFeedCreateFailureKind.OUTCOME_UNKNOWN) }
        val coordinator = coordinator(reader = reader, creator = creator)

        coordinator.beginCustomFeedCreation(create("Cats"))
        settle()

        assertEquals(CustomFeedCreatePhase.SUCCEEDED, coordinator.customFeedsUiState.value.createPhase)
    }

    // CUSTOMFEEDAUDIT01_A_WRITE_ON_ITS_WAY_IS_NEVER_ABANDONED_V1
    @Test
    fun aSecondWriteWaitsForTheOneOnItsWay() = runTest(StandardTestDispatcher()) {
        val gate = CompletableDeferred<Unit>()
        val creator = Creator().apply { updateGate = gate }
        val coordinator = coordinator(creator = creator)
        coordinator.beginCustomFeedUpdate(update())
        runCurrent()
        assertEquals(CustomFeedManagePhase.SAVING, coordinator.customFeedsUiState.value.managePhase)

        coordinator.beginCustomFeedDeletion(CustomFeedDeleteRequest(account, "/user/me/m/dogs/", "Dogs"))
        gate.complete(Unit)
        settle()

        assertEquals(listOf("update"), creator.calls)
        assertEquals(CustomFeedManagePhase.SUCCEEDED, coordinator.customFeedsUiState.value.managePhase)
    }

    private fun TestScope.runCurrent() = testScheduler.runCurrent()

    // advanceUntilIdle() leaves backgroundScope's work alone; the coordinator runs there. One
    // minute of virtual time covers every read-back delay (last at 22.5 s).
    private fun TestScope.settle() {
        testScheduler.advanceTimeBy(60_000L)
        testScheduler.runCurrent()
    }

    private companion object {
        fun post(id: String) = Post(
            id = id,
            community = "r/test",
            author = "me",
            age = "1h",
            title = id,
            score = 1,
            comments = 0,
            kind = PostKind.TEXT,
        )
    }
}

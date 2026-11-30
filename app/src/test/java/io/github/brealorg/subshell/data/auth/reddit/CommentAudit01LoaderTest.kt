package io.github.brealorg.subshell.data.auth.reddit

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.github.brealorg.subshell.data.RedditCommentSort
import io.github.brealorg.subshell.data.auth.AuthAccountIdentity
import io.github.brealorg.subshell.data.auth.AuthAccountSessionCoordinator
import io.github.brealorg.subshell.data.auth.AuthCipher
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditCommentResult
import io.github.brealorg.subshell.data.auth.EncryptedAuthSessionStore
import io.github.brealorg.subshell.data.auth.OAuthAccountIdentityClient
import io.github.brealorg.subshell.data.auth.OAuthClientMode
import io.github.brealorg.subshell.data.auth.OAuthProvider
import io.github.brealorg.subshell.data.auth.OAuthProviderConfiguration
import io.github.brealorg.subshell.data.auth.OAuthTokenEndpointClient
import io.github.brealorg.subshell.data.auth.OAuthTokenSet
import io.github.brealorg.subshell.data.auth.StoredAuthAccountRecord
import io.github.brealorg.subshell.data.auth.StoredAuthAccountRegistry
import io.github.brealorg.subshell.data.auth.StoredOAuthSession
import io.github.brealorg.subshell.data.auth.authenticatedAccountId
import io.github.brealorg.subshell.data.cache.MutableCacheClock
import io.github.brealorg.subshell.data.cache.RoomSubshellCacheStore
import io.github.brealorg.subshell.data.cache.SubshellCacheDatabase
import io.github.brealorg.subshell.data.network.NetworkEndpoint
import io.github.brealorg.subshell.model.Comment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Before
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * COMMENTAUDIT01 (code review of comment threads and visit history, 2026-11-23): the loader.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CommentAudit01LoaderTest {
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val configuration = OAuthProviderConfiguration(
        provider = OAuthProvider.REDDIT,
        authorizationEndpoint = "https://example.test/authorize".toHttpUrl(),
        tokenEndpoint = "https://example.test/token".toHttpUrl(),
        revokeEndpoint = "https://example.test/revoke".toHttpUrl(),
        clientId = "client-id-123",
        redirectUri = "subshell-auth-test://oauth/callback",
        scopes = RedditOAuth.coreReadScopes,
        permanentAccess = true,
        clientMode = OAuthClientMode.REDREADER_COMPATIBILITY,
    )
    private val accountId = authenticatedAccountId(OAuthProvider.REDDIT, configuration.clientMode, "t2me")
    private val database = Room.inMemoryDatabaseBuilder(application, SubshellCacheDatabase::class.java)
        .allowMainThreadQueries()
        .build()
    private val cache = RoomSubshellCacheStore(database, clock = MutableCacheClock(1_000L))
    // Filled from OkHttp threads; focus loads run in parallel (a plain list lost an entry in a land).
    private val requests: MutableList<String> = java.util.Collections.synchronizedList(mutableListOf())

    /** Who each comment answers, and who wrote it. */
    private val parents = mutableMapOf<String, String>()
    private val authors = mutableMapOf<String, String>()
    private var moreChildrenStatus = 200

    @Before
    fun reset() {
        moreChildrenRefusedFor.clear()
    }

    @After
    fun close() {
        moreChildrenRefusedFor.clear()
        cache.close()
    }

    private fun thing(id: String): String {
        val parent = parents.getValue(id)
        val author = authors[id] ?: "bob"
        return """{"kind":"t1","data":{"id":"$id","name":"t1_$id","author":"$author","author_fullname":"t2_$author",
           "body":"c $id","parent_id":"$parent","link_id":"t3_abc","created_utc":1.0,
           "depth":${if (parent.startsWith("t3_")) 0 else 1},"score":1}}"""
    }

    private fun answer(path: String, comment: String?, children: String?): Triple<Int, String, String> = when {
        path.endsWith("/api/morechildren") && moreChildrenStatus != 200 ->
            Triple(moreChildrenStatus, "application/json", "{}")
        path.endsWith("/api/morechildren") -> {
            val things = children.orEmpty().split(",").filter { it.isNotBlank() }.map(::thing)
            Triple(200, "application/json", """{"json":{"errors":[],"data":{"things":[${things.joinToString(",")}]}}}""")
        }
        // A thread focused on one comment (context=0).
        path.endsWith("/comments/abc") && comment != null && comment in parents -> Triple(
            200,
            "application/json",
            """[{"kind":"Listing","data":{"children":[]}},{"kind":"Listing","data":{"children":[${thing(comment)}]}}]""",
        )
        else -> Triple(404, "application/json", "{}")
    }

    private fun c(id: String, parent: String, depth: Int, children: List<Comment> = emptyList()) = Comment(
        id = "t1_$id", author = "a", age = "1h", body = id, score = 1, depth = depth, accent = 0L,
        parentId = parent, children = children,
    )

    private fun node(id: String, parent: String, depth: Int, ids: List<String>) = Comment(
        id = id, author = "", age = "", body = "", score = 0, depth = depth, accent = 0L,
        parentId = parent, moreChildIds = ids, moreCount = ids.size,
    )

    // COMMENTAUDIT01_A_LOAD_FROM_BELOW_BY_FOCUS_READS_THE_LAST_IDS_V1
    @Test
    fun loadedFromBelowByFocusTheCommentsNextToTheReaderComeFirstAndInOrder() = runBlocking {
        // Reddit refuses morechildren (the block page, the normal case with the compat Client ID).
        moreChildrenRefusedFor += "$accountId|${configuration.clientIdFingerprint}"
        val ids = (1..10).map { "x$it" }
        ids.forEach { parents[it] = "t3_abc" }
        val thread = listOf(c("top", "t3_abc", 0), node("more:t3_abc:x1", "t3_abc", 0, ids), c("mine", "t3_abc", 0))

        val first = loader().loadMoreFromSnapshotFromEnd(accountId, "abc", RedditCommentSort.BEST, "more:t3_abc:x1", thread)
        val afterFirst = (first as AuthenticatedRedditCommentResult.Loaded).comments
        assertEquals("the last five, next to the reader", (6..10).map { "/comments/abc?comment=x$it" }.toSet(), requests.toSet())
        assertEquals(listOf("t1_top", "more:t3_abc:x1") + (6..10).map { "t1_x$it" } + "t1_mine", afterFirst.map(Comment::id))
        assertEquals((1..5).map { "x$it" }, afterFirst[1].moreChildIds)

        val second = loader().loadMoreFromSnapshotFromEnd(accountId, "abc", RedditCommentSort.BEST, "more:t3_abc:x1", afterFirst)
        val afterSecond = (second as AuthenticatedRedditCommentResult.Loaded).comments
        assertEquals(listOf("t1_top") + (1..10).map { "t1_x$it" } + "t1_mine", afterSecond.map(Comment::id))
    }

    // COMMENTAUDIT01_A_PARENT_ROUND_KEEPS_ITS_AUTHORS_V1
    @Test
    fun aParentRoundFromTheEndReturnsTheAuthorsOfWhatItMerged() = runBlocking {
        val replies = (1..30).map { "b$it" }
        parents["a"] = "t3_abc"
        parents["b"] = "t3_abc"
        authors["b"] = "parentwriter"
        replies.forEach { parents[it] = "t1_b" }
        val thread = listOf(c("top", "t3_abc", 0), node("more:t3_abc:a", "t3_abc", 0, listOf("a", "b") + replies), c("mine", "t3_abc", 0))

        val result = loader().loadMoreFromSnapshotFromEnd(accountId, "abc", RedditCommentSort.BEST, "more:t3_abc:a", thread)

        result as AuthenticatedRedditCommentResult.Loaded
        assertEquals(2, requests.count { it.startsWith("/api/morechildren") })
        assertTrue("t1_b" in result.comments.map(Comment::id))
        assertEquals("the parent's writer gets an avatar", "t2_parentwriter", result.authorFullnames["parentwriter"])
    }

    // COMMENTAUDIT01_A_REFUSED_MORECHILDREN_IS_NOT_ASKED_AGAIN_IN_THE_SAME_LOAD_V1
    @Test
    fun aForbiddenMorechildrenIsNotAskedAgainForTheParentRound() = runBlocking {
        // A 403 that is not the block page (a private or quarantined thread): read by focus.
        moreChildrenStatus = 403
        val replies = (1..30).map { "b$it" }
        parents["a"] = "t3_abc"
        parents["b"] = "t3_abc"
        replies.forEach { parents[it] = "t1_b" }
        val thread = listOf(c("top", "t3_abc", 0), node("more:t3_abc:a", "t3_abc", 0, listOf("a", "b") + replies), c("mine", "t3_abc", 0))

        loader().loadMoreFromSnapshotFromEnd(accountId, "abc", RedditCommentSort.BEST, "more:t3_abc:a", thread)

        assertEquals("one morechildren per load", 1, requests.count { it.startsWith("/api/morechildren") })
    }

    // COMMENTAUDIT01_A_FOCUSED_REFRESH_KEEPS_THE_TOKEN_FAILURE_DETAILS_V1
    @Test
    fun aFocusedRefreshWhoseTokenCannotBeRenewedSaysWhy() = runBlocking {
        val result = loader(tokenExpired = true).synchronizePreservingFocusedTarget(
            accountStableId = accountId,
            postId = "abc",
            sort = RedditCommentSort.BEST,
            focusedCommentId = "t1_x1",
            currentComments = emptyList(),
        )
        result as AuthenticatedRedditCommentResult.Failed
        assertNotNull("the HTTP status and reason reach the error tray", result.details)
        val plain = loader(tokenExpired = true).synchronize(accountId, "abc", RedditCommentSort.BEST)
        assertEquals("as a plain refresh reports it", (plain as AuthenticatedRedditCommentResult.Failed).details, result.details)
    }

    private suspend fun loader(tokenExpired: Boolean = false): RedditCommentLoader {
        val store = EncryptedAuthSessionStore(application, cipher = IdentityCipher())
        store.clearAll()
        store.saveAccountRegistry(
            StoredAuthAccountRegistry(
                accounts = listOf(
                    StoredAuthAccountRecord(
                        accountId = accountId,
                        provider = OAuthProvider.REDDIT,
                        providerAccountId = "t2me",
                        username = "me",
                        createdAtEpochMs = 1L,
                        lastUsedAtEpochMs = 1L,
                        clientMode = configuration.clientMode,
                    ),
                ),
                activeAccountId = accountId,
            ),
        )
        store.saveSession(
            accountId,
            StoredOAuthSession(
                provider = OAuthProvider.REDDIT,
                tokens = OAuthTokenSet(
                    "access", "refresh", "bearer", RedditOAuth.coreReadScopes.joinToString(" "),
                    if (tokenExpired) 1L else Long.MAX_VALUE,
                ),
                identity = AuthAccountIdentity(providerAccountId = "t2me", username = "me"),
                clientMode = configuration.clientMode,
                clientIdFingerprint = configuration.clientIdFingerprint,
            ),
        )
        // The token endpoint is down: a renewal fails with Reddit's 503.
        val tokenDown = OkHttpClient.Builder().addInterceptor { chain ->
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(503).message("Service Unavailable")
                .body("{}".toResponseBody("application/json".toMediaType()))
                .build()
        }.build()
        val coordinator = AuthAccountSessionCoordinator(
            configuration = configuration,
            store = store,
            tokenClient = OAuthTokenEndpointClient(callFactory = tokenDown, configuration = configuration, userAgent = "subshell-test/1.0"),
            identityClient = OAuthAccountIdentityClient { error("no network in this test") },
            localFixtureUsernames = listOf("subshell"),
            storageDispatcher = Dispatchers.Unconfined,
        )
        coordinator.hydratedSnapshot()
        return RedditCommentLoader(
            callFactory = OkHttpClient.Builder().addInterceptor { chain ->
                val url = chain.request().url
                requests += url.encodedPath +
                    (url.queryParameter("comment")?.let { "?comment=$it" } ?: "") +
                    (url.queryParameter("children")?.let { "?children=$it" } ?: "")
                val (code, type, body) = answer(url.encodedPath, url.queryParameter("comment"), url.queryParameter("children"))
                Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                    .code(code).message(if (code == 200) "OK" else "Forbidden")
                    .body(body.toResponseBody(type.toMediaType()))
                    .build()
            }.build(),
            endpoint = NetworkEndpoint.https("https://oauth.reddit.test/"),
            userAgent = "subshell-test",
            configuration = configuration,
            cacheStore = cache,
            accountCoordinator = coordinator,
            ioDispatcher = Dispatchers.Unconfined,
        )
    }

    private class IdentityCipher : AuthCipher {
        override fun encrypt(plaintext: ByteArray): ByteArray = plaintext
        override fun decrypt(envelope: ByteArray): ByteArray = envelope
        override fun deleteKey() = Unit
    }
}

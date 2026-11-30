package io.github.brealorg.subshell.data.auth

import io.github.brealorg.subshell.data.account.PostVoteFailureKind
import io.github.brealorg.subshell.data.account.PostVoteRequest
import io.github.brealorg.subshell.data.auth.reddit.AuthenticatedPostVoteResult
import io.github.brealorg.subshell.data.auth.reddit.ConfiguredRedditPostVoter
import io.github.brealorg.subshell.data.network.NetworkEndpoint
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * VOTEAUDIT01_A_LOST_ANSWER_IS_READ_BACK_V1 (code review 2026-11-23): when the answer to a
 * vote is lost, Reddit may still have taken it. The vote is read back from its thread
 * (/api/info is blocked for this app) before it is called failed.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VoteAudit01ReadBackTest {
    private val session = StoredOAuthSession(
        provider = OAuthProvider.REDDIT,
        tokens = OAuthTokenSet("access", "refresh", "bearer", "vote", Long.MAX_VALUE),
        identity = AuthAccountIdentity(providerAccountId = "t2me", username = "me"),
        clientMode = OAuthClientMode.REDREADER_COMPATIBILITY,
    )

    private val capability = object : AuthCommentWriteCapability {
        override suspend fun beginAuthorization(accountStableId: String): String = error("unused")
        override fun hasPendingAuthorization() = false
        override fun hasStoredCallback() = false
        override fun cancelPendingAuthorization() = Unit
        override suspend fun completePendingAuthorization(): AuthCommentWriteCapabilityResult = error("unused")
        override suspend fun ensureAuthorized(accountStableId: String): AuthSessionResult =
            AuthSessionResult.Authenticated(session)
    }

    private val posts = mutableListOf<String>()
    private val reads = mutableListOf<String>()

    /** The vote's answer is lost; a thread read answers with [likes] for the post. */
    private fun voter(likes: String) = ConfiguredRedditPostVoter(
        capability = capability,
        callFactory = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            if (request.method == "POST") {
                posts += request.url.encodedPath
                throw IOException("connection reset after sending")
            }
            reads += request.url.encodedPath
            val body = """[{"kind":"Listing","data":{"children":[{"kind":"t3","data":{"id":"abc","name":"t3_abc","likes":$likes}}]}},
                |{"kind":"Listing","data":{"children":[{"kind":"t1","data":{"id":"def","name":"t1_def","likes":$likes}}]}}]""".trimMargin()
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(body.toResponseBody("application/json".toMediaType()))
                .build()
        }.build(),
        endpoint = NetworkEndpoint.https("https://oauth.reddit.test/"),
        userAgent = "subshell-test",
        ioDispatcher = Dispatchers.Unconfined,
    )

    @Test
    fun aVoteRedditTookIsVotedThoughItsAnswerWasLost() = runBlocking {
        val request = PostVoteRequest(accountStableId = "reddit:me", postFullname = "t3_abc", direction = 1)
        val result = voter(likes = "true").vote(request)

        assertEquals(AuthenticatedPostVoteResult.Voted(request), result)
        assertEquals("sent once", 1, posts.size)
        assertEquals(listOf("/comments/abc"), reads)
    }

    @Test
    fun aVoteRedditDidNotTakeIsAFailureTheReaderCanRetry() = runBlocking {
        val result = voter(likes = "null").vote(PostVoteRequest("reddit:me", "t3_abc", 1))

        result as AuthenticatedPostVoteResult.Failed
        assertEquals(PostVoteFailureKind.TRANSPORT, result.kind)
        assertEquals(true, result.retryable)
        assertEquals(1, posts.size)
    }

    @Test
    fun aCommentIsReadBackFromItsThread() = runBlocking {
        val request = PostVoteRequest("reddit:me", "t1_def", -1, threadPostFullname = "t3_abc")
        val result = voter(likes = "false").vote(request)

        assertEquals(AuthenticatedPostVoteResult.Voted(request), result)
        assertEquals(listOf("/comments/abc/_/def"), reads)
    }

    @Test
    fun aCommentWithoutItsThreadIsNotReadBack() = runBlocking {
        val result = voter(likes = "false").vote(PostVoteRequest("reddit:me", "t1_def", -1))

        result as AuthenticatedPostVoteResult.Failed
        assertEquals(emptyList<String>(), reads)
    }
}

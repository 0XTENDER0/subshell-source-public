package io.github.brealorg.subshell.data.auth.reddit

import io.github.brealorg.subshell.data.account.MessageReplyChannel
import io.github.brealorg.subshell.data.account.MessageReplyFailureKind
import io.github.brealorg.subshell.data.account.MessageReplyMediaAttachment
import io.github.brealorg.subshell.data.account.MessageReplyRequest
import io.github.brealorg.subshell.data.auth.AuthAccountIdentity
import io.github.brealorg.subshell.data.auth.AuthCommentWriteTokenSource
import io.github.brealorg.subshell.data.auth.AuthSessionResult
import io.github.brealorg.subshell.data.auth.OAuthClientMode
import io.github.brealorg.subshell.data.auth.OAuthProvider
import io.github.brealorg.subshell.data.auth.OAuthTokenSet
import io.github.brealorg.subshell.data.auth.StoredOAuthSession
import io.github.brealorg.subshell.data.auth.authenticatedAccountId
import io.github.brealorg.subshell.data.network.NetworkEndpoint
import java.io.File
import java.net.URLDecoder
import kotlin.io.path.createTempDirectory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** WRITEAUDIT01 (code review of writes to Reddit, 2026-11-23): what a send says it did. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WriteAudit01SendTest {
    private val directory = createTempDirectory("writeaudit01").toFile()

    @After
    fun cleanUp() {
        directory.deleteRecursively()
    }

    private var redditRequests = 0
    private val reddit = OkHttpClient.Builder().addInterceptor { chain ->
        redditRequests += 1
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(500).message("unused")
            .body("{}".toResponseBody("application/json".toMediaType())).build()
    }.build()

    private val commentCapability = object : AuthCommentWriteTokenSource {
        override suspend fun ensureAuthorized(accountStableId: String): AuthSessionResult =
            AuthSessionResult.Authenticated(
                StoredOAuthSession(
                    provider = OAuthProvider.REDDIT,
                    tokens = OAuthTokenSet("access", "refresh", "bearer", RedditOAuth.liveCommentEditScopes.joinToString(" "), Long.MAX_VALUE),
                    identity = AuthAccountIdentity(providerAccountId = "t2me", username = "me"),
                    clientMode = OAuthClientMode.REDREADER_COMPATIBILITY,
                ),
            )
    }

    // WRITEAUDIT01_A_COMMENT_THAT_NEVER_LEFT_IS_NOT_UNKNOWN_V1
    @Test
    fun aCommentImageThatCannotBeReadIsNotAnUnknownOutcome() = runBlocking {
        val submitter = ConfiguredRedditCommentSubmitter(
            capability = commentCapability,
            callFactory = reddit,
            endpoint = NetworkEndpoint.https("https://oauth.reddit.test/"),
            userAgent = "subshell-test",
            // The picture's permission was lost (a draft reopened after the process died).
            mediaSource = { _, _ -> throw SecurityException("Permission Denial: no grant for content://x/1") },
            mediaUploadCallFactory = reddit,
            mediaWebSocketClient = reddit,
        )

        val result = submitter.submit(
            AuthenticatedCommentSubmitRequest(
                accountStableId = authenticatedAccountId(OAuthProvider.REDDIT, OAuthClientMode.REDREADER_COMPATIBILITY, "t2me"),
                parentFullname = "t3_post",
                text = "look",
                media = AuthenticatedCommentSubmitMediaAttachment("content://x/1", "image/png"),
            ),
        )

        result as AuthenticatedCommentSubmitResult.Failed
        assertEquals("nothing reached Reddit", 0, redditRequests)
        assertEquals(AuthenticatedCommentSubmitFailureKind.MEDIA_UNAVAILABLE, result.kind)
    }

    // WRITEAUDIT01_A_CHAT_IMAGE_THAT_WENT_OUT_IS_NEVER_SENT_AGAIN_V1
    @Test
    fun aChatImageThatWentOutIsNotOfferedForASecondSend() = runBlocking {
        val matrix = MatrixTestFixture()
        matrix.warmCache()
        val stager = RedditMediaUploadSource { _, _ ->
            RedditMediaStageResult.Staged(
                file = File(directory, "picture.png").apply { writeBytes(byteArrayOf(1, 2, 3)) },
                fileName = "picture.png",
                mimeType = "image/png",
                sizeBytes = 3L,
            )
        }
        var sends = 0
        matrix.respond = { request ->
            val path = URLDecoder.decode(request.path, "UTF-8")
            when {
                path == "/_matrix/media/v3/upload" -> MatrixAnswer.Json(200, """{"content_uri":"mxc://reddit.com/media123"}""")
                path.contains("/send/m.room.message/") -> {
                    sends += 1
                    // The image is accepted; then something unexpected breaks while the caption goes.
                    if (sends == 1) MatrixAnswer.Json(200, """{"event_id":"${'$'}image"}""") else throw IllegalStateException("unexpected")
                }
                else -> MatrixAnswer.Json(404, "{}")
            }
        }
        val writer = RedditMessageReplyWriter(
            callFactory = reddit,
            endpoint = NetworkEndpoint.https("https://oauth.reddit.test/"),
            userAgent = "subshell-test",
            capability = matrix.capability,
            mediaCapability = commentCapability,
            mediaSource = stager,
            mediaUploadCallFactory = reddit,
            mediaWebSocketClient = reddit,
            directChatMediaWriter = RedditChatMatrixMediaWriter(
                tokenProvider = matrix.tokenSource,
                mediaSource = stager,
                client = matrix.client,
                ioDispatcher = Dispatchers.Unconfined,
                sessionCache = matrix.sessionCache,
            ),
            ioDispatcher = Dispatchers.Unconfined,
        )

        val result = writer.send(
            MessageReplyRequest(
                accountStableId = matrix.account,
                inboxItemId = "t4_chat",
                parentFullname = "t4_chat",
                channel = MessageReplyChannel.DIRECT_CHAT,
                text = "caption",
                media = MessageReplyMediaAttachment(uri = "content://media/1", mimeType = "image/png"),
                directChatParticipantUsername = matrix.participant,
            ),
        )

        result as AuthenticatedRedditMessageReplyResult.Failed
        assertEquals("the image is in the chat", 1, sends.coerceAtMost(1))
        assertNotEquals(MessageReplyFailureKind.MEDIA_UNAVAILABLE, result.kind)
        assertFalse("Retry would send the image a second time", result.retryable)
    }

    // WRITEAUDIT01_A_NEW_POST_SHOWS_REDDITS_OWN_MARKS_V1
    @Test
    fun aNewPostCarriesTheMarksRedditSetOnIt() = runBlocking {
        val paths = mutableListOf<String>()
        val server = OkHttpClient.Builder().addInterceptor { chain ->
            val path = chain.request().url.encodedPath
            paths += chain.request().method + " " + path
            val body = if (path.endsWith("/api/submit")) {
                """{"json":{"errors":[],"data":{"name":"t3_new1","id":"new1","url":"https://www.reddit.com/r/nsfwplace/comments/new1/title/"}}}"""
            } else {
                // The community is NSFW and AutoModerator flaired the post.
                """[{"kind":"Listing","data":{"children":[{"kind":"t3","data":{"id":"new1","name":"t3_new1","title":"Title",
                   "over_18":true,"spoiler":false,"link_flair_text":"Auto flair","is_self":true,"url":"https://www.reddit.com/r/nsfwplace/comments/new1/title/"}}]}},
                   {"kind":"Listing","data":{"children":[]}}]"""
            }
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(body.toResponseBody("application/json".toMediaType())).build()
        }.build()
        val submitter = ConfiguredRedditTextPostSubmitter(
            capability = object : AuthCommentWriteTokenSource {
                override suspend fun ensureAuthorized(accountStableId: String): AuthSessionResult =
                    AuthSessionResult.Authenticated(
                        StoredOAuthSession(
                            provider = OAuthProvider.REDDIT,
                            tokens = OAuthTokenSet("access", "refresh", "bearer", RedditOAuth.liveTextPostWriteScopes.joinToString(" "), Long.MAX_VALUE),
                            identity = AuthAccountIdentity(providerAccountId = "t2me", username = "me"),
                            clientMode = OAuthClientMode.REDREADER_COMPATIBILITY,
                        ),
                    )
            },
            callFactory = server,
            endpoint = NetworkEndpoint.https("https://oauth.reddit.test/"),
            userAgent = "subshell-test",
        )

        val result = submitter.submit(
            AuthenticatedTextPostSubmitRequest(
                accountStableId = authenticatedAccountId(OAuthProvider.REDDIT, OAuthClientMode.REDREADER_COMPATIBILITY, "t2me"),
                community = "nsfwplace",
                title = "Title",
                text = "Body",
                requestKey = "key-marks",
            ),
        )

        result as AuthenticatedTextPostSubmitResult.Submitted
        assertEquals(io.github.brealorg.subshell.data.network.reddit.RedditSubmittedPostMarks(nsfw = true, spoiler = false, flairText = "Auto flair", linkUrl = null), result.post.redditMarks)
        assertEquals("one submit, then one read", listOf("POST /api/submit", "GET /comments/new1"), paths)
    }
}

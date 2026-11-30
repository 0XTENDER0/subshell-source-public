package io.github.brealorg.subshell.media

import java.io.IOException
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

/**
 * Media audit 2026-11-28, finding 1: a RedGIFs answer of the wrong shape threw
 * IllegalArgumentException past every IOException catch; a share or save of the
 * clip then crashed the app. MEDIAAUDIT01_AN_ODD_REDGIFS_ANSWER_IS_A_PROVIDER_FAILURE_V1.
 */
class MediaAudit01RedGifsTest {
    private fun resolver(tokenBody: String, lookupBody: String) = RedGifsClipResolver(
        callFactory = OkHttpClient.Builder().addInterceptor(
            Interceptor { chain -> answer(chain.request(), tokenBody, lookupBody) },
        ).build(),
        apiBase = "https://api.example.test",
        allowed = { true },
    )

    private fun answer(request: Request, tokenBody: String, lookupBody: String): Response {
        val body = if (request.url.encodedPath == "/v2/auth/temporary") tokenBody else lookupBody
        return Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(200)
            .message("x")
            .body(body.toResponseBody("application/json".toMediaType()))
            .build()
    }

    private fun assertProviderFailure(tokenBody: String, lookupBody: String) {
        try {
            resolver(tokenBody, lookupBody).resolve("clip")
            fail("an odd answer resolved")
        } catch (_: IOException) {
            // A provider failure: the share fails, the player moves on.
        } catch (other: RuntimeException) {
            fail("an odd answer threw ${other::class.java.simpleName}, which no caller catches")
        }
    }

    @Test
    fun aRemovedClipAnsweredWithANullGifIsAProviderFailure() {
        assertProviderFailure("""{"token":"t1"}""", """{"gif":null}""")
    }

    @Test
    fun fieldsOfTheWrongShapeAreProviderFailures() {
        assertProviderFailure("""{"token":"t1"}""", """{"gif":{"urls":"none"}}""")
        assertProviderFailure("""{"token":"t1"}""", """{"gif":{"urls":{"hd":{"x":1},"sd":[1]}}}""")
        assertProviderFailure("""{"token":{"value":"t1"}}""", """{"gif":{"urls":{}}}""")
        assertProviderFailure("""{"token":"t1"}""", """[1,2]""")
    }

    @Test
    fun aGoodAnswerStillResolves() {
        assertEquals(
            "https://media.redgifs.com/Clip.mp4",
            resolver("""{"token":"t1"}""", """{"gif":{"urls":{"hd":"https://media.redgifs.com/Clip.mp4"}}}""").resolve("clip"),
        )
    }
}

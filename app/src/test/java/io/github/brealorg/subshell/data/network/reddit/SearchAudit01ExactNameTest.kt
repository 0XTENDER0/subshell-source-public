package io.github.brealorg.subshell.data.network.reddit

import io.github.brealorg.subshell.data.network.NetworkBearerTokenProvider
import io.github.brealorg.subshell.data.network.NetworkEndpoint
import io.github.brealorg.subshell.data.network.SubshellHttpClient
import io.github.brealorg.subshell.data.network.SubshellNetworkJson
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
 * SEARCHAUDIT01_ONLY_A_SUBMITTED_SEARCH_LOOKS_UP_THE_EXACT_NAME_V1 (code review of search,
 * 2026-11-26): a suggestion while typing asked /user/<q>/about for every pause, mostly 404s.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SearchAudit01ExactNameTest {
    private val paths = mutableListOf<String>()

    private val client = SubshellHttpClient(
        callFactory = OkHttpClient.Builder().addInterceptor { chain ->
            val path = chain.request().url.encodedPath
            paths += path
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(if (path.endsWith("/about")) 404 else 200).message("answer")
                .body("""{"kind":"Listing","data":{"after":null,"children":[]}}""".toResponseBody("application/json".toMediaType()))
                .build()
        }.build(),
        endpoint = NetworkEndpoint.https("https://oauth.reddit.test/"),
        json = SubshellNetworkJson.providerJson,
        userAgent = "subshell-test",
        bearerTokenProvider = NetworkBearerTokenProvider { "bearer-for-tests" },
    )

    @Test
    fun aSuggestionAsksOnlyTheSearch() {
        runBlocking {
            RedditPeopleSearchNetworkDataSource(client).page("subsh", cursor = null, limit = 10, lookUpExactName = false)
        }

        assertEquals(1, paths.size)
    }
}

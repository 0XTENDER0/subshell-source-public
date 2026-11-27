package io.github.brealorg.subshell.data.auth.reddit

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.github.brealorg.subshell.data.RepositoryLoadOperation
import io.github.brealorg.subshell.data.auth.AuthAccountIdentity
import io.github.brealorg.subshell.data.auth.AuthAccountSessionCoordinator
import io.github.brealorg.subshell.data.auth.AuthCipher
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditFeedTarget
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditFeedUpdateFailureKind
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditFeedUpdateResult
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
import io.github.brealorg.subshell.data.redditUserSubmittedPostFeedQueryKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.Call
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FeedAudit01UpdaterTest {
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
    private val store = EncryptedAuthSessionStore(application, cipher = IdentityCipher())
    private val accountA = authenticatedAccountId(OAuthProvider.REDDIT, configuration.clientMode, "t2me")
    private val accountB = authenticatedAccountId(OAuthProvider.REDDIT, configuration.clientMode, "t2other")
    private val database = Room.inMemoryDatabaseBuilder(application, SubshellCacheDatabase::class.java)
        .allowMainThreadQueries()
        .build()
    private val cache = RoomSubshellCacheStore(database, clock = MutableCacheClock(1_000L))
    private val noNetwork = Call.Factory { error("no request in this test") }
    private val requests = mutableListOf<HttpUrl>()
    private var reddit: () -> String = { page(after = "t3_b", "a" to "First by alice", "b" to "Second by alice") }

    @After
    fun close() {
        cache.close()
    }

    private fun page(after: String?, vararg posts: Pair<String, String>): String {
        val children = posts.joinToString(",") { (id, title) ->
            """{"kind":"t3","data":{"id":"$id","name":"t3_$id","subreddit":"kotlin","author":"alice",
              "title":"$title","score":1,"num_comments":2,"created_utc":1000,
              "permalink":"/r/kotlin/comments/$id/post/"}}"""
        }
        val cursor = after?.let { "\"$it\"" } ?: "null"
        return """{"kind":"Listing","data":{"after":$cursor,"children":[$children]}}"""
    }

    private fun record(accountId: String, providerId: String, username: String) = StoredAuthAccountRecord(
        accountId = accountId,
        provider = OAuthProvider.REDDIT,
        providerAccountId = providerId,
        username = username,
        createdAtEpochMs = 1L,
        lastUsedAtEpochMs = 1L,
        clientMode = configuration.clientMode,
    )

    private fun session(providerId: String, username: String) = StoredOAuthSession(
        provider = OAuthProvider.REDDIT,
        tokens = OAuthTokenSet("access", "refresh", "bearer", RedditOAuth.coreReadScopes.joinToString(" "), Long.MAX_VALUE),
        identity = AuthAccountIdentity(providerAccountId = providerId, username = username),
        clientMode = configuration.clientMode,
        clientIdFingerprint = configuration.clientIdFingerprint,
    )

    private var status = 200
    private var gate: CountDownLatch? = null
    private val entered = AtomicInteger(0)

    private fun updater(activeAccountId: String, io: kotlinx.coroutines.CoroutineDispatcher = Dispatchers.Unconfined): RedditFeedUpdater = runBlocking {
        store.clearAll()
        store.saveAccountRegistry(
            StoredAuthAccountRegistry(
                accounts = listOf(record(accountA, "t2me", "me"), record(accountB, "t2other", "other")),
                activeAccountId = activeAccountId,
            ),
        )
        store.saveSession(accountA, session("t2me", "me"))
        store.saveSession(accountB, session("t2other", "other"))
        val coordinator = AuthAccountSessionCoordinator(
            configuration = configuration,
            store = store,
            tokenClient = OAuthTokenEndpointClient(callFactory = noNetwork, configuration = configuration, userAgent = "subshell-test/1.0"),
            identityClient = OAuthAccountIdentityClient { error("no network in this test") },
            localFixtureUsernames = listOf("subshell"),
            storageDispatcher = Dispatchers.Unconfined,
        )
        coordinator.hydratedSnapshot()
        RedditFeedUpdater(
            callFactory = OkHttpClient.Builder().addInterceptor(
                Interceptor { chain ->
                    synchronized(requests) { requests += chain.request().url }
                    entered.incrementAndGet()
                    gate?.await(10, TimeUnit.SECONDS)
                    Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                        .code(status).message("OK")
                        .body(reddit().toResponseBody("application/json".toMediaType()))
                        .build()
                },
            ).build(),
            endpoint = NetworkEndpoint.https("https://oauth.reddit.test/"),
            userAgent = "subshell-test",
            configuration = configuration,
            cacheStore = cache,
            accountCoordinator = coordinator,
            ioDispatcher = io,
        )
    }


    // FEEDAUDIT01_ONE_STATUS_MAPPING_FOR_EVERY_FEED_WRITE_V1
    @Test
    fun aNonStandardHttpStatusIsAnHttpFailureNotAStorageError() = runBlocking {
        status = 999
        reddit = { "{}" }
        val result = updater(activeAccountId = accountA)
            .synchronize(accountA, RepositoryLoadOperation.REFRESH, AuthenticatedRedditFeedTarget.user("u/Alice"))

        result as AuthenticatedRedditFeedUpdateResult.Failed
        assertEquals(AuthenticatedRedditFeedUpdateFailureKind.HTTP, result.kind)
    }

    // FEEDAUDIT01_ONE_LOCK_PER_STORED_LIST_V1
    @Test
    fun twoRefreshesOfOneStoredSearchRunOneAfterTheOther() = runBlocking {
        gate = CountDownLatch(1)
        val feeds = updater(activeAccountId = accountA, io = Dispatchers.IO)
        // The reader turns Show NSFW off while the search refreshes: same stored list.
        val withNsfw = AuthenticatedRedditFeedTarget.search("kotlin", includeOver18 = true)
        val withoutNsfw = AuthenticatedRedditFeedTarget.search("kotlin", includeOver18 = false)
        val first = async(Dispatchers.IO) { feeds.synchronize(accountA, RepositoryLoadOperation.REFRESH, withNsfw) }
        val deadline = System.currentTimeMillis() + 5_000
        while (entered.get() < 1 && System.currentTimeMillis() < deadline) delay(10)
        val second = async(Dispatchers.IO) { feeds.synchronize(accountA, RepositoryLoadOperation.REFRESH, withoutNsfw) }
        delay(500)
        val atOnce = entered.get()
        gate!!.countDown()
        first.await()
        second.await()

        assertEquals("the second waits for the first", 1, atOnce)
        assertTrue(entered.get() >= 2)
    }

    private class IdentityCipher : AuthCipher {
        override fun encrypt(plaintext: ByteArray): ByteArray = plaintext
        override fun decrypt(envelope: ByteArray): ByteArray = envelope
        override fun deleteKey() = Unit
    }
}

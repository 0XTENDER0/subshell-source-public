package io.github.brealorg.subshell.data.auth.reddit

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import io.github.brealorg.subshell.data.auth.AuthAccountIdentity
import io.github.brealorg.subshell.data.auth.AuthAccountSessionCoordinator
import io.github.brealorg.subshell.data.auth.AuthCipher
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
import io.github.brealorg.subshell.data.network.NetworkEndpoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.Call
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * NOTIFAUDIT01 (code review of new-post notifications, 2026-11-24): a read of a watched community
 * that reaches Reddit and fails is a failure the background check records and retries, not "no posts".
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NotifAudit01LoaderTest {

    // NOTIFAUDIT01_WHAT_WAS_SEEN_IS_SEALED_V1: the seen store is sealed; the Android Keystore is not
    // there under Robolectric, so a software key stands in for it.
    private val productionSealBefore = io.github.brealorg.subshell.data.cache.CachePayloadSeal.production

    @org.junit.Before
    fun useSoftwareSeal() {
        io.github.brealorg.subshell.data.cache.CachePayloadSeal.production = {
            io.github.brealorg.subshell.data.cache.CipherCachePayloadSeal(
                io.github.brealorg.subshell.data.cache.SoftwareAesCipher(keyByte = 1),
            )
        }
    }

    @org.junit.After
    fun restoreSeal() {
        io.github.brealorg.subshell.data.cache.CachePayloadSeal.production = productionSealBefore
    }
    private val application = ApplicationProvider.getApplicationContext<Application>()

    private fun configuration(scopes: Set<String> = RedditOAuth.coreReadScopes) = OAuthProviderConfiguration(
        provider = OAuthProvider.REDDIT,
        authorizationEndpoint = "https://example.test/authorize".toHttpUrl(),
        tokenEndpoint = "https://example.test/token".toHttpUrl(),
        revokeEndpoint = "https://example.test/revoke".toHttpUrl(),
        clientId = "client-id",
        redirectUri = "subshell-auth-test://oauth/callback",
        scopes = scopes,
        permanentAccess = true,
        clientMode = OAuthClientMode.REDREADER_COMPATIBILITY,
    )

    private val accountA = authenticatedAccountId(OAuthProvider.REDDIT, OAuthClientMode.REDREADER_COMPATIBILITY, "a")
    private val accountB = authenticatedAccountId(OAuthProvider.REDDIT, OAuthClientMode.REDREADER_COMPATIBILITY, "b")
    private val authorizations = mutableListOf<String?>()
    private val urls = mutableListOf<String>()

    /** Reddit is not reachable: the connection resets. */
    private val failing = OkHttpClient.Builder().addInterceptor { chain ->
        urls += chain.request().url.toString()
        throw java.io.IOException("connection reset")
    }.build()

    private fun session(providerAccountId: String, token: String, configuration: OAuthProviderConfiguration) = StoredOAuthSession(
        provider = OAuthProvider.REDDIT,
        tokens = OAuthTokenSet(token, "refresh-$token", "bearer", "identity mysubreddits read", Long.MAX_VALUE),
        identity = AuthAccountIdentity(providerAccountId, "user-$providerAccountId"),
        clientMode = configuration.clientMode,
        clientIdFingerprint = configuration.clientIdFingerprint,
    )

    private fun record(accountId: String, providerAccountId: String) = StoredAuthAccountRecord(
        accountId = accountId,
        provider = OAuthProvider.REDDIT,
        providerAccountId = providerAccountId,
        username = "user-$providerAccountId",
        createdAtEpochMs = 1,
        lastUsedAtEpochMs = 1,
        clientMode = OAuthClientMode.REDREADER_COMPATIBILITY,
    )

    private fun loader(configuration: OAuthProviderConfiguration = configuration()): RedditCommunityNewPostsLoader {
        val store = EncryptedAuthSessionStore(application, cipher = IdentityCipher())
        store.clearAll()
        store.saveSession(accountA, session("a", "token-a", configuration))
        store.saveSession(accountB, session("b", "token-b", configuration))
        store.saveAccountRegistry(
            StoredAuthAccountRegistry(
                accounts = listOf(record(accountA, "a"), record(accountB, "b")),
                activeAccountId = accountB,
            ),
        )
        val coordinator = AuthAccountSessionCoordinator(
            configuration = configuration,
            store = store,
            tokenClient = OAuthTokenEndpointClient(
                callFactory = OfflineCallFactory,
                configuration = configuration,
                userAgent = "subshell-test/1.0",
            ),
            identityClient = OAuthAccountIdentityClient { error("no network in this test") },
            localFixtureUsernames = listOf("subshell"),
            storageDispatcher = Dispatchers.Unconfined,
        )
        // The app reads the account directory at start; the loader reads it as it is.
        runBlocking { coordinator.hydrateDirectory() }
        return RedditCommunityNewPostsLoader(
            callFactory = failing,
            endpoint = NetworkEndpoint.https("https://oauth.reddit.test/"),
            userAgent = "subshell-test",
            configuration = configuration,
            accountCoordinator = coordinator,
            ioDispatcher = Dispatchers.Unconfined,
        )
    }

    // NOTIFAUDIT01_A_FAILED_COMMUNITY_READ_IS_A_FAILURE_V1: a check whose reads fail is recorded and
    // tried again, as the Inbox's is (BGSYNCDIAG01).
    @Test
    fun aFailedReadIsRecordedAndTriedAgain() = runBlocking {
        val failures = mutableListOf<io.github.brealorg.subshell.data.error.FailureDetails>()
        val run = io.github.brealorg.subshell.communityposts.runCommunityPostCheck(
            accountStableId = accountB,
            watched = listOf("kotlin"),
            mutedNames = emptySet(),
            loader = loader(),
            seen = io.github.brealorg.subshell.communityposts.CommunityPostSeenStore(application),
            nowEpochMillis = 10_000L,
            recordFailure = { failures += it },
            notify = { _, posts -> posts.size },
            includeComments = true,
        )

        assertTrue("Reddit was asked: $urls", urls.isNotEmpty())
        assertTrue("a network failure is retried", run.transientNetworkFailure)
        assertEquals("the posts and the comments read each failed: $failures", 2, failures.size)
        assertTrue(failures.all { it.transportKind != null })
    }

    private object OfflineCallFactory : Call.Factory {
        override fun newCall(request: Request): Call = error("no network in this test")
    }

    private class IdentityCipher : AuthCipher {
        override fun encrypt(plaintext: ByteArray): ByteArray = plaintext
        override fun decrypt(envelope: ByteArray): ByteArray = envelope
        override fun deleteKey() = Unit
    }
}

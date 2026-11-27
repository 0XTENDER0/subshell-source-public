package io.github.brealorg.subshell.data.auth

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import io.github.brealorg.subshell.data.auth.reddit.RedditOAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * AUTHAUDIT07: the coordinator's own onUnauthorized() blames no account.
 * AUTHAUDIT08: the coordinator refuses an access source for another client.
 * AUTHAUDIT10: logout says when nothing was revoked.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AuthAudit07To10Test {
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private fun configuration(clientId: String = "client-id-123") = OAuthProviderConfiguration(
        provider = OAuthProvider.REDDIT,
        authorizationEndpoint = "https://example.test/authorize".toHttpUrl(),
        tokenEndpoint = "https://example.test/token".toHttpUrl(),
        revokeEndpoint = "https://example.test/revoke".toHttpUrl(),
        clientId = clientId,
        redirectUri = "subshell-auth-test://oauth/callback",
        scopes = RedditOAuth.coreReadScopes,
        permanentAccess = true,
        clientMode = OAuthClientMode.REDREADER_COMPATIBILITY,
    )
    private val configuration = configuration()
    private val store = EncryptedAuthSessionStore(application, cipher = PlainCipher()).also { it.clearAll() }
    private val scopes = RedditOAuth.coreReadScopes.joinToString(" ")
    private val accountId = authenticatedAccountId(OAuthProvider.REDDIT, configuration.clientMode, "t2me")
    private var revokes = 0
    private fun tokenClient(of: OAuthProviderConfiguration) = OAuthTokenEndpointClient(
        callFactory = OkHttpClient.Builder().addInterceptor { chain ->
            revokes += 1
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body("".toResponseBody("application/json".toMediaType())).build()
        }.build(),
        configuration = of,
        userAgent = "subshell-test/1.0",
    )

    private fun signedIn(sessionClient: OAuthProviderConfiguration = configuration) {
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
                tokens = OAuthTokenSet("access-me", "refresh-me", "bearer", scopes, Long.MAX_VALUE),
                identity = AuthAccountIdentity("t2me", "me"),
                clientMode = sessionClient.clientMode,
                clientIdFingerprint = sessionClient.clientIdFingerprint,
            ),
        )
    }

    private fun coordinator(source: RedditAccessSource? = null) = if (source == null) {
        AuthAccountSessionCoordinator(
            configuration = configuration,
            store = store,
            tokenClient = tokenClient(configuration),
            identityClient = OAuthAccountIdentityClient { error("no network") },
            localFixtureUsernames = listOf("subshell"),
            storageDispatcher = Dispatchers.Unconfined,
        )
    } else {
        AuthAccountSessionCoordinator(
            configuration = configuration,
            store = store,
            tokenClient = tokenClient(configuration),
            identityClient = OAuthAccountIdentityClient { error("no network") },
            localFixtureUsernames = listOf("subshell"),
            storageDispatcher = Dispatchers.Unconfined,
            accessSource = source,
        )
    }

    @Test
    fun theCoordinatorsOwnUnauthorizedTouchesNoSession() = runBlocking {
        signedIn()
        val coordinator = coordinator()
        coordinator.hydratedSnapshot()

        coordinator.onUnauthorized()

        assertEquals(Long.MAX_VALUE, store.session(accountId)!!.tokens.expiresAtEpochMs)
    }

    @Test
    fun anAccessSourceForAnotherClientIsRefused() {
        val other = configuration(clientId = "another-client")
        assertThrows(IllegalArgumentException::class.java) {
            coordinator(OAuthAccessSource(other, store, tokenClient(other)))
        }
        // The same client is accepted.
        coordinator(OAuthAccessSource(configuration, store, tokenClient(configuration)))
    }

    @Test
    fun logoutOfASessionFromAnotherClientSaysNothingWasRevoked() = runBlocking {
        signedIn(sessionClient = configuration(clientId = "the-old-client"))
        val manager = OAuthSessionManager(configuration, store, tokenClient(configuration), sessionKey = accountId)

        val result = manager.logout()

        assertEquals(0, revokes)
        assertTrue(result.localSessionCleared)
        assertFalse(result.remoteRevocationSucceeded)
    }

    @Test
    fun logoutOfARevokedSessionSaysSo() = runBlocking {
        signedIn()
        val manager = OAuthSessionManager(configuration, store, tokenClient(configuration), sessionKey = accountId)

        val result = manager.logout()

        assertEquals(1, revokes)
        assertTrue(result.remoteRevocationSucceeded)
    }

    private class PlainCipher : AuthCipher {
        override fun encrypt(plaintext: ByteArray): ByteArray = plaintext
        override fun decrypt(envelope: ByteArray): ByteArray = envelope
        override fun deleteKey() = Unit
    }
}

package io.github.brealorg.subshell.data.auth

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import io.github.brealorg.subshell.data.auth.reddit.RedditOAuth
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * AUTHAUDIT06_A_401_NEVER_OVERWRITES_A_REFRESH_V1: a 401 marks the rejected
 * access token expired by reading, checking and writing the session. A
 * refresh that saved new tokens in the middle of that used to be overwritten
 * with the rejected token. The read-check-write is now one step under the
 * auth file lock, so the refresh waits and its tokens are kept.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AuthAudit06UnauthorizedKeepsARefreshTest {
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
    private val scopes = RedditOAuth.coreReadScopes.joinToString(" ")
    private val accountId = authenticatedAccountId(OAuthProvider.REDDIT, configuration.clientMode, "t2me")
    private val cipher = HookedCipher()
    private val store = EncryptedAuthSessionStore(application, cipher = cipher)

    private fun session(access: String) = StoredOAuthSession(
        provider = OAuthProvider.REDDIT,
        tokens = OAuthTokenSet(access, "refresh-1", "bearer", scopes, Long.MAX_VALUE),
        identity = AuthAccountIdentity("t2me", "me"),
        clientMode = configuration.clientMode,
        clientIdFingerprint = configuration.clientIdFingerprint,
    )

    @Test
    fun aRefreshSavedDuringA401IsKept() = runBlocking {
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
        store.saveSession(accountId, session("access-rejected"))
        val coordinator = AuthAccountSessionCoordinator(
            configuration = configuration,
            store = store,
            tokenClient = OAuthTokenEndpointClient(
                callFactory = OkHttpClient.Builder().addInterceptor { error("no network") }.build(),
                configuration = configuration,
                userAgent = "subshell-test/1.0",
            ),
            identityClient = OAuthAccountIdentityClient { error("no network") },
            localFixtureUsernames = listOf("subshell"),
            storageDispatcher = Dispatchers.Unconfined,
        )
        coordinator.hydratedSnapshot()

        // Counting from here, the second read of the rejected session is the
        // one the 401 decides on (the first finds the account). While it runs, a refresh tries to
        // save new tokens on another thread.
        var refresh: Thread? = null
        cipher.sessionReads = 0
        cipher.onSessionRead = { readCount ->
            if (readCount == 2 && refresh == null) {
                refresh = Thread { store.saveSession(accountId, session("access-refreshed")) }.also {
                    it.start()
                    it.join(TimeUnit.MILLISECONDS.toMillis(300))
                }
            }
        }

        coordinator.markReauthenticationRequiredForAccessToken("access-rejected")
        cipher.onSessionRead = {}
        refresh!!.join()

        assertEquals("access-refreshed", store.session(accountId)!!.tokens.accessToken)
    }

    /** Plain storage that reports each read of a session file to the test. */
    private class HookedCipher : AuthCipher {
        @Volatile
        var onSessionRead: (Int) -> Unit = {}
        @Volatile
        var sessionReads = 0

        override fun encrypt(plaintext: ByteArray): ByteArray = plaintext

        override fun decrypt(envelope: ByteArray): ByteArray {
            if (envelope.toString(Charsets.UTF_8).contains("access-rejected")) {
                sessionReads += 1
                onSessionRead(sessionReads)
            }
            return envelope
        }

        override fun deleteKey() = Unit
    }
}

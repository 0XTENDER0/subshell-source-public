package io.github.brealorg.subshell.data.auth

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import io.github.brealorg.subshell.data.auth.reddit.RedditOAuth
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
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
 * AUTHAUDIT02_A_SIGN_IN_THAT_IS_NOT_KEPT_REVOKES_ITS_GRANT_V1: a sign-in
 * whose registration cannot be saved, or that is cancelled during its first
 * feed sync, revokes its new grant. A re-sign-in that cannot be saved leaves
 * the account with the session it had. Before, the grant stayed live and the
 * re-signed-in account was left with no session.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AuthAudit02SignInNotKeptRevokesTest {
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
    private val cipher = RegistryFailingCipher()
    private val store = EncryptedAuthSessionStore(application, cipher = cipher).also { it.clearAll() }
    private val revokes = mutableListOf<Map<String, String>>()
    private val newGrant = mapOf("token" to "refresh-new", "token_type_hint" to "refresh_token")
    private val meId = authenticatedAccountId(OAuthProvider.REDDIT, configuration.clientMode, "t2me")
    private val tokenClient = OAuthTokenEndpointClient(
        callFactory = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val request = chain.request()
                val body = if (request.url.encodedPath == "/revoke") {
                    val form = request.body as FormBody
                    synchronized(revokes) { revokes += (0 until form.size).associate { form.name(it) to form.value(it) } }
                    ""
                } else {
                    """{"access_token":"access-new","token_type":"bearer","expires_in":3600,""" +
                        """"scope":"$scopes","refresh_token":"refresh-new"}"""
                }
                Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                    .body(body.toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build(),
        configuration = configuration,
        userAgent = "subshell-test/1.0",
    )

    /** Runs between the code exchange and the save, like the first feed sync. */
    private var duringFirstSync: () -> Unit = {}

    private fun coordinator() = AuthAccountSessionCoordinator(
        configuration = configuration,
        store = store,
        tokenClient = tokenClient,
        identityClient = OAuthAccountIdentityClient { AuthIdentityResult.Success(AuthAccountIdentity("t2me", "me")) },
        redditBootstrapper = AuthenticatedRedditBootstrapper {
            duringFirstSync()
            AuthenticatedRedditBootstrapResult.Failed(AuthenticatedRedditBootstrapFailureKind.EMPTY_FEED, retryable = false)
        },
        localFixtureUsernames = listOf("subshell"),
        storageDispatcher = Dispatchers.Unconfined,
    )

    @Test
    fun aRegistrationThatCannotBeSavedRevokesItsGrant() = runBlocking {
        receivedCallback()
        duringFirstSync = { cipher.failRegistryWrites = true }

        assertEquals(
            AuthAccountRegistrationResult.Failed(AuthAccountRegistrationFailureKind.STORAGE),
            coordinator().completePendingAccount(),
        )
        assertEquals(listOf(newGrant), revokes)
        assertNull(store.session(meId))
        assertNull(store.session())
    }

    @Test
    fun aReSignInThatCannotBeSavedKeepsTheAccountsSession() = runBlocking {
        signedInAsMe()
        receivedCallback()
        duringFirstSync = { cipher.failRegistryWrites = true }

        assertEquals(
            AuthAccountRegistrationResult.Failed(AuthAccountRegistrationFailureKind.STORAGE),
            coordinator().completePendingAccount(
                authorizationSessionManager = null,
                expectedAccountStableId = meId,
            ),
        )
        assertEquals(listOf(newGrant), revokes)
        assertEquals("access-me", store.session(meId)?.tokens?.accessToken)
    }

    @Test
    fun aSignInCancelledDuringItsFirstSyncRevokesItsGrant() = runBlocking {
        receivedCallback()
        duringFirstSync = { throw CancellationException("left the screen") }

        val cancelled = runCatching { coordinator().completePendingAccount() }.exceptionOrNull()

        assertTrue(cancelled is CancellationException)
        assertEquals(listOf(newGrant), revokes)
        assertNull(store.session())
    }

    @Test
    fun aSavedSignInRevokesNothing() = runBlocking {
        receivedCallback()

        val result = coordinator().completePendingAccount()

        assertEquals(meId, (result as AuthAccountRegistrationResult.Registered).account.stableId)
        assertEquals(emptyList<Map<String, String>>(), revokes)
    }

    private fun receivedCallback() {
        store.saveCallback(
            StoredOAuthCallback(
                provider = OAuthProvider.REDDIT,
                state = "state",
                code = "code",
                error = null,
                receivedAtEpochMs = 1L,
                clientMode = configuration.clientMode,
                clientIdFingerprint = configuration.clientIdFingerprint,
                scopeFingerprint = configuration.scopeFingerprint,
            ),
        )
    }

    private fun signedInAsMe() {
        store.saveAccountRegistry(
            StoredAuthAccountRegistry(
                accounts = listOf(
                    StoredAuthAccountRecord(
                        accountId = meId,
                        provider = OAuthProvider.REDDIT,
                        providerAccountId = "t2me",
                        username = "me",
                        createdAtEpochMs = 1L,
                        lastUsedAtEpochMs = 1L,
                        clientMode = configuration.clientMode,
                    ),
                ),
                activeAccountId = meId,
            ),
        )
        store.saveSession(
            meId,
            StoredOAuthSession(
                provider = OAuthProvider.REDDIT,
                tokens = OAuthTokenSet("access-me", "refresh-me", "bearer", scopes, Long.MAX_VALUE),
                identity = AuthAccountIdentity("t2me", "me"),
                clientMode = configuration.clientMode,
                clientIdFingerprint = configuration.clientIdFingerprint,
            ),
        )
    }

    /** Plain storage whose account-registry writes can be made to fail. */
    private class RegistryFailingCipher : AuthCipher {
        var failRegistryWrites = false

        override fun encrypt(plaintext: ByteArray): ByteArray {
            if (failRegistryWrites && plaintext.toString(Charsets.UTF_8).contains("\"accounts\"")) {
                throw IllegalStateException("disk full")
            }
            return plaintext
        }

        override fun decrypt(envelope: ByteArray): ByteArray = envelope
        override fun deleteKey() = Unit
    }
}

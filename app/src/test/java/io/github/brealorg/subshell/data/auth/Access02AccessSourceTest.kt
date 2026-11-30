package io.github.brealorg.subshell.data.auth

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import io.github.brealorg.subshell.data.account.AccountSessionState
import io.github.brealorg.subshell.data.auth.reddit.RedditOAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * ACCESS02: the account coordinator gets tokens from a RedditAccessSource and
 * judges stored sessions by it, instead of building an OAuthSessionManager and
 * reading the OAuth configuration itself. A fake source proves every token
 * path goes through the seam while the coordinator keeps the account state.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Access02AccessSourceTest {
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
    private val accountId = authenticatedAccountId(OAuthProvider.REDDIT, configuration.clientMode, "t2me")
    private val storedSession = StoredOAuthSession(
        provider = OAuthProvider.REDDIT,
        tokens = OAuthTokenSet(
            "access-stored",
            "refresh-1",
            "bearer",
            RedditOAuth.coreReadScopes.joinToString(" "),
            Long.MAX_VALUE,
        ),
        identity = AuthAccountIdentity(providerAccountId = "t2me", username = "me"),
        clientMode = configuration.clientMode,
        clientIdFingerprint = configuration.clientIdFingerprint,
    )

    private inner class FakeSource(
        override val configuredScopes: Set<String> = setOf("fake-scope"),
        var recognized: Boolean = true,
        var answer: AuthSessionResult = AuthSessionResult.ReauthenticationRequired,
    ) : RedditAccessSource {
        val asked = mutableListOf<Pair<String, Set<String>>>()

        override val profile: RedditAccessProfile
            get() = configuration

        override fun recognizes(session: StoredOAuthSession): Boolean = recognized

        override suspend fun ensureAccessToken(
            accountStableId: String,
            requiredScopes: Set<String>,
        ): AuthSessionResult {
            asked += accountStableId to requiredScopes
            return answer
        }
    }

    @Test
    fun aTokenComesFromTheSourceForTheAccountAndScopesAsked() = runBlocking {
        val source = FakeSource(answer = AuthSessionResult.Authenticated(storedSession))
        val coordinator = signedIn(source)

        val result = coordinator.ensureAccessTokenForAccount(accountId, setOf("wikiread"))

        assertEquals(AuthSessionResult.Authenticated(storedSession), result)
        assertEquals(listOf(accountId to setOf("wikiread")), source.asked)
    }

    @Test
    fun theConfiguredTokenAsksForTheSourcesConfiguredScopes() = runBlocking {
        val source = FakeSource(answer = AuthSessionResult.Authenticated(storedSession))
        val coordinator = signedIn(source)

        coordinator.ensureConfiguredAccessTokenForAccount(accountId)
        coordinator.ensureActiveAccessToken()

        assertEquals(listOf(accountId to setOf("fake-scope"), accountId to setOf("fake-scope")), source.asked)
    }

    @Test
    fun theCoordinatorStillKeepsTheAccountStateFromTheSourcesAnswer() = runBlocking {
        val source = FakeSource(answer = AuthSessionResult.ReauthenticationRequired)
        val coordinator = signedIn(source)

        coordinator.ensureAccessTokenForAccount(accountId, setOf("fake-scope"))
        assertEquals(AccountSessionState.REAUTHENTICATION_REQUIRED, stateOf(coordinator))

        source.answer = AuthSessionResult.Authenticated(storedSession)
        coordinator.ensureAccessTokenForAccount(accountId, setOf("fake-scope"))
        assertEquals(AccountSessionState.CONNECTED, stateOf(coordinator))
    }

    @Test
    fun aStoredSessionTheSourceDoesNotRecognizeIsNeitherConnectedNorServed() = runBlocking {
        val coordinator = signedIn(FakeSource(recognized = false))

        assertEquals(AccountSessionState.REAUTHENTICATION_REQUIRED, stateOf(coordinator))
        assertNull(coordinator.bearerToken())
    }

    @Test
    fun aRecognizedSessionIsConnectedAndServedWhenItGrantsTheSourcesScopes() = runBlocking {
        val granted = signedIn(FakeSource(configuredScopes = RedditOAuth.coreReadScopes))
        assertEquals(AccountSessionState.CONNECTED, stateOf(granted))
        assertEquals("access-stored", granted.bearerToken())

        val notGranted = signedIn(FakeSource(configuredScopes = setOf("fake-scope")))
        assertNull(notGranted.bearerToken())
    }

    private fun stateOf(coordinator: AuthAccountSessionCoordinator): AccountSessionState =
        coordinator.snapshot().accounts.first { it.stableId == accountId }.state

    private suspend fun signedIn(source: RedditAccessSource): AuthAccountSessionCoordinator {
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
        store.saveSession(accountId, storedSession)
        val coordinator = AuthAccountSessionCoordinator(
            configuration = configuration,
            store = store,
            tokenClient = OAuthTokenEndpointClient(
                callFactory = OkHttpClient.Builder().addInterceptor { error("no token endpoint in this test") }.build(),
                configuration = configuration,
                userAgent = "subshell-test/1.0",
            ),
            identityClient = OAuthAccountIdentityClient { error("no network in this test") },
            localFixtureUsernames = listOf("subshell"),
            storageDispatcher = Dispatchers.Unconfined,
            accessSource = source,
        )
        coordinator.hydratedSnapshot()
        return coordinator
    }

    private class IdentityCipher : AuthCipher {
        override fun encrypt(plaintext: ByteArray): ByteArray = plaintext
        override fun decrypt(envelope: ByteArray): ByteArray = envelope
        override fun deleteKey() = Unit
    }
}

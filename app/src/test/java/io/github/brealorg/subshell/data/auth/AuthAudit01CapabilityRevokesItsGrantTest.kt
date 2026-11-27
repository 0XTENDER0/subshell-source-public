package io.github.brealorg.subshell.data.auth

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import io.github.brealorg.subshell.data.auth.reddit.RedditOAuth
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
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * AUTHAUDIT01_A_FAILED_CAPABILITY_AUTHORIZATION_REVOKES_ITS_GRANT_V1: a
 * capability authorization that exchanged its code but is not kept gives the
 * new grant back at Reddit, as a failed sign-in does (SECAUDIT31). Before,
 * only the local copy was deleted.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AuthAudit01CapabilityRevokesItsGrantTest {
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val store = EncryptedAuthSessionStore(application, cipher = IdentityCipher())
    private val safety = OAuthProviderConfiguration(
        provider = OAuthProvider.REDDIT,
        authorizationEndpoint = "https://example.test/authorize".toHttpUrl(),
        tokenEndpoint = "https://example.test/token".toHttpUrl(),
        revokeEndpoint = "https://example.test/revoke".toHttpUrl(),
        clientId = "client-id",
        redirectUri = "subshell-auth-test://oauth/callback",
        scopes = setOf("identity", "read", "report"),
        permanentAccess = true,
    )
    private val dailyDriver = "identity read vote save submit privatemessages"
    private var granted = (RedditOAuth.dailyDriverScopes + "report").joinToString(" ")
    private val meId = authenticatedAccountId(OAuthProvider.REDDIT, safety.clientMode, "t2me")
    private val owner = AuthCapabilityAuthorizationOwner.CONTENT_SAFETY
    private val revokes = mutableListOf<Map<String, String>>()
    private val newGrant = mapOf("token" to "new-refresh", "token_type_hint" to "refresh_token")

    @Before
    fun oneSignedInAccount() {
        store.clearAll()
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
                        clientMode = safety.clientMode,
                    ),
                ),
                activeAccountId = meId,
            ),
        )
        store.saveSession(
            meId,
            StoredOAuthSession(
                provider = OAuthProvider.REDDIT,
                tokens = OAuthTokenSet("me-access", "refresh", "bearer", dailyDriver, Long.MAX_VALUE),
                identity = AuthAccountIdentity(providerAccountId = "t2me", username = "me"),
                clientMode = safety.clientMode,
                clientIdFingerprint = safety.clientIdFingerprint,
            ),
        )
    }

    private fun authorizer(identity: AuthIdentityResult): ConfiguredAuthCapabilityAuthorizer {
        val tokenEndpoint = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val body = if (request.url.encodedPath == "/revoke") {
                val form = request.body as FormBody
                synchronized(revokes) { revokes += (0 until form.size).associate { form.name(it) to form.value(it) } }
                ""
            } else {
                """{"access_token":"new","token_type":"bearer","expires_in":3600,"scope":"$granted","refresh_token":"new-refresh"}"""
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(body.toResponseBody("application/json".toMediaType()))
                .build()
        }.build()
        val tokenClient = OAuthTokenEndpointClient(callFactory = tokenEndpoint, configuration = safety, userAgent = "subshell-test/1.0")
        val identityClient = OAuthAccountIdentityClient { identity }
        val coordinator = AuthAccountSessionCoordinator(
            configuration = safety,
            store = store,
            tokenClient = tokenClient,
            identityClient = identityClient,
            localFixtureUsernames = listOf("subshell"),
            storageDispatcher = Dispatchers.Unconfined,
        )
        runBlocking { coordinator.hydratedSnapshot() }
        return ConfiguredAuthCapabilityAuthorizer(
            configuration = safety,
            store = store,
            tokenClient = tokenClient,
            identityClient = identityClient,
            accountCoordinator = coordinator,
        )
    }

    private suspend fun browserReturned(authorizer: ConfiguredAuthCapabilityAuthorizer) {
        authorizer.beginAuthorization(meId, owner)
        val pending = store.pendingAuthorization()!!
        store.saveCallback(
            StoredOAuthCallback(
                provider = pending.provider,
                state = pending.state,
                code = "code",
                error = null,
                receivedAtEpochMs = 2L,
                clientMode = pending.clientMode,
                clientIdFingerprint = pending.clientIdFingerprint,
                scopeFingerprint = pending.scopeFingerprint,
                accountStableId = pending.accountStableId,
                authorizationOwnerKey = pending.authorizationOwnerKey,
                authorizationContextKey = pending.authorizationContextKey,
            ),
        )
    }

    private suspend fun failedWith(
        identity: AuthIdentityResult,
        kind: AuthCapabilityAuthorizationFailureKind,
    ) {
        val authorizer = authorizer(identity)
        browserReturned(authorizer)

        val result = authorizer.completePendingAuthorization(owner)

        assertEquals(kind, (result as AuthCapabilityAuthorizationResult.Failed).kind)
        assertEquals(listOf(newGrant), revokes)
        assertNull(store.session())
        assertEquals("me-access", store.session(meId)!!.tokens.accessToken)
    }

    @Test
    fun anUnreadableIdentityRevokesTheNewGrant() = runBlocking {
        failedWith(
            AuthIdentityResult.Failure(AuthIdentityFailureKind.PROTOCOL, retryable = false),
            AuthCapabilityAuthorizationFailureKind.IDENTITY,
        )
    }

    @Test
    fun aGrantShortOfTheAccountsScopesIsRevoked() = runBlocking {
        granted = "identity read report"
        failedWith(
            AuthIdentityResult.Success(AuthAccountIdentity("t2me", "me")),
            AuthCapabilityAuthorizationFailureKind.SCOPE,
        )
    }

    @Test
    fun anotherAccountsGrantIsRevoked() = runBlocking {
        failedWith(
            AuthIdentityResult.Success(AuthAccountIdentity("t2other", "other")),
            AuthCapabilityAuthorizationFailureKind.ACCOUNT,
        )
    }

    @Test
    fun aKeptAuthorizationRevokesNothing() = runBlocking {
        val authorizer = authorizer(AuthIdentityResult.Success(AuthAccountIdentity("t2me", "me")))
        browserReturned(authorizer)

        val result = authorizer.completePendingAuthorization(owner)

        assertTrue(result is AuthCapabilityAuthorizationResult.Upgraded)
        assertEquals(emptyList<Map<String, String>>(), revokes)
        assertEquals("new", store.session(meId)!!.tokens.accessToken)
    }

    private class IdentityCipher : AuthCipher {
        override fun encrypt(plaintext: ByteArray): ByteArray = plaintext
        override fun decrypt(envelope: ByteArray): ByteArray = envelope
        override fun deleteKey() = Unit
    }
}

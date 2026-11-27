package io.github.brealorg.subshell.data.auth

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import io.github.brealorg.subshell.data.auth.reddit.RedditOAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * AUTHAUDIT03_A_CALLBACK_IS_DELETED_ONLY_BY_ITS_OWNER_V1: sign-in looked at
 * and deleted a capability's callback (its manager deleted the callback
 * before checking whose it was), so the capability could never finish. Now
 * sign-in ignores owned callbacks, a manager leaves another owner's callback
 * alone, and a manager's own callback that no longer fits the client is still
 * removed.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AuthAudit03CallbackOwnershipTest {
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
    private val store = EncryptedAuthSessionStore(application, cipher = PlainCipher()).also { it.clearAll() }
    private val tokenClient = OAuthTokenEndpointClient(
        callFactory = OkHttpClient.Builder().addInterceptor { error("no token exchange in this test") }.build(),
        configuration = configuration,
        userAgent = "subshell-test/1.0",
    )
    private val accountId = authenticatedAccountId(OAuthProvider.REDDIT, configuration.clientMode, "t2me")

    private fun callback(
        ownerKey: String?,
        account: String?,
        clientFingerprint: String = configuration.clientIdFingerprint,
    ) = StoredOAuthCallback(
        provider = OAuthProvider.REDDIT,
        state = "state",
        code = "code",
        error = null,
        receivedAtEpochMs = 1L,
        clientMode = configuration.clientMode,
        clientIdFingerprint = clientFingerprint,
        scopeFingerprint = configuration.scopeFingerprint,
        accountStableId = account,
        authorizationOwnerKey = ownerKey,
    )

    private fun signInManager() = OAuthSessionManager(configuration = configuration, store = store, tokenClient = tokenClient)

    private fun capabilityManager() = OAuthSessionManager(
        configuration = configuration,
        store = store,
        tokenClient = tokenClient,
        sessionKey = accountId,
        authorizationAccountStableId = accountId,
        authorizationOwnerKey = "moderation_log",
    )

    @Test
    fun signInDoesNotSeeACapabilitysCallback() {
        store.saveCallback(callback(ownerKey = "moderation_log", account = accountId))
        assertFalse(connectFlow().hasStoredCallback())

        store.saveCallback(callback(ownerKey = null, account = null))
        assertTrue(connectFlow().hasStoredCallback())
    }

    @Test
    fun theSignInManagerLeavesACapabilitysCallbackInPlace() = runBlocking {
        store.saveCallback(callback(ownerKey = "moderation_log", account = accountId))

        assertEquals(AuthSessionResult.ClientConfigurationMismatch, signInManager().completePendingCallback())

        assertEquals("moderation_log", store.callback()?.authorizationOwnerKey)
    }

    @Test
    fun aCapabilityManagerLeavesASignInCallbackInPlace() = runBlocking {
        store.saveCallback(callback(ownerKey = null, account = null))

        assertEquals(AuthSessionResult.ClientConfigurationMismatch, capabilityManager().completePendingCallback())

        assertNotNull(store.callback())
    }

    @Test
    fun anOwnCallbackForAnotherClientIsStillRemoved() = runBlocking {
        store.saveCallback(callback(ownerKey = null, account = null, clientFingerprint = "another-client"))

        assertEquals(AuthSessionResult.ClientConfigurationMismatch, signInManager().completePendingCallback())

        assertNull(store.callback())
    }

    private fun connectFlow() = ConfiguredAuthConnectFlowController(
        sessionManager = signInManager(),
        accountCoordinator = AuthAccountSessionCoordinator(
            configuration = configuration,
            store = store,
            tokenClient = tokenClient,
            identityClient = OAuthAccountIdentityClient { error("no network in this test") },
            localFixtureUsernames = listOf("subshell"),
            storageDispatcher = Dispatchers.Unconfined,
        ),
        store = store,
        providerLabel = "Reddit",
        clientMode = configuration.clientMode,
        storageDispatcher = Dispatchers.Unconfined,
    )

    private class PlainCipher : AuthCipher {
        override fun encrypt(plaintext: ByteArray): ByteArray = plaintext
        override fun decrypt(envelope: ByteArray): ByteArray = envelope
        override fun deleteKey() = Unit
    }
}

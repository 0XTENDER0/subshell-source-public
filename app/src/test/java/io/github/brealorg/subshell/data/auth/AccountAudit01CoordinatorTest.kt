package io.github.brealorg.subshell.data.auth

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** ACCOUNTAUDIT01 (code review of account switching, 2026-11-23): the account directory. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AccountAudit01CoordinatorTest {
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val configuration = OAuthProviderConfiguration(
        provider = OAuthProvider.REDDIT,
        authorizationEndpoint = "https://example.test/authorize".toHttpUrl(),
        tokenEndpoint = "https://example.test/token".toHttpUrl(),
        revokeEndpoint = "https://example.test/revoke".toHttpUrl(),
        clientId = "client-id",
        redirectUri = "subshell-auth-test://oauth/callback",
        scopes = setOf("read", "identity"),
        permanentAccess = true,
    )
    private val aliceId = authenticatedAccountId(OAuthProvider.REDDIT, configuration.clientMode, "t2alice")
    private val bobId = authenticatedAccountId(OAuthProvider.REDDIT, configuration.clientMode, "t2bob")

    private var failWrites = false
    private val cipher = object : AuthCipher {
        override fun encrypt(plaintext: ByteArray): ByteArray {
            if (failWrites) throw java.io.IOException("keystore unavailable")
            return plaintext
        }
        override fun decrypt(envelope: ByteArray): ByteArray = envelope
        override fun deleteKey() = Unit
    }
    private val store = EncryptedAuthSessionStore(application, cipher = cipher)

    private fun record(id: String, providerId: String, name: String) = StoredAuthAccountRecord(
        accountId = id,
        provider = OAuthProvider.REDDIT,
        providerAccountId = providerId,
        username = name,
        createdAtEpochMs = 1L,
        lastUsedAtEpochMs = 1L,
        clientMode = configuration.clientMode,
    )

    private fun session(providerId: String, name: String) = StoredOAuthSession(
        provider = OAuthProvider.REDDIT,
        tokens = OAuthTokenSet("access-$name", "refresh-$name", "bearer", "read identity", Long.MAX_VALUE),
        identity = AuthAccountIdentity(providerAccountId = providerId, username = name),
        clientMode = configuration.clientMode,
        clientIdFingerprint = configuration.clientIdFingerprint,
    )

    private fun coordinator(onRevoke: () -> Unit = {}): AuthAccountSessionCoordinator {
        store.clearAll()
        store.saveAccountRegistry(
            StoredAuthAccountRegistry(
                accounts = listOf(record(aliceId, "t2alice", "alice"), record(bobId, "t2bob", "bob")),
                activeAccountId = aliceId,
            ),
        )
        store.saveSession(aliceId, session("t2alice", "alice"))
        store.saveSession(bobId, session("t2bob", "bob"))
        val endpoint = okhttp3.OkHttpClient.Builder().addInterceptor { chain ->
            if (chain.request().url.encodedPath.endsWith("/revoke")) onRevoke()
            okhttp3.Response.Builder().request(chain.request()).protocol(okhttp3.Protocol.HTTP_1_1)
                .code(200).message("OK")
                .body("{}".toResponseBody("application/json".toMediaType()))
                .build()
        }.build()
        return AuthAccountSessionCoordinator(
            configuration = configuration,
            store = store,
            tokenClient = OAuthTokenEndpointClient(callFactory = endpoint, configuration = configuration, userAgent = "subshell-test/1.0"),
            identityClient = OAuthAccountIdentityClient { error("no identity lookup in this test") },
            localFixtureUsernames = listOf("subshell"),
            storageDispatcher = Dispatchers.Unconfined,
        )
    }

    // ACCOUNTAUDIT01_A_LOGOUT_KEEPS_A_SWITCH_MADE_DURING_IT_V1
    @Test
    fun aSwitchMadeWhileALogoutWaitsOnRedditIsKept() = runBlocking {
        lateinit var coordinator: AuthAccountSessionCoordinator
        // While Reddit revokes alice's grant, the reader switches to bob (a notification, the switcher).
        coordinator = coordinator(onRevoke = { coordinator.selectAccount(bobId) })
        coordinator.hydratedSnapshot()

        coordinator.logoutActive()

        assertEquals(
            listOf(bobId),
            coordinator.snapshot().accounts
                .filter { it.source == io.github.brealorg.subshell.data.account.AccountSessionSource.AUTHENTICATED }
                .map { it.stableId },
        )
        assertEquals("bob stays active", bobId, coordinator.snapshot().activeAccountId)
        assertEquals(bobId, store.accountRegistry()!!.activeAccountId)
    }

    // ACCOUNTAUDIT01_A_SWITCH_THAT_CANNOT_BE_SAVED_STAYS_V1
    @Test
    fun aSwitchWhoseSaveFailsStaysTheActiveAccount() = runBlocking {
        val coordinator = coordinator()
        coordinator.hydratedSnapshot()

        failWrites = true
        coordinator.selectAccount(bobId)
        coordinator.awaitDirectoryPersistence()

        assertEquals("the reader's choice stays in memory", bobId, coordinator.snapshot().activeAccountId)
    }
}

package io.github.brealorg.subshell.data.auth

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import io.github.brealorg.subshell.data.account.CustomFeedDeleteRequest
import io.github.brealorg.subshell.data.account.CustomFeedManageFailureKind
import io.github.brealorg.subshell.data.account.CustomFeedUpdateRequest
import io.github.brealorg.subshell.data.account.CustomFeedVisibility
import io.github.brealorg.subshell.data.auth.reddit.RedditOAuth
import io.github.brealorg.subshell.data.network.NetworkEndpoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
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
 * CUSTOMFEEDAUDIT01_A_SAVE_OR_DELETE_RECHECKS_THE_ACCOUNT_AT_DISPATCH_V1 (code review of custom
 * feeds, 2026-11-27): the reader switches accounts while the session for a save or a delete is
 * looked up; nothing goes out with the old account's token.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CustomFeedAudit01CreatorTest {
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
    private val account = authenticatedAccountId(OAuthProvider.REDDIT, configuration.clientMode, "t2me")
    private val session = StoredOAuthSession(
        provider = OAuthProvider.REDDIT,
        tokens = OAuthTokenSet(
            "access-stored",
            "refresh-1",
            "bearer",
            RedditOAuth.liveCustomFeedWriteScopes.joinToString(" "),
            Long.MAX_VALUE,
        ),
        identity = AuthAccountIdentity(providerAccountId = "t2me", username = "me"),
        clientMode = configuration.clientMode,
        clientIdFingerprint = configuration.clientIdFingerprint,
    )
    private val requests = mutableListOf<String>()

    private class IdentityCipher : AuthCipher {
        override fun encrypt(plaintext: ByteArray): ByteArray = plaintext
        override fun decrypt(envelope: ByteArray): ByteArray = envelope
        override fun deleteKey() = Unit
    }

    private val client = OkHttpClient.Builder().addInterceptor { chain ->
        requests += chain.request().method + " " + chain.request().url.encodedPath
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
            .code(200).message("OK")
            .body("{}".toResponseBody("application/json".toMediaType()))
            .build()
    }.build()

    /** The account is asked before the session lookup and again after it; the reader switched in between. */
    private fun creator(): ConfiguredCustomFeedCreator {
        var asked = 0
        val coordinator = AuthAccountSessionCoordinator(
            configuration = configuration,
            store = EncryptedAuthSessionStore(application, cipher = IdentityCipher()),
            tokenClient = OAuthTokenEndpointClient(
                callFactory = OkHttpClient.Builder().addInterceptor { error("no token endpoint in this test") }.build(),
                configuration = configuration,
                userAgent = "subshell-test/1.0",
            ),
            identityClient = OAuthAccountIdentityClient { error("no network in this test") },
            localFixtureUsernames = listOf("subshell"),
            storageDispatcher = Dispatchers.Unconfined,
        )
        return ConfiguredCustomFeedCreator(
            callFactory = client,
            endpoint = NetworkEndpoint.https("https://oauth.reddit.test/"),
            userAgent = "subshell-test",
            accountCoordinator = coordinator,
            requiredScopes = RedditOAuth.liveCustomFeedWriteScopes,
            ioDispatcher = Dispatchers.Unconfined,
            activeAccountStableId = { if (asked++ == 0) account else "reddit:other" },
        )
    }

    @Test
    fun aSaveAfterASwitchDuringTheSessionLookupSendsNothing() = runBlocking {
        val result = creator().update(
            CustomFeedUpdateRequest(account, "/user/me/m/dogs/", "Dogs", listOf("dogs"), CustomFeedVisibility.PRIVATE),
            session,
        )

        assertEquals(CustomFeedManageFailureKind.ACCOUNT_CHANGED, (result as? CustomFeedManageResult.Failed)?.kind)
        assertEquals(emptyList<String>(), requests)
    }

    @Test
    fun aDeleteAfterASwitchDuringTheSessionLookupSendsNothing() = runBlocking {
        val result = creator().delete(CustomFeedDeleteRequest(account, "/user/me/m/dogs/", "Dogs"), session)

        assertEquals(CustomFeedManageFailureKind.ACCOUNT_CHANGED, (result as? CustomFeedManageResult.Failed)?.kind)
        assertEquals(emptyList<String>(), requests)
    }
}

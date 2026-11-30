package io.github.brealorg.subshell.data.auth

import io.github.brealorg.subshell.data.auth.reddit.RedditOAuth
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ACCESS01: the read loaders' two gates (may this configuration go live,
 * does this session belong to it) moved into RedditLiveAccessGate.kt. These
 * pin the predecessor's truth table, so a later access route changes the
 * helpers knowingly, not by accident.
 */
class Access01LiveAccessGateTest {
    private fun configuration(
        mode: OAuthClientMode = OAuthClientMode.REDREADER_COMPATIBILITY,
        scopes: Set<String> = RedditOAuth.coreReadScopes,
        clientId: String = "client-a",
    ) = OAuthProviderConfiguration(
        provider = OAuthProvider.REDDIT,
        authorizationEndpoint = "https://example.test/authorize".toHttpUrl(),
        tokenEndpoint = "https://example.test/token".toHttpUrl(),
        revokeEndpoint = "https://example.test/revoke".toHttpUrl(),
        clientId = clientId,
        redirectUri = "subshell-auth-test://oauth/callback",
        scopes = scopes,
        permanentAccess = true,
        clientMode = mode,
    )

    private fun session(
        of: OAuthProviderConfiguration,
        mode: OAuthClientMode = of.clientMode,
        fingerprint: String = of.clientIdFingerprint,
        granted: Set<String> = of.scopes,
    ) = StoredOAuthSession(
        provider = OAuthProvider.REDDIT,
        tokens = OAuthTokenSet("access", "refresh", "bearer", granted.joinToString(" "), Long.MAX_VALUE),
        clientMode = mode,
        clientIdFingerprint = fingerprint,
    )

    @Test
    fun coreReadsGoLiveOnlyInCompatibilityModeWithExactlyTheCoreScopes() {
        assertTrue(configuration().isLiveCoreReadConfiguration())
        assertFalse(configuration(mode = OAuthClientMode.NATIVE_PRODUCTION).isLiveCoreReadConfiguration())
        assertFalse(configuration(scopes = RedditOAuth.coreReadScopes + "extra").isLiveCoreReadConfiguration())
        assertFalse(configuration(scopes = setOf("read")).isLiveCoreReadConfiguration())
    }

    @Test
    fun aRequiredScopeSetIsCoveredBySupersetsInCompatibilityModeOnly() {
        val wiki = RedditOAuth.liveCommunityWikiReadScopes
        assertTrue(configuration(scopes = wiki).isLiveConfigurationFor(wiki))
        assertTrue(configuration(scopes = wiki + "extra").isLiveConfigurationFor(wiki))
        assertFalse(configuration(scopes = setOf("read")).isLiveConfigurationFor(wiki + "extra"))
        assertFalse(
            configuration(mode = OAuthClientMode.NATIVE_PRODUCTION, scopes = wiki).isLiveConfigurationFor(wiki),
        )
    }

    @Test
    fun aSessionBelongsOnlyToTheModeAndClientItWasIssuedFor() {
        val config = configuration()
        assertTrue(session(config).belongsTo(config))
        assertFalse(session(config, mode = OAuthClientMode.NATIVE_PRODUCTION).belongsTo(config))
        assertFalse(session(config, fingerprint = configuration(clientId = "client-b").clientIdFingerprint).belongsTo(config))
    }

    @Test
    fun aSessionServesLiveReadsOnlyWhenItBelongsAndItsTokensGrantTheScopes() {
        val config = configuration()
        val core = RedditOAuth.coreReadScopes
        assertTrue(session(config).servesLiveReads(config, core))
        assertFalse(session(config, granted = setOf("identity")).servesLiveReads(config, core))
        assertFalse(session(config, mode = OAuthClientMode.NATIVE_PRODUCTION).servesLiveReads(config, core))
        assertFalse(session(config, fingerprint = "other").servesLiveReads(config, core))
    }
}

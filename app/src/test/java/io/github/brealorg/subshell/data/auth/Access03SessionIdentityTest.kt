package io.github.brealorg.subshell.data.auth

import io.github.brealorg.subshell.data.auth.reddit.RedditOAuth
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ACCESS03: which client a stored session was issued for is decided by one
 * rule, `StoredOAuthSession.belongsTo(configuration)`, instead of four
 * hand-written variants. These pin the rule, and show that it agrees with
 * every variant it replaced, so the change kept behaviour.
 */
class Access03SessionIdentityTest {
    private fun configuration(
        mode: OAuthClientMode = OAuthClientMode.REDREADER_COMPATIBILITY,
        clientId: String = "client-a",
    ) = OAuthProviderConfiguration(
        provider = OAuthProvider.REDDIT,
        authorizationEndpoint = "https://example.test/authorize".toHttpUrl(),
        tokenEndpoint = "https://example.test/token".toHttpUrl(),
        revokeEndpoint = "https://example.test/revoke".toHttpUrl(),
        clientId = clientId,
        redirectUri = "subshell-auth-test://oauth/callback",
        scopes = RedditOAuth.coreReadScopes,
        permanentAccess = true,
        clientMode = mode,
    )

    private fun session(
        mode: OAuthClientMode,
        fingerprint: String,
        granted: Set<String> = RedditOAuth.coreReadScopes,
    ) = StoredOAuthSession(
        provider = OAuthProvider.REDDIT,
        tokens = OAuthTokenSet("access", "refresh", "bearer", granted.joinToString(" "), Long.MAX_VALUE),
        clientMode = mode,
        clientIdFingerprint = fingerprint,
    )

    private val config = configuration()
    private val sessions = OAuthClientMode.entries.flatMap { mode ->
        listOf(
            config.clientIdFingerprint,
            configuration(clientId = "client-b").clientIdFingerprint,
            "",
            config.clientIdFingerprint.dropLast(1),
        ).map { fingerprint -> session(mode, fingerprint) }
    }

    @Test
    fun aSessionBelongsOnlyToTheProviderModeAndClientIdItWasIssuedFor() {
        assertTrue(session(config.clientMode, config.clientIdFingerprint).belongsTo(config))
        assertFalse(session(OAuthClientMode.NATIVE_PRODUCTION, config.clientIdFingerprint).belongsTo(config))
        assertFalse(session(config.clientMode, configuration(clientId = "client-b").clientIdFingerprint).belongsTo(config))
        assertFalse(session(config.clientMode, "").belongsTo(config))
    }

    @Test
    fun aConfigurationFingerprintIsNeverEmpty() {
        // The variants without an emptiness check relied on this.
        assertTrue(configuration(clientId = "x").clientIdFingerprint.isNotEmpty())
    }

    @Test
    fun theRuleAgreesWithEveryVariantItReplaced() {
        sessions.forEach { s ->
            val rule = s.belongsTo(config)
            // Loaders, online visibility, NSFW preferences (ACCESS01 belongsTo, ==).
            assertEquals(s.toString(), s.clientMode == config.clientMode && s.clientIdFingerprint == config.clientIdFingerprint, rule)
            assertEquals(
                s.toString(),
                s.provider == config.provider && s.clientMode == config.clientMode &&
                    s.clientIdFingerprint == config.clientIdFingerprint,
                rule,
            )
            // Inbox read, custom feed write (constant time, no emptiness check).
            assertEquals(
                s.toString(),
                s.clientMode == config.clientMode && constantTimeEquals(s.clientIdFingerprint, config.clientIdFingerprint),
                rule,
            )
        }
    }

    @Test
    fun matchesIsTheRuleAndTheConfiguredScopes() {
        val granted = session(config.clientMode, config.clientIdFingerprint)
        val missing = session(config.clientMode, config.clientIdFingerprint, granted = setOf("identity"))
        assertTrue(granted.matches(config))
        assertFalse(missing.matches(config))
        sessions.forEach { s -> assertEquals(s.toString(), s.belongsTo(config) && s.tokens.grants(config.scopes), s.matches(config)) }
    }
}

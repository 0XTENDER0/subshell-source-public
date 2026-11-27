package io.github.brealorg.subshell.data.auth

import io.github.brealorg.subshell.data.auth.reddit.RedditOAuth
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * ACCESS04: the reading classes and the live-access rules take a
 * RedditAccessProfile instead of the whole OAuth configuration. A profile
 * that is not an OAuth configuration (no endpoints, no Client ID) gets the
 * same answers as the configuration it describes.
 */
class Access04AccessProfileTest {
    private data class PlainProfile(
        override val provider: OAuthProvider,
        override val clientMode: OAuthClientMode,
        override val clientIdFingerprint: String,
        override val scopes: Set<String>,
    ) : RedditAccessProfile

    private fun configuration(mode: OAuthClientMode, scopes: Set<String>) = OAuthProviderConfiguration(
        provider = OAuthProvider.REDDIT,
        authorizationEndpoint = "https://example.test/authorize".toHttpUrl(),
        tokenEndpoint = "https://example.test/token".toHttpUrl(),
        revokeEndpoint = "https://example.test/revoke".toHttpUrl(),
        clientId = "client-a",
        redirectUri = "subshell-auth-test://oauth/callback",
        scopes = scopes,
        permanentAccess = true,
        clientMode = mode,
    )

    private fun OAuthProviderConfiguration.asPlainProfile() =
        PlainProfile(provider, clientMode, clientIdFingerprint, scopes)

    @Test
    fun aPlainProfileGetsTheSameLiveAccessAnswersAsItsConfiguration() {
        val wiki = RedditOAuth.liveCommunityWikiReadScopes
        val configurations = OAuthClientMode.entries.flatMap { mode ->
            listOf(RedditOAuth.coreReadScopes, wiki, setOf("read")).map { configuration(mode, it) }
        }
        val sessions = configurations.map { config ->
            StoredOAuthSession(
                provider = OAuthProvider.REDDIT,
                tokens = OAuthTokenSet("access", "refresh", "bearer", config.scopes.joinToString(" "), Long.MAX_VALUE),
                clientMode = config.clientMode,
                clientIdFingerprint = config.clientIdFingerprint,
            )
        }
        configurations.forEach { config ->
            val plain = config.asPlainProfile()
            val label = "${config.clientMode} ${config.scopes}"
            assertEquals(label, config.isLiveCoreReadConfiguration(), plain.isLiveCoreReadConfiguration())
            assertEquals(label, config.isLiveConfigurationFor(wiki), plain.isLiveConfigurationFor(wiki))
            sessions.forEach { session ->
                assertEquals(label, session.belongsTo(config), session.belongsTo(plain))
                assertEquals(
                    label,
                    session.servesLiveReads(config, RedditOAuth.coreReadScopes),
                    session.servesLiveReads(plain, RedditOAuth.coreReadScopes),
                )
            }
        }
    }

    @Test
    fun anOAuthConfigurationIsAProfileOfItself() {
        val config = configuration(OAuthClientMode.REDREADER_COMPATIBILITY, RedditOAuth.coreReadScopes)
        val profile: RedditAccessProfile = config
        assertEquals(config.provider, profile.provider)
        assertEquals(config.clientMode, profile.clientMode)
        assertEquals(config.clientIdFingerprint, profile.clientIdFingerprint)
        assertEquals(config.scopes, profile.scopes)
    }
}

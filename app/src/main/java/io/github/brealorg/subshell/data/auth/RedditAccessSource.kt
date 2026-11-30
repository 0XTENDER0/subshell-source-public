package io.github.brealorg.subshell.data.auth

// ACCESS02_THE_COORDINATOR_ASKS_AN_ACCESS_SOURCE_FOR_TOKENS_V1: the account
// coordinator used to build an OAuthSessionManager itself whenever it needed a
// token, and to judge stored sessions against the OAuth configuration. It now
// asks a RedditAccessSource, so another way to obtain access could be added
// without touching the coordinator's account bookkeeping
// (worklog/access-source/design.md). OAuth with the reader's own Client ID is
// the only source; sign-in, logout (revocation) and account identity stay
// OAuth-specific for now.
internal interface RedditAccessSource {
    /** Which client this source serves (provider, mode, Client ID fingerprint). */
    val profile: RedditAccessProfile

    /** The scopes a token is asked for when the caller names none. */
    val configuredScopes: Set<String>

    /**
     * The stored [session] is one this source issued and would still serve.
     * Reads only [session]: no refresh, no storage, no state change.
     */
    fun recognizes(session: StoredOAuthSession): Boolean

    /**
     * A usable token for the account's stored session, renewed when the
     * source can. The caller holds the account's lock and keeps the account
     * state; the source only answers.
     */
    suspend fun ensureAccessToken(
        accountStableId: String,
        requiredScopes: Set<String>,
    ): AuthSessionResult
}

/** The reader's own (installed-app) Client ID: what subshell has always used. */
internal class OAuthAccessSource(
    private val configuration: OAuthProviderConfiguration,
    private val store: EncryptedAuthSessionStore,
    private val tokenClient: OAuthTokenEndpointClient,
    private val clock: AuthClock = SystemAuthClock,
    private val refreshSkewMs: Long = OAuthSessionManager.DEFAULT_REFRESH_SKEW_MS,
) : RedditAccessSource {
    override val profile: RedditAccessProfile
        get() = configuration

    override val configuredScopes: Set<String>
        get() = configuration.scopes

    override fun recognizes(session: StoredOAuthSession): Boolean =
        session.matches(configuration)

    override suspend fun ensureAccessToken(
        accountStableId: String,
        requiredScopes: Set<String>,
    ): AuthSessionResult = OAuthSessionManager(
        configuration = configuration,
        store = store,
        tokenClient = tokenClient,
        clock = clock,
        refreshSkewMs = refreshSkewMs,
        sessionKey = accountStableId,
    ).ensureValidAccessToken(requiredScopes)
}

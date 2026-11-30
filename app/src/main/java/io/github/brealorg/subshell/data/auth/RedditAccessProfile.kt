package io.github.brealorg.subshell.data.auth

// ACCESS04_READERS_SEE_AN_ACCESS_PROFILE_NOT_THE_OAUTH_CONFIGURATION_V1: the
// read loaders, the custom-feed reader, profile comments and the settings
// services only need to know which client they serve and with which scopes.
// They used to take the whole OAuth configuration (endpoints, Client ID,
// redirect URI). Now they take this profile, so another access route can
// describe itself without pretending to be an OAuth client. Classes that run
// OAuth flows (sign-in, capability authorization, token endpoint) keep
// OAuthProviderConfiguration, which is a profile too.
internal interface RedditAccessProfile {
    val provider: OAuthProvider
    val clientMode: OAuthClientMode

    /** Which client a stored session must have been issued for. */
    val clientIdFingerprint: String

    /** The scopes this profile reads with. */
    val scopes: Set<String>
}

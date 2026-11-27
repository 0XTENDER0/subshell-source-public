package io.github.brealorg.subshell.data.auth

import io.github.brealorg.subshell.data.auth.reddit.RedditOAuth

// ACCESS01_ONE_PLACE_DECIDES_WHETHER_A_READ_GOES_LIVE_V1: the read loaders
// asked the same two questions in their own words: is this client
// configuration one that may go live, and does this session belong to it?
// Both answers live here, so a future access route changes one file rather
// than every loader (worklog/access-source/design.md). Behaviour is the
// predecessor's, site by site.

/** Live core reads: compatibility mode with exactly the core read scopes. */
internal fun RedditAccessProfile.isLiveCoreReadConfiguration(): Boolean =
    clientMode == OAuthClientMode.REDREADER_COMPATIBILITY &&
        scopes == RedditOAuth.coreReadScopes

/** Live reads needing [required]: compatibility mode whose scopes cover them. */
internal fun RedditAccessProfile.isLiveConfigurationFor(required: Set<String>): Boolean =
    clientMode == OAuthClientMode.REDREADER_COMPATIBILITY &&
        scopes.containsAll(required)

/**
 * The session was issued for this configuration's provider, client mode and
 * Client ID.
 *
 * ACCESS03_ONE_RULE_SAYS_WHICH_CLIENT_A_SESSION_WAS_ISSUED_FOR_V1: the
 * coordinator, the capability classes, the custom-feed reader, the settings
 * services and the loaders each wrote this check in their own way (with or
 * without the provider, `==` or constant time, with or without an emptiness
 * check). They all agree, because the provider has one value and a
 * configuration's fingerprint is never empty (SHA-256 of a non-blank Client
 * ID). This is the rule for a stored session against a configuration: it
 * compares in constant time, and an empty stored fingerprint never matches.
 *
 * AUTHAUDIT09: it is not the only identity check. These still compare
 * inline, on other kinds of record: the pending authorization and callback
 * checks (`OAuthSessionManager.completePendingCallback`,
 * `ConfiguredAuthCapabilityAuthorizer.matchesConfiguration`, which also
 * compare scope fingerprints, owner and context), the coordinator's
 * session-against-session check in `replaceAuthenticatedSessionForCapability`,
 * and `preferredCustomFeedReadSession` (explicit arguments). A change to
 * which client a session may belong to must change those too.
 */
internal fun StoredOAuthSession.belongsTo(configuration: RedditAccessProfile): Boolean =
    provider == configuration.provider &&
        clientMode == configuration.clientMode &&
        clientIdFingerprint.isNotEmpty() &&
        constantTimeEquals(clientIdFingerprint, configuration.clientIdFingerprint)

/** [belongsTo] and the session's tokens grant [required]. */
internal fun StoredOAuthSession.servesLiveReads(
    configuration: RedditAccessProfile,
    required: Set<String>,
): Boolean = belongsTo(configuration) && tokens.grants(required)

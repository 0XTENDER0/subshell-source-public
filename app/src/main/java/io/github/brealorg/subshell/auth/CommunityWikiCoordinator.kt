package io.github.brealorg.subshell.auth

import io.github.brealorg.subshell.data.account.RedditCommunityWikiUiFailureKind
import io.github.brealorg.subshell.data.account.RedditCommunityWikiUiState
import io.github.brealorg.subshell.data.auth.AuthBrowserLaunchResult
import io.github.brealorg.subshell.data.auth.AuthCapabilityAuthorizationFailureKind
import io.github.brealorg.subshell.data.auth.AuthCapabilityAuthorizationOwner
import io.github.brealorg.subshell.data.auth.authorizationContextKeyFits
import io.github.brealorg.subshell.data.auth.AuthCapabilityAuthorizationResult
import io.github.brealorg.subshell.data.auth.AuthContextualCapabilityAuthorizer
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditCommunityWikiFailureKind
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditCommunityWikiLoader
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditCommunityWikiResult
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditCommunityWikiTarget
import io.github.brealorg.subshell.data.auth.OAuthClientMode
import io.github.brealorg.subshell.data.auth.communityWikiAuthorizationContextKey
import io.github.brealorg.subshell.data.auth.communityWikiCommunityFromAuthorizationContextKey
import kotlin.coroutines.cancellation.CancellationException
import io.github.brealorg.subshell.data.normalizeRedditCommunityName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import io.github.brealorg.subshell.data.auth.AUTH_CALLBACK_CANCELLED_TOKEN

// SUBSHELL_COMMUNITYWIKI01_COORDINATOR_V1
/**
 * Community wiki reads (index and page) and the contextual read
 * authorization they may need: begin, browser-launch failure, and the
 * callback completion/resume the ViewModel's routing dispatches for
 * [AuthCapabilityAuthorizationOwner.COMMUNITY_WIKI_READ]. Moved verbatim
 * out of AuthConnectViewModel; the ViewModel keeps one-line forwarders.
 */
internal class CommunityWikiCoordinator(
    private val wikiLoader: AuthenticatedRedditCommunityWikiLoader?,
    private val wikiAuthorizer: AuthContextualCapabilityAuthorizer?,
    private val wikiClientMode: OAuthClientMode?,
    private val activeAuthenticatedAccountStableId: () -> String?,
    private val scope: CoroutineScope,
    // WIKIAUDIT01_A_WIKI_PAGE_IS_READ_AGAIN_AFTER_TEN_MINUTES_V1: a monotonic clock in milliseconds.
    private val nowMillis: () -> Long = { System.nanoTime() / 1_000_000L },
) {
    // When each index or page shown was read from Reddit, by account and request key. A loaded
    // index or page was reused for the rest of the process; the wiki has no pull-to-refresh, so a
    // page edited meanwhile stayed old until the process died. Older than ten minutes, it is read
    // again when asked for.
    private val loadedAtMillis = mutableMapOf<String, Long>()

    private fun loadedKey(account: String, target: AuthenticatedRedditCommunityWikiTarget) =
        account + "|" + target.requestKey

    private fun readRecently(account: String, target: AuthenticatedRedditCommunityWikiTarget): Boolean {
        val loadedAt = loadedAtMillis[loadedKey(account, target)] ?: return false
        return nowMillis() - loadedAt < COMMUNITY_WIKI_FRESH_MILLIS
    }

    private val _redditCommunityWikiUiState =
        MutableStateFlow(RedditCommunityWikiUiState())
    private var redditCommunityWikiJob: Job? = null

    val redditCommunityWikiUiState:
        StateFlow<RedditCommunityWikiUiState> =
        _redditCommunityWikiUiState.asStateFlow()

    fun loadRedditCommunityWikiIndex(
        accountStableId: String,
        rawCommunityName: String,
        forceRefresh: Boolean = false,
    ) {
        val target = try {
            AuthenticatedRedditCommunityWikiTarget.index(rawCommunityName)
        } catch (_: IllegalArgumentException) {
            redditCommunityWikiJob?.cancel()
            _redditCommunityWikiUiState.value = RedditCommunityWikiUiState(
                accountStableId = accountStableId.trim().takeIf(String::isNotEmpty),
                communityName = runCatching { normalizeRedditCommunityName(rawCommunityName) }.getOrNull(),
                failureKind = RedditCommunityWikiUiFailureKind.PROTOCOL,
            )
            return
        }
        loadRedditCommunityWiki(
            accountStableId = accountStableId,
            target = target,
            forceRefresh = forceRefresh,
        )
    }
    fun loadRedditCommunityWikiPage(
        accountStableId: String,
        rawCommunityName: String,
        rawPagePath: String,
        forceRefresh: Boolean = false,
    ) {
        val target = try {
            AuthenticatedRedditCommunityWikiTarget.page(
                rawCommunityName = rawCommunityName,
                rawPagePath = rawPagePath,
            )
        } catch (_: IllegalArgumentException) {
            // WIKIAUDIT01_AN_INVALID_PAGE_LINK_SAYS_SO_V1: the
            // failure belongs to this account and community (it was written onto whatever state was
            // current, which the wiki asking for this page never matched: a spinner for good).
            redditCommunityWikiJob?.cancel()
            val community = runCatching { normalizeRedditCommunityName(rawCommunityName) }.getOrNull()
            _redditCommunityWikiUiState.value = RedditCommunityWikiUiState(
                accountStableId = accountStableId.trim().takeIf(String::isNotEmpty),
                communityName = community,
                failureKind = RedditCommunityWikiUiFailureKind.PROTOCOL,
                failureRetryable = false,
            )
            return
        }
        loadRedditCommunityWiki(
            accountStableId = accountStableId,
            target = target,
            forceRefresh = forceRefresh,
        )
    }
    // LOW9_WIKI_AUTHORIZATION_RELOADS_WHAT_WAS_ASKED_V1 (OCB-411): the last
    // index or page asked for; after authorization that target is reloaded,
    // not always the index (which dropped a page opened from a wiki link).
    private var lastRequestedWikiTarget: Pair<String, AuthenticatedRedditCommunityWikiTarget>? = null

    private fun loadRedditCommunityWiki(
        accountStableId: String,
        target: AuthenticatedRedditCommunityWikiTarget,
        forceRefresh: Boolean,
    ) {
        val account = accountStableId.trim()
        if (account.isNotEmpty()) lastRequestedWikiTarget = account to target
        if (account.isEmpty()) {
            _redditCommunityWikiUiState.value = RedditCommunityWikiUiState(
                failureKind = RedditCommunityWikiUiFailureKind.CLIENT_CONFIGURATION,
                failureDetails = configurationFailureDetails(),
            )
            return
        }

        val current = _redditCommunityWikiUiState.value
        val matches = current.matches(account, target.communityName)
        val alreadyLoaded = if (target.pagePath == null) {
            current.index != null
        } else {
            current.page?.path == target.pagePath
        }

        if (matches && current.loadingRequestKey == target.requestKey) {
            return
        }
        if (matches && alreadyLoaded && !forceRefresh && readRecently(account, target)) {
            if (target.pagePath == null) {
                _redditCommunityWikiUiState.value = current.copy(
                    page = null,
                    loading = false,
                    loadingRequestKey = null,
                    failureKind = null,
                    failureRetryable = false,
                    failureDetails = null,
                    failureHttpStatusCode = null,
                )
            }
            return
        }

        val loader = wikiLoader
        if (loader == null) {
            _redditCommunityWikiUiState.value = RedditCommunityWikiUiState(
                accountStableId = account,
                communityName = target.communityName,
                failureKind = RedditCommunityWikiUiFailureKind.CLIENT_CONFIGURATION,
                failureDetails = configurationFailureDetails(),
            )
            return
        }

        redditCommunityWikiJob?.cancel()
        val previous = current.takeIf {
            it.matches(account, target.communityName)
        }
        _redditCommunityWikiUiState.value = RedditCommunityWikiUiState(
            accountStableId = account,
            communityName = target.communityName,
            index = previous?.index,
            page = previous?.page?.takeIf { page ->
                target.pagePath != null && page.path == target.pagePath
            },
            loading = true,
            loadingRequestKey = target.requestKey,
            authorizing = previous?.authorizing == true,
            authorizationRequired = false,
            contentRevision = previous?.contentRevision ?: 0L,
        )

        redditCommunityWikiJob = scope.launch {
            val result = try {
                loader.load(account, target)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                AuthenticatedRedditCommunityWikiResult.Failed(
                    kind = AuthenticatedRedditCommunityWikiFailureKind.TRANSPORT,
                    retryable = true,
                )
            }

            val latest = _redditCommunityWikiUiState.value
            if (
                !latest.matches(account, target.communityName) ||
                latest.loadingRequestKey != target.requestKey
            ) {
                return@launch
            }

            _redditCommunityWikiUiState.value = when (result) {
                is AuthenticatedRedditCommunityWikiResult.IndexLoaded -> {
                    loadedAtMillis[loadedKey(account, target)] = nowMillis()
                    latest.copy(
                        index = result.index,
                        page = null,
                        loading = false,
                        loadingRequestKey = null,
                        authorizing = false,
                        authorizationRequired = false,
                        failureKind = null,
                        failureRetryable = false,
                        failureDetails = null,
                        failureHttpStatusCode = null,
                        contentRevision = latest.contentRevision + 1L,
                    )
                }

                is AuthenticatedRedditCommunityWikiResult.PageLoaded -> {
                    loadedAtMillis[loadedKey(account, target)] = nowMillis()
                    latest.copy(
                        page = result.page,
                        loading = false,
                        loadingRequestKey = null,
                        authorizing = false,
                        authorizationRequired = false,
                        failureKind = null,
                        failureRetryable = false,
                        failureDetails = null,
                        failureHttpStatusCode = null,
                        contentRevision = latest.contentRevision + 1L,
                    )
                }

                AuthenticatedRedditCommunityWikiResult.AuthorizationRequired ->
                    latest.copy(
                        loading = false,
                        loadingRequestKey = null,
                        authorizing = false,
                        authorizationRequired = true,
                        failureKind = null,
                        failureRetryable = false,
                        failureDetails = null,
                        failureHttpStatusCode = null,
                        contentRevision = latest.contentRevision + 1L,
                    )

                is AuthenticatedRedditCommunityWikiResult.Failed ->
                    latest.copy(
                        loading = false,
                        loadingRequestKey = null,
                        authorizing = false,
                        failureKind = result.kind.toCommunityWikiUiFailureKind(),
                        failureRetryable = result.retryable,
                        failureDetails = result.details,
                        failureHttpStatusCode =
                            result.details?.httpStatusCode ?: result.httpStatusCode,
                        contentRevision = latest.contentRevision + 1L,
                    )
            }
        }
    }
    suspend fun beginRedditCommunityWikiAuthorization(
        accountStableId: String,
        rawCommunityName: String,
    ): AuthBrowserLaunchResult {
        val account = accountStableId.trim()
        val target = runCatching {
            AuthenticatedRedditCommunityWikiTarget.index(rawCommunityName)
        }.getOrNull()
        val authorizer = wikiAuthorizer
        val clientMode = wikiClientMode

        if (
            account.isEmpty() ||
            target == null ||
            authorizer == null ||
            clientMode == null
        ) {
            _redditCommunityWikiUiState.value = RedditCommunityWikiUiState(
                accountStableId = account.takeIf(String::isNotEmpty),
                communityName = target?.communityName,
                authorizationRequired = true,
                failureKind = RedditCommunityWikiUiFailureKind.CLIENT_CONFIGURATION,
                failureDetails = configurationFailureDetails(),
            )
            return AuthBrowserLaunchResult.NotStarted
        }

        if (activeAuthenticatedAccountStableId() != account) {
            _redditCommunityWikiUiState.value = RedditCommunityWikiUiState(
                accountStableId = account,
                communityName = target.communityName,
                authorizationRequired = true,
                failureKind = RedditCommunityWikiUiFailureKind.SESSION,
            )
            return AuthBrowserLaunchResult.NotStarted
        }

        val contextKey = communityWikiAuthorizationContextKey(target.communityName)
        if (!authorizationContextKeyFits(contextKey)) {
            // AUTHKEY01 (OCB-605): no authorization can be stored for this name.
            _redditCommunityWikiUiState.value = RedditCommunityWikiUiState(
                accountStableId = account,
                communityName = target.communityName,
                authorizationRequired = true,
                failureKind = RedditCommunityWikiUiFailureKind.UNAVAILABLE,
            )
            return AuthBrowserLaunchResult.NotStarted
        }
        val current = _redditCommunityWikiUiState.value
            .takeIf { it.matches(account, target.communityName) }
            ?: RedditCommunityWikiUiState(
                accountStableId = account,
                communityName = target.communityName,
            )

        _redditCommunityWikiUiState.value = current.copy(
            authorizing = true,
            authorizationRequired = true,
            failureKind = null,
            failureRetryable = false,
            failureDetails = null,
            failureHttpStatusCode = null,
        )

        return try {
            AuthBrowserLaunchResult.Ready(
                authorizationUrl = authorizer.beginAuthorization(
                    accountStableId = account,
                    owner = AuthCapabilityAuthorizationOwner.COMMUNITY_WIKI_READ,
                    contextKey = contextKey,
                ),
                clientMode = clientMode,
            )
        } catch (cancelled: CancellationException) {
            // WIKIAUDIT01_A_CANCELLED_AUTHORIZATION_START_IS_RETHROWN_V1: nothing is left waiting and
            // no session failure is shown.
            runCatching {
                authorizer.cancelPendingAuthorization(
                    owner = AuthCapabilityAuthorizationOwner.COMMUNITY_WIKI_READ,
                    contextKey = contextKey,
                )
            }
            _redditCommunityWikiUiState.value =
                _redditCommunityWikiUiState.value.copy(authorizing = false, authorizationRequired = true)
            throw cancelled
        } catch (_: Exception) {
            runCatching {
                authorizer.cancelPendingAuthorization(
                    owner = AuthCapabilityAuthorizationOwner.COMMUNITY_WIKI_READ,
                    contextKey = contextKey,
                )
            }
            _redditCommunityWikiUiState.value =
                _redditCommunityWikiUiState.value.copy(
                    authorizing = false,
                    authorizationRequired = true,
                    failureKind = RedditCommunityWikiUiFailureKind.SESSION,
                    failureRetryable = true,
                )
            AuthBrowserLaunchResult.NotStarted
        }
    }
    fun redditCommunityWikiAuthorizationBrowserLaunchFailed() {
        val current = _redditCommunityWikiUiState.value
        val community = current.communityName ?: return
        val contextKey = runCatching {
            communityWikiAuthorizationContextKey(community)
        }.getOrNull()

        if (contextKey != null) {
            wikiAuthorizer?.cancelPendingAuthorization(
                owner = AuthCapabilityAuthorizationOwner.COMMUNITY_WIKI_READ,
                contextKey = contextKey,
            )
        }

        _redditCommunityWikiUiState.value = current.copy(
            authorizing = false,
            authorizationRequired = true,
            failureKind = RedditCommunityWikiUiFailureKind.SESSION,
            failureRetryable = true,
        )
    }
    suspend fun completeCommunityWikiAuthorization(
        resultToken: String,
        contextKey: String?,
    ) {
        val authorizer = wikiAuthorizer ?: return
        val community = communityWikiCommunityFromAuthorizationContextKey(contextKey)

        if (community == null) {
            authorizer.cancelPendingAuthorization(
                owner = AuthCapabilityAuthorizationOwner.COMMUNITY_WIKI_READ,
                contextKey = contextKey,
            )
            return
        }

        val account = activeAuthenticatedAccountStableId()
        if (account == null) {
            authorizer.cancelPendingAuthorization(
                owner = AuthCapabilityAuthorizationOwner.COMMUNITY_WIKI_READ,
                contextKey = contextKey,
            )
            return
        }

        // WIKIAUDIT01_AN_AUTHORIZATION_LEAVES_ANOTHER_COMMUNITYS_WIKI_ALONE_V1: while another
        // community's wiki is shown, this authorization settles without touching its state
        // (it took over r/b's wiki: a spinner for good, or the authorize card over a loaded page).
        val elsewhere = showsAnotherCommunity(account, community)
        val current = _redditCommunityWikiUiState.value
            .takeIf { it.matches(account, community) }
            ?: RedditCommunityWikiUiState(
                accountStableId = account,
                communityName = community,
                authorizationRequired = true,
            )

        if (resultToken == AUTH_CALLBACK_CANCELLED_TOKEN) {
            authorizer.cancelPendingAuthorization(
                owner = AuthCapabilityAuthorizationOwner.COMMUNITY_WIKI_READ,
                contextKey = contextKey,
            )
            if (!elsewhere) _redditCommunityWikiUiState.value = current.copy(
                authorizing = false,
                authorizationRequired = true,
                failureKind = null,
                failureRetryable = false,
            )
            return
        }

        if (
            !authorizer.hasStoredCallback(
                owner = AuthCapabilityAuthorizationOwner.COMMUNITY_WIKI_READ,
                contextKey = contextKey,
            )
        ) {
            authorizer.cancelPendingAuthorization(
                owner = AuthCapabilityAuthorizationOwner.COMMUNITY_WIKI_READ,
                contextKey = contextKey,
            )
            if (!elsewhere) _redditCommunityWikiUiState.value = current.copy(
                authorizing = false,
                authorizationRequired = true,
                failureKind = RedditCommunityWikiUiFailureKind.SESSION,
                failureRetryable = true,
            )
            return
        }

        if (!elsewhere) _redditCommunityWikiUiState.value = current.copy(
            authorizing = true,
            authorizationRequired = true,
            failureKind = null,
            failureRetryable = false,
        )

        val result = try {
            authorizer.completePendingAuthorization(
                owner = AuthCapabilityAuthorizationOwner.COMMUNITY_WIKI_READ,
                contextKey = contextKey,
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            AuthCapabilityAuthorizationResult.Failed(
                kind = AuthCapabilityAuthorizationFailureKind.CALLBACK,
                retryable = true,
            )
        }

        when (result) {
            is AuthCapabilityAuthorizationResult.Upgraded -> {
                if (
                    result.owner != AuthCapabilityAuthorizationOwner.COMMUNITY_WIKI_READ ||
                    result.accountStableId != account ||
                    activeAuthenticatedAccountStableId() != account
                ) {
                    if (!elsewhere) _redditCommunityWikiUiState.value =
                        _redditCommunityWikiUiState.value.copy(
                            authorizing = false,
                            authorizationRequired = true,
                            failureKind = RedditCommunityWikiUiFailureKind.SESSION,
                            failureRetryable = false,
                        )
                    return
                }

                if (!elsewhere) _redditCommunityWikiUiState.value =
                    _redditCommunityWikiUiState.value.copy(
                        authorizing = false,
                        authorizationRequired = false,
                        failureKind = null,
                        failureRetryable = false,
                    )

                val asked = lastRequestedWikiTarget
                    ?.takeIf { (askedAccount, target) ->
                        askedAccount == account &&
                            target.communityName.equals(community, ignoreCase = true) &&
                            !target.isIndex
                    }
                    ?.second
                // Shown elsewhere: the wiki asked for loads with the new grant when it is opened again.
                if (elsewhere) return
                if (asked != null) {
                    loadRedditCommunityWiki(
                        accountStableId = account,
                        target = asked,
                        forceRefresh = true,
                    )
                } else {
                    loadRedditCommunityWikiIndex(
                        accountStableId = account,
                        rawCommunityName = community,
                        forceRefresh = true,
                    )
                }
            }

            is AuthCapabilityAuthorizationResult.Failed -> {
                if (!elsewhere) _redditCommunityWikiUiState.value =
                    _redditCommunityWikiUiState.value.copy(
                        authorizing = false,
                        authorizationRequired = true,
                        failureKind = RedditCommunityWikiUiFailureKind.SESSION,
                        failureRetryable = result.retryable,
                    )
            }
        }
    }
    suspend fun resumeCommunityWikiAuthorization(
        contextKey: String?,
    ): Boolean {
        val authorizer = wikiAuthorizer ?: return false
        val community =
            communityWikiCommunityFromAuthorizationContextKey(contextKey)
                ?: return false
        val account = activeAuthenticatedAccountStableId() ?: return false

        return when {
            authorizer.hasStoredCallback(
                owner = AuthCapabilityAuthorizationOwner.COMMUNITY_WIKI_READ,
                contextKey = contextKey,
            ) -> {
                completeCommunityWikiAuthorization(
                    resultToken = "stored",
                    contextKey = contextKey,
                )
                true
            }

            authorizer.hasPendingAuthorization(
                owner = AuthCapabilityAuthorizationOwner.COMMUNITY_WIKI_READ,
                contextKey = contextKey,
            ) -> {
                if (showsAnotherCommunity(account, community)) return true
                val current = _redditCommunityWikiUiState.value
                    .takeIf { it.matches(account, community) }
                    ?: RedditCommunityWikiUiState(
                        accountStableId = account,
                        communityName = community,
                    )
                _redditCommunityWikiUiState.value = current.copy(
                    authorizing = true,
                    authorizationRequired = true,
                    failureKind = null,
                    failureRetryable = false,
                )
                true
            }

            else -> false
        }
    }

    private fun showsAnotherCommunity(account: String, community: String): Boolean {
        val current = _redditCommunityWikiUiState.value
        return current.communityName != null && !current.matches(account, community)
    }
}

private const val COMMUNITY_WIKI_FRESH_MILLIS = 10L * 60L * 1_000L

private fun AuthenticatedRedditCommunityWikiFailureKind.toCommunityWikiUiFailureKind():
    RedditCommunityWikiUiFailureKind = when (this) {
    AuthenticatedRedditCommunityWikiFailureKind.CLIENT_CONFIGURATION ->
        RedditCommunityWikiUiFailureKind.CLIENT_CONFIGURATION
    AuthenticatedRedditCommunityWikiFailureKind.SESSION ->
        RedditCommunityWikiUiFailureKind.SESSION
    AuthenticatedRedditCommunityWikiFailureKind.HTTP ->
        RedditCommunityWikiUiFailureKind.HTTP
    AuthenticatedRedditCommunityWikiFailureKind.TRANSPORT ->
        RedditCommunityWikiUiFailureKind.TRANSPORT
    AuthenticatedRedditCommunityWikiFailureKind.PROTOCOL ->
        RedditCommunityWikiUiFailureKind.PROTOCOL
    AuthenticatedRedditCommunityWikiFailureKind.UNAVAILABLE ->
        RedditCommunityWikiUiFailureKind.UNAVAILABLE
}

package io.github.brealorg.subshell.data.auth.reddit

import io.github.brealorg.subshell.data.auth.AuthSessionResult
import io.github.brealorg.subshell.data.auth.OAuthEndpointResult
import io.github.brealorg.subshell.data.auth.StoredOAuthSession
import io.github.brealorg.subshell.data.auth.toFailureDetails
import io.github.brealorg.subshell.data.error.FailureDetails

/**
 * PROFILEAUDIT01_ONE_SESSION_MAPPING_FOR_HISTORY_READS_V1: what a profile history read (comments,
 * a comment's post, upvoted/downvoted/hidden posts) does with the sign-in it asked for. It was
 * written out four times and the copies drifted: the post history dropped Reddit's status and
 * reason when a token refresh was refused (ISSUE32_REFUSED_READS_CARRY_THEIR_DETAILS_V1).
 */
internal sealed interface HistoryReadSession {
    data class Ready(val session: StoredOAuthSession) : HistoryReadSession

    data object AuthorizationRequired : HistoryReadSession

    /** [storage]: the stored sign-in could not be read; otherwise the session failed. */
    data class Failed(
        val storage: Boolean,
        val retryable: Boolean,
        val details: FailureDetails?,
    ) : HistoryReadSession
}

internal fun AuthSessionResult.historyReadSession(): HistoryReadSession = when (this) {
    is AuthSessionResult.Authenticated -> HistoryReadSession.Ready(session)
    AuthSessionResult.ReauthenticationRequired -> HistoryReadSession.AuthorizationRequired
    is AuthSessionResult.EndpointFailure -> HistoryReadSession.Failed(
        storage = false,
        retryable = result.historyReadRetryable(),
        details = result.toFailureDetails(),
    )
    AuthSessionResult.StorageFailure -> HistoryReadSession.Failed(storage = true, retryable = true, details = null)
    AuthSessionResult.NoPendingCallback,
    AuthSessionResult.ClientConfigurationMismatch,
    is AuthSessionResult.AuthorizationDenied,
    -> HistoryReadSession.Failed(storage = false, retryable = false, details = null)
}

internal fun OAuthEndpointResult<*>.historyReadRetryable(): Boolean = when (this) {
    is OAuthEndpointResult.HttpFailure -> retryable
    is OAuthEndpointResult.TransportFailure -> retryable
    is OAuthEndpointResult.ProtocolFailure -> false
    is OAuthEndpointResult.Success -> false
}

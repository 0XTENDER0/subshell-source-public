package io.github.brealorg.subshell.data.auth.reddit

import io.github.brealorg.subshell.data.account.ModeratorPermissionUpdateFailureKind
import io.github.brealorg.subshell.data.account.RedditModeratorPermissionUpdateRequest
import io.github.brealorg.subshell.data.account.normalized
import io.github.brealorg.subshell.data.auth.AuthCommentWriteCapability
import io.github.brealorg.subshell.data.auth.AuthSessionResult
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditModeratorPermissionUpdateResult
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditModeratorPermissionWriter
import io.github.brealorg.subshell.data.network.NetworkEndpoint
import io.github.brealorg.subshell.data.network.SubshellHttpClient
import io.github.brealorg.subshell.data.network.SubshellNetworkJson
import io.github.brealorg.subshell.data.network.reddit.RedditModeratorPermissionNetworkDataSource
import io.github.brealorg.subshell.data.network.reddit.RedditModeratorPermissionNetworkResult
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import okhttp3.Call

// MODERATION02A5A6_OWNER_BOUND_NONRETRYING_PERMISSION_WRITER_V1
internal class RedditModeratorPermissionWriter(
    private val capability: AuthCommentWriteCapability,
    private val callFactory: Call.Factory,
    private val endpoint: NetworkEndpoint,
    private val userAgent: String,
    private val activeAccountStableId: () -> String?,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : AuthenticatedRedditModeratorPermissionWriter {
    private val mutationMutex = Mutex()

    override suspend fun update(
        request: RedditModeratorPermissionUpdateRequest,
    ): AuthenticatedRedditModeratorPermissionUpdateResult = withContext(ioDispatcher) {
        if (!mutationMutex.tryLock()) {
            return@withContext failed(ModeratorPermissionUpdateFailureKind.ALREADY_MUTATING)
        }
        try {
            val normalized = try {
                request.normalized()
            } catch (_: IllegalArgumentException) {
                return@withContext failed(ModeratorPermissionUpdateFailureKind.VALIDATION)
            }
            if (activeAccountStableId()?.trim() != normalized.accountStableId) {
                return@withContext failed(ModeratorPermissionUpdateFailureKind.ACCOUNT_CHANGED)
            }

            val session = when (
                val authorization = capability.ensureAuthorized(normalized.accountStableId)
            ) {
                is AuthSessionResult.Authenticated -> authorization.session
                // MODAUDIT01_AN_EXPIRED_GRANT_ASKS_TO_AUTHORIZE_V1 (code review 2026-11-24): as the mod
                // log (LOW1) and the queue actions do; it showed a session error with no Authorize.
                is AuthSessionResult.AuthorizationDenied,
                AuthSessionResult.ReauthenticationRequired,
                -> return@withContext AuthenticatedRedditModeratorPermissionUpdateResult.AuthorizationRequired
                AuthSessionResult.StorageFailure,
                AuthSessionResult.NoPendingCallback,
                -> return@withContext failed(ModeratorPermissionUpdateFailureKind.SESSION)
                AuthSessionResult.ClientConfigurationMismatch ->
                    return@withContext failed(ModeratorPermissionUpdateFailureKind.CLIENT_CONFIGURATION)
                is AuthSessionResult.EndpointFailure ->
                    return@withContext failed(ModeratorPermissionUpdateFailureKind.SESSION)
            }
            if (activeAccountStableId()?.trim() != normalized.accountStableId) {
                return@withContext failed(ModeratorPermissionUpdateFailureKind.ACCOUNT_CHANGED)
            }

            val client = SubshellHttpClient(
                callFactory = callFactory,
                endpoint = endpoint,
                json = SubshellNetworkJson.providerJson,
                userAgent = userAgent,
                bearerTokenProvider = capability.bearerTokenProvider(session.tokens.accessToken),
            )
            val result = try {
                RedditModeratorPermissionNetworkDataSource(client).update(normalized)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                RedditModeratorPermissionNetworkResult.Failed(
                    ModeratorPermissionUpdateFailureKind.OUTCOME_UNKNOWN,
                )
            }
            when (result) {
                RedditModeratorPermissionNetworkResult.Acknowledged ->
                    AuthenticatedRedditModeratorPermissionUpdateResult.Acknowledged
                is RedditModeratorPermissionNetworkResult.Failed ->
                    AuthenticatedRedditModeratorPermissionUpdateResult.Failed(
                        kind = result.kind,
                        httpStatusCode = result.httpStatusCode,
                        failureDetails = result.failureDetails,
                    )
            }
        } finally {
            mutationMutex.unlock()
        }
    }

    private fun failed(kind: ModeratorPermissionUpdateFailureKind) =
        AuthenticatedRedditModeratorPermissionUpdateResult.Failed(kind = kind)
}

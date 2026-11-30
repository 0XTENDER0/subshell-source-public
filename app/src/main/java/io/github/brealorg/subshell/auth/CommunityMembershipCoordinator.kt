package io.github.brealorg.subshell.auth

import io.github.brealorg.subshell.data.account.CommunityMembershipAction
import io.github.brealorg.subshell.data.account.CommunityMembershipFailureKind
import io.github.brealorg.subshell.data.account.CommunityMembershipPhase
import io.github.brealorg.subshell.data.account.CommunityMembershipRequest
import io.github.brealorg.subshell.data.account.CommunityMembershipUiState
import io.github.brealorg.subshell.data.account.NOT_CHECKED_MEMBERSHIP_MESSAGE
import io.github.brealorg.subshell.data.account.normalizedCommunityMembershipRequest
import io.github.brealorg.subshell.data.account.normalizeCommunityMembershipName
import io.github.brealorg.subshell.data.account.stateFor
import io.github.brealorg.subshell.data.auth.AuthBrowserLaunchResult
import io.github.brealorg.subshell.data.auth.AuthCustomFeedWriteCapability
import io.github.brealorg.subshell.data.auth.AuthCustomFeedWriteCapabilityFailureKind
import io.github.brealorg.subshell.data.auth.AuthCustomFeedWriteCapabilityResult
import io.github.brealorg.subshell.data.auth.OAuthClientMode
import io.github.brealorg.subshell.data.auth.reddit.AuthenticatedCommunityMembershipResult
import io.github.brealorg.subshell.data.auth.reddit.AuthenticatedCommunityMembershipWriter
import io.github.brealorg.subshell.data.error.FailureDetails
import io.github.brealorg.subshell.data.error.LocalFailureKind
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import io.github.brealorg.subshell.data.auth.AUTH_CALLBACK_CANCELLED_TOKEN

internal class CommunityMembershipCoordinator(
    private val capability: AuthCustomFeedWriteCapability?,
    private val writer: AuthenticatedCommunityMembershipWriter?,
    private val clientMode: OAuthClientMode?,
    private val activeAccountStableId: () -> String?,
    private val onMembershipUpdated: (CommunityMembershipRequest) -> Unit = {},
) {
    private val mutationMutex = Mutex()
    private val mutableUiState = MutableStateFlow(CommunityMembershipUiState())
    private var pendingRequest: CommunityMembershipRequest? = null
    private var listDisagreed = false

    val uiState: StateFlow<CommunityMembershipUiState> =
        mutableUiState.asStateFlow()

    // COMMUNITYAUDIT01_AN_UNKNOWN_OUTCOME_SURVIVES_THE_NEXT_COMMUNITY_V1 (code review 2026-11-26):
    // there was one state, so a join of r/b replaced r/a's lost answer (or its success) while r/a
    // was still being read back: r/a's guard and its "Joined" went with it, and r/a could be sent
    // again unread. Such a state is kept here, per community, until a list settles it or its read
    // back ends, and every published state carries them in `earlier`.
    private val unresolved = LinkedHashMap<String, CommunityMembershipUiState>()

    private var shown: CommunityMembershipUiState
        get() = mutableUiState.value
        set(value) {
            setAside(before = mutableUiState.value, next = value)
            mutableUiState.value = value.copy(
                earlier = unresolved.values.filterNot { earlier ->
                    earlier.accountStableId == value.accountStableId &&
                        earlier.communityName == value.communityName
                },
            )
        }

    /** The state of [communityName]'s latest write: the shown one or one still being read back. */
    fun stateFor(accountStableId: String, communityName: String): CommunityMembershipUiState? =
        shown.stateFor(accountStableId, communityName)

    private fun CommunityMembershipUiState.awaitsReadBack(): Boolean =
        phase == CommunityMembershipPhase.SUCCEEDED ||
            (
                phase == CommunityMembershipPhase.FAILED &&
                    failureKind == CommunityMembershipFailureKind.OUTCOME_UNKNOWN
            )

    private fun unresolvedKey(accountStableId: String?, communityName: String?): String =
        "${accountStableId.orEmpty()}\u0000${communityName.orEmpty().lowercase()}"

    // Keeps the shown state aside when another community's state takes its place; a cleared state
    // (no community: the shown one was settled or cancelled) sets nothing aside.
    private fun setAside(before: CommunityMembershipUiState, next: CommunityMembershipUiState) {
        val nextCommunity = next.communityName ?: return
        val nextKey = unresolvedKey(next.accountStableId, nextCommunity)
        unresolved.remove(nextKey)
        val beforeCommunity = before.communityName ?: return
        if (before.awaitsReadBack() && unresolvedKey(before.accountStableId, beforeCommunity) != nextKey) {
            unresolved[unresolvedKey(before.accountStableId, beforeCommunity)] = before.copy(earlier = emptyList())
        }
    }

    suspend fun update(request: CommunityMembershipRequest) {
        val normalized = try {
            request.normalizedCommunityMembershipRequest()
        } catch (_: IllegalArgumentException) {
            pendingRequest = null
            shown = failure(
                request = request,
                kind = CommunityMembershipFailureKind.VALIDATION,
            )
            return
        }

        mutationMutex.withLock {
            if (activeAccountStableId()?.trim() != normalized.accountStableId) {
                pendingRequest = null
                shown = failure(
                    request = normalized,
                    kind = CommunityMembershipFailureKind.ACCOUNT_CHANGED,
                )
                return@withLock
            }

            val configuredWriter = writer
            if (configuredWriter == null) {
                pendingRequest = null
                shown = failure(
                    request = normalized,
                    kind = CommunityMembershipFailureKind.CONFIGURATION,
                )
                return@withLock
            }

            pendingRequest = normalized
            listDisagreed = false
            shown = state(
                phase = CommunityMembershipPhase.SENDING,
                request = normalized,
            )

            val result = try {
                configuredWriter.update(normalized)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                AuthenticatedCommunityMembershipResult.Failed(
                    kind = CommunityMembershipFailureKind.OUTCOME_UNKNOWN,
                    retryable = false,
                    failureDetails = FailureDetails(
                        retryable = false,
                        localKind = LocalFailureKind.UNKNOWN,
                    ).withExceptionClass(error),
                )
            }

            when (result) {
                is AuthenticatedCommunityMembershipResult.Updated -> {
                    pendingRequest = null
                    val nextRevision =
                        mutableUiState.value.completionRevision + 1L
                    shown = CommunityMembershipUiState(
                        phase = CommunityMembershipPhase.SUCCEEDED,
                        accountStableId = result.request.accountStableId,
                        communityName = result.request.communityName,
                        action = result.request.action,
                        completionRevision = nextRevision,
                    )
                    onMembershipUpdated(result.request)
                }

                AuthenticatedCommunityMembershipResult.AuthorizationRequired -> {
                    pendingRequest = normalized
                    shown = state(
                        phase = CommunityMembershipPhase.AUTHORIZATION_REQUIRED,
                        request = normalized,
                    )
                }

                is AuthenticatedCommunityMembershipResult.Failed -> {
                    pendingRequest = null
                    shown = failure(
                        request = normalized,
                        kind = result.kind,
                        retryable = result.retryable,
                        statusCode = result.statusCode,
                        failureDetails = result.failureDetails,
                    )
                    if (
                        result.kind ==
                        CommunityMembershipFailureKind.OUTCOME_UNKNOWN
                    ) {
                        onMembershipUpdated(normalized)
                    }
                }
            }
        }
    }

    suspend fun beginAuthorization(): AuthBrowserLaunchResult {
        val request = pendingRequest
            ?.takeIf {
                mutableUiState.value.phase ==
                    CommunityMembershipPhase.AUTHORIZATION_REQUIRED
            }
            ?: return AuthBrowserLaunchResult.NotStarted

        val configuredCapability = capability
        val configuredClientMode = clientMode

        if (
            configuredCapability == null ||
            configuredClientMode == null
        ) {
            shown = failure(
                request = request,
                kind = CommunityMembershipFailureKind.CONFIGURATION,
            )
            return AuthBrowserLaunchResult.NotStarted
        }

        if (activeAccountStableId()?.trim() != request.accountStableId) {
            pendingRequest = null
            shown = failure(
                request = request,
                kind = CommunityMembershipFailureKind.ACCOUNT_CHANGED,
            )
            return AuthBrowserLaunchResult.NotStarted
        }

        shown = state(
            phase = CommunityMembershipPhase.AUTHORIZING,
            request = request,
        )

        return try {
            val authorizationUrl =
                configuredCapability.beginAuthorization(
                    request.accountStableId,
                )
            shown = state(
                phase = CommunityMembershipPhase.AWAITING_CALLBACK,
                request = request,
            )
            AuthBrowserLaunchResult.Ready(
                authorizationUrl = authorizationUrl,
                clientMode = configuredClientMode,
            )
        } catch (cancelled: CancellationException) {
            // COMMUNITYAUDIT01_A_CANCELLED_MEMBERSHIP_AUTHORIZATION_START_IS_RETHROWN_V1 (code review
            // 2026-11-26): the activity that started it went away (a rotation); the change waits
            // for Authorize again instead of failing, as MODAUDIT01 does for the moderator flows.
            configuredCapability.cancelPendingAuthorization()
            shown = state(
                phase = CommunityMembershipPhase.AUTHORIZATION_REQUIRED,
                request = request,
            )
            throw cancelled
        } catch (_: Exception) {
            configuredCapability.cancelPendingAuthorization()
            shown = failure(
                request = request,
                kind = CommunityMembershipFailureKind.AUTHORIZATION,
                retryable = true,
            )
            AuthBrowserLaunchResult.NotStarted
        }
    }

    fun browserLaunchFailed() {
        val request = pendingRequest ?: return
        capability?.cancelPendingAuthorization()
        shown = failure(
            request = request,
            kind = CommunityMembershipFailureKind.BROWSER_LAUNCH,
            retryable = true,
        )
    }

    fun cancelPendingAuthorization() {
        capability?.cancelPendingAuthorization()
        pendingRequest = null
        resetUiState()
    }

    suspend fun handleCallbackResultTokenIfOwned(
        resultToken: String,
    ): Boolean {
        if (resultToken == AUTH_CALLBACK_CANCELLED_TOKEN) {
            cancelPendingAuthorization()
            return true
        }

        val configuredCapability = capability
        val request = pendingRequest

        if (configuredCapability == null) {
            pendingRequest = null
            shown = if (request == null) {
                CommunityMembershipUiState(
                    completionRevision =
                        mutableUiState.value.completionRevision,
                )
            } else {
                failure(
                    request = request,
                    kind = CommunityMembershipFailureKind.CONFIGURATION,
                )
            }
            return true
        }

        if (!configuredCapability.hasStoredCallback()) {
            configuredCapability.cancelPendingAuthorization()
            pendingRequest = null
            shown = if (request == null) {
                CommunityMembershipUiState(
                    completionRevision =
                        mutableUiState.value.completionRevision,
                )
            } else {
                failure(
                    request = request,
                    kind = CommunityMembershipFailureKind.CALLBACK,
                    retryable = true,
                )
            }
            return true
        }

        completeAuthorization()
        return true
    }

    suspend fun resumeStoredAuthorizationIfPresent(): Boolean {
        val configuredCapability = capability ?: return false

        return when {
            configuredCapability.hasStoredCallback() -> {
                completeAuthorization()
                true
            }

            configuredCapability.hasPendingAuthorization() -> true

            else -> false
        }
    }

    fun authoritativeRefreshApplied(
        accountStableId: String,
        joinedCommunityNames: Set<String>,
    ) {
        val account = accountStableId.trim()
        if (account.isEmpty()) return

        // COMMUNITYAUDIT01_AN_UNKNOWN_OUTCOME_SURVIVES_THE_NEXT_COMMUNITY_V1: the list settles the
        // earlier writes of the account too.
        val earlierKeys = unresolved.filterValues { earlier -> earlier.accountStableId == account }.keys.toList()
        earlierKeys.forEach { key ->
            when (val read = unresolved.getValue(key).readAgainst(joinedCommunityNames)) {
                ListRead.Agrees -> unresolved.remove(key)
                is ListRead.Disagrees -> unresolved[key] = read.state
                ListRead.NotSettled -> Unit
            }
        }

        val current = mutableUiState.value
        if (current.accountStableId != account) {
            if (earlierKeys.isNotEmpty()) shown = current
            return
        }
        when (val read = current.readAgainst(joinedCommunityNames)) {
            ListRead.Agrees -> resetUiState()
            is ListRead.Disagrees -> shown = read.state
            ListRead.NotSettled -> if (earlierKeys.isNotEmpty()) shown = current
        }
    }

    private sealed interface ListRead {
        data object Agrees : ListRead
        data object NotSettled : ListRead
        data class Disagrees(val state: CommunityMembershipUiState) : ListRead
    }

    private fun CommunityMembershipUiState.readAgainst(joinedCommunityNames: Set<String>): ListRead {
        val target = communityName ?: return ListRead.NotSettled
        val action = action ?: return ListRead.NotSettled

        val reconciliable =
            phase == CommunityMembershipPhase.SUCCEEDED ||
                (
                    phase == CommunityMembershipPhase.FAILED &&
                        (
                            failureKind ==
                                CommunityMembershipFailureKind.OUTCOME_UNKNOWN ||
                                failureKind ==
                                CommunityMembershipFailureKind.NOT_CONFIRMED
                        )
                )
        if (!reconciliable) return ListRead.NotSettled

        val normalizedTarget =
            runCatching {
                normalizeCommunityMembershipName(target)
            }.getOrNull() ?: return ListRead.NotSettled

        val authoritativeJoined =
            joinedCommunityNames.any { candidate ->
                runCatching {
                    normalizeCommunityMembershipName(candidate)
                }.getOrNull() == normalizedTarget
            }

        val expectedJoined =
            action == CommunityMembershipAction.JOIN

        if (authoritativeJoined == expectedJoined) return ListRead.Agrees
        listDisagreed = true

        // ISSUE43_UNCONFIRMED_MEMBERSHIP_STAYS_PENDING_V1: a list that still
        // disagrees leaves an unknown outcome in place; only a confirming
        // list or reconciliationExhausted() ends it.
        if (phase != CommunityMembershipPhase.SUCCEEDED) return ListRead.NotSettled
        return ListRead.Disagrees(
            copy(
                phase = CommunityMembershipPhase.FAILED,
                failureKind =
                    CommunityMembershipFailureKind.OUTCOME_UNKNOWN,
                failureRetryable = false,
                failureStatusCode = null,
                message =
                    "Reddit has not confirmed the membership change yet. " +
                        "subshell is still checking.",
            ),
        )
    }

    /**
     * The last reconciliation step ran and the outcome is still unknown:
     * stop blocking the action and say whether Reddit's list disagreed or
     * no list arrived at all. Nothing is re-dispatched; a later list that
     * agrees still clears the state.
     */
    fun reconciliationExhausted(request: CommunityMembershipRequest) {
        // An earlier write's read back ended: it stops blocking (its message went with the next write).
        if (unresolved.remove(unresolvedKey(request.accountStableId.trim(), request.communityName)) != null) {
            shown = mutableUiState.value
            return
        }
        val current = mutableUiState.value
        if (
            !current.matches(request.accountStableId, request.communityName) ||
            current.phase != CommunityMembershipPhase.FAILED ||
            current.failureKind != CommunityMembershipFailureKind.OUTCOME_UNKNOWN
        ) {
            return
        }
        shown = current.copy(
            failureKind = CommunityMembershipFailureKind.NOT_CONFIRMED,
            failureRetryable = false,
            failureStatusCode = null,
            message =
                if (listDisagreed) null else NOT_CHECKED_MEMBERSHIP_MESSAGE,
        )
    }

    private suspend fun completeAuthorization() {
        val configuredCapability = capability ?: return
        val request = pendingRequest

        if (request != null) {
            shown = state(
                phase = CommunityMembershipPhase.AUTHORIZING,
                request = request,
            )
        }

        when (
            val result =
                configuredCapability.completePendingAuthorization()
        ) {
            is AuthCustomFeedWriteCapabilityResult.Upgraded -> {
                if (request == null) {
                    pendingRequest = null
                    resetUiState()
                    return
                }

                if (
                    result.accountStableId != request.accountStableId ||
                    activeAccountStableId()?.trim() != request.accountStableId
                ) {
                    pendingRequest = null
                    shown = failure(
                        request = request,
                        kind =
                            CommunityMembershipFailureKind.ACCOUNT_CHANGED,
                    )
                    return
                }

                shown = state(
                    phase = CommunityMembershipPhase.IDLE,
                    request = request,
                )
                update(request)
            }

            is AuthCustomFeedWriteCapabilityResult.Failed -> {
                if (request == null) {
                    pendingRequest = null
                    resetUiState()
                    return
                }

                pendingRequest = null
                shown = failure(
                    request = request,
                    kind = result.kind.toCommunityMembershipFailureKind(),
                    retryable = result.retryable,
                )
            }
        }
    }

    private fun state(
        phase: CommunityMembershipPhase,
        request: CommunityMembershipRequest,
    ): CommunityMembershipUiState =
        CommunityMembershipUiState(
            phase = phase,
            accountStableId = request.accountStableId,
            communityName = request.communityName,
            action = request.action,
            completionRevision =
                mutableUiState.value.completionRevision,
        )

    private fun failure(
        request: CommunityMembershipRequest?,
        kind: CommunityMembershipFailureKind,
        retryable: Boolean = false,
        statusCode: Int? = null,
        failureDetails: FailureDetails? = null,
    ): CommunityMembershipUiState =
        CommunityMembershipUiState(
            phase = CommunityMembershipPhase.FAILED,
            accountStableId =
                request?.accountStableId
                    ?.trim()
                    ?.takeIf(String::isNotEmpty),
            communityName =
                request?.communityName
                    ?.trim()
                    ?.takeIf(String::isNotEmpty),
            action = request?.action,
            failureKind = kind,
            failureRetryable = retryable,
            failureStatusCode = statusCode,
            failureDetails = failureDetails,
            completionRevision =
                mutableUiState.value.completionRevision,
        )

    private fun resetUiState() {
        shown = CommunityMembershipUiState(
            completionRevision =
                mutableUiState.value.completionRevision,
        )
    }
}

private fun AuthCustomFeedWriteCapabilityFailureKind
    .toCommunityMembershipFailureKind():
    CommunityMembershipFailureKind =
    when (this) {
        AuthCustomFeedWriteCapabilityFailureKind.ACCOUNT ->
            CommunityMembershipFailureKind.ACCOUNT_CHANGED

        AuthCustomFeedWriteCapabilityFailureKind.CALLBACK ->
            CommunityMembershipFailureKind.CALLBACK

        AuthCustomFeedWriteCapabilityFailureKind.TOKEN_EXCHANGE,
        AuthCustomFeedWriteCapabilityFailureKind.IDENTITY,
        AuthCustomFeedWriteCapabilityFailureKind.SCOPE,
        ->
            CommunityMembershipFailureKind.AUTHORIZATION

        AuthCustomFeedWriteCapabilityFailureKind.STORAGE ->
            CommunityMembershipFailureKind.SESSION
    }

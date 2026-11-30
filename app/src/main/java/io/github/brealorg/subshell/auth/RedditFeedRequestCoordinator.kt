package io.github.brealorg.subshell.auth

import io.github.brealorg.subshell.data.RepositoryLoadOperation
import io.github.brealorg.subshell.data.RepositoryQueryKey
import io.github.brealorg.subshell.data.account.RedditFeedUiFailureKind
import io.github.brealorg.subshell.data.account.RedditFeedUiState
import io.github.brealorg.subshell.data.account.shouldStartRequest
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditFeedTarget
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditFeedUpdateFailureKind
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditFeedUpdateResult
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditFeedUpdater
import io.github.brealorg.subshell.data.auth.authenticatedRedditFeedQueryKey
import io.github.brealorg.subshell.data.error.FailureDetails
import io.github.brealorg.subshell.data.error.LocalFailureKind
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Owns the latest-request-wins contract for the live feed.
 *
 * Query identity alone is insufficient when navigation leaves a feed and returns to the same
 * account/feed/sort/time tuple before an older non-cooperative request finishes. The monotonic
 * request ID prevents that older result from being applied even though its query key matches.
 */
internal class RedditFeedRequestCoordinator(
    private val scope: CoroutineScope,
    private val updater: AuthenticatedRedditFeedUpdater?,
    initialState: RedditFeedUiState = RedditFeedUiState(),
    private val onStart: (RepositoryLoadOperation, AuthenticatedRedditFeedTarget) -> Unit = { _, _ -> },
    private val onApplied: (AuthenticatedRedditFeedUpdateResult.Applied) -> Unit = {},
    private val onFailed: (
        RepositoryLoadOperation,
        AuthenticatedRedditFeedUpdateResult.Failed,
    ) -> Unit = { _, _ -> },
) {
    private val mutableUiState = MutableStateFlow(initialState)
    private var activeJob: Job? = null
    private var activeQueryKey: io.github.brealorg.subshell.data.RepositoryQueryKey? = null
    private var activeAccountStableId: String? = null
    private val runningJobs: MutableSet<Job> = java.util.Collections.synchronizedSet(mutableSetOf())
    private var latestRequestId: Long = 0L

    val uiState: StateFlow<RedditFeedUiState> = mutableUiState.asStateFlow()

    fun update(
        accountStableId: String,
        operation: RepositoryLoadOperation,
        target: AuthenticatedRedditFeedTarget,
    ) {
        val queryKey = authenticatedRedditFeedQueryKey(accountStableId, target)
        if (!mutableUiState.value.shouldStartRequest(accountStableId, queryKey, operation)) return

        val requestId = nextRequestId()
        // FEEDAUDIT01_ANOTHER_FEEDS_REQUEST_IS_NOT_CANCELLED_V1 (code review 2026-11-23): only an
        // older request for the same list is cancelled. Another feed's request finishes and stores
        // its page (its answer no longer reaches this screen); cancelling it lost Home's one
        // automatic refresh when a community was opened while Home loaded.
        // Another account's requests are stale work: they stop (account switches cancel).
        if (activeAccountStableId != null && activeAccountStableId != accountStableId) {
            synchronized(runningJobs) { runningJobs.toList() }.forEach(Job::cancel)
        } else if (activeQueryKey == queryKey) {
            activeJob?.cancel()
        }
        onStart(operation, target)

        if (updater == null) {
            mutableUiState.value = mutableUiState.value.copy(
                accountStableId = accountStableId,
                queryKey = queryKey,
                inProgressOperation = null,
                failedOperation = operation,
                failureKind = RedditFeedUiFailureKind.CLIENT_CONFIGURATION,
                failureRetryable = false,
                failureDetails = FailureDetails(
                    retryable = false,
                    localKind = LocalFailureKind.CONFIGURATION,
                ),
                lastAppliedOperation = null,
            )
            return
        }

        mutableUiState.value = mutableUiState.value.copy(
            accountStableId = accountStableId,
            queryKey = queryKey,
            inProgressOperation = operation,
            failedOperation = null,
            failureKind = null,
            failureRetryable = false,
            failureDetails = null,
            lastAppliedOperation = null,
        )
        activeQueryKey = queryKey
        activeAccountStableId = accountStableId
        activeJob = scope.launch {
            val result = try {
                updater.synchronize(accountStableId, operation, target)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                AuthenticatedRedditFeedUpdateResult.Failed(
                    kind = AuthenticatedRedditFeedUpdateFailureKind.STORAGE,
                    retryable = true,
                    details = FailureDetails(
                        retryable = true,
                        localKind = LocalFailureKind.STORAGE,
                    ),
                )
            }
            if (!isCurrent(requestId, accountStableId, queryKey)) return@launch

            mutableUiState.value = when (result) {
                is AuthenticatedRedditFeedUpdateResult.Applied -> {
                    onApplied(result)
                    mutableUiState.value.copy(
                        inProgressOperation = null,
                        failedOperation = null,
                        failureKind = null,
                        failureRetryable = false,
                        failureDetails = null,
                        lastAppliedOperation = operation,
                        contentRevision = mutableUiState.value.contentRevision + 1L,
                    )
                }
                is AuthenticatedRedditFeedUpdateResult.Failed -> {
                    onFailed(operation, result)
                    mutableUiState.value.copy(
                        inProgressOperation = null,
                        failedOperation = operation,
                        failureKind = result.kind.toUiFailureKind(),
                        failureRetryable = result.retryable,
                        failureDetails = result.details,
                    )
                }
            }
        }
        activeJob?.let { job ->
            runningJobs += job
            job.invokeOnCompletion { runningJobs -= job }
        }
    }

    fun cancelPending() {
        nextRequestId()
        synchronized(runningJobs) { runningJobs.toList() }.forEach(Job::cancel)
        activeJob = null
    }

    private fun isCurrent(
        requestId: Long,
        accountStableId: String,
        queryKey: RepositoryQueryKey,
    ): Boolean = requestId == latestRequestId &&
        mutableUiState.value.matches(accountStableId, queryKey)

    private fun nextRequestId(): Long {
        check(latestRequestId < Long.MAX_VALUE) {
            "Live feed request identity exhausted"
        }
        latestRequestId += 1L
        return latestRequestId
    }
}

private fun AuthenticatedRedditFeedUpdateFailureKind.toUiFailureKind(): RedditFeedUiFailureKind =
    when (this) {
        AuthenticatedRedditFeedUpdateFailureKind.CLIENT_CONFIGURATION ->
            RedditFeedUiFailureKind.CLIENT_CONFIGURATION
        AuthenticatedRedditFeedUpdateFailureKind.SESSION ->
            RedditFeedUiFailureKind.SESSION
        AuthenticatedRedditFeedUpdateFailureKind.HTTP ->
            RedditFeedUiFailureKind.HTTP
        AuthenticatedRedditFeedUpdateFailureKind.TRANSPORT ->
            RedditFeedUiFailureKind.TRANSPORT
        AuthenticatedRedditFeedUpdateFailureKind.PROTOCOL ->
            RedditFeedUiFailureKind.PROTOCOL
        AuthenticatedRedditFeedUpdateFailureKind.STORAGE ->
            RedditFeedUiFailureKind.STORAGE
        AuthenticatedRedditFeedUpdateFailureKind.END_REACHED ->
            RedditFeedUiFailureKind.END_REACHED
    }

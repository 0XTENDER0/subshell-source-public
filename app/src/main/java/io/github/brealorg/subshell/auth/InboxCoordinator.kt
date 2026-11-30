package io.github.brealorg.subshell.auth

import kotlinx.coroutines.Dispatchers
import io.github.brealorg.subshell.data.diagnostics.INBOX_STATUS_APP
import io.github.brealorg.subshell.data.diagnostics.InboxCheckSummary
import io.github.brealorg.subshell.data.diagnostics.InboxDiagnosticStatusStore
import io.github.brealorg.subshell.data.diagnostics.inboxCheckSummary
import io.github.brealorg.subshell.data.diagnostics.recordFailureWithoutAScreen
import android.app.Application
import io.github.brealorg.subshell.data.account.AccountSessionDirectory
import io.github.brealorg.subshell.data.account.RedditInboxUiFailureKind
import io.github.brealorg.subshell.data.account.RedditInboxUiState
import io.github.brealorg.subshell.data.auth.AuthBrowserLaunchResult
import io.github.brealorg.subshell.data.auth.AuthInboxReadCapability
import io.github.brealorg.subshell.data.auth.AuthInboxReadCapabilityFailureKind
import io.github.brealorg.subshell.data.auth.AuthInboxReadCapabilityResult
import io.github.brealorg.subshell.data.auth.AuthInboxReadMutationResult
import io.github.brealorg.subshell.data.auth.AuthInboxReadMutationWriter
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditInboxFailureKind
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditInboxLoader
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditInboxResult
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditInboxSnapshot
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditInboxTargetResult
import io.github.brealorg.subshell.data.auth.OAuthClientMode
import io.github.brealorg.subshell.model.Post
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

// SUBSHELL_INBOX01_COORDINATOR_V1
/**
 * The Reddit inbox: cache-first load, append, the optimistic read
 * mutations (mark one, mark all, mark seen), the exact-target resolution
 * and the inbox read authorization (begin, browser-launch failure, and the
 * callback completion the ViewModel's routing dispatches for
 * [AuthCapabilityAuthorizationOwner.INBOX_READ]). Moved verbatim out of
 * AuthConnectViewModel; the ViewModel keeps one-line forwarders. The
 * ViewModel never cancelled the inbox job in onCleared, so there is no
 * cancelPending() here either.
 * Characterised by AuthConnectViewModelInboxTest.
 */
internal class InboxCoordinator(
    private val application: Application,
    private val redditInboxLoader: AuthenticatedRedditInboxLoader?,
    private val inboxReadMutationWriter: AuthInboxReadMutationWriter?,
    private val inboxReadCapability: AuthInboxReadCapability?,
    private val inboxReadClientMode: OAuthClientMode?,
    private val accountSessionDirectory: AccountSessionDirectory?,
    private val scope: CoroutineScope,
    private val backgroundSyncKeeper: InboxBackgroundSyncKeeper = InboxBackgroundSyncKeeper(application),
) {
    private val _redditInboxUiState = MutableStateFlow(RedditInboxUiState())

    // ISSUE272_INBOX_STATUS_IN_THE_REPORT_V1: what the last load from Reddit
    // found, in counts, for the diagnostic report (written off the main thread).
    private fun recordAppInboxLoad(result: AuthenticatedRedditInboxResult) {
        val now = System.currentTimeMillis()
        val summary = when (result) {
            is AuthenticatedRedditInboxResult.Loaded -> inboxCheckSummary(
                atEpochMs = now,
                outcome = "loaded",
                items = result.snapshot.items,
                fresh = result.snapshot.freshItemIds?.size ?: result.snapshot.items.size,
                fromCache = result.fromCache,
            )
            AuthenticatedRedditInboxResult.AuthorizationRequired -> InboxCheckSummary(now, "authorization_required")
            AuthenticatedRedditInboxResult.NotCached -> InboxCheckSummary(now, "not_cached")
            is AuthenticatedRedditInboxResult.Failed -> InboxCheckSummary(now, "failed")
        }
        scope.launch(Dispatchers.IO) {
            InboxDiagnosticStatusStore(application).record(INBOX_STATUS_APP, summary)
        }
    }
    private var redditInboxJob: Job? = null
    private val deferredReadItemIds = linkedSetOf<Pair<String, String>>()

    // LOW7_FORCED_INBOX_RELOAD_WAITS_FOR_THE_RUNNING_WORK_V1 (OCB-421): a forced
    // reload (after a reply is accepted, after authorization) asked for while a
    // read or an append runs is kept and runs when that work ends.
    private val pendingForcedReloadAccounts = linkedSetOf<String>()

    // INBOXAUDIT01_PAGING_ASKED_FOR_DURING_A_READ_MARK_RUNS_AFTER_IT_V1 (code review 2026-11-24): a
    // next page or a return refresh asked for while a read mark runs was dropped; the screen asks
    // only once (its cursor did not change), so paging stopped. Kept and run when the mark ends.
    private val pendingRefreshAccounts = linkedSetOf<String>()
    private val pendingAppendAccounts = linkedSetOf<String>()

    val redditInboxUiState: StateFlow<RedditInboxUiState> =
        _redditInboxUiState.asStateFlow()

    // INBOXSSOT01_THE_INBOX_FOLLOWS_ITS_CACHE_V1: the stored inbox is the
    // source of truth (Google's offline-first pattern). The screen's state
    // follows it for the account last loaded, so whatever the 15-minute
    // background sync stored is shown at once: a notification's item is
    // already in the inbox when the notification is tapped.
    private var followedInboxAccount: String? = null
    private var followStoredInboxJob: Job? = null

    private fun followStoredInbox(account: String, loader: AuthenticatedRedditInboxLoader) {
        if (followedInboxAccount == account && followStoredInboxJob?.isActive == true) return
        followStoredInboxJob?.cancel()
        followedInboxAccount = account
        followStoredInboxJob = scope.launch {
            try {
                loader.observe(account).collect { snapshot -> applyStoredInbox(account, snapshot) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // A failed read leaves the inbox as shown; the next load
                // follows the store again.
                followedInboxAccount = null
            }
        }
    }

    private fun applyStoredInbox(account: String, snapshot: AuthenticatedRedditInboxSnapshot) {
        val current = _redditInboxUiState.value
        if (!current.matches(account)) return
        // Marks not stored yet (sent after a load, or under way) stay shown.
        val pendingSeen = current.readMutationItemIds + deferredReadItemIds
            .filter { (deferredAccount, _) -> deferredAccount == account }
            .map { (_, itemId) -> itemId }
        val locallySeenIds = snapshot.locallySeenIds + pendingSeen
        if (
            current.loaded &&
            current.items == snapshot.items &&
            current.locallySeenIds == locallySeenIds &&
            current.nextCursor == snapshot.nextCursor
        ) {
            return
        }
        _redditInboxUiState.value = current.copy(
            items = snapshot.items,
            locallySeenIds = locallySeenIds,
            nextCursor = snapshot.nextCursor,
            // Before the first load this is the stored list, which a load
            // still refreshes.
            fromCache = current.fromCache || !current.loaded,
            loaded = true,
            contentRevision = current.contentRevision + 1L,
        )
    }

    /**
     * The ViewModel's callback routing: an INBOX_READ authorization that was
     * cancelled or never completed leaves the inbox asking for permission.
     */
    fun failPendingInboxAuthorization() {
        if (!pendingAuthorizationOwnsTheScreen()) return
        _redditInboxUiState.value =
            _redditInboxUiState.value.copy(
                authorizing = false,
                authorizationRequired = true,
                failureKind = RedditInboxUiFailureKind.SESSION,
                failureRetryable = true,
            )
    }

    /**
     * The user closed the browser during an INBOX_READ authorization: the
     * inbox asks for permission again, with no failure to report.
     */
    fun cancelPendingInboxAuthorization() {
        if (!pendingAuthorizationOwnsTheScreen()) return
        _redditInboxUiState.value =
            _redditInboxUiState.value.copy(
                authorizing = false,
                authorizationRequired = true,
                failureKind = null,
                failureRetryable = false,
            )
    }

    fun loadRedditInbox(
        accountStableId: String,
        forceRefresh: Boolean,
    ) {
        val account = accountStableId.trim()
        keepBackgroundSyncScheduled(account)
        if (account.isEmpty()) return
        redditInboxLoader?.let { loader -> followStoredInbox(account, loader) }
        // INBOX01_READ_DURING_LOAD_IS_DEFERRED_V1: reads deferred for another
        // account are dropped when this account's inbox loads.
        deferredReadItemIds.retainAll { (deferredAccount, _) -> deferredAccount == account }
        pendingForcedReloadAccounts.retainAll { it == account }
        pendingRefreshAccounts.retainAll { it == account }
        pendingAppendAccounts.retainAll { it == account }
        val current = _redditInboxUiState.value
        if (
            current.matches(account) &&
            (current.loading || current.appending || current.authorizing || current.readMutationInProgress)
        ) {
            // INBOXAUDIT01_A_FORCED_RELOAD_DURING_A_LOAD_RUNS_AFTER_IT_V1 (code review 2026-11-24): a
            // reply or a new chat asks for a forced reload; the load already running may have read
            // Reddit before the reply existed, so the reload waits for it instead of being dropped.
            if (forceRefresh && !current.authorizing) {
                pendingForcedReloadAccounts += account
            } else if (current.readMutationInProgress && !current.loading && !current.appending) {
                pendingRefreshAccounts += account
            }
            return
        }
        if (current.matches(account) && current.loaded && !current.fromCache && !forceRefresh) {
            return
        }
        val loader = redditInboxLoader
        if (loader == null) {
            _redditInboxUiState.value = RedditInboxUiState(
                accountStableId = account,
                failureKind = RedditInboxUiFailureKind.CLIENT_CONFIGURATION,
                failureDetails = configurationFailureDetails(),
            )
            return
        }

        redditInboxJob?.cancel()
        val previousForAccount = current.takeIf { state -> state.matches(account) }
        _redditInboxUiState.value = RedditInboxUiState(
            accountStableId = account,
            items = previousForAccount?.items.orEmpty(),
            locallySeenIds = previousForAccount?.locallySeenIds.orEmpty(),
            nextCursor = previousForAccount?.nextCursor,
            loading = true,
            fromCache = previousForAccount?.fromCache == true,
            loaded = previousForAccount?.loaded == true,
            authorizationRequired = false,
            contentRevision = previousForAccount?.contentRevision ?: 0L,
        )
        authDebugLog(INBOX_LOAD_LOG_TAG, "start account=$account force=$forceRefresh")
        redditInboxJob = scope.launch {
            if (!forceRefresh) {
                val cached = try {
                    loader.cached(account)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    AuthenticatedRedditInboxResult.Failed(
                        kind = AuthenticatedRedditInboxFailureKind.STORAGE,
                        retryable = true,
                        details = storageFailureDetails(),
                    )
                }
                if (!_redditInboxUiState.value.matches(account)) return@launch
                when (cached) {
                    is AuthenticatedRedditInboxResult.Loaded -> {
                        _redditInboxUiState.value = _redditInboxUiState.value.copy(
                            items = cached.snapshot.items,
                            locallySeenIds = cached.snapshot.locallySeenIds + deferredSeen(account),
                            nextCursor = cached.snapshot.nextCursor,
                            fromCache = true,
                            loaded = true,
                            contentRevision = _redditInboxUiState.value.contentRevision + 1L,
                        )
                        authDebugLog(
                            INBOX_LOAD_LOG_TAG,
                            "cache account=$account count=${cached.snapshot.items.size}",
                        )
                    }
                    AuthenticatedRedditInboxResult.AuthorizationRequired,
                    AuthenticatedRedditInboxResult.NotCached,
                    is AuthenticatedRedditInboxResult.Failed,
                    -> Unit
                }
            }

            val refreshed = try {
                loader.synchronize(account)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                AuthenticatedRedditInboxResult.Failed(
                    kind = AuthenticatedRedditInboxFailureKind.STORAGE,
                    retryable = true,
                    details = storageFailureDetails(),
                )
            }
            if (!_redditInboxUiState.value.matches(account)) return@launch
            recordAppInboxLoad(refreshed)
            _redditInboxUiState.value = when (refreshed) {
                is AuthenticatedRedditInboxResult.Loaded -> {
                    authDebugLog(
                        INBOX_LOAD_LOG_TAG,
                        "applied account=$account count=${refreshed.snapshot.items.size} " +
                            "next=${refreshed.snapshot.nextCursor != null}",
                    )
                    _redditInboxUiState.value.copy(
                        items = refreshed.snapshot.items,
                        locallySeenIds = refreshed.snapshot.locallySeenIds + deferredSeen(account),
                        nextCursor = refreshed.snapshot.nextCursor,
                        loading = false,
                        fromCache = false,
                        loaded = true,
                        authorizationRequired = false,
                        failureKind = null,
                        failureRetryable = false,
                        failureDetails = null,
                        contentRevision = _redditInboxUiState.value.contentRevision + 1L,
                    )
                }
                AuthenticatedRedditInboxResult.AuthorizationRequired ->
                    _redditInboxUiState.value.copy(
                        loading = false,
                        authorizationRequired = true,
                        failureKind = null,
                        failureRetryable = false,
                        failureDetails = null,
                    )
                AuthenticatedRedditInboxResult.NotCached ->
                    _redditInboxUiState.value.copy(
                        loading = false,
                        failureKind = RedditInboxUiFailureKind.STORAGE,
                        failureRetryable = true,
                    )
                is AuthenticatedRedditInboxResult.Failed -> {
                    authDebugLog(
                        INBOX_LOAD_LOG_TAG,
                        "failed account=$account kind=${refreshed.kind.name.lowercase()} " +
                            "retryable=${refreshed.retryable}",
                    )
                    _redditInboxUiState.value.copy(
                        loading = false,
                        failureKind = refreshed.kind.toUiFailureKind(),
                        failureRetryable = refreshed.retryable,
                        failureDetails = refreshed.details,
                    )
                }
            }
            sendDeferredReads(account)
            runPendingForcedReload(account)
        }
    }

    fun appendRedditInbox(accountStableId: String) {
        val account = accountStableId.trim()
        val current = _redditInboxUiState.value
        val cursor = current.nextCursor?.trim()?.takeIf(String::isNotEmpty) ?: return
        if (
            account.isEmpty() ||
            !current.matches(account) ||
            current.loading ||
            current.appending ||
            current.authorizing
        ) {
            return
        }
        if (current.readMutationInProgress) {
            pendingAppendAccounts += account
            return
        }
        val loader = redditInboxLoader ?: return
        redditInboxJob?.cancel()
        _redditInboxUiState.value = current.copy(
            appending = true,
            failureKind = null,
            failureRetryable = false,
            failureDetails = null,
        )
        redditInboxJob = scope.launch {
            val result = try {
                loader.append(account, cursor)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                AuthenticatedRedditInboxResult.Failed(
                    kind = AuthenticatedRedditInboxFailureKind.STORAGE,
                    retryable = true,
                    details = storageFailureDetails(),
                )
            }
            if (!_redditInboxUiState.value.matches(account)) return@launch
            _redditInboxUiState.value = when (result) {
                is AuthenticatedRedditInboxResult.Loaded -> _redditInboxUiState.value.copy(
                    items = result.snapshot.items,
                    locallySeenIds = result.snapshot.locallySeenIds,
                    nextCursor = result.snapshot.nextCursor,
                    appending = false,
                    fromCache = false,
                    loaded = true,
                    authorizationRequired = false,
                    failureKind = null,
                    failureRetryable = false,
                    failureDetails = null,
                    contentRevision = _redditInboxUiState.value.contentRevision + 1L,
                )
                AuthenticatedRedditInboxResult.AuthorizationRequired ->
                    _redditInboxUiState.value.copy(
                        appending = false,
                        authorizationRequired = true,
                    )
                AuthenticatedRedditInboxResult.NotCached ->
                    _redditInboxUiState.value.copy(
                        appending = false,
                        failureKind = RedditInboxUiFailureKind.STORAGE,
                        failureRetryable = true,
                    )
                is AuthenticatedRedditInboxResult.Failed ->
                    _redditInboxUiState.value.copy(
                        appending = false,
                        failureKind = result.kind.toUiFailureKind(),
                        failureRetryable = result.retryable,
                        failureDetails = result.details,
                    )
            }
            sendDeferredReads(account)
            runPendingForcedReload(account)
        }
    }

    // LOW11_BACKGROUND_SYNC_SCHEDULED_ON_CHANGE_V1: the schedule is kept by
    // the one InboxBackgroundSyncKeeper the inbox and modmail share.
    fun keepBackgroundSyncScheduled(account: String) = backgroundSyncKeeper.keep(account)

    private fun runPendingForcedReload(account: String) {
        when {
            pendingForcedReloadAccounts.remove(account) -> {
                pendingRefreshAccounts.remove(account)
                loadRedditInbox(account, forceRefresh = true)
            }
            pendingRefreshAccounts.remove(account) -> loadRedditInbox(account, forceRefresh = false)
            pendingAppendAccounts.remove(account) -> appendRedditInbox(account)
        }
    }

    // INBOXAUDIT01_AN_ITEM_OPENED_DURING_THE_STORED_STEP_STAYS_SEEN_V1 (code review 2026-11-24): an
    // item opened while a load runs is seen at once and its read mark waits; the stored or fresh
    // snapshot that load brings does not know it yet and made it unread again.
    private fun deferredSeen(account: String): Set<String> =
        deferredReadItemIds
            .filter { (deferredAccount, _) -> deferredAccount == account }
            .mapTo(linkedSetOf()) { (_, itemId) -> itemId }

    // INBOX01_READ_DURING_LOAD_IS_DEFERRED_V1: an item opened while the inbox
    // loads or appends is sent once that finishes, if it is still unread.
    private fun sendDeferredReads(account: String) {
        val itemIds = deferredReadItemIds
            .filter { (deferredAccount, _) -> deferredAccount == account }
            .map { (_, itemId) -> itemId }
        deferredReadItemIds.removeAll { (deferredAccount, _) -> deferredAccount == account }
        itemIds.forEach { itemId -> markRedditInboxRead(account, itemId) }
    }

    // SUBSHELL_INBOXM3A2R2C1_LOCAL_SEEN_SERVER_FAILURE_STABILITY_V1
    // SUBSHELL_INBOXM3A2R2C2_AUTOMATIC_READ_FAILURE_ISOLATION_V1
    fun markRedditInboxRead(
        accountStableId: String,
        itemId: String,
    ) {
        val account = accountStableId.trim()
        val normalizedItemId = itemId.trim()
        val current = _redditInboxUiState.value
        val item = current.items.firstOrNull { candidate -> candidate.id == normalizedItemId }
            ?: return
        if (
            account.isEmpty() ||
            normalizedItemId.isEmpty() ||
            !current.matches(account) ||
            current.authorizing ||
            !item.unread ||
            normalizedItemId in current.readMutationItemIds
        ) {
            return
        }
        val writer = inboxReadMutationWriter ?: return
        // INBOX01_READ_DURING_LOAD_IS_DEFERRED_V1: a load or append replaces the
        // items; the read waits for it instead of being dropped.
        if (current.loading || current.appending) {
            deferredReadItemIds += account to normalizedItemId
            _redditInboxUiState.value = current.copy(
                locallySeenIds = current.locallySeenIds + normalizedItemId,
                contentRevision = current.contentRevision + 1L,
            )
            return
        }
        val previousSeen = current.locallySeenIds
        _redditInboxUiState.value = current.copy(
            locallySeenIds = previousSeen + normalizedItemId,
            readMutationItemIds = current.readMutationItemIds + normalizedItemId,
            contentRevision = current.contentRevision + 1L,
        )
        authDebugLog(INBOX_LOAD_LOG_TAG, "read-start account=$account item=$normalizedItemId")
        scope.launch {
            val result = try {
                writer.markRead(account, item)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                AuthInboxReadMutationResult.Failed(
                    kind = AuthenticatedRedditInboxFailureKind.STORAGE,
                    retryable = true,
                )
            }
            val latest = _redditInboxUiState.value
            if (!latest.matches(account)) return@launch
            _redditInboxUiState.value = when (result) {
                is AuthInboxReadMutationResult.Applied -> {
                    authDebugLog(INBOX_LOAD_LOG_TAG, "read-applied account=$account item=$normalizedItemId")
                    val remainingPending = latest.readMutationItemIds - normalizedItemId
                    latest.copy(
                        items = result.snapshot.items,
                        locallySeenIds = result.snapshot.locallySeenIds + remainingPending,
                        nextCursor = result.snapshot.nextCursor,
                        readMutationItemIds = remainingPending,
                        authorizationRequired = false,
                        contentRevision = latest.contentRevision + 1L,
                    )
                }
                AuthInboxReadMutationResult.AuthorizationRequired -> {
                    authDebugLog(INBOX_LOAD_LOG_TAG, "read-auth-required account=$account item=$normalizedItemId ui=isolated")
                    latest.copy(
                    // Opening the conversation is authoritative for local seen state.
                    // A failed server mark-read must not re-arm the automatic open effect.
                    locallySeenIds = latest.locallySeenIds,
                    readMutationItemIds = latest.readMutationItemIds - normalizedItemId,
                    authorizationRequired = true,
                        contentRevision = latest.contentRevision + 1L,
                    )
                }
                is AuthInboxReadMutationResult.Failed -> {
                    authDebugLog(
                        INBOX_LOAD_LOG_TAG,
                        "read-failed account=$account item=$normalizedItemId " +
                            "kind=${result.kind.name.lowercase()} retryable=${result.retryable} " +
                            "status=${result.details?.httpStatusCode ?: "none"} ui=isolated",
                    )
                    latest.copy(
                    // Opening the conversation is authoritative for local seen state.
                    // A failed server mark-read must not re-arm the automatic open effect.
                    locallySeenIds = latest.locallySeenIds,
                    readMutationItemIds = latest.readMutationItemIds - normalizedItemId,
                        contentRevision = latest.contentRevision + 1L,
                    )
                }
            }
            runPendingForcedReload(account)
        }
    }

    fun resolveRedditInboxTarget(
        accountStableId: String,
        postId: String,
        onResolved: (Post?) -> Unit,
    ) {
        val account = accountStableId.trim()
        val targetPostId = postId.trim().removePrefix("t3_")
        if (account.isEmpty() || targetPostId.isEmpty()) {
            onResolved(null)
            return
        }
        val loader = redditInboxLoader
        if (loader == null) {
            onResolved(null)
            return
        }
        scope.launch {
            val result = try {
                loader.resolveTargetPost(account, targetPostId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                AuthenticatedRedditInboxTargetResult.Failed(
                    kind = AuthenticatedRedditInboxFailureKind.STORAGE,
                    retryable = true,
                )
            }
            // ISSUE124_INBOX_TARGET_FAILURES_ARE_SHOWN_V1: the caller is always
            // answered (it keeps a per-item "opening" state); it drops the
            // answer itself when the account changed.
            if (!_redditInboxUiState.value.matches(account)) {
                onResolved(null)
                return@launch
            }
            when (result) {
                is AuthenticatedRedditInboxTargetResult.Loaded -> {
                    authDebugLog(
                        INBOX_LOAD_LOG_TAG,
                        "target account=$account post=$targetPostId " +
                            "cache=${result.fromCache}",
                    )
                    onResolved(result.post)
                }
                AuthenticatedRedditInboxTargetResult.AuthorizationRequired -> {
                    authDebugLog(
                        INBOX_LOAD_LOG_TAG,
                        "target authorization-required account=$account post=$targetPostId",
                    )
                    _redditInboxUiState.value = _redditInboxUiState.value.copy(
                        authorizationRequired = true,
                    )
                    onResolved(null)
                }
                AuthenticatedRedditInboxTargetResult.NotFound -> {
                    authDebugLog(
                        INBOX_LOAD_LOG_TAG,
                        "target not-found account=$account post=$targetPostId",
                    )
                    onResolved(null)
                }
                is AuthenticatedRedditInboxTargetResult.Failed -> {
                    authDebugLog(
                        INBOX_LOAD_LOG_TAG,
                        "target failed account=$account post=$targetPostId " +
                            "kind=${result.kind.name.lowercase()} retryable=${result.retryable}",
                    )
                    recordFailureWithoutAScreen(application, "inbox_target_post", result.details)
                    onResolved(null)
                }
            }
        }
    }

    /**
     * ACCOUNTAUDIT01_AN_INBOX_AUTHORIZATION_ANSWERS_ONLY_ITS_ACCOUNT_V1 (review 2026-11-23): the
     * account the browser authorization was started for. Its answer (granted, failed, cancelled)
     * marked whichever inbox was on screen, so after a switch it told the other account that it
     * needed permission. Read once per answer.
     */
    private var authorizationAccountId: String? = null

    private fun pendingAuthorizationOwnsTheScreen(): Boolean {
        val owner = authorizationAccountId.also { authorizationAccountId = null } ?: return true
        val shown = _redditInboxUiState.value.accountStableId ?: return true
        return shown == owner
    }

    suspend fun beginInboxAuthorization(accountStableId: String): AuthBrowserLaunchResult {
        val account = accountStableId.trim()
        val capability = inboxReadCapability
        val clientMode = inboxReadClientMode
        if (account.isEmpty() || capability == null || clientMode == null) {
            _redditInboxUiState.value = RedditInboxUiState(
                accountStableId = account.takeIf(String::isNotEmpty),
                failureKind = RedditInboxUiFailureKind.CLIENT_CONFIGURATION,
                failureDetails = configurationFailureDetails(),
            )
            return AuthBrowserLaunchResult.NotStarted
        }
        if (capability.hasScopeGrant(account)) {
            loadRedditInbox(account, forceRefresh = true)
            return AuthBrowserLaunchResult.NotStarted
        }
        val current = _redditInboxUiState.value.takeIf { state -> state.matches(account) }
        _redditInboxUiState.value = RedditInboxUiState(
            accountStableId = account,
            items = current?.items.orEmpty(),
            locallySeenIds = current?.locallySeenIds.orEmpty(),
            nextCursor = current?.nextCursor,
            fromCache = current?.fromCache == true,
            loaded = current?.loaded == true,
            authorizing = true,
            authorizationRequired = true,
            contentRevision = current?.contentRevision ?: 0L,
        )
        authorizationAccountId = account
        return try {
            // MOD01A221_ACCOUNT_PINNED_INBOX_AUTH_LAUNCH_V1
            AuthBrowserLaunchResult.Ready(
                authorizationUrl = capability.beginAuthorization(account),
                clientMode = clientMode,
                freshAccountSession = true,
            )
        } catch (_: Exception) {
            capability.cancelPendingAuthorization()
            _redditInboxUiState.value = _redditInboxUiState.value.copy(
                authorizing = false,
                authorizationRequired = true,
                failureKind = RedditInboxUiFailureKind.SESSION,
                failureRetryable = true,
            )
            AuthBrowserLaunchResult.NotStarted
        }
    }

    fun inboxAuthorizationBrowserLaunchFailed() {
        inboxReadCapability?.cancelPendingAuthorization()
        if (!pendingAuthorizationOwnsTheScreen()) return
        _redditInboxUiState.value = _redditInboxUiState.value.copy(
            authorizing = false,
            authorizationRequired = true,
            failureKind = RedditInboxUiFailureKind.SESSION,
            failureRetryable = true,
        )
    }

    suspend fun completeInboxAuthorization(
        capability: AuthInboxReadCapability,
    ) {
        if (!pendingAuthorizationOwnsTheScreen()) {
            // Another account's inbox is on screen: the grant is still stored for the account
            // that asked (its inbox reads with it next time); this screen is left alone.
            capability.completePendingAuthorization()
            return
        }
        val expectedAccountId = _redditInboxUiState.value.accountStableId
            ?: accountSessionDirectory?.snapshot()?.activeAccountId
        _redditInboxUiState.value = _redditInboxUiState.value.copy(
            authorizing = true,
            failureKind = null,
            failureRetryable = false,
        )
        when (val result = capability.completePendingAuthorization()) {
            is AuthInboxReadCapabilityResult.Upgraded -> {
                if (
                    expectedAccountId != null &&
                    expectedAccountId != result.accountStableId
                ) {
                    _redditInboxUiState.value = _redditInboxUiState.value.copy(
                        authorizing = false,
                        authorizationRequired = true,
                        failureKind = RedditInboxUiFailureKind.SESSION,
                    )
                    return
                }
                _redditInboxUiState.value = _redditInboxUiState.value.copy(
                    accountStableId = result.accountStableId,
                    authorizing = false,
                    authorizationRequired = false,
                    failureKind = null,
                    failureRetryable = false,
                )
                loadRedditInbox(result.accountStableId, forceRefresh = true)
            }
            is AuthInboxReadCapabilityResult.Failed -> {
                _redditInboxUiState.value = _redditInboxUiState.value.copy(
                    authorizing = false,
                    authorizationRequired = true,
                    failureKind = when (result.kind) {
                        AuthInboxReadCapabilityFailureKind.STORAGE ->
                            RedditInboxUiFailureKind.STORAGE
                        AuthInboxReadCapabilityFailureKind.ACCOUNT,
                        AuthInboxReadCapabilityFailureKind.CALLBACK,
                        AuthInboxReadCapabilityFailureKind.TOKEN_EXCHANGE,
                        AuthInboxReadCapabilityFailureKind.IDENTITY,
                        AuthInboxReadCapabilityFailureKind.SCOPE,
                        -> RedditInboxUiFailureKind.SESSION
                    },
                    failureRetryable = result.retryable,
                )
            }
        }
    }
}

private const val INBOX_LOAD_LOG_TAG = "subshell-inbox"

private fun AuthenticatedRedditInboxFailureKind.toUiFailureKind():
    RedditInboxUiFailureKind = when (this) {
    AuthenticatedRedditInboxFailureKind.CLIENT_CONFIGURATION ->
        RedditInboxUiFailureKind.CLIENT_CONFIGURATION
    AuthenticatedRedditInboxFailureKind.SESSION ->
        RedditInboxUiFailureKind.SESSION
    AuthenticatedRedditInboxFailureKind.HTTP ->
        RedditInboxUiFailureKind.HTTP
    AuthenticatedRedditInboxFailureKind.TRANSPORT ->
        RedditInboxUiFailureKind.TRANSPORT
    AuthenticatedRedditInboxFailureKind.PROTOCOL ->
        RedditInboxUiFailureKind.PROTOCOL
    AuthenticatedRedditInboxFailureKind.STORAGE ->
        RedditInboxUiFailureKind.STORAGE
}

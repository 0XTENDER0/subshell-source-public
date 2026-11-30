package io.github.brealorg.subshell.inbox

import io.github.brealorg.subshell.data.diagnostics.INBOX_STATUS_BACKGROUND
import io.github.brealorg.subshell.data.diagnostics.InboxCheckSummary
import io.github.brealorg.subshell.data.diagnostics.InboxDiagnosticStatusStore
import io.github.brealorg.subshell.data.diagnostics.inboxCheckSummary
import android.content.Context
import android.database.SQLException
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.util.Base64
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequest
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.brealorg.subshell.auth.AuthApplicationRuntimeFactory
import io.github.brealorg.subshell.data.account.AccountSessionDirectory
import io.github.brealorg.subshell.data.account.AccountSessionSource
import io.github.brealorg.subshell.data.account.RedditModmailConversation
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditInboxResult
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditModmailUnreadResult
import io.github.brealorg.subshell.data.diagnostics.DiagnosticEventStore
import io.github.brealorg.subshell.data.error.FailureDetails
import io.github.brealorg.subshell.data.error.LocalFailureKind
import io.github.brealorg.subshell.data.network.toNetworkTransportFailureKind
import io.github.brealorg.subshell.model.ActivityKind
import io.github.brealorg.subshell.model.InboxItem
import io.github.brealorg.subshell.ui.INBOX_NOTIFICATIONS_ON_BY_DEFAULT
import io.github.brealorg.subshell.ui.SubshellSettings
import java.io.IOException
import java.security.GeneralSecurityException
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.serialization.SerializationException

internal data class InboxBackgroundEventDecision(
    val initializedBefore: Boolean,
    val newEventKeys: List<String>,
    val retainedEventKeys: List<String>,
)

internal fun reconcileInboxBackgroundEventHistory(
    initialized: Boolean,
    previousEventKeys: List<String>,
    currentEventKeys: List<String>,
    maxHistory: Int = INBOX_BACKGROUND_EVENT_HISTORY_LIMIT,
): InboxBackgroundEventDecision {
    require(maxHistory > 0) { "Inbox background event history limit must be positive" }
    val previous = previousEventKeys
        .asSequence()
        .map(String::trim)
        .filter(String::isNotEmpty)
        .distinct()
        .toList()
    val current = currentEventKeys
        .asSequence()
        .map(String::trim)
        .filter(String::isNotEmpty)
        .distinct()
        .toList()
    val previousSet = previous.toHashSet()
    val newKeys = if (initialized) {
        current.filterNot(previousSet::contains)
    } else {
        emptyList()
    }
    val retained = (current + previous)
        .distinct()
        .take(maxHistory)
    return InboxBackgroundEventDecision(
        initializedBefore = initialized,
        newEventKeys = newKeys,
        retainedEventKeys = retained,
    )
}

internal fun InboxItem.inboxBackgroundEventKey(): String {
    if (kind == ActivityKind.MESSAGE) {
        conversation
            .asReversed()
            .firstOrNull { bubble -> !bubble.outgoing && bubble.id.isNotBlank() }
            ?.id
            ?.trim()
            ?.takeIf(String::isNotEmpty)
            ?.let { messageId -> return "message:$messageId" }
        return "message:${id.trim()}"
    }
    return "activity:${id.trim()}"
}

internal fun inboxBackgroundUnreadEventKeys(
    items: List<InboxItem>,
    locallySeenIds: Set<String>,
): List<String> = items
    .asSequence()
    .filter { item -> item.unread && item.id !in locallySeenIds }
    .map(InboxItem::inboxBackgroundEventKey)
    .filter { key -> key.substringAfter(':').isNotBlank() }
    .distinct()
    .toList()

// MODMAIL06_SHARED_BACKGROUND_NOTIFICATION_PIPELINE_V1
internal fun RedditModmailConversation.modmailBackgroundEventKey(): String {
    val eventIdentity = latestMessageId
        ?: lastUpdatedEpochSeconds?.toString()
        ?: lastUnreadEpochSeconds?.toString()
        ?: id
    return "modmail:${id.trim()}:$eventIdentity"
}

internal fun modmailBackgroundUnreadEventKeys(
    conversations: List<RedditModmailConversation>,
): List<String> = conversations
    .asSequence()
    .filter(RedditModmailConversation::unread)
    .map(RedditModmailConversation::modmailBackgroundEventKey)
    .distinct()
    .toList()

/**
 * INBOX08_LOGOUT_FORGETS_ACCOUNT_NOTIFICATIONS_V1 (#147): logout of an account
 * cancels its posted inbox/modmail notifications, drops their records and
 * resets its background baseline (a later sign-in starts fresh, not from the
 * old account's last-seen events). Each part is best effort.
 */
internal fun forgetInboxNotificationsForAccount(context: Context, accountStableId: String) {
    val account = accountStableId.trim()
    if (account.isEmpty()) return
    runCatching { InboxNotificationCenter.cancelForAccount(context, account) }
    runCatching { InboxBackgroundEventStore(context).reset(account) }
}

internal class InboxBackgroundEventStore(
    context: Context,
    private val nowEpochMs: () -> Long = System::currentTimeMillis,
) {
    private val preferences = context.applicationContext.getSharedPreferences(
        INBOX_BACKGROUND_PREFERENCES,
        Context.MODE_PRIVATE,
    )

    fun reset(accountStableId: String) {
        val account = accountStableId.trim()
        require(account.isNotEmpty()) { "Inbox background account stable ID cannot be blank" }
        val suffix = accountPreferenceSuffix(account)
        // A failed write throws; the settings tap reports it and keeps
        // notifications off (LOWUI1_FAILED_NOTIFICATION_BASELINE_IS_NOT_A_CRASH_V1).
        check(
            preferences.edit()
                .remove("$INBOX_BACKGROUND_INITIALIZED_PREFIX$suffix")
                .remove("$INBOX_BACKGROUND_INITIALIZED_PREFIX$suffix$BASELINE_TAKEN_AT_SUFFIX")
                .remove("$INBOX_BACKGROUND_EVENTS_PREFIX$suffix")
                .remove("$MODMAIL_BACKGROUND_INITIALIZED_PREFIX$suffix")
                .remove("$MODMAIL_BACKGROUND_INITIALIZED_PREFIX$suffix$BASELINE_TAKEN_AT_SUFFIX")
                .remove("$MODMAIL_BACKGROUND_EVENTS_PREFIX$suffix")
                .commit(),
        ) {
            "Inbox background event baseline could not be reset"
        }
    }

    /** The account the background check was last scheduled for, or null. */
    fun checkedAccount(): String? = preferences.getString(CHECKED_ACCOUNT_KEY, null)

    fun noteCheckedAccount(accountStableId: String) {
        val account = accountStableId.trim()
        require(account.isNotEmpty()) { "Inbox background account stable ID cannot be blank" }
        val previous = preferences.getString(CHECKED_ACCOUNT_KEY, null)
        if (previous == account) return
        if (previous != null) runCatching { reset(account) }
        preferences.edit().putString(CHECKED_ACCOUNT_KEY, account).apply()
    }

    fun reconcile(
        accountStableId: String,
        currentEventKeys: List<String>,
    ): InboxBackgroundEventDecision =
        reconcileNamespace(
            accountStableId = accountStableId,
            currentEventKeys = currentEventKeys,
            initializedPrefix = INBOX_BACKGROUND_INITIALIZED_PREFIX,
            eventsPrefix = INBOX_BACKGROUND_EVENTS_PREFIX,
        )

    fun reconcileModmail(
        accountStableId: String,
        currentEventKeys: List<String>,
    ): InboxBackgroundEventDecision =
        reconcileNamespace(
            accountStableId = accountStableId,
            currentEventKeys = currentEventKeys,
            initializedPrefix = MODMAIL_BACKGROUND_INITIALIZED_PREFIX,
            eventsPrefix = MODMAIL_BACKGROUND_EVENTS_PREFIX,
        )

    private fun reconcileNamespace(
        accountStableId: String,
        currentEventKeys: List<String>,
        initializedPrefix: String,
        eventsPrefix: String,
    ): InboxBackgroundEventDecision {
        val account = accountStableId.trim()
        require(account.isNotEmpty()) { "Inbox background account stable ID cannot be blank" }
        val suffix = accountPreferenceSuffix(account)
        val initializedKey = "$initializedPrefix$suffix"
        val takenAtKey = "$initializedKey$BASELINE_TAKEN_AT_SUFFIX"
        val eventsKey = "$eventsPrefix$suffix"
        val previous = preferences
            .getString(eventsKey, null)
            .orEmpty()
            .lineSequence()
            .map(String::trim)
            .filter(String::isNotEmpty)
            .toList()
        val now = nowEpochMs()
        val decision = reconcileInboxBackgroundEventHistory(
            initialized = preferences.getBoolean(initializedKey, false) &&
                inboxBackgroundBaselineFresh(preferences.getLong(takenAtKey, 0L), now),
            previousEventKeys = previous,
            currentEventKeys = currentEventKeys,
        )
        check(
            preferences.edit()
                .putBoolean(initializedKey, true)
                .putLong(takenAtKey, now)
                .putString(eventsKey, decision.retainedEventKeys.joinToString("\n"))
                .commit(),
        ) {
            "Inbox background event state could not be persisted"
        }
        return decision
    }

    private fun accountPreferenceSuffix(accountStableId: String): String =
        Base64.encodeToString(
            accountStableId.toByteArray(Charsets.UTF_8),
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING,
        )
}

/**
 * BGSYNCDIAG01_RUNS_ON_A_VALIDATED_NETWORK_V1: CONNECTED alone also accepts a
 * network that cannot reach the internet yet (DNS failures in the reports);
 * from Android 9 the work waits for one Android has validated.
 *
 * BGSYNCVPN01_BACKGROUND_WORK_RUNS_OVER_A_VPN_V1 (owner 2026-10-29: new-post
 * notifications seemed not to work): NetworkRequest.Builder asks for NOT_VPN by
 * default, so behind an always-on VPN (WireGuard for every app) no network ever
 * matched and neither the Inbox sync nor the new-post check ran in the background.
 */
internal fun inboxBackgroundSyncConstraints(): Constraints =
    Constraints.Builder().apply {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            setRequiredNetworkRequest(
                NetworkRequest.Builder()
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                    .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                    .build(),
                NetworkType.CONNECTED,
            )
        } else {
            setRequiredNetworkType(NetworkType.CONNECTED)
        }
    }.build()

internal object InboxBackgroundSyncScheduler {
    fun schedule(
        context: Context,
        accountStableId: String,
    ) {
        val account = accountStableId.trim()
        require(account.isNotEmpty()) { "Inbox background account stable ID cannot be blank" }
        val request = PeriodicWorkRequest.Builder(
            InboxBackgroundSyncWorker::class.java,
            INBOX_BACKGROUND_SYNC_INTERVAL_MINUTES,
            TimeUnit.MINUTES,
        )
            .setConstraints(inboxBackgroundSyncConstraints())
            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                INBOX_BACKGROUND_RETRY_BACKOFF_SECONDS,
                TimeUnit.SECONDS,
            )
            .setInputData(
                Data.Builder()
                    .putString(INBOX_BACKGROUND_ACCOUNT_INPUT, account)
                    .build(),
            )
            .addTag(INBOX_BACKGROUND_SYNC_TAG)
            .build()
        // INBOXAUDIT01_ANOTHER_ACCOUNTS_TURN_RETAKES_THE_BASELINE_V1: the work checks one account at a
        // time; an account that gets it back after another account's turn starts from a new
        // baseline, so what arrived meanwhile (and was not checked) is not announced at once.
        InboxBackgroundEventStore(context).noteCheckedAccount(account)
        WorkManager.getInstance(context.applicationContext)
            .enqueueUniquePeriodicWork(
                INBOX_BACKGROUND_SYNC_UNIQUE_WORK,
                ExistingPeriodicWorkPolicy.UPDATE,
                request,
            )
    }

    // INBOX02_SYNC_ONLY_WITH_NOTIFICATIONS_V1
    /** Cancels the check only while it is still scheduled for [accountStableId] (NOTIFAUDIT01). */
    fun cancelIfStillFor(context: Context, accountStableId: String) {
        val scheduledFor = runCatching { InboxBackgroundEventStore(context).checkedAccount() }.getOrNull()
        if (scheduledFor != null && scheduledFor != accountStableId.trim()) return
        cancel(context)
    }

    fun cancel(context: Context) {
        WorkManager.getInstance(context.applicationContext)
            .cancelUniqueWork(INBOX_BACKGROUND_SYNC_UNIQUE_WORK)
    }
}

// INBOX02_SYNC_ONLY_WITH_NOTIFICATIONS_V1: the only consumer of the
// background sync is inbox notifications (on by default in the main app,
// NOTIFY02_ON_BY_DEFAULT_IN_THE_MAIN_APP_V1).
internal fun inboxNotificationsEnabled(context: Context): Boolean =
    runCatching {
        context.getSharedPreferences(INBOX_SUBSHELL_PREFERENCES, Context.MODE_PRIVATE)
            .getBoolean(SubshellSettings.INBOX_NOTIFICATIONS_ENABLED, INBOX_NOTIFICATIONS_ON_BY_DEFAULT)
    }.getOrDefault(false)

private const val INBOX_SUBSHELL_PREFERENCES = "subshell_preferences"

internal class InboxBackgroundSyncWorker(
    appContext: Context,
    workerParameters: WorkerParameters,
) : CoroutineWorker(appContext, workerParameters) {
    override suspend fun doWork(): Result {
        val account = inputData
            .getString(INBOX_BACKGROUND_ACCOUNT_INPUT)
            ?.trim()
            ?.takeIf(String::isNotEmpty)
            ?: return Result.success()

        // ISSUE272_INBOX_STATUS_IN_THE_REPORT_V1: what this check found, for the report.
        val inboxStatus = InboxDiagnosticStatusStore(applicationContext)
        fun recordCheck(summary: InboxCheckSummary) {
            inboxStatus.record(INBOX_STATUS_BACKGROUND, summary)
        }
        fun recordCheck(outcome: String) = recordCheck(InboxCheckSummary(System.currentTimeMillis(), outcome))

        // INBOX02_SYNC_ONLY_WITH_NOTIFICATIONS_V1: work scheduled before
        // notifications were turned off stops itself without syncing.
        if (!inboxNotificationsEnabled(applicationContext)) {
            Log.d(INBOX_BACKGROUND_LOG_TAG, "notifications-off account=$account")
            recordCheck("notifications_off")
            InboxBackgroundSyncScheduler.cancel(applicationContext)
            return Result.success()
        }
        Log.d(INBOX_BACKGROUND_LOG_TAG, "start account=$account")
        val diagnosticStore = DiagnosticEventStore(applicationContext)
        // INBOX07_PRUNE_RECORDS_ONCE_PER_RUN_V1: before this run posts anything.
        runCatching { InboxNotificationCenter.pruneRecordsOfNotificationsNotShown(applicationContext) }

        val runtime = runCatching {
            AuthApplicationRuntimeFactory.create(applicationContext)
        }.getOrElse {
            Log.d(INBOX_BACKGROUND_LOG_TAG, "runtime-unavailable account=$account")
            recordCheck("runtime_unavailable")
            diagnosticStore.recordBackgroundFailureSafely(
                scopeKey = "inbox_background_runtime",
                details = FailureDetails(
                    retryable = false,
                    localKind = LocalFailureKind.CONFIGURATION,
                ),
            )
            return Result.success()
        }
        // INBOX02_SYNC_ONLY_WITH_NOTIFICATIONS_V1: an account that was logged
        // out or removed is no longer synced.
        val accountStillSignedIn = inboxWorkerAccountSignedIn(runtime.accountSessionDirectory, account)
        if (accountStillSignedIn == false) {
            Log.d(INBOX_BACKGROUND_LOG_TAG, "account-gone account=$account")
            recordCheck("account_gone")
            // NOTIFAUDIT01_A_STALE_CHECK_LEAVES_THE_NEW_ACCOUNTS_SCHEDULE_V1 (code review
            // 2026-11-24): by now the unique work may be the next account's (UPDATE keeps the
            // name); only a schedule that is still this account's is cancelled.
            InboxBackgroundSyncScheduler.cancelIfStillFor(applicationContext, account)
            return Result.success()
        }
        val eventStore = InboxBackgroundEventStore(applicationContext)
        // BGSYNCDIAG01_TRANSIENT_NETWORK_FAILURE_RETRIES_V1: a network that was
        // not usable yet is tried again with backoff instead of in 15 minutes.
        var transientNetworkFailure = false

        val inboxLoader = runtime.redditInboxLoader
        if (inboxLoader == null) {
            Log.d(INBOX_BACKGROUND_LOG_TAG, "inbox-loader-unavailable account=$account")
            recordCheck("loader_unavailable")
            diagnosticStore.recordBackgroundFailureSafely(
                scopeKey = "inbox_background_loader",
                details = FailureDetails(
                    retryable = false,
                    localKind = LocalFailureKind.CONFIGURATION,
                ),
            )
        } else {
            // INBOX01_BACKGROUND_SYNC_RETHROWS_CANCELLATION_V1
            val refreshed = runCatching {
                inboxLoader.synchronize(account)
            }.onFailure { failure ->
                if (failure is CancellationException) throw failure
            }.getOrElse { failure ->
                Log.d(
                    INBOX_BACKGROUND_LOG_TAG,
                    "inbox-sync-exception account=$account class=${failure.javaClass.simpleName}",
                )
                val details = backgroundSyncFailureDetails(failure)
                if (details.isTransientNetworkFailure()) transientNetworkFailure = true
                diagnosticStore.recordBackgroundFailureSafely(
                    scopeKey = "inbox_background_sync",
                    details = details,
                )
                recordCheck("failed")
                null
            }
            when (refreshed) {
                is AuthenticatedRedditInboxResult.Loaded -> {
                    // INBOXSSOT01_REFRESH_KEEPS_THE_OLDER_PAGES_V1: the stored
                    // pages below the fresh one may be old (an unread row
                    // appended weeks ago); only what Reddit just sent can be news.
                    val freshIds = refreshed.snapshot.freshItemIds
                    val freshItems = refreshed.snapshot.items.filter { item -> freshIds == null || item.id in freshIds }
                    // LOW_INBOX_WORKER_CLEARS_READ_NOTIFICATIONS_V1 (OCB-561):
                    // items read elsewhere leave the shade without the app open.
                    runCatching {
                        InboxNotificationCenter.reconcileInboxReadState(
                            context = applicationContext,
                            accountStableId = account,
                            items = freshItems,
                            locallySeenIds = refreshed.snapshot.locallySeenIds,
                            readMutationItemIds = emptySet(),
                        )
                    }
                    val currentKeys = inboxBackgroundUnreadEventKeys(
                        items = freshItems,
                        locallySeenIds = refreshed.snapshot.locallySeenIds,
                    )
                    val decision = runCatching {
                        eventStore.reconcile(
                            accountStableId = account,
                            currentEventKeys = currentKeys,
                        )
                    }.getOrElse {
                        Log.d(INBOX_BACKGROUND_LOG_TAG, "inbox-state-failed account=$account")
                        diagnosticStore.recordBackgroundFailureSafely(
                            scopeKey = "inbox_background_state",
                            details = FailureDetails(
                                retryable = false,
                                localKind = LocalFailureKind.STORAGE,
                            ),
                        )
                        null
                    }
                    if (decision == null) {
                        recordCheck(
                            inboxCheckSummary(
                                atEpochMs = System.currentTimeMillis(),
                                outcome = "state_failed",
                                items = refreshed.snapshot.items,
                                fresh = freshItems.size,
                            ),
                        )
                    }
                    if (decision != null) {
                        if (!decision.initializedBefore) {
                            Log.d(
                                INBOX_BACKGROUND_LOG_TAG,
                                "inbox-baseline account=$account unread=${currentKeys.size}",
                            )
                            // The first check only learns what is there; it notifies nothing.
                            recordCheck(
                                inboxCheckSummary(
                                    atEpochMs = System.currentTimeMillis(),
                                    outcome = "baseline",
                                    items = refreshed.snapshot.items,
                                    fresh = freshItems.size,
                                ),
                            )
                        } else {
                            val posted = InboxNotificationCenter.postNewEvents(
                                context = applicationContext,
                                accountStableId = account,
                                items = freshItems,
                                locallySeenIds = refreshed.snapshot.locallySeenIds,
                                newEventKeys = decision.newEventKeys,
                            )
                            Log.d(
                                INBOX_BACKGROUND_LOG_TAG,
                                "inbox-applied account=$account unread=${currentKeys.size} new=${decision.newEventKeys.size} posted=$posted",
                            )
                            recordCheck(
                                inboxCheckSummary(
                                    atEpochMs = System.currentTimeMillis(),
                                    outcome = "checked",
                                    items = refreshed.snapshot.items,
                                    fresh = freshItems.size,
                                    newEvents = decision.newEventKeys.size,
                                    posted = posted,
                                ),
                            )
                        }
                    }
                }
                AuthenticatedRedditInboxResult.AuthorizationRequired -> {
                    Log.d(INBOX_BACKGROUND_LOG_TAG, "inbox-authorization-required account=$account")
                    recordCheck("authorization_required")
                    diagnosticStore.recordBackgroundAuthorizationRequiredSafely(
                        scopeKey = "inbox_background_authorization",
                    )
                }
                AuthenticatedRedditInboxResult.NotCached -> {
                    Log.d(INBOX_BACKGROUND_LOG_TAG, "inbox-not-cached account=$account")
                    recordCheck("not_cached")
                }
                is AuthenticatedRedditInboxResult.Failed -> {
                    Log.d(
                        INBOX_BACKGROUND_LOG_TAG,
                        "inbox-failed account=$account kind=${refreshed.kind.name.lowercase()}",
                    )
                    val details = refreshed.details ?: FailureDetails(
                        retryable = refreshed.retryable,
                    )
                    if (details.isTransientNetworkFailure()) transientNetworkFailure = true
                    diagnosticStore.recordBackgroundFailureSafely(
                        scopeKey = "inbox_background_sync",
                        details = details,
                    )
                    recordCheck("failed")
                }
                null -> Unit
            }
        }
        // ISSUE267_INBOX_AND_POSTS_WIDGETS_V1: the stored Inbox may have changed.
        io.github.brealorg.subshell.widget.SubshellWidgets.refresh(applicationContext)

        // LOW_INBOX_WORKER_SKIPS_UNWANTED_MODMAIL_V1 (OCB-562): with Modmail
        // notifications off nothing is fetched.
        val modmailLoader = runtime.redditModmailLoader
        if (!InboxNotificationCenter.modmailNotificationsWanted(applicationContext)) {
            Log.d(INBOX_BACKGROUND_LOG_TAG, "modmail-off account=$account")
        } else if (modmailLoader == null) {
            Log.d(INBOX_BACKGROUND_LOG_TAG, "modmail-loader-unavailable account=$account")
            diagnosticStore.recordBackgroundFailureSafely(
                scopeKey = "modmail_background_loader",
                details = FailureDetails(
                    retryable = false,
                    localKind = LocalFailureKind.CONFIGURATION,
                ),
            )
        } else {
            val unreadResult = runCatching {
                modmailLoader.loadUnread(account)
            }.onFailure { failure ->
                if (failure is CancellationException) throw failure
            }.getOrElse { failure ->
                Log.d(
                    INBOX_BACKGROUND_LOG_TAG,
                    "modmail-sync-exception account=$account class=${failure.javaClass.simpleName}",
                )
                val details = backgroundSyncFailureDetails(failure)
                if (details.isTransientNetworkFailure()) transientNetworkFailure = true
                diagnosticStore.recordBackgroundFailureSafely(
                    scopeKey = "modmail_background_sync",
                    details = details,
                )
                null
            }
            when (unreadResult) {
                is AuthenticatedRedditModmailUnreadResult.Loaded -> {
                    runCatching {
                        InboxNotificationCenter.reconcileModmailUnreadList(
                            context = applicationContext,
                            accountStableId = account,
                            unreadConversations = unreadResult.conversations,
                        )
                    }
                    val currentKeys = modmailBackgroundUnreadEventKeys(
                        unreadResult.conversations,
                    )
                    val decision = runCatching {
                        eventStore.reconcileModmail(
                            accountStableId = account,
                            currentEventKeys = currentKeys,
                        )
                    }.getOrElse {
                        Log.d(INBOX_BACKGROUND_LOG_TAG, "modmail-state-failed account=$account")
                        diagnosticStore.recordBackgroundFailureSafely(
                            scopeKey = "modmail_background_state",
                            details = FailureDetails(
                                retryable = false,
                                localKind = LocalFailureKind.STORAGE,
                            ),
                        )
                        null
                    }
                    if (decision != null) {
                        if (!decision.initializedBefore) {
                            Log.d(
                                INBOX_BACKGROUND_LOG_TAG,
                                "modmail-baseline account=$account unread=${currentKeys.size}",
                            )
                        } else {
                            val posted = InboxNotificationCenter.postNewModmailEvents(
                                context = applicationContext,
                                accountStableId = account,
                                conversations = unreadResult.conversations,
                                newEventKeys = decision.newEventKeys,
                            )
                            Log.d(
                                INBOX_BACKGROUND_LOG_TAG,
                                "modmail-applied account=$account unread=${currentKeys.size} new=${decision.newEventKeys.size} posted=$posted",
                            )
                        }
                    }
                }
                AuthenticatedRedditModmailUnreadResult.AuthorizationRequired -> {
                    Log.d(
                        INBOX_BACKGROUND_LOG_TAG,
                        "modmail-authorization-required account=$account",
                    )
                    // OCB-562: Modmail's scope is asked for only when a
                    // moderator opens Modmail; without it this is the normal
                    // state (most accounts moderate nothing), not a failure to
                    // record every 15 minutes.
                }
                is AuthenticatedRedditModmailUnreadResult.Failed -> {
                    Log.d(
                        INBOX_BACKGROUND_LOG_TAG,
                        "modmail-failed account=$account kind=${unreadResult.kind.name.lowercase()}",
                    )
                    val details = unreadResult.details ?: FailureDetails(
                        httpStatusCode = unreadResult.httpStatusCode,
                        retryable = unreadResult.retryable,
                    )
                    if (details.isTransientNetworkFailure()) transientNetworkFailure = true
                    diagnosticStore.recordBackgroundFailureSafely(
                        scopeKey = "modmail_background_sync",
                        details = details,
                    )
                }
                null -> Unit
            }
        }

        return if (backgroundSyncRetries(transientNetworkFailure, runAttemptCount)) {
            Log.d(INBOX_BACKGROUND_LOG_TAG, "retry account=$account attempt=$runAttemptCount")
            Result.retry()
        } else {
            Result.success()
        }
    }
}

/**
 * BGSYNCDIAG01_EXCEPTIONS_ARE_CLASSIFIED_V1: an exception from a background
 * sync step is recorded by what it is (network, storage, security, decoding)
 * instead of "unknown", so a diagnostic report says what failed. A database
 * error arrives wrapped in ExecutionException from the cache's executor.
 */
internal fun backgroundSyncFailureDetails(failure: Throwable): FailureDetails {
    val cause = (failure as? ExecutionException)?.cause ?: failure
    return when (cause) {
        is IOException -> FailureDetails(retryable = true, transportKind = cause.toNetworkTransportFailureKind())
        is SQLException -> FailureDetails(retryable = true, localKind = LocalFailureKind.STORAGE)
        is GeneralSecurityException, is SecurityException ->
            FailureDetails(retryable = true, localKind = LocalFailureKind.SECURITY)
        is SerializationException -> FailureDetails(retryable = false, localKind = LocalFailureKind.DECODING)
        // DIAG04_EXCEPTION_CLASS_V1: what it was, by class name only.
        else -> FailureDetails(retryable = true, localKind = LocalFailureKind.UNKNOWN).withExceptionClass(cause)
    }
}

/** A transient network failure is retried, at most [INBOX_BACKGROUND_TRANSIENT_RETRIES] times per period. */
internal fun backgroundSyncRetries(transientNetworkFailure: Boolean, runAttemptCount: Int): Boolean =
    transientNetworkFailure && runAttemptCount < INBOX_BACKGROUND_TRANSIENT_RETRIES

internal fun FailureDetails.isTransientNetworkFailure(): Boolean =
    transportKind != null && retryable != false

private fun DiagnosticEventStore.recordBackgroundFailureSafely(
    scopeKey: String,
    details: FailureDetails?,
) {
    runCatching {
        recordBackgroundFailure(
            scopeKey = scopeKey,
            details = details,
        )
    }
}

private fun DiagnosticEventStore.recordBackgroundAuthorizationRequiredSafely(
    scopeKey: String,
) {
    runCatching {
        recordBackgroundAuthorizationRequired(scopeKey = scopeKey)
    }
}

internal const val INBOX_BACKGROUND_SYNC_INTERVAL_MINUTES = 15L
internal const val INBOX_BACKGROUND_TRANSIENT_RETRIES = 3
internal const val INBOX_BACKGROUND_RETRY_BACKOFF_SECONDS = 30L
internal const val INBOX_BACKGROUND_EVENT_HISTORY_LIMIT = 512
internal const val INBOX_BACKGROUND_ACCOUNT_INPUT = "account_stable_id"
internal const val INBOX_BACKGROUND_SYNC_TAG = "subshell-inbox-background-sync"
internal const val INBOX_BACKGROUND_SYNC_UNIQUE_WORK = "subshell-inbox-background-sync-active-account"
private const val INBOX_BACKGROUND_PREFERENCES = "subshell_inbox_background"
private const val BASELINE_TAKEN_AT_SUFFIX = "@at"

private const val CHECKED_ACCOUNT_KEY = "checked_account"

/**
 * LOW_INBOX_STALE_BASELINE_IS_RETAKEN_V1 (OCB-557): a baseline older than this
 * no longer says what the reader has seen; it is retaken silently instead of
 * announcing everything that arrived since as new. A baseline without a time
 * (written before this rule) or from the future counts as stale too.
 *
 * INBOXAUDIT01_A_CHECK_HELD_BACK_BY_ANDROID_STILL_NOTIFIES_V1 (code review 2026-11-24): this was
 * 2 hours, but Android holds the 15-minute check for many hours in Doze, in the App Standby
 * buckets or without a network, so a night's messages were never notified. The two cases the age
 * stood for have their own resets now: another account's turn (noteCheckedAccount) and
 * notifications turned on again (the settings switch); the age is only a last limit.
 */
internal const val INBOX_BACKGROUND_BASELINE_MAX_AGE_MS = 7L * 24L * 60L * 60L * 1_000L

internal fun inboxBackgroundBaselineFresh(takenAtEpochMs: Long, nowEpochMs: Long): Boolean =
    takenAtEpochMs > 0L &&
        takenAtEpochMs <= nowEpochMs + 5L * 60L * 1_000L &&
        nowEpochMs - takenAtEpochMs <= INBOX_BACKGROUND_BASELINE_MAX_AGE_MS
private const val INBOX_BACKGROUND_INITIALIZED_PREFIX = "initialized:"
private const val INBOX_BACKGROUND_EVENTS_PREFIX = "events:"
private const val MODMAIL_BACKGROUND_INITIALIZED_PREFIX = "modmail_initialized:"
private const val MODMAIL_BACKGROUND_EVENTS_PREFIX = "modmail_events:"
private const val INBOX_BACKGROUND_LOG_TAG = "subshell-inbox-bg"

// INBOX06_WORKER_WAITS_FOR_ACCOUNT_DIRECTORY_V1: the worker's runtime is new,
// so it waits for the stored accounts before deciding the account is gone
// (the placeholder snapshot holds none and cancelled every sync). Null when
// it cannot tell, which never cancels.
internal suspend fun inboxWorkerAccountSignedIn(
    directory: AccountSessionDirectory?,
    accountStableId: String,
): Boolean? {
    val snapshot = directory ?: return null
    val hydrated = try {
        snapshot.hydratedSnapshot()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        return null
    }
    return hydrated.accounts.any { candidate ->
        candidate.stableId == accountStableId &&
            candidate.source == AccountSessionSource.AUTHENTICATED
    }
}

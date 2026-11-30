package io.github.brealorg.subshell.communityposts

import io.github.brealorg.subshell.data.auth.CommunityReadFailure
import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequest
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.brealorg.subshell.auth.AuthApplicationRuntimeFactory
import io.github.brealorg.subshell.data.account.AccountSessionDirectory
import io.github.brealorg.subshell.data.auth.AuthenticatedRedditCommunityNewPostsLoader
import io.github.brealorg.subshell.data.auth.CommunityComment
import io.github.brealorg.subshell.data.diagnostics.DiagnosticEventStore
import io.github.brealorg.subshell.data.error.FailureDetails
import io.github.brealorg.subshell.data.error.LocalFailureKind
import io.github.brealorg.subshell.data.privateprefs.SealedKeysPreferences
import io.github.brealorg.subshell.inbox.INBOX_BACKGROUND_RETRY_BACKOFF_SECONDS
import io.github.brealorg.subshell.inbox.INBOX_BACKGROUND_SYNC_INTERVAL_MINUTES
import io.github.brealorg.subshell.inbox.backgroundSyncFailureDetails
import io.github.brealorg.subshell.inbox.backgroundSyncRetries
import io.github.brealorg.subshell.inbox.inboxBackgroundSyncConstraints
import io.github.brealorg.subshell.data.account.AccountSessionSource
import io.github.brealorg.subshell.inbox.isTransientNetworkFailure
import io.github.brealorg.subshell.media.RemoteImageLoader
import io.github.brealorg.subshell.media.RemoteMediaLoadResult
import io.github.brealorg.subshell.model.Post
import io.github.brealorg.subshell.ui.SubshellSettings
import io.github.brealorg.subshell.ui.activeMutedCommunityNamesAt
import io.github.brealorg.subshell.ui.communityMutesPreferenceKey
import io.github.brealorg.subshell.ui.decodeCommunityMutes
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException

// ISSUE239_BACKGROUND_CHECK_FOR_NEW_POSTS_V1: every 15 minutes (Android's
// minimum) while the active signed-in account watches a community; the same
// network rules and retries as the Inbox background sync (BGSYNCDIAG01).
internal object CommunityPostCheckScheduler {
    fun schedule(context: Context, accountStableId: String) {
        val account = accountStableId.trim()
        require(account.isNotEmpty()) { "Community post check account stable ID cannot be blank" }
        val request = PeriodicWorkRequest.Builder(
            CommunityPostCheckWorker::class.java,
            INBOX_BACKGROUND_SYNC_INTERVAL_MINUTES,
            TimeUnit.MINUTES,
        )
            .setConstraints(inboxBackgroundSyncConstraints())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, INBOX_BACKGROUND_RETRY_BACKOFF_SECONDS, TimeUnit.SECONDS)
            .setInputData(Data.Builder().putString(COMMUNITY_POST_CHECK_ACCOUNT_INPUT, account).build())
            .addTag(COMMUNITY_POST_CHECK_TAG)
            .build()
        scheduledAccountPreferences(context).edit().putString(SCHEDULED_ACCOUNT_KEY, communityAccountKey(account)).apply()
        WorkManager.getInstance(context.applicationContext)
            .enqueueUniquePeriodicWork(COMMUNITY_POST_CHECK_UNIQUE_WORK, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    /**
     * NOTIFAUDIT01_A_STALE_CHECK_LEAVES_THE_NEW_ACCOUNTS_SCHEDULE_V1 (code review 2026-11-24): a
     * run that started for the old account cancelled the unique work by name, which by then was
     * the new account's (UPDATE keeps the name and does not stop a running worker); it cancels
     * only a schedule that is still its own.
     */
    fun cancelIfStillFor(context: Context, accountStableId: String) {
        val scheduled = scheduledAccountPreferences(context).getString(SCHEDULED_ACCOUNT_KEY, null)
        if (scheduled != null && scheduled != communityAccountKey(accountStableId.trim())) return
        cancel(context)
    }

    private fun scheduledAccountPreferences(context: Context) =
        context.applicationContext.getSharedPreferences(COMMUNITY_POST_CHECK_PREFERENCES, Context.MODE_PRIVATE)

    fun cancel(context: Context) {
        WorkManager.getInstance(context.applicationContext).cancelUniqueWork(COMMUNITY_POST_CHECK_UNIQUE_WORK)
    }
}

/** The outcome of one check, apart from the worker so it can be tested without WorkManager. */
internal data class CommunityPostCheckRun(val posted: Int, val transientNetworkFailure: Boolean)

/**
 * Checks each watched, unmuted community of [accountStableId] once: a silent
 * baseline the first time, afterwards a notification for each new post, and
 * with [includeComments] for each new comment. Nothing by [ownUsername] notifies.
 */
internal suspend fun runCommunityPostCheck(
    accountStableId: String,
    watched: List<String>,
    mutedNames: Set<String>,
    loader: AuthenticatedRedditCommunityNewPostsLoader,
    seen: CommunityPostSeenStore,
    nowEpochMillis: Long,
    recordFailure: (FailureDetails) -> Unit,
    notify: suspend (communityName: String, posts: List<Post>) -> Int,
    ownUsername: String? = null,
    includeComments: Boolean = false,
    notifyComments: suspend (communityName: String, comments: List<CommunityComment>) -> Int = { _, _ -> 0 },
    // ISSUE322_WHAT_A_WATCHED_COMMUNITY_BROUGHT_IS_KEPT_V1: what each community brought, kept for
    // Inbox › Activity whether or not a notification was posted.
    record: (List<CommunityActivityEntry>) -> Unit = {},
): CommunityPostCheckRun {
    seen.forgetAllBut(accountStableId, watched)
    var posted = 0
    var transient = false
    suspend fun <T> readOrRecord(read: suspend () -> T?): T? = try {
        read()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        val details = (failure as? CommunityReadFailure)?.details ?: backgroundSyncFailureDetails(failure)
        if (details.isTransientNetworkFailure()) transient = true
        recordFailure(details)
        null
    }
    watched
        .filterNot { name -> mutedNames.any { it.equals(name, ignoreCase = true) } }
        .forEach { community ->
            val posts = readOrRecord { loader.load(accountStableId, community) }
            if (posts != null) {
                val check = checkForNewPosts(posts, seen.watermark(accountStableId, community, nowEpochMillis), ownUsername)
                record(check.newPosts.map { it.communityActivityEntry(community, nowEpochMillis) })
                posted += notify(community, check.newPosts)
                seen.save(accountStableId, community, check.watermark, nowEpochMillis)
            }
            // ISSUE239_NEW_COMMENTS_IN_A_WATCHED_COMMUNITY_V1: only while the
            // setting is on; turned on again later, the old watermark is too old
            // and the first check is a silent baseline.
            if (!includeComments) return@forEach
            val comments = readOrRecord { loader.loadComments(accountStableId, community) } ?: return@forEach
            val stream = CommunityStream.COMMENTS
            val commentCheck = checkForNewComments(
                comments,
                seen.watermark(accountStableId, community, nowEpochMillis, stream),
                ownUsername,
            )
            record(commentCheck.newComments.map { it.communityActivityEntry(community, nowEpochMillis) })
            posted += notifyComments(community, commentCheck.newComments)
            seen.save(accountStableId, community, commentCheck.watermark, nowEpochMillis, stream)
        }
    return CommunityPostCheckRun(posted = posted, transientNetworkFailure = transient)
}

internal class CommunityPostCheckWorker(
    appContext: Context,
    workerParameters: WorkerParameters,
) : CoroutineWorker(appContext, workerParameters) {
    override suspend fun doWork(): Result {
        val account = inputData.getString(COMMUNITY_POST_CHECK_ACCOUNT_INPUT)
            ?.trim()?.takeIf(String::isNotEmpty)
            ?: return Result.success()
        // NOTIFAUDIT01_AN_UNREADABLE_WATCH_LIST_IS_NOT_AN_EMPTY_ONE_V1: an unreadable list keeps
        // the schedule; the next run reads it again.
        val watched = readWatchedCommunityNames(applicationContext, account) ?: return Result.success()
        if (watched.isEmpty()) {
            CommunityPostCheckScheduler.cancelIfStillFor(applicationContext, account)
            return Result.success()
        }
        // ISSUE322_ACTIVITY_WORKS_WITHOUT_NOTIFICATIONS_V1: without the permission the check still
        // runs and fills Inbox › Activity; it only posts nothing to the shade.
        val diagnostics = DiagnosticEventStore(applicationContext)
        val runtime = runCatching { AuthApplicationRuntimeFactory.create(applicationContext) }.getOrElse {
            diagnostics.recordSafely(FailureDetails(retryable = false, localKind = LocalFailureKind.CONFIGURATION))
            return Result.success()
        }
        // Also reads the account directory, which the loader needs (it checks the active account).
        val workerAccount = communityWorkerAccount(runtime.accountSessionDirectory, account)
        if (workerAccount.signedIn == false) {
            CommunityPostCheckScheduler.cancelIfStillFor(applicationContext, account)
            return Result.success()
        }
        val loader = runtime.redditCommunityNewPostsLoader ?: run {
            diagnostics.recordSafely(FailureDetails(retryable = false, localKind = LocalFailureKind.CONFIGURATION))
            return Result.success()
        }
        val now = System.currentTimeMillis()
        val ownUsername = workerAccount.username
        // ISSUE316_THE_COMMUNITY_ICON_IS_THE_LARGE_ICON_V1: read once per
        // community and run, only when something will be shown with it.
        val icons = mutableMapOf<String, Bitmap?>()
        suspend fun iconFor(community: String, anyWithIcon: Boolean): Bitmap? {
            if (!anyWithIcon || !CommunityPostNotificationCenter.showsContent(applicationContext, account, community)) {
                return null
            }
            return icons.getOrLoad(community.lowercase()) {
                communityNotificationIcon(applicationContext, community) { name -> loader.loadIconUrl(account, name) }
            }
        }
        val activity = CommunityActivityStore(applicationContext)
        val run = runCommunityPostCheck(
            accountStableId = account,
            watched = watched,
            mutedNames = mutedCommunityNames(account, now),
            loader = loader,
            seen = CommunityPostSeenStore(applicationContext),
            nowEpochMillis = now,
            recordFailure = { details -> diagnostics.recordSafely(details) },
            notify = { community, posts ->
                val icon = iconFor(community, posts.any { !it.nsfw })
                CommunityPostNotificationCenter.postNewPosts(applicationContext, account, community, posts, icon)
            },
            ownUsername = ownUsername,
            includeComments = newCommentNotificationsEnabled(applicationContext),
            record = { found -> activity.record(account, found, now) },
            notifyComments = { community, comments ->
                val icon = iconFor(community, comments.any { !it.nsfw })
                CommunityPostNotificationCenter.postNewComments(applicationContext, account, community, comments, icon)
            },
        )
        Log.d(COMMUNITY_POST_CHECK_LOG_TAG, "checked communities=${watched.size} posted=${run.posted}")
        return if (backgroundSyncRetries(run.transientNetworkFailure, runAttemptCount)) Result.retry() else Result.success()
    }

    private fun mutedCommunityNames(account: String, now: Long): Set<String> = runCatching {
        val stored = SealedKeysPreferences.of(applicationContext)
            .getStringSet(communityMutesPreferenceKey(account), emptySet())
            .orEmpty()
        activeMutedCommunityNamesAt(decodeCommunityMutes(stored), now)
    }.getOrDefault(emptySet())

    private fun DiagnosticEventStore.recordSafely(details: FailureDetails) {
        runCatching { recordBackgroundFailure(scopeKey = COMMUNITY_POST_CHECK_SCOPE, details = details) }
    }
}

/**
 * ISSUE316_THE_COMMUNITY_ICON_IS_THE_LARGE_ICON_V1: the community's icon as a
 * square notification large icon, or null; a failed read only leaves it out.
 */
internal suspend fun communityNotificationIcon(
    context: Context,
    communityName: String,
    loadBitmap: suspend (url: String) -> Bitmap? = { url ->
        (RemoteImageLoader.load(url) as? RemoteMediaLoadResult.Ready)?.value
    },
    loadIconUrl: suspend (communityName: String) -> String?,
): Bitmap? = try {
    loadIconUrl(communityName)
        ?.let { url -> loadBitmap(url) }
        ?.let { bitmap ->
            squareLargeIcon(
                bitmap,
                context.resources.getDimensionPixelSize(android.R.dimen.notification_large_icon_width),
            )
        }
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: Exception) {
    null
}

/** Centre-cropped to a square of [sizePx] (Google: square for anything that is not a person). */
internal fun squareLargeIcon(bitmap: Bitmap, sizePx: Int): Bitmap? {
    if (bitmap.width <= 0 || bitmap.height <= 0 || sizePx <= 0) return null
    val side = minOf(bitmap.width, bitmap.height)
    val square = Bitmap.createBitmap(bitmap, (bitmap.width - side) / 2, (bitmap.height - side) / 2, side, side)
    return if (side == sizePx) square else Bitmap.createScaledBitmap(square, sizePx, sizePx, true)
}

/**
 * NOTIFAUDIT01_A_COMMUNITY_ICON_IS_READ_ONCE_PER_RUN_V1 (code review 2026-11-24): getOrPut does not
 * keep a null, so a community without an icon (or with a failed read) was read again for its
 * comments in the same run; a null answer is remembered too.
 */
internal suspend fun <V : Any> MutableMap<String, V?>.getOrLoad(key: String, load: suspend () -> V?): V? {
    if (containsKey(key)) return get(key)
    return load().also { value -> put(key, value) }
}

/** Whether the worker's account is still signed in (null: unknown), and its Reddit name. */
internal data class CommunityWorkerAccount(val signedIn: Boolean?, val username: String?)

/**
 * NOTIFAUDIT01_THE_ACCOUNT_DIRECTORY_IS_READ_ONCE_PER_RUN_V1 (code review 2026-11-24): "signed in"
 * and the account's own name (so its own posts never notify) came from two hydrations of the
 * directory per run; one is enough.
 */
internal suspend fun communityWorkerAccount(
    directory: AccountSessionDirectory?,
    accountStableId: String,
): CommunityWorkerAccount {
    val snapshot = try {
        directory?.hydratedSnapshot()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    } ?: return CommunityWorkerAccount(signedIn = null, username = null)
    val entry = snapshot.accounts.firstOrNull { candidate ->
        candidate.stableId == accountStableId && candidate.source == AccountSessionSource.AUTHENTICATED
    }
    return CommunityWorkerAccount(signedIn = entry != null, username = entry?.username)
}

// ISSUE239_NEW_COMMENTS_IN_A_WATCHED_COMMUNITY_V1: off by default (owner).
internal fun newCommentNotificationsEnabled(context: Context): Boolean =
    runCatching {
        context.getSharedPreferences(COMMUNITY_POST_WATCH_PREFERENCES, Context.MODE_PRIVATE)
            .getBoolean(SubshellSettings.NOTIFY_NEW_COMMENTS, false)
    }.getOrDefault(false)

// The scope names the community subsystem, never a community (DIAG04 action token).
internal const val COMMUNITY_POST_CHECK_SCOPE = "community_posts_background_check"
private const val COMMUNITY_POST_CHECK_ACCOUNT_INPUT = "account_stable_id"
private const val COMMUNITY_POST_CHECK_TAG = "subshell-community-post-check"
internal const val COMMUNITY_POST_CHECK_UNIQUE_WORK = "subshell-community-post-check-active-account"
private const val COMMUNITY_POST_CHECK_LOG_TAG = "SubshellCommunityPosts"

internal const val COMMUNITY_POST_CHECK_PREFERENCES = "subshell_community_post_check"
private const val SCHEDULED_ACCOUNT_KEY = "scheduled_account"

/** ISSUE322: a new post as Activity keeps it. */
internal fun Post.communityActivityEntry(community: String, foundAtEpochMillis: Long): CommunityActivityEntry {
    val bare = id.trim().removePrefix("t3_")
    return CommunityActivityEntry(
        stream = CommunityStream.POSTS,
        community = community,
        thingId = bare,
        postId = bare,
        title = title,
        author = author,
        permalink = permalink,
        nsfw = nsfw,
        foundAtEpochMillis = foundAtEpochMillis,
    )
}

/** ISSUE322: a new comment as Activity keeps it; its post id comes from the permalink. */
internal fun CommunityComment.communityActivityEntry(community: String, foundAtEpochMillis: Long): CommunityActivityEntry {
    val bare = id.trim().removePrefix("t1_")
    val postId = permalink?.let { link -> Regex("/comments/([A-Za-z0-9]+)/").find(link)?.groupValues?.get(1) }.orEmpty()
    return CommunityActivityEntry(
        stream = CommunityStream.COMMENTS,
        community = community,
        thingId = "t1_$bare",
        postId = postId,
        title = postTitle,
        excerpt = body.replace('\n', ' ').trim().take(COMMUNITY_ACTIVITY_EXCERPT_LENGTH),
        author = author,
        permalink = permalink,
        nsfw = nsfw,
        foundAtEpochMillis = foundAtEpochMillis,
    )
}

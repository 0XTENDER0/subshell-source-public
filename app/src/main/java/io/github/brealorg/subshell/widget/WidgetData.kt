package io.github.brealorg.subshell.widget

import android.content.Context
import androidx.core.content.edit
import io.github.brealorg.subshell.applock.AppLockSettingsStore
import io.github.brealorg.subshell.applock.hidesNotificationContent
import io.github.brealorg.subshell.auth.AuthApplicationRuntimeFactory
import io.github.brealorg.subshell.data.RedditMainFeed
import io.github.brealorg.subshell.data.RepositoryQueryKey
import io.github.brealorg.subshell.data.account.AccountSessionSource
import io.github.brealorg.subshell.data.cache.processRuntimeCacheStore
import io.github.brealorg.subshell.data.normalizeRedditCommunityName
import io.github.brealorg.subshell.data.privateprefs.SealedKeysPreferences
import io.github.brealorg.subshell.data.scopedToAccount
import io.github.brealorg.subshell.model.Community
import io.github.brealorg.subshell.ui.SubshellSettings
import io.github.brealorg.subshell.ui.activeMutedCommunityNamesAt
import io.github.brealorg.subshell.ui.communityMutesPreferenceKey
import io.github.brealorg.subshell.ui.decodeCommunityMutes
import io.github.brealorg.subshell.ui.hiddenCommunityNamesPreferenceKey
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private const val SUBSHELL_PREFERENCES = "subshell_preferences"

/**
 * ISSUE267_WIDGETS_SHOW_WHAT_THE_APP_HAS_STORED_V1: reads for the widgets,
 * all from this device's stores, off the main thread. Nothing here talks to
 * Reddit.
 */
internal object SubshellWidgetData {
    /**
     * The active account when it is a signed-in Reddit account, as the app's runtime sees it.
     * OFFLINEAUDIT01_THE_ACCOUNT_IS_READ_ONCE_PER_REFRESH_V1 (code review 2026-11-26): every widget
     * draw built a whole sign-in runtime (Keystore reads with retries, auth-file housekeeping);
     * the answer is now kept for one refresh ([SubshellWidgets.revision]) and shared by every
     * widget drawn in it.
     */
    suspend fun activeAccount(context: Context): String? =
        activeAccount(SubshellWidgets.revision.value) { readActiveAccount(context) }

    private val accountLock = kotlinx.coroutines.sync.Mutex()
    private var accountRead: Pair<Long, String?>? = null

    internal suspend fun activeAccount(revision: Long, read: suspend () -> String?): String? =
        accountLock.withLock {
            val kept = accountRead
            if (kept != null && kept.first == revision) {
                kept.second
            } else {
                read().also { account -> accountRead = revision to account }
            }
        }

    internal fun forgetAccountForTest() {
        accountRead = null
    }

    private suspend fun readActiveAccount(context: Context): String? = withContext(Dispatchers.IO) {
        try {
            val directory = AuthApplicationRuntimeFactory.create(context).accountSessionDirectory
                ?: return@withContext null
            val snapshot = directory.hydratedSnapshot()
            snapshot.accounts
                .firstOrNull { account ->
                    account.stableId == snapshot.activeAccountId &&
                        account.source == AccountSessionSource.AUTHENTICATED
                }
                ?.stableId
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }

    fun hidesContent(context: Context): Boolean =
        AppLockSettingsStore.read(context).hidesNotificationContent

    suspend fun inbox(context: Context): InboxWidgetContent {
        if (hidesContent(context)) return InboxWidgetContent.Locked
        val account = activeAccount(context)
        val snapshot = account?.let { id ->
            withContext(Dispatchers.IO) {
                widgetReadOrNull { processRuntimeCacheStore(context).liveInboxSnapshot(id) }
            }
        }
        return inboxWidgetContent(
            accountStableId = account,
            items = snapshot?.items,
            locallySeenIds = snapshot?.locallySeenIds.orEmpty(),
            hidesContent = false,
        )
    }

    suspend fun posts(context: Context, source: PostsWidgetSource): PostsWidgetContent {
        if (hidesContent(context)) return PostsWidgetContent.Locked
        val account = activeAccount(context)
            ?: return postsWidgetContent(null, source, null, false, false, emptySet())
        val snapshot = withContext(Dispatchers.IO) {
            widgetReadOrNull {
                processRuntimeCacheStore(context).newestPostFeedSnapshot(postsWidgetQueryPrefix(account, source))
            }
        }
        val preferences = SealedKeysPreferences.of(context)
        val hidden = preferences.getStringSet(hiddenCommunityNamesPreferenceKey(account), emptySet()).orEmpty()
        val muted = activeMutedCommunityNamesAt(
            decodeCommunityMutes(preferences.getStringSet(communityMutesPreferenceKey(account), emptySet()).orEmpty()),
            System.currentTimeMillis(),
        )
        return postsWidgetContent(
            accountStableId = account,
            source = source,
            posts = snapshot?.posts,
            hidesContent = false,
            showNsfwPosts = preferences.getBoolean(SubshellSettings.SHOW_NSFW_POSTS, false),
            hiddenCommunities = hidden + muted,
        )
    }

    /** The signed-in account's joined communities, for the Posts widget's picker; hidden ones left out. */
    suspend fun joinedCommunities(
        context: Context,
        account: suspend () -> String? = { activeAccount(context) },
        hiddenNames: (String) -> Set<String> = { id ->
            SealedKeysPreferences.of(context).getStringSet(hiddenCommunityNamesPreferenceKey(id), emptySet()).orEmpty()
        },
    ): List<Community> {
        val account = account() ?: return emptyList()
        // OFFLINEAUDIT01_THE_PICKER_READS_OFF_THE_MAIN_THREAD_V1 (code review 2026-11-26): the
        // picker calls this from its composition, and the sealed hidden list (a Keystore decrypt,
        // as behind #296) was read before the switch to IO.
        return withContext(Dispatchers.IO) {
            val hidden = hiddenNames(account).mapTo(HashSet()) { name -> name.removePrefix("r/").lowercase() }
            widgetReadOrNull { processRuntimeCacheStore(context).subscriptionSnapshot(account)?.communities }
                .orEmpty()
                .filter { community -> community.name.removePrefix("r/").lowercase() !in hidden }
                .sortedBy { community -> community.name.lowercase() }
        }
    }
}

/**
 * OFFLINEAUDIT01_A_WIDGET_READ_LETS_CANCELLATION_THROUGH_V1 (code review 2026-11-26): a read that
 * fails is nothing to show; a cancelled one is cancelled (runCatching swallowed it).
 */
internal inline fun <T> widgetReadOrNull(read: () -> T?): T? =
    try {
        read()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }

/**
 * Every stored feed of [source] for [account] shares this prefix, whatever
 * its sort: Home is `main|home|<sort>`, a community `live04|community|<name>|<sort>`.
 */
internal fun postsWidgetQueryPrefix(account: String, source: PostsWidgetSource): String {
    val place = when (val community = source.community) {
        null -> "main|${RedditMainFeed.HOME.queryToken}|"
        else -> "live04|community|${normalizeRedditCommunityName(community)}|"
    }
    return RepositoryQueryKey(place)
        .scopedToAccount(stableId = account, source = AccountSessionSource.AUTHENTICATED)
        .value
}

/** Which place each Posts widget shows; device-local, never backed up. */
internal object PostsWidgetSourceStore {
    private const val PREFERENCES = "subshell_widgets"
    private const val COMMUNITY_KEY_PREFIX = "posts_widget_community."

    fun read(context: Context, appWidgetId: Int): PostsWidgetSource =
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .getString(COMMUNITY_KEY_PREFIX + appWidgetId, null)
            ?.removePrefix("r/")
            ?.takeIf { name -> runCatching { normalizeRedditCommunityName(name) }.isSuccess }
            ?.let { name -> PostsWidgetSource(community = name) }
            ?: PostsWidgetSource.Home

    fun write(context: Context, appWidgetId: Int, source: PostsWidgetSource) {
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).edit {
            // Kept as the community writes its name; lookups normalize it.
            val community = source.community?.removePrefix("r/")
                ?.takeIf { name -> runCatching { normalizeRedditCommunityName(name) }.isSuccess }
            if (community == null) remove(COMMUNITY_KEY_PREFIX + appWidgetId)
            else putString(COMMUNITY_KEY_PREFIX + appWidgetId, community)
        }
    }

    fun forget(context: Context, appWidgetIds: IntArray) {
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).edit {
            appWidgetIds.forEach { id -> remove(COMMUNITY_KEY_PREFIX + id) }
        }
    }
}

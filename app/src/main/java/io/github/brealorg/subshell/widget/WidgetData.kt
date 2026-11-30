package io.github.brealorg.subshell.widget

import android.content.Context
import androidx.core.content.edit
import io.github.brealorg.subshell.applock.AppLockSettingsStore
import io.github.brealorg.subshell.applock.hidesNotificationContent
import io.github.brealorg.subshell.auth.AuthApplicationRuntimeFactory
import io.github.brealorg.subshell.data.RedditMainFeed
import io.github.brealorg.subshell.data.RepositoryQueryKey
import io.github.brealorg.subshell.data.account.AccountSessionSource
import io.github.brealorg.subshell.data.account.AccountSessionSummary
import io.github.brealorg.subshell.data.cache.processRuntimeCacheStore
import io.github.brealorg.subshell.data.normalizeRedditCommunityName
import io.github.brealorg.subshell.data.privateprefs.SealedKeysPreferences
import io.github.brealorg.subshell.data.scopedToAccount
import io.github.brealorg.subshell.model.Community
import io.github.brealorg.subshell.model.Post
import io.github.brealorg.subshell.ui.ACCOUNT_ACTION_FIELD_HIDDEN
import io.github.brealorg.subshell.ui.ACCOUNT_ACTION_FIELD_HIDE_READ
import io.github.brealorg.subshell.ui.ACCOUNT_ACTION_FIELD_READ
import io.github.brealorg.subshell.ui.CONTENT_FILTER_STORAGE_KEYS
import io.github.brealorg.subshell.ui.ContentFilters
import io.github.brealorg.subshell.ui.accountPostActionsPreferenceKey
import io.github.brealorg.subshell.ui.freeTextPreference
import io.github.brealorg.subshell.ui.hiddenPostIdentities
import io.github.brealorg.subshell.ui.isHiddenBy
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
    suspend fun activeAccount(context: Context): String? = activeWidgetAccount(context)?.stableId

    private suspend fun activeWidgetAccount(context: Context): AccountSessionSummary? =
        activeAccount(SubshellWidgets.revision.value) { readActiveAccount(context) }

    // Replaced by [forgetAccountForTest]: under Robolectric a Glance session a widget test left
    // running can hold it while it waits for the main thread, which the next test blocks.
    @Volatile
    private var accountLock = kotlinx.coroutines.sync.Mutex()
    private var accountRead: Pair<Long, Any?>? = null

    /**
     * WIDGETAUDIT01_A_FAILED_ACCOUNT_READ_IS_NOT_KEPT_V1 (code review 2026-11-29): a read that
     * failed (a Keystore or auth-file error) was kept as "signed out" for the whole refresh, and
     * the launcher's own updates do not start a new one; only an answer is kept now, a failure
     * is tried again at the next draw.
     */
    internal suspend fun <T> activeAccount(revision: Long, read: suspend () -> T?): T? =
        accountLock.withLock {
            val kept = accountRead
            @Suppress("UNCHECKED_CAST")
            if (kept != null && kept.first == revision) {
                kept.second as T?
            } else {
                try {
                    read().also { account -> accountRead = revision to account }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    null
                }
            }
        }

    internal fun forgetAccountForTest() {
        accountLock = kotlinx.coroutines.sync.Mutex()
        accountRead = null
    }

    /** Throws when the account cannot be read; [activeAccount] does not keep that. */
    private suspend fun readActiveAccount(context: Context): AccountSessionSummary? = withContext(Dispatchers.IO) {
        val directory = AuthApplicationRuntimeFactory.create(context).accountSessionDirectory
            ?: return@withContext null
        val snapshot = directory.hydratedSnapshot()
        snapshot.accounts.firstOrNull { account ->
            account.stableId == snapshot.activeAccountId &&
                account.source == AccountSessionSource.AUTHENTICATED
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
        val signedIn = activeWidgetAccount(context)
            ?: return postsWidgetContent(null, source, null, false, false, emptySet())
        val account = signedIn.stableId
        val snapshot = withContext(Dispatchers.IO) {
            widgetReadOrNull {
                processRuntimeCacheStore(context).newestPostFeedSnapshot(postsWidgetQueryPrefix(account, source))
            }
        }
        return withContext(Dispatchers.IO) {
            val preferences = SealedKeysPreferences.of(context)
            val hidden = preferences.getStringSet(hiddenCommunityNamesPreferenceKey(account), emptySet()).orEmpty()
            val muted = activeMutedCommunityNamesAt(
                decodeCommunityMutes(preferences.getStringSet(communityMutesPreferenceKey(account), emptySet()).orEmpty()),
                System.currentTimeMillis(),
            )
            postsWidgetContent(
                accountStableId = account,
                source = source,
                posts = snapshot?.posts,
                hidesContent = false,
                showNsfwPosts = preferences.getBoolean(SubshellSettings.SHOW_NSFW_POSTS, false),
                hiddenCommunities = postsWidgetLeftOutCommunities(source, hidden = hidden, muted = muted),
                readerHides = widgetReaderHides(preferences, signedIn.username),
            )
        }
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
 * WIDGETAUDIT01_A_MUTED_COMMUNITY_CAN_BE_THE_WIDGETS_OWN_V1 (code review 2026-11-29): a widget
 * set to one community left out every post of it while it was muted, and the picker offers
 * muted communities. Home leaves out hidden and muted communities as before; a community's own
 * widget leaves out only a hidden one (hidden communities are private, a mute is not).
 */
internal fun postsWidgetLeftOutCommunities(
    source: PostsWidgetSource,
    hidden: Set<String>,
    muted: Set<String>,
): Set<String> = if (source.community == null) hidden + muted else hidden

/**
 * WIDGETAUDIT01_THE_WIDGET_FILTERS_LIKE_HOME_V1 (code review 2026-11-29): the widget showed posts
 * the reader had filtered out (words, users, domains, flairs, community-scoped rules), hidden or,
 * with Hide read posts, read. It reads the same stored lists Home does.
 */
internal fun widgetReaderHides(
    preferences: android.content.SharedPreferences,
    username: String,
): (Post) -> Boolean {
    val filters = ContentFilters.fromStorageMap(
        CONTENT_FILTER_STORAGE_KEYS.associateWith { key -> preferences.freeTextPreference(key) },
    )
    fun set(field: String): Set<String> =
        preferences.getStringSet(accountPostActionsPreferenceKey(username, field), emptySet()).orEmpty()
    val hiddenPosts = hiddenPostIdentities(set(ACCOUNT_ACTION_FIELD_HIDDEN))
    val hideRead = preferences.getBoolean(accountPostActionsPreferenceKey(username, ACCOUNT_ACTION_FIELD_HIDE_READ), false)
    val read = if (hideRead) set(ACCOUNT_ACTION_FIELD_READ) else emptySet()
    return { post -> filters.hides(post) || post.isHiddenBy(hiddenPosts) || post.id in read }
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

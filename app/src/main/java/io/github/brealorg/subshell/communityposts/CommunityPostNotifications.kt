package io.github.brealorg.subshell.communityposts

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.res.Resources
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import io.github.brealorg.subshell.MainActivity
import io.github.brealorg.subshell.R
import io.github.brealorg.subshell.applock.AppLockSettingsStore
import io.github.brealorg.subshell.applock.hidesNotificationContent
import io.github.brealorg.subshell.data.auth.CommunityComment
import io.github.brealorg.subshell.data.privateprefs.SealedKeysPreferences
import io.github.brealorg.subshell.model.Post
import io.github.brealorg.subshell.ui.hiddenCommunityNamesPreferenceKey

internal const val COMMUNITY_POSTS_NOTIFICATION_CHANNEL_ID = "subshell_community_posts"
internal const val COMMUNITY_COMMENTS_NOTIFICATION_CHANNEL_ID = "subshell_community_comments"

/** What one new-post notification says; NSFW posts and hidden content say less. */
internal data class CommunityPostNotificationText(val title: String, val text: String)

// ISSUE239_NSFW_POSTS_ARE_NOTIFIED_WITHOUT_THEIR_TITLE_V1 (owner): the lock
// screen may be seen by others. ISSUE38_APP_LOCK_V1: "Hide notification
// content" says no more than the lock-screen version.
// ISSUE316_A_NOTIFICATION_SAYS_WHAT_IT_IS_V1: the title names the kind and the
// community ("New post in r/x"), so a post title that reads like a status line
// ("Thumbnail not available") is never taken for a message from the app.
internal fun communityPostNotificationText(
    resources: Resources,
    communityName: String,
    post: Post,
    hideContent: Boolean,
): CommunityPostNotificationText {
    if (hideContent) {
        return CommunityPostNotificationText(title = APP_NAME, text = resources.getString(R.string.notif_community_new_posts))
    }
    val title = resources.getString(R.string.notif_community_new_post_in, "r/$communityName")
    return when {
        post.nsfw -> CommunityPostNotificationText(title, resources.getString(R.string.notif_community_nsfw_post_title_hidden))
        else -> CommunityPostNotificationText(
            title,
            post.title.trim().ifBlank { resources.getString(R.string.notif_community_post_without_title) },
        )
    }
}

/** The post's Reddit link, opened in Subshell like any shared Reddit link. */
internal fun communityPostLink(communityName: String, post: Post): String {
    val permalink = post.permalink?.trim()?.takeIf { it.startsWith("/r/", ignoreCase = true) }
    return "https://www.reddit.com" + (permalink ?: "/r/$communityName/comments/${post.id.removePrefix("t3_")}/")
}

// ISSUE239_NEW_COMMENTS_IN_A_WATCHED_COMMUNITY_V1: who wrote it and where; a
// comment in an NSFW post says neither its post nor its text.
// ISSUE316_A_NOTIFICATION_SAYS_WHAT_IT_IS_V1: "New comment in r/x" as the
// title, the author and the post in the text.
internal fun communityCommentNotificationText(
    resources: Resources,
    communityName: String,
    comment: CommunityComment,
    hideContent: Boolean,
): CommunityPostNotificationText {
    if (hideContent) {
        return CommunityPostNotificationText(title = APP_NAME, text = resources.getString(R.string.notif_community_new_comments))
    }
    val title = resources.getString(R.string.notif_community_new_comment_in, "r/$communityName")
    if (comment.nsfw) {
        return CommunityPostNotificationText(title, resources.getString(R.string.notif_community_nsfw_comment_text_hidden))
    }
    val body = comment.body.replace(Regex("\\s+"), " ").trim().take(COMMENT_TEXT_MAX_CHARS)
    val author = "u/${comment.author}"
    val postTitle = comment.postTitle.trim()
    return CommunityPostNotificationText(
        title,
        if (postTitle.isEmpty()) {
            resources.getString(R.string.notif_community_comment_by, author, body)
        } else {
            resources.getString(R.string.notif_community_comment_by_on, author, postTitle, body)
        },
    )
}

/** The comment's Reddit link, opened in Subshell like any shared Reddit link. */
internal fun communityCommentLink(communityName: String, comment: CommunityComment): String {
    val permalink = comment.permalink?.trim()?.takeIf { it.startsWith("/r/", ignoreCase = true) }
    return "https://www.reddit.com" + (permalink ?: "/r/$communityName/comments/")
}

internal object CommunityPostNotificationCenter {
    fun ensureChannel(context: Context) = ensureChannel(
        context,
        COMMUNITY_POSTS_NOTIFICATION_CHANNEL_ID,
        R.string.notif_community_new_posts,
        R.string.notif_channel_community_posts_description,
    )

    fun ensureCommentChannel(context: Context) = ensureChannel(
        context,
        COMMUNITY_COMMENTS_NOTIFICATION_CHANNEL_ID,
        R.string.notif_community_new_comments,
        R.string.notif_channel_community_comments_description,
    )

    /** NOTIFAUDIT01_ONE_ACCOUNT_KEY_FOR_THE_STORE_AND_THE_SHADE_V1: one channel builder for both. */
    private fun ensureChannel(context: Context, id: String, nameRes: Int, descriptionRes: Int) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.applicationContext.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(
            NotificationChannel(id, context.getString(nameRes), NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = context.getString(descriptionRes)
            },
        )
    }

    /**
     * NOTIFAUDIT01_LOGOUT_FORGETS_COMMUNITY_NOTIFICATIONS_V1 (code review 2026-11-24): the new-post
     * and new-comment notifications of an account that logged out, as the Inbox's (INBOX08); a
     * tap on one opened the post under whichever account was active by then.
     */
    /**
     * ISSUE322: an item opened or marked read in Inbox › Activity takes its notification away too
     * (the key was made from the id as Reddit gave it, with or without its t3_/t1_ prefix).
     */
    fun cancelEntry(context: Context, accountStableId: String, entry: CommunityActivityEntry) {
        val manager = NotificationManagerCompat.from(context.applicationContext)
        val (channel, keyKind, prefix) = when (entry.stream) {
            CommunityStream.POSTS -> Triple(COMMUNITY_POSTS_NOTIFICATION_CHANNEL_ID, "community_post", "t3_")
            CommunityStream.COMMENTS -> Triple(COMMUNITY_COMMENTS_NOTIFICATION_CHANNEL_ID, "community_comment", "t1_")
        }
        val bare = entry.thingId.removePrefix(prefix)
        val tag = groupKey(channel, accountStableId, entry.community)
        listOf(bare, prefix + bare).forEach { id ->
            runCatching { manager.cancel(tag, "$keyKind:$accountStableId:$id".hashCode()) }
        }
    }

    fun cancelForAccount(context: Context, accountStableId: String) {
        val manager = context.applicationContext.getSystemService(NotificationManager::class.java) ?: return
        val prefixes = listOf(COMMUNITY_POSTS_NOTIFICATION_CHANNEL_ID, COMMUNITY_COMMENTS_NOTIFICATION_CHANNEL_ID)
            .map { channel -> "$channel:${communityAccountKey(accountStableId)}:" }
        manager.activeNotifications
            .filter { shown -> shown.tag != null && prefixes.any { prefix -> shown.tag.startsWith(prefix) } }
            .forEach { shown -> manager.cancel(shown.tag, shown.id) }
    }

    /**
     * APPLOCKAUDIT01_HIDING_CONTENT_REDACTS_SHOWN_COMMUNITY_NOTIFICATIONS_V1 (code review
     * 2026-11-25): turning "Hide notification content" on redacted the Inbox's shown notifications
     * (OCB-563) but left every new-post and new-comment notification in the shade with its
     * community, title and comment text. Each is replaced in place by what a hidden one says; its
     * tap still opens the post. Returns how many were redacted.
     */
    @SuppressLint("MissingPermission") // Only notifications this app already shows are replaced.
    fun redactShownNotifications(context: Context): Int {
        val appContext = context.applicationContext
        val system = appContext.getSystemService(NotificationManager::class.java) ?: return 0
        val manager = NotificationManagerCompat.from(appContext)
        val resources = appContext.resources
        var redacted = 0
        system.activeNotifications.forEach { shown ->
            val tag = shown.tag ?: return@forEach
            val channelId = listOf(COMMUNITY_POSTS_NOTIFICATION_CHANNEL_ID, COMMUNITY_COMMENTS_NOTIFICATION_CHANNEL_ID)
                .firstOrNull { channel -> tag.startsWith("$channel:") } ?: return@forEach
            val text = resources.getString(
                if (channelId == COMMUNITY_POSTS_NOTIFICATION_CHANNEL_ID) {
                    R.string.notif_community_new_posts
                } else {
                    R.string.notif_community_new_comments
                },
            )
            val before = shown.notification
            val summary = before.flags and android.app.Notification.FLAG_GROUP_SUMMARY != 0
            val publicVersion = NotificationCompat.Builder(appContext, channelId)
                .setSmallIcon(R.drawable.ic_notification_subshell)
                .setContentTitle(APP_NAME)
                .setContentText(text)
                .build()
            val notification = NotificationCompat.Builder(appContext, channelId)
                .setSmallIcon(R.drawable.ic_notification_subshell)
                .setContentTitle(APP_NAME)
                .setContentText(text)
                .apply { before.contentIntent?.let(::setContentIntent) }
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setCategory(NotificationCompat.CATEGORY_SOCIAL)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setPublicVersion(publicVersion)
                .apply { before.group?.let(::setGroup) }
                .setGroupSummary(summary)
                .build()
            if (runCatching { manager.notify(tag, shown.id, notification) }.isSuccess) redacted += 1
        }
        return redacted
    }

    fun canPost(context: Context): Boolean {
        val appContext = context.applicationContext
        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        return NotificationManagerCompat.from(appContext).areNotificationsEnabled()
    }

    /**
     * ISSUE316_THE_COMMUNITY_ICON_IS_THE_LARGE_ICON_V1: whether this
     * community's notifications show their content (and so may show its icon):
     * not under "Hide notification content", not for a hidden community.
     */
    fun showsContent(context: Context, accountStableId: String, communityName: String): Boolean {
        val appContext = context.applicationContext
        return !AppLockSettingsStore.read(appContext).hidesNotificationContent &&
            !isHiddenCommunity(appContext, accountStableId, communityName)
    }

    /** One notification per new post, grouped per community (owner). Returns how many were posted. */
    fun postNewPosts(
        context: Context,
        accountStableId: String,
        communityName: String,
        posts: List<Post>,
        communityIcon: Bitmap? = null,
    ): Int {
        if (posts.isEmpty()) return 0
        val resources = context.applicationContext.resources
        ensureChannel(context.applicationContext)
        return postGroup(
            context = context,
            accountStableId = accountStableId,
            communityName = communityName,
            channelId = COMMUNITY_POSTS_NOTIFICATION_CHANNEL_ID,
            publicText = resources.getString(R.string.notif_community_new_posts),
            communityIcon = communityIcon,
            items = posts.map { post ->
                GroupItem(
                    key = "community_post:$accountStableId:${post.id}",
                    text = { hide -> communityPostNotificationText(resources, communityName, post, hide) },
                    link = communityPostLink(communityName, post),
                    nsfw = post.nsfw,
                )
            },
        )
    }

    /** ISSUE239_NEW_COMMENTS_IN_A_WATCHED_COMMUNITY_V1: as [postNewPosts], on its own channel. */
    fun postNewComments(
        context: Context,
        accountStableId: String,
        communityName: String,
        comments: List<CommunityComment>,
        communityIcon: Bitmap? = null,
    ): Int {
        if (comments.isEmpty()) return 0
        val resources = context.applicationContext.resources
        ensureCommentChannel(context.applicationContext)
        return postGroup(
            context = context,
            accountStableId = accountStableId,
            communityName = communityName,
            channelId = COMMUNITY_COMMENTS_NOTIFICATION_CHANNEL_ID,
            publicText = resources.getString(R.string.notif_community_new_comments),
            communityIcon = communityIcon,
            items = comments.map { comment ->
                GroupItem(
                    key = "community_comment:$accountStableId:${comment.id}",
                    text = { hide -> communityCommentNotificationText(resources, communityName, comment, hide) },
                    link = communityCommentLink(communityName, comment),
                    nsfw = comment.nsfw,
                )
            },
        )
    }

    private class GroupItem(
        val key: String,
        val text: (hideContent: Boolean) -> CommunityPostNotificationText,
        val link: String,
        val nsfw: Boolean,
    )

    @SuppressLint("MissingPermission") // canPost checked the permission first.
    private fun postGroup(
        context: Context,
        accountStableId: String,
        communityName: String,
        channelId: String,
        publicText: String,
        communityIcon: Bitmap?,
        items: List<GroupItem>,
    ): Int {
        val appContext = context.applicationContext
        if (items.isEmpty() || !canPost(appContext)) return 0
        val manager = NotificationManagerCompat.from(appContext)
        // SECAUDIT29_HIDDEN_COMMUNITIES_ARE_NOTIFIED_WITHOUT_THEIR_NAME_V1
        // (security audit #29): a community the reader hid from the Communities
        // list can still be watched; its notifications say no more than hidden
        // content does, so its name does not appear in the shade.
        val hideContent = !showsContent(appContext, accountStableId, communityName)
        val group = groupKey(channelId, accountStableId, communityName)
        val publicVersion = NotificationCompat.Builder(appContext, channelId)
            .setSmallIcon(R.drawable.ic_notification_subshell)
            .setContentTitle(APP_NAME)
            .setContentText(publicText)
            .build()
        var posted = 0
        items.forEach { item ->
            val text = item.text(hideContent)
            val open = PendingIntent.getActivity(
                appContext,
                item.key.hashCode(),
                Intent(Intent.ACTION_VIEW, Uri.parse(item.link))
                    .setClass(appContext, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val notification = NotificationCompat.Builder(appContext, channelId)
                .setSmallIcon(R.drawable.ic_notification_subshell)
                .setContentTitle(text.title)
                .setContentText(text.text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text.text))
                // ISSUE316_THE_COMMUNITY_ICON_IS_THE_LARGE_ICON_V1: Google's
                // "source of content" icon; never on hidden content or NSFW.
                .apply { if (communityIcon != null && !hideContent && !item.nsfw) setLargeIcon(communityIcon) }
                .setContentIntent(open)
                .setAutoCancel(true)
                .setCategory(NotificationCompat.CATEGORY_SOCIAL)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setPublicVersion(publicVersion)
                .setGroup(group)
                .build()
            runCatching { manager.notify(group, item.key.hashCode(), notification) }
                .onSuccess { posted += 1 }
        }
        if (posted > 0) {
            val summaryText = items.first().text(hideContent)
            val summary = NotificationCompat.Builder(appContext, channelId)
                .setSmallIcon(R.drawable.ic_notification_subshell)
                .setContentTitle(if (hideContent) summaryText.title else "r/$communityName")
                .setContentText(publicText)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setPublicVersion(publicVersion)
                .setGroup(group)
                .setGroupSummary(true)
                .setAutoCancel(true)
                .build()
            runCatching { manager.notify(group, SUMMARY_NOTIFICATION_ID, summary) }
        }
        return posted
    }

    private fun isHiddenCommunity(context: Context, accountStableId: String, communityName: String): Boolean =
        runCatching {
            SealedKeysPreferences.of(context)
                .getStringSet(hiddenCommunityNamesPreferenceKey(accountStableId), emptySet())
                .orEmpty()
                .any { hidden -> hidden.equals(communityName.removePrefix("r/"), ignoreCase = true) }
        }.getOrDefault(false)

    private fun groupKey(channelId: String, accountStableId: String, communityName: String): String =
        "$channelId:${communityAccountKey(accountStableId)}:" + communityName.lowercase()
}

/** The app's own name, as the launcher shows it; not translated. */
private const val APP_NAME = "subshell"
private const val COMMENT_TEXT_MAX_CHARS = 300
private const val SUMMARY_NOTIFICATION_ID = 0

/**
 * NOTIFAUDIT01_LOGOUT_FORGETS_COMMUNITY_NOTIFICATIONS_V1 (code review 2026-11-24): what a logout
 * leaves behind for [accountStableId]: its new-post and new-comment notifications and what it had
 * seen (a later sign-in starts with a silent baseline, as the Inbox does since INBOX08).
 */
internal fun forgetCommunityPostNotificationsForAccount(context: Context, accountStableId: String) {
    val account = accountStableId.trim()
    if (account.isEmpty()) return
    runCatching { CommunityPostNotificationCenter.cancelForAccount(context, account) }
    runCatching { CommunityPostSeenStore(context).forgetAccount(account) }
    runCatching { CommunityActivityStore(context).forgetAccount(account) }
}

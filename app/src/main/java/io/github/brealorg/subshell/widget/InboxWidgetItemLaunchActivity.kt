package io.github.brealorg.subshell.widget

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import io.github.brealorg.subshell.MainActivity
import io.github.brealorg.subshell.inbox.INBOX_NOTIFICATION_ACCOUNT_EXTRA
import io.github.brealorg.subshell.inbox.INBOX_NOTIFICATION_ACTION_OPEN
import io.github.brealorg.subshell.inbox.INBOX_NOTIFICATION_EVENT_EXTRA
import io.github.brealorg.subshell.inbox.INBOX_NOTIFICATION_ITEM_EXTRA
import io.github.brealorg.subshell.inbox.NOTIFICATION_LAUNCH_KEY_EXTRA
import io.github.brealorg.subshell.inbox.NotificationLaunchKey

/**
 * SEC320_THE_WIDGET_NEVER_CARRIES_THE_LAUNCH_KEY_V1 (#320): an Inbox widget row's click is a
 * fill-in intent inside RemoteViews, which the launcher reads in clear. The row names this
 * activity (not exported, no UI, no history) with the account and item only; the notification
 * launch key is added here, inside the process, and the tap goes to the MainActivity in
 * Subshell's own task as a notification tap does.
 */
class InboxWidgetItemLaunchActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        intent?.let { source -> inboxWidgetItemForward(this, source) }?.let { forward ->
            runCatching { startActivity(forward) }
        }
        finish()
    }
}

internal const val INBOX_WIDGET_ACTION_OPEN_ITEM = "io.github.brealorg.subshell.action.OPEN_INBOX_WIDGET_ITEM"

/** The row's intent: names the item, carries no key. */
internal fun inboxWidgetItemIntent(context: Context, accountStableId: String, itemId: String): Intent =
    Intent(context, InboxWidgetItemLaunchActivity::class.java)
        .setAction(INBOX_WIDGET_ACTION_OPEN_ITEM)
        .putExtra(INBOX_NOTIFICATION_ACCOUNT_EXTRA, accountStableId)
        .putExtra(INBOX_NOTIFICATION_ITEM_EXTRA, itemId)

/** The notification tap a row's intent stands for, or null for anything else. */
internal fun inboxWidgetItemForward(context: Context, source: Intent): Intent? {
    if (source.action != INBOX_WIDGET_ACTION_OPEN_ITEM) return null
    val account = source.getStringExtra(INBOX_NOTIFICATION_ACCOUNT_EXTRA)?.takeIf(String::isNotBlank) ?: return null
    val item = source.getStringExtra(INBOX_NOTIFICATION_ITEM_EXTRA)?.takeIf(String::isNotBlank) ?: return null
    return Intent(context, MainActivity::class.java)
        .setAction(INBOX_NOTIFICATION_ACTION_OPEN)
        .putExtra(INBOX_NOTIFICATION_ACCOUNT_EXTRA, account)
        .putExtra(INBOX_NOTIFICATION_ITEM_EXTRA, item)
        // A fresh event per tap, so the same item opens again after the last tap.
        .putExtra(INBOX_NOTIFICATION_EVENT_EXTRA, "widget:$item:${System.nanoTime()}")
        .putExtra(NOTIFICATION_LAUNCH_KEY_EXTRA, NotificationLaunchKey.value(context))
        .addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP or
                (source.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY),
        )
}

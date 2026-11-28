package io.github.brealorg.subshell.widget

import android.app.Application
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import io.github.brealorg.subshell.MainActivity
import io.github.brealorg.subshell.inbox.INBOX_NOTIFICATION_ACTION_OPEN
import io.github.brealorg.subshell.inbox.INBOX_NOTIFICATION_ITEM_EXTRA
import io.github.brealorg.subshell.inbox.NOTIFICATION_LAUNCH_KEY_EXTRA as KEY_EXTRA
import io.github.brealorg.subshell.inbox.NotificationLaunchKey
import io.github.brealorg.subshell.inbox.takeInboxNotificationTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * SEC320_THE_WIDGET_NEVER_CARRIES_THE_LAUNCH_KEY_V1 (#320): an Inbox widget row's click is a
 * fill-in intent inside RemoteViews, which the launcher reads in clear. It used to be the
 * notification tap itself, with Subshell's notification launch key, so any launcher the reader
 * picked could learn the key and forge notification taps (account switch, open and mark read)
 * or direct replies. The row now names a non-exported activity of Subshell's own with no key;
 * that activity adds the key inside the process.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Sec320WidgetLaunchKeyTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()

    @Test
    fun anInboxRowHandsTheLauncherNoKey() {
        val row = InboxWidgetActions(context).openItem("reddit:me", "t1_a")
        val key = NotificationLaunchKey.value(context)

        assertFalse(row.hasExtra(KEY_EXTRA))
        assertFalse("no extra holds the key", row.extras?.keySet().orEmpty().any { name -> row.extras?.getString(name) == key })
        assertNotEquals(MainActivity::class.java.name, row.component?.className)
        val target = context.packageManager.getActivityInfo(row.component!!, 0)
        assertFalse("the row's target is not exported", target.exported)
    }

    @Test
    fun theForwardInsideTheProcessIsTheNotificationTap() {
        val forward = inboxWidgetItemForward(context, InboxWidgetActions(context).openItem("reddit:me", "t1_a"))!!

        assertEquals(MainActivity::class.java.name, forward.component?.className)
        assertEquals(INBOX_NOTIFICATION_ACTION_OPEN, forward.action)
        assertTrue("Subshell's own task", forward.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
        val target = takeInboxNotificationTarget(context, forward)
        assertEquals("reddit:me", target?.accountStableId)
        assertEquals("t1_a", target?.inboxItemId)
    }

    @Test
    fun anythingButARowIsNotForwarded() {
        val row = InboxWidgetActions(context).openItem("reddit:me", "t1_a")

        assertNull(inboxWidgetItemForward(context, Intent(row).setAction(INBOX_NOTIFICATION_ACTION_OPEN)))
        assertNull(inboxWidgetItemForward(context, Intent(row).removeExtraCompat(INBOX_NOTIFICATION_ITEM_EXTRA)))
        assertNull(inboxWidgetItemForward(context, Intent(row).putExtra(INBOX_NOTIFICATION_ITEM_EXTRA, " ")))
    }

    /** SEC320_A_KEY_THE_WIDGET_HANDED_OUT_IS_RETIRED_V1: the v1 key may sit with a launcher. */
    @Test
    fun theKeyTheWidgetHandedOutIsRetired() {
        val preferences = context.getSharedPreferences(NotificationLaunchKey.PREFERENCES, 0)
        val leaked = "11111111-2222-3333-4444-555555555555"
        preferences.edit().putString("launch_key_v1", leaked).commit()

        val key = NotificationLaunchKey.value(context)

        assertNotEquals(leaked, key)
        assertNull(preferences.getString("launch_key_v1", null))
        assertFalse(NotificationLaunchKey.matches(context, leaked))
        val forgedTap = inboxWidgetItemForward(context, InboxWidgetActions(context).openItem("reddit:me", "t1_a"))!!
            .putExtra(KEY_EXTRA, leaked)
        assertNull(takeInboxNotificationTarget(context, forgedTap))
    }

    private fun Intent.removeExtraCompat(name: String): Intent = apply { removeExtra(name) }
}

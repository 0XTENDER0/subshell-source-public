package io.github.brealorg.subshell.shortcuts

import android.app.Application
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import io.github.brealorg.subshell.EXTRA_EXTERNAL_LAUNCH_TOKEN
import io.github.brealorg.subshell.MainActivity
import io.github.brealorg.subshell.ExternalLaunchActivity
import io.github.brealorg.subshell.externalLaunchForward
import io.github.brealorg.subshell.inbox.conversationShortcutIntent
import io.github.brealorg.subshell.widget.InboxWidgetActions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * SEC320_A_SHORTCUT_TAP_CARRIES_THE_PROCESS_TOKEN_V1 (#320 adb run, M4): any app could send the
 * exported MainActivity a launcher-shortcut intent with the active account's id and open its
 * Inbox or a custom feed. A shortcut tap now counts only when Subshell's own non-exported
 * forwarder adds the per-process token; nothing a launcher or another app holds carries it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Sec320ShortcutKeyTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val account = "reddit:redreader_compatibility:t2_me"

    private fun inboxShortcut() =
        launcherShortcutTargetIntent(LauncherShortcutTarget.Inbox(account, requestId = 0L))
            .setClass(context, MainActivity::class.java)

    @Test
    fun aShortcutIntentStraightToMainActivityOpensNothing() {
        assertNull(takeLauncherShortcutTarget(inboxShortcut(), requestId = 1L))
        assertNull(takeLauncherShortcutTarget(inboxShortcut().putExtra(EXTRA_EXTERNAL_LAUNCH_TOKEN, "1234"), requestId = 2L))
    }

    @Test
    fun theWidgetHeaderGoesThroughANonExportedForwarder() {
        val header = InboxWidgetActions(context).openInbox(account)

        assertFalse(header.component?.className == MainActivity::class.java.name)
        assertFalse(header.hasExtra(EXTRA_EXTERNAL_LAUNCH_TOKEN))
        assertFalse(context.packageManager.getActivityInfo(header.component!!, 0).exported)
    }

    @Test
    fun aTapThroughSubshellsForwarderOpensItsTargetOnce() {
        val launcherTap = launcherShortcutTargetIntent(LauncherShortcutTarget.Inbox(account, requestId = 0L))
            .setClass(context, LauncherShortcutLaunchActivity::class.java)
        val forwarded = launcherShortcutForward(context, launcherTap)

        assertEquals(MainActivity::class.java.name, forwarded.component?.className)
        assertEquals(account, takeLauncherShortcutTarget(forwarded, requestId = 3L)?.accountStableId)
        assertFalse("the token is taken with the target", forwarded.hasExtra(EXTRA_EXTERNAL_LAUNCH_TOKEN))
    }

    @Test
    fun theExportedLinkForwarderAddsNoToken() {
        val relayed = externalLaunchForward(
            context,
            launcherShortcutTargetIntent(LauncherShortcutTarget.Inbox(account, requestId = 0L))
                .setClass(context, ExternalLaunchActivity::class.java)
                .putExtra(EXTRA_EXTERNAL_LAUNCH_TOKEN, "1234"),
        )

        assertNull(takeLauncherShortcutTarget(relayed, requestId = 4L))
    }

    @Test
    fun everyShortcutSubshellHandsOutNamesTheForwarder() {
        val forwarder = LauncherShortcutLaunchActivity::class.java.name
        assertEquals(forwarder, conversationShortcutIntent(context, account).component?.className)
        assertEquals(forwarder, InboxWidgetActions(context).openInbox(account).component?.className)
        assertEquals(forwarder, launcherShortcut(context, LauncherShortcutEntry.Inbox(account)).intent.component?.className)
    }
}

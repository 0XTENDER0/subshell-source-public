package io.github.brealorg.subshell

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import io.github.brealorg.subshell.auth.AuthRuntimePreparation
import io.github.brealorg.subshell.harness.ensureWorkManagerInitialized
import io.github.brealorg.subshell.shortcuts.LAUNCHER_SHORTCUT_ACTION
import io.github.brealorg.subshell.shortcuts.LauncherShortcutLaunchActivity
import io.github.brealorg.subshell.ui.takeRedditViewIntentLaunch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * LINKAUDIT01 (code review of links and shares into the app, 2026-11-24): a link relaunched from
 * Recents is not replayed, a shortcut is forwarded into Subshell's own task, and a link still
 * waiting survives an activity recreation. (MainActivity starts on 36, see SecAudit10RecentsCardTest.)
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class LinkAudit01LaunchTest {
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val post = "https://www.reddit.com/r/android/comments/abc123/title/"

    @Before
    fun prepare() {
        ensureWorkManagerInitialized(application)
        AuthRuntimePreparation.clearForTests()
        runBlocking { runCatching { AuthRuntimePreparation.prepare(application).await() } }
    }

    @After
    fun forgetTheAuthRuntime() {
        AuthRuntimePreparation.clearForTests()
    }

    // LINKAUDIT01_A_LINK_FROM_RECENTS_IS_NOT_REPLAYED_V1
    @Test
    fun aRedditLinkRelaunchedFromRecentsIsNotReplayed() {
        fun link() = Intent(Intent.ACTION_VIEW, Uri.parse(post))
        assertNotNull(takeRedditViewIntentLaunch(link(), requestId = 1L))
        assertNull(takeRedditViewIntentLaunch(link().addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY), requestId = 2L))
    }

    // LINKAUDIT01_A_SHORTCUT_REACHES_THE_RUNNING_SUBSHELL_V1
    @Test
    fun aShortcutIsForwardedToTheMainActivityInSubshellsOwnTask() {
        val shortcut = Intent(LAUNCHER_SHORTCUT_ACTION).putExtra("kind", "inbox")
        Robolectric.buildActivity(LauncherShortcutLaunchActivity::class.java, shortcut).create()

        val forwarded = shadowOf(application).nextStartedActivity
        assertEquals(MainActivity::class.java.name, forwarded.component?.className)
        assertEquals(LAUNCHER_SHORTCUT_ACTION, forwarded.action)
        assertEquals("inbox", forwarded.getStringExtra("kind"))
        val singleTask = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        assertEquals(singleTask, forwarded.flags and singleTask)
    }

    // LINKAUDIT01_A_PENDING_LINK_SURVIVES_A_RECREATION_V1: a post link waits for an account that
    // can read it; a night-mode or language change recreates the activity meanwhile.
    @Test
    fun aLinkStillWaitingSurvivesARecreation() {
        val controller = Robolectric.buildActivity(
            MainActivity::class.java,
            Intent(Intent.ACTION_VIEW, Uri.parse(post)),
        ).setup()
        val pending = ViewModelProvider(controller.get())[PendingLaunchViewModel::class.java]
        assertEquals(post, pending.redditIntentLaunch?.rawUri)

        controller.recreate()

        val afterRecreation = ViewModelProvider(controller.get())[PendingLaunchViewModel::class.java]
        assertEquals(post, afterRecreation.redditIntentLaunch?.rawUri)
        controller.pause().stop().destroy()
    }
}

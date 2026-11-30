package io.github.brealorg.subshell

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.work.WorkInfo
import androidx.work.WorkManager
import io.github.brealorg.subshell.harness.ensureWorkManagerInitialized
import io.github.brealorg.subshell.shortcuts.LauncherShortcutEntry
import io.github.brealorg.subshell.shortcuts.launcherShortcut
import io.github.brealorg.subshell.ui.components.openRedditPageInBrowser
import io.github.brealorg.subshell.ui.components.restoreRedditLinkHandling
import io.github.brealorg.subshell.ui.unwrapRedditLink
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * LINKAUDIT01 (code review of links and shares into the app, 2026-11-24): the link backstop
 * outlives the process, shortcuts go through a forward into Subshell's own task, every Reddit path
 * Subshell opens is offered by Android, and an encoded app-link redirect is unwrapped.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LinkAudit01Test {
    private val application = ApplicationProvider.getApplicationContext<Application>()

    @Before
    fun setUp() {
        ensureWorkManagerInitialized(application)
        val browser = ComponentName("com.example.browser", "com.example.browser.Main")
        shadowOf(application.packageManager).apply {
            addActivityIfNotPresent(browser)
            addIntentFilterForActivity(
                browser,
                IntentFilter(Intent.ACTION_VIEW).apply {
                    addCategory(Intent.CATEGORY_DEFAULT)
                    addCategory(Intent.CATEGORY_BROWSABLE)
                    addDataScheme("https")
                },
            )
        }
    }

    @After
    fun tearDown() {
        restoreRedditLinkHandling(application)
    }

    // LINKAUDIT01_THE_LINK_BACKSTOP_SURVIVES_THE_PROCESS_V1: the backstop is work Android keeps
    // and runs even when the process was killed meanwhile.
    @Test
    fun theTenMinuteBackstopIsWorkAndroidKeeps() {
        assertTrue(openRedditPageInBrowser(application, "https://www.reddit.com/poll/abc123"))

        val work = WorkManager.getInstance(application).getWorkInfosForUniqueWork("reddit_links_backstop").get()
        assertEquals(1, work.size)
        assertEquals(WorkInfo.State.ENQUEUED, work.single().state)
        assertEquals(10 * 60_000L, work.single().initialDelayMillis)
    }

    // LINKAUDIT01_A_SHORTCUT_REACHES_THE_RUNNING_SUBSHELL_V1
    @Test
    fun everyShortcutGoesThroughTheForwardNotStraightToMainActivity() {
        val entries = listOf(
            LauncherShortcutEntry.Community("android"),
            LauncherShortcutEntry.Inbox("reddit:redreader_compatibility:t2_me"),
        )
        for (entry in entries) {
            val component = launcherShortcut(application, entry).intent.component
            assertEquals(
                entry.toString(),
                "io.github.brealorg.subshell.shortcuts.LauncherShortcutLaunchActivity",
                component?.className,
            )
        }
    }

    // LINKAUDIT01_EVERY_ROUTED_REDDIT_PATH_IS_OFFERED_V1
    @Test
    fun androidOffersSubshellForEveryRedditPathItOpens() {
        val links = listOf(
            "https://www.reddit.com/r/android/comments/abc123/title/",
            "https://www.reddit.com/gallery/abc123",
            "https://www.reddit.com/search/?q=pixel",
            "https://www.reddit.com/message/compose/?to=someone",
            "https://www.reddit.com/me/m/feed",
            "https://www.reddit.com/media?url=https%3A%2F%2Fi.redd.it%2Fx.png",
            "https://www.reddit.com/video/abc123",
            "https://www.reddit.com/link/abc123/video/def456/player",
        )
        for (link in links) {
            val handlers = application.packageManager.queryIntentActivities(
                Intent(Intent.ACTION_VIEW, Uri.parse(link)).addCategory(Intent.CATEGORY_BROWSABLE),
                0,
            ).map { it.activityInfo.name }
            assertTrue("$link -> $handlers", "io.github.brealorg.subshell.ExternalLaunchActivity" in handlers)
        }
    }

    // LINKAUDIT01_AN_ENCODED_APP_LINK_REDIRECT_IS_UNWRAPPED_V1
    @Test
    fun anEncodedAppLinkRedirectIsUnwrapped() {
        val target = "https://www.reddit.com/r/android/comments/abc123/title/"
        assertEquals(
            target,
            unwrapRedditLink("https://reddit.app.link/?%24og_redirect=" + Uri.encode(target) + "&_p=abc"),
        )
        assertEquals(target, unwrapRedditLink("https://reddit.app.link/?\$og_redirect=" + Uri.encode(target)))
    }
}

package io.github.brealorg.subshell.ui.components

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import io.github.brealorg.subshell.ui.InAppRedditUriHandler
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * LINKAUDIT01_OPEN_IN_BROWSER_OPENS_THE_BROWSER_V1 (code review of links and shares, 2026-11-24):
 * the link menu's "Open in browser" on a reddit.com link opens the browser, not Subshell.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LinkAudit01OpenInBrowserComposeTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val link = "https://www.reddit.com/r/android/comments/abc123/title/"

    @After
    fun tearDown() {
        restoreRedditLinkHandling(application)
    }

    @Test
    fun openInBrowserOnARedditLinkOpensTheBrowser() {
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
        val keptInApp = mutableListOf<String>()
        val platform = object : UriHandler {
            override fun openUri(uri: String) = Unit
        }
        composeRule.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalUriHandler provides InAppRedditUriHandler(platform) { keptInApp += it }) {
                    LinkActionsSheet(target = LinkActionTarget(original = link, link = link), onDismiss = {})
                }
            }
        }
        composeRule.mainClock.advanceTimeBy(1_000)
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Open in browser").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        assertEquals("not kept in Subshell", emptyList<String>(), keptInApp)
        val started = shadowOf(application).nextStartedActivity
        assertEquals(link, started?.dataString)
        assertEquals("com.example.browser", started?.`package`)
    }
}

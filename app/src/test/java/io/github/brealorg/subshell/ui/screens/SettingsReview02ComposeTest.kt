package io.github.brealorg.subshell.ui.screens

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import io.github.brealorg.subshell.applock.AppLockEntryPoints
import io.github.brealorg.subshell.applock.AppLockSettings
import io.github.brealorg.subshell.applock.LocalAppLock
import io.github.brealorg.subshell.backup.SettingsBackupRepository
import io.github.brealorg.subshell.data.account.AccountSessionSource
import io.github.brealorg.subshell.data.account.AccountSessionState
import io.github.brealorg.subshell.data.account.AccountSessionSummary
import io.github.brealorg.subshell.harness.ensureWorkManagerInitialized
import io.github.brealorg.subshell.harness.testVideoPlaybackCoordinator
import io.github.brealorg.subshell.ui.SecondaryDestination
import io.github.brealorg.subshell.ui.SubshellApp
import io.github.brealorg.subshell.ui.SubshellState
import io.github.brealorg.subshell.ui.theme.SubshellTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** SETTINGSREVIEW02 (owner 2026-11-29): what a reader sees of the review fixes. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class SettingsReview02ComposeTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val state = SubshellState(initialInteractionSideConfigured = true)

    private fun render(destination: SettingsDestination) {
        ensureWorkManagerInitialized(context)
        val repository = SettingsBackupRepository(context, "test")
        composeRule.setContent {
            CompositionLocalProvider(
                LocalAppLock provides AppLockEntryPoints(
                    settings = AppLockSettings(),
                    deviceUnlockAvailable = true,
                    onChange = {},
                    onRequestUnlock = {},
                    onRequestUnlockFor = { _, _, _ -> },
                ),
            ) {
                SubshellTheme {
                    SettingsScreen(state = state, backupRepository = repository, onBack = {}, initialDestinationName = destination.name)
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun shown(text: String): Boolean {
        composeRule.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText(text))
        composeRule.waitForIdle()
        return composeRule.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()
    }

    private fun search(text: String) {
        val field = composeRule.onAllNodes(hasSetTextAction())
        if (field.fetchSemanticsNodes().isEmpty()) {
            composeRule.onAllNodes(hasText("Search settings") and hasClickAction()).onFirst().performClick()
            composeRule.waitForIdle()
        }
        composeRule.onAllNodes(hasSetTextAction()).onFirst().performTextReplacement(text)
        composeRule.waitForIdle()
    }

    // SETTINGSREVIEW02_A_RESTORED_SUBPAGE_KNOWS_ITS_PARENT_V1: Video opened straight (a fold, a
    // link) went back to the list, past Media & links.
    @Test
    fun videoOpenedStraightGoesBackToMedia() {
        render(SettingsDestination.VIDEO)
        assertTrue(shown("Start videos muted"))
        composeRule.onAllNodes(hasContentDescription("Back")).onFirst().performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertTrue(shown("Gallery captions"))
    }

    // SETTINGSREVIEW02_SEARCH_HEADINGS_ARE_THE_PAGES_HEADINGS_V1 and
    // SETTINGSREVIEW02_A_FULL_SCREEN_HIT_SAYS_IT_IS_VIDEO_V1
    @Test
    fun searchHitsSitUnderThePagesHeadings() {
        render(SettingsDestination.ROOT)
        search("Navigation labels")
        assertTrue(shown("Navigation bars"))
        assertTrue(composeRule.onAllNodes(hasText("Home & feeds")).fetchSemanticsNodes().isEmpty())
        search("launcher")
        assertTrue(shown("Launcher shortcuts"))
        assertTrue(composeRule.onAllNodes(hasText("Gestures")).fetchSemanticsNodes().isEmpty())
        search("pinch")
        assertTrue(shown("Pinch to zoom videos"))
        assertTrue(composeRule.onAllNodes(hasText("Video")).fetchSemanticsNodes().isNotEmpty())
        assertTrue(composeRule.onAllNodes(hasText("Full screen")).fetchSemanticsNodes().isNotEmpty())
    }

    // SETTINGSREVIEW02_EVERY_HELP_SCREEN_OPENS_DIAGNOSTICS_V1: Help & about from the menu.
    @Test
    fun helpFromTheMenuOpensDiagnostics() {
        ensureWorkManagerInitialized(context)
        val account = AccountSessionSummary(
            stableId = "reddit:test",
            username = "connected-user",
            source = AccountSessionSource.AUTHENTICATED,
            state = AccountSessionState.CONNECTED,
            providerLabel = "Reddit",
        )
        val state = SubshellState(
            initialAccountSessions = listOf(account),
            initialActiveAccountId = account.stableId,
            initialInteractionSideConfigured = true,
        )
        composeRule.setContent {
            SubshellApp(videoPlaybackCoordinator = testVideoPlaybackCoordinator(context), state = state)
        }
        composeRule.waitForIdle()
        state.openSecondary(SecondaryDestination.HELP)
        composeRule.waitForIdle()
        composeRule.onAllNodes(hasText("Open diagnostics") and hasClickAction()).onFirst().performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(SecondaryDestination.SETTINGS, state.secondaryDestination)
        assertTrue(composeRule.onAllNodes(hasText(SettingsDestination.DIAGNOSTICS.title)).fetchSemanticsNodes().isNotEmpty())
    }
}

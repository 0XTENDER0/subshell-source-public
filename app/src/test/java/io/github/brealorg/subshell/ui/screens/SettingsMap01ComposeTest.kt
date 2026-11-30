package io.github.brealorg.subshell.ui.screens

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import io.github.brealorg.subshell.applock.AppLockEntryPoints
import io.github.brealorg.subshell.applock.AppLockSettings
import io.github.brealorg.subshell.applock.LocalAppLock
import io.github.brealorg.subshell.backup.SettingsBackupRepository
import io.github.brealorg.subshell.harness.ensureWorkManagerInitialized
import io.github.brealorg.subshell.ui.SubshellState
import io.github.brealorg.subshell.ui.theme.SubshellTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** SETTINGSMAP01 (2026-11-29): each moved row is drawn on its new page, and the new pages open. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class SettingsMap01ComposeTest {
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
                    SettingsScreen(
                        state = state,
                        backupRepository = repository,
                        onBack = {},
                        initialDestinationName = destination.name,
                    )
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun assertOnPage(vararg texts: String) {
        texts.forEach { text ->
            composeRule.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText(text))
            composeRule.waitForIdle()
            assertTrue(text, composeRule.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty())
        }
    }

    private fun back() {
        composeRule.onAllNodes(hasContentDescription("Back")).onFirst().performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
    }

    private fun click(text: String) {
        composeRule.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText(text))
        composeRule.onAllNodes(hasText(text) and hasClickAction()).onFirst().performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun privacyAndSecurityHoldsTheAppLockAndTheHiddenCommunities() {
        render(SettingsDestination.PRIVACY)
        assertOnPage("App lock", "Lock subshell", "Require device unlock to view hidden communities", "Your reading")
    }

    @Test
    fun feedsHoldsSensitiveContentAndTheMutedCommunityChoice() {
        render(SettingsDestination.FEEDS)
        assertOnPage(
            "Content filters", "When opening a muted community",
            "Sensitive content", "Show NSFW posts", "Sensitive media previews", "Show NSFW media",
        )
    }

    // SETTINGSMAP02_FILTER_CHOICES_ARE_ON_THE_FILTERS_PAGE_V1 (owner 2026-11-29: Feeds & content
    // was about 19 rows): Languages and the filtered-post count live on Content filters.
    @Test
    fun languagesAndTheFilteredCountAreOnContentFiltersNotOnFeeds() {
        render(SettingsDestination.FEEDS)
        val list = composeRule.onAllNodes(hasScrollToNodeAction()).onFirst()
        val rows = list.fetchSemanticsNode().config[SemanticsProperties.CollectionInfo].rowCount
        for (index in 0 until rows) {
            list.performScrollToIndex(index)
            composeRule.waitForIdle()
            assertTrue(composeRule.onAllNodes(hasText("Languages")).fetchSemanticsNodes().isEmpty())
            assertTrue(composeRule.onAllNodes(hasText("Show filtered post count")).fetchSemanticsNodes().isEmpty())
        }

        list.performScrollToIndex(0)
        composeRule.waitForIdle()
        click("Content filters")
        assertOnPage("Languages", "Behaviour", "Show filtered post count")
        click("Languages")
        assertTrue(composeRule.onAllNodes(hasText("Done")).fetchSemanticsNodes().isNotEmpty())
    }

    // A search names the page the rows are on: Content filters, not Feed.
    @Test
    fun aSearchShowsTheFilterChoicesUnderContentFilters() {
        render(SettingsDestination.ROOT)
        if (composeRule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isEmpty()) {
            composeRule.onAllNodes(hasText("Search settings") and hasClickAction()).onFirst().performClick()
            composeRule.waitForIdle()
        }
        composeRule.onAllNodes(hasSetTextAction()).onFirst().performTextInput("filtered")
        composeRule.waitForIdle()
        assertOnPage("Content filters", "Show filtered post count")
        assertTrue(composeRule.onAllNodes(hasText("Feed")).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun navigationHoldsBarsGesturesSideMenuLayoutAndSearch() {
        render(SettingsDestination.NAVIGATION)
        assertOnPage(
            "Navigation bars", "Navigation labels", "Scroll position indicator",
            "Gestures", "Press Back twice to exit",
            "Side menu", "Launcher shortcuts",
            "Layout", "Tablet mode",
            "Open keyboard when entering Search",
        )
    }

    @Test
    fun theMovedRowsAreOnAppearanceAccountsAndNotifications() {
        render(SettingsDestination.APPEARANCE)
        assertOnPage("Communities labels")
        back()
        click(SettingsDestination.ACCOUNTS.title)
        assertOnPage("Sync favorites with Reddit")
        back()
        click(SettingsDestination.NOTIFICATIONS.title)
        assertOnPage("Inbox notifications", "Notification types")
    }

    @Test
    fun mediaOpensTheVideoPageAndBackReturnsToMedia() {
        render(SettingsDestination.MEDIA)
        assertOnPage("Links & sharing", "Share into subshell")
        click(SettingsDestination.VIDEO.description)
        assertOnPage("Start videos muted", "Technical details", "Full screen", "Double-tap to skip", "Volume gesture")
        back()
        composeRule.waitForIdle()
        assertOnPage("Gallery captions")
    }

    @Test
    fun helpOpensDiagnosticsAndBackReturnsToHelp() {
        render(SettingsDestination.ABOUT)
        click("Open diagnostics")
        assertTrue(composeRule.onAllNodes(hasText(SettingsDestination.DIAGNOSTICS.title)).fetchSemanticsNodes().isNotEmpty())
        assertTrue(composeRule.onAllNodes(hasText("Open diagnostics")).fetchSemanticsNodes().isEmpty())
        back()
        composeRule.waitForIdle()
        assertOnPage("Open diagnostics")
    }
}

package io.github.brealorg.subshell.ui

import android.app.Application
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.core.app.ApplicationProvider
import io.github.brealorg.subshell.backup.SettingsBackupRepository
import io.github.brealorg.subshell.harness.RetryOnRobolectricRendererFlake
import io.github.brealorg.subshell.harness.ensureWorkManagerInitialized
import io.github.brealorg.subshell.ui.screens.SettingsDestination
import io.github.brealorg.subshell.ui.screens.SettingsScreen
import io.github.brealorg.subshell.ui.theme.SubshellTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * SETTINGSAUDIT02 (code review of Settings, 2026-11-28): AN_UNSUPPORTED_LINK_ROW_IS_NOT_A_HIT,
 * THE_APPEARANCE_PAGE_HAS_NO_EMPTY_HEADING.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class SettingsAudit02ComposeTest {
    private val composeRule = createComposeRule()

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(RetryOnRobolectricRendererFlake()).around(composeRule)

    @Test
    fun theAppearancePageHasNoEmptyThemeHeading() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        ensureWorkManagerInitialized(context)
        val state = SubshellState(initialInteractionSideConfigured = true)
        composeRule.setContent {
            SubshellTheme {
                SettingsScreen(
                    state = state,
                    backupRepository = SettingsBackupRepository(context, "test"),
                    onBack = {},
                    initialDestinationName = SettingsDestination.APPEARANCE.name,
                )
            }
        }
        composeRule.waitForIdle()

        // APPEARANCE01_THE_THEME_IS_ON_THE_APPEARANCE_PAGE_V1: the heading now heads the theme
        // itself, once, right above its mode row.
        val heading = composeRule.onAllNodesWithText("Theme & style").fetchSemanticsNodes()
        assertEquals(1, heading.size)
        val black = composeRule.onAllNodesWithText("Black").fetchSemanticsNodes().first()
        val size = composeRule.onAllNodesWithText("Size & text").fetchSemanticsNodes().first()
        assertTrue(heading.first().boundsInRoot.top < black.boundsInRoot.top)
        assertTrue(black.boundsInRoot.top < size.boundsInRoot.top)
    }

    @Test
    fun aSearchForAHiddenLinkRowSaysNothingWasFound() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        ensureWorkManagerInitialized(context)
        val state = SubshellState(initialInteractionSideConfigured = true)
        // Only the Open Reddit links row has these words; the default link state is unsupported.
        state.settingsQuery = "supported domains"
        composeRule.setContent {
            SubshellTheme {
                SettingsScreen(
                    state = state,
                    backupRepository = SettingsBackupRepository(context, "test"),
                    onBack = {},
                    initialDestinationName = SettingsDestination.ROOT.name,
                )
            }
        }
        composeRule.waitForIdle()

        assertEquals(1, composeRule.onAllNodesWithText("No settings found").fetchSemanticsNodes().size)
    }
}

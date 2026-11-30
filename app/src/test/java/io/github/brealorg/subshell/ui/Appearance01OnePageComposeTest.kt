package io.github.brealorg.subshell.ui

import android.app.Application
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performSemanticsAction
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
 * APPEARANCE01 (owner 2026-11-28: "ser bra ut, rydd opp og land det"): the theme is on the Appearance
 * page itself, first after a compact preview; a search lists Theme & colours as one row that opens
 * Appearance.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "en-w411dp-h891dp")
class Appearance01OnePageComposeTest {
    private val composeRule = createComposeRule()

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(RetryOnRobolectricRendererFlake()).around(composeRule)

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val state = SubshellState(initialInteractionSideConfigured = true)

    private fun show(destination: SettingsDestination) {
        ensureWorkManagerInitialized(context)
        composeRule.setContent {
            SubshellTheme {
                SettingsScreen(
                    state = state,
                    backupRepository = SettingsBackupRepository(context, "test"),
                    onBack = {},
                    initialDestinationName = destination.name,
                )
            }
        }
        composeRule.waitForIdle()
    }

    private fun top(text: String): Float =
        composeRule.onAllNodesWithText(text).onFirst().fetchSemanticsNode().boundsInRoot.top

    @Test
    fun theThemeComesFirstOnTheAppearancePage() {
        show(SettingsDestination.APPEARANCE)

        // Mode and colours are on the page, above Size & text, with no title box over the preview.
        assertEquals(0, composeRule.onAllNodesWithText("Live preview").fetchSemanticsNodes().size)
        assertTrue(top("Black") < top("Size & text"))
        assertEquals(0, composeRule.onAllNodesWithText("Theme & colours").fetchSemanticsNodes().size)
    }

    @Test
    fun aSearchForTheThemeOpensTheAppearancePage() {
        state.settingsQuery = "contrast"
        show(SettingsDestination.ROOT)

        composeRule.onNode(hasText("Theme & colours") and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        assertTrue(composeRule.onAllNodesWithText("Black").fetchSemanticsNodes().isNotEmpty())
    }
}

package io.github.brealorg.subshell.ui.screens

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import io.github.brealorg.subshell.backup.SettingsBackupRepository
import io.github.brealorg.subshell.harness.ensureWorkManagerInitialized
import io.github.brealorg.subshell.ui.SubshellState
import io.github.brealorg.subshell.ui.VoteColorPalette
import io.github.brealorg.subshell.ui.theme.DarkColors
import io.github.brealorg.subshell.ui.theme.SubshellTheme
import io.github.brealorg.subshell.ui.theme.ThemeColour
import io.github.brealorg.subshell.ui.theme.ThemeContrast
import io.github.brealorg.subshell.ui.theme.ThemeMode
import io.github.brealorg.subshell.ui.theme.ThemePalette
import io.github.brealorg.subshell.ui.theme.ThemeStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * ISSUE317_THEME_AND_COLOURS_IS_ITS_OWN_PAGE_V1 / ISSUE317_APPEARANCE_IS_REGROUPED_V1 (#317), since
 * APPEARANCE01_THE_THEME_IS_ON_THE_APPEARANCE_PAGE_V1 (owner 2026-11-28) on Appearance itself: wallpaper
 * colours or a basic colour, a style (with a basic colour only), a contrast (the system's with
 * wallpaper colours) and vote colours; the app's theme follows at once.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "en-w411dp-h891dp")
class Issue317ThemeColoursComposeTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Application>()

    @Test
    fun appearanceHoldsTheThemeAndTheChoicesApply() {
        ensureWorkManagerInitialized(context)
        val state = SubshellState(initialInteractionSideConfigured = true, initialDynamicColor = true)
        state.updateThemeMode(ThemeMode.DARK)
        var primary = Color.Unspecified
        composeRule.setContent {
            SubshellTheme(mode = state.themeMode, dynamicColor = state.dynamicColor, palette = state.themePalette) {
                primary = MaterialTheme.colorScheme.primary
                SettingsScreen(
                    state = state,
                    backupRepository = SettingsBackupRepository(context, "test"),
                    onBack = {},
                    initialDestinationName = SettingsDestination.APPEARANCE.name,
                )
            }
        }
        composeRule.waitForIdle()
        // The old rows are gone, and there is no page inside the page.
        assertTrue(composeRule.onAllNodesWithText("Dynamic colour").fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithText("Colours & fonts").fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithText("Theme & colours").fetchSemanticsNodes().isEmpty())

        // Wallpaper colours: no style, and contrast is Android's.
        assertTrue(composeRule.onAllNodesWithText("Style").fetchSemanticsNodes().isEmpty())
        scrollTo("Wallpaper colours follow Android's own contrast setting.")

        scrollToDescription("Blue")
        composeRule.onNodeWithContentDescription("Blue").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertFalse(state.dynamicColor)
        assertEquals(ThemeColour.BLUE, state.themePalette.colour)
        assertTrue("the app turned blue: $primary", primary.blue > primary.red)

        choose(row = "Style", option = "Vibrant")
        choose(row = "Contrast", option = "High")
        assertEquals(ThemePalette(ThemeColour.BLUE, ThemeStyle.VIBRANT, ThemeContrast.HIGH), state.themePalette)

        choose(row = "Vote colours", option = "Red & blue")
        assertEquals(VoteColorPalette.RED_BLUE, state.voteColorPalette)

        // Back on Subshell, Tonal spot, Standard: today's palette exactly.
        scrollToDescription("Subshell")
        composeRule.onNodeWithContentDescription("Subshell").performSemanticsAction(SemanticsActions.OnClick)
        choose(row = "Style", option = "Tonal spot")
        choose(row = "Contrast", option = "Standard")
        assertEquals(DarkColors.primary, primary)
        assertNotEquals(ThemeColour.BLUE, state.themePalette.colour)

        // The search finds the theme by what it holds, as one row that opens Appearance.
        assertTrue("theme-colours" in settingsSearchResult("contrast").itemKeys)
        assertTrue("theme-colours" in settingsSearchResult("pure black").itemKeys)
        assertTrue("theme-colours" in settingsSearchResult("vote colours").itemKeys)
    }

    private fun choose(row: String, option: String) {
        scrollTo(row)
        composeRule.onAllNodesWithText(row).onFirst().performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        composeRule.onNodeWithText(option).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
    }

    private fun scrollTo(text: String) {
        composeRule.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText(text))
        composeRule.waitForIdle()
    }

    private fun scrollToDescription(description: String) {
        composeRule.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasContentDescription(description))
        composeRule.waitForIdle()
    }
}

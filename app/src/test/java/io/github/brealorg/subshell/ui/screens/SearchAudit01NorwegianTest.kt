package io.github.brealorg.subshell.ui.screens

import android.app.Application
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import io.github.brealorg.subshell.data.RedditSearchOrder
import io.github.brealorg.subshell.ui.SearchArea
import io.github.brealorg.subshell.ui.components.SearchOrderMenuButton
import io.github.brealorg.subshell.ui.planSearchQuery
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * SEARCHAUDIT01 (code review of search, 2026-11-26): Search and the settings search in Norwegian.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "nb")
class SearchAudit01NorwegianTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Application>()

    // SEARCHAUDIT01_SEARCH_TEXTS_ARE_RESOURCES_V1
    @Test
    fun theSortMenuReadsNorwegian() {
        composeRule.setContent { SearchOrderMenuButton(order = RedditSearchOrder.DEFAULT, onOrderChange = {}) }
        composeRule.onAllNodes(hasClickAction()).onFirst().performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        assertTrue(composeRule.onAllNodesWithText("Flest kommentarer").fetchSemanticsNodes().isNotEmpty())
        assertTrue(composeRule.onAllNodesWithText("Relevans").fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun aProfileTabLinkNamesTheTabInNorwegian() {
        val action = planSearchQuery("https://www.reddit.com/user/someone/comments/", SearchArea.ALL_SUBSHELL, true).directAction!!

        assertEquals("Brukerprofil · Kommentarer", action.subtitle.resolve(context))
    }

    // SEARCHAUDIT01_SETTINGS_SEARCH_FINDS_THE_SHOWN_TITLES_V1
    @Test
    fun settingsAreFoundByTheirNorwegianNames() {
        val shown: (Int) -> String = { id -> context.resources.getString(id) }

        assertTrue(settingsSearchResult("tema", shownTitle = shown).isItemVisible("theme-colours"))
        assertTrue(settingsSearchResult("språk", shownTitle = shown).isItemVisible("shown-languages"))
        assertTrue(settingsSearchResult("varsler", shownTitle = shown).isItemVisible("notifications"))
        // The English words still find them.
        assertTrue(settingsSearchResult("theme", shownTitle = shown).isItemVisible("theme-colours"))
    }
}

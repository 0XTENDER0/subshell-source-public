package io.github.brealorg.subshell.ui.screens

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import io.github.brealorg.subshell.ui.CommentActionPlacement
import io.github.brealorg.subshell.ui.ContentFilterType
import io.github.brealorg.subshell.ui.ContentFilters
import io.github.brealorg.subshell.ui.ScopedContentFilter
import io.github.brealorg.subshell.ui.SubshellState
import io.github.brealorg.subshell.ui.theme.SubshellTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Issue #30: the content filter editor, driven through its UI — adding a
 * filter everywhere and one only in a community, seeing both listed, and
 * removing them; the Communities editor offers no community field.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class ContentFiltersScreenComposeTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun render(state: SubshellState) {
        composeRule.setContent {
            SubshellTheme {
                ContentFiltersScreen(
                    filters = state.contentFilters,
                    onAdd = state::addContentFilter,
                    onRemove = state::removeContentFilter,
                    onBack = {},
                )
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun aWordFilterCanBeAddedEverywhereAndOnlyInACommunityThenRemoved() {
        val state = SubshellState(initialCommentActionPlacement = CommentActionPlacement.RIGHT)
        render(state)

        composeRule.onNodeWithText("Words").performClick()
        composeRule.onNodeWithText("Add word or phrase").performTextInput("giveaway")
        composeRule.onNodeWithContentDescription("Add filter").performClick()
        composeRule.onNodeWithText("Add word or phrase").performTextInput("Spoiler")
        // CONTENTFILTERLOOK01_ONE_FIELD_AND_A_COMMUNITY_CHIP_V1: the field shows after the chip.
        assertEquals(0, composeRule.onAllNodesWithText("Only in community (optional)").fetchSemanticsNodes().size)
        composeRule.onNodeWithText("Only in one community").performClick()
        composeRule.onNodeWithText("Only in community (optional)").performTextInput("r/Movies")
        composeRule.onNodeWithContentDescription("Add filter").performClick()
        composeRule.waitForIdle()

        assertEquals(
            ContentFilters(
                words = setOf("giveaway"),
                scoped = setOf(ScopedContentFilter(ContentFilterType.WORD, "spoiler", "movies")),
            ),
            state.contentFilters,
        )
        composeRule.onNodeWithText("giveaway").assertExists()
        composeRule.onNodeWithText("spoiler · r/movies").assertExists()

        composeRule.onNodeWithContentDescription("Remove spoiler in r/movies").performClick()
        composeRule.onNodeWithContentDescription("Remove giveaway").performClick()
        composeRule.waitForIdle()

        assertEquals(ContentFilters(), state.contentFilters)
        assertEquals(0, composeRule.onAllNodesWithText("spoiler · r/movies").fetchSemanticsNodes().size)
    }

    @Test
    fun theCommunitiesEditorHasNoCommunityField() {
        val state = SubshellState(initialCommentActionPlacement = CommentActionPlacement.RIGHT)
        render(state)

        composeRule.onNodeWithText("Communities").performClick()
        composeRule.waitForIdle()

        assertEquals(
            0,
            composeRule.onAllNodesWithText("Only in community (optional)").fetchSemanticsNodes().size,
        )
        assertEquals(0, composeRule.onAllNodesWithText("Only in one community").fetchSemanticsNodes().size)
    }

    // CONTENTFILTERLOOK01_ONE_FIELD_AND_A_COMMUNITY_CHIP_V1: turning the chip off clears the
    // community, so the next filter is everywhere again.
    @Test
    fun turningTheCommunityChipOffAddsTheFilterEverywhere() {
        val state = SubshellState(initialCommentActionPlacement = CommentActionPlacement.RIGHT)
        render(state)

        composeRule.onNodeWithText("Words").performClick()
        composeRule.onNodeWithText("Only in one community").performClick()
        composeRule.onNodeWithText("Only in community (optional)").performTextInput("r/Movies")
        composeRule.onNodeWithText("Only in one community").performClick()
        composeRule.onNodeWithText("Add word or phrase").performTextInput("spoiler")
        composeRule.onNodeWithContentDescription("Add filter").performClick()
        composeRule.waitForIdle()

        assertEquals(ContentFilters(words = setOf("spoiler")), state.contentFilters)
    }
}

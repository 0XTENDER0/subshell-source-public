package io.github.brealorg.subshell.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.unit.dp
import io.github.brealorg.subshell.ui.UiText
import io.github.brealorg.subshell.ui.VoteColorPalette
import io.github.brealorg.subshell.ui.VoteControlMode
import org.junit.Assert.assertEquals
import androidx.compose.ui.platform.LocalLayoutDirection
import io.github.brealorg.subshell.ui.CommentSwipeAction
import io.github.brealorg.subshell.ui.PostSwipeAction
import io.github.brealorg.subshell.ui.screens.SwipeActionsSettingsSummary
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.LayoutDirection
import io.github.brealorg.subshell.ui.SubshellState
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** SWIPEAUDIT01 (code review of votes and swipes, 2026-11-23). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class SwipeAudit01ComposeTest {
    @get:Rule
    val composeRule = createComposeRule()

    // SWIPEAUDIT01_THE_TRY_CARD_HINTS_SIT_ON_THEIR_PHYSICAL_SIDE_V1
    @Test
    fun inRightToLeftTheTryCardStillShowsTheLeftSwipeOnTheLeft() {
        val state = SubshellState(initialInteractionSideConfigured = true)
        composeRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                SwipeDistanceTryCard(state = state)
            }
        }
        composeRule.waitForIdle()
        val card = composeRule.onNodeWithTag(SWIPE_DISTANCE_TRY_CARD_TEST_TAG).fetchSemanticsNode().boundsInRoot
        // Default: a left swipe upvotes, a right swipe downvotes (SwipeDistance01).
        val upvoteHint = composeRule.onAllNodesWithText("Upvote").fetchSemanticsNodes().single().boundsInRoot
        val downvoteHint = composeRule.onAllNodesWithText("Downvote").fetchSemanticsNodes().single().boundsInRoot
        assertTrue("the left swipe's hint is on the left", upvoteHint.center.x < card.center.x)
        assertTrue("the right swipe's hint is on the right", downvoteHint.center.x > card.center.x)
    }

    // SWIPEAUDIT01_THE_SWIPE_SUMMARY_READS_LEFT_TO_RIGHT_V1 (Pixel 6 in Arabic, 2026-11-23): the
    // Posts and Comments rows read "← left · right →"; in a right-to-left paragraph the arrows
    // went to the opposite ends ("→ Upvote · Downvote ←").
    @Test
    fun inRightToLeftTheSwipeSummaryKeepsItsArrowsOnTheirPhysicalSides() {
        composeRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                SwipeActionsSettingsSummary(
                    enabled = true,
                    expandedTarget = null,
                    postLeftAction = PostSwipeAction.UPVOTE,
                    postRightAction = PostSwipeAction.DOWNVOTE,
                    commentLeftAction = CommentSwipeAction.UPVOTE,
                    commentRightAction = CommentSwipeAction.DOWNVOTE,
                    onEnabledChange = {},
                    onExpandedTargetChange = {},
                    onPostLeftActionChange = {},
                    onPostRightActionChange = {},
                    onCommentLeftActionChange = {},
                    onCommentRightActionChange = {},
                )
            }
        }
        composeRule.waitForIdle()
        val nodes = composeRule.onAllNodesWithText("Upvote · Downvote", substring = true, useUnmergedTree = true).fetchSemanticsNodes()
        assertTrue("both rows", nodes.size == 2)
        nodes.forEach { node ->
            val text = node.config[androidx.compose.ui.semantics.SemanticsProperties.Text].single().text
            // Robolectric does not shape text (every glyph reports the same x), so the visual
            // order comes from the Unicode bidi algorithm in a right-to-left paragraph.
            val bidi = java.text.Bidi(text, java.text.Bidi.DIRECTION_RIGHT_TO_LEFT)
            val levels = ByteArray(text.length) { bidi.getLevelAt(it).toByte() }
            val visual: Array<Any> = Array(text.length) { it }
            java.text.Bidi.reorderVisually(levels, 0, visual, 0, text.length)
            val position = visual.map { it as Int }
            fun at(index: Int) = position.indexOf(index)
            val order = listOf(text.indexOf('←'), text.indexOf("Upvote"), text.indexOf("Downvote"), text.indexOf('→')).map(::at)
            assertTrue("← Upvote · Downvote → from left to right: $text $order", order == order.sorted())
        }
    }

    // SWIPEAUDIT01_A_SECOND_SWIPE_ON_THE_REVEALED_SIDE_TAKES_THE_ROW_V1 (Pixel 6, 2026-11-23): a
    // quick second swipe started where the row had just been, on the action it revealed; that
    // background was not draggable, so the swipe did nothing (it worked only when it started on
    // the row itself).
    @Test
    fun aSecondSwipeStartedOnTheRevealedActionRunsItAgain() {
        var runs = 0
        composeRule.setContent {
            SwipeActionSurface(
                enabled = true,
                leftAction = voteSwipeActionVisual(
                    direction = 1,
                    label = UiText.Plain("Upvote"),
                    palette = VoteColorPalette.RED_BLUE,
                    mode = VoteControlMode.COMFORTABLE,
                    enabled = true,
                ),
                rightAction = null,
                onLeft = { runs += 1 },
                onRight = {},
                reduceMotion = false,
                modifier = Modifier.width(360.dp).height(96.dp).testTag("surface"),
            ) { contentModifier ->
                Box(contentModifier.height(96.dp).background(Color.White).testTag("card"))
            }
        }
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithTag("card").performTouchInput {
            swipeLeft(startX = 340.dp.toPx(), endX = 100.dp.toPx(), durationMillis = 150L)
        }
        // The row reaches its action and the action runs; it is still out on its way back.
        composeRule.mainClock.advanceTimeBy(100L)
        assertEquals(1, runs)
        val cardRight = composeRule.onNodeWithTag("card").fetchSemanticsNode().boundsInRoot.right
        val surface = composeRule.onNodeWithTag("surface").fetchSemanticsNode().boundsInRoot
        assertTrue("the row is still out", cardRight < surface.right - with(composeRule.density) { 60.dp.toPx() })

        // The finger comes back on the right, where the action shows now.
        composeRule.onNodeWithTag("surface").performTouchInput {
            swipeLeft(startX = 340.dp.toPx(), endX = 100.dp.toPx(), durationMillis = 150L)
        }
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()

        assertEquals("the second swipe ran the action again", 2, runs)
    }
}
